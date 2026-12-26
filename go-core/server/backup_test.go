package server

import (
	"archive/zip"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"testing"
)

func TestBackupRestore(t *testing.T) {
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
	count := func(title string) int {
		t.Helper()
		_, rows := callList(t, api.URL+"/v1/notes/categories")
		found := 0
		for _, row := range rows {
			if row["title"] == title {
				found++
			}
		}
		return found
	}
	call(t, http.MethodPost, api.URL+"/v1/notes/categories", map[string]any{"title": "Kept", "color": "#06b6d4"})
	_, created := call(t, http.MethodPost, api.URL+"/v1/backup/create", nil)

	other := filepath.Join(dir, "other.zip")
	file, err := os.Create(other)
	if err != nil {
		t.Fatal(err)
	}
	archive := zip.NewWriter(file)
	if _, err := archive.Create("photo.txt"); err != nil {
		t.Fatal(err)
	}
	archive.Close()
	file.Close()
	status, _ := call(t, http.MethodPost, api.URL+"/v1/backup/restore", map[string]any{"path": other})
	if status != http.StatusBadRequest {
		t.Fatalf("status = %d", status)
	}
	if count("Kept") != 1 {
		t.Fatal("a file that is not a backup removed the notes")
	}

	call(t, http.MethodPost, api.URL+"/v1/notes/categories", map[string]any{"title": "Later", "color": "#06b6d4"})
	status, _ = call(t, http.MethodPost, api.URL+"/v1/backup/restore", map[string]any{"path": created["path"]})
	if status != http.StatusOK || count("Kept") != 1 || count("Later") != 0 {
		t.Fatalf("restore status = %d", status)
	}
}
