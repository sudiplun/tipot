package sync

import (
	"encoding/json"
	"sort"

	"github.com/sudiplun/tipot-core/crypto"
	"github.com/sudiplun/tipot-core/store"
	"github.com/sudiplun/tipot-core/wire"
)

type PushResult struct {
	Pushed  int
	HasMore bool
}

type FetchResult struct {
	Applied int
	Failed  int
}

type MapSyncSteps interface {
	Push() (PushResult, error)
	Fetch() (FetchResult, error)
}

type MapSyncService struct {
	Crypto      *crypto.Service
	Changes     ChangeQueue
	Remote      RemoteSyncAPI
	Preferences Preferences
	Store       RowStore
	UserID      string
	DeviceID    string
	MasterKey   func() ([]byte, bool)
	NowISO      func() string
}

const ItemBatchLimit = 100

func (m *MapSyncService) nowISO() string {
	if m.NowISO != nil {
		return m.NowISO()
	}
	return wire.NowISO()
}

func mapPushTaskList() []wire.SyncChangeTask {
	tasks := make([]wire.SyncChangeTask, 0, len(wire.MapPushTasks))
	for task := range wire.MapPushTasks {
		tasks = append(tasks, task)
	}
	sort.Slice(tasks, func(i, j int) bool { return tasks[i] < tasks[j] })
	return tasks
}

func (m *MapSyncService) Push() (PushResult, error) {
	if _, ok := m.MasterKey(); !ok {
		return PushResult{}, nil
	}
	batches := []wire.TableChanges{}
	queued := []wire.Change{}
	hasMore := false
	pushTasks := mapPushTaskList()

	for _, table := range wire.SyncTables {
		limit := 0
		if table == "item" {
			limit = ItemBatchLimit
		}
		rows, err := m.Changes.ChangesForTableAndTypes(table, pushTasks, limit)
		if err != nil {
			return PushResult{}, err
		}
		if len(rows) == 0 {
			continue
		}
		rawChanges := []json.RawMessage{}
		for _, change := range rows {
			var decoded map[string]any
			if err := json.Unmarshal([]byte(change.Data), &decoded); err != nil || decoded == nil {
				continue
			}
			encoded, err := json.Marshal(decoded)
			if err != nil {
				continue
			}
			rawChanges = append(rawChanges, encoded)
			queued = append(queued, change)
		}
		if len(rawChanges) == 0 {
			continue
		}
		batches = append(batches, wire.TableChanges{Table: table, Changes: rawChanges})
		if table == "item" && limit > 0 && len(rows) >= limit {
			hasMore = true
		}
	}
	if len(batches) == 0 {
		return PushResult{}, nil
	}

	states := []store.RowStateUpdate{}
	for _, change := range queued {
		rowID := afterPipe(change.ID)
		if rowID == "" {
			continue
		}
		states = append(states, store.RowStateUpdate{Table: change.Name, RowID: rowID, State: wire.SyncUploading})
	}
	if err := m.Changes.SetRowStates(states); err != nil {
		return PushResult{}, err
	}
	if err := m.Remote.PushChanges(m.DeviceID, batches); err != nil {
		revert := make([]store.RowStateUpdate, len(states))
		for i, state := range states {
			revert[i] = store.RowStateUpdate{Table: state.Table, RowID: state.RowID, State: wire.SyncInitial}
		}
		_ = m.Changes.SetRowStates(revert)
		var remoteErr *RemoteSyncError
		if asRemoteError(err, &remoteErr) && remoteErr.PlanExpired() {
			_ = m.Preferences.Put(wire.PrefHasValidPlan, "no")
		}
		return PushResult{}, err
	}

	advances := []store.ChangeAdvance{}
	for _, change := range queued {
		current, ok := wire.SyncChangeTaskFromValue(change.Type)
		if !ok {
			continue
		}
		next := wire.NextTaskType(current)
		var nextType *wire.SyncChangeTask
		if next != wire.Delete {
			value := next
			nextType = &value
		}
		advances = append(advances, store.ChangeAdvance{
			ID:        change.ID,
			Data:      change.Data,
			Type:      change.Type,
			Table:     change.Name,
			RowID:     afterPipe(change.ID),
			NextType:  nextType,
			NextState: wire.NextSyncState(current),
		})
	}
	if err := m.Changes.AdvanceAll(advances); err != nil {
		return PushResult{}, err
	}
	_ = m.Preferences.Put(wire.PrefHasValidPlan, "yes")
	return PushResult{Pushed: len(queued), HasMore: hasMore}, nil
}

