package wire

import (
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"time"
)

type ItemType int

const (
	ItemTypeText          ItemType = 100000
	ItemTypeImage         ItemType = 110000
	ItemTypeVideo         ItemType = 120000
	ItemTypeAudio         ItemType = 130000
	ItemTypeDocument      ItemType = 140000
	ItemTypeLocation      ItemType = 150000
	ItemTypeContact       ItemType = 160000
	ItemTypeDate          ItemType = 170000
	ItemTypeTask          ItemType = 180000
	ItemTypeCompletedTask ItemType = 180010
)

func ItemTypeFromValue(value int) (ItemType, bool) {
	switch ItemType(value) {
	case ItemTypeText, ItemTypeImage, ItemTypeVideo, ItemTypeAudio, ItemTypeDocument,
		ItemTypeLocation, ItemTypeContact, ItemTypeDate, ItemTypeTask, ItemTypeCompletedTask:
		return ItemType(value), true
	}
	return 0, false
}

type SyncChangeTask int

const (
	Delete                     SyncChangeTask = 0
	PushMap                    SyncChangeTask = 10
	PushFile                   SyncChangeTask = 20
	PushMapThumbnailFile       SyncChangeTask = 30
	PushMapFile                SyncChangeTask = 40
	PushThumbnailFile          SyncChangeTask = 50
	PushMapThumbnail           SyncChangeTask = 60
	PushThumbnail              SyncChangeTask = 70
	FetchThumbnail             SyncChangeTask = 80
	FetchThumbnailFile         SyncChangeTask = 90
	FetchFile                  SyncChangeTask = 100
	PushMapDeleteThumbnailFile SyncChangeTask = 110
	PushMapDeleteThumbnail     SyncChangeTask = 120
	DeleteThumbnailFile        SyncChangeTask = 130
	DeleteThumbnail            SyncChangeTask = 140
)

func SyncChangeTaskFromValue(value int) (SyncChangeTask, bool) {
	switch SyncChangeTask(value) {
	case Delete, PushMap, PushFile, PushMapThumbnailFile, PushMapFile, PushThumbnailFile,
		PushMapThumbnail, PushThumbnail, FetchThumbnail, FetchThumbnailFile, FetchFile,
		PushMapDeleteThumbnailFile, PushMapDeleteThumbnail, DeleteThumbnailFile, DeleteThumbnail:
		return SyncChangeTask(value), true
	}
	return 0, false
}

type SyncState int

const (
	SyncInitial      SyncState = 0
	SyncUploading    SyncState = 10
	SyncUploaded     SyncState = 20
	SyncDownloading  SyncState = 30
	SyncDownloaded   SyncState = 40
	SyncDownloadable SyncState = 50
)

var SyncTables = []string{"category", "itemgroup", "item"}

var MapPushTasks = map[SyncChangeTask]bool{
	PushMap:                    true,
	PushMapFile:                true,
	PushMapThumbnail:           true,
	PushMapThumbnailFile:       true,
	PushMapDeleteThumbnailFile: true,
	PushMapDeleteThumbnail:     true,
}

const InitialChangeCursor = "2011-11-11 11:11:11.111111+00"
const NoInternetReason = "No internet"

const (
	PrefLastChangesFetchedAt      = "last_changes_fetched_at"
	PrefHasValidPlan              = "has_valid_plan"
	PrefSyncRunningAt             = "sync_running_at"
	PrefDeviceID                  = "device_id"
	PrefDeviceRegistered          = "device_registered"
	PrefKeptAccount               = "kept_account"
	PrefKeptAccountEmail          = "kept_account_email"
	PrefHasEncryptionKeys         = "has_encryption_keys"
	PrefPushedLocalContentForSync = "pushed_local_content_for_sync"
	PrefSyncInterval              = "sync_interval_seconds"
)

type Change struct {
	ID        string  `json:"id"`
	Name      string  `json:"name"`
	Data      string  `json:"data"`
	Type      int     `json:"type"`
	Thumbnail *string `json:"thumbnail,omitempty"`
	Map       *string `json:"map,omitempty"`
}

type EncryptedChangeRow struct {
	ID          string `json:"id"`
	UserID      string `json:"user_id,omitempty"`
	DeviceID    string `json:"device_id,omitempty"`
	UpdatedAt   int64  `json:"updated_at,omitempty"`
	CipherText  string `json:"cipher_text"`
	CipherNonce string `json:"cipher_nonce"`
	KeyCipher   string `json:"key_cipher"`
	KeyNonce    string `json:"key_nonce"`
	ServerAt    string `json:"server_at,omitempty"`
}

type TableChanges struct {
	Table   string            `json:"table"`
	Changes []json.RawMessage `json:"changes"`
}

type SyncStatus struct {
	Running        bool    `json:"running"`
	LastSyncedAt   *int64  `json:"lastSyncedAt"`
	PendingChanges int     `json:"pendingChanges"`
	Error          *string `json:"error"`
	Offline        bool    `json:"offline"`
}

type SyncEvent struct {
	Kind   string `json:"kind"`
	Count  int    `json:"count,omitempty"`
	Reason string `json:"reason,omitempty"`
}

func NowMillis() int64 {
	return time.Now().UTC().UnixMilli()
}

