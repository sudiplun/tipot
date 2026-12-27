package auth

import (
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"net/http"
	"net/url"
	"strings"
	"sync"
	"time"

	"github.com/sudiplun/tipot-core/crypto"
	"github.com/sudiplun/tipot-core/supabase"
	"github.com/sudiplun/tipot-core/wire"
)

type ServerKeys struct {
	ID     string  `json:"id"`
	Cipher string  `json:"cipher"`
	Nonce  string  `json:"nonce"`
	Salt   *string `json:"salt,omitempty"`
}

type RegisteredDevice struct {
	ID     string `json:"id"`
	Title  string `json:"title"`
	LastAt int64  `json:"last_at"`
	Status int    `json:"status"`
}

type PlanStatus struct {
	UsedStorageBytes  int64   `json:"usedStorageBytes"`
	TotalStorageBytes int64   `json:"totalStorageBytes"`
	ExpiresAt         *int64  `json:"expiresAt"`
	HasPlan           bool    `json:"hasPlan"`
	PlanExpired       bool    `json:"planExpired"`
	KeyType           *string `json:"keyType"`
}

type OtpPurpose string

const (
	OtpSignUp        OtpPurpose = "SIGN_UP"
	OtpPasswordReset OtpPurpose = "PASSWORD_RESET"
)

type KeyType string

const (
	KeyTypePassword  KeyType = "password"
	KeyTypeAccessKey KeyType = "key"
)

func KeyTypeFromWire(value string) *KeyType {
	switch KeyType(value) {
	case KeyTypePassword:
		v := KeyTypePassword
		return &v
	case KeyTypeAccessKey:
		v := KeyTypeAccessKey
		return &v
	}
	return nil
}

type AuthOutcome struct {
	Kind   string `json:"kind"`
	Reason string `json:"reason,omitempty"`
}

var (
	AuthSuccess              = AuthOutcome{Kind: "success"}
	AuthEmailInUse           = AuthOutcome{Kind: "email_in_use"}
	AuthWeakPassword         = AuthOutcome{Kind: "weak_password"}
	AuthInvalidCredentials   = AuthOutcome{Kind: "invalid_credentials"}
	AuthTooManyAttempts      = AuthOutcome{Kind: "too_many_attempts"}
	AuthConfirmationRequired = AuthOutcome{Kind: "confirmation_required"}
)

func AuthFailed(reason string) AuthOutcome {
	return AuthOutcome{Kind: "failed", Reason: reason}
}

type RegisterOutcome struct {
	Kind   string `json:"kind"`
	Reason string `json:"reason,omitempty"`
}

var (
	RegisterSuccess             = RegisterOutcome{Kind: "success"}
	RegisterDeviceLimitExceeded = RegisterOutcome{Kind: "device_limit_exceeded"}
)

func RegisterFailed(reason string) RegisterOutcome {
	return RegisterOutcome{Kind: "failed", Reason: reason}
}

type AccessKeySetup struct {
	Words string `json:"words"`
}

type OnboardingStep struct {
	Kind string      `json:"kind"`
	Keys *ServerKeys `json:"keys,omitempty"`
}

type PasswordCheck struct {
	LongEnough   bool `json:"longEnough"`
	HasUppercase bool `json:"hasUppercase"`
	HasLowercase bool `json:"hasLowercase"`
	HasDigit     bool `json:"hasDigit"`
	HasSpecial   bool `json:"hasSpecial"`
	HasSequence  bool `json:"hasSequence"`
}

func (c PasswordCheck) SatisfiesRules() bool {
	return c.LongEnough && c.HasUppercase && c.HasLowercase && c.HasDigit && c.HasSpecial
}

func CheckPassword(password string) PasswordCheck {
	withoutSpaces := strings.ReplaceAll(password, " ", "")
	check := PasswordCheck{LongEnough: len([]rune(withoutSpaces)) >= 10}
	for _, r := range password {
		switch {
		case r >= 'A' && r <= 'Z':
			check.HasUppercase = true
		case r >= 'a' && r <= 'z':
			check.HasLowercase = true
		case r >= '0' && r <= '9':
			check.HasDigit = true
		}
		if strings.ContainsRune("!@#$%^&*(),.?\":{}|<>", r) {
			check.HasSpecial = true
		}
	}
	check.HasSequence = hasSequence(password)
	return check
}

func IsAcceptablePassword(password string, examples []string) bool {
	check := CheckPassword(password)
	if !check.SatisfiesRules() || check.HasSequence {
		return false
	}
	for _, example := range examples {
		if example == password {
			return false
		}
	}
	return true
}

func hasSequence(input string) bool {
	runes := []rune(input)
	for i := 0; i+2 < len(runes); i++ {
		a, b, c := runes[i], runes[i+1], runes[i+2]
		if isDigit(a) && isDigit(b) && isDigit(c) {
			step := b - a
			if (step == 1 || step == -1) && c-b == step {
				return true
			}
		}
		if isLetter(a) && isLetter(b) && isLetter(c) {
			first := toLower(a)
			second := toLower(b)
			third := toLower(c)
			step := second - first
			if (step == 1 || step == -1) && third-second == step {
				return true
			}
		}
	}
	return false
}

func isDigit(r rune) bool {
	return r >= '0' && r <= '9'
}

func isLetter(r rune) bool {
	return (r >= 'a' && r <= 'z') || (r >= 'A' && r <= 'Z')
}

func toLower(r rune) rune {
	if r >= 'A' && r <= 'Z' {
		return r + ('a' - 'A')
	}
	return r
}

type SecureStorage interface {
	Read(key string) (string, bool, error)
	Write(key, value string) error
	Delete(key string) error
}

