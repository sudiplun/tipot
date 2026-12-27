package server

import (
	"testing"
	"time"

	"github.com/sudiplun/tipot-core/wire"
)

var fastAutoSync = autoSyncTiming{
	tick:     5 * time.Millisecond,
	quiet:    20 * time.Millisecond,
	gap:      40 * time.Millisecond,
	interval: time.Hour,
}

func waitFor(t *testing.T, what string, done func() bool) {
	t.Helper()
	deadline := time.Now().Add(5 * time.Second)
	for !done() {
		if time.Now().After(deadline) {
			t.Fatalf("timed out: %s", what)
		}
		time.Sleep(5 * time.Millisecond)
	}
}

func synced(core *Server) bool {
	core.mu.Lock()
	defer core.mu.Unlock()
	return core.lastStatus.LastSyncedAt != nil && !core.lastStatus.Running
}

func TestAutoSyncPushesEditsAndRests(t *testing.T) {
	core, backend, _ := startSyncServer(t, nil)
	defer core.startAutoSync(fastAutoSync)()
	waitFor(t, "first sync", func() bool { return synced(core) && backend.fetches.Load() == 1 })

	category, err := core.Notes.CreateCategory("Work", "")
	if err != nil {
		t.Fatal(err)
	}
	waitFor(t, "new category", func() bool { return backend.count("category") == 1 })
	if _, err := core.Notes.UpdateCategory(category["id"].(string), "Home", "#ffffff"); err != nil {
		t.Fatal(err)
	}
	waitFor(t, "edited category", func() bool { return backend.count("category") == 2 })

	time.Sleep(60 * time.Millisecond)
	before := backend.fetches.Load()
	time.Sleep(300 * time.Millisecond)
	if after := backend.fetches.Load(); after != before {
		t.Fatalf("synced %d more times without an edit", after-before)
	}
}

func TestAutoSyncFetchesOnInterval(t *testing.T) {
	core, backend, _ := startSyncServer(t, nil)
	timing := fastAutoSync
	timing.interval = 50 * time.Millisecond
	defer core.startAutoSync(timing)()
	waitFor(t, "repeated syncs", func() bool { return backend.fetches.Load() >= 3 })
}

func TestAutoSyncRetriesAfterFailure(t *testing.T) {
	core, backend, _ := startSyncServer(t, nil)
	backend.down.Store(true)
	timing := fastAutoSync
	timing.interval = 50 * time.Millisecond
	defer core.startAutoSync(timing)()
	if _, err := core.Notes.CreateCategory("Work", ""); err != nil {
		t.Fatal(err)
	}
	waitFor(t, "failed syncs", func() bool { return backend.failures.Load() >= 2 })
	if synced(core) || backend.count("category") != 0 {
		t.Fatal("synced while the server was down")
	}
	backend.down.Store(false)
	waitFor(t, "sync after recovery", func() bool { return synced(core) && backend.count("category") == 1 })
}

func TestAutoSyncStopsWhenSignedOutAndResumes(t *testing.T) {
	core, backend, api := startSyncServer(t, nil)
	timing := fastAutoSync
	timing.interval = 30 * time.Millisecond
	stop := core.startAutoSync(timing)
	waitFor(t, "first sync", func() bool { return synced(core) })
	_, key := call(t, "GET", api+"/v1/account/access-key", nil)
	call(t, "POST", api+"/v1/auth/signout", nil)
	before := backend.fetches.Load()
	time.Sleep(200 * time.Millisecond)
	if after := backend.fetches.Load(); after != before {
		t.Fatalf("synced %d times while signed out", after-before)
	}
	call(t, "POST", api+"/v1/auth/signin", map[string]string{"email": "user@example.com", "password": "secret"})
	call(t, "POST", api+"/v1/account/register", map[string]string{"deviceTitle": "Phone"})
	_, locked := call(t, "GET", api+"/v1/account/step", nil)
	call(t, "POST", api+"/v1/account/unlock/access-key", map[string]any{"words": key["words"], "keys": locked["keys"]})
	if _, step := call(t, "GET", api+"/v1/account/step", nil); step["kind"] != "ready" {
		t.Fatalf("step after signing in again = %v", step)
	}
	waitFor(t, "sync after signing in again", func() bool { return backend.fetches.Load() > before })
	stop()
	before = backend.fetches.Load()
	time.Sleep(100 * time.Millisecond)
	if after := backend.fetches.Load(); after != before {
		t.Fatal("synced after stop")
	}
}

func TestStoppingAutoSyncDoesNotHang(t *testing.T) {
	core, backend, _ := startSyncServer(t, nil)
	started := make(chan struct{}, 1)
	backend.fetching = func() {
		select {
		case started <- struct{}{}:
		default:
		}
		time.Sleep(100 * time.Millisecond)
	}
	stop := core.startAutoSync(fastAutoSync)
	<-started
	begin := time.Now()
	stop()
	if elapsed := time.Since(begin); elapsed > 3*time.Second {
		t.Fatalf("stop took %s", elapsed)
	}
}

func TestSyncIntervalReadsThePreference(t *testing.T) {
	core, _, api := startSyncServer(t, nil)
	if got := core.syncInterval(time.Minute); got != time.Minute {
		t.Fatalf("default = %s", got)
	}
	for value, want := range map[string]time.Duration{
		"45":     45 * time.Second,
		"1":      minSyncInterval,
		"999999": maxSyncInterval,
		"often":  time.Minute,
	} {
		call(t, "PUT", api+"/v1/preferences/"+wire.PrefSyncInterval, map[string]string{"value": value})
		if got := core.syncInterval(time.Minute); got != want {
			t.Fatalf("%q = %s, want %s", value, got, want)
		}
	}
}

func TestLongSyncIntervalStillRetriesAfterFailure(t *testing.T) {
	core, backend, _ := startSyncServer(t, nil)
	core.Preferences.Put(wire.PrefSyncInterval, "3600")
	timing := fastAutoSync
	timing.interval = 50 * time.Millisecond
	defer core.startAutoSync(timing)()
	waitFor(t, "first sync", func() bool { return synced(core) })
	time.Sleep(60 * time.Millisecond)
	before := backend.fetches.Load()
	time.Sleep(300 * time.Millisecond)
	if after := backend.fetches.Load(); after != before {
		t.Fatalf("synced %d times before the chosen interval", after-before)
	}
	backend.down.Store(true)
	if _, err := core.Notes.CreateCategory("Work", ""); err != nil {
		t.Fatal(err)
	}
	waitFor(t, "failed syncs", func() bool { return backend.failures.Load() >= 2 })
	backend.down.Store(false)
	waitFor(t, "sync after recovery", func() bool { return backend.count("category") == 1 })
}
