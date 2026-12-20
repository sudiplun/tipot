package sync

import (
	"fmt"
	"net/url"
	"strings"
	"sync"
	"time"

	"github.com/gorilla/websocket"

	"github.com/sudiplun/tipot-core/supabase"
	"github.com/sudiplun/tipot-core/wire"
)

const (
	RealtimeStatusSubscribed = "subscribed"
	RealtimeStatusError      = "error"
)

type RealtimeListener interface {
	Subscribe(userID string, onInsert func(deviceID string), onStatus func(status string)) error
	Unsubscribe() error
}

type RealtimeCoordinator struct {
	Listener           RealtimeListener
	Preferences        Preferences
	CurrentUserID      func() (string, error)
	OnRemoteChange     func()
	FallbackMillis     int64
	InitialRetryMillis int64
	MaxRetryMillis     int64
	mu                 sync.Mutex
	started            bool
	starting           bool
	deviceID           string
	retryMillis        int64
	stopCh             chan struct{}
	retryTimer         *time.Timer
}

func (c *RealtimeCoordinator) fallback() int64 {
	if c.FallbackMillis <= 0 {
		return 60_000
	}
	return c.FallbackMillis
}

func (c *RealtimeCoordinator) initialRetry() int64 {
	if c.InitialRetryMillis <= 0 {
		return 5_000
	}
	return c.InitialRetryMillis
}

func (c *RealtimeCoordinator) maxRetry() int64 {
	if c.MaxRetryMillis <= 0 {
		return 60_000
	}
	return c.MaxRetryMillis
}

func (c *RealtimeCoordinator) EnsureStarted() error {
	c.mu.Lock()
	if c.started || c.starting {
		c.mu.Unlock()
		return nil
	}
	userID, err := c.CurrentUserID()
	if err != nil || userID == "" {
		c.mu.Unlock()
		return err
	}
	c.starting = true
	deviceID, _, _ := c.Preferences.Get(wire.PrefDeviceID)
	c.deviceID = deviceID
	c.retryMillis = c.initialRetry()
	stopCh := make(chan struct{})
	c.stopCh = stopCh
	c.mu.Unlock()

	go func() {
		ticker := time.NewTicker(time.Duration(c.fallback()) * time.Millisecond)
		defer ticker.Stop()
		for {
			select {
			case <-stopCh:
				return
			case <-ticker.C:
				if c.OnRemoteChange != nil {
					c.OnRemoteChange()
				}
			}
		}
	}()

	c.mu.Lock()
	c.started = true
	c.starting = false
	c.mu.Unlock()
	return c.subscribe(userID)
}

func (c *RealtimeCoordinator) subscribe(userID string) error {
	err := c.Listener.Subscribe(userID, func(remoteDeviceID string) {
		c.mu.Lock()
		localDevice := c.deviceID
		c.mu.Unlock()
		if remoteDeviceID != localDevice && c.OnRemoteChange != nil {
			c.OnRemoteChange()
		}
	}, c.handleStatus)
	if err != nil {
		c.scheduleRetry()
		return err
	}
	c.mu.Lock()
	if c.retryTimer != nil {
		c.retryTimer.Stop()
		c.retryTimer = nil
	}
	c.mu.Unlock()
	return nil
}

func (c *RealtimeCoordinator) handleStatus(status string) {
	c.mu.Lock()
	started := c.started
	if !started {
		c.mu.Unlock()
		return
	}
	switch status {
	case RealtimeStatusSubscribed:
		c.retryMillis = c.initialRetry()
	case RealtimeStatusError:
		_ = c.Listener.Unsubscribe()
		c.mu.Unlock()
		c.scheduleRetry()
		return
	}
	c.mu.Unlock()
}

func (c *RealtimeCoordinator) scheduleRetry() {
	c.mu.Lock()
	defer c.mu.Unlock()
	if c.retryTimer != nil || !c.started {
		return
	}
	wait := c.retryMillis
	next := c.retryMillis * 2
	if next > c.maxRetry() {
		next = c.maxRetry()
	}
	c.retryMillis = next
	stopCh := c.stopCh
	c.retryTimer = time.AfterFunc(time.Duration(wait)*time.Millisecond, func() {
		c.mu.Lock()
		c.retryTimer = nil
		started := c.started
		c.mu.Unlock()
		if !started {
			return
		}
		select {
		case <-stopCh:
			return
		default:
		}
		userID, err := c.CurrentUserID()
		if err != nil || userID == "" {
			return
		}
		_ = c.subscribe(userID)
	})
}

