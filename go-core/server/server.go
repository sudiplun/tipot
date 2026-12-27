package server

import (
	"encoding/json"
	"errors"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"sync/atomic"

	"github.com/sudiplun/tipot-core/auth"
	"github.com/sudiplun/tipot-core/crypto"
	"github.com/sudiplun/tipot-core/notes"
	"github.com/sudiplun/tipot-core/store"
	coresync "github.com/sudiplun/tipot-core/sync"
	"github.com/sudiplun/tipot-core/wire"
)

type Config struct {
	DBPath      string
	SecureDir   string
	MediaDir    string
	SupabaseURL string
	SupabaseKey string
	HTTPClient  *http.Client
}

type mediaPaths struct {
	dir string
}

func (m mediaPaths) FilePath(mimeDirectory, fileName string) string {
	return filepath.Join(m.dir, mimeDirectory, fileName)
}

func (m mediaPaths) Exists(path string) bool {
	_, err := os.Stat(path)
	return err == nil
}

type Server struct {
	DB          *store.Store
	Preferences *store.Preferences
	Gateway     *auth.Gateway
	Crypto      *crypto.Service
	Keys        *auth.KeyService
	Devices     *auth.DeviceRegistrar
	Account     *auth.AccountService
	Notes       *notes.Service
	MediaDir    string
	mu          sync.Mutex
	lastStatus  wire.SyncStatus
	nextRun     *syncRun
	syncMu      sync.Mutex
	syncPauses  atomic.Int32
	edits       atomic.Int64
	lock        *appLock
	google      googleSignIn
}

var errSyncPaused = errors.New("sync was interrupted, try again")

func New(config Config) (*Server, error) {
	db, err := store.Open(config.DBPath)
	if err != nil {
		return nil, err
	}
	mediaDir := config.MediaDir
	if mediaDir == "" {
		mediaDir = filepath.Join(filepath.Dir(config.DBPath), "ntsmedia")
	}
	db.SetMediaPaths(mediaPaths{dir: mediaDir})
	secureDir := config.SecureDir
	if secureDir == "" {
		secureDir = filepath.Join(filepath.Dir(config.DBPath), "secure")
	}
	storage := &auth.FileSecureStorage{Dir: secureDir}
	prefs := db.Preferences()
	gateway := auth.NewGateway(config.SupabaseURL, config.SupabaseKey, config.HTTPClient, storage)
	cryptoService := crypto.New()
	keys := &auth.KeyService{
		Crypto:      cryptoService,
		Storage:     storage,
		Preferences: prefs,
		API:         &auth.SupabaseKeyAPI{Client: gateway.Client},
	}
	devices := &auth.DeviceRegistrar{
		Auth:        gateway,
		API:         &auth.SupabaseDeviceAPI{Client: gateway.Client},
		Preferences: prefs,
		Store:       db,
	}
	account := &auth.AccountService{
		Auth:        gateway,
		Keys:        keys,
		Devices:     devices,
		Preferences: prefs,
		Store:       db,
		StatusAPI:   &auth.SupabaseAccountStatusAPI{Client: gateway.Client},
	}
	notesService := &notes.Service{
		DB:          db,
		Crypto:      cryptoService,
		Preferences: prefs,
		Changes:     db,
		Session: func() (notes.Session, bool) {
			userID, err := gateway.UserID()
			if err != nil || userID == "" {
				return notes.Session{}, false
			}
			deviceID, hasDevice, err := prefs.Get(wire.PrefDeviceID)
			if err != nil || !hasDevice || deviceID == "" {
				return notes.Session{}, false
			}
			masterKey, hasKey, err := keys.MasterKey(userID)
			if err != nil || !hasKey {
				return notes.Session{}, false
			}
			return notes.Session{UserID: userID, DeviceID: deviceID, MasterKey: masterKey}, true
		},
	}
	core := &Server{
		DB:          db,
		Preferences: prefs,
		Gateway:     gateway,
		Crypto:      cryptoService,
		Keys:        keys,
		Devices:     devices,
		Account:     account,
		Notes:       notesService,
		MediaDir:    mediaDir,
		lock:        newAppLock(filepath.Join(filepath.Dir(config.DBPath), "app-lock.json")),
	}
	notesService.OnChanged = func() { core.edits.Add(1) }
	return core, nil
}

