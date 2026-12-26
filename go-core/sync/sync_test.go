package sync

import (
	"bytes"
	"encoding/base64"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"testing"
	"time"

	"github.com/sudiplun/tipot-core/crypto"
	"github.com/sudiplun/tipot-core/store"
	"github.com/sudiplun/tipot-core/supabase"
	"github.com/sudiplun/tipot-core/wire"
)

func openTestStore(t *testing.T) *store.Store {
	t.Helper()
	db, err := store.Open(filepath.Join(t.TempDir(), "notes.db"))
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { db.Close() })
	return db
}

type fakeRemoteSync struct {
	pushed   []wire.TableChanges
	response map[string][]json.RawMessage
	err      error
	onPush   func()
}

func (f *fakeRemoteSync) PushChanges(deviceID string, batches []wire.TableChanges) error {
	if f.onPush != nil {
		f.onPush()
	}
	if f.err != nil {
		return f.err
	}
	f.pushed = append(f.pushed, batches...)
	return nil
}

func (f *fakeRemoteSync) FetchChanges(deviceID, lastAt string) (map[string][]json.RawMessage, error) {
	if f.err != nil {
		return nil, f.err
	}
	if f.response == nil {
		return map[string][]json.RawMessage{}, nil
	}
	return f.response, nil
}

func enqueueForTest(t *testing.T, row map[string]any, table, masterKey, userID, deviceID string) wire.Change {
	t.Helper()
	enqueued, err := (&wire.Enqueuer{Crypto: crypto.New()}).Build(
		row, table, []byte(masterKey), userID, deviceID, wire.EnqueueOptions{},
	)
	if err != nil {
		t.Fatal(err)
	}
	return enqueued.Change
}

func TestMapSyncPushAndFetch(t *testing.T) {
	db := openTestStore(t)
	prefs := db.Preferences()
	masterKey := bytes.Repeat([]byte{0x40}, 32)
	masterKeyString := string(masterKey)

	change := enqueueForTest(t, map[string]any{
		"id":         "cat-1",
		"title":      "Work",
		"updated_at": json.Number("100"),
		"type":       json.Number("100000"),
	}, "category", masterKeyString, "user-1", "device-1")
	if err := db.UpsertChange(change); err != nil {
		t.Fatal(err)
	}
	remote := &fakeRemoteSync{}
	stepService := &MapSyncService{
		Crypto:      crypto.New(),
		Changes:     db,
		Remote:      remote,
		Preferences: prefs,
		Store:       db,
		UserID:      "user-1",
		DeviceID:    "device-1",
		MasterKey:   func() ([]byte, bool) { return masterKey, true },
		NowISO:      func() string { return "2026-01-01 00:00:00.000000+00" },
	}
	push, err := stepService.Push()
	if err != nil {
		t.Fatal(err)
	}
	if push.Pushed != 1 || len(remote.pushed) != 1 || remote.pushed[0].Table != "category" {
		t.Fatalf("unexpected push result: %+v, batches=%d", push, len(remote.pushed))
	}
	count, _ := db.CountChanges()
	if count != 0 {
		t.Fatalf("expected change queue to drain after push, got %d", count)
	}

	incoming := enqueueForTest(t, map[string]any{
		"id":         "cat-2",
		"title":      "Inbox",
		"updated_at": json.Number("200"),
		"thumbnail":  "AQID",
	}, "category", masterKeyString, "user-1", "device-2")
	raw, _ := json.Marshal(changeDataFrom(t, incoming, "user-1", "device-2"))
	remote.response = map[string][]json.RawMessage{"category": {raw}}
	fetch, err := stepService.Fetch()
	if err != nil {
		t.Fatal(err)
	}
	if fetch.Applied != 1 || fetch.Failed != 0 {
		t.Fatalf("unexpected fetch result: %+v", fetch)
	}
	exists, _ := db.RowExists("category", "cat-2")
	if !exists {
		t.Fatal("fetched row not applied")
	}
	tasks, _ := db.ChangesByType(wire.FetchThumbnail)
	if len(tasks) != 1 || tasks[0].ID != incoming.ID {
		t.Fatalf("expected fetch thumbnail task, got %+v", tasks)
	}
	if cursor, ok, _ := prefs.Get(wire.PrefLastChangesFetchedAt); !ok || cursor != "2026-01-01 00:00:00.000000+00" {
		t.Fatalf("cursor not updated: %q", cursor)
	}
}

