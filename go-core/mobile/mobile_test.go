package mobile

import (
	"net/http"
	"path/filepath"
	"testing"
	"time"
)

func TestStartAndStopCore(t *testing.T) {
	dir := t.TempDir()
	addr := "127.0.0.1:18787"
	if err := StartCore(
		filepath.Join(dir, "notes.db"),
		filepath.Join(dir, "secure"),
		filepath.Join(dir, "media"),
		"", "", addr,
	); err != nil {
		t.Fatal(err)
	}
	defer StopCore()
	client := &http.Client{Timeout: 2 * time.Second}
	response, err := client.Get("http://" + addr + "/health")
	if err != nil {
		t.Fatal(err)
	}
	response.Body.Close()
	if response.StatusCode != http.StatusOK {
		t.Fatalf("status = %d", response.StatusCode)
	}
	if err := StartCore("", "", "", "", "", addr); err != nil {
		t.Fatalf("second start should be a no-op: %v", err)
	}
	if err := StopCore(); err != nil {
		t.Fatal(err)
	}
}
