package supabase

import (
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/url"
	"strings"
	"time"
)

const (
	dialTimeout           = 15 * time.Second
	responseHeaderTimeout = 2 * time.Minute
	requestTimeout        = 15 * time.Minute
)

func defaultHTTPClient() *http.Client {
	transport := http.DefaultTransport.(*http.Transport).Clone()
	transport.DialContext = (&net.Dialer{Timeout: dialTimeout, KeepAlive: 30 * time.Second}).DialContext
	transport.ResponseHeaderTimeout = responseHeaderTimeout
	return &http.Client{Transport: transport, Timeout: requestTimeout}
}

type Client struct {
	BaseURL string
	AnonKey string
	HTTP    *http.Client
	Token   func() (string, error)
}

func New(baseURL, anonKey string, httpClient *http.Client, token func() (string, error)) *Client {
	if httpClient == nil {
		httpClient = defaultHTTPClient()
	}
	return &Client{
		BaseURL: strings.TrimRight(baseURL, "/"),
		AnonKey: anonKey,
		HTTP:    httpClient,
		Token:   token,
	}
}

func (c *Client) Configured() bool {
	return c.BaseURL != "" && c.AnonKey != ""
}

func (c *Client) token() (string, error) {
	if c.Token == nil {
		return "", nil
	}
	return c.Token()
}

func (c *Client) do(method, path string, body []byte, headers map[string]string) (int, []byte, error) {
	status, data, _, err := c.doWithHeader(method, path, body, headers)
	return status, data, err
}

func (c *Client) doWithHeader(method, path string, body []byte, headers map[string]string) (int, []byte, http.Header, error) {
	if !c.Configured() {
		return 0, nil, nil, ErrNotConfigured
	}
	request, err := http.NewRequest(method, c.BaseURL+path, bytes.NewReader(body))
	if err != nil {
		return 0, nil, nil, err
	}
	request.Header.Set("apikey", c.AnonKey)
	if token, err := c.token(); err != nil {
		return 0, nil, nil, err
	} else if token != "" {
		request.Header.Set("Authorization", "Bearer "+token)
	}
	for key, value := range headers {
		request.Header.Set(key, value)
	}
	response, err := c.HTTP.Do(request)
	if err != nil {
		return 0, nil, nil, &NetworkError{Err: err}
	}
	defer response.Body.Close()
	data, err := io.ReadAll(response.Body)
	if err != nil {
		return response.StatusCode, nil, nil, &NetworkError{Err: err}
	}
	return response.StatusCode, data, response.Header, nil
}

func (c *Client) Redirect(path string) (string, int, []byte, error) {
	if !c.Configured() {
		return "", 0, nil, ErrNotConfigured
	}
	request, err := http.NewRequest(http.MethodGet, c.BaseURL+path, nil)
	if err != nil {
		return "", 0, nil, err
	}
	request.Header.Set("apikey", c.AnonKey)
	client := *c.HTTP
	client.CheckRedirect = func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }
	response, err := client.Do(request)
	if err != nil {
		return "", 0, nil, &NetworkError{Err: err}
	}
	defer response.Body.Close()
	data, err := io.ReadAll(response.Body)
	if err != nil {
		return "", response.StatusCode, nil, &NetworkError{Err: err}
	}
	return response.Header.Get("Location"), response.StatusCode, data, nil
}

func (c *Client) DoJSON(method, path string, body any, extraHeaders map[string]string) (int, []byte, error) {
	var payload []byte
	if body != nil {
		encoded, err := json.Marshal(body)
		if err != nil {
			return 0, nil, err
		}
		payload = encoded
	}
	headers := map[string]string{"Content-Type": "application/json"}
	for key, value := range extraHeaders {
		headers[key] = value
	}
	return c.do(method, path, payload, headers)
}

func (c *Client) Select(table, query string) ([]byte, error) {
	path := "/rest/v1/" + table
	if query != "" {
		path += "?" + query
	}
	status, data, err := c.do(http.MethodGet, path, nil, map[string]string{"Accept": "application/json"})
	if err != nil {
		return nil, err
	}
	if status < 200 || status > 299 {
		return nil, &RestError{Status: status, Body: string(data)}
	}
	return data, nil
}