func (s *Server) Close() error {
	return s.DB.Close()
}

func (s *Server) Handler() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /health", func(w http.ResponseWriter, r *http.Request) {
		writeJSON(w, http.StatusOK, map[string]any{
			"status":     "ok",
			"configured": s.Gateway.Client.Configured(),
		})
	})
	mux.HandleFunc("POST /v1/auth/signin", s.handleSignIn)
	mux.HandleFunc("POST /v1/auth/google", s.handleGoogle)
	mux.HandleFunc("POST /v1/auth/google/start", s.handleGoogleStart)
	mux.HandleFunc("GET /v1/auth/google/callback/{id}", s.handleGoogleCallback)
	mux.HandleFunc("GET /v1/auth/google/status", s.handleGoogleStatus)
	mux.HandleFunc("POST /v1/auth/google/cancel", s.handleGoogleCancel)
	mux.HandleFunc("POST /v1/auth/signup", s.handleSignUp)
	mux.HandleFunc("POST /v1/auth/verify", s.handleVerify)
	mux.HandleFunc("POST /v1/auth/resend", s.handleResend)
	mux.HandleFunc("POST /v1/auth/reset", s.handleReset)
	mux.HandleFunc("POST /v1/auth/password", s.handleUpdatePassword)
	mux.HandleFunc("POST /v1/auth/signout", s.handleSignOut)
	mux.HandleFunc("GET /v1/account/step", s.handleStep)
	mux.HandleFunc("POST /v1/account/register", s.handleRegisterDevice)
	mux.HandleFunc("POST /v1/account/keys/access", s.handleCreateAccessKey)
	mux.HandleFunc("POST /v1/account/keys/password", s.handleCreatePasswordKey)
	mux.HandleFunc("POST /v1/account/keys/password/change", s.handleChangePasswordKey)
	mux.HandleFunc("POST /v1/account/unlock/password", s.handleUnlockPassword)
	mux.HandleFunc("POST /v1/account/unlock/access-key", s.handleUnlockAccessKey)
	mux.HandleFunc("GET /v1/account/plan", s.handlePlan)
	mux.HandleFunc("GET /v1/account/email", s.handleAccountEmail)
	mux.HandleFunc("GET /v1/account/devices", s.handleDevices)
	mux.HandleFunc("POST /v1/account/devices/{id}/disable", s.handleDisableDevice)
	mux.HandleFunc("GET /v1/account/access-key", s.handleAccessKeyWords)
	mux.HandleFunc("POST /v1/sync/trigger", s.handleSyncTrigger)
	mux.HandleFunc("GET /v1/sync/status", s.handleSyncStatus)
	mux.HandleFunc("GET /v1/lock", s.handleLockStatus)
	mux.HandleFunc("PUT /v1/lock", s.handleLockSet)
	mux.HandleFunc("POST /v1/lock/check", s.handleLockCheck(false))
	mux.HandleFunc("POST /v1/lock/remove", s.handleLockCheck(true))
	mux.HandleFunc("GET /v1/preferences", s.handlePreferences)
	mux.HandleFunc("GET /v1/preferences/{key}", s.handleGetPreference)
	mux.HandleFunc("PUT /v1/preferences/{key}", s.handlePutPreference)
	mux.HandleFunc("DELETE /v1/preferences/{key}", s.handleDeletePreference)
	mux.HandleFunc("GET /v1/changes/count", s.handleChangesCount)
	mux.HandleFunc("POST /v1/media/download", s.handleMediaDownload)
	mux.HandleFunc("GET /v1/notes/categories", s.handleCategories)
	mux.HandleFunc("POST /v1/notes/categories", s.handleCreateCategory)
	mux.HandleFunc("PUT /v1/notes/categories/{id}", s.handleUpdateCategory)
	mux.HandleFunc("POST /v1/notes/categories/{id}/archive", s.handleArchiveCategory)
	mux.HandleFunc("POST /v1/notes/categories/{id}/restore", s.handleRestoreCategory)
	mux.HandleFunc("POST /v1/notes/categories/{id}/trash", s.handleTrashCategory)
	mux.HandleFunc("POST /v1/notes/categories/{id}/untrash", s.handleUntrashCategory)
	mux.HandleFunc("DELETE /v1/notes/categories/{id}", s.handleDeleteCategory)
	mux.HandleFunc("GET /v1/notes/groups", s.handleGroups)
	mux.HandleFunc("POST /v1/notes/groups", s.handleCreateGroup)
	mux.HandleFunc("PUT /v1/notes/groups/{id}", s.handleUpdateGroup)
	mux.HandleFunc("POST /v1/notes/groups/{id}/archive", s.handleArchiveGroup)
	mux.HandleFunc("POST /v1/notes/groups/{id}/restore", s.handleRestoreGroup)
	mux.HandleFunc("POST /v1/notes/groups/{id}/trash", s.handleTrashGroup)
	mux.HandleFunc("POST /v1/notes/groups/{id}/untrash", s.handleUntrashGroup)
	mux.HandleFunc("DELETE /v1/notes/groups/{id}", s.handleDeleteGroup)
	mux.HandleFunc("GET /v1/notes/items", s.handleItems)
	mux.HandleFunc("POST /v1/notes/items", s.handleCreateItem)
	mux.HandleFunc("PUT /v1/notes/items/{id}", s.handleUpdateItem)
	mux.HandleFunc("POST /v1/notes/items/{id}/star", s.handleStarItem)
	mux.HandleFunc("POST /v1/notes/items/{id}/pin", s.handlePinItem)
	mux.HandleFunc("POST /v1/notes/items/{id}/complete", s.handleCompleteItem)
	mux.HandleFunc("POST /v1/notes/items/{id}/archive", s.handleArchiveItem)
	mux.HandleFunc("POST /v1/notes/items/{id}/restore", s.handleRestoreItem)
	mux.HandleFunc("POST /v1/notes/items/{id}/trash", s.handleTrashItem)
	mux.HandleFunc("POST /v1/notes/items/{id}/untrash", s.handleUntrashItem)
	mux.HandleFunc("DELETE /v1/notes/items/{id}", s.handleDeleteItem)
	mux.HandleFunc("GET /v1/notes/search", s.handleSearchNotes)
	mux.HandleFunc("GET /v1/notes/starred", s.handleStarredNotes)
	mux.HandleFunc("GET /v1/notes/archive", s.handleArchive)
	mux.HandleFunc("GET /v1/notes/trash", s.handleTrash)
	mux.HandleFunc("GET /v1/notes/recent", s.handleRecentNotes)
	mux.HandleFunc("GET /v1/notes/dnd-category", s.handleDndCategory)
	mux.HandleFunc("GET /v1/notes/previews", s.handlePreviews)
	mux.HandleFunc("POST /v1/notes/items/{id}/type", s.handleSetItemType)
	mux.HandleFunc("POST /v1/notes/items/{id}/move", s.handleMoveItem)
	mux.HandleFunc("POST /v1/notes/media", s.handleMediaUpload)
	mux.HandleFunc("POST /v1/notes/reorder", s.handleReorder)
	mux.HandleFunc("POST /v1/backup/create", s.handleBackupCreate)
	mux.HandleFunc("POST /v1/backup/restore", s.handleBackupRestore)
	return mux
}

