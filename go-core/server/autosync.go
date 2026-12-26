package server

import (
	"time"
)

const autoSyncStopTimeout = 5 * time.Second

type autoSyncTiming struct {
	tick     time.Duration
	quiet    time.Duration
	gap      time.Duration
	interval time.Duration
}

var defaultAutoSyncTiming = autoSyncTiming{
	tick:     time.Second,
	quiet:    2 * time.Second,
	gap:      8 * time.Second,
	interval: time.Minute,
}

func (s *Server) StartAutoSync() func() {
	return s.startAutoSync(defaultAutoSyncTiming)
}

func (s *Server) startAutoSync(timing autoSyncTiming) func() {
	quit := make(chan struct{})
	done := make(chan struct{})
	go func() {
		defer close(done)
		s.autoSyncLoop(timing, quit)
	}()
	return func() {
		s.syncPauses.Add(1)
		close(quit)
		select {
		case <-done:
		case <-time.After(autoSyncStopTimeout):
		}
	}
}

func (s *Server) autoSyncLoop(timing autoSyncTiming, quit <-chan struct{}) {
	ticker := time.NewTicker(timing.tick)
	defer ticker.Stop()
	user := ""
	syncedEdits := int64(0)
	seenEdits := int64(0)
	var editedAt, startedAt time.Time
	for {
		select {
		case <-quit:
			return
		case now := <-ticker.C:
			session, ready := s.Notes.Session()
			if !ready || !s.Gateway.Client.Configured() {
				user = ""
				continue
			}
			edits := s.edits.Load()
			if edits != seenEdits {
				seenEdits = edits
				editedAt = now
			}
			since := now.Sub(startedAt)
			due := session.UserID != user || since >= timing.interval ||
				(edits != syncedEdits && since >= timing.gap && now.Sub(editedAt) >= timing.quiet)
			if !due {
				continue
			}
			user = session.UserID
			syncedEdits = edits
			startedAt = now
			_, _ = s.runSyncOnce()
		}
	}
}
