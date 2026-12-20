package notes

import (
	"encoding/json"
	"strings"
	"testing"

	"github.com/sudiplun/tipot-core/wire"
)

func TestCreateItemFullReplyAndUpdate(t *testing.T) {
	service, db, _ := newTestService(t)
	category, _ := service.CreateCategory("Work", "")
	group, _ := service.CreateGroup(category["id"].(string), "Monday", "")
	groupID := group["id"].(string)
	item, err := service.CreateItemFull(groupID, "Buy milk", int(wire.ItemTypeTask), "", map[string]any{"id": "parent-1", "text": "list", "type": int(wire.ItemTypeText)})
	if err != nil {
		t.Fatal(err)
	}
	itemID := item["id"].(string)
	if !strings.Contains(item["data"].(string), "reply_to") {
		t.Fatalf("reply not attached: %v", item["data"])
	}
	text := "Buy milk and bread"
	data := `{"path":"/tmp/a.png","name":"a.png"}`
	newType := int(wire.ItemTypeText)
	updated, err := service.UpdateItemFull(itemID, &text, &data, &newType, nil)
	if err != nil {
		t.Fatal(err)
	}
	if updated["text"] != text || updated["data"] != data || updated["type"] != int64(newType) {
		t.Fatalf("unexpected update: %v", updated)
	}
	other, _ := service.CreateGroup(category["id"].(string), "Tuesday", "")
	if _, err := service.MoveItem(itemID, other["id"].(string)); err != nil {
		t.Fatal(err)
	}
	moved, _, _ := service.getItem(itemID)
	if moved["group_id"] != other["id"].(string) {
		t.Fatalf("move failed: %v", moved)
	}
	if _, err := service.SetItemType(itemID, int(wire.ItemTypeCompletedTask)); err != nil {
		t.Fatal(err)
	}
	typed, _, _ := service.getItem(itemID)
	if typed["type"] != int64(wire.ItemTypeCompletedTask) {
		t.Fatalf("type change failed: %v", typed)
	}
	recent, err := service.RecentItems(10)
	if err != nil || len(recent) == 0 {
		t.Fatalf("recent = %v %v", recent, err)
	}
	change, _ := db.GetChange("user-1|" + itemID)
	if change == nil {
		t.Fatal("item change missing")
	}
}

func TestDndGroupAndCreateMediaItem(t *testing.T) {
	service, db, _ := newTestService(t)
	dndID, err := service.DndCategoryID()
	if err != nil || dndID == "" {
		t.Fatalf("dnd id = %q %v", dndID, err)
	}
	group, err := service.CreateGroup("", "Inbox", "")
	if err != nil {
		t.Fatal(err)
	}
	if group["category_id"] != dndID {
		t.Fatalf("dnd group category = %v", group["category_id"])
	}
	groupID := group["id"].(string)
	item, err := service.CreateMediaItem(groupID, "document", "abc.pdf", "application/pdf", "My file", "/tmp/abc.pdf", 123, nil, "", nil, nil)
	if err != nil {
		t.Fatal(err)
	}
	if item["type"] != int64(wire.ItemTypeDocument) || item["text"] != "DND|#document|abc.pdf" {
		t.Fatalf("unexpected media item: %v", item)
	}
	var data map[string]any
	if err := json.Unmarshal([]byte(item["data"].(string)), &data); err != nil {
		t.Fatal(err)
	}
	if data["path"] != "/tmp/abc.pdf" || data["title"] != "My file" {
		t.Fatalf("media data = %v", data)
	}
	var count int
	if err := db.DB().QueryRow("SELECT COUNT(*) FROM itemfile WHERE id = ?", item["id"]).Scan(&count); err != nil || count != 1 {
		t.Fatalf("itemfile count = %d %v", count, err)
	}
	change, _ := db.GetChange("user-1|" + item["id"].(string))
	if change == nil || change.Type != int(wire.PushMapFile) {
		t.Fatalf("media change = %+v", change)
	}
}

func TestReorderUpdatesPositions(t *testing.T) {
	service, _, _ := newTestService(t)
	first, _ := service.CreateCategory("One", "")
	second, _ := service.CreateCategory("Two", "")
	if err := service.Reorder("category", []string{second["id"].(string), first["id"].(string)}); err != nil {
		t.Fatal(err)
	}
	categories, _ := service.Categories()
	if len(categories) != 2 || categories[0]["id"] != second["id"] {
		t.Fatalf("order = %v", categories)
	}
}
