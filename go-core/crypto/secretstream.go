package crypto

import (
	"crypto/subtle"
	"encoding/binary"
	"errors"

	"golang.org/x/crypto/chacha20"
	"golang.org/x/crypto/poly1305"
)

type streamState struct {
	k      [32]byte
	nonce  [12]byte
	rekey  bool
	broken error
}

func newStreamState(key, header []byte) (*streamState, error) {
	if len(key) != 32 || len(header) != SecretStreamHeaderLen {
		return nil, errors.New("invalid key or header length")
	}
	subkey, err := chacha20.HChaCha20(key, header[:16])
	if err != nil {
		return nil, err
	}
	st := &streamState{}
	copy(st.k[:], subkey)
	st.resetCounter()
	copy(st.nonce[4:12], header[16:24])
	return st, nil
}

type pushStream struct {
	st *streamState
}

type pullStream struct {
	st *streamState
}

func newPushStream(key, header []byte) (*pushStream, error) {
	st, err := newStreamState(key, header)
	if err != nil {
		return nil, err
	}
	return &pushStream{st: st}, nil
}

func newPullStream(key, header []byte) (*pullStream, error) {
	st, err := newStreamState(key, header)
	if err != nil {
		return nil, err
	}
	return &pullStream{st: st}, nil
}

func (st *streamState) resetCounter() {
	st.nonce[0] = 1
	st.nonce[1] = 0
	st.nonce[2] = 0
	st.nonce[3] = 0
}

func (st *streamState) incrementCounter() {
	counter := binary.LittleEndian.Uint32(st.nonce[0:4])
	counter++
	binary.LittleEndian.PutUint32(st.nonce[0:4], counter)
}

func (st *streamState) rekeyState() error {
	data := make([]byte, 40)
	copy(data[:32], st.k[:])
	copy(data[32:], st.nonce[4:12])
	cipher, err := chacha20.NewUnauthenticatedCipher(st.k[:], st.nonce[:])
	if err != nil {
		return err
	}
	cipher.XORKeyStream(data, data)
	copy(st.k[:], data[:32])
	copy(st.nonce[4:12], data[32:40])
	st.resetCounter()
	return nil
}

func (st *streamState) updateAfterFrame(tag byte, mac []byte) error {
	for i := 0; i < 8; i++ {
		st.nonce[4+i] ^= mac[i]
	}
	st.incrementCounter()
	if tag&2 != 0 || (st.nonce[0] == 0 && st.nonce[1] == 0 && st.nonce[2] == 0 && st.nonce[3] == 0) {
		return st.rekeyState()
	}
	return nil
}

func (st *streamState) xorKeyStream(nonce []byte, counter uint32, dst, src []byte) error {
	cipher, err := chacha20.NewUnauthenticatedCipher(st.k[:], nonce)
	if err != nil {
		return err
	}
	cipher.SetCounter(counter)
	cipher.XORKeyStream(dst, src)
	return nil
}

func (st *streamState) polyKey() ([32]byte, error) {
	var key [32]byte
	var stream [64]byte
	if err := st.xorKeyStream(st.nonce[:], 0, stream[:], stream[:]); err != nil {
		return key, err
	}
	copy(key[:], stream[:32])
	return key, nil
}

func (st *streamState) tagMask() ([64]byte, error) {
	var mask [64]byte
	err := st.xorKeyStream(st.nonce[:], 1, mask[:], mask[:])
	return mask, err
}

func encryptFrame(st *streamState, message []byte, tag byte) ([]byte, error) {
	polyKey, err := st.polyKey()
	if err != nil {
		return nil, err
	}
	tagMask, err := st.tagMask()
	if err != nil {
		return nil, err
	}
	var tagBlock [64]byte
	tagBlock[0] = tag
	for i := range tagBlock {
		tagBlock[i] ^= tagMask[i]
	}
	out := make([]byte, 1+len(message)+SecretBoxMACBytes)
	ciphertext := out[1 : 1+len(message)]
	if err := st.xorKeyStream(st.nonce[:], 2, ciphertext, message); err != nil {
		return nil, err
	}
	padLen := len(message) & 0xf
	macInput := make([]byte, 0, 64+len(ciphertext)+padLen+16)
	macInput = append(macInput, tagBlock[:]...)
	macInput = append(macInput, ciphertext...)
	var padding [15]byte
	macInput = append(macInput, padding[:padLen]...)
	var lengths [16]byte
	binary.LittleEndian.PutUint64(lengths[0:8], 0)
	binary.LittleEndian.PutUint64(lengths[8:16], uint64(64+len(message)))
	macInput = append(macInput, lengths[:]...)
	var mac [16]byte
	poly1305.Sum(&mac, macInput, &polyKey)
	out[0] = tagBlock[0]
	copy(out[1+len(message):], mac[:])
	if err := st.updateAfterFrame(tag, mac[:]); err != nil {
		return nil, err
	}
	return out, nil
}

func decryptFrame(st *streamState, frame []byte) ([]byte, byte, error) {
	if len(frame) < SecretStreamABytes {
		return nil, 0, errors.New("chunk too short")
	}
	messageLen := len(frame) - SecretStreamABytes
	storedMAC := frame[len(frame)-16:]
	ciphertext := frame[1 : 1+messageLen]
	polyKey, err := st.polyKey()
	if err != nil {
		return nil, 0, err
	}
	tagMask, err := st.tagMask()
	if err != nil {
		return nil, 0, err
	}
	tag := frame[0] ^ tagMask[0]
	var encryptedTagBlock [64]byte
	copy(encryptedTagBlock[:], tagMask[:])
	encryptedTagBlock[0] = frame[0]
	padLen := messageLen & 0xf
	macInput := make([]byte, 0, 64+len(ciphertext)+padLen+16)
	macInput = append(macInput, encryptedTagBlock[:]...)
	macInput = append(macInput, ciphertext...)
	var padding [15]byte
	macInput = append(macInput, padding[:padLen]...)
	var lengths [16]byte
	binary.LittleEndian.PutUint64(lengths[0:8], 0)
	binary.LittleEndian.PutUint64(lengths[8:16], uint64(64+messageLen))
	macInput = append(macInput, lengths[:]...)
	var mac [16]byte
	poly1305.Sum(&mac, macInput, &polyKey)
	if subtle.ConstantTimeCompare(mac[:], storedMAC) != 1 {
		return nil, 0, errors.New("secretstream authentication failed")
	}
	plain := make([]byte, messageLen)
	if err := st.xorKeyStream(st.nonce[:], 2, plain, ciphertext); err != nil {
		return nil, 0, err
	}
	if err := st.updateAfterFrame(tag, mac[:]); err != nil {
		return nil, 0, err
	}
	return plain, tag, nil
}

func (p *pushStream) push(message []byte, tag byte) ([]byte, error) {
	return encryptFrame(p.st, message, tag)
}

func (p *pullStream) pull(frame []byte) ([]byte, byte, error) {
	return decryptFrame(p.st, frame)
}