func changeDataFrom(t *testing.T, change wire.Change, userID, deviceID string) map[string]any {
	t.Helper()
	data, err := wire.DecodeChangeData(change)
	if err != nil {
		t.Fatal(err)
	}
	data["server_at"] = "2026-01-01 00:00:00.000000+00"
	out := map[string]any{}
	for k, v := range data {
		out[k] = v
	}
	return out
}

func TestMapSyncPushFailureRevertsState(t *testing.T) {
	db := openTestStore(t)
	masterKey := bytes.Repeat([]byte{0x40}, 32)
	change := enqueueForTest(t, map[string]any{
		"id":         "cat-1",
		"title":      "Work",
		"updated_at": json.Number("100"),
	}, "category", string(masterKey), "user-1", "device-1")
	_ = db.UpsertChange(change)
	_ = db.ApplyServerRows([]store.ServerRow{{Table: "category", RowID: "cat-1", Row: map[string]any{"title": "Work", "updated_at": json.Number("100")}}})
	remote := &fakeRemoteSync{err: &RemoteSyncError{Status: 400, RemoteError: "Plan expired"}}
	service := &MapSyncService{
		Crypto: crypto.New(), Changes: db, Remote: remote, Preferences: db.Preferences(), Store: db,
		UserID: "user-1", DeviceID: "device-1",
		MasterKey: func() ([]byte, bool) { return masterKey, true },
	}
	if _, err := service.Push(); err == nil {
		t.Fatal("expected push error")
	}
	if value, ok, _ := db.Preferences().Get(wire.PrefHasValidPlan); !ok || value != "no" {
		t.Fatal("plan expiry not recorded")
	}
	if loaded, _ := db.GetChange(change.ID); loaded == nil {
		t.Fatal("change should remain queued after failed push")
	}
	var state int
	if err := db.DB().QueryRow("SELECT state FROM category WHERE id = 'cat-1'").Scan(&state); err != nil {
		t.Fatal(err)
	}
	if state != int(wire.SyncInitial) {
		t.Fatalf("row state should be reverted, got %d", state)
	}
}

func TestFetchCursorFollowsServerClock(t *testing.T) {
	serverNow := time.Date(2026, 1, 1, 12, 0, 0, 0, time.UTC)
	masterKey := bytes.Repeat([]byte{0x40}, 32)
	incoming := enqueueForTest(t, map[string]any{
		"id":         "cat-2",
		"title":      "Inbox",
		"updated_at": json.Number("200"),
	}, "category", string(masterKey), "user-1", "device-2")
	data := changeDataFrom(t, incoming, "user-1", "device-2")
	delete(data, "server_at")
	backend := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Date", serverNow.Format(http.TimeFormat))
		json.NewEncoder(w).Encode(map[string]any{"category": []any{data}})
	}))
	defer backend.Close()
	db := openTestStore(t)
	service := &MapSyncService{
		Crypto: crypto.New(), Changes: db, Preferences: db.Preferences(), Store: db,
		Remote:    &SupabaseRemoteSyncAPI{Client: supabase.New(backend.URL, "key", nil, nil)},
		UserID:    "user-1",
		DeviceID:  "device-1",
		MasterKey: func() ([]byte, bool) { return masterKey, true },
		NowISO:    func() string { return "2026-01-01 13:00:00.000000+00" },
	}
	if _, err := service.Fetch(); err != nil {
		t.Fatal(err)
	}
	cursor, ok, _ := db.Preferences().Get(wire.PrefLastChangesFetchedAt)
	if !ok || cursor >= wire.FormatCursor(serverNow) || cursor < wire.FormatCursor(serverNow.Add(-time.Minute)) {
		t.Fatalf("cursor should sit just before the server clock, got %q", cursor)
	}
}

