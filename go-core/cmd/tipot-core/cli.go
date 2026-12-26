package main

import (
	"bytes"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"io"
	"net/http"
	"os"
	"strings"
	"time"
)

type cliClient struct {
	baseURL string
	client  *http.Client
}

func newCLIClient(addr string) *cliClient {
	base := strings.TrimRight(addr, "/")
	if !strings.HasPrefix(base, "http://") && !strings.HasPrefix(base, "https://") {
		base = "http://" + base
	}
	return &cliClient{baseURL: base, client: &http.Client{Timeout: 120 * time.Second}}
}

func (c *cliClient) request(method, path string, body any) (any, error) {
	var reader io.Reader
	if body != nil {
		encoded, err := json.Marshal(body)
		if err != nil {
			return nil, err
		}
		reader = bytes.NewReader(encoded)
	}
	req, err := http.NewRequest(method, c.baseURL+path, reader)
	if err != nil {
		return nil, err
	}
	if body != nil {
		req.Header.Set("Content-Type", "application/json")
	}
	resp, err := c.client.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	raw, err := io.ReadAll(resp.Body)
	if err != nil {
		return nil, err
	}
	var parsed any
	if len(raw) > 0 {
		if err := json.Unmarshal(raw, &parsed); err != nil {
			return nil, err
		}
	}
	if resp.StatusCode >= 400 {
		if payload, ok := parsed.(map[string]any); ok {
			if message, ok := payload["error"].(string); ok {
				return nil, errors.New(message)
			}
		}
		return nil, fmt.Errorf("HTTP %d", resp.StatusCode)
	}
	return parsed, nil
}

func printJSON(value any) {
	encoded, err := json.Marshal(value)
	if err != nil {
		fmt.Fprintln(os.Stderr, err)
		os.Exit(1)
	}
	fmt.Println(string(encoded))
}

func printCLIError(code string, err error) {
	payload := map[string]any{"ok": false, "error": code}
	if err != nil {
		payload["message"] = err.Error()
	}
	printJSON(payload)
	os.Exit(1)
}

func cliRows(value any) ([]map[string]any, error) {
	raw, ok := value.([]any)
	if !ok {
		return nil, errors.New("unexpected rows response")
	}
	rows := make([]map[string]any, 0, len(raw))
	for _, entry := range raw {
		if row, ok := entry.(map[string]any); ok {
			rows = append(rows, row)
		}
	}
	return rows, nil
}

func stringValue(row map[string]any, key string) string {
	value, _ := row[key].(string)
	return value
}

func numberValue(row map[string]any, key string) int64 {
	switch value := row[key].(type) {
	case float64:
		return int64(value)
	case int64:
		return value
	case int:
		return int64(value)
	case json.Number:
		parsed, _ := value.Int64()
		return parsed
	}
	return 0
}

type cliGroup struct {
	ID         string `json:"id"`
	Title      string `json:"title"`
	CategoryID string `json:"categoryId"`
	UpdatedAt  int64  `json:"updatedAt"`
}

