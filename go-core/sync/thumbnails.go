package sync

import (
	"encoding/base64"
	"errors"

	"github.com/sudiplun/tipot-core/crypto"
	"github.com/sudiplun/tipot-core/wire"
)

type ThumbnailService struct {
	Crypto    *crypto.Service
	Changes   ChangeQueue
	Local     ThumbnailStore
	Remote    RemoteThumbnailAPI
	MasterKey func() ([]byte, bool)
	OnError   func(string, error)
}

func (t *ThumbnailService) reportError(label string, err error) {
	if t.OnError != nil {
		t.OnError(label, err)
	}
}

var thumbnailPushTasks = []wire.SyncChangeTask{wire.PushThumbnail, wire.PushThumbnailFile}
var thumbnailFetchTasks = []wire.SyncChangeTask{wire.FetchThumbnail, wire.FetchThumbnailFile}

func (t *ThumbnailService) Delete() (int, error) {
	queued, err := t.Changes.ChangesByType(wire.DeleteThumbnail)
	if err != nil {
		return 0, err
	}
	deleted := 0
	for _, change := range queued {
		ok, err := t.deleteOne(change)
		if err != nil {
			t.reportError("deleteThumbnail|"+change.ID, err)
			continue
		}
		if ok {
			deleted++
		}
	}
	return deleted, nil
}

func (t *ThumbnailService) Push() (int, error) {
	queued, err := t.Changes.ChangesByTypes(thumbnailPushTasks)
	if err != nil {
		return 0, err
	}
	pushed := 0
	for _, change := range queued {
		ok, err := t.pushOne(change)
		if err != nil {
			t.reportError("pushThumbnail|"+change.ID, err)
			continue
		}
		if ok {
			pushed++
		}
	}
	return pushed, nil
}

func (t *ThumbnailService) Fetch() (int, error) {
	queued, err := t.Changes.ChangesByTypes(thumbnailFetchTasks)
	if err != nil {
		return 0, err
	}
	fetched := 0
	for _, change := range queued {
		ok, err := t.fetchOne(change)
		if err != nil {
			t.reportError("fetchThumbnail|"+change.ID, err)
			continue
		}
		if ok {
			fetched++
		}
	}
	return fetched, nil
}

func (t *ThumbnailService) deleteOne(change wire.Change) (bool, error) {
	userID, rowID, ok := splitChangeID(change.ID)
	if !ok {
		t.advance(change)
		return false, nil
	}
	if err := t.Remote.Delete(userID, rowID); err != nil {
		return false, err
	}
	if err := t.Remote.DeleteKeys(change.ID); err != nil {
		return false, err
	}
	t.advance(change)
	return true, nil
}

func (t *ThumbnailService) pushOne(change wire.Change) (bool, error) {
	userID, rowID, ok := splitChangeID(change.ID)
	if !ok {
		return false, nil
	}
	thumbnail, err := t.Local.Thumbnail(change.Name, rowID)
	if err != nil {
		return false, err
	}
	if thumbnail == nil {
		t.advance(change)
		return false, nil
	}
	key, ok := t.MasterKey()
	if !ok {
		return false, nil
	}
	cipher, err := t.Crypto.EncryptChange(thumbnail, key)
	if err != nil {
		return false, err
	}
	raw, err := base64.StdEncoding.DecodeString(cipher.CipherText)
	if err != nil {
		return false, err
	}
	if err := t.Remote.Upload(userID, rowID, raw); err != nil {
		return false, err
	}
	if err := t.Remote.UpsertKeys(change.ID, ThumbnailKeys{
		CipherNonce: cipher.CipherNonce,
		KeyCipher:   cipher.KeyCipher,
		KeyNonce:    cipher.KeyNonce,
	}); err != nil {
		return false, err
	}
	t.advance(change)
	return true, nil
}

func (t *ThumbnailService) fetchOne(change wire.Change) (bool, error) {
	userID, rowID, ok := splitChangeID(change.ID)
	if !ok {
		return false, nil
	}
	exists, err := t.Local.RowExists(change.Name, rowID)
	if err != nil {
		return false, err
	}
	if !exists {
		t.advance(change)
		return false, nil
	}
	keys, err := t.Remote.FetchKeys(change.ID)
	if err != nil {
		return false, err
	}
	if keys == nil {
		return false, nil
	}
	cipher, err := t.Remote.Download(userID, rowID)
	if err != nil {
		var notFound *ThumbnailNotFoundError
		if errors.As(err, &notFound) {
			t.advance(change)
			return false, nil
		}
		return false, err
	}
	key, ok := t.MasterKey()
	if !ok {
		return false, nil
	}
	plain, err := t.Crypto.DecryptChange(crypto.ChangeCipher{
		CipherText:  base64.StdEncoding.EncodeToString(cipher),
		CipherNonce: keys.CipherNonce,
		KeyCipher:   keys.KeyCipher,
		KeyNonce:    keys.KeyNonce,
	}, key)
	if err != nil {
		return false, nil
	}
	if err := t.Local.SaveThumbnail(change.Name, rowID, plain); err != nil {
		return false, err
	}
	t.advance(change)
	return true, nil
}

func (t *ThumbnailService) advance(change wire.Change) {
	current, ok := wire.SyncChangeTaskFromValue(change.Type)
	if !ok {
		return
	}
	next := wire.NextTaskType(current)
	if rowID := afterPipe(change.ID); rowID != "" {
		_ = t.Local.SetRowState(change.Name, rowID, wire.NextSyncState(current))
	}
	if next == wire.Delete {
		_ = t.Changes.DeleteChange(change.ID)
	} else {
		_ = t.Changes.UpdateChangeType(change.ID, next)
	}
}
