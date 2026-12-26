package sync

import (
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"net/http"
	"net/url"
	"strings"
	"syscall"
	"time"

	"github.com/sudiplun/tipot-core/store"
	"github.com/sudiplun/tipot-core/supabase"
	"github.com/sudiplun/tipot-core/wire"
)

type Preferences interface {
	Get(key string) (string, bool, error)
	Put(key, value string) error
	Delete(key string) error
}

type ChangeQueue interface {
	ChangesByType(task wire.SyncChangeTask) ([]wire.Change, error)
	ChangesByTypes(tasks []wire.SyncChangeTask) ([]wire.Change, error)
	ChangesForTableAndTypes(table string, tasks []wire.SyncChangeTask, limit int) ([]wire.Change, error)
	GetChange(id string) (*wire.Change, error)
	UpsertChange(change wire.Change) error
	UpsertChanges(changes []wire.Change) error
	CountChanges() (int, error)
	SetRowStates(updates []store.RowStateUpdate) error
	AdvanceAll(advances []store.ChangeAdvance) error
}

type RowStore interface {
	ApplyServerRows(rows []store.ServerRow) error
	LocalData(table, rowID string) (map[string]any, error)
	UpdatedAt(table, rowID string) (*int64, error)
}

type ThumbnailStore interface {
	Thumbnail(table, rowID string) ([]byte, error)
	SaveThumbnail(table, rowID string, thumbnail []byte) error
	RowExists(table, rowID string) (bool, error)
	SetRowState(table, rowID string, state wire.SyncState) error
}

type FileStore interface {
	GetFile(id string) (*store.FileRow, error)
	PendingUploads() ([]store.FileRow, error)
	CompletedUploads() ([]store.FileRow, error)
	InsertFile(row store.FileRow) error
	UpdateFile(row store.FileRow) error
	DeleteFile(id string) error
	ItemExists(itemID string) (bool, error)
	DeleteItemWithChange(changeID string) error
	SetRowState(table, rowID string, state wire.SyncState) error
}

type FileSystem interface {
	Read(path string) ([]byte, error)
	Write(path string, data []byte) error
	Exists(path string) bool
	Delete(path string) error
}

type OSFileSystem struct{}

func (OSFileSystem) Read(path string) ([]byte, error) {
	return osReadFile(path)
}

func (OSFileSystem) Write(path string, data []byte) error {
	return osWriteFile(path, data)
}

func (OSFileSystem) Exists(path string) bool {
	return osStatExists(path)
}

func (OSFileSystem) Delete(path string) error {
	return osRemove(path)
}

type RemoteSyncError struct {
	Status      int
	RemoteError string
}

func (e *RemoteSyncError) Error() string {
	return fmt.Sprintf("Sync request failed (%d): %s", e.Status, e.RemoteError)
}

func (e *RemoteSyncError) PlanExpired() bool {
	return e.RemoteError == "Plan expired"
}

func (e *RemoteSyncError) StorageLimitExceeded() bool {
	return e.RemoteError == "Storage limit exceeded"
}

func (e *RemoteSyncError) DeviceNotRegistered() bool {
	return e.RemoteError == "device not registered"
}

type RemoteSyncAPI interface {
	PushChanges(deviceID string, batches []wire.TableChanges) error
	FetchChanges(deviceID, lastAt string) (map[string][]json.RawMessage, error)
}

type ServerCursor interface {
	FetchCursor() string
}

const fetchCursorOverlap = 5 * time.Second

type SupabaseRemoteSyncAPI struct {
	Client *supabase.Client
	cursor string
}

func (a *SupabaseRemoteSyncAPI) FetchCursor() string {
	return a.cursor
}

func remoteError(body []byte, status int) string {
	var decoded map[string]any
	if err := json.Unmarshal(body, &decoded); err == nil {
		if message, ok := decoded["error"].(string); ok && message != "" {
			return message
		}
	}
	text := strings.TrimSpace(string(body))
	if text != "" {
		return text
	}
	return httpStatusText(status)
}

func (a *SupabaseRemoteSyncAPI) PushChanges(deviceID string, batches []wire.TableChanges) error {
	body := map[string]any{"allChanges": batches}
	status, data, err := a.Client.InvokeFunction("push_changes", body, map[string]string{"deviceId": deviceID})
	if err != nil {
		return err
	}
	if status < 200 || status > 299 {
		return &RemoteSyncError{Status: status, RemoteError: remoteError(data, status)}
	}
	return nil
}