func TestMapSyncPushKeepsEditMadeDuringPush(t *testing.T) {
	db := openTestStore(t)
	masterKey := bytes.Repeat([]byte{0x40}, 32)
	build := func(title, updatedAt string) wire.Change {
		return enqueueForTest(t, map[string]any{
			"id":         "cat-1",
			"title":      title,
			"updated_at": json.Number(updatedAt),
		}, "category", string(masterKey), "user-1", "device-1")
	}
	if err := db.UpsertChange(build("First", "100")); err != nil {
		t.Fatal(err)
	}
	edited := build("Second", "200")
	remote := &fakeRemoteSync{onPush: func() { _ = db.UpsertChange(edited) }}
	service := &MapSyncService{
		Crypto: crypto.New(), Changes: db, Remote: remote, Preferences: db.Preferences(), Store: db,
		UserID: "user-1", DeviceID: "device-1",
		MasterKey: func() ([]byte, bool) { return masterKey, true },
	}
	if _, err := service.Push(); err != nil {
		t.Fatal(err)
	}
	loaded, err := db.GetChange(edited.ID)
	if err != nil || loaded == nil || loaded.Data != edited.Data {
		t.Fatalf("edit made during push was dropped: %+v, %v", loaded, err)
	}
	remote.onPush = nil
	if _, err := service.Push(); err != nil {
		t.Fatal(err)
	}
	if count, _ := db.CountChanges(); count != 0 {
		t.Fatalf("queue should drain on the next push, got %d", count)
	}
}

type fakeFileRemote struct {
	rows     map[string]*FileRow
	storage  map[string][]byte
	onUpload func()
}

func newFakeFileRemote() *fakeFileRemote {
	return &fakeFileRemote{rows: map[string]*FileRow{}, storage: map[string][]byte{}}
}

func (f *fakeFileRemote) Upload(userID, fileName string, cipher []byte) error {
	if f.onUpload != nil {
		f.onUpload()
	}
	f.storage[userID+"/"+fileName] = append([]byte{}, cipher...)
	return nil
}

func (f *fakeFileRemote) FetchRow(id string) (*FileRow, error) {
	row, ok := f.rows[id]
	if !ok {
		return nil, nil
	}
	copyRow := *row
	return &copyRow, nil
}

func (f *fakeFileRemote) InsertRow(id, userID, keyCipher, keyNonce string, parts int, size int64) error {
	f.rows[id] = &FileRow{ID: id, KeyCipher: keyCipher, KeyNonce: keyNonce, Parts: parts, Size: size}
	return nil
}

func (f *fakeFileRemote) MarkUploaded(id string, uploadedAt int64, partsUploaded int) error {
	if row, ok := f.rows[id]; ok && row.UploadedAt == 0 {
		row.UploadedAt = uploadedAt
		row.PartsUploaded = partsUploaded
	}
	return nil
}

func (f *fakeFileRemote) SyncUploaded(id string, uploadedAt int64, partsUploaded int) error {
	if row, ok := f.rows[id]; ok && row.UploadedAt < uploadedAt {
		row.UploadedAt = uploadedAt
		row.PartsUploaded = partsUploaded
	}
	return nil
}

func (f *fakeFileRemote) DeleteStorageObject(userID, fileName string) error {
	delete(f.storage, userID+"/"+fileName)
	return nil
}

func (f *fakeFileRemote) DeleteRow(id string) error {
	delete(f.rows, id)
	return nil
}

func (f *fakeFileRemote) Download(userID, fileName string) ([]byte, error) {
	data, ok := f.storage[userID+"/"+fileName]
	if !ok {
		return nil, errors.New("not found")
	}
	return append([]byte{}, data...), nil
}

