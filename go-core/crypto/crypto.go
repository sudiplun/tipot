package crypto

import (
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
	"errors"
	"fmt"
	"io"
	"strings"

	"github.com/tyler-smith/go-bip39"
	"golang.org/x/crypto/argon2"
	"golang.org/x/crypto/nacl/secretbox"
)

const (
	SecretBoxKeyBytes     = 32
	SecretBoxNonceBytes   = 24
	SecretBoxMACBytes     = 16
	PasswordSaltBytes     = 16
	SecretStreamKeyBytes  = 32
	SecretStreamHeaderLen = 24
	SecretStreamABytes    = 17
	SecretStreamChunkSize = 4096
	TagMessage            = 0
	TagFinal              = 3
	Argon2OpsLimit        = 16
	Argon2MemLimit        = 268435456
)

type SecretBoxResult struct {
	Cipher []byte
	Key    []byte
	Nonce  []byte
}

type FileEncryptionResult struct {
	Key    []byte
	Cipher []byte
}

type ChangeCipher struct {
	CipherText  string
	CipherNonce string
	KeyCipher   string
	KeyNonce    string
}

type Service struct {
	Random io.Reader
}

func New() *Service {
	return &Service{Random: rand.Reader}
}

func (s *Service) randomBytes(size int) ([]byte, error) {
	out := make([]byte, size)
	_, err := io.ReadFull(s.Random, out)
	return out, err
}

func (s *Service) GenerateKey() ([]byte, error) {
	return s.randomBytes(SecretBoxKeyBytes)
}

func (s *Service) GenerateSecretStreamKey() ([]byte, error) {
	return s.randomBytes(SecretStreamKeyBytes)
}

func (s *Service) GenerateSalt() ([]byte, error) {
	return s.randomBytes(PasswordSaltBytes)
}

func (s *Service) GenerateNonce() ([]byte, error) {
	return s.randomBytes(SecretBoxNonceBytes)
}

func (s *Service) DeriveKeyFromPassword(password string, salt []byte) ([]byte, error) {
	if len(salt) != PasswordSaltBytes {
		return nil, fmt.Errorf("salt must be %d bytes", PasswordSaltBytes)
	}
	return argon2.IDKey([]byte(password), salt, Argon2OpsLimit, Argon2MemLimit/1024, 1, SecretBoxKeyBytes), nil
}

func (s *Service) EncryptBytes(plain []byte, key []byte) (SecretBoxResult, error) {
	k := key
	if k == nil {
		generated, err := s.GenerateKey()
		if err != nil {
			return SecretBoxResult{}, err
		}
		k = generated
	}
	if len(k) != SecretBoxKeyBytes {
		return SecretBoxResult{}, errors.New("key must be 32 bytes")
	}
	nonce, err := s.GenerateNonce()
	if err != nil {
		return SecretBoxResult{}, err
	}
	var keyArray [SecretBoxKeyBytes]byte
	var nonceArray [SecretBoxNonceBytes]byte
	copy(keyArray[:], k)
	copy(nonceArray[:], nonce)
	cipher := secretbox.Seal(nil, plain, &nonceArray, &keyArray)
	return SecretBoxResult{Cipher: cipher, Key: k, Nonce: nonce}, nil
}

func (s *Service) DecryptBytes(cipher []byte, nonce []byte, key []byte) ([]byte, error) {
	if len(cipher) < SecretBoxMACBytes {
		return nil, errors.New("ciphertext too short")
	}
	if len(key) != SecretBoxKeyBytes || len(nonce) != SecretBoxNonceBytes {
		return nil, errors.New("invalid key or nonce length")
	}
	var keyArray [SecretBoxKeyBytes]byte
	var nonceArray [SecretBoxNonceBytes]byte
	copy(keyArray[:], key)
	copy(nonceArray[:], nonce)
	plain, ok := secretbox.Open(nil, cipher, &nonceArray, &keyArray)
	if !ok {
		return nil, errors.New("secretbox authentication failed")
	}
	return plain, nil
}

