package crypto

import (
	"bytes"
	"encoding/hex"
	"encoding/json"
	"os"
	"strings"
	"testing"

	"golang.org/x/crypto/nacl/secretbox"
)

func encryptWithNonce(t *testing.T, s *Service, plain, key, nonce []byte) []byte {
	t.Helper()
	var keyArray [32]byte
	var nonceArray [24]byte
	copy(keyArray[:], key)
	copy(nonceArray[:], nonce)
	return secretbox.Seal(nil, plain, &nonceArray, &keyArray)
}

type fixtures struct {
	Argon2id struct {
		Password      string `json:"password"`
		SaltHex       string `json:"saltHex"`
		OpsLimit      uint32 `json:"opsLimit"`
		MemLimit      uint32 `json:"memLimit"`
		DerivedKeyHex string `json:"derivedKeyHex"`
	} `json:"argon2id"`
	Secretbox struct {
		KeyHex    string `json:"keyHex"`
		NonceHex  string `json:"nonceHex"`
		PlainHex  string `json:"plainHex"`
		CipherHex string `json:"cipherHex"`
	} `json:"secretbox"`
	Secretstream struct {
		KeyHex  string `json:"keyHex"`
		Partial struct {
			PlainHex     string `json:"plainHex"`
			CipherHex    string `json:"cipherHex"`
			CipherLength int    `json:"cipherLength"`
		} `json:"partial"`
		Exact4096 struct {
			PlainHex     string `json:"plainHex"`
			CipherHex    string `json:"cipherHex"`
			CipherLength int    `json:"cipherLength"`
		} `json:"exact4096"`
		Empty struct {
			PlainHex     string `json:"plainHex"`
			CipherHex    string `json:"cipherHex"`
			CipherLength int    `json:"cipherLength"`
		} `json:"empty"`
	} `json:"secretstream"`
	Bip39 struct {
		EntropyHex string `json:"entropyHex"`
		Mnemonic   string `json:"mnemonic"`
	} `json:"bip39"`
	SHA256 struct {
		Input     string `json:"input"`
		DigestHex string `json:"digestHex"`
	} `json:"sha256"`
}

func loadFixtures(t *testing.T) fixtures {
	t.Helper()
	data, err := os.ReadFile("testdata/crypto_fixtures.json")
	if err != nil {
		t.Fatalf("read fixtures: %v", err)
	}
	var f fixtures
	if err := json.Unmarshal(data, &f); err != nil {
		t.Fatalf("parse fixtures: %v", err)
	}
	return f
}

func mustHex(t *testing.T, value string) []byte {
	t.Helper()
	out, err := hex.DecodeString(value)
	if err != nil {
		t.Fatalf("bad hex: %v", err)
	}
	return out
}

func TestArgon2idMatchesFixture(t *testing.T) {
	f := loadFixtures(t)
	salt := mustHex(t, f.Argon2id.SaltHex)
	key, err := New().DeriveKeyFromPassword(f.Argon2id.Password, salt)
	if err != nil {
		t.Fatal(err)
	}
	if got, want := hex.EncodeToString(key), f.Argon2id.DerivedKeyHex; got != want {
		t.Fatalf("derived key mismatch: got %s want %s", got, want)
	}
}

func TestSecretBoxMatchesFixture(t *testing.T) {
	f := loadFixtures(t)
	s := New()
	key := mustHex(t, f.Secretbox.KeyHex)
	nonce := mustHex(t, f.Secretbox.NonceHex)
	plain := mustHex(t, f.Secretbox.PlainHex)
	cipher := mustHex(t, f.Secretbox.CipherHex)

	got, err := s.DecryptBytes(cipher, nonce, key)
	if err != nil {
		t.Fatal(err)
	}
	if !bytes.Equal(got, plain) {
		t.Fatalf("decrypt mismatch: got %x want %x", got, plain)
	}
	re := encryptWithNonce(t, s, plain, key, nonce)
	if !bytes.Equal(re, cipher) {
		t.Fatalf("encrypt mismatch: got %x want %x", re, cipher)
	}
}