type Session struct {
	AccessToken  string `json:"access_token"`
	RefreshToken string `json:"refresh_token"`
	TokenType    string `json:"token_type"`
	ExpiresAt    int64  `json:"expires_at"`
	UserID       string `json:"user_id"`
	Email        string `json:"email"`
}

const sessionStorageKey = "supabase_session"

var ErrSessionExpired = errors.New("Your session has expired. Sign in again to keep syncing.")

type Gateway struct {
	Client    *supabase.Client
	Storage   SecureStorage
	Now       func() time.Time
	Session   *Session
	mu        sync.Mutex
	refreshMu sync.Mutex
}

func NewGateway(baseURL, anonKey string, httpClient *http.Client, storage SecureStorage) *Gateway {
	gateway := &Gateway{Storage: storage, Now: time.Now}
	gateway.Client = supabase.New(baseURL, anonKey, httpClient, gateway.accessToken)
	return gateway
}

func (g *Gateway) now() time.Time {
	if g.Now == nil {
		return time.Now()
	}
	return g.Now()
}

func (g *Gateway) loadSession() (*Session, error) {
	g.mu.Lock()
	defer g.mu.Unlock()
	if g.Session != nil {
		return g.Session, nil
	}
	if g.Storage == nil {
		return nil, nil
	}
	stored, ok, err := g.Storage.Read(sessionStorageKey)
	if err != nil || !ok || stored == "" {
		return nil, err
	}
	var session Session
	if err := json.Unmarshal([]byte(stored), &session); err != nil {
		return nil, nil
	}
	g.Session = &session
	return &session, nil
}

func (g *Gateway) saveSession(session *Session) error {
	g.mu.Lock()
	defer g.mu.Unlock()
	return g.saveSessionLocked(session)
}

func (g *Gateway) replaceSession(previous, next *Session) error {
	g.mu.Lock()
	defer g.mu.Unlock()
	if g.Session != previous {
		return nil
	}
	return g.saveSessionLocked(next)
}

func (g *Gateway) saveSessionLocked(session *Session) error {
	g.Session = session
	if g.Storage == nil {
		return nil
	}
	encoded, err := json.Marshal(session)
	if err != nil {
		return err
	}
	return g.Storage.Write(sessionStorageKey, string(encoded))
}

func (g *Gateway) Ready() error {
	_, err := g.loadSession()
	return err
}

func (g *Gateway) UserID() (string, error) {
	session, err := g.loadSession()
	if err != nil || session == nil {
		return "", err
	}
	return session.UserID, nil
}

func (g *Gateway) Email() (string, error) {
	session, err := g.loadSession()
	if err != nil || session == nil {
		return "", err
	}
	return session.Email, nil
}

func (g *Gateway) SignedIn() (bool, error) {
	session, err := g.loadSession()
	if err != nil || session == nil {
		return false, err
	}
	return !session.expired(), nil
}

func (s *Session) expired() bool {
	return s.AccessToken == "" && s.RefreshToken == ""
}

func (g *Gateway) accessToken() (string, error) {
	g.refreshMu.Lock()
	defer g.refreshMu.Unlock()
	session, err := g.loadSession()
	if err != nil || session == nil {
		return "", err
	}
	if session.expired() {
		return "", ErrSessionExpired
	}
	if session.AccessToken != "" && (session.ExpiresAt == 0 || session.ExpiresAt > g.now().Unix()+30) {
		return session.AccessToken, nil
	}
	if session.RefreshToken == "" {
		return session.AccessToken, nil
	}
	refreshed, err := g.refresh(session.RefreshToken)
	if err != nil {
		if !sessionRejected(err) {
			return "", err
		}
		expired := &Session{UserID: session.UserID, Email: session.Email}
		if err := g.replaceSession(session, expired); err != nil {
			return "", err
		}
		return "", ErrSessionExpired
	}
	if err := g.replaceSession(session, refreshed); err != nil {
		return "", err
	}
	return refreshed.AccessToken, nil
}

func sessionRejected(err error) bool {
	var remote *authError
	if !errors.As(err, &remote) || remote.Status < 400 || remote.Status > 499 {
		return false
	}
	body := strings.ToLower(remote.Body)
	for _, needle := range []string{
		"refresh token", "refresh_token", "session_not_found", "session_expired", "user_not_found", "user_banned",
	} {
		if strings.Contains(body, needle) {
			return true
		}
	}
	return false
}

type authSessionResponse struct {
	AccessToken  string `json:"access_token"`
	RefreshToken string `json:"refresh_token"`
	TokenType    string `json:"token_type"`
	ExpiresIn    int64  `json:"expires_in"`
	ExpiresAt    int64  `json:"expires_at"`
	User         struct {
		ID    string `json:"id"`
		Email string `json:"email"`
	} `json:"user"`
}

func (g *Gateway) sessionFromResponse(status int, body []byte) (*Session, error) {
	if status < 200 || status > 299 {
		return nil, &authError{Message: remoteMessage(body, status), Status: status, Body: string(body)}
	}
	var decoded authSessionResponse
	if err := json.Unmarshal(body, &decoded); err != nil {
		return nil, err
	}
	expiresAt := decoded.ExpiresAt
	if decoded.ExpiresIn > 0 {
		expiresAt = g.now().Unix() + decoded.ExpiresIn
	}
	return &Session{
		AccessToken:  decoded.AccessToken,
		RefreshToken: decoded.RefreshToken,
		TokenType:    decoded.TokenType,
		ExpiresAt:    expiresAt,
		UserID:       decoded.User.ID,
		Email:        decoded.User.Email,
	}, nil
}

type authError struct {
	Message string
	Status  int
	Body    string
}

