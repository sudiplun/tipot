package store

import (
	"crypto/rand"
	"database/sql"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"strings"

	_ "modernc.org/sqlite"

	"github.com/sudiplun/tipot-core/wire"
)

const schema = `
CREATE TABLE IF NOT EXISTS profile (
  id TEXT PRIMARY KEY,
  email TEXT NOT NULL,
  username TEXT,
  thumbnail TEXT,
  url TEXT,
  type INTEGER,
  updated_at INTEGER,
  at INTEGER
);
CREATE TABLE IF NOT EXISTS category (
  id TEXT PRIMARY KEY,
  profile_id TEXT,
  title TEXT NOT NULL,
  color TEXT,
  position INTEGER,
  archived_at INTEGER,
  trashed_at INTEGER DEFAULT 0,
  at INTEGER,
  state INTEGER,
  updated_at INTEGER,
  thumbnail TEXT
);
CREATE TABLE IF NOT EXISTS itemgroup (
  id TEXT PRIMARY KEY,
  category_id TEXT NOT NULL,
  title TEXT NOT NULL,
  pinned INTEGER,
  position INTEGER,
  archived_at INTEGER,
  trashed_at INTEGER DEFAULT 0,
  color TEXT,
  at INTEGER,
  updated_at INTEGER,
  thumbnail TEXT,
  data TEXT,
  state INTEGER,
  FOREIGN KEY (category_id) REFERENCES category(id) ON DELETE CASCADE
);
CREATE TABLE IF NOT EXISTS item (
  id TEXT PRIMARY KEY,
  group_id TEXT NOT NULL,
  text TEXT,
  starred INTEGER,
  pinned INTEGER,
  archived_at INTEGER,
  trashed_at INTEGER DEFAULT 0,
  type INTEGER,
  data TEXT,
  at INTEGER,
  updated_at INTEGER,
  thumbnail TEXT,
  state INTEGER,
  FOREIGN KEY (group_id) REFERENCES itemgroup(id) ON DELETE CASCADE
);
CREATE TABLE IF NOT EXISTS itemfile (
  id TEXT PRIMARY KEY,
  hash TEXT NOT NULL,
  FOREIGN KEY (id) REFERENCES item(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_itemfile_hash ON itemfile(hash);
CREATE TABLE IF NOT EXISTS setting (
  id TEXT PRIMARY KEY,
  value TEXT NOT NULL,
  at INTEGER
);
CREATE TABLE IF NOT EXISTS change (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  data TEXT NOT NULL,
  type INTEGER NOT NULL,
  thumbnail TEXT,
  map TEXT
);
CREATE TABLE IF NOT EXISTS files (
  id TEXT PRIMARY KEY,
  change_id TEXT NOT NULL,
  path TEXT NOT NULL,
  size INTEGER NOT NULL,
  parts INTEGER NOT NULL,
  parts_uploaded INTEGER NOT NULL,
  key_cipher TEXT NOT NULL,
  key_nonce TEXT NOT NULL,
  uploaded_at INTEGER NOT NULL,
  b2_id TEXT,
  FOREIGN KEY (change_id) REFERENCES change(id) ON DELETE CASCADE
);
CREATE TABLE IF NOT EXISTS parts (
  id TEXT PRIMARY KEY,
  file_id TEXT NOT NULL,
  part_number INTEGER NOT NULL,
  FOREIGN KEY (file_id) REFERENCES files(id) ON DELETE CASCADE
);
CREATE TABLE IF NOT EXISTS preferences (
  id TEXT PRIMARY KEY,
  value TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS logs (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  log TEXT
);
`

type MediaPaths interface {
	FilePath(mimeDirectory string, fileName string) string
	Exists(path string) bool
}

type Store struct {
	db         *sql.DB
	mediaPaths MediaPaths
}

func Open(path string) (*Store, error) {
	db, err := sql.Open("sqlite", path)
	if err != nil {
		return nil, err
	}
	db.SetMaxOpenConns(1)
	if _, err := db.Exec("PRAGMA foreign_keys = ON; PRAGMA journal_mode = WAL; PRAGMA busy_timeout = 5000;"); err != nil {
		db.Close()
		return nil, err
	}
	if _, err := db.Exec(schema); err != nil {
		db.Close()
		return nil, err
	}
	for _, table := range []string{"category", "itemgroup", "item"} {
		if err := ensureColumn(db, table, "trashed_at", "INTEGER DEFAULT 0"); err != nil {
			db.Close()
			return nil, err
		}
	}
	return &Store{db: db}, nil
}