func TestFileServicePushAndFetch(t *testing.T) {
	db := openTestStore(t)
	dir := t.TempDir()
	masterKey := bytes.Repeat([]byte{0x41}, 32)
	plainPath := filepath.Join(dir, "note.bin")
	plain := []byte("secret file content")
	if err := os.WriteFile(plainPath, plain, 0o644); err != nil {
		t.Fatal(err)
	}
	_ = db.ApplyServerRows([]store.ServerRow{
		{Table: "category", RowID: "cat-1", Row: map[string]any{"title": "Work", "updated_at": json.Number("1")}},
		{Table: "itemgroup", RowID: "grp-1", Row: map[string]any{"category_id": "cat-1", "title": "G", "updated_at": json.Number("1")}},
		{Table: "item", RowID: "item-1", Row: map[string]any{"group_id": "grp-1", "text": "doc", "type": json.Number("140000"), "updated_at": json.Number("1")}},
	})
	remote := newFakeFileRemote()
	service := &FileService{
		Crypto: crypto.New(), Changes: db, Local: db, Remote: remote, Files: OSFileSystem{},
		MasterKey: func() ([]byte, bool) { return masterKey, true },
		NowMillis: func() int64 { return 500 },
	}
	change := wire.Change{
		ID: "user-1|item-1", Name: "item", Type: int(wire.PushFile),
		Map: strPtr(`{"path":"` + plainPath + `","name":"note.bin"}`),
	}
	if err := db.UpsertChange(change); err != nil {
		t.Fatal(err)
	}
	if _, err := service.Push(); err != nil {
		t.Fatal(err)
	}
	row := remote.rows["user-1|note.bin"]
	if row == nil || row.UploadedAt != 500 || row.PartsUploaded != 1 {
		t.Fatalf("upload did not complete: %+v", row)
	}
	if loaded, _ := db.GetChange(change.ID); loaded != nil {
		t.Fatal("push file change should be drained")
	}

	targetPath := filepath.Join(dir, "downloaded.bin")
	fetchChange := wire.Change{
		ID: "user-1|item-1", Name: "item", Type: int(wire.FetchFile),
		Map: strPtr(`{"path":"` + targetPath + `","name":"note.bin","size":19}`),
	}
	if err := db.UpsertChange(fetchChange); err != nil {
		t.Fatal(err)
	}
	fetched, err := service.Fetch()
	if err != nil {
		t.Fatal(err)
	}
	if fetched != 1 {
		t.Fatalf("expected 1 fetched file, got %d", fetched)
	}
	data, err := os.ReadFile(targetPath)
	if err != nil {
		t.Fatal(err)
	}
	if !bytes.Equal(data, plain) {
		t.Fatal("downloaded file content mismatch")
	}
	if loaded, _ := db.GetChange(fetchChange.ID); loaded != nil {
		t.Fatal("fetch file change should be drained")
	}
}

func TestFileServicePushKeepsEditMadeDuringUpload(t *testing.T) {
	db := openTestStore(t)
	masterKey := bytes.Repeat([]byte{0x41}, 32)
	path := filepath.Join(t.TempDir(), "note.bin")
	if err := os.WriteFile(path, []byte("content"), 0o644); err != nil {
		t.Fatal(err)
	}
	change := wire.Change{
		ID: "user-1|item-1", Name: "item", Data: `{"v":1}`, Type: int(wire.PushFile),
		Map: strPtr(`{"path":"` + path + `","name":"note.bin"}`),
	}
	if err := db.UpsertChange(change); err != nil {
		t.Fatal(err)
	}
	edited := change
	edited.Data = `{"v":2}`
	edited.Type = int(wire.PushMapFile)
	remote := newFakeFileRemote()
	remote.onUpload = func() { _ = db.UpsertChange(edited) }
	service := &FileService{
		Crypto: crypto.New(), Changes: db, Local: db, Remote: remote, Files: OSFileSystem{},
		MasterKey: func() ([]byte, bool) { return masterKey, true },
	}
	if _, err := service.Push(); err != nil {
		t.Fatal(err)
	}
	loaded, err := db.GetChange(change.ID)
	if err != nil || loaded == nil || loaded.Type != int(wire.PushMapFile) || loaded.Data != edited.Data {
		t.Fatalf("edit made during upload was dropped: %+v, %v", loaded, err)
	}
}

func TestFileSystemWriteCreatesMissingFolder(t *testing.T) {
	path := filepath.Join(t.TempDir(), "ntsmedia", "image", "photo.jpg")
	if err := (OSFileSystem{}).Write(path, []byte("photo")); err != nil {
		t.Fatal(err)
	}
	if data, err := os.ReadFile(path); err != nil || string(data) != "photo" {
		t.Fatalf("unexpected file: %q, %v", data, err)
	}
}