func (e *authError) Error() string {
	return e.Message
}

func remoteMessage(body []byte, status int) string {
	var payload map[string]any
	if err := json.Unmarshal(body, &payload); err == nil {
		for _, key := range []string{"message", "msg", "error_description", "error"} {
			if value, ok := payload[key].(string); ok && value != "" {
				return value
			}
		}
	}
	text := strings.TrimSpace(string(body))
	if text == "" {
		return http.StatusText(status)
	}
	return text
}

func mapAuthError(err error, creatingAccount bool) AuthOutcome {
	message := strings.ToLower(err.Error())
	switch {
	case strings.Contains(message, "already registered") || strings.Contains(message, "user_already_exists"):
		return AuthEmailInUse
	case strings.Contains(message, "weak_password") || strings.Contains(message, "password should be"):
		return AuthWeakPassword
	case strings.Contains(message, "invalid login credentials"):
		return AuthInvalidCredentials
	case strings.Contains(message, "rate limit") || strings.Contains(message, "too many requests"):
		return AuthTooManyAttempts
	default:
		reason := err.Error()
		if reason == "" {
			if creatingAccount {
				return AuthFailed("sign up failed")
			}
			return AuthFailed("sign in failed")
		}
		return AuthFailed(reason)
	}
}

func (g *Gateway) request(method, path string, body any, token string) (int, []byte, error) {
	headers := map[string]string{}
	if token != "" {
		headers["Authorization"] = "Bearer " + token
	}
	client := *g.Client
	client.Token = nil
	return client.DoJSON(method, path, body, headers)
}

func (g *Gateway) SignIn(email, password string) AuthOutcome {
	status, body, err := g.request(http.MethodPost, "/auth/v1/token?grant_type=password", map[string]string{
		"email":    email,
		"password": password,
	}, "")
	if err != nil {
		return mapAuthError(err, false)
	}
	session, err := g.sessionFromResponse(status, body)
	if err != nil {
		return mapAuthError(err, false)
	}
	if session.UserID == "" {
		return AuthFailed("no session")
	}
	if err := g.saveSession(session); err != nil {
		return AuthFailed(err.Error())
	}
	return AuthSuccess
}

func (g *Gateway) SignUp(email, password string) AuthOutcome {
	status, body, err := g.request(http.MethodPost, "/auth/v1/signup", map[string]string{
		"email":    email,
		"password": password,
	}, "")
	if err != nil {
		return mapAuthError(err, true)
	}
	if status < 200 || status > 299 {
		return mapAuthError(&authError{Message: remoteMessage(body, status)}, true)
	}
	session, err := g.sessionFromResponse(status, body)
	if err != nil || session.UserID == "" || session.AccessToken == "" {
		if emailAlreadyRegistered(body) {
			return AuthEmailInUse
		}
		return AuthConfirmationRequired
	}
	if err := g.saveSession(session); err != nil {
		return AuthFailed(err.Error())
	}
	return AuthSuccess
}

func emailAlreadyRegistered(body []byte) bool {
	var user struct {
		Identities *[]json.RawMessage `json:"identities"`
	}
	if err := json.Unmarshal(body, &user); err != nil {
		return false
	}
	return user.Identities != nil && len(*user.Identities) == 0
}

func (g *Gateway) SignInWithIdToken(provider, idToken string) AuthOutcome {
	return g.signInWithToken("id_token", map[string]string{
		"provider": provider,
		"id_token": idToken,
	})
}

func (g *Gateway) SignInWithCode(code, verifier string) AuthOutcome {
	return g.signInWithToken("pkce", map[string]string{
		"auth_code":     code,
		"code_verifier": verifier,
	})
}

func (g *Gateway) GoogleSignInURL(redirectTo, verifier string) (string, error) {
	challenge := sha256.Sum256([]byte(verifier))
	query := url.Values{
		"provider":              {"google"},
		"redirect_to":           {redirectTo},
		"code_challenge":        {base64.RawURLEncoding.EncodeToString(challenge[:])},
		"code_challenge_method": {"s256"},
	}
	address, status, body, err := g.Client.Redirect("/auth/v1/authorize?" + query.Encode())
	if err != nil {
		return "", err
	}
	if status < 300 || status > 399 || address == "" {
		return "", errors.New("Google sign-in is not set up on the server: " + remoteMessage(body, status))
	}
	return address, nil
}

func (g *Gateway) signInWithToken(grant string, fields map[string]string) AuthOutcome {
	status, body, err := g.request(http.MethodPost, "/auth/v1/token?grant_type="+grant, fields, "")
	if err != nil {
		return mapAuthError(err, false)
	}
	session, err := g.sessionFromResponse(status, body)
	if err != nil {
		return mapAuthError(err, false)
	}
	if session.UserID == "" {
		return AuthFailed("no session")
	}
	if err := g.saveSession(session); err != nil {
		return AuthFailed(err.Error())
	}
	return AuthSuccess
}

func (g *Gateway) VerifyOtp(email, token string, purpose OtpPurpose) AuthOutcome {
	otpType := "signup"
	if purpose == OtpPasswordReset {
		otpType = "recovery"
	}
	status, body, err := g.request(http.MethodPost, "/auth/v1/verify", map[string]string{
		"type":  otpType,
		"email": email,
		"token": token,
	}, "")
	if err != nil {
		return mapAuthError(err, false)
	}
	session, err := g.sessionFromResponse(status, body)
	if err != nil {
		return mapAuthError(err, false)
	}
	if session.UserID == "" {
		return AuthFailed("no session")
	}
	if err := g.saveSession(session); err != nil {
		return AuthFailed(err.Error())
	}
	return AuthSuccess
}

