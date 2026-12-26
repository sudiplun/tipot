package server

import (
	"archive/zip"
	"bufio"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"slices"
	"strings"
	"time"
)

var backupTables = []string{"category", "itemgroup", "item", "setting"}

func (s *Server) backupBaseDir() string {
	return filepath.Dir(s.MediaDir)
}

func (s *Server) handleBackupCreate(w http.ResponseWriter, r *http.Request) {
	baseDir := s.backupBaseDir()
	backupDir := filepath.Join(baseDir, "ntsbackup")
	if err := os.MkdirAll(backupDir, 0o700); err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	zipPath := filepath.Join(baseDir, "ntsbackup_"+time.Now().Format("20060102")+".zip")
	file, err := os.Create(zipPath)
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	archive := zip.NewWriter(file)
	for _, table := range backupTables {
		rows, err := s.backupDumpTable(table)
		if err != nil {
			archive.Close()
			file.Close()
			writeError(w, http.StatusInternalServerError, err)
			return
		}
		entry, err := archive.Create("ntsbackup/" + table + ".txt")
		if err != nil {
			archive.Close()
			file.Close()
			writeError(w, http.StatusInternalServerError, err)
			return
		}
		for _, row := range rows {
			encoded, err := json.Marshal(row)
			if err != nil {
				continue
			}
			if _, err := entry.Write(append(encoded, '\n')); err != nil {
				archive.Close()
				file.Close()
				writeError(w, http.StatusInternalServerError, err)
				return
			}
		}
	}
	mediaDir := filepath.Join(baseDir, "ntsmedia")
	_ = filepath.Walk(mediaDir, func(path string, info os.FileInfo, err error) error {
		if err != nil || info == nil || info.IsDir() {
			return nil
		}
		rel, err := filepath.Rel(baseDir, path)
		if err != nil {
			return nil
		}
		entry, err := archive.Create(filepath.ToSlash(rel))
		if err != nil {
			return nil
		}
		source, err := os.Open(path)
		if err != nil {
			return nil
		}
		_, _ = io.Copy(entry, source)
		source.Close()
		return nil
	})
	if err := archive.Close(); err != nil {
		file.Close()
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	if err := file.Close(); err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]string{"path": zipPath})
}

func (s *Server) backupDumpTable(table string) ([]map[string]any, error) {
	rows, err := s.DB.DB().Query("SELECT * FROM " + table)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	columns, err := rows.Columns()
	if err != nil {
		return nil, err
	}
	out := []map[string]any{}
	for rows.Next() {
		values := make([]any, len(columns))
		pointers := make([]any, len(columns))
		for i := range values {
			pointers[i] = &values[i]
		}
		if err := rows.Scan(pointers...); err != nil {
			return nil, err
		}
		row := map[string]any{}
		for i, column := range columns {
			if data, ok := values[i].([]byte); ok {
				row[column] = string(data)
			} else {
				row[column] = values[i]
			}
		}
		out = append(out, row)
	}
	return out, rows.Err()
}

func (s *Server) handleBackupRestore(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Path string `json:"path"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	if strings.TrimSpace(body.Path) == "" {
		writeError(w, http.StatusBadRequest, errors.New("backup path required"))
		return
	}
	archive, err := zip.OpenReader(body.Path)
	if err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	defer archive.Close()
	if !slices.ContainsFunc(archive.File, func(entry *zip.File) bool {
		return filepath.ToSlash(entry.Name) == "ntsbackup/category.txt"
	}) {
		writeError(w, http.StatusBadRequest, errors.New("this file is not a Tipot backup"))
		return
	}
	baseDir := s.backupBaseDir()
	tableRows := map[string][]map[string]any{}
	for _, entry := range archive.File {
		name := filepath.ToSlash(entry.Name)
		if strings.Contains(name, "..") || strings.HasPrefix(name, "/") {
			continue
		}
		if strings.HasPrefix(name, "ntsbackup/") && strings.HasSuffix(name, ".txt") {
			table := strings.TrimSuffix(strings.TrimPrefix(name, "ntsbackup/"), ".txt")
			reader, err := entry.Open()
			if err != nil {
				writeError(w, http.StatusBadRequest, err)
				return
			}
			scanner := bufio.NewScanner(reader)
			scanner.Buffer(make([]byte, 1024*1024), 16*1024*1024)
			for scanner.Scan() {
				line := strings.TrimSpace(scanner.Text())
				if line == "" {
					continue
				}
				var row map[string]any
				if err := json.Unmarshal([]byte(line), &row); err != nil {
					continue
				}
				tableRows[table] = append(tableRows[table], row)
			}
			reader.Close()
			continue
		}
		target := filepath.Join(baseDir, filepath.FromSlash(name))
		if err := os.MkdirAll(filepath.Dir(target), 0o700); err != nil {
			writeError(w, http.StatusInternalServerError, err)
			return
		}
		reader, err := entry.Open()
		if err != nil {
			writeError(w, http.StatusBadRequest, err)
			return
		}
		data, err := io.ReadAll(reader)
		reader.Close()
		if err != nil {
			writeError(w, http.StatusBadRequest, err)
			return
		}
		if err := os.WriteFile(target, data, 0o600); err != nil {
			writeError(w, http.StatusInternalServerError, err)
			return
		}
	}
	tx, err := s.DB.DB().Begin()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	defer tx.Rollback()
	for _, table := range []string{"itemfile", "item", "itemgroup", "category", "setting"} {
		if _, err := tx.Exec("DELETE FROM " + table); err != nil {
			writeError(w, http.StatusInternalServerError, err)
			return
		}
	}
	for _, table := range backupTables {
		for _, row := range tableRows[table] {
			columns := make([]string, 0, len(row))
			values := make([]any, 0, len(row))
			placeholders := make([]string, 0, len(row))
			for column, value := range row {
				columns = append(columns, column)
				values = append(values, value)
				placeholders = append(placeholders, "?")
			}
			if len(columns) == 0 {
				continue
			}
			query := "INSERT INTO " + table + "(" + strings.Join(columns, ", ") + ") VALUES (" + strings.Join(placeholders, ", ") + ")"
			if _, err := tx.Exec(query, values...); err != nil {
				writeError(w, http.StatusBadRequest, err)
				return
			}
		}
	}
	if err := tx.Commit(); err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	_, _ = s.DB.DB().Exec("DELETE FROM change")
	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}
