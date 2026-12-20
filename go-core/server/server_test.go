package server

import (
	"bytes"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"strings"
	"sync"
	"testing"

	"github.com/sudiplun/tipot-core/auth"
)

type fakeBackend struct {
	mu   sync.Mutex
	keys map[string]auth.ServerKeys
}

func newFakeBackend(t *testing.T) *httptest.Server {
	t.Helper()
	f := &fakeBackend{keys: map[string]auth.ServerKeys{}}
	mux := http.NewServeMux()
	mux.HandleFunc("/auth/v1/token", func(w http.ResponseWriter, r *http.Request) {
		json.NewEncoder(w).Encode(map[string]any{
			"access_token":  "access-token",
			"refresh_token": "refresh-token",
			"expires_in":    3600,
			"user":          map[string]any{"id": "user-1", "email": "user@example.com"},
		})
	})
	mux.HandleFunc("/auth/v1/logout", func(w http.ResponseWriter, r *http.Request) { w.WriteHeader(204) })
	mux.HandleFunc("/functions/v1/register_device", func(w http.ResponseWriter, r *http.Request) { w.WriteHeader(200) })
	mux.HandleFunc("/functions/v1/remove_device", func(w http.ResponseWriter, r *http.Request) { w.WriteHeader(200) })
	mux.HandleFunc("/functions/v1/fetch_changes", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		w.Write([]byte("{}"))
	})
	mux.HandleFunc("/rest/v1/keys", func(w http.ResponseWriter, r *http.Request) {
		f.mu.Lock()
		defer f.mu.Unlock()
		if r.Method == http.MethodGet {
			id := strings.TrimPrefix(r.URL.Query().Get("id"), "eq.")
			if row, ok := f.keys[id]; ok {
				json.NewEncoder(w).Encode([]auth.ServerKeys{row})
				return
			}
			json.NewEncoder(w).Encode([]auth.ServerKeys{})
			return
		}
		var row auth.ServerKeys
		json.NewDecoder(r.Body).Decode(&row)
		f.keys[row.ID] = row
		w.WriteHeader(201)
	})
	mux.HandleFunc("/rest/v1/devices", func(w http.ResponseWriter, r *http.Request) {
		json.NewEncoder(w).Encode([]map[string]any{{"id": "d1", "title": "Laptop", "last_at": 1, "status": 1}})
	})
	mux.HandleFunc("/rest/v1/storage", func(w http.ResponseWriter, r *http.Request) {
		json.NewEncoder(w).Encode([]map[string]any{{"b2_size": 10}})
	})
	mux.HandleFunc("/rest/v1/plans", func(w http.ResponseWriter, r *http.Request) {
		json.NewEncoder(w).Encode([]map[string]any{{"b2_limit": 100, "expires_at": 1900000000000}})
	})
	backend := httptest.NewServer(mux)
	t.Cleanup(backend.Close)
	return backend
}

func call(t *testing.T, method, url string, body any) (int, map[string]any) {
	t.Helper()
	var reader *bytes.Reader
	if body != nil {
		encoded, _ := json.Marshal(body)
		reader = bytes.NewReader(encoded)
	} else {
		reader = bytes.NewReader(nil)
	}
	request, err := http.NewRequest(method, url, reader)
	if err != nil {
		t.Fatal(err)
	}
	request.Header.Set("Content-Type", "application/json")
	response, err := http.DefaultClient.Do(request)
	if err != nil {
		t.Fatal(err)
	}
	defer response.Body.Close()
	var decoded map[string]any
	_ = json.NewDecoder(response.Body).Decode(&decoded)
	return response.StatusCode, decoded
}

