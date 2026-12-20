package sync

import (
	"net/http"
	"os"
)

func osReadFile(path string) ([]byte, error) {
	return os.ReadFile(path)
}

func osWriteFile(path string, data []byte) error {
	return os.WriteFile(path, data, 0o644)
}

func osStatExists(path string) bool {
	_, err := os.Stat(path)
	return err == nil
}

func osRemove(path string) error {
	return os.Remove(path)
}

func httpStatusText(status int) string {
	return http.StatusText(status)
}
