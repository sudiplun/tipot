package wire

import (
	"encoding/json"
	"errors"

	"github.com/sudiplun/tipot-core/crypto"
)

type EnqueuedChange struct {
	Change  Change
	Task    SyncChangeTask
	DataMap map[string]any
}

type Enqueuer struct {
	Crypto *crypto.Service
}

type EnqueueOptions struct {
	DeleteTask   int
	MediaChanges *bool
	Pending      *SyncChangeTask
}

func (e *Enqueuer) Build(
	row map[string]any,
	table string,
	masterKey []byte,
	userID string,
	deviceID string,
	options EnqueueOptions,
) (EnqueuedChange, error) {
	rowID, ok := row["id"].(string)
	if !ok || rowID == "" {
		return EnqueuedChange{}, errors.New("row is missing a string id")
	}
	updatedRaw, hasUpdated := row["updated_at"]
	if !hasUpdated || updatedRaw == nil {
		return EnqueuedChange{}, errors.New("row " + rowID + " is missing updated_at")
	}
	updatedAt := NumberToLong(updatedRaw, 0)

	var thumbnail *string
	if raw, exists := row["thumbnail"]; exists && raw != nil {
		if s, ok := ContentString(raw); ok {
			thumbnail = &s
		}
	}
	var itemType *ItemType
	if raw, exists := row["type"]; exists && raw != nil {
		if t, ok := ItemTypeFromValue(NumberToInt(raw, 0)); ok {
			itemType = &t
		}
	}

	plaintext := make(map[string]any, len(row)+3)
	for key, value := range row {
		plaintext[key] = value
	}
	plaintext["table"] = table
	if thumbnail == nil {
		plaintext["thumbnail"] = 0
	} else {
		plaintext["thumbnail"] = 1
	}
	plaintext["deleted"] = options.DeleteTask
	plainBytes, err := json.Marshal(plaintext)
	if err != nil {
		return EnqueuedChange{}, err
	}
	cipher, err := e.Crypto.EncryptChange(plainBytes, masterKey)
	if err != nil {
		return EnqueuedChange{}, err
	}

	changeID := userID + "|" + rowID
	changeData := struct {
		ID          string `json:"id"`
		UserID      string `json:"user_id"`
		UpdatedAt   int64  `json:"updated_at"`
		DeviceID    string `json:"device_id"`
		CipherText  string `json:"cipher_text"`
		CipherNonce string `json:"cipher_nonce"`
		KeyCipher   string `json:"key_cipher"`
		KeyNonce    string `json:"key_nonce"`
	}{
		ID:          changeID,
		UserID:      userID,
		UpdatedAt:   updatedAt,
		DeviceID:    deviceID,
		CipherText:  cipher.CipherText,
		CipherNonce: cipher.CipherNonce,
		KeyCipher:   cipher.KeyCipher,
		KeyNonce:    cipher.KeyNonce,
	}
	changeDataBytes, err := json.Marshal(changeData)
	if err != nil {
		return EnqueuedChange{}, err
	}

	var task SyncChangeTask
	switch options.DeleteTask {
	case 2:
		task = PushMapDeleteThumbnailFile
	case 1:
		task = PushMapDeleteThumbnail
	default:
		mediaChanges := true
		if options.MediaChanges != nil {
			mediaChanges = *options.MediaChanges
		}
		task = NextTaskAfterUpdate(table, thumbnail == nil, itemType, mediaChanges, options.Pending)
	}

	dataMap := decodeDataMap(row["data"])
	var dataMapJSON *string
	if dataMap != nil {
		encoded, err := json.Marshal(dataMap)
		if err != nil {
			return EnqueuedChange{}, err
		}
		s := string(encoded)
		dataMapJSON = &s
	}

	return EnqueuedChange{
		Change: Change{
			ID:        changeID,
			Name:      table,
			Data:      string(changeDataBytes),
			Type:      int(task),
			Thumbnail: thumbnail,
			Map:       dataMapJSON,
		},
		Task:    task,
		DataMap: dataMap,
	}, nil
}

func decodeDataMap(value any) map[string]any {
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

func DecodeChangeData(change Change) (map[string]any, error) {
	var out map[string]any
	if err := json.Unmarshal([]byte(change.Data), &out); err != nil {
		return nil, err
	}
	if out == nil {
		return nil, errors.New("change data is not a JSON object")
	}
	return out, nil
}

func (r EncryptedChangeRow) ToChangeCipher() crypto.ChangeCipher {
	return crypto.ChangeCipher{
		CipherText:  r.CipherText,
		CipherNonce: r.CipherNonce,
		KeyCipher:   r.KeyCipher,
		KeyNonce:    r.KeyNonce,
	}
}

func MediaTaskFor(table string, row map[string]any, hasThumbnail bool) *SyncChangeTask {
	var task SyncChangeTask
	switch table {
	case "category", "itemgroup":
		if hasThumbnail {
			task = FetchThumbnail
			return &task
		}
		return nil
	case "item":
		rawType := row["type"]
		if rawType == nil {
			return nil
		}
		itemType, ok := ItemTypeFromValue(NumberToInt(rawType, 0))
		if !ok {
			return nil
		}
		switch itemType {
		case ItemTypeDocument, ItemTypeAudio:
			task = FetchFile
			return &task
		case ItemTypeImage, ItemTypeVideo:
			task = FetchThumbnailFile
			return &task
		case ItemTypeContact:
			if hasThumbnail {
				task = FetchThumbnail
				return &task
			}
		}
		return nil
	default:
		return nil
	}
}
