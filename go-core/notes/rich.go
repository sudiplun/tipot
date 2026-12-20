package notes

import (
	"encoding/base64"
	"encoding/json"
	"errors"
	"strings"

	"github.com/sudiplun/tipot-core/wire"
)

func attachReply(data string, reply map[string]any) string {
	if reply == nil {
		return data
	}
	root := map[string]any{}
	if strings.TrimSpace(data) != "" {
		_ = json.Unmarshal([]byte(data), &root)
	}
	root["reply_to"] = reply
	encoded, err := json.Marshal(root)
	if err != nil {
		return data
	}
	return string(encoded)
}

func (s *Service) DndCategoryID() (string, error) {
	row, ok, err := s.one("SELECT "+categoryColumns+" FROM category WHERE title = ? LIMIT 1", DndTitle)
	if err != nil {
		return "", err
	}
	if ok {
		return wire.GetString(row, "id", ""), nil
	}
	id := randomID()
	at := s.now()
	if _, err := s.DB.DB().Exec(
		"INSERT INTO category(id, profile_id, title, color, position, archived_at, at, state, updated_at, thumbnail) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
		id, nil, DndTitle, "#000000", 0, 0, at, 0, at, nil,
	); err != nil {
		return "", err
	}
	return id, nil
}

func (s *Service) RecentItems(limit int) ([]map[string]any, error) {
	if limit <= 0 {
		limit = 100
	}
	return queryMaps(
		s.DB.DB(),
		"SELECT "+itemColumns+" FROM item WHERE archived_at = 0 AND trashed_at = 0 ORDER BY at DESC LIMIT ?",
		limit,
	)
}

