package supabase

import (
	"errors"
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

type capturedRequest struct {
	Method  string
	Path    string
	Query   string
	Headers http.Header
	Body    string
}

func newTestClient(t *testing.T, status int, responseBody string, token func() (string, error)) (*Client, *capturedRequest) {
	t.Helper()
	captured := &capturedRequest{}
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		data, _ := io.ReadAll(r.Body)
		captured.Method = r.Method
		captured.Path = r.URL.Path
		captured.Query = r.URL.RawQuery
		captured.Headers = r.Header.Clone()
		captured.Body = string(data)
		w.WriteHeader(status)
		_, _ = w.Write([]byte(responseBody))
	}))
	t.Cleanup(server.Close)
	return New(server.URL+"/", "anon-key", server.Client(), token), captured
}

func TestSelectSendsHeadersAndReturnsBody(t *testing.T) {
	client, captured := newTestClient(t, 200, `[{"id":"1"}]`, func() (string, error) { return "user-token", nil })
	data, err := client.Select("notes", "select=*&limit=1")
	if err != nil {
		t.Fatal(err)
	}
	if string(data) != `[{"id":"1"}]` {
		t.Fatalf("body = %s", data)
	}
	if captured.Method != http.MethodGet || captured.Path != "/rest/v1/notes" || captured.Query != "select=*&limit=1" {
		t.Fatalf("request = %s %s?%s", captured.Method, captured.Path, captured.Query)
	}
	if captured.Headers.Get("apikey") != "anon-key" {
		t.Fatalf("apikey = %q", captured.Headers.Get("apikey"))
	}
	if captured.Headers.Get("Authorization") != "Bearer user-token" {
		t.Fatalf("authorization = %q", captured.Headers.Get("Authorization"))
	}
	if captured.Headers.Get("Accept") != "application/json" {
		t.Fatalf("accept = %q", captured.Headers.Get("Accept"))
	}
}

func TestSelectWithoutTokenOmitsAuthorization(t *testing.T) {
	client, captured := newTestClient(t, 200, `[]`, nil)
	if _, err := client.Select("notes", ""); err != nil {
		t.Fatal(err)
	}
	if captured.Headers.Get("Authorization") != "" {
		t.Fatalf("authorization = %q", captured.Headers.Get("Authorization"))
	}
	if captured.Query != "" {
		t.Fatalf("query = %q", captured.Query)
	}
}

func TestTokenErrorStopsRequest(t *testing.T) {
	client, captured := newTestClient(t, 200, `[]`, func() (string, error) { return "", errors.New("no session") })
	_, err := client.Select("notes", "")
	if err == nil || err.Error() != "no session" {
		t.Fatalf("err = %v", err)
	}
	if captured.Method != "" {
		t.Fatalf("request was sent: %s", captured.Method)
	}
}

func TestSelectReturnsRestError(t *testing.T) {
	client, _ := newTestClient(t, 404, `{"message":"missing"}`, nil)
	_, err := client.Select("notes", "id=eq.1")
	rest, ok := err.(*RestError)
	if !ok {
		t.Fatalf("err = %T %v", err, err)
	}
	if rest.Status != 404 || rest.Body != `{"message":"missing"}` {
		t.Fatalf("rest = %+v", rest)
	}
	if !IsNotFound(err) {
		t.Fatal("IsNotFound = false")
	}
	if IsNotFound(errors.New("other")) {
		t.Fatal("IsNotFound(other) = true")
	}
}

func TestInsertSendsJSONAndPrefer(t *testing.T) {
	client, captured := newTestClient(t, 201, ``, nil)
	if err := client.Insert("notes", map[string]string{"title": "a"}); err != nil {
		t.Fatal(err)
	}
	if captured.Method != http.MethodPost || captured.Path != "/rest/v1/notes" {
		t.Fatalf("request = %s %s", captured.Method, captured.Path)
	}
	if captured.Headers.Get("Content-Type") != "application/json" {
		t.Fatalf("content-type = %q", captured.Headers.Get("Content-Type"))
	}
	if captured.Headers.Get("Prefer") != "return=minimal" {
		t.Fatalf("prefer = %q", captured.Headers.Get("Prefer"))
	}
	if captured.Body != `{"title":"a"}` {
		t.Fatalf("body = %s", captured.Body)
	}
}

func TestUpsertEscapesConflictColumn(t *testing.T) {
	client, captured := newTestClient(t, 200, ``, nil)
	if err := client.Upsert("devices", map[string]string{"id": "d1"}, "user_id,device_id"); err != nil {
		t.Fatal(err)
	}
	if captured.Query != "on_conflict=user_id%2Cdevice_id" {
		t.Fatalf("query = %q", captured.Query)
	}
	if !strings.Contains(captured.Headers.Get("Prefer"), "resolution=merge-duplicates") {
		t.Fatalf("prefer = %q", captured.Headers.Get("Prefer"))
	}
}