func writeJSON(w http.ResponseWriter, status int, value any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(value)
}

func writeError(w http.ResponseWriter, status int, err error) {
	writeJSON(w, status, map[string]string{"error": err.Error()})
}

func decodeBody(r *http.Request, target any) error {
	if r.Body == nil {
		return nil
	}
	decoder := json.NewDecoder(r.Body)
	if err := decoder.Decode(target); err != nil && !errors.Is(err, os.ErrClosed) {
		if strings.Contains(err.Error(), "EOF") {
			return nil
		}
		return err
	}
	return nil
}

type emailPasswordRequest struct {
	Email    string `json:"email"`
	Password string `json:"password"`
}

func (s *Server) handleSignIn(w http.ResponseWriter, r *http.Request) {
	var body emailPasswordRequest
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	defer s.pauseSync()()
	writeJSON(w, http.StatusOK, s.Account.SignIn(body.Email, body.Password))
}

func (s *Server) handleGoogle(w http.ResponseWriter, r *http.Request) {
	var body struct {
		IdToken string `json:"idToken"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	defer s.pauseSync()()
	writeJSON(w, http.StatusOK, s.Account.SignInWithGoogle(body.IdToken))
}

func (s *Server) handleSignUp(w http.ResponseWriter, r *http.Request) {
	var body emailPasswordRequest
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	defer s.pauseSync()()
	writeJSON(w, http.StatusOK, s.Account.SignUp(body.Email, body.Password))
}

func (s *Server) handleVerify(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Email   string          `json:"email"`
		Token   string          `json:"token"`
		Purpose auth.OtpPurpose `json:"purpose"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	defer s.pauseSync()()
	writeJSON(w, http.StatusOK, s.Account.VerifyOtp(body.Email, body.Token, body.Purpose))
}

func (s *Server) handleResend(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Email string `json:"email"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	writeJSON(w, http.StatusOK, s.Account.ResendSignUpOtp(body.Email))
}

func (s *Server) handleReset(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Email string `json:"email"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	writeJSON(w, http.StatusOK, s.Account.SendPasswordResetOtp(body.Email))
}

func (s *Server) handleUpdatePassword(w http.ResponseWriter, r *http.Request) {
	var body struct {
		NewPassword string `json:"newPassword"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	writeJSON(w, http.StatusOK, s.Account.UpdateAccountPassword(body.NewPassword))
}

func (s *Server) handleSignOut(w http.ResponseWriter, r *http.Request) {
	var body struct {
		KeepNotes bool `json:"keepNotes"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	defer s.pauseSync()()
	ok := true
	if body.KeepNotes {
		if err := s.Account.SignOutKeepingNotes(); err != nil {
			writeError(w, http.StatusInternalServerError, err)
			return
		}
	} else {
		ok = s.Account.SignOut()
	}
	s.mu.Lock()
	s.lastStatus = wire.SyncStatus{}
	s.mu.Unlock()
	if body.KeepNotes {
		writeJSON(w, http.StatusOK, map[string]bool{"ok": ok})
		return
	}
	if err := s.lock.clear(); err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]bool{"ok": ok})
}

