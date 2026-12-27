package server

import (
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"net/url"
	"path/filepath"
	"strings"
	"testing"
)

func TestGoogleSignInInTheBrowser(t *testing.T) {
	var redirect, challenge string
	enabled := false
	backend := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch {
		case r.URL.Path == "/auth/v1/authorize" && !enabled:
			w.WriteHeader(400)
			w.Write([]byte(`{"msg":"missing OAuth secret"}`))
		case r.URL.Path == "/auth/v1/authorize":
			redirect = r.URL.Query().Get("redirect_to")
			challenge = r.URL.Query().Get("code_challenge")
			http.Redirect(w, r, "https://accounts.google.com/sign-in", http.StatusFound)
		case r.URL.Query().Get("grant_type") == "pkce":
			var body map[string]string
			json.NewDecoder(r.Body).Decode(&body)
			sum := sha256.Sum256([]byte(body["code_verifier"]))
			if body["auth_code"] != "good" || base64.RawURLEncoding.EncodeToString(sum[:]) != challenge {
				w.WriteHeader(400)
				w.Write([]byte(`{"msg":"<b>bad code</b>"}`))
				return
			}
			json.NewEncoder(w).Encode(map[string]any{
				"access_token": "a", "refresh_token": "r", "expires_in": 3600,
				"user": map[string]any{"id": "user-1", "email": "user@example.com"},
			})
		default:
			w.WriteHeader(404)
		}
	}))
	defer backend.Close()
	core, err := New(Config{DBPath: filepath.Join(t.TempDir(), "notes.db"), SupabaseURL: backend.URL, SupabaseKey: "key"})
	if err != nil {
		t.Fatal(err)
	}
	defer core.Close()
	api := httptest.NewServer(core.Handler())
	defer api.Close()

	open := func(address string) int {
		t.Helper()
		response, err := http.Get(address)
		if err != nil {
			t.Fatal(err)
		}
		response.Body.Close()
		return response.StatusCode
	}
	state := func() (any, map[string]any) {
		_, status := call(t, "GET", api.URL+"/v1/auth/google/status", nil)
		outcome, _ := status["outcome"].(map[string]any)
		return status["state"], outcome
	}

	if status, body := call(t, "POST", api.URL+"/v1/auth/google/start", nil); status != 400 || !strings.Contains(body["error"].(string), "missing OAuth secret") {
		t.Fatalf("start = %d %v", status, body)
	}
	enabled = true
	start := func() {
		t.Helper()
		status, body := call(t, "POST", api.URL+"/v1/auth/google/start", nil)
		if status != 200 || body["url"] != "https://accounts.google.com/sign-in" {
			t.Fatalf("start = %d %v", status, body)
		}
		target, _ := url.Parse(redirect)
		if "http://"+target.Host != api.URL {
			t.Fatalf("redirect = %s, core = %s", redirect, api.URL)
		}
	}

	start()
	if got, _ := state(); got != "waiting" {
		t.Fatalf("state = %v", got)
	}
	if got := open(api.URL + "/v1/auth/google/callback/other?code=good"); got != 400 {
		t.Fatalf("foreign callback = %d", got)
	}
	if got := open(redirect + "?code=wrong"); got != 400 {
		t.Fatalf("wrong code = %d", got)
	}
	if got, outcome := state(); got != "done" || outcome["kind"] != "failed" {
		t.Fatalf("state = %v %v", got, outcome)
	}

	start()
	call(t, "POST", api.URL+"/v1/auth/google/cancel", nil)
	if got := open(redirect + "?code=good"); got != 400 {
		t.Fatalf("cancelled callback = %d", got)
	}
	if got, _ := state(); got != "none" {
		t.Fatalf("state = %v", got)
	}

	start()
	if got := open(redirect + "?code=good"); got != 200 {
		t.Fatalf("callback = %d", got)
	}
	if got, outcome := state(); got != "done" || outcome["kind"] != "success" {
		t.Fatalf("state = %v %v", got, outcome)
	}
	if got := open(redirect + "?code=good"); got != 400 {
		t.Fatalf("second callback = %d", got)
	}
	if _, step := call(t, "GET", api.URL+"/v1/account/step", nil); step["kind"] != "register_device" {
		t.Fatalf("step = %v", step)
	}
}
