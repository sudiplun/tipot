package server

import (
	"bufio"
	"context"
	"encoding/json"
	"io"
	"net"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"

	"github.com/sudiplun/tipot-core/wire"
)

const (
	controlMaxRequestBytes = 1_000_000
	controlMaxTextLength   = 10_000
	controlMaxTitleLength  = 200
	controlMaxItems        = 100
)

func (s *Server) controlStatus() map[string]any {
	s.mu.Lock()
	status := s.lastStatus
	s.mu.Unlock()
	signedIn := false
	accountState := "SignedOut"
	if step, err := s.Account.Step(); err == nil {
		switch step.Kind {
		case "ready":
			signedIn = true
			accountState = "Ready"
		case "register_device":
			accountState = "RegisterDevice"
		case "choose_key_type":
			accountState = "ChooseKeyType"
		case "unlock_access_key":
			accountState = "UnlockAccessKey"
		case "unlock_password":
			accountState = "UnlockPassword"
		}
	}
	count, _ := s.DB.CountChanges()
	var errorValue any
	if status.Error != nil {
		errorValue = *status.Error
	}
	var lastSynced any
	if status.LastSyncedAt != nil {
		lastSynced = *status.LastSyncedAt
	}
	return map[string]any{
		"appRunning":     true,
		"configured":     s.Gateway.Client.Configured(),
		"signedIn":       signedIn,
		"running":        status.Running,
		"lastSyncedAt":   lastSynced,
		"pendingChanges": count,
		"error":          errorValue,
		"offline":        status.Offline,
		"accountState":   accountState,
		"updatedAt":      wire.NowMillis(),
	}
}

func (s *Server) writeControlStatus(path string) {
	if path == "" {
		return
	}
	if err := os.MkdirAll(filepath.Dir(path), 0o700); err != nil {
		return
	}
	encoded, err := json.Marshal(s.controlStatus())
	if err != nil {
		return
	}
	tmp := path + ".tmp"
	if err := os.WriteFile(tmp, encoded, 0o600); err != nil {
		return
	}
	_ = os.Rename(tmp, path)
}

type controlCategory struct {
	ID        string `json:"id"`
	Title     string `json:"title"`
	Color     string `json:"color"`
	UpdatedAt int64  `json:"updatedAt"`
}

type controlGroup struct {
	ID         string `json:"id"`
	Title      string `json:"title"`
	CategoryID string `json:"categoryId"`
	Color      string `json:"color"`
	UpdatedAt  int64  `json:"updatedAt"`
}

type controlItem struct {
	ID         string `json:"id"`
	GroupID    string `json:"groupId"`
	Text       string `json:"text"`
	Type       string `json:"type"`
	Completed  bool   `json:"completed"`
	Starred    int    `json:"starred"`
	Pinned     int    `json:"pinned"`
	At         int64  `json:"at"`
	UpdatedAt  int64  `json:"updatedAt"`
	GroupTitle string `json:"groupTitle,omitempty"`
}

func controlGroupFromRow(row map[string]any) controlGroup {
	return controlGroup{
		ID:         wire.GetString(row, "id", ""),
		Title:      wire.GetString(row, "title", ""),
		CategoryID: wire.GetString(row, "category_id", ""),
		Color:      wire.GetString(row, "color", ""),
		UpdatedAt:  wire.GetLong(row, "updated_at", 0),
	}
}

func (s *Server) controlUncategorizedGroups() ([]controlGroup, error) {
	rows, err := s.Notes.DndGroups()
	if err != nil {
		return nil, err
	}
	out := []controlGroup{}
	for _, row := range rows {
		out = append(out, controlGroupFromRow(row))
	}
	return out, nil
}

func (s *Server) controlAllGroups() ([]controlGroup, error) {
	groups, err := s.controlActiveGroups()
	if err != nil {
		return nil, err
	}
	uncategorized, err := s.controlUncategorizedGroups()
	if err != nil {
		return nil, err
	}
	return append(groups, uncategorized...), nil
}

func (s *Server) controlActiveGroups() ([]controlGroup, error) {
	rows, err := s.Notes.Categories()
	if err != nil {
		return nil, err
	}
	dndID, err := s.Notes.DndCategoryID()
	if err != nil {
		return nil, err
	}
	out := []controlGroup{}
	for _, category := range rows {
		categoryID := wire.GetString(category, "id", "")
		if categoryID == "" || categoryID == dndID {
			continue
		}
		groups, err := s.Notes.Groups(categoryID)
		if err != nil {
			return nil, err
		}
		for _, group := range groups {
			out = append(out, controlGroupFromRow(group))
		}
	}
	return out, nil
}

