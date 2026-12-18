package sync

import (
	"encoding/base64"
	"encoding/json"
	"errors"
	"strconv"
	"strings"

	"github.com/sudiplun/tipot-core/crypto"
	"github.com/sudiplun/tipot-core/wire"
)

const (
	MaxUploadBytes   = 50 * 1024 * 1024
	MaxDownloadBytes = 20 * 1024 * 1024
	FileParts        = 1
)

type FileService struct {
	Crypto    *crypto.Service
	Changes   ChangeQueue
	Local     FileStore
	Remote    RemoteFileAPI
	Files     FileSystem
	MasterKey func() ([]byte, bool)
	NowMillis func() int64
	OnError   func(string, error)
}

func (f *FileService) nowMillis() int64 {
	if f.NowMillis != nil {
		return f.NowMillis()
	}
	return wire.NowMillis()
}

func (f *FileService) reportError(label string, err error) {
	if f.OnError != nil {
		f.OnError(label, err)
	}
}

func (f *FileService) Delete() (int, error) {
	queued, err := f.Changes.ChangesByType(wire.DeleteThumbnailFile)
	if err != nil {
		return 0, err
	}
	deleted := 0
	for _, change := range queued {
		ok, err := f.deleteOne(change)
		if err != nil {
			f.reportError("deleteFile|"+change.ID, err)
			continue
		}
		if ok {
			deleted++
		}
	}
	return deleted, nil
}

func (f *FileService) Push() (bool, error) {
	completed, err := f.Local.CompletedUploads()
	if err != nil {
		return false, err
	}
	for _, row := range completed {
		file := fileRowFromStore(row)
		if err := f.Remote.SyncUploaded(file.ID, file.UploadedAt, file.PartsUploaded); err != nil {
			f.reportError("pushFiles|"+file.ID, err)
			continue
		}
		if err := f.Local.DeleteFile(file.ID); err != nil {
			f.reportError("pushFiles|"+file.ID, err)
			continue
		}
		if change, err := f.Changes.GetChange(file.ChangeID); err == nil && change != nil {
			f.advance(*change, true)
		}
	}
	pending, err := f.Local.PendingUploads()
	if err != nil {
		return false, err
	}
	for _, row := range pending {
		f.pushFile(fileRowFromStore(row))
	}
	queued, err := f.Changes.ChangesByType(wire.PushFile)
	if err != nil {
		return false, err
	}
	for _, change := range queued {
		if err := f.checkPushFile(change); err != nil {
			f.reportError("checkPushFile|"+change.ID, err)
		}
	}
	return false, nil
}

func (f *FileService) Fetch() (int, error) {
	queued, err := f.Changes.ChangesByType(wire.FetchFile)
	if err != nil {
		return 0, err
	}
	fetched := 0
	for _, change := range queued {
		ok, err := f.fetchOne(change)
		if err != nil {
			f.reportError("fetchFile|"+change.ID, err)
			continue
		}
		if ok {
			fetched++
		}
	}
	return fetched, nil
}

func (f *FileService) DownloadOnDemand(userID, itemID, fileName, filePath string) bool {
	_ = f.Local.SetRowState("item", itemID, wire.SyncDownloading)
	downloaded := func() bool {
		server, err := f.Remote.FetchRow(userID + "|" + fileName)
		if err != nil || server == nil || server.UploadedAt == 0 {
			return false
		}
		key, ok := f.decryptFileKey(server.KeyCipher, server.KeyNonce)
		if !ok {
			return false
		}
		cipher, err := f.Remote.Download(userID, fileName)
		if err != nil {
			f.reportError("downloadOnDemand|"+fileName, err)
			return false
		}
		plain, err := f.Crypto.DecryptFile(cipher, key)
		if err != nil {
			f.reportError("downloadOnDemand|"+fileName, err)
			return false
		}
		if err := f.Files.Write(filePath, plain); err != nil {
			f.reportError("downloadOnDemand|"+fileName, err)
			return false
		}
		return true
	}()
	state := wire.SyncDownloadable
	if downloaded {
		state = wire.SyncDownloaded
	}
	_ = f.Local.SetRowState("item", itemID, state)
	return downloaded
}

func (f *FileService) deleteOne(change wire.Change) (bool, error) {
	userID, _, ok := splitChangeID(change.ID)
	if !ok {
		f.advance(change, true)
		return false, nil
	}
	name := ""
	if change.Map != nil {
		if parsed := parseMap(*change.Map); parsed != nil {
			name = asText(parsed["name"])
		}
	}
	if name == "" {
		f.advance(change, true)
		return false, nil
	}
	_ = f.Remote.DeleteStorageObject(userID, name)
	if err := f.Remote.DeleteRow(userID + "|" + name); err != nil {
		f.reportError("deleteFile|"+name, err)
		return false, err
	}
	f.advance(change, true)
	return true, nil
}