func (g *Gateway) ResendSignUpOtp(email string) AuthOutcome {
	status, body, err := g.request(http.MethodPost, "/auth/v1/resend", map[string]string{
		"type":  "signup",
		"email": email,
	}, "")
	if err != nil {
		return mapAuthError(err, true)
	}
	if status < 200 || status > 299 {
		return mapAuthError(&authError{Message: remoteMessage(body, status)}, true)
	}
	return AuthSuccess
}

func (g *Gateway) SendPasswordResetOtp(email string) AuthOutcome {
	status, body, err := g.request(http.MethodPost, "/auth/v1/recover", map[string]string{"email": email}, "")
	if err != nil {
		return mapAuthError(err, false)
	}
	if status < 200 || status > 299 {
		return mapAuthError(&authError{Message: remoteMessage(body, status)}, false)
	}
	return AuthSuccess
}

func (g *Gateway) UpdatePassword(newPassword string) AuthOutcome {
	token, err := g.accessToken()
	if err != nil {
		return mapAuthError(err, false)
	}
	status, body, err := g.request(http.MethodPut, "/auth/v1/user", map[string]string{"password": newPassword}, token)
	if err != nil {
		return mapAuthError(err, false)
	}
	if status < 200 || status > 299 {
		return mapAuthError(&authError{Message: remoteMessage(body, status)}, false)
	}
	return AuthSuccess
}

func (g *Gateway) SignOut() error {
	token, _ := g.accessToken()
	if token != "" {
		_, _, _ = g.request(http.MethodPost, "/auth/v1/logout", nil, token)
	}
	g.mu.Lock()
	defer g.mu.Unlock()
	g.Session = nil
	if g.Storage != nil {
		return g.Storage.Delete(sessionStorageKey)
	}
	return nil
}

func (g *Gateway) refresh(refreshToken string) (*Session, error) {
	status, body, err := g.request(http.MethodPost, "/auth/v1/token?grant_type=refresh_token", map[string]string{
		"refresh_token": refreshToken,
	}, "")
	if err != nil {
		return nil, err
	}
	return g.sessionFromResponse(status, body)
}

type KeyAPI interface {
	Fetch(userID string) (*ServerKeys, error)
	Upsert(keys ServerKeys) error
}

type SupabaseKeyAPI struct {
	Client *supabase.Client
}

func (a *SupabaseKeyAPI) Fetch(userID string) (*ServerKeys, error) {
	data, err := a.Client.Select("keys", "id=eq."+url.QueryEscape(userID))
	if err != nil {
		return nil, err
	}
	var rows []ServerKeys
	if err := json.Unmarshal(data, &rows); err != nil {
		return nil, err
	}
	if len(rows) == 0 {
		return nil, nil
	}
	return &rows[0], nil
}

func (a *SupabaseKeyAPI) Upsert(keys ServerKeys) error {
	return a.Client.Upsert("keys", keys, "")
}

type KeyService struct {
	Crypto      *crypto.Service
	Storage     SecureStorage
	Preferences Preferences
	API         KeyAPI
}

type Preferences interface {
	Get(key string) (string, bool, error)
	Put(key, value string) error
	Delete(key string) error
}

func MasterKeyKey(userID string) string {
	return userID + "_mk"
}

func AccessKeyKey(userID string) string {
	return userID + "_ak"
}

func KeyTypeKey(userID string) string {
	return userID + "_kt"
}

func (k *KeyService) Fetch(userID string) (*ServerKeys, error) {
	return k.API.Fetch(userID)
}

func (k *KeyService) store(userID string, masterKey, accessKey []byte, keyType KeyType) error {
	if err := k.Storage.Write(MasterKeyKey(userID), encodeBase64(masterKey)); err != nil {
		return err
	}
	if err := k.Storage.Write(AccessKeyKey(userID), encodeBase64(accessKey)); err != nil {
		return err
	}
	if err := k.Storage.Write(KeyTypeKey(userID), string(keyType)); err != nil {
		return err
	}
	if k.Preferences != nil {
		return k.Preferences.Put(wire.PrefHasEncryptionKeys, "yes")
	}
	return nil
}

func (k *KeyService) CreateAccessKey(userID string) (AccessKeySetup, error) {
	masterKey, err := k.Crypto.GenerateKey()
	if err != nil {
		return AccessKeySetup{}, err
	}
	accessKey, err := k.Crypto.GenerateKey()
	if err != nil {
		return AccessKeySetup{}, err
	}
	wrapped, err := k.Crypto.EncryptBytes(masterKey, accessKey)
	if err != nil {
		return AccessKeySetup{}, err
	}
	if err := k.API.Upsert(ServerKeys{
		ID:     userID,
		Cipher: encodeBase64(wrapped.Cipher),
		Nonce:  encodeBase64(wrapped.Nonce),
	}); err != nil {
		return AccessKeySetup{}, err
	}
	if err := k.store(userID, masterKey, accessKey, KeyTypeAccessKey); err != nil {
		return AccessKeySetup{}, err
	}
	words, err := crypto.EntropyToMnemonic(accessKey)
	if err != nil {
		return AccessKeySetup{}, err
	}
	return AccessKeySetup{Words: words}, nil
}

func (k *KeyService) CreatePasswordKey(userID, password string) error {
	masterKey, err := k.Crypto.GenerateKey()
	if err != nil {
		return err
	}
	salt, err := k.Crypto.GenerateSalt()
	if err != nil {
		return err
	}
	passwordKey, err := k.Crypto.DeriveKeyFromPassword(password, salt)
	if err != nil {
		return err
	}
	wrapped, err := k.Crypto.EncryptBytes(masterKey, passwordKey)
	if err != nil {
		return err
	}
	saltEncoded := encodeBase64(salt)
	if err := k.API.Upsert(ServerKeys{
		ID:     userID,
		Cipher: encodeBase64(wrapped.Cipher),
		Nonce:  encodeBase64(wrapped.Nonce),
		Salt:   &saltEncoded,
	}); err != nil {
		return err
	}
	return k.store(userID, masterKey, passwordKey, KeyTypePassword)
}