func controlItemFromRow(row map[string]any, groupTitle string) controlItem {
	itemType := wire.GetInt(row, "type", int(wire.ItemTypeText))
	typeName := "text"
	switch wire.ItemType(itemType) {
	case wire.ItemTypeTask:
		typeName = "task"
	case wire.ItemTypeCompletedTask:
		typeName = "completed_task"
	case wire.ItemTypeText:
		typeName = "text"
	default:
		typeName = "text"
	}
	return controlItem{
		ID:         wire.GetString(row, "id", ""),
		GroupID:    wire.GetString(row, "group_id", ""),
		Text:       wire.GetString(row, "text", ""),
		Type:       typeName,
		Completed:  itemType == int(wire.ItemTypeCompletedTask),
		Starred:    wire.GetInt(row, "starred", 0),
		Pinned:     wire.GetInt(row, "pinned", 0),
		At:         wire.GetLong(row, "at", 0),
		UpdatedAt:  wire.GetLong(row, "updated_at", 0),
		GroupTitle: groupTitle,
	}
}

func controlError(code, message string) map[string]any {
	payload := map[string]any{"ok": false, "error": code}
	if message != "" {
		payload["message"] = message
	}
	return payload
}

func controlOK(pairs map[string]any) map[string]any {
	payload := map[string]any{"ok": true}
	for key, value := range pairs {
		payload[key] = value
	}
	return payload
}

func (s *Server) pickControlDefaultGroup(groups []controlGroup) *controlGroup {
	var best *controlGroup
	for index := range groups {
		if best == nil || groups[index].UpdatedAt > best.UpdatedAt {
			best = &groups[index]
		}
	}
	return best
}

func (s *Server) ensureControlDefaultGroup() (controlGroup, error) {
	groups, err := s.controlAllGroups()
	if err != nil {
		return controlGroup{}, err
	}
	if best := s.pickControlDefaultGroup(groups); best != nil {
		return *best, nil
	}
	categories, err := s.Notes.Categories()
	if err != nil {
		return controlGroup{}, err
	}
	categoryID := ""
	if len(categories) > 0 {
		categoryID = wire.GetString(categories[0], "id", "")
	}
	if categoryID == "" {
		created, err := s.Notes.CreateCategory("Notes", "")
		if err != nil {
			return controlGroup{}, err
		}
		categoryID = wire.GetString(created, "id", "")
	}
	created, err := s.Notes.CreateGroup(categoryID, "Notes", "")
	if err != nil {
		return controlGroup{}, err
	}
	return controlGroupFromRow(created), nil
}

func (s *Server) groupTitleByID(groups []controlGroup, id string) string {
	for _, group := range groups {
		if group.ID == id {
			return group.Title
		}
	}
	return ""
}

func (s *Server) handleControlRequest(line string) (map[string]any, bool) {
	var request map[string]any
	if err := json.Unmarshal([]byte(line), &request); err != nil {
		return controlError("bad_request", ""), false
	}
	cmd, _ := request["cmd"].(string)
	if cmd == "" {
		return controlError("bad_request", ""), false
	}
	stringField := func(name string) string {
		value, _ := request[name].(string)
		return value
	}
	switch cmd {
	case "status":
		return controlOK(map[string]any{"status": s.controlStatus()}), false
	case "quit":
		return controlOK(nil), true
	case "sync":
		if _, err := s.runSyncOnce(); err != nil {
			return controlError("sync_failed", err.Error()), false
		}
		return controlOK(map[string]any{"status": s.controlStatus()}), false
	case "groups":
		groups, err := s.controlActiveGroups()
		if err != nil {
			return controlError("groups_failed", err.Error()), false
		}
		uncategorized, err := s.controlUncategorizedGroups()
		if err != nil {
			return controlError("groups_failed", err.Error()), false
		}
		return controlOK(map[string]any{"groups": groups, "uncategorized": uncategorized}), false
	case "categories":
		return s.handleControlCategories(), false
	case "create_group":
		return s.handleControlCreateGroup(stringField("title"), stringField("categoryId")), false
	case "list":
		return s.handleControlList(stringField("groupId")), false
	case "create":
		return s.handleControlCreate(stringField("text"), stringField("type"), stringField("groupId")), false
	case "update":
		return s.handleControlUpdate(stringField("id"), stringField("text")), false
	case "delete":
		return s.handleControlDelete(stringField("id")), false
	case "trash":
		return s.handleControlTrash(stringField("id"), true), false
	case "untrash":
		return s.handleControlTrash(stringField("id"), false), false
	case "complete":
		completed, ok := request["completed"].(bool)
		if !ok {
			return controlError("missing_completed", ""), false
		}
		return s.handleControlComplete(stringField("id"), completed), false
	default:
		return controlError("unknown_command", ""), false
	}
}

