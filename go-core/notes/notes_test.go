package notes

import (
	"bytes"
	"encoding/json"
	"path/filepath"
	"strings"
	"testing"

	"github.com/sudiplun/tipot-core/crypto"
	"github.com/sudiplun/tipot-core/store"
	"github.com/sudiplun/tipot-core/wire"
)

func newTestService(t *testing.T) (*Service, *store.Store, []byte) {
	t.Helper()
	db, err := store.Open(filepath.Join(t.TempDir(), "notes.db"))
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { db.Close() })
	masterKey := bytes.Repeat([]byte{0x40}, 32)
	prefs := db.Preferences()
	_ = prefs.Put(wire.PrefHasEncryptionKeys, "yes")
	service := &Service{
		DB:          db,
		Crypto:      crypto.New(),
		Preferences: prefs,
		Changes:     db,
		Session: func() (Session, bool) {
			return Session{UserID: "user-1", DeviceID: "device-1", MasterKey: masterKey}, true
		},
	}
	return service, db, masterKey
}

func decryptQueued(t *testing.T, db *store.Store, change *wire.Change, masterKey []byte) map[string]any {
	t.Helper()
	data, err := wire.DecodeChangeData(*change)
	if err != nil {
		t.Fatal(err)
	}
	plain, err := crypto.New().DecryptChange(crypto.ChangeCipher{
		CipherText:  data["cipher_text"].(string),
		CipherNonce: data["cipher_nonce"].(string),
		KeyCipher:   data["key_cipher"].(string),
		KeyNonce:    data["key_nonce"].(string),
	}, masterKey)
	if err != nil {
		t.Fatal(err)
	}
	row, err := wire.DecodeRow(plain)
	if err != nil {
		t.Fatal(err)
	}
	return row
}

func TestCategoryGroupItemCrudEnqueuesChanges(t *testing.T) {
	service, db, masterKey := newTestService(t)
	category, err := service.CreateCategory("Work", "")
	if err != nil {
		t.Fatal(err)
	}
	categoryID := category["id"].(string)
	if category["title"] != "Work" || category["color"] == "" {
		t.Fatalf("unexpected category: %v", category)
	}
	change, _ := db.GetChange("user-1|" + categoryID)
	if change == nil || change.Name != "category" || change.Type != int(wire.PushMap) {
		t.Fatalf("category change not queued: %+v", change)
	}
	plain := decryptQueued(t, db, change, masterKey)
	if plain["table"] != "category" || plain["title"] != "Work" {
		t.Fatalf("unexpected plaintext: %v", plain)
	}

	group, err := service.CreateGroup(categoryID, "Monday", "")
	if err != nil {
		t.Fatal(err)
	}
	groupID := group["id"].(string)
	if group["category_id"] != categoryID {
		t.Fatalf("unexpected group: %v", group)
	}

	item, err := service.CreateItem(groupID, "Buy milk", int(wire.ItemTypeText))
	if err != nil {
		t.Fatal(err)
	}
	itemID := item["id"].(string)
	if item["text"] != "Buy milk" || wire.NumberToInt(item["type"], 0) != int(wire.ItemTypeText) {
		t.Fatalf("unexpected item: %v", item)
	}
	itemChange, _ := db.GetChange("user-1|" + itemID)
	if itemChange == nil || itemChange.Name != "item" {
		t.Fatal("item change not queued")
	}
	plain = decryptQueued(t, db, itemChange, masterKey)
	if plain["table"] != "item" || plain["text"] != "Buy milk" {
		t.Fatalf("unexpected item plaintext: %v", plain)
	}

	updated, err := service.UpdateItem(itemID, "Buy oat milk")
	if err != nil || updated["text"] != "Buy oat milk" {
		t.Fatalf("update item: %v, %v", updated, err)
	}
	starred, err := service.SetItemStarred(itemID, true)
	if err != nil || wire.NumberToInt(starred["starred"], 0) != 1 {
		t.Fatal("star item failed")
	}
	completed, err := service.SetItemCompleted(itemID, true)
	if err != nil || wire.NumberToInt(completed["type"], 0) != int(wire.ItemTypeCompletedTask) {
		t.Fatal("complete item failed")
	}
	items, err := service.Items(groupID)
	if err != nil || len(items) != 1 || wire.NumberToInt(items[0]["starred"], 0) != 1 {
		t.Fatalf("list items: %v, %v", items, err)
	}
	starredItems, _ := service.StarredItems()
	if len(starredItems) != 1 {
		t.Fatal("starred list failed")
	}
	found, err := service.Search("oat")
	if err != nil || len(found) != 1 {
		t.Fatalf("search failed: %v, %v", found, err)
	}

	archived, err := service.ArchiveItem(itemID)
	if err != nil || wire.NumberToLong(archived["archived_at"], 0) == 0 {
		t.Fatal("archive item failed")
	}
	if items, _ := service.Items(groupID); len(items) != 0 {
		t.Fatal("archived item still visible")
	}
	trash, _ := service.ArchivedItems()
	if len(trash) != 1 {
		t.Fatal("archived item missing from trash")
	}
	if _, err := service.RestoreItem(itemID); err != nil {
		t.Fatal(err)
	}
	if items, _ := service.Items(groupID); len(items) != 1 {
		t.Fatal("restored item not visible")
	}

	archivedGroup, err := service.ArchiveGroup(groupID)
	if err != nil || wire.NumberToLong(archivedGroup["archived_at"], 0) == 0 {
		t.Fatal("archive group failed")
	}
	if groups, _ := service.Groups(categoryID); len(groups) != 0 {
		t.Fatal("archived group still visible")
	}
	if _, err := service.RestoreGroup(groupID); err != nil {
		t.Fatal(err)
	}

	archivedCategory, err := service.ArchiveCategory(categoryID)
	if err != nil || wire.NumberToLong(archivedCategory["archived_at"], 0) == 0 {
		t.Fatal("archive category failed")
	}
	if categories, _ := service.Categories(); len(categories) != 0 {
		t.Fatal("archived category still visible")
	}
	if _, err := service.RestoreCategory(categoryID); err != nil {
		t.Fatal(err)
	}
	if categories, _ := service.Categories(); len(categories) != 1 {
		t.Fatal("restored category not visible")
	}
}