func TestServerEndToEndFlow(t *testing.T) {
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
	api := httptest.NewServer(core.Handler())
	defer api.Close()

	status, health := call(t, "GET", api.URL+"/health", nil)
	if status != 200 || health["status"] != "ok" {
		t.Fatalf("health failed: %d %v", status, health)
	}
	status, step := call(t, "GET", api.URL+"/v1/account/step", nil)
	if status != 200 || step["kind"] != "signed_out" {
		t.Fatalf("step = %d %v", status, step)
	}
	status, outcome := call(t, "POST", api.URL+"/v1/auth/signin", map[string]string{
		"email": "user@example.com", "password": "secret",
	})
	if status != 200 || outcome["kind"] != "success" {
		t.Fatalf("signin = %d %v", status, outcome)
	}
	_, step = call(t, "GET", api.URL+"/v1/account/step", nil)
	if step["kind"] != "register_device" {
		t.Fatalf("expected register_device, got %v", step)
	}
	_, outcome = call(t, "POST", api.URL+"/v1/account/register", map[string]string{"deviceTitle": "Laptop"})
	if outcome["kind"] != "success" {
		t.Fatalf("register = %v", outcome)
	}
	_, step = call(t, "GET", api.URL+"/v1/account/step", nil)
	if step["kind"] != "choose_key_type" {
		t.Fatalf("expected choose_key_type, got %v", step)
	}
	_, setup := call(t, "POST", api.URL+"/v1/account/keys/access", nil)
	words, _ := setup["words"].(string)
	if words == "" {
		t.Fatalf("access key setup = %v", setup)
	}
	_, step = call(t, "GET", api.URL+"/v1/account/step", nil)
	if step["kind"] != "ready" {
		t.Fatalf("expected ready, got %v", step)
	}
	_, plan := call(t, "GET", api.URL+"/v1/account/plan", nil)
	if plan["hasPlan"] != true {
		t.Fatalf("plan = %v", plan)
	}
	_, accessKey := call(t, "GET", api.URL+"/v1/account/access-key", nil)
	if accessKey["words"] != words || accessKey["available"] != true {
		t.Fatalf("access key words mismatch: %v", accessKey)
	}

	status, _ = call(t, "PUT", api.URL+"/v1/preferences/test_key", map[string]string{"value": "v1"})
	if status != 200 {
		t.Fatal("put preference failed")
	}
	_, pref := call(t, "GET", api.URL+"/v1/preferences/test_key", nil)
	if pref["value"] != "v1" {
		t.Fatalf("preference mismatch: %v", pref)
	}
	_, count := call(t, "GET", api.URL+"/v1/changes/count", nil)
	if count["count"] != float64(0) {
		t.Fatalf("changes count = %v", count)
	}
	status, syncResponse := call(t, "POST", api.URL+"/v1/sync/trigger", nil)
	if status != 200 {
		t.Fatalf("sync trigger failed: %d %v", status, syncResponse)
	}
	var parsed map[string]any
	encoded, _ := json.Marshal(syncResponse)
	json.Unmarshal(encoded, &parsed)
	if _, ok := parsed["status"]; !ok {
		t.Fatalf("sync response missing status: %v", syncResponse)
	}
	status, _ = call(t, "DELETE", api.URL+"/v1/preferences/test_key", nil)
	if status != 200 {
		t.Fatal("delete preference failed")
	}
	status, category := call(t, "POST", api.URL+"/v1/notes/categories", map[string]string{"title": "Work"})
	if status != 200 || category["title"] != "Work" {
		t.Fatalf("create category = %d %v", status, category)
	}
	categoryID, _ := category["id"].(string)
	status, group := call(t, "POST", api.URL+"/v1/notes/groups", map[string]string{"categoryId": categoryID, "title": "Monday"})
	if status != 200 || group["title"] != "Monday" {
		t.Fatalf("create group = %d %v", status, group)
	}
	groupID, _ := group["id"].(string)
	status, item := call(t, "POST", api.URL+"/v1/notes/items", map[string]any{"groupId": groupID, "text": "Buy milk", "type": 100000})
	if status != 200 || item["text"] != "Buy milk" {
		t.Fatalf("create item = %d %v", status, item)
	}
	itemID, _ := item["id"].(string)
	status, itemsBody := callList(t, api.URL+"/v1/notes/items?group_id="+groupID)
	if status != 200 || len(itemsBody) != 1 {
		t.Fatalf("list items = %d %v", status, itemsBody)
	}
	status, searchBody := callList(t, api.URL+"/v1/notes/search?q=milk")
	if status != 200 || len(searchBody) != 1 {
		t.Fatalf("search = %d %v", status, searchBody)
	}
	status, starred := call(t, "POST", api.URL+"/v1/notes/items/"+itemID+"/star", map[string]bool{"starred": true})
	if status != 200 || starred["starred"] != float64(1) {
		t.Fatalf("star item = %d %v", status, starred)
	}
	status, _ = call(t, "POST", api.URL+"/v1/notes/items/"+itemID+"/archive", nil)
	if status != 200 {
		t.Fatal("archive item failed")
	}
	status, trashBody := call(t, "GET", api.URL+"/v1/notes/trash", nil)
	if status != 200 || trashBody["items"] == nil {
		t.Fatalf("trash = %d %v", status, trashBody)
	}
	status, _ = call(t, "DELETE", api.URL+"/v1/notes/categories/"+categoryID, nil)
	if status != 200 {
		t.Fatal("delete category failed")
	}
	_, count = call(t, "GET", api.URL+"/v1/changes/count", nil)
	if count["count"] == float64(0) {
		t.Fatal("expected queued changes after note edits")
	}
}

func callList(t *testing.T, url string) (int, []map[string]any) {
	t.Helper()
	response, err := http.Get(url)
	if err != nil {
		t.Fatal(err)
	}
	defer response.Body.Close()
	var decoded []map[string]any
	_ = json.NewDecoder(response.Body).Decode(&decoded)
	return response.StatusCode, decoded
}
