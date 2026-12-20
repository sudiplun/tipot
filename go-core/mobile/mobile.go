package mobile

import (
	"net"
	"net/http"
	"sync"

	"github.com/sudiplun/tipot-core/server"
)

var (
	mu         sync.Mutex
	core       *server.Server
	httpServer *http.Server
)

func StartCore(dbPath, secureDir, mediaDir, supabaseURL, supabaseKey, addr string) error {
	mu.Lock()
	defer mu.Unlock()
	if core != nil {
		return nil
	}
	opened, err := server.New(server.Config{
		DBPath:      dbPath,
		SecureDir:   secureDir,
		MediaDir:    mediaDir,
		SupabaseURL: supabaseURL,
		SupabaseKey: supabaseKey,
	})
	if err != nil {
		return err
	}
	if _, err := opened.Notes.SeedDefaults(); err != nil {
		opened.Close()
		return err
	}
	listener, err := net.Listen("tcp", addr)
	if err != nil {
		opened.Close()
		return err
	}
	httpSrv := &http.Server{Handler: opened.Handler()}
	go func() {
		_ = httpSrv.Serve(listener)
	}()
	core = opened
	httpServer = httpSrv
	return nil
}

func StopCore() error {
	mu.Lock()
	defer mu.Unlock()
	var err error
	if httpServer != nil {
		err = httpServer.Close()
		httpServer = nil
	}
	if core != nil {
		if closeErr := core.Close(); err == nil {
			err = closeErr
		}
		core = nil
	}
	return err
}