func (c *RealtimeCoordinator) Stop() error {
	c.mu.Lock()
	c.started = false
	c.starting = false
	if c.stopCh != nil {
		close(c.stopCh)
		c.stopCh = nil
	}
	if c.retryTimer != nil {
		c.retryTimer.Stop()
		c.retryTimer = nil
	}
	c.retryMillis = c.initialRetry()
	c.mu.Unlock()
	return c.Listener.Unsubscribe()
}

type SupabaseRealtimeListener struct {
	Client      *supabase.Client
	AccessToken func() (string, error)
	mu          sync.Mutex
	conn        *websocket.Conn
	done        chan struct{}
}

func (l *SupabaseRealtimeListener) realtimeURL() string {
	base := l.Client.BaseURL
	base = strings.TrimPrefix(base, "http://")
	base = strings.TrimPrefix(base, "https://")
	base = strings.TrimRight(base, "/")
	scheme := "wss"
	if strings.HasPrefix(l.Client.BaseURL, "http://") {
		scheme = "ws"
	}
	return fmt.Sprintf("%s://%s/realtime/v1/websocket?apikey=%s&vsn=1.0.0", scheme, base, url.QueryEscape(l.Client.AnonKey))
}

func (l *SupabaseRealtimeListener) Subscribe(userID string, onInsert func(deviceID string), onStatus func(status string)) error {
	if err := l.Unsubscribe(); err != nil {
		return err
	}
	conn, _, err := websocket.DefaultDialer.Dial(l.realtimeURL(), nil)
	if err != nil {
		return err
	}
	token := ""
	if l.AccessToken != nil {
		token, _ = l.AccessToken()
	}
	join := map[string]any{
		"topic": "realtime:sync-events",
		"event": "phx_join",
		"payload": map[string]any{
			"config": map[string]any{
				"broadcast": map[string]any{"ack": false, "self": false},
				"presence":  map[string]any{"key": ""},
				"postgres_changes": []map[string]any{{
					"event":  "INSERT",
					"schema": "public",
					"table":  "sync_events",
					"filter": "user_id=eq." + userID,
				}},
			},
			"access_token": token,
		},
		"ref": "1",
	}
	if err := conn.WriteJSON(join); err != nil {
		conn.Close()
		return err
	}
	done := make(chan struct{})
	l.mu.Lock()
	l.conn = conn
	l.done = done
	l.mu.Unlock()

	go func() {
		defer close(done)
		defer conn.Close()
		for {
			var message map[string]any
			if err := conn.ReadJSON(&message); err != nil {
				onStatus(RealtimeStatusError)
				return
			}
			event, _ := message["event"].(string)
			switch event {
			case "phx_reply":
				if payload, ok := message["payload"].(map[string]any); ok {
					if status, ok := payload["status"].(string); ok && status == "ok" {
						onStatus(RealtimeStatusSubscribed)
					} else {
						onStatus(RealtimeStatusError)
					}
				}
			case "postgres_changes":
				if payload, ok := message["payload"].(map[string]any); ok {
					if data, ok := payload["data"].(map[string]any); ok {
						if record, ok := data["record"].(map[string]any); ok {
							deviceID, _ := record["device_id"].(string)
							onInsert(deviceID)
						}
					}
				}
			case "system":
				if payload, ok := message["payload"].(map[string]any); ok {
					if status, ok := payload["status"].(string); ok && status == "error" {
						onStatus(RealtimeStatusError)
					}
				}
			}
		}
	}()

	go func() {
		ticker := time.NewTicker(30 * time.Second)
		defer ticker.Stop()
		ref := 2
		for {
			select {
			case <-done:
				return
			case <-ticker.C:
				heartbeat := map[string]any{
					"topic":   "phoenix",
					"event":   "heartbeat",
					"payload": map[string]any{},
					"ref":     fmt.Sprintf("%d", ref),
				}
				ref++
				if err := conn.WriteJSON(heartbeat); err != nil {
					return
				}
			}
		}
	}()
	return nil
}

func (l *SupabaseRealtimeListener) Unsubscribe() error {
	l.mu.Lock()
	conn := l.conn
	l.conn = nil
	l.mu.Unlock()
	if conn != nil {
		_ = conn.WriteJSON(map[string]any{
			"topic":   "realtime:sync-events",
			"event":   "phx_leave",
			"payload": map[string]any{},
			"ref":     "99",
		})
		return conn.Close()
	}
	return nil
}
