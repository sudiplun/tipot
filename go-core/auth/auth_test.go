package auth

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"strings"
	"sync"
	"testing"

	"github.com/sudiplun/tipot-core/crypto"
	"github.com/sudiplun/tipot-core/store"
	"github.com/sudiplun/tipot-core/supabase"
)

type memoryStorage struct {
	mu     sync.Mutex
	values map[string]string
}

func (m *memoryStorage) Read(key string) (string, bool, error) {
	m.mu.Lock()
	defer m.mu.Unlock()
	v, ok := m.values[key]
	return v, ok, nil
}

func (m *memoryStorage) Write(key, value string) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	m.values[key] = value
	return nil
}

func (m *memoryStorage) Delete(key string) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	delete(m.values, key)
	return nil
}

type fakeSupabase struct {
	server        *httptest.Server
	mu            sync.Mutex
	keys          map[string]ServerKeys
	devices       []RegisteredDevice
	registerCalls []string
	password      string
	signInEmail   string
}

func newFakeSupabase(t *testing.T) *fakeSupabase {
	t.Helper()
	f := &fakeSupabase{keys: map[string]ServerKeys{}}
	mux := http.NewServeMux()
	mux.HandleFunc("/auth/v1/token", func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Query().Get("grant_type") {
		case "refresh_token":
			json.NewEncoder(w).Encode(map[string]any{
				"access_token":  "refreshed-token",
				"refresh_token": "refresh-2",
				"expires_in":    3600,
				"user":          map[string]any{"id": "user-1", "email": "user@example.com"},
			})
		default:
			var body map[string]string
			json.NewDecoder(r.Body).Decode(&body)
			if body["password"] == "wrong" {
				w.WriteHeader(400)
				json.NewEncoder(w).Encode(map[string]string{"error": "invalid login credentials"})
				return
			}
			f.mu.Lock()
			f.signInEmail = body["email"]
			f.mu.Unlock()
			json.NewEncoder(w).Encode(map[string]any{
				"access_token":  "access-token",
				"refresh_token": "refresh-token",
				"expires_in":    3600,
				"user":          map[string]any{"id": "user-1", "email": body["email"]},
			})
		}
	})
	mux.HandleFunc("/auth/v1/signup", func(w http.ResponseWriter, r *http.Request) {
		var body map[string]string
		json.NewDecoder(r.Body).Decode(&body)
		if body["email"] == "taken@example.com" {
			w.WriteHeader(422)
			json.NewEncoder(w).Encode(map[string]string{"msg": "User already registered"})
			return
		}
		if body["email"] == "otp@example.com" {
			w.WriteHeader(200)
			json.NewEncoder(w).Encode(map[string]any{"id": "user-2", "email": body["email"]})
			return
		}
		json.NewEncoder(w).Encode(map[string]any{
			"access_token":  "new-token",
			"refresh_token": "new-refresh",
			"expires_in":    3600,
			"user":          map[string]any{"id": "user-2", "email": body["email"]},
		})
	})
	mux.HandleFunc("/auth/v1/verify", func(w http.ResponseWriter, r *http.Request) {
		if r.Header.Get("apikey") == "" {
			w.WriteHeader(401)
			return
		}
		json.NewEncoder(w).Encode(map[string]any{
			"access_token":  "verified-token",
			"refresh_token": "verified-refresh",
			"expires_in":    3600,
			"user":          map[string]any{"id": "user-1", "email": "user@example.com"},
		})
	})
	mux.HandleFunc("/auth/v1/resend", func(w http.ResponseWriter, r *http.Request) { w.WriteHeader(200) })
	mux.HandleFunc("/auth/v1/recover", func(w http.ResponseWriter, r *http.Request) { w.WriteHeader(200) })
	mux.HandleFunc("/auth/v1/user", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodPut || r.Header.Get("Authorization") != "Bearer verified-token" {
			w.WriteHeader(401)
			return
		}
		w.WriteHeader(200)
		json.NewEncoder(w).Encode(map[string]any{"id": "user-1"})
	})
	mux.HandleFunc("/auth/v1/logout", func(w http.ResponseWriter, r *http.Request) { w.WriteHeader(204) })
	mux.HandleFunc("/functions/v1/register_device", func(w http.ResponseWriter, r *http.Request) {
		var body map[string]string
		json.NewDecoder(r.Body).Decode(&body)
		f.mu.Lock()
		f.registerCalls = append(f.registerCalls, body["deviceId"])
		f.mu.Unlock()
		if body["title"] == "Limit" {
			w.WriteHeader(400)
			json.NewEncoder(w).Encode(map[string]string{"error": "Device limit exceeded."})
			return
		}
		w.WriteHeader(200)
	})
	mux.HandleFunc("/functions/v1/remove_device", func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(200)
	})
	mux.HandleFunc("/rest/v1/devices", func(w http.ResponseWriter, r *http.Request) {
		json.NewEncoder(w).Encode([]map[string]any{
			{"id": "device-1", "title": "Laptop", "last_at": 10, "status": 1},
		})
	})
	mux.HandleFunc("/rest/v1/keys", func(w http.ResponseWriter, r *http.Request) {
		f.mu.Lock()
		defer f.mu.Unlock()
		if r.Method == http.MethodGet {
			query := r.URL.Query().Get("id")
			id := strings.TrimPrefix(query, "eq.")
			if row, ok := f.keys[id]; ok {
				json.NewEncoder(w).Encode([]ServerKeys{row})
				return
			}
			json.NewEncoder(w).Encode([]ServerKeys{})
			return
		}
		if r.Method == http.MethodPost {
			var row ServerKeys
			json.NewDecoder(r.Body).Decode(&row)
			f.keys[row.ID] = row
			w.WriteHeader(201)
			return
		}
		w.WriteHeader(400)
	})
	mux.HandleFunc("/rest/v1/storage", func(w http.ResponseWriter, r *http.Request) {
		json.NewEncoder(w).Encode([]map[string]any{{"b2_size": 2048}})
	})
	mux.HandleFunc("/rest/v1/plans", func(w http.ResponseWriter, r *http.Request) {
		json.NewEncoder(w).Encode([]map[string]any{{"b2_limit": 4096, "expires_at": 1900000000000}})
	})
	f.server = httptest.NewServer(mux)
	t.Cleanup(f.server.Close)
	return f
}