func (f *FileService) checkPushFile(change wire.Change) error {
	if change.Map == nil {
		return nil
	}
	data := parseMap(*change.Map)
	if data == nil {
		return nil
	}
	fileIn := asText(data["path"])
	if fileIn == "" {
		f.reportError("checkPushFile|fileIn is null|"+change.ID, errors.New("no path"))
		return nil
	}
	userID, _, ok := splitChangeID(change.ID)
	if !ok {
		return nil
	}
	nameFromData := asText(data["name"])
	fileName := nameFromData
	if fileName == "" {
		if idx := strings.LastIndex(fileIn, "/"); idx >= 0 {
			fileName = fileIn[idx+1:]
		} else {
			fileName = fileIn
		}
	}
	if fileName == "" {
		return nil
	}
	fileID := userID + "|" + fileName

	existing, err := f.Local.GetFile(fileID)
	if err != nil {
		return err
	}
	if existing != nil {
		f.pushFile(fileRowFromStore(*existing))
		return nil
	}
	server, err := f.Remote.FetchRow(fileID)
	if err != nil {
		return err
	}
	if server != nil {
		if server.UploadedAt == 0 {
			row := *server
			row.ID = fileID
			row.ChangeID = change.ID
			row.Path = fileIn
			if err := f.Local.InsertFile(fileRowToStore(row)); err != nil {
				return err
			}
			f.pushFile(row)
		} else {
			f.advance(change, true)
		}
		return nil
	}
	if !f.Files.Exists(fileIn) {
		return f.Local.DeleteItemWithChange(change.ID)
	}
	plain, err := f.Files.Read(fileIn)
	if err != nil || plain == nil {
		f.reportError("checkPushFile|read failed|"+change.ID, errors.New("unreadable file"))
		return nil
	}
	master, ok := f.MasterKey()
	if !ok {
		f.reportError("checkPushFile|Master key missing|"+change.ID, errors.New("no key"))
		return nil
	}
	encrypted, err := f.Crypto.EncryptFile(plain, nil)
	if err != nil {
		return err
	}
	size := int64(len(encrypted.Cipher))
	if size > MaxUploadBytes {
		f.reportError("checkPushFile|file too large for Supabase Storage|"+strconv.FormatInt(size, 10), errors.New("file too large"))
		return nil
	}
	wrapped, err := f.Crypto.EncryptBytes(encrypted.Key, master)
	if err != nil {
		return err
	}
	keyCipher := base64.StdEncoding.EncodeToString(wrapped.Cipher)
	keyNonce := base64.StdEncoding.EncodeToString(wrapped.Nonce)
	if err := f.Remote.InsertRow(fileID, userID, keyCipher, keyNonce, FileParts, size); err != nil {
		return err
	}
	row := FileRow{
		ID: fileID, ChangeID: change.ID, Path: fileIn, Size: size,
		KeyCipher: keyCipher, KeyNonce: keyNonce, Parts: FileParts, PartsUploaded: 0, UploadedAt: 0,
	}
	if err := f.Local.InsertFile(fileRowToStore(row)); err != nil {
		return err
	}
	f.pushFile(row)
	return nil
}

func (f *FileService) pushFile(file FileRow) {
	userID, fileName, ok := splitChangeID(file.ID)
	if !ok {
		return
	}
	server, err := f.Remote.FetchRow(file.ID)
	if err != nil {
		f.reportError("pushFile|"+fileName, err)
		return
	}
	if server == nil {
		f.reportError("pushFile|no server entry for "+fileName, errors.New("missing row"))
		return
	}
	if server.UploadedAt > 0 {
		if change, err := f.Changes.GetChange(file.ChangeID); err == nil && change != nil {
			f.advance(*change, true)
		}
		return
	}
	plain, err := f.Files.Read(file.Path)
	if err != nil || plain == nil {
		f.reportError("pushFile|missing local file "+fileName, errors.New("missing file"))
		return
	}
	key, ok := f.decryptFileKey(file.KeyCipher, file.KeyNonce)
	if !ok {
		f.reportError("pushFile|key decryption failed "+fileName, errors.New("bad key"))
		return
	}
	encrypted, err := f.Crypto.EncryptFile(plain, key)
	if err != nil {
		f.reportError("pushFile|"+fileName, err)
		return
	}
	if err := f.Remote.Upload(userID, fileName, encrypted.Cipher); err != nil {
		f.reportError("pushFile|"+fileName, err)
		return
	}
	now := f.nowMillis()
	if err := f.Remote.MarkUploaded(file.ID, now, FileParts); err != nil {
		f.reportError("pushFile|"+fileName, err)
		return
	}
	file.PartsUploaded = FileParts
	file.UploadedAt = now
	if err := f.Local.UpdateFile(fileRowToStore(file)); err != nil {
		f.reportError("pushFile|"+fileName, err)
		return
	}
	if change, err := f.Changes.GetChange(file.ChangeID); err == nil && change != nil {
		f.advance(*change, true)
	}
}