func (a *SupabaseRemoteSyncAPI) FetchChanges(deviceID, lastAt string) (map[string][]json.RawMessage, error) {
	body := map[string]any{"lastAt": lastAt}
	started := time.Now()
	status, data, header, err := a.Client.InvokeFunctionWithHeader("fetch_changes", body, map[string]string{"deviceId": deviceID})
	if err != nil {
		return nil, err
	}
	a.cursor = ""
	if serverTime, err := http.ParseTime(header.Get("Date")); err == nil {
		a.cursor = wire.FormatCursor(serverTime.Add(-time.Since(started) - fetchCursorOverlap))
	}
	if status < 200 || status > 299 {
		return nil, &RemoteSyncError{Status: status, RemoteError: remoteError(data, status)}
	}
	decoded := map[string]json.RawMessage{}
	if err := json.Unmarshal(data, &decoded); err != nil {
		return map[string][]json.RawMessage{}, nil
	}
	out := map[string][]json.RawMessage{}
	for table, raw := range decoded {
		var rows []json.RawMessage
		if err := json.Unmarshal(raw, &rows); err == nil {
			out[table] = rows
		}
	}
	return out, nil
}

type FileRow struct {
	ID            string
	ChangeID      string
	Path          string
	Size          int64
	KeyCipher     string
	KeyNonce      string
	Parts         int
	PartsUploaded int
	UploadedAt    int64
	B2ID          *string
}

func fileRowFromStore(row store.FileRow) FileRow {
	return FileRow{
		ID: row.ID, ChangeID: row.ChangeID, Path: row.Path, Size: row.Size,
		KeyCipher: row.KeyCipher, KeyNonce: row.KeyNonce, Parts: row.Parts,
		PartsUploaded: row.PartsUploaded, UploadedAt: row.UploadedAt, B2ID: row.B2ID,
	}
}

func fileRowToStore(row FileRow) store.FileRow {
	return store.FileRow{
		ID: row.ID, ChangeID: row.ChangeID, Path: row.Path, Size: row.Size,
		KeyCipher: row.KeyCipher, KeyNonce: row.KeyNonce, Parts: row.Parts,
		PartsUploaded: row.PartsUploaded, UploadedAt: row.UploadedAt, B2ID: row.B2ID,
	}
}

func fileRowFromDTO(dto fileRowDTO) FileRow {
	return FileRow{
		ID: dto.ID, ChangeID: dto.ChangeID, Path: dto.Path, Size: dto.Size,
		KeyCipher: dto.KeyCipher, KeyNonce: dto.KeyNonce, Parts: dto.Parts,
		PartsUploaded: dto.PartsUploaded, UploadedAt: dto.UploadedAt, B2ID: dto.B2ID,
	}
}

type fileRowDTO struct {
	ID            string  `json:"id"`
	ChangeID      string  `json:"change_id"`
	Path          string  `json:"path"`
	Size          int64   `json:"size"`
	Parts         int     `json:"parts"`
	PartsUploaded int     `json:"parts_uploaded"`
	KeyCipher     string  `json:"key_cipher"`
	KeyNonce      string  `json:"key_nonce"`
	UploadedAt    int64   `json:"uploaded_at"`
	B2ID          *string `json:"b2_id"`
}

type RemoteFileAPI interface {
	Upload(userID, fileName string, cipher []byte) error
	FetchRow(id string) (*FileRow, error)
	InsertRow(id, userID, keyCipher, keyNonce string, parts int, size int64) error
	MarkUploaded(id string, uploadedAt int64, partsUploaded int) error
	SyncUploaded(id string, uploadedAt int64, partsUploaded int) error
	DeleteStorageObject(userID, fileName string) error
	DeleteRow(id string) error
	Download(userID, fileName string) ([]byte, error)
}

type SupabaseFileAPI struct {
	Client *supabase.Client
}

const (
	fileBucket = "media"
	fileTable  = "files"
)

func (a *SupabaseFileAPI) Upload(userID, fileName string, cipher []byte) error {
	return a.Client.StorageUpload(fileBucket, userID+"/"+fileName, cipher, true)
}

func (a *SupabaseFileAPI) FetchRow(id string) (*FileRow, error) {
	data, err := a.Client.Select(fileTable, "select=*&id=eq."+url.QueryEscape(id))
	if err != nil {
		return nil, err
	}
	var rows []fileRowDTO
	if err := json.Unmarshal(data, &rows); err != nil {
		return nil, err
	}
	if len(rows) == 0 {
		return nil, nil
	}
	row := fileRowFromDTO(rows[0])
	return &row, nil
}

func (a *SupabaseFileAPI) InsertRow(id, userID, keyCipher, keyNonce string, parts int, size int64) error {
	return a.Client.Insert(fileTable, map[string]any{
		"id":         id,
		"user_id":    userID,
		"key_cipher": keyCipher,
		"key_nonce":  keyNonce,
		"parts":      parts,
		"size":       size,
	})
}

