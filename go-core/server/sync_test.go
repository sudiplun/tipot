package server

import (
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"github.com/sudiplun/tipot-core/wire"
)

type syncBackend struct {
	mu       sync.Mutex
	pushed   map[string]int
	fetching func()
	active   atomic.Int32
	fetches  atomic.Int32
	failures atomic.Int32
	down     atomic.Bool
	overlap  atomic.Bool
}

func (b *syncBackend) count(table string) int {
	b.mu.Lock()
	defer b.mu.Unlock()
	return b.pushed[table]
}

func startSyncServer(t *testing.T, prepare func(core *Server)) (*Server, *syncBackend, string) {
	t.Helper()
	accounts := newFakeBackend(t)
	backend := &syncBackend{pushed: map[string]int{}}
	proxy := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if backend.down.Load() {
			backend.failures.Add(1)
			w.WriteHeader(503)
			return
		}
		switch r.URL.Path {
		case "/functions/v1/push_changes":
			var body struct {
				AllChanges []wire.TableChanges `json:"allChanges"`
			}
			json.NewDecoder(r.Body).Decode(&body)
			backend.mu.Lock()
			for _, batch := range body.AllChanges {
				backend.pushed[batch.Table] += len(batch.Changes)
			}
			backend.mu.Unlock()
		case "/functions/v1/fetch_changes":
			backend.fetches.Add(1)
			if backend.active.Add(1) > 1 {
				backend.overlap.Store(true)
			}
			defer backend.active.Add(-1)
			if backend.fetching != nil {
				backend.fetching()
			}
			io.WriteString(w, "{}")
		default:
			request, _ := http.NewRequest(r.Method, accounts.URL+r.URL.String(), r.Body)
			request.Header = r.Header.Clone()
			response, err := http.DefaultClient.Do(request)
			if err != nil {
				w.WriteHeader(502)
				return
			}
			defer response.Body.Close()
			w.WriteHeader(response.StatusCode)
			io.Copy(w, response.Body)
		}
	}))
	t.Cleanup(proxy.Close)
	core, err := New(Config{
		DBPath:      filepath.Join(t.TempDir(), "notes.db"),
		SupabaseURL: proxy.URL,
		SupabaseKey: "anon-key",
	})
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { core.Close() })
	if prepare != nil {
		prepare(core)
	}
	api := httptest.NewServer(core.Handler())
	t.Cleanup(api.Close)
	call(t, "POST", api.URL+"/v1/auth/signin", map[string]string{"email": "user@example.com", "password": "secret"})
	call(t, "POST", api.URL+"/v1/account/register", map[string]string{"deviceTitle": "Phone"})
	call(t, "POST", api.URL+"/v1/account/keys/access", nil)
	if _, step := call(t, "GET", api.URL+"/v1/account/step", nil); step["kind"] != "ready" {
		t.Fatalf("step = %v", step)
	}
	return core, backend, api.URL
}

func TestNotesCreatedBeforeSignInAreSynced(t *testing.T) {
	_, backend, api := startSyncServer(t, func(core *Server) {
		category, err := core.Notes.CreateCategory("Work", "")
		if err != nil {
			t.Fatal(err)
		}
		group, err := core.Notes.CreateGroup(category["id"].(string), "Monday", "")
		if err != nil {
			t.Fatal(err)
		}
		if _, err := core.Notes.CreateItem(group["id"].(string), "Buy milk", 0); err != nil {
			t.Fatal(err)
		}
	})
	for range 2 {
		if status, body := call(t, "POST", api+"/v1/sync/trigger", nil); status != 200 {
			t.Fatalf("sync = %d %v", status, body)
		}
	}
	for _, table := range wire.SyncTables {
		if count := backend.count(table); count != 1 {
			t.Fatalf("%s pushed %d times", table, count)
		}
	}
}

func TestOneSyncPushesEveryBatch(t *testing.T) {
	core, backend, api := startSyncServer(t, nil)
	category, _ := core.Notes.CreateCategory("Work", "")
	group, _ := core.Notes.CreateGroup(category["id"].(string), "Monday", "")
	for index := range 250 {
		if _, err := core.Notes.CreateItem(group["id"].(string), fmt.Sprintf("note %d", index), 0); err != nil {
			t.Fatal(err)
		}
	}
	if _, status := call(t, "GET", api+"/v1/sync/status", nil); status["pendingChanges"] != float64(252) {
		t.Fatalf("status before sync = %v", status)
	}
	call(t, "POST", api+"/v1/sync/trigger", nil)
	if count := backend.count("item"); count != 250 {
		t.Fatalf("pushed %d items", count)
	}
	if _, status := call(t, "GET", api+"/v1/sync/status", nil); status["pendingChanges"] != float64(0) {
		t.Fatalf("status after sync = %v", status)
	}
}

func TestSyncsDoNotOverlap(t *testing.T) {
	core, backend, _ := startSyncServer(t, nil)
	backend.fetching = func() { time.Sleep(20 * time.Millisecond) }
	var group sync.WaitGroup
	for range 6 {
		group.Add(1)
		go func() {
			defer group.Done()
			if _, err := core.runSyncOnce(); err != nil {
				t.Error(err)
			}
		}()
	}
	group.Wait()
	if backend.overlap.Load() {
		t.Fatal("two sync cycles ran at the same time")
	}
}