func (s *Service) CreateItemFull(groupID, text string, itemType int, data string, replyTo map[string]any) (map[string]any, error) {
	if strings.TrimSpace(text) == "" {
		return nil, errors.New("a note needs text")
	}
	if _, ok, err := s.getGroup(groupID); err != nil {
		return nil, err
	} else if !ok {
		return nil, errors.New("group not found")
	}
	if itemType == 0 {
		itemType = int(wire.ItemTypeText)
	}
	if _, ok := wire.ItemTypeFromValue(itemType); !ok {
		return nil, errors.New("unknown item type")
	}
	var dataValue any
	if strings.TrimSpace(data) != "" {
		dataValue = attachReply(data, replyTo)
	} else if replyTo != nil {
		dataValue = attachReply("", replyTo)
	}
	id := randomID()
	at := s.now()
	if _, err := s.DB.DB().Exec(
		"INSERT INTO item(id, group_id, text, starred, pinned, archived_at, type, data, at, updated_at, thumbnail, state) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
		id, groupID, text, 0, 0, 0, itemType, dataValue, at, at, nil, 0,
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

func (s *Service) UpdateItemFull(id string, text *string, data *string, itemType *int, groupID *string) (map[string]any, error) {
	existing, ok, err := s.getItem(id)
	if err != nil {
		return nil, err
	}
	if !ok {
		return nil, nil
	}
	newText := wire.GetString(existing, "text", "")
	if text != nil {
		if strings.TrimSpace(*text) == "" {
			return nil, errors.New("a note needs text")
		}
		newText = *text
	}
	newType := wire.GetInt(existing, "type", int(wire.ItemTypeText))
	if itemType != nil {
		if _, ok := wire.ItemTypeFromValue(*itemType); !ok {
			return nil, errors.New("unknown item type")
		}
		newType = *itemType
	}
	newGroup := wire.GetString(existing, "group_id", "")
	if groupID != nil && *groupID != "" {
		if _, ok, err := s.getGroup(*groupID); err != nil {
			return nil, err
		} else if !ok {
			return nil, errors.New("group not found")
		}
		newGroup = *groupID
	}
	var dataValue any
	if existing["data"] != nil {
		dataValue = existing["data"]
	}
	if data != nil {
		if *data == "" {
			dataValue = nil
		} else {
			dataValue = *data
		}
	}
	if _, err := s.DB.DB().Exec(
		"UPDATE item SET text = ?, data = ?, type = ?, group_id = ?, updated_at = ? WHERE id = ?",
		newText, dataValue, newType, newGroup, s.now(), id,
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

func (s *Service) SetItemType(id string, itemType int) (map[string]any, error) {
	if _, ok := wire.ItemTypeFromValue(itemType); !ok {
		return nil, errors.New("unknown item type")
	}
	return s.setItemField(id, "type", itemType)
}

func (s *Service) MoveItem(id, groupID string) (map[string]any, error) {
	if _, ok, err := s.getGroup(groupID); err != nil {
		return nil, err
	} else if !ok {
		return nil, errors.New("group not found")
	}
	return s.setItemField(id, "group_id", groupID)
}

func (s *Service) UpdateItemData(id, data string) (map[string]any, error) {
	if strings.TrimSpace(data) == "" {
		return s.setItemField(id, "data", nil)
	}
	return s.setItemField(id, "data", data)
}

func (s *Service) Reorder(kind string, ids []string) error {
	table := ""
	switch kind {
	case "category":
		table = TableCategory
	case "group":
		table = TableGroup
	default:
		return errors.New("unknown reorder kind")
	}
	for index, id := range ids {
		if _, err := s.DB.DB().Exec(
			"UPDATE "+table+" SET position = ?, updated_at = ? WHERE id = ?",
			index, s.now(), id,
		); err != nil {
			return err
		}
		var row map[string]any
		var ok bool
		var err error
		if table == TableCategory {
			row, ok, err = s.getCategory(id)
		} else {
			row, ok, err = s.getGroup(id)
		}
		if err != nil {
			return err
		}
		if !ok {
			continue
		}
		if table == TableCategory && wire.GetString(row, "title", "") == DndTitle {
			continue
		}
		if err := s.enqueue(table, row, 0); err != nil {
			return err
		}
	}
	return nil
}

func (s *Service) CreateMediaItem(groupID, kind, fileName, mime, title, path string, size int64, aspect *float64, duration string, thumbnail []byte, replyTo map[string]any) (map[string]any, error) {
	if _, ok, err := s.getGroup(groupID); err != nil {
		return nil, err
	} else if !ok {
		return nil, errors.New("group not found")
	}
	itemType := 0
	switch kind {
	case "image":
		itemType = int(wire.ItemTypeImage)
	case "video":
		itemType = int(wire.ItemTypeVideo)
	case "audio":
		itemType = int(wire.ItemTypeAudio)
	case "document":
		itemType = int(wire.ItemTypeDocument)
	default:
		return nil, errors.New("unknown media kind")
	}
	payload := map[string]any{
		"path": path,
		"mime": mime,
		"name": fileName,
		"size": size,
	}
	if kind == "document" && strings.TrimSpace(title) != "" {
		payload["title"] = title
	}
	if aspect != nil {
		payload["aspect"] = *aspect
	}
	if strings.TrimSpace(duration) != "" {
		payload["duration"] = duration
	}
	encoded, err := json.Marshal(payload)
	if err != nil {
		return nil, err
	}
	data := attachReply(string(encoded), replyTo)
	var thumbnailValue any
	if len(thumbnail) > 0 {
		thumbnailValue = base64.StdEncoding.EncodeToString(thumbnail)
	}
	id := randomID()
	at := s.now()
	text := "DND|#" + kind + "|" + fileName
	if _, err := s.DB.DB().Exec(
		"INSERT INTO item(id, group_id, text, starred, pinned, archived_at, type, data, at, updated_at, thumbnail, state) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
		id, groupID, text, 0, 0, 0, itemType, data, at, at, thumbnailValue, 0,
	); err != nil {
		return nil, err
	}
	if _, err := s.DB.DB().Exec("INSERT INTO itemfile(id, hash) VALUES (?, ?)", id, fileName); err != nil {
		return nil, err
	}
	row, _, err := s.getItem(id)
	if err != nil {
		return nil, err
	}
	if err := s.enqueueWithMedia(TableItem, row, 0, true); err != nil {
		return nil, err
	}
	return row, nil
}
