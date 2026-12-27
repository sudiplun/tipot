package notes

import (
	"crypto/rand"
	"database/sql"
	"encoding/hex"
	"errors"
	"strings"

	"github.com/sudiplun/tipot-core/crypto"
	"github.com/sudiplun/tipot-core/store"
	"github.com/sudiplun/tipot-core/wire"
)

const (
	TableCategory = "category"
	TableGroup    = "itemgroup"
	TableItem     = "item"
	DeleteTask    = 1
	DndTitle      = "DND"
	SearchLimit   = 50
)

var colors = []string{
	"#06b6d4", "#0ea5e9", "#3b82f6", "#6366f1", "#8b5cf6", "#ec4899",
	"#14b8a6", "#22c55e", "#84cc16", "#eab308", "#f97316", "#ef4444",
}

func ColorFor(index int) string {
	if index < 0 {
		index = 0
	}
	return colors[index%len(colors)]
}

type Session struct {
	UserID    string
	DeviceID  string
	MasterKey []byte
}

type SessionProvider func() (Session, bool)

type Queue interface {
	GetChange(id string) (*wire.Change, error)
	UpsertChange(change wire.Change) error
	UpsertChanges(changes []wire.Change) error
	InsertMissingChanges(changes []wire.Change) error
}

type Service struct {
	DB          *store.Store
	Crypto      *crypto.Service
	Session     SessionProvider
	Preferences *store.Preferences
	Changes     Queue
	Now         func() int64
	OnChanged   func()
}

const (
	categoryColumns      = "id, profile_id, title, color, position, archived_at, trashed_at, at, state, updated_at, thumbnail"
	groupColumns         = "id, category_id, title, pinned, position, archived_at, trashed_at, color, at, updated_at, thumbnail, data, state"
	itemColumns          = "id, group_id, text, starred, pinned, archived_at, trashed_at, type, data, at, updated_at, thumbnail, state"
	TrashRetentionMillis = int64(30 * 24 * 60 * 60 * 1000)
)

func (s *Service) now() int64 {
	if s.Now != nil {
		return s.Now()
	}
	return wire.NowMillis()
}

func randomID() string {
	buf := make([]byte, 16)
	_, _ = rand.Read(buf)
	return hex.EncodeToString(buf)
}

func rowMap(columns []string, values []any) map[string]any {
	row := make(map[string]any, len(columns))
	for i, column := range columns {
		if bytes, ok := values[i].([]byte); ok {
			row[column] = string(bytes)
		} else {
			row[column] = values[i]
		}
	}
	return row
}