type cliItem struct {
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

func (c *cliClient) activeGroups() ([]cliGroup, error) {
	categoriesValue, err := c.request("GET", "/v1/notes/categories", nil)
	if err != nil {
		return nil, err
	}
	categories, err := cliRows(categoriesValue)
	if err != nil {
		return nil, err
	}
	dndValue, err := c.request("GET", "/v1/notes/dnd-category", nil)
	if err != nil {
		return nil, err
	}
	dndID, _ := dndValue.(map[string]any)
	dndCategoryID := stringValue(dndID, "id")
	groups := []cliGroup{}
	for _, category := range categories {
		categoryID := stringValue(category, "id")
		if categoryID == "" || categoryID == dndCategoryID {
			continue
		}
		groupValue, err := c.request("GET", "/v1/notes/groups?category_id="+categoryID, nil)
		if err != nil {
			return nil, err
		}
		rows, err := cliRows(groupValue)
		if err != nil {
			return nil, err
		}
		for _, row := range rows {
			groups = append(groups, cliGroup{
				ID:         stringValue(row, "id"),
				Title:      stringValue(row, "title"),
				CategoryID: stringValue(row, "category_id"),
				UpdatedAt:  numberValue(row, "updated_at"),
			})
		}
	}
	return groups, nil
}

func pickDefaultGroup(groups []cliGroup) *cliGroup {
	var best *cliGroup
	for index := range groups {
		if best == nil || groups[index].UpdatedAt > best.UpdatedAt {
			best = &groups[index]
		}
	}
	return best
}

func groupTitle(groups []cliGroup, id string) string {
	for _, group := range groups {
		if group.ID == id {
			return group.Title
		}
	}
	return ""
}

func cliItemFromRow(row map[string]any, groupTitle string) cliItem {
	itemType := int(numberValue(row, "type"))
	typeName := "text"
	switch itemType {
	case 180000:
		typeName = "task"
	case 180010:
		typeName = "completed_task"
	}
	return cliItem{
		ID:         stringValue(row, "id"),
		GroupID:    stringValue(row, "group_id"),
		Text:       stringValue(row, "text"),
		Type:       typeName,
		Completed:  itemType == 180010,
		Starred:    int(numberValue(row, "starred")),
		Pinned:     int(numberValue(row, "pinned")),
		At:         numberValue(row, "at"),
		UpdatedAt:  numberValue(row, "updated_at"),
		GroupTitle: groupTitle,
	}
}

func (c *cliClient) statusPayload() (map[string]any, error) {
	statusValue, err := c.request("GET", "/v1/sync/status", nil)
	if err != nil {
		return nil, err
	}
	statusMap, _ := statusValue.(map[string]any)
	healthValue, err := c.request("GET", "/health", nil)
	if err != nil {
		return nil, err
	}
	healthMap, _ := healthValue.(map[string]any)
	stepValue, err := c.request("GET", "/v1/account/step", nil)
	signedIn := false
	accountState := "SignedOut"
	if err == nil {
		if stepMap, ok := stepValue.(map[string]any); ok {
			switch stringValue(stepMap, "kind") {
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
	}
	countValue, err := c.request("GET", "/v1/changes/count", nil)
	if err != nil {
		return nil, err
	}
	countMap, _ := countValue.(map[string]any)
	lastSynced := statusMap["lastSyncedAt"]
	errorValue := statusMap["error"]
	if errorValue == "" {
		errorValue = nil
	}
	if lastSynced == nil {
		lastSynced = statusMap["last_synced_at"]
	}
	now := time.Now().UnixMilli()
	return map[string]any{
		"appRunning":     true,
		"configured":     healthMap["configured"] == true,
		"signedIn":       signedIn,
		"running":        statusMap["running"] == true,
		"lastSyncedAt":   lastSynced,
		"pendingChanges": numberValue(countMap, "count"),
		"error":          errorValue,
		"offline":        statusMap["offline"] == true,
		"accountState":   accountState,
		"updatedAt":      now,
	}, nil
}

func runStatus(args []string) error {
	fs := flag.NewFlagSet("status", flag.ExitOnError)
	addr := fs.String("addr", defaultAddr(), "Core HTTP address")
	fs.Parse(args)
	client := newCLIClient(*addr)
	payload, err := client.statusPayload()
	if err != nil {
		printCLIError("unreachable", err)
	}
	printJSON(map[string]any{"ok": true, "status": payload})
	return nil
}

func runSync(args []string) error {
	fs := flag.NewFlagSet("sync", flag.ExitOnError)
	addr := fs.String("addr", defaultAddr(), "Core HTTP address")
	fs.Parse(args)
	client := newCLIClient(*addr)
	if _, err := client.request("POST", "/v1/sync/trigger", map[string]any{}); err != nil {
		printCLIError("sync_failed", err)
	}
	payload, err := client.statusPayload()
	if err != nil {
		printCLIError("sync_failed", err)
	}
	printJSON(map[string]any{"ok": true, "status": payload})
	return nil
}

func runGroups(args []string) error {
	fs := flag.NewFlagSet("groups", flag.ExitOnError)
	addr := fs.String("addr", defaultAddr(), "Core HTTP address")
	fs.Parse(args)
	client := newCLIClient(*addr)
	groups, err := client.activeGroups()
	if err != nil {
		printCLIError("groups_failed", err)
	}
	printJSON(map[string]any{"ok": true, "groups": groups})
	return nil
}

func runList(args []string) error {
	fs := flag.NewFlagSet("list", flag.ExitOnError)
	addr := fs.String("addr", defaultAddr(), "Core HTTP address")
	groupId := fs.String("group", "", "Group id to list")
	fs.Parse(args)
	client := newCLIClient(*addr)
	groups, err := client.activeGroups()
	if err != nil {
		printCLIError("list_failed", err)
	}
	path := "/v1/notes/recent"
	if *groupId != "" {
		path = "/v1/notes/items?group_id=" + *groupId
	}
	rowsValue, err := client.request("GET", path, nil)
	if err != nil {
		printCLIError("list_failed", err)
	}
	rows, err := cliRows(rowsValue)
	if err != nil {
		printCLIError("list_failed", err)
	}
	items := []cliItem{}
	for _, row := range rows {
		itemType := numberValue(row, "type")
		if itemType != 100000 && itemType != 180000 && itemType != 180010 {
			continue
		}
		if numberValue(row, "archived_at") > 0 {
			continue
		}
		groupTitleValue := groupTitle(groups, stringValue(row, "group_id"))
		items = append(items, cliItemFromRow(row, groupTitleValue))
		if len(items) >= 100 {
			break
		}
	}
	payload := map[string]any{
		"ok":                true,
		"defaultGroupId":    nil,
		"defaultGroupTitle": nil,
		"groups":            groups,
		"items":             items,
	}
	if best := pickDefaultGroup(groups); best != nil {
		payload["defaultGroupId"] = best.ID
		payload["defaultGroupTitle"] = best.Title
	}
	printJSON(payload)
	return nil
}

func runCreate(args []string) error {
	fs := flag.NewFlagSet("create", flag.ExitOnError)
	addr := fs.String("addr", defaultAddr(), "Core HTTP address")
	groupId := fs.String("group", "", "Group id")
	textFlag := fs.String("text", "", "Note text")
	itemType := fs.String("type", "text", "Note type: text or task")
	fs.Parse(args)
	text := *textFlag
	if text == "" {
		text = strings.Join(fs.Args(), " ")
	}
	text = strings.TrimSpace(text)
	if text == "" {
		printCLIError("empty_text", nil)
	}
	if len([]rune(text)) > 10000 {
		printCLIError("text_too_long", nil)
	}
	client := newCLIClient(*addr)
	groups, err := client.activeGroups()
	if err != nil {
		printCLIError("create_failed", err)
	}
	targetID := strings.TrimSpace(*groupId)
	if targetID == "" {
		if best := pickDefaultGroup(groups); best != nil {
			targetID = best.ID
		} else {
			categoryValue, err := client.request("POST", "/v1/notes/categories", map[string]any{"title": "Notes"})
			if err != nil {
				printCLIError("create_failed", err)
			}
			categoryMap, _ := categoryValue.(map[string]any)
			groupValue, err := client.request("POST", "/v1/notes/groups", map[string]any{
				"categoryId": stringValue(categoryMap, "id"),
				"title":      "Notes",
			})
			if err != nil {
				printCLIError("create_failed", err)
			}
			groupMap, _ := groupValue.(map[string]any)
			groups = append(groups, cliGroup{
				ID:         stringValue(groupMap, "id"),
				Title:      stringValue(groupMap, "title"),
				CategoryID: stringValue(groupMap, "category_id"),
				UpdatedAt:  numberValue(groupMap, "updated_at"),
			})
			targetID = stringValue(groupMap, "id")
		}
	}
	typeValue := 100000
	if *itemType == "task" {
		typeValue = 180000
	}
	rowValue, err := client.request("POST", "/v1/notes/items", map[string]any{
		"groupId": targetID,
		"text":    text,
		"type":    typeValue,
	})
	if err != nil {
		printCLIError("create_failed", err)
	}
	row, _ := rowValue.(map[string]any)
	printJSON(map[string]any{
		"ok":      true,
		"item":    cliItemFromRow(row, groupTitle(groups, targetID)),
		"groupId": targetID,
	})
	return nil
}

func runUpdate(args []string) error {
	fs := flag.NewFlagSet("update", flag.ExitOnError)
	addr := fs.String("addr", defaultAddr(), "Core HTTP address")
	textFlag := fs.String("text", "", "New note text")
	fs.Parse(args)
	parts := append([]string{}, fs.Args()...)
	id := ""
	if len(parts) > 0 {
		id = parts[0]
		parts = parts[1:]
	}
	text := *textFlag
	if text == "" {
		text = strings.Join(parts, " ")
	}
	text = strings.TrimSpace(text)
	if id == "" {
		printCLIError("missing_id", nil)
	}
	if text == "" {
		printCLIError("empty_text", nil)
	}
	if len([]rune(text)) > 10000 {
		printCLIError("text_too_long", nil)
	}
	client := newCLIClient(*addr)
	rowValue, err := client.request("PUT", "/v1/notes/items/"+id, map[string]any{"text": text})
	if err != nil {
		printCLIError("update_failed", err)
	}
	row, _ := rowValue.(map[string]any)
	groups, _ := client.activeGroups()
	printJSON(map[string]any{
		"ok":   true,
		"item": cliItemFromRow(row, groupTitle(groups, stringValue(row, "group_id"))),
	})
	return nil
}

func runDelete(args []string) error {
	fs := flag.NewFlagSet("delete", flag.ExitOnError)
	addr := fs.String("addr", defaultAddr(), "Core HTTP address")
	fs.Parse(args)
	if fs.NArg() < 1 {
		printCLIError("missing_id", nil)
	}
	client := newCLIClient(*addr)
	if _, err := client.request("DELETE", "/v1/notes/items/"+fs.Arg(0), nil); err != nil {
		printCLIError("delete_failed", err)
	}
	printJSON(map[string]any{"ok": true})
	return nil
}

func runComplete(args []string) error {
	fs := flag.NewFlagSet("complete", flag.ExitOnError)
	addr := fs.String("addr", defaultAddr(), "Core HTTP address")
	completed := fs.Bool("completed", true, "Set completed state")
	fs.Parse(args)
	if fs.NArg() < 1 {
		printCLIError("missing_id", nil)
	}
	id := fs.Arg(0)
	client := newCLIClient(*addr)
	rowValue, err := client.request("POST", "/v1/notes/items/"+id+"/complete", map[string]any{"completed": *completed})
	if err != nil {
		printCLIError("complete_failed", err)
	}
	row, _ := rowValue.(map[string]any)
	groups, _ := client.activeGroups()
	printJSON(map[string]any{
		"ok":   true,
		"item": cliItemFromRow(row, groupTitle(groups, stringValue(row, "group_id"))),
	})
	return nil
}