func (s *Server) handleStep(w http.ResponseWriter, r *http.Request) {
	step, err := s.Account.Step()
	if err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	writeJSON(w, http.StatusOK, step)
}

func (s *Server) handleRegisterDevice(w http.ResponseWriter, r *http.Request) {
	var body struct {
		DeviceTitle string `json:"deviceTitle"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	outcome, err := s.Account.RegisterDevice(body.DeviceTitle)
	if err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	writeJSON(w, http.StatusOK, outcome)
}

func (s *Server) handleCreateAccessKey(w http.ResponseWriter, r *http.Request) {
	setup, err := s.Account.CreateAccessKey()
	if err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	writeJSON(w, http.StatusOK, setup)
}

func (s *Server) handleCreatePasswordKey(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Password string `json:"password"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]bool{"ok": s.Account.CreatePasswordKey(body.Password)})
}

func (s *Server) handleChangePasswordKey(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Password string `json:"password"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]bool{"ok": s.Account.ChangePasswordKey(body.Password)})
}

func (s *Server) handleUnlockPassword(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Password string          `json:"password"`
		Keys     auth.ServerKeys `json:"keys"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]bool{"ok": s.Account.UnlockWithPassword(body.Password, body.Keys)})
}

func (s *Server) handleUnlockAccessKey(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Words string          `json:"words"`
		Keys  auth.ServerKeys `json:"keys"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]bool{"ok": s.Account.UnlockWithAccessKey(body.Words, body.Keys)})
}

func (s *Server) handlePlan(w http.ResponseWriter, r *http.Request) {
	plan, err := s.Account.PlanStatus()
	if err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	writeJSON(w, http.StatusOK, plan)
}

func (s *Server) handleAccountEmail(w http.ResponseWriter, r *http.Request) {
	email, err := s.Account.SignedInEmail()
	if err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	kept, err := s.Account.KeptAccountEmail()
	if err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]string{"email": email, "keptEmail": kept})
}

func (s *Server) handleDevices(w http.ResponseWriter, r *http.Request) {
	devices, err := s.Devices.ListDevices()
	if err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	writeJSON(w, http.StatusOK, devices)
}

func (s *Server) handleDisableDevice(w http.ResponseWriter, r *http.Request) {
	if err := s.Devices.Disable(r.PathValue("id")); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}

func (s *Server) handleAccessKeyWords(w http.ResponseWriter, r *http.Request) {
	words, ok, err := s.Account.CurrentAccessKeyWords()
	if err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"words": words, "available": ok})
}

func (s *Server) session() (string, string, bool, error) {
	userID, err := s.Gateway.UserID()
	if err != nil || userID == "" {
		return "", "", false, err
	}
	deviceID, hasDevice, err := s.Preferences.Get(wire.PrefDeviceID)
	if err != nil {
		return "", "", false, err
	}
	if !hasDevice || deviceID == "" {
		created, err := s.Devices.DeviceID()
		if err != nil {
			return "", "", false, err
		}
		deviceID = created
	}
	return userID, deviceID, true, nil
}

type syncSummary struct {
	Pushed  int `json:"pushed"`
	Applied int `json:"applied"`
	Failed  int `json:"failed"`
}

type syncRun struct {
	done    chan struct{}
	summary syncSummary
	err     error
}

func (s *Server) runSyncOnce() (syncSummary, error) {
	s.mu.Lock()
	if run := s.nextRun; run != nil {
		s.mu.Unlock()
		<-run.done
		return run.summary, run.err
	}
	run := &syncRun{done: make(chan struct{})}
	s.nextRun = run
	s.mu.Unlock()

	s.syncMu.Lock()
	defer s.syncMu.Unlock()
	defer close(run.done)
	s.mu.Lock()
	s.nextRun = nil
	s.mu.Unlock()
	run.summary, run.err = s.syncCycle()
	return run.summary, run.err
}

func (s *Server) pauseSync() func() {
	s.syncPauses.Add(1)
	s.syncMu.Lock()
	return func() {
		s.syncPauses.Add(-1)
		s.syncMu.Unlock()
	}
}

func (s *Server) syncCycle() (syncSummary, error) {
	userID, deviceID, ok, err := s.session()
	if err != nil {
		return syncSummary{}, err
	}
	if !ok {
		return syncSummary{}, errors.New("not signed in")
	}
	masterKey := func() ([]byte, bool) {
		if s.syncPauses.Load() > 0 {
			return nil, false
		}
		key, ok, err := s.Keys.MasterKey(userID)
		if err != nil || !ok {
			return nil, false
		}
		return key, true
	}
	if _, ok := masterKey(); !ok {
		if s.syncPauses.Load() > 0 {
			return syncSummary{}, errSyncPaused
		}
		return syncSummary{}, errors.New("no master key")
	}
	count, _ := s.DB.CountChanges()
	s.mu.Lock()
	s.lastStatus.Running = true
	s.lastStatus.PendingChanges = count
	s.lastStatus.Error = nil
	s.mu.Unlock()

	summary := syncSummary{}
	runErr := s.syncSteps(userID, deviceID, masterKey, &summary)
	if runErr == nil && s.syncPauses.Load() > 0 {
		runErr = errSyncPaused
	}

	count, _ = s.DB.CountChanges()
	s.mu.Lock()
	defer s.mu.Unlock()
	s.lastStatus.Running = false
	s.lastStatus.PendingChanges = count
	s.lastStatus.Offline = coresync.IsNetworkFailure(runErr)
	var remoteErr *coresync.RemoteSyncError
	switch {
	case runErr == nil:
		now := wire.NowMillis()
		s.lastStatus.LastSyncedAt = &now
	case errors.Is(runErr, errSyncPaused):
	case errors.As(runErr, &remoteErr):
		reason := remoteErr.RemoteError
		s.lastStatus.Error = &reason
	case s.lastStatus.Offline:
	default:
		reason := runErr.Error()
		s.lastStatus.Error = &reason
	}
	return summary, runErr
}

func (s *Server) syncSteps(userID, deviceID string, masterKey func() ([]byte, bool), summary *syncSummary) error {
	if err := s.Notes.QueueLocalContent(); err != nil {
		return err
	}
	mapSync := &coresync.MapSyncService{
		Crypto:      s.Crypto,
		Changes:     s.DB,
		Remote:      &coresync.SupabaseRemoteSyncAPI{Client: s.Gateway.Client},
		Preferences: s.Preferences,
		Store:       s.DB,
		UserID:      userID,
		DeviceID:    deviceID,
		MasterKey:   masterKey,
	}
	for {
		push, err := mapSync.Push()
		if err != nil {
			return err
		}
		summary.Pushed += push.Pushed
		if !push.HasMore {
			break
		}
	}
	fetch, err := mapSync.Fetch()
	if err != nil {
		return err
	}
	summary.Applied = fetch.Applied
	summary.Failed = fetch.Failed
	files := &coresync.FileService{
		Crypto:    s.Crypto,
		Changes:   s.DB,
		Local:     s.DB,
		Remote:    &coresync.SupabaseFileAPI{Client: s.Gateway.Client},
		Files:     coresync.OSFileSystem{},
		MasterKey: masterKey,
	}
	thumbnails := &coresync.ThumbnailService{
		Crypto:    s.Crypto,
		Changes:   s.DB,
		Local:     s.DB,
		Remote:    &coresync.SupabaseThumbnailAPI{Client: s.Gateway.Client},
		MasterKey: masterKey,
	}
	if _, err := files.Delete(); err != nil {
		return err
	}
	if _, err := thumbnails.Delete(); err != nil {
		return err
	}
	if _, err := thumbnails.Push(); err != nil {
		return err
	}
	if _, err := thumbnails.Fetch(); err != nil {
		return err
	}
	if _, err := files.Push(); err != nil {
		return err
	}
	_, err = files.Fetch()
	return err
}

func (s *Server) handleSyncTrigger(w http.ResponseWriter, r *http.Request) {
	summary, err := s.runSyncOnce()
	if err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	s.mu.Lock()
	status := s.lastStatus
	s.mu.Unlock()
	writeJSON(w, http.StatusOK, map[string]any{"summary": summary, "status": status})
}

func (s *Server) handleSyncStatus(w http.ResponseWriter, r *http.Request) {
	s.mu.Lock()
	status := s.lastStatus
	s.mu.Unlock()
	if count, err := s.DB.CountChanges(); err == nil {
		status.PendingChanges = count
	}
	writeJSON(w, http.StatusOK, status)
}

func (s *Server) handlePreferences(w http.ResponseWriter, r *http.Request) {
	values, err := s.DB.AllPreferences()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	writeJSON(w, http.StatusOK, values)
}

func (s *Server) handleGetPreference(w http.ResponseWriter, r *http.Request) {
	value, ok, err := s.Preferences.Get(r.PathValue("key"))
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	if !ok {
		writeError(w, http.StatusNotFound, errors.New("preference not found"))
		return
	}
	writeJSON(w, http.StatusOK, map[string]string{"key": r.PathValue("key"), "value": value})
}

func (s *Server) handlePutPreference(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Value string `json:"value"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	if err := s.Preferences.Put(r.PathValue("key"), body.Value); err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}