func TestFileServiceDownloadOnDemand(t *testing.T) {
	db := openTestStore(t)
	dir := t.TempDir()
	masterKey := bytes.Repeat([]byte{0x41}, 32)
	_ = db.ApplyServerRows([]store.ServerRow{
		{Table: "category", RowID: "cat-1", Row: map[string]any{"title": "Work", "updated_at": json.Number("1")}},
		{Table: "itemgroup", RowID: "grp-1", Row: map[string]any{"category_id": "cat-1", "title": "G", "updated_at": json.Number("1")}},
		{Table: "item", RowID: "item-1", Row: map[string]any{"group_id": "grp-1", "text": "doc", "type": json.Number("140000"), "updated_at": json.Number("1")}},
	})
	s := crypto.New()
	encrypted, err := s.EncryptFile([]byte("on demand"), nil)
	if err != nil {
		t.Fatal(err)
	}
	wrapped, err := s.EncryptBytes(encrypted.Key, masterKey)
	if err != nil {
		t.Fatal(err)
	}
	remote := newFakeFileRemote()
	remote.rows["user-1|file.bin"] = &FileRow{
		ID: "user-1|file.bin", UploadedAt: 10, Parts: 1,
		KeyCipher: base64.StdEncoding.EncodeToString(wrapped.Cipher),
		KeyNonce:  base64.StdEncoding.EncodeToString(wrapped.Nonce),
	}
	remote.storage["user-1/file.bin"] = encrypted.Cipher
	service := &FileService{
		Crypto: s, Changes: db, Local: db, Remote: remote, Files: OSFileSystem{},
		MasterKey: func() ([]byte, bool) { return masterKey, true },
	}
	target := filepath.Join(dir, "file.bin")
	if !service.DownloadOnDemand("user-1", "item-1", "file.bin", target) {
		t.Fatal("download on demand failed")
	}
	data, err := os.ReadFile(target)
	if err != nil || string(data) != "on demand" {
		t.Fatalf("unexpected file: %q, %v", data, err)
	}
}

type fakeThumbnailRemote struct {
	storage map[string][]byte
	keys    map[string]ThumbnailKeys
}

func (f *fakeThumbnailRemote) Upload(userID, rowID string, cipher []byte) error {
	f.storage[userID+"/"+rowID] = append([]byte{}, cipher...)
	return nil
}

func (f *fakeThumbnailRemote) UpsertKeys(changeID string, keys ThumbnailKeys) error {
	f.keys[changeID] = keys
	return nil
}

func (f *fakeThumbnailRemote) FetchKeys(changeID string) (*ThumbnailKeys, error) {
	keys, ok := f.keys[changeID]
	if !ok {
		return nil, nil
	}
	return &keys, nil
}

func (f *fakeThumbnailRemote) Download(userID, rowID string) ([]byte, error) {
	data, ok := f.storage[userID+"/"+rowID]
	if !ok {
		return nil, &ThumbnailNotFoundError{Path: userID + "/" + rowID}
	}
	return append([]byte{}, data...), nil
}

func (f *fakeThumbnailRemote) Delete(userID, rowID string) error {
	delete(f.storage, userID+"/"+rowID)
	return nil
}

func (f *fakeThumbnailRemote) DeleteKeys(changeID string) error {
	delete(f.keys, changeID)
	return nil
}

func TestThumbnailServicePushAndFetch(t *testing.T) {
	db := openTestStore(t)
	masterKey := bytes.Repeat([]byte{0x42}, 32)
	_ = db.ApplyServerRows([]store.ServerRow{{
		Table: "category", RowID: "cat-1",
		Row: map[string]any{"title": "Work", "updated_at": json.Number("1"), "thumbnail": "AQID"},
	}})
	remote := &fakeThumbnailRemote{storage: map[string][]byte{}, keys: map[string]ThumbnailKeys{}}
	service := &ThumbnailService{
		Crypto: crypto.New(), Changes: db, Local: db, Remote: remote,
		MasterKey: func() ([]byte, bool) { return masterKey, true },
	}
	change := wire.Change{ID: "user-1|cat-1", Name: "category", Type: int(wire.PushThumbnail)}
	if err := db.UpsertChange(change); err != nil {
		t.Fatal(err)
	}
	pushed, err := service.Push()
	if err != nil || pushed != 1 {
		t.Fatalf("push thumbnails: %d, %v", pushed, err)
	}
	if len(remote.storage["user-1/cat-1"]) == 0 || remote.keys[change.ID].KeyCipher == "" {
		t.Fatal("thumbnail not uploaded")
	}

	_, _ = db.DB().Exec("UPDATE category SET thumbnail = NULL WHERE id = 'cat-1'")
	fetchChange := wire.Change{ID: "user-1|cat-1", Name: "category", Type: int(wire.FetchThumbnail)}
	if err := db.UpsertChange(fetchChange); err != nil {
		t.Fatal(err)
	}
	fetched, err := service.Fetch()
	if err != nil || fetched != 1 {
		t.Fatalf("fetch thumbnails: %d, %v", fetched, err)
	}
	thumbnail, err := db.Thumbnail("category", "cat-1")
	if err != nil || !bytes.Equal(thumbnail, []byte{1, 2, 3}) {
		t.Fatalf("thumbnail not restored: %v, %v", thumbnail, err)
	}
}