func ensureColumn(db *sql.DB, table, column, definition string) error {
	rows, err := db.Query("PRAGMA table_info(" + table + ")")
	if err != nil {
		return err
	}
	found := false
	for rows.Next() {
		var cid, notNull, primaryKey int
		var name, columnType string
		var defaultValue sql.NullString
		if err := rows.Scan(&cid, &name, &columnType, &notNull, &defaultValue, &primaryKey); err != nil {
			rows.Close()
			return err
		}
		if name == column {
			found = true
		}
	}
	if err := rows.Err(); err != nil {
		rows.Close()
		return err
	}
	rows.Close()
	if found {
		return nil
	}
	_, err = db.Exec("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition)
	return err
}

func (s *Store) SetMediaPaths(paths MediaPaths) {
	s.mediaPaths = paths
}

func (s *Store) Close() error {
	return s.db.Close()
}

func (s *Store) DB() *sql.DB {
	return s.db
}

func (s *Store) GetPreference(key string) (string, bool, error) {
	var value string
	err := s.db.QueryRow("SELECT value FROM preferences WHERE id = ?", key).Scan(&value)
	if errors.Is(err, sql.ErrNoRows) {
		return "", false, nil
	}
	if err != nil {
		return "", false, err
	}
	return value, true, nil
}

func (s *Store) AllPreferences() (map[string]string, error) {
	rows, err := s.db.Query("SELECT id, value FROM preferences")
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	values := map[string]string{}
	for rows.Next() {
		var key, value string
		if err := rows.Scan(&key, &value); err != nil {
			return nil, err
		}
		values[key] = value
	}
	return values, rows.Err()
}

func (s *Store) PutPreference(key, value string) error {
	_, err := s.db.Exec(
		"INSERT INTO preferences(id, value) VALUES (?, ?) ON CONFLICT(id) DO UPDATE SET value = excluded.value",
		key, value,
	)
	return err
}

func (s *Store) DeletePreference(key string) error {
	_, err := s.db.Exec("DELETE FROM preferences WHERE id = ?", key)
	return err
}

func (s *Store) AllSettings() (map[string]string, error) {
	rows, err := s.db.Query("SELECT id, value FROM setting")
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := map[string]string{}
	for rows.Next() {
		var id, value string
		if err := rows.Scan(&id, &value); err != nil {
			return nil, err
		}
		out[id] = value
	}
	return out, rows.Err()
}

func (s *Store) GetSetting(key string) (string, bool, error) {
	var value string
	err := s.db.QueryRow("SELECT value FROM setting WHERE id = ?", key).Scan(&value)
	if errors.Is(err, sql.ErrNoRows) {
		return "", false, nil
	}
	if err != nil {
		return "", false, err
	}
	return value, true, nil
}

func (s *Store) GetBoolSetting(key string, defaultValue bool) (bool, error) {
	value, ok, err := s.GetSetting(key)
	if err != nil || !ok {
		return defaultValue, err
	}
	switch value {
	case "yes", "1", "true":
		return true, nil
	case "no", "0", "false":
		return false, nil
	default:
		return defaultValue, nil
	}
}

func (s *Store) PutSetting(key, value string) error {
	now := wire.NowMillis()
	_, err := s.db.Exec(
		"INSERT INTO setting(id, value, at) VALUES (?, ?, ?) ON CONFLICT(id) DO UPDATE SET value = excluded.value, at = excluded.at",
		key, value, now,
	)
	return err
}

func (s *Store) DeleteSetting(key string) error {
	_, err := s.db.Exec("DELETE FROM setting WHERE id = ?", key)
	return err
}

func (s *Store) CountChanges() (int, error) {
	var count int
	err := s.db.QueryRow("SELECT COUNT(*) FROM change").Scan(&count)
	return count, err
}

func (s *Store) AllChanges() ([]wire.Change, error) {
	rows, err := s.db.Query("SELECT id, name, data, type, thumbnail, map FROM change")
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	return scanChanges(rows)
}

func scanChanges(rows *sql.Rows) ([]wire.Change, error) {
	out := []wire.Change{}
	for rows.Next() {
		var change wire.Change
		var thumbnail, mapValue sql.NullString
		if err := rows.Scan(&change.ID, &change.Name, &change.Data, &change.Type, &thumbnail, &mapValue); err != nil {
			return nil, err
		}
		if thumbnail.Valid {
			v := thumbnail.String
			change.Thumbnail = &v
		}
		if mapValue.Valid {
			v := mapValue.String
			change.Map = &v
		}
		out = append(out, change)
	}
	return out, rows.Err()
}

func (s *Store) GetChange(id string) (*wire.Change, error) {
	var change wire.Change
	var thumbnail, mapValue sql.NullString
	err := s.db.QueryRow(
		"SELECT id, name, data, type, thumbnail, map FROM change WHERE id = ?", id,
	).Scan(&change.ID, &change.Name, &change.Data, &change.Type, &thumbnail, &mapValue)
	if errors.Is(err, sql.ErrNoRows) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	if thumbnail.Valid {
		v := thumbnail.String
		change.Thumbnail = &v
	}
	if mapValue.Valid {
		v := mapValue.String
		change.Map = &v
	}
	return &change, nil
}

func (s *Store) ChangesByType(task wire.SyncChangeTask) ([]wire.Change, error) {
	rows, err := s.db.Query("SELECT id, name, data, type, thumbnail, map FROM change WHERE type = ?", int(task))
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	return scanChanges(rows)
}

func (s *Store) ChangesByTypes(tasks []wire.SyncChangeTask) ([]wire.Change, error) {
	if len(tasks) == 0 {
		return nil, nil
	}
	placeholders := make([]string, len(tasks))
	args := make([]any, len(tasks))
	for i, task := range tasks {
		placeholders[i] = "?"
		args[i] = int(task)
	}
	rows, err := s.db.Query(
		"SELECT id, name, data, type, thumbnail, map FROM change WHERE type IN ("+
			strings.Join(placeholders, ",")+")",
		args...,
	)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	return scanChanges(rows)
}

func (s *Store) ChangesForTable(table string, limit int) ([]wire.Change, error) {
	if limit <= 0 {
		rows, err := s.db.Query(
			"SELECT id, name, data, type, thumbnail, map FROM change WHERE name = ?", table,
		)
		if err != nil {
			return nil, err
		}
		defer rows.Close()
		return scanChanges(rows)
	}
	rows, err := s.db.Query(
		"SELECT id, name, data, type, thumbnail, map FROM change WHERE name = ? LIMIT ?", table, limit,
	)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	return scanChanges(rows)
}

func (s *Store) ChangesForTableAndTypes(table string, tasks []wire.SyncChangeTask, limit int) ([]wire.Change, error) {
	if len(tasks) == 0 {
		return nil, nil
	}
	placeholders := make([]string, len(tasks))
	args := make([]any, 0, len(tasks)+2)
	args = append(args, table)
	for i, task := range tasks {
		placeholders[i] = "?"
		args = append(args, int(task))
	}
	query := "SELECT id, name, data, type, thumbnail, map FROM change WHERE name = ? AND type IN (" +
		strings.Join(placeholders, ",") + ")"
	if limit > 0 {
		query += " LIMIT ?"
		args = append(args, limit)
	}
	rows, err := s.db.Query(query, args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	return scanChanges(rows)
}

func (s *Store) UpsertChange(change wire.Change) error {
	_, err := s.db.Exec(
		"INSERT INTO change(id, name, data, type, thumbnail, map) VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT(id) DO UPDATE SET name = excluded.name, data = excluded.data, type = excluded.type, thumbnail = excluded.thumbnail, map = excluded.map",
		change.ID, change.Name, change.Data, change.Type, nullable(change.Thumbnail), nullable(change.Map),
	)
	return err
}

func nullable(value *string) any {
	if value == nil {
		return nil
	}
	return *value
}

func (s *Store) UpsertChanges(changes []wire.Change) error {
	if len(changes) == 0 {
		return nil
	}
	tx, err := s.db.Begin()
	if err != nil {
		return err
	}
	defer tx.Rollback()
	stmt, err := tx.Prepare(
		"INSERT INTO change(id, name, data, type, thumbnail, map) VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT(id) DO UPDATE SET name = excluded.name, data = excluded.data, type = excluded.type, thumbnail = excluded.thumbnail, map = excluded.map",
	)
	if err != nil {
		return err
	}
	defer stmt.Close()
	for _, change := range changes {
		if _, err := stmt.Exec(
			change.ID, change.Name, change.Data, change.Type, nullable(change.Thumbnail), nullable(change.Map),
		); err != nil {
			return err
		}
	}
	return tx.Commit()
}

func (s *Store) InsertMissingChanges(changes []wire.Change) error {
	if len(changes) == 0 {
		return nil
	}
	tx, err := s.db.Begin()
	if err != nil {
		return err
	}
	defer tx.Rollback()
	for _, change := range changes {
		if _, err := tx.Exec(
			"INSERT INTO change(id, name, data, type, thumbnail, map) VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT(id) DO NOTHING",
			change.ID, change.Name, change.Data, change.Type, nullable(change.Thumbnail), nullable(change.Map),
		); err != nil {
			return err
		}
	}
	return tx.Commit()
}

func (s *Store) UpdateChangeType(id string, task wire.SyncChangeTask) error {
	_, err := s.db.Exec("UPDATE change SET type = ? WHERE id = ?", int(task), id)
	return err
}

func (s *Store) DeleteChange(id string) error {
	_, err := s.db.Exec("DELETE FROM change WHERE id = ?", id)
	return err
}

type RowStateUpdate struct {
	Table string
	RowID string
	State wire.SyncState
}

type ChangeAdvance struct {
	ID        string
	Data      string
	Type      int
	Table     string
	RowID     string
	NextType  *wire.SyncChangeTask
	NextState wire.SyncState
}

func rowStateTable(table string) (string, error) {
	switch table {
	case "category":
		return "category", nil
	case "itemgroup":
		return "itemgroup", nil
	case "item":
		return "item", nil
	default:
		return "", fmt.Errorf("unknown table: %s", table)
	}
}

func (s *Store) SetRowStates(updates []RowStateUpdate) error {
	if len(updates) == 0 {
		return nil
	}
	tx, err := s.db.Begin()
	if err != nil {
		return err
	}
	defer tx.Rollback()
	for _, update := range updates {
		if update.RowID == "" {
			continue
		}
		table, err := rowStateTable(update.Table)
		if err != nil {
			return err
		}
		if _, err := tx.Exec("UPDATE "+table+" SET state = ? WHERE id = ?", int(update.State), update.RowID); err != nil {
			return err
		}
	}
	return tx.Commit()
}

func (s *Store) AdvanceAll(advances []ChangeAdvance) error {
	if len(advances) == 0 {
		return nil
	}
	tx, err := s.db.Begin()
	if err != nil {
		return err
	}
	defer tx.Rollback()
	for _, advance := range advances {
		advanced, err := advanceChangeTx(tx, advance)
		if err != nil {
			return err
		}
		if !advanced || advance.RowID == "" {
			continue
		}
		table, err := rowStateTable(advance.Table)
		if err != nil {
			return err
		}
		if _, err := tx.Exec("UPDATE "+table+" SET state = ? WHERE id = ?", int(advance.NextState), advance.RowID); err != nil {
			return err
		}
	}
	return tx.Commit()
}

func advanceChangeTx(tx *sql.Tx, advance ChangeAdvance) (bool, error) {
	var result sql.Result
	var err error
	if advance.NextType == nil {
		result, err = tx.Exec(
			"DELETE FROM change WHERE id = ? AND data = ? AND type = ?",
			advance.ID, advance.Data, advance.Type,
		)
	} else {
		result, err = tx.Exec(
			"UPDATE change SET type = ? WHERE id = ? AND data = ? AND type = ?",
			int(*advance.NextType), advance.ID, advance.Data, advance.Type,
		)
	}
	if err != nil {
		return false, err
	}
	affected, err := result.RowsAffected()
	return affected > 0, err
}

type ServerRow struct {
	Table        string
	RowID        string
	Row          map[string]any
	HasThumbnail bool
	Deleted      bool
}

func (s *Store) ApplyServerRows(rows []ServerRow) error {
	if len(rows) == 0 {
		return nil
	}
	tx, err := s.db.Begin()
	if err != nil {
		return err
	}
	defer tx.Rollback()
	for _, row := range rows {
		if row.Deleted {
			if err := s.deleteFromServerTx(tx, row.Table, row.RowID); err != nil {
				return err
			}
			continue
		}
		switch row.Table {
		case "category":
			if err := s.upsertCategoryTx(tx, copyWithID(row.Row, row.RowID)); err != nil {
				return err
			}
		case "itemgroup":
			if err := s.upsertGroupTx(tx, copyWithID(row.Row, row.RowID)); err != nil {
				return err
			}
		case "item":
			if err := s.upsertItemTx(tx, copyWithID(row.Row, row.RowID)); err != nil {
				return err
			}
		}
	}
	return tx.Commit()
}

func copyWithID(row map[string]any, id string) map[string]any {
	out := make(map[string]any, len(row)+1)
	for k, v := range row {
		out[k] = v
	}
	out["id"] = id
	return out
}

func (s *Store) UpsertFromServer(table, rowID string, row map[string]any, hasThumbnail bool) error {
	return s.ApplyServerRows([]ServerRow{{Table: table, RowID: rowID, Row: row, HasThumbnail: hasThumbnail}})
}

func (s *Store) DeleteFromServer(table, rowID string) error {
	return s.ApplyServerRows([]ServerRow{{Table: table, RowID: rowID, Deleted: true}})
}

func (s *Store) SetRowState(table, rowID string, state wire.SyncState) error {
	return s.SetRowStates([]RowStateUpdate{{Table: table, RowID: rowID, State: state}})
}

func (s *Store) LocalData(table, rowID string) (map[string]any, error) {
	var data sql.NullString
	var err error
	switch table {
	case "item":
		err = s.db.QueryRow("SELECT data FROM item WHERE id = ?", rowID).Scan(&data)
	case "itemgroup":
		err = s.db.QueryRow("SELECT data FROM itemgroup WHERE id = ?", rowID).Scan(&data)
	default:
		return nil, nil
	}
	if errors.Is(err, sql.ErrNoRows) || !data.Valid || data.String == "" {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return wire.DecodeRow([]byte(data.String))
}

func (s *Store) UpdatedAt(table, rowID string) (*int64, error) {
	valid, err := rowStateTable(table)
	if err != nil {
		return nil, nil
	}
	var updated sql.NullInt64
	err = s.db.QueryRow("SELECT updated_at FROM "+valid+" WHERE id = ?", rowID).Scan(&updated)
	if errors.Is(err, sql.ErrNoRows) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	if !updated.Valid {
		return nil, nil
	}
	return &updated.Int64, nil
}

func (s *Store) RowExists(table, rowID string) (bool, error) {
	valid, err := rowStateTable(table)
	if err != nil {
		return false, nil
	}
	var count int
	if err := s.db.QueryRow("SELECT COUNT(*) FROM "+valid+" WHERE id = ?", rowID).Scan(&count); err != nil {
		return false, err
	}
	return count > 0, nil
}

func (s *Store) Thumbnail(table, rowID string) ([]byte, error) {
	valid, err := rowStateTable(table)
	if err != nil {
		return nil, nil
	}
	var encoded sql.NullString
	err = s.db.QueryRow("SELECT thumbnail FROM "+valid+" WHERE id = ?", rowID).Scan(&encoded)
	if errors.Is(err, sql.ErrNoRows) || !encoded.Valid || encoded.String == "" {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return base64.StdEncoding.DecodeString(encoded.String)
}

func (s *Store) SaveThumbnail(table, rowID string, thumbnail []byte) error {
	valid, err := rowStateTable(table)
	if err != nil {
		return err
	}
	encoded := base64.StdEncoding.EncodeToString(thumbnail)
	_, err = s.db.Exec("UPDATE "+valid+" SET thumbnail = ? WHERE id = ?", encoded, rowID)
	return err
}

func (s *Store) deleteFromServerTx(tx *sql.Tx, table, rowID string) error {
	switch table {
	case "category":
		rows, err := tx.Query(
			"SELECT g.id FROM itemgroup g WHERE g.category_id = ?", rowID,
		)
		if err != nil {
			return err
		}
		var groupIDs []string
		for rows.Next() {
			var id string
			if err := rows.Scan(&id); err != nil {
				rows.Close()
				return err
			}
			groupIDs = append(groupIDs, id)
		}
		rows.Close()
		for _, groupID := range groupIDs {
			if err := s.deleteGroupTx(tx, groupID); err != nil {
				return err
			}
		}
		_, err = tx.Exec("DELETE FROM category WHERE id = ?", rowID)
		return err
	case "itemgroup":
		return s.deleteGroupTx(tx, rowID)
	case "item":
		if _, err := tx.Exec("DELETE FROM itemfile WHERE id = ?", rowID); err != nil {
			return err
		}
		_, err := tx.Exec("DELETE FROM item WHERE id = ?", rowID)
		return err
	}
	return nil
}

func (s *Store) deleteGroupTx(tx *sql.Tx, groupID string) error {
	rows, err := tx.Query("SELECT id FROM item WHERE group_id = ?", groupID)
	if err != nil {
		return err
	}
	var itemIDs []string
	for rows.Next() {
		var id string
		if err := rows.Scan(&id); err != nil {
			rows.Close()
			return err
		}
		itemIDs = append(itemIDs, id)
	}
	rows.Close()
	for _, itemID := range itemIDs {
		if _, err := tx.Exec("DELETE FROM itemfile WHERE id = ?", itemID); err != nil {
			return err
		}
		if _, err := tx.Exec("DELETE FROM item WHERE id = ?", itemID); err != nil {
			return err
		}
	}
	_, err = tx.Exec("DELETE FROM itemgroup WHERE id = ?", groupID)
	return err
}

func (s *Store) dndCategoryIDTx(tx *sql.Tx) (string, error) {
	var id string
	err := tx.QueryRow("SELECT id FROM category WHERE title = 'DND' LIMIT 1").Scan(&id)
	if err == nil {
		return id, nil
	}
	if !errors.Is(err, sql.ErrNoRows) {
		return "", err
	}
	id = randomID()
	now := wire.NowMillis()
	_, err = tx.Exec(
		"INSERT INTO category(id, profile_id, title, color, position, archived_at, at, state, updated_at, thumbnail) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
		id, nil, "DND", "#000000", 0, 0, now, 0, now, nil,
	)
	return id, err
}

func (s *Store) upsertCategoryTx(tx *sql.Tx, row map[string]any) error {
	id := wire.GetString(row, "id", "")
	if id == "" {
		id = randomID()
		row["id"] = id
	}
	title := wire.GetString(row, "title", "")
	if title == "" {
		title = "Category"
	}
	color := wire.GetString(row, "color", "#000000")
	position := int64(wire.GetInt(row, "position", 0))
	archivedAt := wire.GetLong(row, "archived_at", 0)
	trashedAt := wire.GetLong(row, "trashed_at", 0)
	at := wire.GetLong(row, "at", wire.NowMillis())
	state := int64(wire.GetInt(row, "state", 0))
	updatedAt := wire.GetLong(row, "updated_at", wire.NowMillis())
	thumbnail := nullableString(row["thumbnail"])
	var profileID any
	if value, ok := row["profile_id"]; ok && value != nil {
		if s, ok := wire.ContentString(value); ok {
			profileID = s
		}
	}

	var existingUpdated sql.NullInt64
	var existingThumbnail sql.NullString
	err := tx.QueryRow("SELECT updated_at, thumbnail FROM category WHERE id = ?", id).Scan(&existingUpdated, &existingThumbnail)
	if errors.Is(err, sql.ErrNoRows) {
		_, err = tx.Exec(
			"INSERT INTO category(id, profile_id, title, color, position, archived_at, trashed_at, at, state, updated_at, thumbnail) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
			id, profileID, title, color, position, archivedAt, trashedAt, at, state, updatedAt, thumbnail,
		)
		return err
	}
	if err != nil {
		return err
	}
	if updatedAt <= existingUpdated.Int64 {
		return nil
	}
	if thumbnail == nil && existingThumbnail.Valid {
		thumbnail = existingThumbnail.String
	}
	_, err = tx.Exec(
		"UPDATE category SET profile_id = ?, title = ?, color = ?, position = ?, archived_at = ?, trashed_at = ?, at = ?, state = ?, updated_at = ?, thumbnail = ? WHERE id = ?",
		profileID, title, color, position, archivedAt, trashedAt, at, state, updatedAt, thumbnail, id,
	)
	return err
}

func (s *Store) upsertGroupTx(tx *sql.Tx, row map[string]any) error {
	requestedCategory := wire.GetString(row, "category_id", "")
	if requestedCategory == "" {
		dnd, err := s.dndCategoryIDTx(tx)
		if err != nil {
			return err
		}
		row["category_id"] = dnd
	} else {
		var count int
		if err := tx.QueryRow("SELECT COUNT(*) FROM category WHERE id = ?", requestedCategory).Scan(&count); err != nil {
			return err
		}
		if count == 0 {
			dnd, err := s.dndCategoryIDTx(tx)
			if err != nil {
				return err
			}
			row["category_id"] = dnd
		}
	}
	id := wire.GetString(row, "id", "")
	if id == "" {
		id = randomID()
	}
	categoryID := wire.GetString(row, "category_id", "")
	title := wire.GetString(row, "title", "")
	pinned := int64(wire.GetInt(row, "pinned", 0))
	position := int64(wire.GetInt(row, "position", 0))
	archivedAt := wire.GetLong(row, "archived_at", 0)
	trashedAt := wire.GetLong(row, "trashed_at", 0)
	color := wire.GetString(row, "color", "#000000")
	at := wire.GetLong(row, "at", wire.NowMillis())
	updatedAt := wire.GetLong(row, "updated_at", wire.NowMillis())
	thumbnail := nullableString(row["thumbnail"])
	var data any
	if value, ok := row["data"]; ok && value != nil {
		if s, ok := wire.ContentString(value); ok {
			data = s
		}
	}
	state := int64(wire.GetInt(row, "state", 0))

	var existingUpdated sql.NullInt64
	var existingThumbnail sql.NullString
	err := tx.QueryRow("SELECT updated_at, thumbnail FROM itemgroup WHERE id = ?", id).Scan(&existingUpdated, &existingThumbnail)
	if errors.Is(err, sql.ErrNoRows) {
		_, err = tx.Exec(
			"INSERT INTO itemgroup(id, category_id, title, pinned, position, archived_at, trashed_at, color, at, updated_at, thumbnail, data, state) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
			id, categoryID, title, pinned, position, archivedAt, trashedAt, color, at, updatedAt, thumbnail, data, state,
		)
		return err
	}
	if err != nil {
		return err
	}
	if updatedAt <= existingUpdated.Int64 {
		return nil
	}
	if thumbnail == nil && existingThumbnail.Valid {
		thumbnail = existingThumbnail.String
	}
	_, err = tx.Exec(
		"UPDATE itemgroup SET category_id = ?, title = ?, pinned = ?, position = ?, archived_at = ?, trashed_at = ?, color = ?, at = ?, updated_at = ?, thumbnail = ?, data = ?, state = ? WHERE id = ?",
		categoryID, title, pinned, position, archivedAt, trashedAt, color, at, updatedAt, thumbnail, data, state, id,
	)
	return err
}

func (s *Store) upsertItemTx(tx *sql.Tx, row map[string]any) error {
	groupID := wire.GetString(row, "group_id", "")
	if groupID != "" {
		var count int
		if err := tx.QueryRow("SELECT COUNT(*) FROM itemgroup WHERE id = ?", groupID).Scan(&count); err != nil {
			return err
		}
		if count == 0 {
			dnd, err := s.dndCategoryIDTx(tx)
			if err != nil {
				return err
			}
			now := wire.NowMillis()
			if _, err := tx.Exec(
				"INSERT INTO itemgroup(id, category_id, title, pinned, position, archived_at, color, at, updated_at, thumbnail, data, state) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
				groupID, dnd, "", 0, 0, 0, "#000000", now, 0, nil, nil, 0,
			); err != nil {
				return err
			}
		}
	}
	id := wire.GetString(row, "id", "")
	if id == "" {
		id = randomID()
	}
	text := wire.GetString(row, "text", "")
	starred := int64(wire.GetInt(row, "starred", 0))
	pinned := int64(wire.GetInt(row, "pinned", 0))
	archivedAt := wire.GetLong(row, "archived_at", 0)
	trashedAt := wire.GetLong(row, "trashed_at", 0)
	itemType := int64(wire.GetInt(row, "type", int(wire.ItemTypeText)))
	if _, ok := wire.ItemTypeFromValue(int(itemType)); !ok {
		itemType = int64(wire.ItemTypeText)
	}
	at := wire.GetLong(row, "at", wire.NowMillis())
	updatedAt := wire.GetLong(row, "updated_at", wire.NowMillis())
	thumbnail := nullableString(row["thumbnail"])
	state := int64(wire.SyncDownloaded)

	var dataValue any
	mediaFileName := ""
	mediaLocalPath := ""
	if raw, ok := row["data"]; ok && raw != nil {
		if dataString, ok := wire.ContentString(raw); ok {
			dataValue = dataString
			if s.mediaPaths != nil && strings.HasPrefix(strings.TrimSpace(dataString), "{") {
				if parsed, err := wire.DecodeRow([]byte(dataString)); err == nil {
					path := wire.GetString(parsed, "path", "")
					fileName := wire.GetString(parsed, "name", "")
					mime := wire.GetString(parsed, "mime", "")
					if path != "" && fileName != "" && mime != "" {
						mimeDir := mime
						if idx := strings.Index(mimeDir, "/"); idx >= 0 {
							mimeDir = mimeDir[:idx]
						}
						mediaLocalPath = s.mediaPaths.FilePath(mimeDir, fileName)
						parsed["path"] = mediaLocalPath
						encoded, err := json.Marshal(parsed)
						if err == nil {
							dataValue = string(encoded)
							mediaFileName = fileName
						}
					}
				}
			}
		}
	}

	var existingUpdated sql.NullInt64
	var existingThumbnail sql.NullString
	err := tx.QueryRow("SELECT updated_at, thumbnail FROM item WHERE id = ?", id).Scan(&existingUpdated, &existingThumbnail)
	if errors.Is(err, sql.ErrNoRows) {
		if _, err := tx.Exec(
			"INSERT INTO item(id, group_id, text, starred, pinned, archived_at, trashed_at, type, data, at, updated_at, thumbnail, state) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
			id, groupID, text, starred, pinned, archivedAt, trashedAt, itemType, dataValue, at, updatedAt, thumbnail, state,
		); err != nil {
			return err
		}
	} else if err != nil {
		return err
	} else if updatedAt > existingUpdated.Int64 {
		if thumbnail == nil && existingThumbnail.Valid {
			thumbnail = existingThumbnail.String
		}
		if _, err := tx.Exec(
			"UPDATE item SET group_id = ?, text = ?, starred = ?, pinned = ?, archived_at = ?, trashed_at = ?, type = ?, data = ?, at = ?, updated_at = ?, thumbnail = ?, state = ? WHERE id = ?",
			groupID, text, starred, pinned, archivedAt, trashedAt, itemType, dataValue, at, updatedAt, thumbnail, state, id,
		); err != nil {
			return err
		}
	}

	if mediaFileName != "" && mediaLocalPath != "" && s.mediaPaths != nil && s.mediaPaths.Exists(mediaLocalPath) {
		var count int
		if err := tx.QueryRow("SELECT COUNT(*) FROM itemfile WHERE id = ?", id).Scan(&count); err != nil {
			return err
		}
		if count == 0 {
			if _, err := tx.Exec("INSERT INTO itemfile(id, hash) VALUES (?, ?)", id, mediaFileName); err != nil {
				return err
			}
		}
	}
	return nil
}

func sText(value any) string {
	out, _ := wire.ContentString(value)
	return out
}

func nullableString(value any) any {
	if value == nil {
		return nil
	}
	if out, ok := wire.ContentString(value); ok {
		return out
	}
	return nil
}

func randomID() string {
	buf := make([]byte, 16)
	_, _ = rand.Read(buf)
	return hex.EncodeToString(buf)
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

func scanFiles(rows *sql.Rows) ([]FileRow, error) {
	out := []FileRow{}
	for rows.Next() {
		var row FileRow
		var b2 sql.NullString
		if err := rows.Scan(
			&row.ID, &row.ChangeID, &row.Path, &row.Size, &row.Parts, &row.PartsUploaded,
			&row.KeyCipher, &row.KeyNonce, &row.UploadedAt, &b2,
		); err != nil {
			return nil, err
		}
		if b2.Valid {
			v := b2.String
			row.B2ID = &v
		}
		out = append(out, row)
	}
	return out, rows.Err()
}

const fileColumns = "id, change_id, path, size, parts, parts_uploaded, key_cipher, key_nonce, uploaded_at, b2_id"

func (s *Store) GetFile(id string) (*FileRow, error) {
	var row FileRow
	var b2 sql.NullString
	err := s.db.QueryRow("SELECT "+fileColumns+" FROM files WHERE id = ?", id).Scan(
		&row.ID, &row.ChangeID, &row.Path, &row.Size, &row.Parts, &row.PartsUploaded,
		&row.KeyCipher, &row.KeyNonce, &row.UploadedAt, &b2,
	)
	if errors.Is(err, sql.ErrNoRows) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	if b2.Valid {
		v := b2.String
		row.B2ID = &v
	}
	return &row, nil
}

func (s *Store) PendingUploads() ([]FileRow, error) {
	rows, err := s.db.Query("SELECT " + fileColumns + " FROM files WHERE uploaded_at = 0")
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	return scanFiles(rows)
}

func (s *Store) CompletedUploads() ([]FileRow, error) {
	rows, err := s.db.Query("SELECT " + fileColumns + " FROM files WHERE uploaded_at > 0")
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	return scanFiles(rows)
}

func (s *Store) FilesForChange(changeID string) ([]FileRow, error) {
	rows, err := s.db.Query("SELECT "+fileColumns+" FROM files WHERE change_id = ?", changeID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	return scanFiles(rows)
}

func (s *Store) InsertFile(row FileRow) error {
	_, err := s.db.Exec(
		"INSERT INTO files(id, change_id, path, size, parts, parts_uploaded, key_cipher, key_nonce, uploaded_at, b2_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
		row.ID, row.ChangeID, row.Path, row.Size, row.Parts, row.PartsUploaded, row.KeyCipher, row.KeyNonce, row.UploadedAt, nullable(row.B2ID),
	)
	return err
}

func (s *Store) UpdateFile(row FileRow) error {
	_, err := s.db.Exec(
		"UPDATE files SET change_id = ?, path = ?, size = ?, parts = ?, parts_uploaded = ?, key_cipher = ?, key_nonce = ?, uploaded_at = ?, b2_id = ? WHERE id = ?",
		row.ChangeID, row.Path, row.Size, row.Parts, row.PartsUploaded, row.KeyCipher, row.KeyNonce, row.UploadedAt, nullable(row.B2ID), row.ID,
	)
	return err
}

func (s *Store) DeleteFile(id string) error {
	_, err := s.db.Exec("DELETE FROM files WHERE id = ?", id)
	return err
}

func (s *Store) ItemExists(itemID string) (bool, error) {
	var count int
	if err := s.db.QueryRow("SELECT COUNT(*) FROM item WHERE id = ?", itemID).Scan(&count); err != nil {
		return false, err
	}
	return count > 0, nil
}

func (s *Store) DeleteItemWithChange(changeID string) error {
	tx, err := s.db.Begin()
	if err != nil {
		return err
	}
	defer tx.Rollback()
	if _, err := tx.Exec("DELETE FROM files WHERE change_id = ?", changeID); err != nil {
		return err
	}
	rowID := ""
	if idx := strings.Index(changeID, "|"); idx >= 0 {
		rowID = changeID[idx+1:]
	}
	if rowID != "" {
		if _, err := tx.Exec("DELETE FROM itemfile WHERE id = ?", rowID); err != nil {
			return err
		}
		if _, err := tx.Exec("DELETE FROM item WHERE id = ?", rowID); err != nil {
			return err
		}
	}
	if _, err := tx.Exec("DELETE FROM change WHERE id = ?", changeID); err != nil {
		return err
	}
	return tx.Commit()
}

func (s *Store) UpsertProfile(userID, email string, now int64) error {
	_, err := s.db.Exec(
		"INSERT INTO profile(id, email, username, thumbnail, url, type, updated_at, at) VALUES (?, ?, ?, ?, ?, ?, ?, ?) "+
			"ON CONFLICT(id) DO UPDATE SET email = excluded.email, username = excluded.username, thumbnail = excluded.thumbnail, url = excluded.url, type = excluded.type, updated_at = excluded.updated_at, at = excluded.at",
		userID, email, nil, nil, nil, nil, now, now,
	)
	return err
}

func (s *Store) AssociateCategoriesWithProfile(userID string) error {
	_, err := s.db.Exec("UPDATE category SET profile_id = ? WHERE profile_id IS NULL", userID)
	return err
}

func (s *Store) DeleteAllCategories() error {
	_, err := s.db.Exec("DELETE FROM category")
	return err
}

func (s *Store) DeleteAllChanges() error {
	_, err := s.db.Exec("DELETE FROM change")
	return err
}