func TestUpdateAndDeleteUseQuery(t *testing.T) {
	client, captured := newTestClient(t, 204, ``, nil)
	if err := client.Update("notes", "id=eq.1", map[string]int{"count": 2}); err != nil {
		t.Fatal(err)
	}
	if captured.Method != http.MethodPatch || captured.Query != "id=eq.1" || captured.Body != `{"count":2}` {
		t.Fatalf("update = %s %s %s", captured.Method, captured.Query, captured.Body)
	}
	if err := client.Delete("notes", "id=eq.1"); err != nil {
		t.Fatal(err)
	}
	if captured.Method != http.MethodDelete || captured.Query != "id=eq.1" {
		t.Fatalf("delete = %s %s", captured.Method, captured.Query)
	}
}

func TestInvokeFunctionMergesHeaders(t *testing.T) {
	client, captured := newTestClient(t, 200, `{"ok":true}`, func() (string, error) { return "token", nil })
	status, data, err := client.InvokeFunction("push_changes", map[string]string{"a": "b"}, map[string]string{"X-Extra": "yes"})
	if err != nil {
		t.Fatal(err)
	}
	if status != 200 || string(data) != `{"ok":true}` {
		t.Fatalf("response = %d %s", status, data)
	}
	if captured.Path != "/functions/v1/push_changes" || captured.Method != http.MethodPost {
		t.Fatalf("request = %s %s", captured.Method, captured.Path)
	}
	if captured.Headers.Get("X-Extra") != "yes" || captured.Headers.Get("Content-Type") != "application/json" {
		t.Fatalf("headers = %v", captured.Headers)
	}
	if captured.Body != `{"a":"b"}` {
		t.Fatalf("body = %s", captured.Body)
	}
}

func TestStorageOperations(t *testing.T) {
	client, captured := newTestClient(t, 200, `file-bytes`, nil)
	if err := client.StorageUpload("media", "u/f.bin", []byte("abc"), true); err != nil {
		t.Fatal(err)
	}
	if captured.Path != "/storage/v1/object/media/u/f.bin" || captured.Body != "abc" {
		t.Fatalf("upload = %s %s", captured.Path, captured.Body)
	}
	if captured.Headers.Get("x-upsert") != "true" {
		t.Fatalf("x-upsert = %q", captured.Headers.Get("x-upsert"))
	}
	data, err := client.StorageDownload("media", "u/f.bin")
	if err != nil || string(data) != "file-bytes" {
		t.Fatalf("download = %s %v", data, err)
	}
	if captured.Path != "/storage/v1/object/authenticated/media/u/f.bin" || captured.Method != http.MethodGet {
		t.Fatalf("download request = %s %s", captured.Method, captured.Path)
	}
	if err := client.StorageDelete("media", "u/f.bin"); err != nil {
		t.Fatal(err)
	}
	if captured.Method != http.MethodDelete || captured.Path != "/storage/v1/object/media/u/f.bin" {
		t.Fatalf("delete request = %s %s", captured.Method, captured.Path)
	}
}

func TestStorageErrors(t *testing.T) {
	client, _ := newTestClient(t, 500, `boom`, nil)
	if err := client.StorageUpload("media", "f", []byte("x"), false); err == nil {
		t.Fatal("upload error = nil")
	}
	if _, err := client.StorageDownload("media", "f"); err == nil {
		t.Fatal("download error = nil")
	}
	if err := client.StorageDelete("media", "f"); err == nil {
		t.Fatal("delete error = nil")
	}
}

func TestUnreachableServerGivesReadableError(t *testing.T) {
	client := New("http://127.0.0.1:1", "secret-key", nil, nil)
	_, err := client.Select("keys", "")
	var networkErr *NetworkError
	if !errors.As(err, &networkErr) || strings.Contains(err.Error(), "127.0.0.1") {
		t.Fatalf("unexpected error: %v", err)
	}
	if networkErr.Unwrap() == nil {
		t.Fatal("cause was lost")
	}
}

func TestMissingSettingsAreNotANetworkError(t *testing.T) {
	for _, client := range []*Client{New("", "", nil, nil), New("https://example.com", "", nil, nil)} {
		_, err := client.Select("keys", "")
		if !errors.Is(err, ErrNotConfigured) {
			t.Fatalf("unexpected error: %v", err)
		}
	}
}
