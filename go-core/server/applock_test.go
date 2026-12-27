package server

import (
	"net/http/httptest"
	"os"
	"path/filepath"
	"testing"
	"time"
)

func TestAppLock(t *testing.T) {
	dir := t.TempDir()
	core, err := New(Config{DBPath: filepath.Join(dir, "tipot.db")})
	if err != nil {
		t.Fatal(err)
	}
	defer core.Close()
	now := time.Now()
	core.lock.now = func() time.Time { return now }
	api := httptest.NewServer(core.Handler())
	defer api.Close()
	expect := func(method, path, pin string, status int, want map[string]any) {
		t.Helper()
		var body any
		if method != "GET" {
			body = map[string]string{"pin": pin}
		}
		got, answer := call(t, method, api.URL+path, body)
		if got != status {
			t.Fatalf("%s %s: status %d, %v", method, path, got, answer)
		}
		for key, value := range want {
			if answer[key] != value {
				t.Fatalf("%s %s: %s is %v, want %v", method, path, key, answer[key], value)
			}
		}
	}
	yes, no := map[string]any{"ok": true}, map[string]any{"ok": false, "waitSeconds": 0.0}
	expect("GET", "/v1/lock", "", 200, map[string]any{"enabled": false})
	for _, pin := range []string{"", "12345", "1234567", "12345a"} {
		expect("PUT", "/v1/lock", pin, 400, nil)
	}
	expect("PUT", "/v1/lock", "123456", 200, yes)
	expect("PUT", "/v1/lock", "654321", 400, nil)
	expect("GET", "/v1/lock", "", 200, map[string]any{"enabled": true})
	info, err := os.Stat(filepath.Join(dir, "app-lock.json"))
	if err != nil || info.Mode().Perm() != 0o600 {
		t.Fatalf("lock file: %v %v", info, err)
	}
	expect("POST", "/v1/lock/check", "123456", 200, yes)
	expect("POST", "/v1/lock/remove", "000000", 200, no)
	for range 3 {
		expect("POST", "/v1/lock/check", "000000", 200, no)
	}
	expect("POST", "/v1/lock/check", "000000", 200, map[string]any{"ok": false, "waitSeconds": 30.0})
	now = now.Add(10 * time.Second)
	expect("POST", "/v1/lock/check", "123456", 200, map[string]any{"ok": false, "waitSeconds": 20.0})
	now = now.Add(21 * time.Second)
	expect("POST", "/v1/lock/check", "000000", 200, map[string]any{"ok": false, "waitSeconds": 30.0})
	now = now.Add(31 * time.Second)
	expect("POST", "/v1/lock/remove", "123456", 200, yes)
	expect("GET", "/v1/lock", "", 200, map[string]any{"enabled": false})
	expect("PUT", "/v1/lock", "123456", 200, yes)
	expect("POST", "/v1/auth/signout", "", 200, nil)
	expect("GET", "/v1/lock", "", 200, map[string]any{"enabled": false})
	if err := os.WriteFile(filepath.Join(dir, "app-lock.json"), []byte("{}"), 0o600); err != nil {
		t.Fatal(err)
	}
	expect("GET", "/v1/lock", "", 200, map[string]any{"enabled": true})
	expect("POST", "/v1/lock/check", "123456", 500, nil)
}