func newTestGateway(t *testing.T, fake *fakeSupabase) (*Gateway, *memoryStorage) {
	t.Helper()
	storage := &memoryStorage{values: map[string]string{}}
	gateway := NewGateway(fake.server.URL, "anon-key", fake.server.Client(), storage)
	return gateway, storage
}

func TestPasswordRulesMatchKotlin(t *testing.T) {
	check := CheckPassword("Qwrtz9!Pkjh")
	if !check.SatisfiesRules() || check.HasSequence {
		t.Fatalf("expected acceptable password: %+v", check)
	}
	if !CheckPassword("Abc123xyz!Q").HasSequence {
		t.Fatal("expected sequence detection")
	}
	if IsAcceptablePassword("short", nil) {
		t.Fatal("short password accepted")
	}
	if CheckPassword("Qwrtz9!Pkjh").HasSequence {
		t.Fatal("false sequence detection")
	}
	if !CheckPassword("Str0ng!Passphrase").SatisfiesRules() {
		t.Fatal("strong password rejected")
	}
}

func TestGatewaySignInAndOutcomes(t *testing.T) {
	fake := newFakeSupabase(t)
	gateway, storage := newTestGateway(t, fake)
	if outcome := gateway.SignIn("user@example.com", "wrong"); outcome.Kind != "invalid_credentials" {
		t.Fatalf("unexpected outcome: %+v", outcome)
	}
	if outcome := gateway.SignIn("user@example.com", "secret"); outcome.Kind != "success" {
		t.Fatalf("unexpected outcome: %+v", outcome)
	}
	userID, err := gateway.UserID()
	if err != nil || userID != "user-1" {
		t.Fatalf("user id = %q, err = %v", userID, err)
	}
	if email, _ := gateway.Email(); email != "user@example.com" {
		t.Fatal("email mismatch")
	}
	if stored, ok, _ := storage.Read(sessionStorageKey); !ok || !strings.Contains(stored, "access-token") {
		t.Fatal("session not stored securely")
	}
	if outcome := gateway.SignUp("taken@example.com", "secret"); outcome.Kind != "email_in_use" {
		t.Fatalf("unexpected signup error: %+v", outcome)
	}
	if outcome := gateway.SignUp("otp@example.com", "secret"); outcome.Kind != "confirmation_required" {
		t.Fatalf("unexpected signup outcome: %+v", outcome)
	}
	if outcome := gateway.SignUp("new@example.com", "secret"); outcome.Kind != "success" {
		t.Fatalf("unexpected signup outcome: %+v", outcome)
	}
	if outcome := gateway.VerifyOtp("user@example.com", "123456", OtpSignUp); outcome.Kind != "success" {
		t.Fatalf("unexpected verify outcome: %+v", outcome)
	}
	if outcome := gateway.UpdatePassword("new-password"); outcome.Kind != "success" {
		t.Fatalf("unexpected update outcome: %+v", outcome)
	}
	if err := gateway.SignOut(); err != nil {
		t.Fatal(err)
	}
	if _, ok, _ := storage.Read(sessionStorageKey); ok {
		t.Fatal("session not deleted")
	}
}

