package server

import (
	"crypto/rand"
	"errors"
	"html/template"
	"net"
	"net/http"
	"sync"
	"time"

	"github.com/sudiplun/tipot-core/auth"
)

const googleWait = 10 * time.Minute

type googleSignIn struct {
	mu       sync.Mutex
	id       string
	verifier string
	expires  time.Time
	outcome  *auth.AuthOutcome
}

func (g *googleSignIn) start(id, verifier string) {
	g.mu.Lock()
	defer g.mu.Unlock()
	g.id = id
	g.verifier = verifier
	g.expires = time.Now().Add(googleWait)
	g.outcome = nil
}

func (g *googleSignIn) take(id string) (string, bool) {
	g.mu.Lock()
	defer g.mu.Unlock()
	if g.id == "" || g.id != id || g.verifier == "" || time.Now().After(g.expires) {
		return "", false
	}
	verifier := g.verifier
	g.verifier = ""
	return verifier, true
}

func (g *googleSignIn) finish(id string, outcome auth.AuthOutcome) {
	g.mu.Lock()
	defer g.mu.Unlock()
	if g.id == id {
		g.outcome = &outcome
	}
}

func (g *googleSignIn) cancel() {
	g.mu.Lock()
	defer g.mu.Unlock()
	g.id = ""
	g.verifier = ""
	g.outcome = nil
}

func (g *googleSignIn) status() (string, *auth.AuthOutcome) {
	g.mu.Lock()
	defer g.mu.Unlock()
	switch {
	case g.id == "":
		return "none", nil
	case g.outcome != nil:
		return "done", g.outcome
	case time.Now().After(g.expires):
		return "none", nil
	}
	return "waiting", nil
}

var googlePage = template.Must(template.New("google").Parse(`<!DOCTYPE html>
<html lang="en">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width">
<meta name="color-scheme" content="light dark">
<title>Tipot</title>
<style>body{font:16px system-ui;max-width:28rem;margin:20vh auto;padding:0 1rem;text-align:center}</style>
<h1>{{.Title}}</h1>
<p>{{.Text}}</p>
</html>
`))

func writeGooglePage(w http.ResponseWriter, status int, title, text string) {
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	w.Header().Set("Cache-Control", "no-store")
	w.Header().Set("Referrer-Policy", "no-referrer")
	w.WriteHeader(status)
	_ = googlePage.Execute(w, map[string]string{"Title": title, "Text": text})
}

func loopbackPort(r *http.Request) (string, error) {
	address, ok := r.Context().Value(http.LocalAddrContextKey).(net.Addr)
	if !ok {
		return "", errors.New("the core address is unknown")
	}
	_, port, err := net.SplitHostPort(address.String())
	return port, err
}

func (s *Server) handleGoogleStart(w http.ResponseWriter, r *http.Request) {
	port, err := loopbackPort(r)
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	id, verifier := rand.Text(), rand.Text()+rand.Text()
	address, err := s.Gateway.GoogleSignInURL("http://127.0.0.1:"+port+"/v1/auth/google/callback/"+id, verifier)
	if err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	s.google.start(id, verifier)
	writeJSON(w, http.StatusOK, map[string]string{"url": address})
}

func (s *Server) handleGoogleCallback(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	verifier, ok := s.google.take(id)
	if !ok {
		writeGooglePage(w, http.StatusBadRequest, "This sign-in has expired", "Go back to Tipot and try again.")
		return
	}
	query := r.URL.Query()
	outcome := auth.AuthFailed("Google sign-in was cancelled.")
	if reason := query.Get("error_description"); reason != "" && query.Get("error") != "access_denied" {
		outcome = auth.AuthFailed(reason)
	}
	if code := query.Get("code"); code != "" {
		resume := s.pauseSync()
		outcome = s.Account.SignInWithCode(code, verifier)
		resume()
	}
	s.google.finish(id, outcome)
	if outcome.Kind != auth.AuthSuccess.Kind {
		writeGooglePage(w, http.StatusBadRequest, "Tipot could not sign you in", outcome.Reason)
		return
	}
	writeGooglePage(w, http.StatusOK, "You are signed in", "Close this tab and go back to Tipot.")
}

func (s *Server) handleGoogleStatus(w http.ResponseWriter, r *http.Request) {
	state, outcome := s.google.status()
	answer := map[string]any{"state": state}
	if outcome != nil {
		answer["outcome"] = outcome
	}
	writeJSON(w, http.StatusOK, answer)
}

func (s *Server) handleGoogleCancel(w http.ResponseWriter, r *http.Request) {
	s.google.cancel()
	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}