func TestDeleteCascadeQueuesDeletes(t *testing.T) {
	service, db, masterKey := newTestService(t)
	category, _ := service.CreateCategory("Work", "")
	categoryID := category["id"].(string)
	group, _ := service.CreateGroup(categoryID, "Monday", "")
	groupID := group["id"].(string)
	item, _ := service.CreateItem(groupID, "Buy milk", int(wire.ItemTypeText))
	itemID := item["id"].(string)
	_ = db.DeleteAllChanges()

	deleted, err := service.DeleteCategoryCascade(categoryID)
	if err != nil || !deleted {
		t.Fatalf("delete cascade: %v, %v", deleted, err)
	}
	if groups, _ := service.Groups(categoryID); len(groups) != 0 {
		t.Fatal("groups not deleted")
	}
	if items, _ := service.Items(groupID); len(items) != 0 {
		t.Fatal("items not deleted")
	}
	for _, id := range []string{itemID, groupID, categoryID} {
		change, _ := db.GetChange("user-1|" + id)
		if change == nil {
			t.Fatalf("delete change missing for %s", id)
		}
		plain := decryptQueued(t, db, change, masterKey)
		if wire.NumberToInt(plain["deleted"], 0) != DeleteTask {
			t.Fatalf("delete flag missing for %s: %v", id, plain)
		}
	}
}