func TestKeyServiceCreateAndUnlock(t *testing.T) {
	fake := newFakeSupabase(t)
	gateway, storage := newTestGateway(t, fake)
	gateway.SignIn("user@example.com", "secret")
	api := &SupabaseKeyAPI{Client: gateway.Client}
	keys := &KeyService{
		Crypto:      crypto.New(),
		Storage:     storage,
		Preferences: nil,
		API:         api,
	}
	setup, err := keys.CreateAccessKey("user-1")
	if err != nil {
		t.Fatal(err)
	}
	if !crypto.IsValidMnemonic(setup.Words) {
		t.Fatal("access key words are not valid BIP39")
	}
	if !keys.HasLocalKeys("user-1") {
		t.Fatal("local keys missing")
	}
	row, err := keys.Fetch("user-1")
	if err != nil || row == nil {
		t.Fatal("server keys missing")
	}
	if row.Salt != nil {
		t.Fatal("access key row must not have salt")
	}
	if err := keys.Clear("user-1"); err != nil {
		t.Fatal(err)
	}
	if keys.HasLocalKeys("user-1") {
		t.Fatal("keys not cleared")
	}
	if ok, err := keys.UnlockWithAccessKey("user-1", setup.Words, *row); err != nil || !ok {
		t.Fatal("access key unlock failed")
	}
	if ok, _ := keys.UnlockWithAccessKey("user-1", "wrong words here", *row); ok {
		t.Fatal("wrong words accepted")
	}

	if err := keys.CreatePasswordKey("user-1", "correct horse battery staple"); err != nil {
		t.Fatal(err)
	}
	row, _ = keys.Fetch("user-1")
	if row == nil || row.Salt == nil {
		t.Fatal("password row missing salt")
	}
	_ = keys.Clear("user-1")
	if ok, err := keys.UnlockWithPassword("user-1", "correct horse battery staple", *row); err != nil || !ok {
		t.Fatal("password unlock failed")
	}
	if keys.StoredKeyType("user-1") == nil || *keys.StoredKeyType("user-1") != KeyTypePassword {
		t.Fatal("key type not stored")
	}
	if _, err := keys.CreateAccessKey("user-1"); err != nil {
		t.Fatal(err)
	}
}