func NowISO() string {
	return FormatCursor(time.Now())
}

func FormatCursor(at time.Time) string {
	return at.UTC().Format("2006-01-02 15:04:05.000000+00")
}

func PushChangeTaskType(table string, thumbnailIsNull bool, itemType *ItemType) SyncChangeTask {
	switch table {
	case "category", "itemgroup":
		if thumbnailIsNull {
			return PushMap
		}
		return PushMapThumbnail
	case "item":
		if itemType == nil {
			return PushMap
		}
		switch *itemType {
		case ItemTypeText, ItemTypeLocation, ItemTypeTask, ItemTypeCompletedTask:
			return PushMap
		case ItemTypeContact:
			if thumbnailIsNull {
				return PushMap
			}
			return PushMapThumbnail
		case ItemTypeImage, ItemTypeVideo:
			return PushMapThumbnailFile
		case ItemTypeDocument, ItemTypeAudio:
			return PushMapFile
		default:
			return PushMap
		}
	default:
		return PushMap
	}
}

func NextSyncState(current SyncChangeTask) SyncState {
	switch current {
	case PushMap, PushFile, PushThumbnail:
		return SyncUploaded
	case PushMapFile, PushMapThumbnail, PushThumbnailFile, PushMapThumbnailFile:
		return SyncUploading
	case FetchThumbnailFile:
		return SyncDownloading
	case FetchThumbnail, FetchFile:
		return SyncDownloaded
	default:
		return SyncInitial
	}
}

func NextTaskType(current SyncChangeTask) SyncChangeTask {
	switch current {
	case Delete, PushMap, PushFile, PushThumbnail:
		return Delete
	case PushMapFile:
		return PushFile
	case PushMapThumbnailFile:
		return PushThumbnailFile
	case PushThumbnailFile:
		return PushFile
	case PushMapThumbnail:
		return PushThumbnail
	case FetchThumbnailFile:
		return FetchFile
	case FetchThumbnail, FetchFile:
		return Delete
	case PushMapDeleteThumbnailFile:
		return DeleteThumbnailFile
	case PushMapDeleteThumbnail, DeleteThumbnailFile:
		return DeleteThumbnail
	case DeleteThumbnail:
		return Delete
	default:
		return Delete
	}
}

func IsMediaUploadTask(task *SyncChangeTask) bool {
	if task == nil {
		return false
	}
	switch *task {
	case PushMapFile, PushMapThumbnail, PushMapThumbnailFile, PushThumbnail, PushThumbnailFile, PushFile:
		return true
	default:
		return false
	}
}

func NextTaskAfterUpdate(
	table string,
	thumbnailIsNull bool,
	itemType *ItemType,
	mediaChanges bool,
	pending *SyncChangeTask,
) SyncChangeTask {
	if mediaChanges || IsMediaUploadTask(pending) {
		return PushChangeTaskType(table, thumbnailIsNull, itemType)
	}
	return PushMap
}

func GetString(m map[string]any, key, defaultValue string) string {
	v, ok := m[key]
	if !ok || v == nil {
		return defaultValue
	}
	if s, ok := v.(string); ok {
		return s
	}
	return defaultValue
}

func GetInt(m map[string]any, key string, defaultValue int) int {
	v, ok := m[key]
	if !ok || v == nil {
		return defaultValue
	}
	return NumberToInt(v, defaultValue)
}

func GetLong(m map[string]any, key string, defaultValue int64) int64 {
	v, ok := m[key]
	if !ok || v == nil {
		return defaultValue
	}
	return NumberToLong(v, defaultValue)
}

func NumberToInt(v any, defaultValue int) int {
	switch n := v.(type) {
	case int:
		return n
	case int64:
		return int(n)
	case float64:
		return int(n)
	case json.Number:
		if i, err := n.Int64(); err == nil {
			return int(i)
		}
		if f, err := n.Float64(); err == nil {
			return int(f)
		}
	case string:
		var i int
		if _, err := fmt.Sscanf(n, "%d", &i); err == nil {
			return i
		}
	}
	return defaultValue
}

func NumberToLong(v any, defaultValue int64) int64 {
	switch n := v.(type) {
	case int:
		return int64(n)
	case int64:
		return n
	case float64:
		return int64(n)
	case json.Number:
		if i, err := n.Int64(); err == nil {
			return i
		}
		if f, err := n.Float64(); err == nil {
			return int64(f)
		}
	case string:
		var i int64
		if _, err := fmt.Sscanf(n, "%d", &i); err == nil {
			return i
		}
	}
	return defaultValue
}

func ContentString(v any) (string, bool) {
	switch n := v.(type) {
	case string:
		return n, true
	case json.Number:
		return n.String(), true
	case float64:
		return fmt.Sprintf("%v", n), true
	case bool:
		if n {
			return "true", true
		}
		return "false", true
	}
	return "", false
}

func DecodeRow(data []byte) (map[string]any, error) {
	decoder := json.NewDecoder(bytes.NewReader(data))
	decoder.UseNumber()
	var out map[string]any
	if err := decoder.Decode(&out); err != nil {
		return nil, err
	}
	if out == nil {
		return nil, errors.New("row is not a JSON object")
	}
	return out, nil
}