func TestDeleteDndCategoryIsRejected(t *testing.T) {
	service, _, _ := newTestService(t)
	_, _ = service.CreateCategory("Work", "")
	_, _ = service.DB.DB().Exec(
		"INSERT INTO category(id, profile_id, title, color, position, archived_at, at, state, updated_at, thumbnail) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
		"dnd-1", nil, DndTitle, ColorFor(0), 0, 0, 1, 0, 1, nil,
	)
	if deleted, err := service.DeleteCategoryCascade("dnd-1"); err != nil || deleted {
		t.Fatal("DND category must not be deleted")
	}
	if archived, err := service.ArchiveCategory("dnd-1"); err != nil || archived != nil {
		t.Fatal("DND category must not be archived")
	}
	dndGroup, err := service.CreateGroup("dnd-1", "Notes", "")
	if err != nil {
		t.Fatal(err)
	}
	if wire.NumberToInt(dndGroup["position"], 0) >= 0 {
		t.Fatalf("DND group should be placed at top, got %v", dndGroup["position"])
	}
}

func TestValidationAndQueuedPayload(t *testing.T) {
	service, db, _ := newTestService(t)
	if _, err := service.CreateCategory("  ", ""); err == nil {
		t.Fatal("empty category title accepted")
	}
	if _, err := service.CreateItem("missing", "text", 0); err == nil {
		t.Fatal("item in missing group accepted")
	}
	category, _ := service.CreateCategory("Work", "")
	group, _ := service.CreateGroup(category["id"].(string), "G", "")
	item, _ := service.CreateItem(group["id"].(string), "note", 0)
	change, _ := db.GetChange("user-1|" + item["id"].(string))
	data, _ := wire.DecodeChangeData(*change)
	encoded, _ := json.Marshal(data)
	if len(encoded) == 0 {
		t.Fatal("change data missing")
	}
}

func TestStarterContentStaysLocalUntilUsed(t *testing.T) {
	service, db, _ := newTestService(t)
	if _, err := service.SeedDefaults(); err != nil {
		t.Fatal(err)
	}
	if err := service.QueueLocalContent(); err != nil {
		t.Fatal(err)
	}
	if count, _ := db.CountChanges(); count != 0 {
		t.Fatalf("untouched starter content queued %d changes", count)
	}
	var groupID, categoryID string
	if err := db.DB().QueryRow("SELECT id, category_id FROM itemgroup WHERE title = 'Fitness'").Scan(&groupID, &categoryID); err != nil {
		t.Fatal(err)
	}
	item, err := service.CreateItem(groupID, "Stretch", 0)
	if err != nil {
		t.Fatal(err)
	}
	for _, id := range []string{item["id"].(string), groupID, categoryID} {
		if change, _ := db.GetChange("user-1|" + id); change == nil {
			t.Fatalf("row %s was not queued", id)
		}
	}
	if count, _ := db.CountChanges(); count != 3 {
		t.Fatalf("queued %d changes", count)
	}
}

func TestQueueLocalContentKeepsPendingChanges(t *testing.T) {
	service, db, _ := newTestService(t)
	category, err := service.CreateCategory("Work", "")
	if err != nil {
		t.Fatal(err)
	}
	changeID := "user-1|" + category["id"].(string)
	before, _ := db.GetChange(changeID)
	if err := service.QueueLocalContent(); err != nil {
		t.Fatal(err)
	}
	after, _ := db.GetChange(changeID)
	if after == nil || after.Data != before.Data {
		t.Fatal("pending change was replaced")
	}
}

func TestNewGroupsGoOnTop(t *testing.T) {
	service, _, _ := newTestService(t)
	category, err := service.CreateCategory("Work", "")
	if err != nil {
		t.Fatal(err)
	}
	id := category["id"].(string)
	var ids []string
	for _, title := range []string{"first", "second"} {
		group, err := service.CreateGroup(id, title, "")
		if err != nil {
			t.Fatal(err)
		}
		ids = append(ids, group["id"].(string))
	}
	if err := service.Reorder("group", ids); err != nil {
		t.Fatal(err)
	}
	if _, err := service.CreateGroup(id, "third", ""); err != nil {
		t.Fatal(err)
	}
	groups, err := service.Groups(id)
	if err != nil {
		t.Fatal(err)
	}
	var titles []string
	for _, group := range groups {
		titles = append(titles, group["title"].(string))
	}
	if strings.Join(titles, " ") != "third first second" {
		t.Fatalf("order is %v", titles)
	}
}
