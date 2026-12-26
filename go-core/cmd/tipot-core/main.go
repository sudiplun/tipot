package main

import (
	"bufio"
	"context"
	"flag"
	"fmt"
	"log"
	"net/http"
	"os"
	"os/signal"
	"path/filepath"
	"strconv"
	"strings"
	"syscall"
	"time"

	"github.com/sudiplun/tipot-core/server"
)

func readDotEnv(path string, values map[string]string) bool {
	file, err := os.Open(path)
	if err != nil {
		return false
	}
	defer file.Close()
	scanner := bufio.NewScanner(file)
	for scanner.Scan() {
		line := strings.TrimSpace(scanner.Text())
		if line == "" || strings.HasPrefix(line, "#") {
			continue
		}
		if idx := strings.Index(line, "="); idx > 0 {
			key := strings.TrimSpace(line[:idx])
			value := strings.TrimSpace(line[idx+1:])
			values[key] = strings.Trim(value, "\"'")
		}
	}
	return true
}

func loadDotEnv() map[string]string {
	values := map[string]string{}
	if base, err := os.UserConfigDir(); err == nil {
		readDotEnv(filepath.Join(base, "tipot", ".env"), values)
	}
	dir, err := os.Getwd()
	if err != nil {
		return values
	}
	for i := 0; i < 4; i++ {
		if readDotEnv(filepath.Join(dir, ".env"), values) {
			break
		}
		parent := filepath.Dir(dir)
		if parent == dir {
			break
		}
		dir = parent
	}
	return values
}

func envValue(name string, fileValues map[string]string) string {
	if value := os.Getenv(name); value != "" {
		return value
	}
	return fileValues[name]
}

func defaultAddr() string {
	port := strings.TrimSpace(envValue("PORT", loadDotEnv()))
	if n, err := strconv.Atoi(port); err != nil || n < 1 || n > 65535 {
		port = "8787"
	}
	return "127.0.0.1:" + port
}

func defaultStateDir() string {
	if base := strings.TrimSpace(os.Getenv("XDG_STATE_HOME")); base != "" {
		return filepath.Join(base, "tipot")
	}
	home, err := os.UserHomeDir()
	if err != nil || home == "" {
		return filepath.Join(".", ".tipot")
	}
	return filepath.Join(home, ".local", "state", "tipot")
}

func defaultDataDir() string {
	if base := strings.TrimSpace(os.Getenv("XDG_DATA_HOME")); base != "" {
		return filepath.Join(base, "tipot")
	}
	home, err := os.UserHomeDir()
	if err != nil || home == "" {
		return filepath.Join(".", ".tipot")
	}
	return filepath.Join(home, ".local", "share", "tipot")
}

func defaultRuntimeDir() string {
	if base := strings.TrimSpace(os.Getenv("XDG_RUNTIME_DIR")); base != "" {
		return filepath.Join(base, "tipot")
	}
	return defaultStateDir()
}

func startCore(dbPath, secureDir, mediaDir string) (*server.Server, error) {
	fileValues := loadDotEnv()
	config := server.Config{
		DBPath:      dbPath,
		SecureDir:   secureDir,
		MediaDir:    mediaDir,
		SupabaseURL: envValue("SUPABASE_URL", fileValues),
		SupabaseKey: envValue("SUPABASE_KEY", fileValues),
	}
	return server.New(config)
}

func runServe(args []string) error {
	fs := flag.NewFlagSet("serve", flag.ExitOnError)
	addr := fs.String("addr", defaultAddr(), "HTTP listen address")
	dbPath := fs.String("db", filepath.Join(defaultDataDir(), "tipot.db"), "SQLite database path")
	secureDir := fs.String("secure-dir", "", "Secure storage directory")
	mediaDir := fs.String("media-dir", "", "Media directory")
	fs.Parse(args)
	if err := os.MkdirAll(filepath.Dir(*dbPath), 0o700); err != nil {
		return fmt.Errorf("create data directory: %w", err)
	}
	core, err := startCore(*dbPath, *secureDir, *mediaDir)
	if err != nil {
		return fmt.Errorf("start core: %w", err)
	}
	defer core.Close()
	defer core.StartAutoSync()()
	log.Printf("tipot-core listening on http://%s", *addr)
	return http.ListenAndServe(*addr, core.Handler())
}

