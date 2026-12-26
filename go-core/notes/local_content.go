package notes

import (
	"database/sql"
	"errors"
	"os"

	"github.com/sudiplun/tipot-core/wire"
)

func (s *Service) starterCreatedAt() (int64, error) {
	var at sql.NullInt64
	err := s.DB.DB().QueryRow("SELECT at FROM category WHERE title = ? ORDER BY at LIMIT 1", DndTitle).Scan(&at)
	if errors.Is(err, sql.ErrNoRows) {
		return 0, nil
	}
	return at.Int64, err
}

func isUntouchedStarter(row map[string]any, starterAt int64) bool {
	return starterAt > 0 &&
		wire.GetInt(row, "state", 0) == int(wire.SyncInitial) &&
		wire.GetLong(row, "at", 0) == starterAt &&
		wire.GetLong(row, "updated_at", 0) == starterAt
}

func (s *Service) enqueueStarterParent(table string, row map[string]any) error {
	var parent map[string]any
	var ok bool
	var err error
	parentTable := ""
	switch table {
	case TableItem:
		parentTable = TableGroup
		parent, ok, err = s.getGroup(wire.GetString(row, "group_id", ""))
	case TableGroup:
		parentTable = TableCategory
		parent, ok, err = s.getCategory(wire.GetString(row, "category_id", ""))
	default:
		return nil
	}
	if err != nil || !ok || wire.GetString(parent, "title", "") == DndTitle && parentTable == TableCategory {
		return err
	}
	starterAt, err := s.starterCreatedAt()
	if err != nil || !isUntouchedStarter(parent, starterAt) {
		return err
	}
	return s.enqueue(parentTable, parent, 0)
}

func isMediaRow(table string, row map[string]any) bool {
	if row["thumbnail"] != nil {
		return true
	}
	if table != TableItem {
		return false
	}
	switch wire.ItemType(wire.GetInt(row, "type", 0)) {
	case wire.ItemTypeImage, wire.ItemTypeVideo, wire.ItemTypeAudio, wire.ItemTypeDocument:
		return true
	}
	return false
}

func hasMissingFile(row map[string]any) bool {
	switch wire.ItemType(wire.GetInt(row, "type", 0)) {
	case wire.ItemTypeImage, wire.ItemTypeVideo, wire.ItemTypeAudio, wire.ItemTypeDocument:
	default:
		return false
	}
	data, err := wire.DecodeRow([]byte(wire.GetString(row, "data", "{}")))
	if err != nil {
		return true
	}
	_, err = os.Stat(wire.GetString(data, "path", ""))
	return err != nil
}

func (s *Service) QueueLocalContent() error {
	if s.Preferences == nil || s.Session == nil || s.Changes == nil {
		return nil
	}
	if value, _, err := s.Preferences.Get(wire.PrefPushedLocalContentForSync); err != nil || value == "yes" {
		return err
	}
	session, ok := s.Session()
	if !ok {
		return nil
	}
	starterAt, err := s.starterCreatedAt()
	if err != nil {
		return err
	}
	items, err := queryMaps(s.DB.DB(), "SELECT "+itemColumns+" FROM item WHERE state = 0 OR state IS NULL")
	if err != nil {
		return err
	}
	groups, err := queryMaps(s.DB.DB(), "SELECT "+groupColumns+" FROM itemgroup")
	if err != nil {
		return err
	}
	categories, err := queryMaps(s.DB.DB(), "SELECT "+categoryColumns+" FROM category WHERE title != ?", DndTitle)
	if err != nil {
		return err
	}
	enqueuer := &wire.Enqueuer{Crypto: s.Crypto}
	changes := []wire.Change{}
	needed := map[string]bool{}
	collect := func(table string, rows []map[string]any, parentColumn string) error {
		for _, row := range rows {
			if isUntouchedStarter(row, starterAt) && !needed[wire.GetString(row, "id", "")] {
				continue
			}
			if table == TableItem && hasMissingFile(row) {
				continue
			}
			mediaChanges := isMediaRow(table, row)
			enqueued, err := enqueuer.Build(
				row, table, session.MasterKey, session.UserID, session.DeviceID,
				wire.EnqueueOptions{MediaChanges: &mediaChanges},
			)
			if err != nil {
				return err
			}
			changes = append(changes, enqueued.Change)
			if parentColumn != "" {
				needed[wire.GetString(row, parentColumn, "")] = true
			}
		}
		return nil
	}
	if err := collect(TableItem, items, "group_id"); err != nil {
		return err
	}
	if err := collect(TableGroup, groups, "category_id"); err != nil {
		return err
	}
	if err := collect(TableCategory, categories, ""); err != nil {
		return err
	}
	if err := s.Changes.InsertMissingChanges(changes); err != nil {
		return err
	}
	return s.Preferences.Put(wire.PrefPushedLocalContentForSync, "yes")
}
