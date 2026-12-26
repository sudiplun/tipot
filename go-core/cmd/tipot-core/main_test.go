package main

import (
	"os"
	"path/filepath"
	"testing"
)

func writeEnv(t *testing.T, dir, contents string) {
	t.Helper()
	if err := os.MkdirAll(dir, 0o700); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(dir, ".env"), []byte(contents), 0o600); err != nil {
		t.Fatal(err)
	}
}

func TestLoadDotEnvReadsUserConfig(t *testing.T) {
	root := t.TempDir()
	config := filepath.Join(root, "config")
	work := filepath.Join(root, "a", "b", "c", "d")
	t.Setenv("XDG_CONFIG_HOME", config)
	if err := os.MkdirAll(work, 0o700); err != nil {
		t.Fatal(err)
	}
	t.Chdir(work)
	writeEnv(t, filepath.Join(config, "tipot"), "SUPABASE_URL=https://config.example\nSUPABASE_KEY='config-key'\n")
	values := loadDotEnv()
	if values["SUPABASE_URL"] != "https://config.example" || values["SUPABASE_KEY"] != "config-key" {
		t.Fatalf("config values = %v", values)
	}
	writeEnv(t, work, "SUPABASE_URL=https://project.example\n")
	values = loadDotEnv()
	if values["SUPABASE_URL"] != "https://project.example" || values["SUPABASE_KEY"] != "config-key" {
		t.Fatalf("merged values = %v", values)
	}
}