func TestSecretStreamMatchesFixtures(t *testing.T) {
	f := loadFixtures(t)
	s := New()
	key := mustHex(t, f.Secretstream.KeyHex)
	cases := []struct {
		name   string
		plain  string
		cipher string
		length int
	}{
		{"empty", f.Secretstream.Empty.PlainHex, f.Secretstream.Empty.CipherHex, f.Secretstream.Empty.CipherLength},
		{"partial", f.Secretstream.Partial.PlainHex, f.Secretstream.Partial.CipherHex, f.Secretstream.Partial.CipherLength},
		{"exact4096", f.Secretstream.Exact4096.PlainHex, f.Secretstream.Exact4096.CipherHex, f.Secretstream.Exact4096.CipherLength},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			cipher := mustHex(t, tc.cipher)
			plain := mustHex(t, tc.plain)
			if len(cipher) != tc.length {
				t.Fatalf("fixture length mismatch: %d vs %d", len(cipher), tc.length)
			}
			got, err := s.DecryptFile(cipher, key)
			if err != nil {
				t.Fatalf("decrypt: %v", err)
			}
			if !bytes.Equal(got, plain) {
				t.Fatalf("plain mismatch")
			}
		})
	}

	partialPlain := mustHex(t, f.Secretstream.Partial.PlainHex)
	result, err := s.EncryptFile(partialPlain, key)
	if err != nil {
		t.Fatal(err)
	}
	if len(result.Cipher) != f.Secretstream.Partial.CipherLength {
		t.Fatalf("encrypt length mismatch: got %d want %d", len(result.Cipher), f.Secretstream.Partial.CipherLength)
	}
	roundTrip, err := s.DecryptFile(result.Cipher, key)
	if err != nil {
		t.Fatal(err)
	}
	if !bytes.Equal(roundTrip, partialPlain) {
		t.Fatalf("round trip mismatch")
	}
}

func TestBip39MatchesFixture(t *testing.T) {
	f := loadFixtures(t)
	entropy := mustHex(t, f.Bip39.EntropyHex)
	mnemonic, err := EntropyToMnemonic(entropy)
	if err != nil {
		t.Fatal(err)
	}
	if mnemonic != f.Bip39.Mnemonic {
		t.Fatalf("mnemonic mismatch: got %s want %s", mnemonic, f.Bip39.Mnemonic)
	}
	back, err := MnemonicToEntropy(mnemonic)
	if err != nil {
		t.Fatal(err)
	}
	if !bytes.Equal(back, entropy) {
		t.Fatalf("entropy mismatch")
	}
}

func TestSHA256MatchesFixture(t *testing.T) {
	f := loadFixtures(t)
	if got := SHA256Hex([]byte(f.SHA256.Input)); got != f.SHA256.DigestHex {
		t.Fatalf("sha256 mismatch: got %s want %s", got, f.SHA256.DigestHex)
	}
}

func TestEncryptChangeRoundTrip(t *testing.T) {
	s := New()
	master := bytes.Repeat([]byte{0x40}, 32)
	plain := []byte(`{"id":"row-1","title":"Work"}`)
	cipher, err := s.EncryptChange(plain, master)
	if err != nil {
		t.Fatal(err)
	}
	got, err := s.DecryptChange(cipher, master)
	if err != nil {
		t.Fatal(err)
	}
	if !bytes.Equal(got, plain) {
		t.Fatalf("change round trip mismatch")
	}
	other := bytes.Repeat([]byte{0x01}, 32)
	if _, err := s.DecryptChange(cipher, other); err == nil {
		t.Fatalf("expected failure with wrong master key")
	}
}

func TestMnemonicAcceptsKeyboardFormatting(t *testing.T) {
	entropy := make([]byte, 32)
	words, err := EntropyToMnemonic(entropy)
	if err != nil {
		t.Fatal(err)
	}
	typed := " A" + strings.ReplaceAll(words[1:], " ", "\n ") + " "
	decoded, err := MnemonicToEntropy(typed)
	if err != nil || !bytes.Equal(decoded, entropy) {
		t.Fatalf("typed words rejected: %v", err)
	}
}