func TestSignOutWaitsForRunningSync(t *testing.T) {
	core, backend, api := startSyncServer(t, nil)
	started := make(chan struct{})
	release := make(chan struct{})
	backend.fetching = func() {
		close(started)
		<-release
	}
	synced := make(chan struct{})
	go func() {
		defer close(synced)
		_, _ = core.runSyncOnce()
	}()
	<-started
	signedOut := make(chan struct{})
	go func() {
		defer close(signedOut)
		call(t, "POST", api+"/v1/auth/signout", nil)
	}()
	select {
	case <-signedOut:
		t.Error("sign out finished while a sync was still writing")
	case <-time.After(100 * time.Millisecond):
	}
	close(release)
	<-synced
	<-signedOut
	if _, step := call(t, "GET", api+"/v1/account/step", nil); step["kind"] != "signed_out" {
		t.Fatalf("step = %v", step)
	}
	if _, ok, _ := core.Preferences.Get(wire.PrefLastChangesFetchedAt); ok {
		t.Fatal("the old account left a fetch cursor")
	}
	if core.lastStatus.LastSyncedAt != nil {
		t.Fatal("the old account left a sync status")
	}
}

func TestFailedSyncKeepsLastSyncedTime(t *testing.T) {
	core, _, api := startSyncServer(t, nil)
	call(t, "POST", api+"/v1/sync/trigger", nil)
	core.Gateway.Client.BaseURL = "http://127.0.0.1:1"
	if status, body := call(t, "POST", api+"/v1/sync/trigger", nil); status != 400 {
		t.Fatalf("sync = %d %v", status, body)
	}
	_, status := call(t, "GET", api+"/v1/sync/status", nil)
	if status["lastSyncedAt"] == nil || status["offline"] != true || status["error"] != nil {
		t.Fatalf("status = %v", status)
	}
}

func TestSignOutCanKeepNotes(t *testing.T) {
	core, backend, api := startSyncServer(t, nil)
	words, _, err := core.Account.CurrentAccessKeyWords()
	if err != nil || words == "" {
		t.Fatalf("access key: %v", err)
	}
	category, _ := core.Notes.CreateCategory("Work", "")
	group, _ := core.Notes.CreateGroup(category["id"].(string), "Monday", "")
	synced, _ := core.Notes.CreateItem(group["id"].(string), "synced", 0)
	call(t, "POST", api+"/v1/sync/trigger", nil)
	pending, _ := core.Notes.CreateItem(group["id"].(string), "pending", 0)
	core.Notes.CreateItem(group["id"].(string), "waiting", 0)
	call(t, "PUT", api+"/v1/lock", map[string]string{"pin": "123456"})
	before := backend.count("item")

	if status, body := call(t, "POST", api+"/v1/auth/signout", map[string]bool{"keepNotes": true}); status != 200 {
		t.Fatalf("signout = %d %v", status, body)
	}
	if _, step := call(t, "GET", api+"/v1/account/step", nil); step["kind"] != "signed_out" {
		t.Fatalf("step = %v", step)
	}
	if _, email := call(t, "GET", api+"/v1/account/email", nil); email["email"] != "" || email["keptEmail"] != "user@example.com" {
		t.Fatalf("email = %v", email)
	}
	if _, lock := call(t, "GET", api+"/v1/lock", nil); lock["enabled"] != true {
		t.Fatal("keeping notes turned the app lock off")
	}
	if _, ok := core.Notes.Session(); ok {
		t.Fatal("the encryption key was kept")
	}
	if row, err := core.Notes.UpdateItem(synced["id"].(string), "edited"); err != nil || row == nil {
		t.Fatalf("edit = %v %v", row, err)
	}
	if row, err := core.Notes.UpdateItem(pending["id"].(string), "pending edited"); err != nil || row == nil {
		t.Fatalf("edit = %v %v", row, err)
	}

	call(t, "POST", api+"/v1/auth/signin", map[string]string{"email": "user@example.com", "password": "secret"})
	call(t, "POST", api+"/v1/account/register", map[string]string{"deviceTitle": "Phone"})
	_, locked := call(t, "GET", api+"/v1/account/step", nil)
	call(t, "POST", api+"/v1/account/unlock/access-key", map[string]any{"words": words, "keys": locked["keys"]})
	if _, step := call(t, "GET", api+"/v1/account/step", nil); step["kind"] != "ready" {
		t.Fatalf("step = %v", step)
	}
	call(t, "POST", api+"/v1/sync/trigger", nil)
	if count := backend.count("item") - before; count != 3 {
		t.Fatalf("pushed %d items after signing in again", count)
	}
	var items int
	core.DB.DB().QueryRow("SELECT COUNT(*) FROM item WHERE text IN ('edited', 'pending edited', 'waiting')").Scan(&items)
	if items != 3 {
		t.Fatalf("%d items kept", items)
	}
}

func TestKeptNotesAreNotGivenToAnotherAccount(t *testing.T) {
	core, _, api := startSyncServer(t, nil)
	category, _ := core.Notes.CreateCategory("Work", "")
	call(t, "POST", api+"/v1/auth/signout", map[string]bool{"keepNotes": true})
	core.Preferences.Put(wire.PrefKeptAccount, "someone-else")
	call(t, "POST", api+"/v1/auth/signin", map[string]string{"email": "user@example.com", "password": "secret"})
	var count int
	core.DB.DB().QueryRow("SELECT COUNT(*) FROM category WHERE id = ?", category["id"]).Scan(&count)
	if count != 0 {
		t.Fatal("notes of one account moved to another")
	}
}