func (k *KeyService) ChangePasswordKey(userID, password string) (bool, error) {
	encodedMaster, ok, err := k.Storage.Read(MasterKeyKey(userID))
	if err != nil || !ok {
		return false, err
	}
	masterKey, err := decodeBase64(encodedMaster)
	if err != nil {
		return false, nil
	}
	salt, err := k.Crypto.GenerateSalt()
	if err != nil {
		return false, err
	}
	passwordKey, err := k.Crypto.DeriveKeyFromPassword(password, salt)
	if err != nil {
		return false, err
	}
	wrapped, err := k.Crypto.EncryptBytes(masterKey, passwordKey)
	if err != nil {
		return false, err
	}
	saltEncoded := encodeBase64(salt)
	if err := k.API.Upsert(ServerKeys{
		ID:     userID,
		Cipher: encodeBase64(wrapped.Cipher),
		Nonce:  encodeBase64(wrapped.Nonce),
		Salt:   &saltEncoded,
	}); err != nil {
		return false, err
	}
	if err := k.store(userID, masterKey, passwordKey, KeyTypePassword); err != nil {
		return false, err
	}
	return true, nil
}

func (k *KeyService) CurrentAccessKeyWords(userID string) (string, bool, error) {
	encodedAccess, ok, err := k.Storage.Read(AccessKeyKey(userID))
	if err != nil || !ok {
		return "", false, err
	}
	accessKey, err := decodeBase64(encodedAccess)
	if err != nil {
		return "", false, nil
	}
	words, err := crypto.EntropyToMnemonic(accessKey)
	if err != nil {
		return "", false, nil
	}
	return words, true, nil
}

func (k *KeyService) HasLocalKeys(userID string) bool {
	_, ok, err := k.Storage.Read(MasterKeyKey(userID))
	return err == nil && ok
}

func (k *KeyService) StoredKeyType(userID string) *KeyType {
	value, ok, err := k.Storage.Read(KeyTypeKey(userID))
	if err != nil || !ok {
		return nil
	}
	return KeyTypeFromWire(value)
}

func (k *KeyService) unlock(keys ServerKeys, unlockKey []byte) ([]byte, bool) {
	cipher, err := decodeBase64(keys.Cipher)
	if err != nil {
		return nil, false
	}
	nonce, err := decodeBase64(keys.Nonce)
	if err != nil {
		return nil, false
	}
	masterKey, err := k.Crypto.DecryptBytes(cipher, nonce, unlockKey)
	if err != nil {
		return nil, false
	}
	return masterKey, true
}

func (k *KeyService) UnlockWithPassword(userID, password string, keys ServerKeys) (bool, error) {
	if keys.Salt == nil {
		return false, nil
	}
	salt, err := decodeBase64(*keys.Salt)
	if err != nil {
		return false, nil
	}
	passwordKey, err := k.Crypto.DeriveKeyFromPassword(password, salt)
	if err != nil {
		return false, err
	}
	masterKey, ok := k.unlock(keys, passwordKey)
	if !ok {
		return false, nil
	}
	if err := k.store(userID, masterKey, passwordKey, KeyTypePassword); err != nil {
		return false, err
	}
	return true, nil
}

func (k *KeyService) UnlockWithAccessKey(userID, words string, keys ServerKeys) (bool, error) {
	accessKey, err := crypto.MnemonicToEntropy(words)
	if err != nil {
		return false, nil
	}
	masterKey, ok := k.unlock(keys, accessKey)
	if !ok {
		return false, nil
	}
	if err := k.store(userID, masterKey, accessKey, KeyTypeAccessKey); err != nil {
		return false, err
	}
	return true, nil
}

func (k *KeyService) MasterKey(userID string) ([]byte, bool, error) {
	encoded, ok, err := k.Storage.Read(MasterKeyKey(userID))
	if err != nil || !ok {
		return nil, false, err
	}
	decoded, err := decodeBase64(encoded)
	if err != nil {
		return nil, false, nil
	}
	return decoded, true, nil
}

func (k *KeyService) Clear(userID string) error {
	for _, key := range []string{MasterKeyKey(userID), AccessKeyKey(userID), KeyTypeKey(userID)} {
		if err := k.Storage.Delete(key); err != nil {
			return err
		}
	}
	return nil
}

type DeviceAPI interface {
	Register(deviceID, title string) error
	Remove(deviceID string) error
	Disable(deviceID string) error
	ListDevices() ([]RegisteredDevice, error)
}

type DeviceLimitExceededError struct {
	Message string
}

func (e *DeviceLimitExceededError) Error() string {
	return e.Message
}

type SupabaseDeviceAPI struct {
	Client *supabase.Client
}

func (a *SupabaseDeviceAPI) Register(deviceID, title string) error {
	status, body, err := a.Client.InvokeFunction("register_device", map[string]string{
		"deviceId": deviceID,
		"title":    title,
	}, nil)
	if err != nil {
		return err
	}
	if status < 200 || status > 299 {
		message := functionError(body, status)
		if strings.Contains(strings.ToLower(message), "device limit") {
			return &DeviceLimitExceededError{Message: message}
		}
		return errors.New(message)
	}
	return nil
}

func (a *SupabaseDeviceAPI) Remove(deviceID string) error {
	_, _, err := a.Client.InvokeFunction("remove_device", map[string]any{}, map[string]string{"deviceId": deviceID})
	return err
}