func runSocket(args []string) error {
	fs := flag.NewFlagSet("socket", flag.ExitOnError)
	addr := fs.String("addr", defaultAddr(), "HTTP listen address; empty disables HTTP")
	dbPath := fs.String("db", filepath.Join(defaultDataDir(), "tipot.db"), "SQLite database path")
	secureDir := fs.String("secure-dir", "", "Secure storage directory")
	mediaDir := fs.String("media-dir", "", "Media directory")
	stateDir := defaultStateDir()
	runtimeDir := defaultRuntimeDir()
	socketPath := fs.String("socket", filepath.Join(runtimeDir, "tipot.sock"), "Unix control socket path")
	statusPath := fs.String("status", filepath.Join(stateDir, "sync-status.json"), "Sync status file path")
	fs.Parse(args)
	if err := os.MkdirAll(filepath.Dir(*dbPath), 0o700); err != nil {
		return fmt.Errorf("create data directory: %w", err)
	}
	core, err := startCore(*dbPath, *secureDir, *mediaDir)
	if err != nil {
		return fmt.Errorf("start core: %w", err)
	}
	defer core.Close()
	defer core.StartAutoSync()()
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	httpServer := &http.Server{Addr: *addr, Handler: core.Handler()}
	if *addr != "" {
		go func() {
			log.Printf("tipot-core HTTP on http://%s", *addr)
			if err := httpServer.ListenAndServe(); err != nil && err != http.ErrServerClosed {
				log.Printf("http server: %v", err)
				stop()
			}
		}()
	}
	done := make(chan struct{})
	go func() {
		<-ctx.Done()
		shutdownCtx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		defer cancel()
		_ = httpServer.Shutdown(shutdownCtx)
		close(done)
	}()
	log.Printf("tipot-core control socket on %s", *socketPath)
	err = core.ServeControl(ctx, *socketPath, *statusPath)
	stop()
	<-done
	return err
}

func main() {
	if len(os.Args) < 2 {
		if err := runServe(nil); err != nil {
			log.Fatal(err)
		}
		return
	}
	command := os.Args[1]
	args := os.Args[2:]
	if strings.HasPrefix(command, "-") {
		if command == "-h" || command == "--help" {
			printUsage()
			return
		}
		command = "serve"
		args = os.Args[1:]
	}
	var err error
	switch command {
	case "serve":
		err = runServe(args)
	case "socket":
		err = runSocket(args)
	case "status":
		err = runStatus(args)
	case "sync":
		err = runSync(args)
	case "list":
		err = runList(args)
	case "groups":
		err = runGroups(args)
	case "create":
		err = runCreate(args)
	case "update":
		err = runUpdate(args)
	case "delete":
		err = runDelete(args)
	case "complete":
		err = runComplete(args)
	case "help", "-h", "--help":
		printUsage()
		return
	default:
		printUsage()
		os.Exit(2)
	}
	if err != nil {
		log.Fatal(err)
	}
}

func printUsage() {
	fmt.Println(`Usage: tipot-core [command] [flags]

Commands:
  serve      Start the core HTTP API
  socket     Start the core with a Unix control socket and sync status file
  status     Show sync and sign-in status from a running core
  sync       Trigger a sync on a running core
  list       List text and task notes from a running core
  groups     List active groups from a running core
  create     Create a text or task note
  update     Update note text
  delete     Delete a note
  complete   Mark a task complete or not complete

Run "tipot-core <command> -h" for flags.`)
}
