package server

import (
	"bufio"
	"context"
	"encoding/json"
	"net"
	"path/filepath"
	"testing"
	"time"
)

func controlCall(t *testing.T, socketPath string, request map[string]any) map[string]any {
	t.Helper()
	conn, err := net.DialTimeout("unix", socketPath, time.Second)
	if err != nil {
		t.Fatal(err)
	}
	defer conn.Close()
	encoded, _ := json.Marshal(request)
	if _, err := conn.Write(append(encoded, '\n')); err != nil {
		t.Fatal(err)
	}
	line, err := bufio.NewReader(conn).ReadString('\n')
	if err != nil {
		t.Fatal(err)
	}
	var parsed map[string]any
	if err := json.Unmarshal([]byte(line), &parsed); err != nil {
		t.Fatal(err)
	}
	return parsed
}

func TestControlSocketCommands(t *testing.T) {
	backend := newFakeBackend(t)
	dir := t.TempDir()
	core, err := New(Config{
		DBPath:      filepath.Join(dir, "notes.db"),
		SupabaseURL: backend.URL,
		SupabaseKey: "anon-key",
	})
	if err != nil {
		t.Fatal(err)
	}
	defer core.Close()
	socketPath := filepath.Join(dir, "tipot.sock")
	statusPath := filepath.Join(dir, "sync-status.json")
	done := make(chan error, 1)
	go func() {
		done <- core.ServeControl(context.Background(), socketPath, statusPath)
	}()
	deadline := time.Now().Add(2 * time.Second)
	for {
		conn, err := net.DialTimeout("unix", socketPath, 100*time.Millisecond)
		if err == nil {
			conn.Close()
			break
		}
		if time.Now().After(deadline) {
			t.Fatal("socket not ready")
		}
		time.Sleep(20 * time.Millisecond)
	}

	status := controlCall(t, socketPath, map[string]any{"cmd": "status"})
	if status["ok"] != true {
		t.Fatalf("status = %v", status)
	}
	statusBody, _ := status["status"].(map[string]any)
	if statusBody["appRunning"] != true {
		t.Fatalf("status body = %v", statusBody)
	}

	created := controlCall(t, socketPath, map[string]any{"cmd": "create", "text": "Buy milk", "type": "task"})
	if created["ok"] != true {
		t.Fatalf("create = %v", created)
	}
	createdItem, _ := created["item"].(map[string]any)
	itemID, _ := createdItem["id"].(string)
	if itemID == "" || createdItem["type"] != "task" || createdItem["completed"] != false {
		t.Fatalf("created item = %v", createdItem)
	}

	groups := controlCall(t, socketPath, map[string]any{"cmd": "groups"})
	if groups["ok"] != true {
		t.Fatalf("groups = %v", groups)
	}
	groupList, _ := groups["groups"].([]any)
	if len(groupList) != 1 {
		t.Fatalf("groups list = %v", groupList)
	}

	listed := controlCall(t, socketPath, map[string]any{"cmd": "list"})
	if listed["ok"] != true || listed["defaultGroupId"] == nil {
		t.Fatalf("list = %v", listed)
	}
	items, _ := listed["items"].([]any)
	if len(items) != 1 {
		t.Fatalf("list items = %v", items)
	}

	updated := controlCall(t, socketPath, map[string]any{"cmd": "update", "id": itemID, "text": "Buy bread"})
	if updated["ok"] != true {
		t.Fatalf("update = %v", updated)
	}
	updatedItem, _ := updated["item"].(map[string]any)
	if updatedItem["text"] != "Buy bread" {
		t.Fatalf("updated item = %v", updatedItem)
	}

	completed := controlCall(t, socketPath, map[string]any{"cmd": "complete", "id": itemID, "completed": true})
	if completed["ok"] != true {
		t.Fatalf("complete = %v", completed)
	}
	completedItem, _ := completed["item"].(map[string]any)
	if completedItem["completed"] != true || completedItem["type"] != "completed_task" {
		t.Fatalf("completed item = %v", completedItem)
	}

	category, err := core.Notes.CreateCategory("Work", "#3b82f6")
	if err != nil {
		t.Fatal(err)
	}
	if err := core.Preferences.Put("time_format", "H24"); err != nil {
		t.Fatal(err)
	}
	categories := controlCall(t, socketPath, map[string]any{"cmd": "categories"})
	categoryList, _ := categories["categories"].([]any)
	if categories["ok"] != true || categories["hour24"] != true || len(categoryList) != 2 {
		t.Fatalf("categories = %v", categories)
	}
	for _, categoryID := range []string{"", category["id"].(string)} {
		made := controlCall(t, socketPath, map[string]any{
			"cmd": "create_group", "title": "Plan", "categoryId": categoryID,
		})
		group, _ := made["group"].(map[string]any)
		if made["ok"] != true || group["title"] != "Plan" {
			t.Fatalf("create group = %v", made)
		}
		noted := controlCall(t, socketPath, map[string]any{
			"cmd": "create", "text": "one\ntwo", "groupId": group["id"],
		})
		notedItem, _ := noted["item"].(map[string]any)
		if noted["ok"] != true || notedItem["text"] != "one\ntwo" || notedItem["groupTitle"] != "Plan" {
			t.Fatalf("create in group = %v", noted)
		}
	}
	groups = controlCall(t, socketPath, map[string]any{"cmd": "groups"})
	groupList, _ = groups["groups"].([]any)
	uncategorized, _ := groups["uncategorized"].([]any)
	if len(groupList) != 2 || len(uncategorized) != 1 {
		t.Fatalf("groups = %v", groups)
	}

	groupID := createdItem["groupId"]
	for _, step := range []struct {
		cmd   string
		count int
	}{{"trash", 0}, {"untrash", 1}} {
		if reply := controlCall(t, socketPath, map[string]any{"cmd": step.cmd, "id": itemID}); reply["ok"] != true {
			t.Fatalf("%s = %v", step.cmd, reply)
		}
		listed = controlCall(t, socketPath, map[string]any{"cmd": "list", "groupId": groupID})
		if items, _ = listed["items"].([]any); len(items) != step.count {
			t.Fatalf("items after %s = %v", step.cmd, items)
		}
	}
	if reply := controlCall(t, socketPath, map[string]any{"cmd": "trash", "id": "none"}); reply["error"] != "not_found" {
		t.Fatalf("trash missing = %v", reply)
	}

	deleted := controlCall(t, socketPath, map[string]any{"cmd": "delete", "id": itemID})
	if deleted["ok"] != true {
		t.Fatalf("delete = %v", deleted)
	}
	missing := controlCall(t, socketPath, map[string]any{"cmd": "update", "id": itemID, "text": "none"})
	if missing["ok"] != false || missing["error"] != "not_found" {
		t.Fatalf("missing = %v", missing)
	}

	quit := controlCall(t, socketPath, map[string]any{"cmd": "quit"})
	if quit["ok"] != true {
		t.Fatalf("quit = %v", quit)
	}
	select {
	case err := <-done:
		if err != nil {
			t.Fatalf("serve control = %v", err)
		}
	case <-time.After(2 * time.Second):
		t.Fatal("control server did not stop")
	}
}