func (f *FileService) fetchOne(change wire.Change) (bool, error) {
	userID, itemRowID, ok := splitChangeID(change.ID)
	if !ok {
		f.advance(change, true)
		return false, nil
	}
	exists, err := f.Local.ItemExists(itemRowID)
	if err != nil {
		return false, err
	}
	if !exists {
		f.advance(change, true)
		return false, nil
	}
	var data map[string]any
	if change.Map != nil {
		data = parseMap(*change.Map)
	}
	if data == nil {
		f.reportError("fetchFiles|no file data|"+change.ID, errors.New("no data"))
		f.advance(change, true)
		return false, nil
	}
	fileName := asText(data["name"])
	filePath := asText(data["path"])
	if fileName == "" || filePath == "" {
		f.reportError("fetchFiles|no file in the change data|"+change.ID, errors.New("no file"))
		f.advance(change, true)
		return false, nil
	}
	if f.Files.Exists(filePath) {
		f.advance(change, true)
		return false, nil
	}
	server, err := f.Remote.FetchRow(userID + "|" + fileName)
	if err != nil {
		return false, err
	}
	if server == nil || server.UploadedAt == 0 {
		return false, nil
	}
	size := asNumber(data["size"])
	if size > MaxDownloadBytes {
		f.markDownloadable(change)
		return false, nil
	}
	key, ok := f.decryptFileKey(server.KeyCipher, server.KeyNonce)
	if !ok {
		f.reportError("fetchFiles|key decryption failed|"+fileName, errors.New("bad key"))
		return false, nil
	}
	cipher, err := f.Remote.Download(userID, fileName)
	if err != nil {
		return false, err
	}
	plain, err := f.Crypto.DecryptFile(cipher, key)
	if err != nil {
		return false, err
	}
	if err := f.Files.Write(filePath, plain); err != nil {
		return false, err
	}
	f.advance(change, true)
	return true, nil
}

func (f *FileService) markDownloadable(change wire.Change) {
	_, rowID, ok := splitChangeID(change.ID)
	if !ok {
		return
	}
	_ = f.Local.SetRowState(change.Name, rowID, wire.SyncDownloadable)
	f.advance(change, false)
}

func (f *FileService) advance(change wire.Change, updateState bool) {
	current, ok := wire.SyncChangeTaskFromValue(change.Type)
	if !ok {
		return
	}
	next := wire.NextTaskType(current)
	if updateState {
		_, rowID, ok := splitChangeID(change.ID)
		if !ok {
			return
		}
		_ = f.Local.SetRowState(change.Name, rowID, wire.NextSyncState(current))
	}
	if next == wire.Delete {
		_ = f.Changes.DeleteChange(change.ID)
	} else {
		_ = f.Changes.UpdateChangeType(change.ID, next)
	}
}

func (f *FileService) decryptFileKey(keyCipher, keyNonce string) ([]byte, bool) {
	master, ok := f.MasterKey()
	if !ok {
		return nil, false
	}
	cipherBytes, err := base64.StdEncoding.DecodeString(keyCipher)
	if err != nil {
		return nil, false
	}
	nonceBytes, err := base64.StdEncoding.DecodeString(keyNonce)
	if err != nil {
		return nil, false
	}
	key, err := f.Crypto.DecryptBytes(cipherBytes, nonceBytes, master)
	if err != nil {
		return nil, false
	}
	return key, true
}

func parseMap(value string) map[string]any {
	var out map[string]any
	if err := json.Unmarshal([]byte(value), &out); err != nil {
		return nil
	}
	return out
}

func asText(value any) string {
	out, _ := wire.ContentString(value)
	return out
}

func asNumber(value any) int64 {
	return wire.NumberToLong(value, 0)
}