func queryMaps(db *sql.DB, query string, args ...any) ([]map[string]any, error) {
	rows, err := db.Query(query, args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	columns, err := rows.Columns()
	if err != nil {
		return nil, err
	}
	values := make([]any, len(columns))
	pointers := make([]any, len(columns))
	for i := range values {
		pointers[i] = &values[i]
	}
	out := []map[string]any{}
	for rows.Next() {
		if err := rows.Scan(pointers...); err != nil {
			return nil, err
		}
		out = append(out, rowMap(columns, values))
	}
	return out, rows.Err()
}

func (s *Service) one(query string, args ...any) (map[string]any, bool, error) {
	rows, err := s.DB.DB().Query(query, args...)
	if err != nil {
		return nil, false, err
	}
	defer rows.Close()
	columns, err := rows.Columns()
	if err != nil {
		return nil, false, err
	}
	if !rows.Next() {
		return nil, false, rows.Err()
	}
	values := make([]any, len(columns))
	pointers := make([]any, len(columns))
	for i := range values {
		pointers[i] = &values[i]
	}
	if err := rows.Scan(pointers...); err != nil {
		return nil, false, err
	}
	return rowMap(columns, values), true, nil
}

func (s *Service) Categories() ([]map[string]any, error) {
	return queryMaps(
		s.DB.DB(),
		"SELECT "+categoryColumns+" FROM category WHERE archived_at = 0 AND trashed_at = 0 AND title != ? ORDER BY position ASC",
		DndTitle,
	)
}

func (s *Service) ArchivedCategories() ([]map[string]any, error) {
	return queryMaps(
		s.DB.DB(),
		"SELECT "+categoryColumns+" FROM category WHERE archived_at > 0 AND trashed_at = 0 AND title != ? ORDER BY position ASC",
		DndTitle,
	)
}

func (s *Service) TrashedCategories() ([]map[string]any, error) {
	return queryMaps(
		s.DB.DB(),
		"SELECT "+categoryColumns+" FROM category WHERE trashed_at > 0 AND title != ? ORDER BY position ASC",
		DndTitle,
	)
}

func (s *Service) Groups(categoryID string) ([]map[string]any, error) {
	return queryMaps(
		s.DB.DB(),
		"SELECT "+groupColumns+" FROM itemgroup WHERE category_id = ? AND archived_at = 0 AND trashed_at = 0 ORDER BY position ASC",
		categoryID,
	)
}

func (s *Service) DndGroups() ([]map[string]any, error) {
	return queryMaps(
		s.DB.DB(),
		"SELECT g.id, g.category_id, g.title, g.pinned, g.position, g.archived_at, g.trashed_at, g.color, g.at, g.updated_at, g.thumbnail, g.data, g.state "+
			"FROM itemgroup g INNER JOIN category c ON g.category_id = c.id "+
			"WHERE c.title = ? AND g.archived_at = 0 AND g.trashed_at = 0 ORDER BY g.position ASC",
		DndTitle,
	)
}

func (s *Service) ArchivedGroups() ([]map[string]any, error) {
	return queryMaps(
		s.DB.DB(),
		"SELECT "+groupColumns+" FROM itemgroup WHERE archived_at > 0 AND trashed_at = 0 ORDER BY position ASC",
	)
}

func (s *Service) TrashedGroups() ([]map[string]any, error) {
	return queryMaps(
		s.DB.DB(),
		"SELECT "+groupColumns+" FROM itemgroup WHERE trashed_at > 0 ORDER BY position ASC",
	)
}

func (s *Service) Items(groupID string) ([]map[string]any, error) {
	return queryMaps(
		s.DB.DB(),
		"SELECT "+itemColumns+" FROM item WHERE group_id = ? AND archived_at = 0 AND trashed_at = 0 ORDER BY at DESC",
		groupID,
	)
}

func (s *Service) PreviewItems() ([]map[string]any, error) {
	return queryMaps(
		s.DB.DB(),
		"SELECT group_id, text, type, MAX(at) AS at FROM item WHERE archived_at = 0 AND trashed_at = 0 GROUP BY group_id",
	)
}

func (s *Service) StarredItems() ([]map[string]any, error) {
	return queryMaps(
		s.DB.DB(),
		"SELECT "+itemColumns+" FROM item WHERE starred = 1 AND archived_at = 0 AND trashed_at = 0 ORDER BY at DESC",
	)
}

func (s *Service) ArchivedItems() ([]map[string]any, error) {
	return queryMaps(
		s.DB.DB(),
		"SELECT "+itemColumns+" FROM item WHERE archived_at > 0 AND trashed_at = 0 ORDER BY at DESC",
	)
}

func (s *Service) TrashedItems() ([]map[string]any, error) {
	return queryMaps(
		s.DB.DB(),
		"SELECT "+itemColumns+" FROM item WHERE trashed_at > 0 ORDER BY at DESC",
	)
}

func (s *Service) Search(query string) ([]map[string]any, error) {
	trimmed := strings.TrimSpace(query)
	if trimmed == "" {
		return []map[string]any{}, nil
	}
	return queryMaps(
		s.DB.DB(),
		"SELECT "+itemColumns+" FROM item WHERE text LIKE ? AND archived_at = 0 AND trashed_at = 0 ORDER BY at DESC LIMIT ?",
		"%"+trimmed+"%", SearchLimit,
	)
}

func (s *Service) getCategory(id string) (map[string]any, bool, error) {
	return s.one("SELECT "+categoryColumns+" FROM category WHERE id = ?", id)
}

func (s *Service) getGroup(id string) (map[string]any, bool, error) {
	return s.one("SELECT "+groupColumns+" FROM itemgroup WHERE id = ?", id)
}

func (s *Service) getItem(id string) (map[string]any, bool, error) {
	return s.one("SELECT "+itemColumns+" FROM item WHERE id = ?", id)
}

func (s *Service) nextTopHomePosition() (int, error) {
	var minCategory, minDnd sql.NullInt64
	if err := s.DB.DB().QueryRow(
		"SELECT MIN(position) FROM category WHERE title != ?", DndTitle,
	).Scan(&minCategory); err != nil {
		return 0, err
	}
	if err := s.DB.DB().QueryRow(
		"SELECT MIN(g.position) FROM itemgroup g INNER JOIN category c ON g.category_id = c.id WHERE c.title = ? AND g.archived_at = 0",
		DndTitle,
	).Scan(&minDnd); err != nil {
		return 0, err
	}
	hasValue := false
	minPos := 0
	if minCategory.Valid {
		minPos = int(minCategory.Int64)
		hasValue = true
	}
	if minDnd.Valid && (!hasValue || int(minDnd.Int64) < minPos) {
		minPos = int(minDnd.Int64)
		hasValue = true
	}
	if !hasValue {
		return 0, nil
	}
	return minPos - 1000, nil
}

func (s *Service) enqueue(table string, row map[string]any, deleteTask int) error {
	return s.enqueueWithMedia(table, row, deleteTask, false)
}

func (s *Service) enqueueWithMedia(table string, row map[string]any, deleteTask int, mediaChanges bool) error {
	if s.Preferences != nil {
		value, ok, err := s.Preferences.Get(wire.PrefHasEncryptionKeys)
		if err != nil {
			return err
		}
		if !ok || value != "yes" {
			return s.markUnsynced(table, row)
		}
	}
	if s.Session == nil || s.Changes == nil {
		return nil
	}
	session, ok := s.Session()
	if !ok {
		if s.Preferences != nil {
			_ = s.Preferences.Delete(wire.PrefPushedLocalContentForSync)
		}
		return s.markUnsynced(table, row)
	}
	rowID, _ := wire.ContentString(row["id"])
	if rowID == "" {
		return errors.New("row is missing id")
	}
	var pending *wire.SyncChangeTask
	existing, err := s.Changes.GetChange(session.UserID + "|" + rowID)
	if err != nil {
		return err
	}
	if existing != nil {
		if task, ok := wire.SyncChangeTaskFromValue(existing.Type); ok {
			pending = &task
		}
	}
	enqueuer := &wire.Enqueuer{Crypto: s.Crypto}
	enqueued, err := enqueuer.Build(
		row, table, session.MasterKey, session.UserID, session.DeviceID,
		wire.EnqueueOptions{DeleteTask: deleteTask, MediaChanges: &mediaChanges, Pending: pending},
	)
	if err != nil {
		return err
	}
	if err := s.Changes.UpsertChange(enqueued.Change); err != nil {
		return err
	}
	if deleteTask == 0 {
		if err := s.enqueueStarterParent(table, row); err != nil {
			return err
		}
	}
	if s.OnChanged != nil {
		s.OnChanged()
	}
	return nil
}

func (s *Service) markUnsynced(table string, row map[string]any) error {
	id := wire.GetString(row, "id", "")
	if _, err := s.DB.DB().Exec("DELETE FROM change WHERE substr(id, instr(id, '|') + 1) = ?", id); err != nil {
		return err
	}
	if table != TableItem {
		return nil
	}
	_, err := s.DB.DB().Exec("UPDATE item SET state = ? WHERE id = ?", int(wire.SyncInitial), id)
	return err
}

func (s *Service) CreateCategory(title string, color string) (map[string]any, error) {
	trimmed := strings.TrimSpace(title)
	if trimmed == "" {
		return nil, errors.New("a category needs a title")
	}
	var count int
	if err := s.DB.DB().QueryRow("SELECT COUNT(*) FROM category").Scan(&count); err != nil {
		return nil, err
	}
	id := randomID()
	at := s.now()
	if color == "" {
		color = ColorFor(count)
	}
	position, err := s.nextTopHomePosition()
	if err != nil {
		return nil, err
	}
	if _, err := s.DB.DB().Exec(
		"INSERT INTO category(id, profile_id, title, color, position, archived_at, at, state, updated_at, thumbnail) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
		id, nil, trimmed, color, position, 0, at, 0, at, nil,
	); err != nil {
		return nil, err
	}
	row, ok, err := s.getCategory(id)
	if err != nil {
		return nil, err
	}
	if !ok {
		return nil, errors.New("category was not created")
	}
	if err := s.enqueue(TableCategory, row, 0); err != nil {
		return nil, err
	}
	return row, nil
}

func (s *Service) UpdateCategory(id, title, color string) (map[string]any, error) {
	existing, ok, err := s.getCategory(id)
	if err != nil {
		return nil, err
	}
	if !ok {
		return nil, nil
	}
	trimmed := strings.TrimSpace(title)
	if trimmed == "" {
		return nil, errors.New("a category needs a title")
	}
	if color == "" {
		color = wire.GetString(existing, "color", ColorFor(0))
	}
	if _, err := s.DB.DB().Exec(
		"UPDATE category SET title = ?, color = ?, updated_at = ? WHERE id = ?",
		trimmed, color, s.now(), id,
	); err != nil {
		return nil, err
	}
	row, _, err := s.getCategory(id)
	if err != nil {
		return nil, err
	}
	if err := s.enqueue(TableCategory, row, 0); err != nil {
		return nil, err
	}
	return row, nil
}

func (s *Service) ArchiveCategory(id string) (map[string]any, error) {
	existing, ok, err := s.getCategory(id)
	if err != nil || !ok {
		return nil, err
	}
	if wire.GetString(existing, "title", "") == DndTitle {
		return nil, nil
	}
	now := s.now()
	if _, err := s.DB.DB().Exec(
		"UPDATE category SET archived_at = ?, trashed_at = 0, updated_at = ? WHERE id = ?", now, now, id,
	); err != nil {
		return nil, err
	}
	row, _, err := s.getCategory(id)
	if err != nil {
		return nil, err
	}
	if err := s.enqueue(TableCategory, row, 0); err != nil {
		return nil, err
	}
	return row, nil
}

func (s *Service) RestoreCategory(id string) (map[string]any, error) {
	_, ok, err := s.getCategory(id)
	if err != nil || !ok {
		return nil, err
	}
	if _, err := s.DB.DB().Exec(
		"UPDATE category SET archived_at = 0, updated_at = ? WHERE id = ?", s.now(), id,
	); err != nil {
		return nil, err
	}
	row, _, err := s.getCategory(id)
	if err != nil {
		return nil, err
	}
	if err := s.enqueue(TableCategory, row, 0); err != nil {
		return nil, err
	}
	return row, nil
}

func (s *Service) TrashCategory(id string) (map[string]any, error) {
	existing, ok, err := s.getCategory(id)
	if err != nil || !ok {
		return nil, err
	}
	if wire.GetString(existing, "title", "") == DndTitle {
		return nil, nil
	}
	now := s.now()
	if _, err := s.DB.DB().Exec(
		"UPDATE category SET trashed_at = ?, archived_at = 0, updated_at = ? WHERE id = ?", now, now, id,
	); err != nil {
		return nil, err
	}
	row, _, err := s.getCategory(id)
	if err != nil {
		return nil, err
	}
	if err := s.enqueue(TableCategory, row, 0); err != nil {
		return nil, err
	}
	return row, nil
}

func (s *Service) UntrashCategory(id string) (map[string]any, error) {
	_, ok, err := s.getCategory(id)
	if err != nil || !ok {
		return nil, err
	}
	if _, err := s.DB.DB().Exec(
		"UPDATE category SET trashed_at = 0, updated_at = ? WHERE id = ?", s.now(), id,
	); err != nil {
		return nil, err
	}
	row, _, err := s.getCategory(id)
	if err != nil {
		return nil, err
	}
	if err := s.enqueue(TableCategory, row, 0); err != nil {
		return nil, err
	}
	return row, nil
}

func (s *Service) DeleteCategoryCascade(id string) (bool, error) {
	existing, ok, err := s.getCategory(id)
	if err != nil || !ok {
		return false, err
	}
	if wire.GetString(existing, "title", "") == DndTitle {
		return false, nil
	}
	groups, err := queryMaps(s.DB.DB(), "SELECT id FROM itemgroup WHERE category_id = ?", id)
	if err != nil {
		return false, err
	}
	for _, group := range groups {
		groupID := wire.GetString(group, "id", "")
		if _, err := s.DeleteGroupCascade(groupID); err != nil {
			return false, err
		}
	}
	if _, err := s.DB.DB().Exec("DELETE FROM category WHERE id = ?", id); err != nil {
		return false, err
	}
	existing["updated_at"] = s.now()
	if err := s.enqueue(TableCategory, existing, DeleteTask); err != nil {
		return false, err
	}
	return true, nil
}

func (s *Service) CreateGroup(categoryID, title, color string) (map[string]any, error) {
	trimmed := strings.TrimSpace(title)
	if trimmed == "" {
		return nil, errors.New("a group needs a title")
	}
	if categoryID == "" {
		dndID, err := s.DndCategoryID()
		if err != nil {
			return nil, err
		}
		categoryID = dndID
	}
	category, ok, err := s.getCategory(categoryID)
	if err != nil {
		return nil, err
	}
	if !ok {
		return nil, errors.New("category not found")
	}
	var count int
	if err := s.DB.DB().QueryRow("SELECT COUNT(*) FROM itemgroup WHERE category_id = ?", categoryID).Scan(&count); err != nil {
		return nil, err
	}
	var top sql.NullInt64
	if err := s.DB.DB().QueryRow("SELECT MIN(position) FROM itemgroup WHERE category_id = ?", categoryID).Scan(&top); err != nil {
		return nil, err
	}
	position := 0
	if top.Valid {
		position = int(top.Int64) - 1000
	}
	if wire.GetString(category, "title", "") == DndTitle {
		position, err = s.nextTopHomePosition()
		if err != nil {
			return nil, err
		}
	}
	id := randomID()
	at := s.now()
	if color == "" {
		color = ColorFor(count)
	}
	if _, err := s.DB.DB().Exec(
		"INSERT INTO itemgroup(id, category_id, title, pinned, position, archived_at, color, at, updated_at, thumbnail, data, state) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
		id, categoryID, trimmed, 0, position, 0, color, at, at, nil, nil, 0,
	); err != nil {
		return nil, err
	}
	row, _, err := s.getGroup(id)
	if err != nil {
		return nil, err
	}
	if err := s.enqueue(TableGroup, row, 0); err != nil {
		return nil, err
	}
	return row, nil
}

func (s *Service) UpdateGroup(id, title, categoryID, color string, data *string) (map[string]any, error) {
	existing, ok, err := s.getGroup(id)
	if err != nil {
		return nil, err
	}
	if !ok {
		return nil, nil
	}
	trimmed := strings.TrimSpace(title)
	if trimmed == "" {
		return nil, errors.New("a group needs a title")
	}
	if categoryID == "" {
		categoryID = wire.GetString(existing, "category_id", "")
	}
	if color == "" {
		color = wire.GetString(existing, "color", ColorFor(0))
	}
	var dataValue any
	if data != nil {
		dataValue = *data
	} else if existing["data"] != nil {
		dataValue = existing["data"]
	}
	if _, err := s.DB.DB().Exec(
		"UPDATE itemgroup SET title = ?, category_id = ?, color = ?, data = ?, updated_at = ? WHERE id = ?",
		trimmed, categoryID, color, dataValue, s.now(), id,
	); err != nil {
		return nil, err
	}
	row, _, err := s.getGroup(id)
	if err != nil {
		return nil, err
	}
	if err := s.enqueue(TableGroup, row, 0); err != nil {
		return nil, err
	}
	return row, nil
}

func (s *Service) ArchiveGroup(id string) (map[string]any, error) {
	_, ok, err := s.getGroup(id)
	if err != nil || !ok {
		return nil, err
	}
	now := s.now()
	if _, err := s.DB.DB().Exec(
		"UPDATE itemgroup SET archived_at = ?, trashed_at = 0, updated_at = ? WHERE id = ?", now, now, id,
	); err != nil {
		return nil, err
	}
	row, _, err := s.getGroup(id)
	if err != nil {
		return nil, err
	}
	if err := s.enqueue(TableGroup, row, 0); err != nil {
		return nil, err
	}
	return row, nil
}

func (s *Service) RestoreGroup(id string) (map[string]any, error) {
	_, ok, err := s.getGroup(id)
	if err != nil || !ok {
		return nil, err
	}
	if _, err := s.DB.DB().Exec(
		"UPDATE itemgroup SET archived_at = 0, updated_at = ? WHERE id = ?", s.now(), id,
	); err != nil {
		return nil, err
	}
	row, _, err := s.getGroup(id)
	if err != nil {
		return nil, err
	}
	if err := s.enqueue(TableGroup, row, 0); err != nil {
		return nil, err
	}
	return row, nil
}

func (s *Service) TrashGroup(id string) (map[string]any, error) {
	_, ok, err := s.getGroup(id)
	if err != nil || !ok {
		return nil, err
	}
	now := s.now()
	if _, err := s.DB.DB().Exec(
		"UPDATE itemgroup SET trashed_at = ?, archived_at = 0, updated_at = ? WHERE id = ?", now, now, id,
	); err != nil {
		return nil, err
	}
	row, _, err := s.getGroup(id)
	if err != nil {
		return nil, err
	}
	if err := s.enqueue(TableGroup, row, 0); err != nil {
		return nil, err
	}
	return row, nil
}

func (s *Service) UntrashGroup(id string) (map[string]any, error) {
	_, ok, err := s.getGroup(id)
	if err != nil || !ok {
		return nil, err
	}
	if _, err := s.DB.DB().Exec(
		"UPDATE itemgroup SET trashed_at = 0, updated_at = ? WHERE id = ?", s.now(), id,
	); err != nil {
		return nil, err
	}
	row, _, err := s.getGroup(id)
	if err != nil {
		return nil, err
	}
	if err := s.enqueue(TableGroup, row, 0); err != nil {
		return nil, err
	}
	return row, nil
}

func (s *Service) DeleteGroupCascade(id string) (bool, error) {
	existing, ok, err := s.getGroup(id)
	if err != nil || !ok {
		return false, err
	}
	items, err := queryMaps(s.DB.DB(), "SELECT id FROM item WHERE group_id = ?", id)
	if err != nil {
		return false, err
	}
	for _, item := range items {
		itemID := wire.GetString(item, "id", "")
		if _, err := s.DeleteItem(itemID); err != nil {
			return false, err
		}
	}
	if _, err := s.DB.DB().Exec("DELETE FROM itemgroup WHERE id = ?", id); err != nil {
		return false, err
	}
	existing["updated_at"] = s.now()
	if err := s.enqueue(TableGroup, existing, DeleteTask); err != nil {
		return false, err
	}
	return true, nil
}

func (s *Service) CreateItem(groupID, text string, itemType int) (map[string]any, error) {
	if strings.TrimSpace(text) == "" {
		return nil, errors.New("a note needs text")
	}
	group, ok, err := s.getGroup(groupID)
	if err != nil {
		return nil, err
	}
	if !ok {
		return nil, errors.New("group not found")
	}
	if itemType == 0 {
		itemType = int(wire.ItemTypeText)
	}
	if _, ok := wire.ItemTypeFromValue(itemType); !ok {
		return nil, errors.New("unknown item type")
	}
	id := randomID()
	at := s.now()
	if _, err := s.DB.DB().Exec(
		"INSERT INTO item(id, group_id, text, starred, pinned, archived_at, type, data, at, updated_at, thumbnail, state) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
		id, groupID, text, 0, 0, 0, itemType, nil, at, at, nil, 0,
	); err != nil {
		return nil, err
	}
	row, _, err := s.getItem(id)
	if err != nil {
		return nil, err
	}
	if err := s.enqueue(TableItem, row, 0); err != nil {
		return nil, err
	}
	_ = group
	return row, nil
}

func (s *Service) UpdateItem(id, text string) (map[string]any, error) {
	_, ok, err := s.getItem(id)
	if err != nil {
		return nil, err
	}
	if !ok {
		return nil, nil
	}
	if strings.TrimSpace(text) == "" {
		return nil, errors.New("a note needs text")
	}
	if _, err := s.DB.DB().Exec(
		"UPDATE item SET text = ?, updated_at = ? WHERE id = ?", text, s.now(), id,
	); err != nil {
		return nil, err
	}
	row, _, err := s.getItem(id)
	if err != nil {
		return nil, err
	}
	if err := s.enqueue(TableItem, row, 0); err != nil {
		return nil, err
	}
	return row, nil
}

func (s *Service) setItemField(id, column string, value any) (map[string]any, error) {
	_, ok, err := s.getItem(id)
	if err != nil || !ok {
		return nil, err
	}
	if _, err := s.DB.DB().Exec(
		"UPDATE item SET "+column+" = ?, updated_at = ? WHERE id = ?", value, s.now(), id,
	); err != nil {
		return nil, err
	}
	row, _, err := s.getItem(id)
	if err != nil {
		return nil, err
	}
	if err := s.enqueue(TableItem, row, 0); err != nil {
		return nil, err
	}
	return row, nil
}

func (s *Service) SetItemStarred(id string, starred bool) (map[string]any, error) {
	value := 0
	if starred {
		value = 1
	}
	return s.setItemField(id, "starred", value)
}

func (s *Service) SetItemPinned(id string, pinned bool) (map[string]any, error) {
	value := 0
	if pinned {
		value = 1
	}
	return s.setItemField(id, "pinned", value)
}

func (s *Service) SetItemCompleted(id string, completed bool) (map[string]any, error) {
	itemType := int(wire.ItemTypeTask)
	if completed {
		itemType = int(wire.ItemTypeCompletedTask)
	}
	return s.setItemField(id, "type", itemType)
}

func (s *Service) ArchiveItem(id string) (map[string]any, error) {
	row, err := s.setItemField(id, "archived_at", s.now())
	if err != nil || row == nil {
		return row, err
	}
	return s.setItemField(id, "trashed_at", 0)
}

func (s *Service) RestoreItem(id string) (map[string]any, error) {
	return s.setItemField(id, "archived_at", 0)
}

func (s *Service) TrashItem(id string) (map[string]any, error) {
	row, err := s.setItemField(id, "trashed_at", s.now())
	if err != nil || row == nil {
		return row, err
	}
	return s.setItemField(id, "archived_at", 0)
}

func (s *Service) UntrashItem(id string) (map[string]any, error) {
	return s.setItemField(id, "trashed_at", 0)
}

func (s *Service) PurgeTrash() error {
	cutoff := s.now() - TrashRetentionMillis
	categories, err := queryMaps(
		s.DB.DB(),
		"SELECT id FROM category WHERE trashed_at > 0 AND trashed_at <= ? AND title != ?",
		cutoff, DndTitle,
	)
	if err != nil {
		return err
	}
	for _, category := range categories {
		if _, err := s.DeleteCategoryCascade(wire.GetString(category, "id", "")); err != nil {
			return err
		}
	}
	groups, err := queryMaps(
		s.DB.DB(),
		"SELECT id FROM itemgroup WHERE trashed_at > 0 AND trashed_at <= ?",
		cutoff,
	)
	if err != nil {
		return err
	}
	for _, group := range groups {
		if _, err := s.DeleteGroupCascade(wire.GetString(group, "id", "")); err != nil {
			return err
		}
	}
	items, err := queryMaps(
		s.DB.DB(),
		"SELECT id FROM item WHERE trashed_at > 0 AND trashed_at <= ?",
		cutoff,
	)
	if err != nil {
		return err
	}
	for _, item := range items {
		if _, err := s.DeleteItem(wire.GetString(item, "id", "")); err != nil {
			return err
		}
	}
	return nil
}

func (s *Service) DeleteItem(id string) (bool, error) {
	existing, ok, err := s.getItem(id)
	if err != nil || !ok {
		return false, err
	}
	if _, err := s.DB.DB().Exec("DELETE FROM itemfile WHERE id = ?", id); err != nil {
		return false, err
	}
	if _, err := s.DB.DB().Exec("DELETE FROM item WHERE id = ?", id); err != nil {
		return false, err
	}
	existing["updated_at"] = s.now()
	if err := s.enqueue(TableItem, existing, DeleteTask); err != nil {
		return false, err
	}
	return true, nil
}

func (s *Service) SeedDefaults() (bool, error) {
	if s.Preferences != nil {
		value, ok, err := s.Preferences.Get("seeded_defaults")
		if err != nil {
			return false, err
		}
		if ok && value == "yes" {
			return false, nil
		}
	}
	var count int
	if err := s.DB.DB().QueryRow("SELECT COUNT(*) FROM category").Scan(&count); err != nil {
		return false, err
	}
	if count > 0 {
		return false, nil
	}
	tx, err := s.DB.DB().Begin()
	if err != nil {
		return false, err
	}
	defer func() { _ = tx.Rollback() }()
	at := s.now()
	dndID := randomID()
	if _, err := tx.Exec(
		"INSERT INTO category(id, profile_id, title, color, position, archived_at, at, state, updated_at, thumbnail) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
		dndID, nil, DndTitle, ColorFor(0), 0, 0, at, 0, at, nil,
	); err != nil {
		return false, err
	}
	notesGroupID := randomID()
	if _, err := tx.Exec(
		"INSERT INTO itemgroup(id, category_id, title, pinned, position, archived_at, color, at, updated_at, thumbnail, data, state) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
		notesGroupID, dndID, "Notes", 0, 0, 0, ColorFor(0), at, at, nil, nil, 0,
	); err != nil {
		return false, err
	}
	welcome := "Welcome to Tipot!\nIdeas, lists or anything on your mind, put it all in here.\n\nLong press on this note for delete, edit and other options."
	if _, err := tx.Exec(
		"INSERT INTO item(id, group_id, text, starred, pinned, archived_at, type, data, at, updated_at, thumbnail, state) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
		randomID(), notesGroupID, welcome, 0, 0, 0, int(wire.ItemTypeText), nil, at, at, nil, 0,
	); err != nil {
		return false, err
	}
	tasksCategoryID := randomID()
	if _, err := tx.Exec(
		"INSERT INTO category(id, profile_id, title, color, position, archived_at, at, state, updated_at, thumbnail) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
		tasksCategoryID, nil, "Tasks", ColorFor(4), 4, 0, at, 0, at, nil,
	); err != nil {
		return false, err
	}
	fitnessGroupID := randomID()
	if _, err := tx.Exec(
		"INSERT INTO itemgroup(id, category_id, title, pinned, position, archived_at, color, at, updated_at, thumbnail, data, state) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
		fitnessGroupID, tasksCategoryID, "Fitness", 0, 0, 0, ColorFor(0), at, at, nil, nil, 0,
	); err != nil {
		return false, err
	}
	for _, task := range []string{"Morning workout", "10 minutes meditation", "2L of water a day", "Walk 10,000 steps"} {
		if _, err := tx.Exec(
			"INSERT INTO item(id, group_id, text, starred, pinned, archived_at, type, data, at, updated_at, thumbnail, state) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
			randomID(), fitnessGroupID, task, 0, 0, 0, int(wire.ItemTypeTask), nil, at, at, nil, 0,
		); err != nil {
			return false, err
		}
	}
	if err := tx.Commit(); err != nil {
		return false, err
	}
	if s.Preferences != nil {
		if err := s.Preferences.Put("seeded_defaults", "yes"); err != nil {
			return false, err
		}
	}
	return true, nil
}