func (c *Client) Insert(table string, row any) error {
	status, data, err := c.DoJSON(http.MethodPost, "/rest/v1/"+table, row, map[string]string{"Prefer": "return=minimal"})
	if err != nil {
		return err
	}
	if status < 200 || status > 299 {
		return &RestError{Status: status, Body: string(data)}
	}
	return nil
}

func (c *Client) Upsert(table string, row any, onConflict string) error {
	path := "/rest/v1/" + table
	if onConflict != "" {
		path += "?on_conflict=" + url.QueryEscape(onConflict)
	}
	status, data, err := c.DoJSON(http.MethodPost, path, row, map[string]string{
		"Prefer": "resolution=merge-duplicates,return=minimal",
	})
	if err != nil {
		return err
	}
	if status < 200 || status > 299 {
		return &RestError{Status: status, Body: string(data)}
	}
	return nil
}

func (c *Client) Update(table, query string, values any) error {
	path := "/rest/v1/" + table
	if query != "" {
		path += "?" + query
	}
	status, data, err := c.DoJSON(http.MethodPatch, path, values, map[string]string{"Prefer": "return=minimal"})
	if err != nil {
		return err
	}
	if status < 200 || status > 299 {
		return &RestError{Status: status, Body: string(data)}
	}
	return nil
}

func (c *Client) Delete(table, query string) error {
	path := "/rest/v1/" + table
	if query != "" {
		path += "?" + query
	}
	status, data, err := c.do(http.MethodDelete, path, nil, map[string]string{"Prefer": "return=minimal"})
	if err != nil {
		return err
	}
	if status < 200 || status > 299 {
		return &RestError{Status: status, Body: string(data)}
	}
	return nil
}

func (c *Client) InvokeFunction(name string, body any, headers map[string]string) (int, []byte, error) {
	status, data, _, err := c.InvokeFunctionWithHeader(name, body, headers)
	return status, data, err
}

func (c *Client) InvokeFunctionWithHeader(name string, body any, headers map[string]string) (int, []byte, http.Header, error) {
	var payload []byte
	if body != nil {
		encoded, err := json.Marshal(body)
		if err != nil {
			return 0, nil, nil, err
		}
		payload = encoded
	}
	merged := map[string]string{"Content-Type": "application/json"}
	for key, value := range headers {
		merged[key] = value
	}
	return c.doWithHeader(http.MethodPost, "/functions/v1/"+name, payload, merged)
}

func (c *Client) StorageUpload(bucket, objectPath string, data []byte, upsert bool) error {
	headers := map[string]string{"Content-Type": "application/octet-stream"}
	if upsert {
		headers["x-upsert"] = "true"
	}
	status, body, err := c.do(http.MethodPost, "/storage/v1/object/"+bucket+"/"+objectPath, data, headers)
	if err != nil {
		return err
	}
	if status < 200 || status > 299 {
		return &RestError{Status: status, Body: string(body)}
	}
	return nil
}

func (c *Client) StorageDownload(bucket, objectPath string) ([]byte, error) {
	status, body, err := c.do(http.MethodGet, "/storage/v1/object/authenticated/"+bucket+"/"+objectPath, nil, nil)
	if err != nil {
		return nil, err
	}
	if status < 200 || status > 299 {
		return nil, &RestError{Status: status, Body: string(body)}
	}
	return body, nil
}

func (c *Client) StorageDelete(bucket, objectPath string) error {
	status, body, err := c.do(http.MethodDelete, "/storage/v1/object/"+bucket+"/"+objectPath, nil, nil)
	if err != nil {
		return err
	}
	if status < 200 || status > 299 {
		return &RestError{Status: status, Body: string(body)}
	}
	return nil
}

var ErrNotConfigured = errors.New("Sync is not set up on this device. Tipot has no server address or key.")

type NetworkError struct {
	Err error
}

func (e *NetworkError) Error() string {
	return "Could not reach the server. Check your internet connection."
}

func (e *NetworkError) Unwrap() error {
	return e.Err
}

type RestError struct {
	Status int
	Body   string
}

func (e *RestError) Error() string {
	return fmt.Sprintf("supabase request failed (%d): %s", e.Status, e.Body)
}

func IsNotFound(err error) bool {
	rest, ok := err.(*RestError)
	return ok && rest.Status == 404
}