type decodedRow struct {
	table        string
	rowID        string
	changeID     string
	deleted      bool
	clean        map[string]any
	hasThumbnail bool
	encrypted    wire.EncryptedChangeRow
}

func (d decodedRow) toServerRow() store.ServerRow {
	return store.ServerRow{
		Table:        d.table,
		RowID:        d.rowID,
		Row:          d.clean,
		HasThumbnail: d.hasThumbnail,
		Deleted:      d.deleted,
	}
}

func (m *MapSyncService) Fetch() (FetchResult, error) {
	key, ok := m.MasterKey()
	if !ok {
		return FetchResult{}, nil
	}
	lastAt, hasLastAt, err := m.Preferences.Get(wire.PrefLastChangesFetchedAt)
	if err != nil {
		return FetchResult{}, err
	}
	if !hasLastAt || lastAt == "" {
		lastAt = wire.InitialChangeCursor
	}
	cursorBeforeFetch := m.nowISO()

	response, err := m.Remote.FetchChanges(m.DeviceID, lastAt)
	if err != nil {
		var remoteErr *RemoteSyncError
		if asRemoteError(err, &remoteErr) && remoteErr.PlanExpired() {
			_ = m.Preferences.Put(wire.PrefHasValidPlan, "no")
		}
		return FetchResult{}, err
	}

	applied := 0
	maxServerAt := ""
	decoded := []decodedRow{}
	failed := []failedRow{}
	for _, table := range wire.SyncTables {
		rows := response[table]
		for _, element := range rows {
			var row wire.EncryptedChangeRow
			if err := json.Unmarshal(element, &row); err != nil {
				continue
			}
			if row.ServerAt != "" && row.ServerAt > maxServerAt {
				maxServerAt = row.ServerAt
			}
			parsed, err := m.decodeRow(table, row, key)
			if err != nil {
				failed = append(failed, failedRow{table: table, encrypted: row})
				continue
			}
			if parsed == nil {
				continue
			}
			decoded = append(decoded, *parsed)
		}
	}

	appliedRows := []decodedRow{}
	if len(decoded) > 0 {
		serverRows := make([]store.ServerRow, len(decoded))
		for i, row := range decoded {
			serverRows[i] = row.toServerRow()
		}
		if err := m.Store.ApplyServerRows(serverRows); err != nil {
			for _, row := range decoded {
				if err := m.Store.ApplyServerRows([]store.ServerRow{row.toServerRow()}); err != nil {
					failed = append(failed, failedRow{table: row.table, encrypted: row.encrypted})
					continue
				}
				appliedRows = append(appliedRows, row)
			}
		} else {
			appliedRows = decoded
		}
	}

	tasks := []wire.Change{}
	for _, row := range appliedRows {
		if !row.deleted {
			if task, err := m.fetchTaskFor(row); err == nil && task != nil {
				tasks = append(tasks, *task)
			} else if err != nil {
				failed = append(failed, failedRow{table: row.table, encrypted: row.encrypted})
				continue
			}
		}
		applied++
	}
	if err := m.Changes.UpsertChanges(tasks); err != nil {
		return FetchResult{}, err
	}

	stillFailing := 0
	for _, row := range failed {
		okRow, err := m.applyRow(row.table, row.encrypted, key)
		if err != nil || !okRow {
			stillFailing++
			continue
		}
		applied++
	}

	if len(response) > 0 && stillFailing == 0 {
		cursor := maxServerAt
		if remote, ok := m.Remote.(ServerCursor); ok && cursor == "" {
			cursor = remote.FetchCursor()
		}
		if cursor == "" {
			cursor = cursorBeforeFetch
		}
		_ = m.Preferences.Put(wire.PrefLastChangesFetchedAt, cursor)
	}
	_ = m.Preferences.Put(wire.PrefHasValidPlan, "yes")
	return FetchResult{Applied: applied, Failed: stillFailing}, nil
}