func (a *SupabaseFileAPI) MarkUploaded(id string, uploadedAt int64, partsUploaded int) error {
	return a.Client.Update(
		fileTable,
		"id=eq."+url.QueryEscape(id)+"&uploaded_at=eq.0",
		map[string]any{"uploaded_at": uploadedAt, "parts_uploaded": partsUploaded},
	)
}

func (a *SupabaseFileAPI) SyncUploaded(id string, uploadedAt int64, partsUploaded int) error {
	return a.Client.Update(
		fileTable,
		"id=eq."+url.QueryEscape(id)+"&uploaded_at=lt."+fmt.Sprintf("%d", uploadedAt),
		map[string]any{"uploaded_at": uploadedAt, "parts_uploaded": partsUploaded},
	)
}

func (a *SupabaseFileAPI) DeleteStorageObject(userID, fileName string) error {
	return a.Client.StorageDelete(fileBucket, userID+"/"+fileName)
}

func (a *SupabaseFileAPI) DeleteRow(id string) error {
	return a.Client.Delete(fileTable, "id=eq."+url.QueryEscape(id))
}

func (a *SupabaseFileAPI) Download(userID, fileName string) ([]byte, error) {
	return a.Client.StorageDownload(fileBucket, userID+"/"+fileName)
}

type ThumbnailKeys struct {
	CipherNonce string `json:"cipher_nonce"`
	KeyCipher   string `json:"key_cipher"`
	KeyNonce    string `json:"key_nonce"`
}

type ThumbnailNotFoundError struct {
	Path string
}

func (e *ThumbnailNotFoundError) Error() string {
	return "Thumbnail not found: " + e.Path
}

type RemoteThumbnailAPI interface {
	Upload(userID, rowID string, cipher []byte) error
	UpsertKeys(changeID string, keys ThumbnailKeys) error
	FetchKeys(changeID string) (*ThumbnailKeys, error)
	Download(userID, rowID string) ([]byte, error)
	Delete(userID, rowID string) error
	DeleteKeys(changeID string) error
}

type SupabaseThumbnailAPI struct {
	Client *supabase.Client
}

const (
	thumbnailBucket = "thmbs"
	thumbnailTable  = "thmbs"
)

func (a *SupabaseThumbnailAPI) Upload(userID, rowID string, cipher []byte) error {
	return a.Client.StorageUpload(thumbnailBucket, userID+"/"+rowID, cipher, true)
}

func (a *SupabaseThumbnailAPI) UpsertKeys(changeID string, keys ThumbnailKeys) error {
	return a.Client.Upsert(thumbnailTable, map[string]any{
		"id":           changeID,
		"cipher_nonce": keys.CipherNonce,
		"key_cipher":   keys.KeyCipher,
		"key_nonce":    keys.KeyNonce,
	}, "id")
}

func (a *SupabaseThumbnailAPI) FetchKeys(changeID string) (*ThumbnailKeys, error) {
	data, err := a.Client.Select(thumbnailTable, "select=*&id=eq."+url.QueryEscape(changeID))
	if err != nil {
		return nil, err
	}
	var rows []ThumbnailKeys
	if err := json.Unmarshal(data, &rows); err != nil {
		return nil, err
	}
	if len(rows) == 0 {
		return nil, nil
	}
	return &rows[0], nil
}

func (a *SupabaseThumbnailAPI) Download(userID, rowID string) ([]byte, error) {
	path := userID + "/" + rowID
	data, err := a.Client.StorageDownload(thumbnailBucket, path)
	if err != nil {
		if supabase.IsNotFound(err) {
			return nil, &ThumbnailNotFoundError{Path: path}
		}
		return nil, err
	}
	return data, nil
}

func (a *SupabaseThumbnailAPI) Delete(userID, rowID string) error {
	return a.Client.StorageDelete(thumbnailBucket, userID+"/"+rowID)
}

func (a *SupabaseThumbnailAPI) DeleteKeys(changeID string) error {
	return a.Client.Delete(thumbnailTable, "id=eq."+url.QueryEscape(changeID))
}

func IsNetworkFailure(err error) bool {
	if err == nil {
		return false
	}
	var requestErr *supabase.NetworkError
	if errors.As(err, &requestErr) {
		return true
	}
	var netErr net.Error
	if errors.As(err, &netErr) {
		return true
	}
	var urlErr *url.Error
	if errors.As(err, &urlErr) {
		return true
	}
	if errors.Is(err, syscall.ECONNREFUSED) || errors.Is(err, syscall.ENETUNREACH) ||
		errors.Is(err, syscall.EHOSTUNREACH) || errors.Is(err, syscall.ECONNRESET) {
		return true
	}
	message := strings.ToLower(err.Error())
	for _, needle := range []string{
		"connection refused", "no such host", "network is unreachable",
		"host is unreachable", "timeout", "connection reset", "broken pipe", "eof",
	} {
		if strings.Contains(message, needle) {
			return true
		}
	}
	return false
}