func (s *Server) handleControlCategories() map[string]any {
	rows, err := s.Notes.Categories()
	if err != nil {
		return controlError("categories_failed", err.Error())
	}
	categories := []controlCategory{}
	for _, row := range rows {
		categories = append(categories, controlCategory{
			ID:        wire.GetString(row, "id", ""),
			Title:     wire.GetString(row, "title", ""),
			Color:     wire.GetString(row, "color", ""),
			UpdatedAt: wire.GetLong(row, "updated_at", 0),
		})
	}
	timeFormat, _, _ := s.Preferences.Get("time_format")
	return controlOK(map[string]any{"categories": categories, "hour24": timeFormat == "H24"})
}

func (s *Server) handleControlCreateGroup(title, categoryID string) map[string]any {
	title = strings.TrimSpace(title)
	if title == "" {
		return controlError("empty_text", "")
	}
	if len([]rune(title)) > controlMaxTitleLength {
		return controlError("text_too_long", "")
	}
	row, err := s.Notes.CreateGroup(categoryID, title, "")
	if err != nil {
		return controlError("create_group_failed", err.Error())
	}
	return controlOK(map[string]any{"group": controlGroupFromRow(row)})
}

func (s *Server) handleControlTrash(id string, trashed bool) map[string]any {
	if id == "" {
		return controlError("missing_id", "")
	}
	change, code := s.Notes.UntrashItem, "restore_failed"
	if trashed {
		change, code = s.Notes.TrashItem, "delete_failed"
	}
	row, err := change(id)
	if err != nil {
		return controlError(code, err.Error())
	}
	if row == nil {
		return controlError("not_found", "")
	}
	return controlOK(map[string]any{"id": id})
}

func (s *Server) handleControlList(groupID string) map[string]any {
	groups, err := s.controlAllGroups()
	if err != nil {
		return controlError("list_failed", err.Error())
	}
	items := []map[string]any{}
	if groupID != "" {
		rows, err := s.Notes.Items(groupID)
		if err != nil {
			return controlError("list_failed", err.Error())
		}
		items = rows
	} else {
		rows, err := s.Notes.RecentItems(controlMaxItems)
		if err != nil {
			return controlError("list_failed", err.Error())
		}
		items = rows
	}
	filtered := []controlItem{}
	for _, row := range items {
		itemType := wire.GetInt(row, "type", 0)
		if itemType != int(wire.ItemTypeText) && itemType != int(wire.ItemTypeTask) &&
			itemType != int(wire.ItemTypeCompletedTask) {
			continue
		}
		if wire.GetLong(row, "archived_at", 0) > 0 {
			continue
		}
		groupTitle := s.groupTitleByID(groups, wire.GetString(row, "group_id", ""))
		filtered = append(filtered, controlItemFromRow(row, groupTitle))
		if len(filtered) >= controlMaxItems {
			break
		}
	}
	payload := map[string]any{
		"defaultGroupId":    nil,
		"defaultGroupTitle": nil,
		"groups":            groups,
		"items":             filtered,
	}
	if best := s.pickControlDefaultGroup(groups); best != nil {
		payload["defaultGroupId"] = best.ID
		payload["defaultGroupTitle"] = best.Title
	}
	return controlOK(payload)
}

func (s *Server) handleControlCreate(text, itemType, groupID string) map[string]any {
	text = strings.TrimSpace(text)
	if text == "" {
		return controlError("empty_text", "")
	}
	if len([]rune(text)) > controlMaxTextLength {
		return controlError("text_too_long", "")
	}
	groups, err := s.controlAllGroups()
	if err != nil {
		return controlError("create_failed", err.Error())
	}
	itemTypeValue := int(wire.ItemTypeText)
	if itemType == "task" {
		itemTypeValue = int(wire.ItemTypeTask)
	}
	var target controlGroup
	if strings.TrimSpace(groupID) != "" {
		found := false
		for _, group := range groups {
			if group.ID == groupID {
				target = group
				found = true
				break
			}
		}
		if !found {
			return controlError("group_not_found", "")
		}
	} else {
		ensured, err := s.ensureControlDefaultGroup()
		if err != nil {
			return controlError("create_failed", err.Error())
		}
		target = ensured
	}
	if target.ID == "" {
		return controlError("no_group", "")
	}
	row, err := s.Notes.CreateItemFull(target.ID, text, itemTypeValue, "", nil)
	if err != nil {
		return controlError("create_failed", err.Error())
	}
	return controlOK(map[string]any{
		"item":    controlItemFromRow(row, target.Title),
		"groupId": target.ID,
	})
}