func (s *Service) EncryptFile(plain []byte, key []byte) (FileEncryptionResult, error) {
	k := key
	if k == nil {
		generated, err := s.GenerateSecretStreamKey()
		if err != nil {
			return FileEncryptionResult{}, err
		}
		k = generated
	}
	if len(k) != SecretStreamKeyBytes {
		return FileEncryptionResult{}, errors.New("key must be 32 bytes")
	}
	header, err := s.randomBytes(SecretStreamHeaderLen)
	if err != nil {
		return FileEncryptionResult{}, err
	}
	stream, err := newPushStream(k, header)
	if err != nil {
		return FileEncryptionResult{}, err
	}
	frames := (len(plain) + SecretStreamChunkSize - 1) / SecretStreamChunkSize
	if frames == 0 {
		frames = 1
	}
	out := make([]byte, 0, SecretStreamHeaderLen+len(plain)+frames*(1+SecretBoxMACBytes))
	out = append(out, header...)
	offset := 0
	finalWritten := false
	for offset < len(plain) {
		end := offset + SecretStreamChunkSize
		if end > len(plain) {
			end = len(plain)
		}
		chunk := plain[offset:end]
		final := len(chunk) < SecretStreamChunkSize
		tag := byte(TagMessage)
		if final {
			tag = TagFinal
		}
		frame, err := stream.push(chunk, tag)
		if err != nil {
			return FileEncryptionResult{}, err
		}
		out = append(out, frame...)
		if final {
			finalWritten = true
		}
		offset = end
	}
	if !finalWritten {
		frame, err := stream.push(nil, TagFinal)
		if err != nil {
			return FileEncryptionResult{}, err
		}
		out = append(out, frame...)
	}
	return FileEncryptionResult{Key: k, Cipher: out}, nil
}

func (s *Service) DecryptFile(cipher []byte, key []byte) ([]byte, error) {
	if len(cipher) < SecretStreamHeaderLen {
		return nil, errors.New("cipher too short")
	}
	if len(key) != SecretStreamKeyBytes {
		return nil, errors.New("key must be 32 bytes")
	}
	stream, err := newPullStream(key, cipher[:SecretStreamHeaderLen])
	if err != nil {
		return nil, err
	}
	frameLen := SecretStreamChunkSize + SecretStreamABytes
	out := make([]byte, 0, len(cipher))
	offset := SecretStreamHeaderLen
	sawFinal := false
	for offset < len(cipher) {
		end := offset + frameLen
		if end > len(cipher) {
			end = len(cipher)
		}
		data, tag, err := stream.pull(cipher[offset:end])
		if err != nil {
			return nil, err
		}
		out = append(out, data...)
		if tag == TagFinal {
			sawFinal = true
		}
		offset = end
	}
	if !sawFinal {
		return nil, errors.New("secret stream did not end with a final tag")
	}
	return out, nil
}

func (s *Service) EncryptChange(plain []byte, masterKey []byte) (ChangeCipher, error) {
	rowKey, err := s.GenerateKey()
	if err != nil {
		return ChangeCipher{}, err
	}
	row, err := s.EncryptBytes(plain, rowKey)
	if err != nil {
		return ChangeCipher{}, err
	}
	wrapped, err := s.EncryptBytes(rowKey, masterKey)
	if err != nil {
		return ChangeCipher{}, err
	}
	return ChangeCipher{
		CipherText:  base64.StdEncoding.EncodeToString(row.Cipher),
		CipherNonce: base64.StdEncoding.EncodeToString(row.Nonce),
		KeyCipher:   base64.StdEncoding.EncodeToString(wrapped.Cipher),
		KeyNonce:    base64.StdEncoding.EncodeToString(wrapped.Nonce),
	}, nil
}

func (s *Service) DecryptChange(c ChangeCipher, masterKey []byte) ([]byte, error) {
	keyCipher, err := base64.StdEncoding.DecodeString(c.KeyCipher)
	if err != nil {
		return nil, err
	}
	keyNonce, err := base64.StdEncoding.DecodeString(c.KeyNonce)
	if err != nil {
		return nil, err
	}
	rowKey, err := s.DecryptBytes(keyCipher, keyNonce, masterKey)
	if err != nil {
		return nil, err
	}
	cipherText, err := base64.StdEncoding.DecodeString(c.CipherText)
	if err != nil {
		return nil, err
	}
	cipherNonce, err := base64.StdEncoding.DecodeString(c.CipherNonce)
	if err != nil {
		return nil, err
	}
	return s.DecryptBytes(cipherText, cipherNonce, rowKey)
}

func EntropyToMnemonic(entropy []byte) (string, error) {
	switch len(entropy) {
	case 16, 20, 24, 28, 32:
		return bip39.NewMnemonic(entropy)
	default:
		return "", fmt.Errorf("entropy must be 16, 20, 24, 28 or 32 bytes, was %d", len(entropy))
	}
}

func MnemonicToEntropy(mnemonic string) ([]byte, error) {
	return bip39.EntropyFromMnemonic(strings.ToLower(mnemonic))
}

func IsValidMnemonic(mnemonic string) bool {
	_, err := bip39.EntropyFromMnemonic(mnemonic)
	return err == nil
}

func SHA256Hex(input []byte) string {
	sum := sha256.Sum256(input)
	return fmt.Sprintf("%x", sum[:])
}
