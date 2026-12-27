package server

import (
	"crypto/rand"
	"crypto/subtle"
	"encoding/json"
	"errors"
	"net/http"
	"os"
	"path/filepath"
	"sync"
	"time"

	"golang.org/x/crypto/argon2"
)

const (
	lockPinDigits = 6
	lockFreeTries = 5
	lockWait      = 30 * time.Second
	lockSaltBytes = 16
	lockHashBytes = 32
	lockPasses    = 3
	lockMemoryKiB = 64 * 1024
)

type appLock struct {
	mu           sync.Mutex
	path         string
	now          func() time.Time
	failures     int
	blockedUntil time.Time
}

type lockSecret struct {
	Salt []byte `json:"salt"`
	Hash []byte `json:"hash"`
}

type lockAnswer struct {
	OK          bool `json:"ok"`
	WaitSeconds int  `json:"waitSeconds"`
}

func newAppLock(path string) *appLock {
	return &appLock{path: path, now: time.Now}
}

func hashPin(pin string, salt []byte) []byte {
	return argon2.IDKey([]byte(pin), salt, lockPasses, lockMemoryKiB, 1, lockHashBytes)
}

func validPin(pin string) bool {
	if len(pin) != lockPinDigits {
		return false
	}
	for _, digit := range pin {
		if digit < '0' || digit > '9' {
			return false
		}
	}
	return true
}

func (l *appLock) enabled() (bool, error) {
	_, err := os.Stat(l.path)
	if errors.Is(err, os.ErrNotExist) {
		return false, nil
	}
	return err == nil, err
}

func (l *appLock) set(pin string) error {
	l.mu.Lock()
	defer l.mu.Unlock()
	if !validPin(pin) {
		return errors.New("the PIN needs 6 digits")
	}
	if on, err := l.enabled(); err != nil {
		return err
	} else if on {
		return errors.New("app lock is already on")
	}
	salt := make([]byte, lockSaltBytes)
	if _, err := rand.Read(salt); err != nil {
		return err
	}
	data, err := json.Marshal(lockSecret{Salt: salt, Hash: hashPin(pin, salt)})
	if err != nil {
		return err
	}
	if err := os.MkdirAll(filepath.Dir(l.path), 0o700); err != nil {
		return err
	}
	temp := l.path + ".tmp"
	if err := os.WriteFile(temp, data, 0o600); err != nil {
		return err
	}
	l.failures = 0
	l.blockedUntil = time.Time{}
	return os.Rename(temp, l.path)
}

func (l *appLock) check(pin string, remove bool) (lockAnswer, error) {
	l.mu.Lock()
	defer l.mu.Unlock()
	data, err := os.ReadFile(l.path)
	if errors.Is(err, os.ErrNotExist) {
		return lockAnswer{OK: true}, nil
	}
	if err != nil {
		return lockAnswer{}, err
	}
	var secret lockSecret
	if err := json.Unmarshal(data, &secret); err != nil || len(secret.Hash) != lockHashBytes {
		return lockAnswer{}, errors.New("the app lock file is damaged")
	}
	if wait := l.blockedUntil.Sub(l.now()); wait > 0 {
		return lockAnswer{WaitSeconds: int((wait + time.Second - 1) / time.Second)}, nil
	}
	if !validPin(pin) || subtle.ConstantTimeCompare(hashPin(pin, secret.Salt), secret.Hash) != 1 {
		l.failures++
		if l.failures < lockFreeTries {
			return lockAnswer{}, nil
		}
		l.blockedUntil = l.now().Add(lockWait)
		return lockAnswer{WaitSeconds: int(lockWait / time.Second)}, nil
	}
	l.failures = 0
	if remove {
		if err := os.Remove(l.path); err != nil {
			return lockAnswer{}, err
		}
	}
	return lockAnswer{OK: true}, nil
}

func (l *appLock) clear() error {
	l.mu.Lock()
	defer l.mu.Unlock()
	l.failures = 0
	l.blockedUntil = time.Time{}
	if err := os.Remove(l.path); err != nil && !errors.Is(err, os.ErrNotExist) {
		return err
	}
	return nil
}

func (s *Server) handleLockStatus(w http.ResponseWriter, r *http.Request) {
	enabled, err := s.lock.enabled()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]bool{"enabled": enabled})
}

func (s *Server) handleLockSet(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Pin string `json:"pin"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	if err := s.lock.set(body.Pin); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}

func (s *Server) handleLockCheck(remove bool) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		var body struct {
			Pin string `json:"pin"`
		}
		if err := decodeBody(r, &body); err != nil {
			writeError(w, http.StatusBadRequest, err)
			return
		}
		answer, err := s.lock.check(body.Pin, remove)
		if err != nil {
			writeError(w, http.StatusInternalServerError, err)
			return
		}
		writeJSON(w, http.StatusOK, answer)
	}
}
