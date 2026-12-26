package wire

import (
	"bytes"
	"encoding/hex"
	"encoding/json"
	"os"
	"testing"

	"github.com/sudiplun/tipot-core/crypto"
)

func TestWireConstantsMatchKotlin(t *testing.T) {
	if ItemTypeText != 100000 || ItemTypeImage != 110000 || ItemTypeAudio != 130000 ||
		ItemTypeTask != 180000 || ItemTypeCompletedTask != 180010 {
		t.Fatal("item type values changed")
	}
	if v, ok := ItemTypeFromValue(140000); !ok || v != ItemTypeDocument {
		t.Fatal("item type lookup failed")
	}
	if Delete != 0 || PushMap != 10 || PushFile != 20 || DeleteThumbnail != 140 {
		t.Fatal("sync task values changed")
	}
	if GetString(map[string]any{"email": nil}, "email", "") != "" {
		t.Fatal("null string should resolve to default")
	}
	if GetInt(map[string]any{"type": nil}, "type", 0) != 0 {
		t.Fatal("null int should resolve to default")
	}
	if GetString(map[string]any{}, "missing", "fallback") != "fallback" {
		t.Fatal("missing string should resolve to fallback")
	}
}

func TestStateMachineMatchesKotlin(t *testing.T) {
	contact := ItemTypeContact
	image := ItemTypeImage
	audio := ItemTypeAudio
	text := ItemTypeText
	if PushChangeTaskType("category", true, nil) != PushMap {
		t.Fatal("category without thumbnail")
	}
	if PushChangeTaskType("itemgroup", false, nil) != PushMapThumbnail {
		t.Fatal("group with thumbnail")
	}
	if PushChangeTaskType("item", false, &contact) != PushMapThumbnail {
		t.Fatal("contact with thumbnail")
	}
	if PushChangeTaskType("item", false, &image) != PushMapThumbnailFile {
		t.Fatal("image")
	}
	if PushChangeTaskType("item", true, &audio) != PushMapFile {
		t.Fatal("audio")
	}
	if PushChangeTaskType("item", true, &text) != PushMap {
		t.Fatal("text")
	}
	if NextTaskType(PushMapFile) != PushFile || NextTaskType(PushMapThumbnailFile) != PushThumbnailFile ||
		NextTaskType(PushThumbnailFile) != PushFile {
		t.Fatal("push task chain")
	}
	if NextTaskType(FetchThumbnailFile) != FetchFile || NextTaskType(FetchFile) != Delete {
		t.Fatal("fetch task chain")
	}
	if NextSyncState(PushMap) != SyncUploaded || NextSyncState(PushMapFile) != SyncUploading ||
		NextSyncState(FetchThumbnailFile) != SyncDownloading || NextSyncState(FetchFile) != SyncDownloaded {
		t.Fatal("next sync state")
	}
}

func TestChangeEnvelopeMatchesFixture(t *testing.T) {
	data, err := os.ReadFile("testdata/change_fixture.json")
	if err != nil {
		t.Fatal(err)
	}
	var fixture struct {
		MasterKeyHex string             `json:"masterKeyHex"`
		PlainRowHex  string             `json:"plainRowHex"`
		Envelope     EncryptedChangeRow `json:"envelope"`
	}
	if err := json.Unmarshal(data, &fixture); err != nil {
		t.Fatal(err)
	}
	masterKey, err := hex.DecodeString(fixture.MasterKeyHex)
	if err != nil {
		t.Fatal(err)
	}
	plain, err := crypto.New().DecryptChange(fixture.Envelope.ToChangeCipher(), masterKey)
	if err != nil {
		t.Fatalf("decrypt fixture envelope: %v", err)
	}
	want, err := hex.DecodeString(fixture.PlainRowHex)
	if err != nil {
		t.Fatal(err)
	}
	if !bytes.Equal(plain, want) {
		t.Fatalf("plaintext mismatch: got %s want %s", plain, want)
	}
}

func TestEnqueuerBuildsDecryptableChange(t *testing.T) {
	s := crypto.New()
	enqueuer := Enqueuer{Crypto: s}
	masterKey := bytes.Repeat([]byte{0x40}, 32)
	row := map[string]any{
		"id":         "row-1",
		"title":      "Work",
		"updated_at": json.Number("1"),
		"type":       json.Number("110000"),
		"thumbnail":  "AQID",
		"data":       `{"path":"/tmp/a","name":"a.jpg","mime":"image/jpeg","size":12}`,
	}
	enqueued, err := enqueuer.Build(row, "item", masterKey, "user-1", "device-1", EnqueueOptions{})
	if err != nil {
		t.Fatal(err)
	}
	if enqueued.Change.ID != "user-1|row-1" || enqueued.Task != PushMapThumbnailFile {
		t.Fatalf("unexpected change: %+v", enqueued)
	}
	if enqueued.Change.Thumbnail == nil || *enqueued.Change.Thumbnail != "AQID" {
		t.Fatal("thumbnail not carried")
	}
	changeData, err := DecodeChangeData(enqueued.Change)
	if err != nil {
		t.Fatal(err)
	}
	if changeData["device_id"] != "device-1" || changeData["user_id"] != "user-1" {
		t.Fatal("envelope identity fields")
	}
	plain, err := s.DecryptChange(crypto.ChangeCipher{
		CipherText:  changeData["cipher_text"].(string),
		CipherNonce: changeData["cipher_nonce"].(string),
		KeyCipher:   changeData["key_cipher"].(string),
		KeyNonce:    changeData["key_nonce"].(string),
	}, masterKey)
	if err != nil {
		t.Fatal(err)
	}
	decoded, err := DecodeRow(plain)
	if err != nil {
		t.Fatal(err)
	}
	if decoded["table"] != "item" || NumberToInt(decoded["thumbnail"], 0) != 1 ||
		NumberToInt(decoded["deleted"], -1) != 0 {
		t.Fatalf("unexpected plaintext: %v", decoded)
	}
}

func TestEditWhileThumbnailUploadPendsKeepsFileUpload(t *testing.T) {
	itemType := ItemTypeImage
	pending := PushThumbnailFile
	if task := NextTaskAfterUpdate("item", false, &itemType, false, &pending); task != PushMapThumbnailFile {
		t.Fatalf("task = %d, want %d", task, PushMapThumbnailFile)
	}
}