type fakeSteps struct {
	pushErr  error
	fetchErr error
	pushed   int
	fetched  int
}

func (f *fakeSteps) Push() (PushResult, error) {
	if f.pushErr != nil {
		return PushResult{}, f.pushErr
	}
	return PushResult{Pushed: f.pushed}, nil
}

func (f *fakeSteps) Fetch() (FetchResult, error) {
	if f.fetchErr != nil {
		return FetchResult{}, f.fetchErr
	}
	return FetchResult{Applied: f.fetched}, nil
}

type fakeRealtime struct {
	started bool
	stopped bool
}

func (f *fakeRealtime) EnsureStarted() error {
	f.started = true
	return nil
}

func (f *fakeRealtime) Stop() error {
	f.stopped = true
	return nil
}

func TestEngineRunsCycleAndReportsStatus(t *testing.T) {
	db := openTestStore(t)
	realtime := &fakeRealtime{}
	engine := NewEngine()
	engine.Steps = &fakeSteps{pushed: 2, fetched: 3}
	engine.Realtime = realtime
	engine.Changes = db
	engine.Preferences = db.Preferences()
	engine.HasMasterKey = func() bool { return true }
	engine.NowMillis = func() int64 { return 777 }
	if err := engine.Start(SyncConfig{SupabaseURL: "http://example", SupabaseKey: "key"}); err != nil {
		t.Fatal(err)
	}
	if err := engine.TriggerSync(); err != nil {
		t.Fatal(err)
	}
	status := engine.Status()
	if status.Running || status.LastSyncedAt == nil || *status.LastSyncedAt != 777 || status.Error != nil {
		t.Fatalf("unexpected status: %+v", status)
	}
	if !realtime.started {
		t.Fatal("realtime not started")
	}
	events := []wire.SyncEvent{}
	for len(engine.Events) > 0 {
		events = append(events, <-engine.Events)
	}
	if len(events) != 2 || events[0].Kind != "pushed" || events[1].Kind != "fetched" {
		t.Fatalf("unexpected events: %+v", events)
	}
	if err := engine.Stop(); err != nil || !realtime.stopped {
		t.Fatal("engine stop failed")
	}
}

func TestEngineRecordsErrors(t *testing.T) {
	db := openTestStore(t)
	newEngine := func(steps MapSyncSteps) *Engine {
		engine := NewEngine()
		engine.Steps = steps
		engine.Changes = db
		engine.Preferences = db.Preferences()
		engine.HasMasterKey = func() bool { return true }
		return engine
	}
	remoteEngine := newEngine(&fakeSteps{pushErr: &RemoteSyncError{Status: 400, RemoteError: "Plan expired"}})
	_ = remoteEngine.TriggerSync()
	if status := remoteEngine.Status(); status.Error == nil || *status.Error != "Plan expired" || status.Offline {
		t.Fatalf("unexpected remote failure status: %+v", status)
	}
	networkEngine := newEngine(&fakeSteps{pushErr: errors.New("dial tcp: connection refused")})
	_ = networkEngine.TriggerSync()
	if status := networkEngine.Status(); status.Error != nil || !status.Offline {
		t.Fatalf("unexpected network failure status: %+v", status)
	}
	select {
	case event := <-networkEngine.Events:
		if event.Kind != "failed" || event.Reason != wire.NoInternetReason {
			t.Fatalf("unexpected failure event: %+v", event)
		}
	default:
		t.Fatal("missing failure event")
	}
}

func TestSplitChangeIDAndHelpers(t *testing.T) {
	user, row, ok := splitChangeID("user-1|row-1")
	if !ok || user != "user-1" || row != "row-1" {
		t.Fatal("split failed")
	}
	if _, _, ok := splitChangeID("bad"); ok {
		t.Fatal("bad id accepted")
	}
	if afterPipe("user-1|row-1") != "row-1" {
		t.Fatal("afterPipe failed")
	}
}

func strPtr(value string) *string {
	return &value
}