func (s *Server) handleDeletePreference(w http.ResponseWriter, r *http.Request) {
	if err := s.Preferences.Delete(r.PathValue("key")); err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}

func (s *Server) handleChangesCount(w http.ResponseWriter, r *http.Request) {
	count, err := s.DB.CountChanges()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]int{"count": count})
}

func (s *Server) handleMediaDownload(w http.ResponseWriter, r *http.Request) {
	var body struct {
		UserID   string `json:"userId"`
		ItemID   string `json:"itemId"`
		FileName string `json:"fileName"`
		FilePath string `json:"filePath"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	userID := body.UserID
	if userID == "" {
		userID, _ = s.Gateway.UserID()
	}
	if userID == "" {
		writeError(w, http.StatusBadRequest, errors.New("not signed in"))
		return
	}
	files := &coresync.FileService{
		Crypto:  s.Crypto,
		Changes: s.DB,
		Local:   s.DB,
		Remote:  &coresync.SupabaseFileAPI{Client: s.Gateway.Client},
		Files:   coresync.OSFileSystem{},
		MasterKey: func() ([]byte, bool) {
			key, ok, err := s.Keys.MasterKey(userID)
			if err != nil || !ok {
				return nil, false
			}
			return key, true
		},
	}
	ok := files.DownloadOnDemand(userID, body.ItemID, body.FileName, body.FilePath)
	writeJSON(w, http.StatusOK, map[string]bool{"ok": ok})
}