type failedRow struct {
	table     string
	encrypted wire.EncryptedChangeRow
}

func (m *MapSyncService) applyRow(table string, encrypted wire.EncryptedChangeRow, masterKey []byte) (bool, error) {
	row, err := m.decodeRow(table, encrypted, masterKey)
	if err != nil || row == nil {
		return false, nil
	}
	if err := m.Store.ApplyServerRows([]store.ServerRow{row.toServerRow()}); err != nil {
		return false, err
	}
	if !row.deleted {
		task, err := m.fetchTaskFor(*row)
		if err != nil {
			return true, err
		}
		if task != nil {
			if err := m.Changes.UpsertChange(*task); err != nil {
				return false, err
			}
		}
	}
	return true, nil
}

func (m *MapSyncService) decodeRow(table string, encrypted wire.EncryptedChangeRow, masterKey []byte) (*decodedRow, error) {
	plain, err := m.Crypto.DecryptChange(encrypted.ToChangeCipher(), masterKey)
	if err != nil {
		return nil, err
	}
	row, err := wire.DecodeRow(plain)
	if err != nil {
		return nil, err
	}
	rowID, ok := row["id"].(string)
	if !ok || rowID == "" {
		return nil, nil
	}
	deleted := 0
	if raw, exists := row["deleted"]; exists && raw != nil {
		deleted = wire.NumberToInt(raw, 0)
	}
	hasThumbnail := false
	if raw, exists := row["thumbnail"]; exists && raw != nil {
		hasThumbnail = wire.NumberToInt(raw, 0) == 1
	}
	clean := make(map[string]any, len(row))
	for k, v := range row {
		if k == "deleted" || k == "thumbnail" {
			continue
		}
		clean[k] = v
	}
	return &decodedRow{
		table:        table,
		rowID:        rowID,
		changeID:     encrypted.ID,
		deleted:      deleted > 0,
		clean:        clean,
		hasThumbnail: hasThumbnail,
		encrypted:    encrypted,
	}, nil
}

func (m *MapSyncService) fetchTaskFor(row decodedRow) (*wire.Change, error) {
	if raw, ok := row.clean["updated_at"]; ok && raw != nil {
		localUpdatedAt, err := m.Store.UpdatedAt(row.table, row.rowID)
		if err != nil {
			return nil, err
		}
		serverUpdatedAt := wire.NumberToLong(raw, 0)
		if localUpdatedAt != nil && *localUpdatedAt != serverUpdatedAt {
			return nil, nil
		}
	}
	task := wire.MediaTaskFor(row.table, row.clean, row.hasThumbnail)
	if task == nil {
		return nil, nil
	}
	mediaData, err := m.Store.LocalData(row.table, row.rowID)
	if err != nil {
		return nil, err
	}
	if mediaData == nil {
		mediaData = DecodeDataMap(row.clean["data"])
	}
	var mapJSON *string
	if mediaData != nil {
		encoded, err := json.Marshal(mediaData)
		if err != nil {
			return nil, err
		}
		value := string(encoded)
		mapJSON = &value
	}
	return &wire.Change{
		ID:   row.changeID,
		Name: row.table,
		Data: "",
		Type: int(*task),
		Map:  mapJSON,
	}, nil
}

func DecodeDataMap(value any) map[string]any {
	switch v := value.(type) {
	case map[string]any:
		return v
	case string:
		if v == "" {
			return nil
		}
		var out map[string]any
		if err := json.Unmarshal([]byte(v), &out); err != nil {
			return nil
		}
		return out
	default:
		return nil
	}
}

func afterPipe(value string) string {
	for i := 0; i < len(value); i++ {
		if value[i] == '|' {
			return value[i+1:]
		}
	}
	return ""
}

func splitChangeID(changeID string) (string, string, bool) {
	for i := 0; i < len(changeID); i++ {
		if changeID[i] == '|' {
			left := changeID[:i]
			right := changeID[i+1:]
			if left != "" && right != "" {
				return left, right, true
			}
			return "", "", false
		}
	}
	return "", "", false
}

func asRemoteError(err error, target **RemoteSyncError) bool {
	remoteErr, ok := err.(*RemoteSyncError)
	if ok {
		*target = remoteErr
	}
	return ok
}