func (s *Server) handleControlUpdate(id, text string) map[string]any {
	if id == "" {
		return controlError("missing_id", "")
	}
	text = strings.TrimSpace(text)
	if text == "" {
		return controlError("empty_text", "")
	}
	if len([]rune(text)) > controlMaxTextLength {
		return controlError("text_too_long", "")
	}
	updated, err := s.Notes.UpdateItemFull(id, &text, nil, nil, nil)
	if err != nil {
		return controlError("update_failed", err.Error())
	}
	if updated == nil {
		return controlError("not_found", "")
	}
	groups, _ := s.controlAllGroups()
	title := s.groupTitleByID(groups, wire.GetString(updated, "group_id", ""))
	return controlOK(map[string]any{"item": controlItemFromRow(updated, title)})
}

func (s *Server) handleControlDelete(id string) map[string]any {
	if id == "" {
		return controlError("missing_id", "")
	}
	deleted, err := s.Notes.DeleteItem(id)
	if err != nil {
		return controlError("delete_failed", err.Error())
	}
	if !deleted {
		return controlError("not_found", "")
	}
	return controlOK(nil)
}

func (s *Server) handleControlComplete(id string, completed bool) map[string]any {
	if id == "" {
		return controlError("missing_id", "")
	}
	updated, err := s.Notes.SetItemCompleted(id, completed)
	if err != nil {
		return controlError("complete_failed", err.Error())
	}
	if updated == nil {
		return controlError("not_found", "")
	}
	groups, _ := s.controlAllGroups()
	title := s.groupTitleByID(groups, wire.GetString(updated, "group_id", ""))
	return controlOK(map[string]any{"item": controlItemFromRow(updated, title)})
}

func (s *Server) ServeControl(ctx context.Context, socketPath, statusPath string) error {
	if err := os.MkdirAll(filepath.Dir(socketPath), 0o700); err != nil {
		return err
	}
	_ = os.Remove(socketPath)
	listener, err := net.Listen("unix", socketPath)
	if err != nil {
		return err
	}
	runCtx, cancel := context.WithCancel(ctx)
	defer cancel()
	s.writeControlStatus(statusPath)
	var ticker *time.Ticker
	if statusPath != "" {
		ticker = time.NewTicker(time.Second)
		go func() {
			for {
				select {
				case <-runCtx.Done():
					return
				case <-ticker.C:
					s.writeControlStatus(statusPath)
				}
			}
		}()
	}
	quit := make(chan struct{}, 1)
	var wg sync.WaitGroup
	go func() {
		for {
			conn, err := listener.Accept()
			if err != nil {
				return
			}
			wg.Add(1)
			go func() {
				defer wg.Done()
				s.serveControlConn(conn, quit)
			}()
		}
	}()
	select {
	case <-runCtx.Done():
	case <-quit:
		cancel()
	}
	_ = listener.Close()
	if ticker != nil {
		ticker.Stop()
	}
	wg.Wait()
	_ = os.Remove(socketPath)
	if statusPath != "" {
		_ = os.Remove(statusPath)
	}
	return nil
}

func (s *Server) serveControlConn(conn net.Conn, quit chan<- struct{}) {
	defer conn.Close()
	_ = conn.SetDeadline(time.Now().Add(30 * time.Second))
	reader := bufio.NewReader(io.LimitReader(conn, controlMaxRequestBytes+1))
	line, err := reader.ReadString('\n')
	if err != nil && len(line) == 0 {
		return
	}
	line = strings.TrimSpace(line)
	if line == "" {
		return
	}
	response, shouldQuit := map[string]any(nil), false
	if len(line) > controlMaxRequestBytes {
		response = controlError("bad_request", "")
	} else {
		response, shouldQuit = s.handleControlRequest(line)
	}
	encoded, err := json.Marshal(response)
	if err != nil {
		encoded, _ = json.Marshal(controlError("bad_request", ""))
	}
	_, _ = conn.Write(append(encoded, '\n'))
	if shouldQuit {
		select {
		case quit <- struct{}{}:
		default:
		}
	}
}