func TestAccountServiceFlow(t *testing.T) {
	fake := newFakeSupabase(t)
	gateway, storage := newTestGateway(t, fake)
	db, err := store.Open(filepath.Join(t.TempDir(), "notes.db"))
	if err != nil {
		t.Fatal(err)
	}
	defer db.Close()
	prefs := db.Preferences()
	keys := &KeyService{Crypto: crypto.New(), Storage: storage, Preferences: prefs, API: &SupabaseKeyAPI{Client: gateway.Client}}
	devices := &DeviceRegistrar{Auth: gateway, API: &SupabaseDeviceAPI{Client: gateway.Client}, Preferences: prefs, Store: db}
	service := &AccountService{
		Auth:        gateway,
		Keys:        keys,
		Devices:     devices,
		Preferences: prefs,
		Store:       db,
		StatusAPI:   &SupabaseAccountStatusAPI{Client: gateway.Client},
	}

	step, err := service.Step()
	if err != nil || step.Kind != "signed_out" {
		t.Fatalf("step = %+v, err = %v", step, err)
	}
	if outcome := service.SignIn("user@example.com", "secret"); outcome.Kind != "success" {
		t.Fatalf("sign in failed: %+v", outcome)
	}
	step, err = service.Step()
	if err != nil || step.Kind != "register_device" {
		t.Fatalf("step = %+v, err = %v", step, err)
	}
	outcome, err := service.RegisterDevice("Laptop")
	if err != nil || outcome.Kind != "success" {
		t.Fatalf("register failed: %+v, %v", outcome, err)
	}
	deviceID, ok, _ := db.GetPreference("device_id")
	if !ok || deviceID == "" {
		t.Fatal("device id not stored")
	}
	step, err = service.Step()
	if err != nil || step.Kind != "choose_key_type" {
		t.Fatalf("step = %+v, err = %v", step, err)
	}
	setup, err := service.CreateAccessKey()
	if err != nil || setup == nil || setup.Words == "" {
		t.Fatalf("create access key: %+v, %v", setup, err)
	}
	step, _ = service.Step()
	if step.Kind != "ready" {
		t.Fatalf("expected ready, got %+v", step)
	}
	words, ok, err := service.CurrentAccessKeyWords()
	if err != nil || !ok || words != setup.Words {
		t.Fatal("access key words mismatch")
	}
	plan, err := service.PlanStatus()
	if err != nil || plan == nil || !plan.HasPlan || plan.TotalStorageBytes != 4096 || plan.UsedStorageBytes != 2048 {
		t.Fatalf("plan status = %+v, err = %v", plan, err)
	}
	devicesList, err := service.Devices.ListDevices()
	if err != nil || len(devicesList) != 1 || devicesList[0].Title != "Laptop" {
		t.Fatalf("devices = %+v, err = %v", devicesList, err)
	}
	if outcome, _ := service.RegisterDevice("Limit"); outcome.Kind != "device_limit_exceeded" {
		t.Fatalf("limit outcome = %+v", outcome)
	}
	if !service.SignOut() {
		t.Fatal("signout failed")
	}
	if _, ok, _ := db.GetPreference("device_id"); ok {
		t.Fatal("device id not cleared")
	}
}

func TestFileSecureStorage(t *testing.T) {
	storage := &FileSecureStorage{Dir: filepath.Join(t.TempDir(), "secure")}
	if _, ok, _ := storage.Read("missing"); ok {
		t.Fatal("missing key present")
	}
	if err := storage.Write("user-1_mk", "value"); err != nil {
		t.Fatal(err)
	}
	if value, ok, _ := storage.Read("user-1_mk"); !ok || value != "value" {
		t.Fatal("round trip failed")
	}
	if err := storage.Delete("user-1_mk"); err != nil {
		t.Fatal(err)
	}
	if _, ok, _ := storage.Read("user-1_mk"); ok {
		t.Fatal("delete failed")
	}
}

func TestSupabaseClientIsConstructible(t *testing.T) {
	client := supabase.New("http://localhost:1", "key", nil, nil)
	if client.BaseURL != "http://localhost:1" {
		t.Fatal("client construction failed")
	}
}