func (a *SupabaseDeviceAPI) Disable(deviceID string) error {
	status, body, err := a.Client.InvokeFunction("remove_device", map[string]string{"deviceId": deviceID}, nil)
	if err != nil {
		return err
	}
	if status < 200 || status > 299 {
		return errors.New(functionError(body, status))
	}
	return nil
}

func (a *SupabaseDeviceAPI) ListDevices() ([]RegisteredDevice, error) {
	data, err := a.Client.Select("devices", "select=*&order=status.desc,last_at.desc")
	if err != nil {
		return nil, err
	}
	var rows []RegisteredDevice
	if err := json.Unmarshal(data, &rows); err != nil {
		return nil, err
	}
	return rows, nil
}

func functionError(body []byte, status int) string {
	var decoded map[string]any
	if err := json.Unmarshal(body, &decoded); err == nil {
		if message, ok := decoded["error"].(string); ok && message != "" {
			return message
		}
	}
	return remoteMessage(body, status)
}

type LocalAccountStore interface {
	UpsertProfile(userID, email string, now int64) error
	AssociateCategoriesWithProfile(userID string) error
	DeleteAllCategories() error
	DeleteAllChanges() error
}

type DeviceInfo interface {
	Title() string
}

type DeviceRegistrar struct {
	Auth        *Gateway
	API         DeviceAPI
	Preferences Preferences
	Store       LocalAccountStore
	Now         func() int64
}

func (d *DeviceRegistrar) now() int64 {
	if d.Now != nil {
		return d.Now()
	}
	return wire.NowMillis()
}

func (d *DeviceRegistrar) DeviceID() (string, error) {
	if value, ok, err := d.Preferences.Get(wire.PrefDeviceID); err != nil {
		return "", err
	} else if ok && value != "" {
		return value, nil
	}
	created, err := randomUUID()
	if err != nil {
		return "", err
	}
	if err := d.Preferences.Put(wire.PrefDeviceID, created); err != nil {
		return "", err
	}
	return created, nil
}

func (d *DeviceRegistrar) Register(deviceTitle string) (RegisterOutcome, error) {
	userID, err := d.Auth.UserID()
	if err != nil {
		return RegisterFailed(err.Error()), err
	}
	if userID == "" {
		return RegisterFailed("not signed in"), nil
	}
	deviceID, err := d.DeviceID()
	if err != nil {
		return RegisterFailed(err.Error()), err
	}
	if err := d.API.Register(deviceID, deviceTitle); err != nil {
		var limitErr *DeviceLimitExceededError
		if errors.As(err, &limitErr) {
			return RegisterDeviceLimitExceeded, nil
		}
		message := err.Error()
		if message == "" {
			message = "register device failed"
		}
		return RegisterFailed(message), nil
	}
	if err := d.Preferences.Put(wire.PrefDeviceRegistered, userID); err != nil {
		return RegisterFailed(err.Error()), err
	}
	email, _ := d.Auth.Email()
	if d.Store != nil {
		if err := d.Store.UpsertProfile(userID, email, d.now()); err != nil {
			return RegisterFailed(err.Error()), err
		}
		if err := d.Store.AssociateCategoriesWithProfile(userID); err != nil {
			return RegisterFailed(err.Error()), err
		}
	}
	return RegisterSuccess, nil
}

func (d *DeviceRegistrar) Remove(deviceID string) error {
	return d.API.Remove(deviceID)
}

func (d *DeviceRegistrar) Disable(deviceID string) error {
	return d.API.Disable(deviceID)
}

func (d *DeviceRegistrar) ListDevices() ([]RegisteredDevice, error) {
	return d.API.ListDevices()
}

func (d *DeviceRegistrar) CurrentDeviceID() (string, bool, error) {
	value, ok, err := d.Preferences.Get(wire.PrefDeviceID)
	if err != nil || !ok || value == "" {
		return "", false, err
	}
	return value, true, nil
}

type RemotePlan struct {
	B2Limit   int64 `json:"b2_limit"`
	ExpiresAt int64 `json:"expires_at"`
}

type AccountStatusAPI interface {
	FetchStorageBytes(userID string) (int64, error)
	FetchLatestPlan(userID string) (*RemotePlan, error)
}

type SupabaseAccountStatusAPI struct {
	Client *supabase.Client
}

func (a *SupabaseAccountStatusAPI) FetchStorageBytes(userID string) (int64, error) {
	data, err := a.Client.Select("storage", "select=b2_size&id=eq."+url.QueryEscape(userID))
	if err != nil {
		return 0, err
	}
	var rows []struct {
		B2Size int64 `json:"b2_size"`
	}
	if err := json.Unmarshal(data, &rows); err != nil {
		return 0, err
	}
	if len(rows) == 0 {
		return 0, nil
	}
	return rows[0].B2Size, nil
}

func (a *SupabaseAccountStatusAPI) FetchLatestPlan(userID string) (*RemotePlan, error) {
	data, err := a.Client.Select(
		"plans",
		"select=b2_limit,expires_at&user_id=eq."+url.QueryEscape(userID)+"&order=expires_at.desc&limit=1",
	)
	if err != nil {
		return nil, err
	}
	var rows []RemotePlan
	if err := json.Unmarshal(data, &rows); err != nil {
		return nil, err
	}
	if len(rows) == 0 {
		return nil, nil
	}
	return &rows[0], nil
}

