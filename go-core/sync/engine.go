package sync

import (
	"strconv"
	"sync"
	"time"

	"github.com/sudiplun/tipot-core/wire"
)

type SyncConfig struct {
	SupabaseURL string `json:"supabaseUrl"`
	SupabaseKey string `json:"supabaseKey"`
}

type RealtimeSync interface {
	EnsureStarted() error
	Stop() error
}

type Engine struct {
	Steps           MapSyncSteps
	Thumbnails      *ThumbnailService
	Files           *FileService
	Realtime        RealtimeSync
	Changes         ChangeQueue
	Preferences     Preferences
	HasMasterKey    func() bool
	DeviceRemoved   func() bool
	NowMillis       func() int64
	DebounceMillis  int64
	HeartbeatMillis int64
	Events          chan wire.SyncEvent
	config          *SyncConfig
	mu              sync.Mutex
	status          wire.SyncStatus
	syncing         bool
	syncAgain       bool
	debounceTimer   *time.Timer
	heartbeatStop   chan struct{}
}

func NewEngine() *Engine {
	return &Engine{
		DebounceMillis:  1000,
		HeartbeatMillis: 1000,
		Events:          make(chan wire.SyncEvent, 16),
	}
}

func (e *Engine) now() int64 {
	if e.NowMillis != nil {
		return e.NowMillis()
	}
	return wire.NowMillis()
}

func (e *Engine) emit(event wire.SyncEvent) {
	if e.Events == nil {
		return
	}
	select {
	case e.Events <- event:
	default:
	}
}

func (e *Engine) Status() wire.SyncStatus {
	e.mu.Lock()
	defer e.mu.Unlock()
	return e.status
}

func (e *Engine) Start(config SyncConfig) error {
	e.mu.Lock()
	e.config = &config
	e.mu.Unlock()
	if e.Realtime != nil {
		if err := e.Realtime.EnsureStarted(); err != nil {
			return err
		}
	}
	count, _ := e.Changes.CountChanges()
	e.mu.Lock()
	e.status.PendingChanges = count
	e.mu.Unlock()
	return nil
}

func (e *Engine) ScheduleSync() {
	e.mu.Lock()
	if e.syncing {
		e.syncAgain = true
		e.mu.Unlock()
		return
	}
	if e.debounceTimer != nil {
		e.debounceTimer.Stop()
	}
	debounce := e.DebounceMillis
	if debounce <= 0 {
		debounce = 1
	}
	e.debounceTimer = time.AfterFunc(time.Duration(debounce)*time.Millisecond, func() {
		_ = e.TriggerSync()
	})
	e.mu.Unlock()
}

func (e *Engine) TriggerSync() error {
	return e.runCycle()
}

func (e *Engine) Stop() error {
	e.mu.Lock()
	if e.debounceTimer != nil {
		e.debounceTimer.Stop()
		e.debounceTimer = nil
	}
	e.mu.Unlock()
	if e.Realtime != nil {
		if err := e.Realtime.Stop(); err != nil {
			return err
		}
	}
	_ = e.Preferences.Delete(wire.PrefSyncRunningAt)
	e.mu.Lock()
	e.status = wire.SyncStatus{}
	e.mu.Unlock()
	return nil
}

func (e *Engine) runCycle() error {
	e.mu.Lock()
	if e.syncing {
		e.syncAgain = true
		e.mu.Unlock()
		return nil
	}
	e.syncing = true
	e.mu.Unlock()

	success := false
	defer func() {
		e.mu.Lock()
		e.syncing = false
		e.status.Running = false
		if success {
			now := e.now()
			e.status.LastSyncedAt = &now
			e.status.Offline = false
		}
		e.mu.Unlock()
		count, _ := e.Changes.CountChanges()
		e.mu.Lock()
		e.status.PendingChanges = count
		e.mu.Unlock()
	}()

	if e.HasMasterKey != nil && !e.HasMasterKey() {
		return nil
	}
	if e.DeviceRemoved != nil && e.DeviceRemoved() {
		return nil
	}
	if e.Realtime != nil {
		_ = e.Realtime.EnsureStarted()
	}

	count, _ := e.Changes.CountChanges()
	e.mu.Lock()
	e.status.Running = true
	e.status.PendingChanges = count
	e.status.Error = nil
	e.mu.Unlock()

	heartbeatStop := make(chan struct{})
	heartbeatDone := make(chan struct{})
	go e.heartbeat(heartbeatStop, heartbeatDone)

	err := e.syncLoop()
	close(heartbeatStop)
	<-heartbeatDone
	_ = e.Preferences.Delete(wire.PrefSyncRunningAt)

	if err != nil {
		reason := err.Error()
		var remoteErr *RemoteSyncError
		if asRemoteError(err, &remoteErr) {
			remoteReason := remoteErr.RemoteError
			e.mu.Lock()
			e.status.Error = &remoteReason
			e.status.Offline = false
			e.mu.Unlock()
			e.emit(wire.SyncEvent{Kind: "failed", Reason: remoteReason})
		} else {
			offline := IsNetworkFailure(err)
			e.mu.Lock()
			if offline {
				e.status.Error = nil
			} else {
				e.status.Error = &reason
			}
			e.status.Offline = offline
			e.mu.Unlock()
			eventReason := reason
			if offline {
				eventReason = wire.NoInternetReason
			}
			e.emit(wire.SyncEvent{Kind: "failed", Reason: eventReason})
		}
		return nil
	}
	success = true
	return nil
}

func (e *Engine) heartbeat(stop <-chan struct{}, done chan<- struct{}) {
	defer close(done)
	interval := e.HeartbeatMillis
	if interval <= 0 {
		interval = 1000
	}
	ticker := time.NewTicker(time.Duration(interval) * time.Millisecond)
	defer ticker.Stop()
	for {
		_ = e.Preferences.Put(wire.PrefSyncRunningAt, strconv.FormatInt(e.now(), 10))
		select {
		case <-stop:
			return
		case <-ticker.C:
		}
	}
}

func (e *Engine) syncLoop() error {
	for {
		e.mu.Lock()
		e.syncAgain = false
		e.mu.Unlock()

		push, err := e.Steps.Push()
		if err != nil {
			return err
		}
		e.emit(wire.SyncEvent{Kind: "pushed", Count: push.Pushed})
		fetch, err := e.Steps.Fetch()
		if err != nil {
			return err
		}
		e.emit(wire.SyncEvent{Kind: "fetched", Count: fetch.Applied})
		if e.Files != nil {
			if _, err := e.Files.Delete(); err != nil {
				return err
			}
		}
		if e.Thumbnails != nil {
			if _, err := e.Thumbnails.Delete(); err != nil {
				return err
			}
			if _, err := e.Thumbnails.Push(); err != nil {
				return err
			}
			if _, err := e.Thumbnails.Fetch(); err != nil {
				return err
			}
		}
		if e.Files != nil {
			if _, err := e.Files.Push(); err != nil {
				return err
			}
			if _, err := e.Files.Fetch(); err != nil {
				return err
			}
		}
		e.mu.Lock()
		again := e.syncAgain || push.HasMore
		e.mu.Unlock()
		if !again {
			return nil
		}
	}
}
