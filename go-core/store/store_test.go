package store

import (
	"encoding/json"
	"path/filepath"
	"testing"

	"github.com/sudiplun/tipot-core/wire"
)

func openTestStore(t *testing.T) *Store {
	t.Helper()
	s, err := Open(filepath.Join(t.TempDir(), "notes.db"))
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { s.Close() })
	return s
}

func TestPreferencesAndSettings(t *testing.T) {
	s := openTestStore(t)
	if _, ok, err := s.GetPreference("missing"); err != nil || ok {
		t.Fatal("missing preference should be absent")
	}
	if err := s.PutPreference("device_id", "d1"); err != nil {
		t.Fatal(err)
	}
	if value, ok, _ := s.GetPreference("device_id"); !ok || value != "d1" {
		t.Fatal("preference round trip failed")
	}
	if err := s.DeletePreference("device_id"); err != nil {
		t.Fatal(err)
	}
	if _, ok, _ := s.GetPreference("device_id"); ok {
		t.Fatal("preference not deleted")
	}
	if err := s.PutSetting("theme", "dark"); err != nil {
		t.Fatal(err)
	}
	if err := s.PutSetting("theme", "light"); err != nil {
		t.Fatal(err)
	}
	if value, ok, _ := s.GetSetting("theme"); !ok || value != "light" {
		t.Fatal("setting update failed")
	}
	if err := s.PutSetting("sync_enabled", "yes"); err != nil {
		t.Fatal(err)
	}
	if enabled, err := s.GetBoolSetting("sync_enabled", false); err != nil || !enabled {
		t.Fatal("bool setting failed")
	}
}

func TestChangeQueueLifecycle(t *testing.T) {
	s := openTestStore(t)
	thumbnail := "AQID"
	change := wire.Change{
		ID:        "u1|row1",
		Name:      "category",
		Data:      `{"id":"u1|row1"}`,
		Type:      int(wire.PushMap),
		Thumbnail: &thumbnail,
	}
	if err := s.UpsertChange(change); err != nil {
		t.Fatal(err)
	}
	count, err := s.CountChanges()
	if err != nil || count != 1 {
		t.Fatalf("count = %d, err = %v", count, err)
	}
	loaded, err := s.GetChange("u1|row1")
	if err != nil || loaded == nil || loaded.Type != int(wire.PushMap) {
		t.Fatal("get change failed")
	}
	if err := s.UpdateChangeType("u1|row1", wire.PushFile); err != nil {
		t.Fatal(err)
	}
	byType, err := s.ChangesByType(wire.PushFile)
	if err != nil || len(byType) != 1 {
		t.Fatal("by type failed")
	}
	if err := s.ApplyServerRows([]ServerRow{{
		Table: "category",
		RowID: "cat-1",
		Row: map[string]any{
			"title":      "Work",
			"updated_at": json.Number("10"),
		},
	}}); err != nil {
		t.Fatal(err)
	}
	next := wire.Delete
	if err := s.AdvanceAll([]ChangeAdvance{{
		ID:        "u1|row1",
		Data:      change.Data,
		Type:      int(wire.PushFile),
		Table:     "category",
		RowID:     "row1",
		NextType:  &next,
		NextState: wire.SyncUploaded,
	}}); err != nil {
		t.Fatal(err)
	}
	if loaded, _ := s.GetChange("u1|row1"); loaded == nil || loaded.Type != int(wire.Delete) {
		t.Fatal("advance failed")
	}
	nextNone := (*wire.SyncChangeTask)(nil)
	_ = nextNone
	updates := []RowStateUpdate{{Table: "category", RowID: "cat-1", State: wire.SyncUploading}}
	if err := s.SetRowStates(updates); err != nil {
		t.Fatal(err)
	}
	if got, _ := s.Thumbnail("category", "cat-1"); got != nil {
		t.Fatal("unexpected thumbnail")
	}
}

func TestServerRowsUpsertAndCascade(t *testing.T) {
	s := openTestStore(t)
	rows := []ServerRow{
		{Table: "category", RowID: "cat-1", Row: map[string]any{
			"title":      "Work",
			"updated_at": json.Number("100"),
			"thumbnail":  "AQID",
		}},
		{Table: "itemgroup", RowID: "grp-1", Row: map[string]any{
			"category_id": "cat-1",
			"title":       "Monday",
			"updated_at":  json.Number("100"),
		}},
		{Table: "item", RowID: "item-1", Row: map[string]any{
			"group_id":   "grp-1",
			"text":       "hello",
			"type":       json.Number("100000"),
			"updated_at": json.Number("100"),
		}},
	}
	if err := s.ApplyServerRows(rows); err != nil {
		t.Fatal(err)
	}
	if exists, _ := s.RowExists("item", "item-1"); !exists {
		t.Fatal("item not inserted")
	}
	if thumbnail, err := s.Thumbnail("category", "cat-1"); err != nil || string(thumbnail) != "\x01\x02\x03" {
		t.Fatal("category thumbnail not stored")
	}
	if updated, err := s.UpdatedAt("item", "item-1"); err != nil || updated == nil || *updated != 100 {
		t.Fatal("updated_at not stored")
	}
	rows[2].Row["text"] = "stale"
	rows[2].Row["updated_at"] = json.Number("50")
	if err := s.ApplyServerRows(rows[2:3]); err != nil {
		t.Fatal(err)
	}
	if data, _ := s.LocalData("item", "item-1"); data != nil {
		t.Fatal("item should have no data map")
	}
	if err := s.DeleteFromServer("category", "cat-1"); err != nil {
		t.Fatal(err)
	}
	if exists, _ := s.RowExists("item", "item-1"); exists {
		t.Fatal("item should be deleted with category")
	}
	if exists, _ := s.RowExists("itemgroup", "grp-1"); exists {
		t.Fatal("group should be deleted with category")
	}
}

func TestFileRows(t *testing.T) {
	s := openTestStore(t)
	change := wire.Change{ID: "u1|item-1", Name: "item", Data: "{}", Type: int(wire.PushMapFile)}
	if err := s.UpsertChange(change); err != nil {
		t.Fatal(err)
	}
	row := FileRow{
		ID:            "u1|file.bin",
		ChangeID:      "u1|item-1",
		Path:          "/tmp/file.bin",
		Size:          42,
		KeyCipher:     "kc",
		KeyNonce:      "kn",
		Parts:         1,
		PartsUploaded: 0,
		UploadedAt:    0,
	}
	if err := s.InsertFile(row); err != nil {
		t.Fatal(err)
	}
	pending, err := s.PendingUploads()
	if err != nil || len(pending) != 1 || pending[0].ID != row.ID {
		t.Fatal("pending uploads failed")
	}
	row.PartsUploaded = 1
	row.UploadedAt = 123
	if err := s.UpdateFile(row); err != nil {
		t.Fatal(err)
	}
	completed, err := s.CompletedUploads()
	if err != nil || len(completed) != 1 {
		t.Fatal("completed uploads failed")
	}
	if loaded, _ := s.GetFile(row.ID); loaded == nil || loaded.UploadedAt != 123 {
		t.Fatal("get file failed")
	}
	if err := s.DeleteFile(row.ID); err != nil {
		t.Fatal(err)
	}
	if loaded, _ := s.GetFile(row.ID); loaded != nil {
		t.Fatal("file not deleted")
	}
}