func BuildPlanStatus(usedBytes int64, plan *RemotePlan, keyType *KeyType, now int64) PlanStatus {
	hasPlan := plan != nil
	var total int64
	if hasPlan {
		total = plan.B2Limit
		if total < 1 {
			total = 1
		}
	}
	var expiresAt *int64
	expired := false
	if plan != nil {
		value := plan.ExpiresAt
		expiresAt = &value
		expired = plan.ExpiresAt < now
	}
	var keyTypeValue *string
	if keyType != nil {
		value := string(*keyType)
		keyTypeValue = &value
	}
	return PlanStatus{
		UsedStorageBytes:  usedBytes,
		TotalStorageBytes: total,
		ExpiresAt:         expiresAt,
		HasPlan:           hasPlan,
		PlanExpired:       expired,
		KeyType:           keyTypeValue,
	}
}

type AccountService struct {
	Auth        *Gateway
	Keys        *KeyService
	Devices     *DeviceRegistrar
	Preferences Preferences
	Store       LocalAccountStore
	StatusAPI   AccountStatusAPI
	Now         func() int64
}

func (a *AccountService) now() int64 {
	if a.Now != nil {
		return a.Now()
	}
	return wire.NowMillis()
}

func (a *AccountService) Step() (OnboardingStep, error) {
	if err := a.Auth.Ready(); err != nil {
		return OnboardingStep{}, err
	}
	userID, err := a.Auth.UserID()
	if err != nil {
		return OnboardingStep{}, err
	}
	signedIn, err := a.Auth.SignedIn()
	if err != nil {
		return OnboardingStep{}, err
	}
	if userID == "" || !signedIn {
		return OnboardingStep{Kind: "signed_out"}, nil
	}
	registered, ok, err := a.Preferences.Get(wire.PrefDeviceRegistered)
	if err != nil {
		return OnboardingStep{}, err
	}
	if !ok || registered != userID {
		return OnboardingStep{Kind: "register_device"}, nil
	}
	if a.Keys.HasLocalKeys(userID) {
		return OnboardingStep{Kind: "ready"}, nil
	}
	row, err := a.Keys.Fetch(userID)
	if err != nil {
		return OnboardingStep{}, err
	}
	if row == nil {
		return OnboardingStep{Kind: "choose_key_type"}, nil
	}
	if row.Salt == nil || *row.Salt == "" {
		return OnboardingStep{Kind: "unlock_access_key", Keys: row}, nil
	}
	return OnboardingStep{Kind: "unlock_password", Keys: row}, nil
}

func (a *AccountService) SignIn(email, password string) AuthOutcome {
	return a.dropPreviousAccount(a.Auth.SignIn(strings.TrimSpace(email), password))
}

func (a *AccountService) dropPreviousAccount(outcome AuthOutcome) AuthOutcome {
	if outcome.Kind != AuthSuccess.Kind {
		return outcome
	}
	previous, _, _ := a.Preferences.Get(wire.PrefDeviceRegistered)
	if previous == "" {
		previous, _, _ = a.Preferences.Get(wire.PrefKeptAccount)
	}
	userID, _ := a.Auth.UserID()
	if previous != "" && userID != "" && previous != userID {
		a.clearLocalAccount(previous)
	}
	return outcome
}

func (a *AccountService) SignUp(email, password string) AuthOutcome {
	outcome := a.dropPreviousAccount(a.Auth.SignUp(strings.TrimSpace(email), password))
	if outcome.Kind == AuthSuccess.Kind {
		_, _ = a.Devices.DeviceID()
	}
	return outcome
}

func (a *AccountService) SignInWithGoogle(idToken string) AuthOutcome {
	outcome := a.dropPreviousAccount(a.Auth.SignInWithIdToken("google", idToken))
	if outcome.Kind == AuthSuccess.Kind {
		_, _ = a.Devices.DeviceID()
	}
	return outcome
}

func (a *AccountService) SignInWithCode(code, verifier string) AuthOutcome {
	outcome := a.dropPreviousAccount(a.Auth.SignInWithCode(code, verifier))
	if outcome.Kind == AuthSuccess.Kind {
		_, _ = a.Devices.DeviceID()
	}
	return outcome
}

func (a *AccountService) RegisterDevice(deviceTitle string) (RegisterOutcome, error) {
	return a.Devices.Register(deviceTitle)
}

func (a *AccountService) CreateAccessKey() (*AccessKeySetup, error) {
	if err := a.Auth.Ready(); err != nil {
		return nil, err
	}
	userID, err := a.Auth.UserID()
	if err != nil || userID == "" {
		return nil, err
	}
	if err := a.ensureNoServerKey(userID); err != nil {
		return nil, err
	}
	setup, err := a.Keys.CreateAccessKey(userID)
	if err != nil {
		return nil, err
	}
	return &setup, nil
}

func (a *AccountService) ensureNoServerKey(userID string) error {
	row, err := a.Keys.Fetch(userID)
	if err != nil {
		return err
	}
	if row != nil {
		return errors.New("this account already has an encryption key, unlock it instead")
	}
	return nil
}

func (a *AccountService) CreatePasswordKey(password string) bool {
	if password == "" {
		return false
	}
	if err := a.Auth.Ready(); err != nil {
		return false
	}
	userID, err := a.Auth.UserID()
	if err != nil || userID == "" {
		return false
	}
	if a.ensureNoServerKey(userID) != nil {
		return false
	}
	return a.Keys.CreatePasswordKey(userID, password) == nil
}

func (a *AccountService) UnlockWithPassword(password string, row ServerKeys) bool {
	userID, err := a.Auth.UserID()
	if err != nil || userID == "" {
		return false
	}
	ok, err := a.Keys.UnlockWithPassword(userID, password, row)
	return err == nil && ok
}

