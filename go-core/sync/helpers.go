package sync

import (
	"net/http"
	"os"
	"path/filepath"

	"github.com/sudiplun/tipot-core/store"
	"github.com/sudiplun/tipot-core/wire"
)

func advanceMediaChange(changes ChangeQueue, change wire.Change, updateState bool) {
	current, ok := wire.SyncChangeTaskFromValue(change.Type)
	if !ok {
		return
	}
	advance := store.ChangeAdvance{
		ID:        change.ID,
		Data:      change.Data,
		Type:      change.Type,
		Table:     change.Name,
		NextState: wire.NextSyncState(current),
	}
	if next := wire.NextTaskType(current); next != wire.Delete {
		advance.NextType = &next
	}
	if updateState {
		advance.RowID = afterPipe(change.ID)
	}
	_ = changes.AdvanceAll([]store.ChangeAdvance{advance})
}

func osReadFile(path string) ([]byte, error) {
	return os.ReadFile(path)
}

func osWriteFile(path string, data []byte) error {
	if err := os.MkdirAll(filepath.Dir(path), 0o700); err != nil {
		return err
	}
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