func (a *AccountService) UnlockWithAccessKey(words string, row ServerKeys) bool {
	userID, err := a.Auth.UserID()
	if err != nil || userID == "" {
		return false
	}
	ok, err := a.Keys.UnlockWithAccessKey(userID, words, row)
	return err == nil && ok
}

func (a *AccountService) VerifyOtp(email, token string, purpose OtpPurpose) AuthOutcome {
	outcome := a.dropPreviousAccount(a.Auth.VerifyOtp(strings.TrimSpace(email), strings.TrimSpace(token), purpose))
	if outcome.Kind == AuthSuccess.Kind && purpose == OtpSignUp {
		_, _ = a.Devices.DeviceID()
	}
	return outcome
}

func (a *AccountService) ResendSignUpOtp(email string) AuthOutcome {
	return a.Auth.ResendSignUpOtp(strings.TrimSpace(email))
}

func (a *AccountService) SendPasswordResetOtp(email string) AuthOutcome {
	return a.Auth.SendPasswordResetOtp(strings.TrimSpace(email))
}

func (a *AccountService) UpdateAccountPassword(newPassword string) AuthOutcome {
	return a.Auth.UpdatePassword(newPassword)
}

func (a *AccountService) SignedInEmail() (string, error) {
	if err := a.Auth.Ready(); err != nil {
		return "", err
	}
	return a.Auth.Email()
}

func (a *AccountService) CurrentDeviceID() (string, bool, error) {
	return a.Devices.CurrentDeviceID()
}

func (a *AccountService) PlanStatus() (*PlanStatus, error) {
	if err := a.Auth.Ready(); err != nil {
		return nil, err
	}
	userID, err := a.Auth.UserID()
	if err != nil || userID == "" {
		return nil, err
	}
	keyType := a.Keys.StoredKeyType(userID)
	if a.StatusAPI == nil {
		status := BuildPlanStatus(0, nil, keyType, a.now())
		return &status, nil
	}
	used, err := a.StatusAPI.FetchStorageBytes(userID)
	if err != nil {
		return nil, err
	}
	plan, err := a.StatusAPI.FetchLatestPlan(userID)
	if err != nil {
		return nil, err
	}
	status := BuildPlanStatus(used, plan, keyType, a.now())
	value := "yes"
	if status.PlanExpired {
		value = "no"
	}
	_ = a.Preferences.Put(wire.PrefHasValidPlan, value)
	return &status, nil
}

func (a *AccountService) CurrentAccessKeyWords() (string, bool, error) {
	if err := a.Auth.Ready(); err != nil {
		return "", false, err
	}
	userID, err := a.Auth.UserID()
	if err != nil || userID == "" {
		return "", false, err
	}
	return a.Keys.CurrentAccessKeyWords(userID)
}

func (a *AccountService) ChangePasswordKey(password string) bool {
	if password == "" {
		return false
	}
	if err := a.Auth.Ready(); err != nil {
		return false
	}
	userID, err := a.Auth.UserID()
	if err != nil || userID == "" {
		return false
	}
	ok, err := a.Keys.ChangePasswordKey(userID, password)
	return err == nil && ok
}

func (a *AccountService) SignOut() bool {
	userID, _ := a.Auth.UserID()
	deviceID, hasDevice, _ := a.Preferences.Get(wire.PrefDeviceID)
	if hasDevice && deviceID != "" {
		_ = a.Devices.Remove(deviceID)
	}
	_ = a.Auth.SignOut()
	a.clearLocalAccount(userID)
	return true
}

func (a *AccountService) SignOutKeepingNotes() error {
	userID, err := a.Auth.UserID()
	if err != nil {
		return err
	}
	if userID == "" {
		return errors.New("not signed in")
	}
	email, _ := a.Auth.Email()
	if err := a.Preferences.Put(wire.PrefKeptAccountEmail, email); err != nil {
		return err
	}
	if err := a.Preferences.Put(wire.PrefKeptAccount, userID); err != nil {
		return err
	}
	deviceID, _, _ := a.Preferences.Get(wire.PrefDeviceID)
	if deviceID != "" {
		_ = a.Devices.Remove(deviceID)
	}
	if err := a.Auth.SignOut(); err != nil {
		return err
	}
	if err := a.Keys.Clear(userID); err != nil {
		return err
	}
	for _, key := range []string{
		wire.PrefHasValidPlan,
		wire.PrefDeviceRegistered,
		wire.PrefHasEncryptionKeys,
		wire.PrefLastChangesFetchedAt,
		wire.PrefPushedLocalContentForSync,
	} {
		if err := a.Preferences.Delete(key); err != nil {
			return err
		}
	}
	return nil
}

func (a *AccountService) KeptAccountEmail() (string, error) {
	signedIn, err := a.Auth.SignedIn()
	if err != nil || signedIn {
		return "", err
	}
	email, _, err := a.Preferences.Get(wire.PrefKeptAccountEmail)
	return email, err
}

func (a *AccountService) clearLocalAccount(userID string) {
	if userID != "" {
		_ = a.Keys.Clear(userID)
	}
	for _, key := range []string{
		wire.PrefHasValidPlan,
		wire.PrefDeviceRegistered,
		wire.PrefKeptAccount,
		wire.PrefKeptAccountEmail,
		wire.PrefDeviceID,
		wire.PrefHasEncryptionKeys,
		wire.PrefLastChangesFetchedAt,
		wire.PrefPushedLocalContentForSync,
	} {
		_ = a.Preferences.Delete(key)
	}
	if a.Store != nil {
		_ = a.Store.DeleteAllCategories()
		_ = a.Store.DeleteAllChanges()
	}
}

func encodeBase64(data []byte) string {
	return base64Encode(data)
}

func decodeBase64(value string) ([]byte, error) {
	return base64Decode(value)
}
