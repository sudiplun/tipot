package server

import (
	"bytes"
	"crypto/rand"
	"encoding/hex"
	"encoding/json"
	"errors"
	"image"
	"image/jpeg"
	_ "image/png"
	"io"
	"mime"
	"net/http"
	"os"
	"path/filepath"
	"strings"
)

func writeNoteRow(w http.ResponseWriter, row map[string]any, err error) {
	if err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	if row == nil {
		writeError(w, http.StatusNotFound, errors.New("not found"))
		return
	}
	writeJSON(w, http.StatusOK, row)
}

func writeNoteRows(w http.ResponseWriter, rows []map[string]any, err error) {
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	writeJSON(w, http.StatusOK, rows)
}

func (s *Server) handleCategories(w http.ResponseWriter, r *http.Request) {
	_ = s.Notes.PurgeTrash()
	rows, err := s.Notes.Categories()
	writeNoteRows(w, rows, err)
}

func (s *Server) handleCreateCategory(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Title string `json:"title"`
		Color string `json:"color"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	row, err := s.Notes.CreateCategory(body.Title, body.Color)
	writeNoteRow(w, row, err)
}

func (s *Server) handleUpdateCategory(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Title string `json:"title"`
		Color string `json:"color"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	row, err := s.Notes.UpdateCategory(r.PathValue("id"), body.Title, body.Color)
	writeNoteRow(w, row, err)
}

func (s *Server) handleArchiveCategory(w http.ResponseWriter, r *http.Request) {
	row, err := s.Notes.ArchiveCategory(r.PathValue("id"))
	writeNoteRow(w, row, err)
}

func (s *Server) handleRestoreCategory(w http.ResponseWriter, r *http.Request) {
	row, err := s.Notes.RestoreCategory(r.PathValue("id"))
	writeNoteRow(w, row, err)
}

func (s *Server) handleTrashCategory(w http.ResponseWriter, r *http.Request) {
	row, err := s.Notes.TrashCategory(r.PathValue("id"))
	writeNoteRow(w, row, err)
}

func (s *Server) handleUntrashCategory(w http.ResponseWriter, r *http.Request) {
	row, err := s.Notes.UntrashCategory(r.PathValue("id"))
	writeNoteRow(w, row, err)
}

func (s *Server) handleDeleteCategory(w http.ResponseWriter, r *http.Request) {
	deleted, err := s.Notes.DeleteCategoryCascade(r.PathValue("id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	if !deleted {
		writeError(w, http.StatusNotFound, errors.New("not found"))
		return
	}
	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}

func (s *Server) handleGroups(w http.ResponseWriter, r *http.Request) {
	categoryID := r.URL.Query().Get("category_id")
	var rows []map[string]any
	var err error
	if categoryID == "" {
		rows, err = s.Notes.DndGroups()
	} else {
		rows, err = s.Notes.Groups(categoryID)
	}
	writeNoteRows(w, rows, err)
}

func (s *Server) handleCreateGroup(w http.ResponseWriter, r *http.Request) {
	var body struct {
		CategoryID string `json:"categoryId"`
		Title      string `json:"title"`
		Color      string `json:"color"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	row, err := s.Notes.CreateGroup(body.CategoryID, body.Title, body.Color)
	writeNoteRow(w, row, err)
}

func (s *Server) handleUpdateGroup(w http.ResponseWriter, r *http.Request) {
	var body struct {
		CategoryID string  `json:"categoryId"`
		Title      string  `json:"title"`
		Color      string  `json:"color"`
		Data       *string `json:"data"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	row, err := s.Notes.UpdateGroup(r.PathValue("id"), body.Title, body.CategoryID, body.Color, body.Data)
	writeNoteRow(w, row, err)
}

func (s *Server) handleArchiveGroup(w http.ResponseWriter, r *http.Request) {
	row, err := s.Notes.ArchiveGroup(r.PathValue("id"))
	writeNoteRow(w, row, err)
}

func (s *Server) handleRestoreGroup(w http.ResponseWriter, r *http.Request) {
	row, err := s.Notes.RestoreGroup(r.PathValue("id"))
	writeNoteRow(w, row, err)
}

func (s *Server) handleTrashGroup(w http.ResponseWriter, r *http.Request) {
	row, err := s.Notes.TrashGroup(r.PathValue("id"))
	writeNoteRow(w, row, err)
}

func (s *Server) handleUntrashGroup(w http.ResponseWriter, r *http.Request) {
	row, err := s.Notes.UntrashGroup(r.PathValue("id"))
	writeNoteRow(w, row, err)
}

func (s *Server) handleDeleteGroup(w http.ResponseWriter, r *http.Request) {
	deleted, err := s.Notes.DeleteGroupCascade(r.PathValue("id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	if !deleted {
		writeError(w, http.StatusNotFound, errors.New("not found"))
		return
	}
	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}

func (s *Server) handleItems(w http.ResponseWriter, r *http.Request) {
	groupID := r.URL.Query().Get("group_id")
	if groupID == "" {
		writeError(w, http.StatusBadRequest, errors.New("group_id required"))
		return
	}
	rows, err := s.Notes.Items(groupID)
	writeNoteRows(w, rows, err)
}

func (s *Server) handlePreviews(w http.ResponseWriter, r *http.Request) {
	rows, err := s.Notes.PreviewItems()
	writeNoteRows(w, rows, err)
}

func (s *Server) handleCreateItem(w http.ResponseWriter, r *http.Request) {
	var body struct {
		GroupID string         `json:"groupId"`
		Text    string         `json:"text"`
		Type    int            `json:"type"`
		Data    string         `json:"data"`
		ReplyTo map[string]any `json:"replyTo"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	row, err := s.Notes.CreateItemFull(body.GroupID, body.Text, body.Type, body.Data, body.ReplyTo)
	writeNoteRow(w, row, err)
}

func (s *Server) handleUpdateItem(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Text    *string `json:"text"`
		Data    *string `json:"data"`
		Type    *int    `json:"type"`
		GroupID *string `json:"groupId"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	row, err := s.Notes.UpdateItemFull(r.PathValue("id"), body.Text, body.Data, body.Type, body.GroupID)
	writeNoteRow(w, row, err)
}

func (s *Server) handleSetItemType(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Type int `json:"type"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	row, err := s.Notes.SetItemType(r.PathValue("id"), body.Type)
	writeNoteRow(w, row, err)
}

func (s *Server) handleMoveItem(w http.ResponseWriter, r *http.Request) {
	var body struct {
		GroupID string `json:"groupId"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	row, err := s.Notes.MoveItem(r.PathValue("id"), body.GroupID)
	writeNoteRow(w, row, err)
}

func (s *Server) handleRecentNotes(w http.ResponseWriter, r *http.Request) {
	rows, err := s.Notes.RecentItems(100)
	writeNoteRows(w, rows, err)
}

func (s *Server) handleDndCategory(w http.ResponseWriter, r *http.Request) {
	id, err := s.Notes.DndCategoryID()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]string{"id": id})
}

func (s *Server) handleReorder(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Kind string   `json:"kind"`
		IDs  []string `json:"ids"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	if err := s.Notes.Reorder(body.Kind, body.IDs); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}

func randomMediaName(original string) string {
	buf := make([]byte, 8)
	_, _ = rand.Read(buf)
	ext := strings.ToLower(filepath.Ext(original))
	if len(ext) > 10 {
		ext = ""
	}
	return hex.EncodeToString(buf) + ext
}

func imageThumbnail(data []byte) ([]byte, *float64) {
	source, _, err := image.Decode(bytes.NewReader(data))
	if err != nil {
		return nil, nil
	}
	bounds := source.Bounds()
	width := bounds.Dx()
	height := bounds.Dy()
	if width <= 0 || height <= 0 {
		return nil, nil
	}
	aspect := float64(width) / float64(height)
	const longest = 320
	scale := 1.0
	if width > longest || height > longest {
		if width >= height {
			scale = float64(longest) / float64(width)
		} else {
			scale = float64(longest) / float64(height)
		}
	}
	targetWidth := int(float64(width) * scale)
	targetHeight := int(float64(height) * scale)
	if targetWidth < 1 {
		targetWidth = 1
	}
	if targetHeight < 1 {
		targetHeight = 1
	}
	thumb := image.NewRGBA(image.Rect(0, 0, targetWidth, targetHeight))
	for y := 0; y < targetHeight; y++ {
		sourceY := bounds.Min.Y + y*height/targetHeight
		for x := 0; x < targetWidth; x++ {
			sourceX := bounds.Min.X + x*width/targetWidth
			thumb.Set(x, y, source.At(sourceX, sourceY))
		}
	}
	var buffer bytes.Buffer
	if err := jpeg.Encode(&buffer, thumb, &jpeg.Options{Quality: 72}); err != nil {
		return nil, nil
	}
	return buffer.Bytes(), &aspect
}

func (s *Server) handleMediaUpload(w http.ResponseWriter, r *http.Request) {
	if err := r.ParseMultipartForm(64 << 20); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	file, header, err := r.FormFile("file")
	if err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	defer file.Close()
	data, err := io.ReadAll(io.LimitReader(file, 50*1024*1024))
	if err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	kind := r.FormValue("kind")
	groupId := r.FormValue("groupId")
	title := r.FormValue("title")
	mimeType := header.Header.Get("Content-Type")
	if mimeType == "" || mimeType == "application/octet-stream" {
		if detected := mime.TypeByExtension(filepath.Ext(header.Filename)); detected != "" {
			mimeType = detected
		} else {
			mimeType = http.DetectContentType(data)
		}
	}
	if idx := strings.Index(mimeType, ";"); idx >= 0 {
		mimeType = strings.TrimSpace(mimeType[:idx])
	}
	fileName := randomMediaName(header.Filename)
	mimeDir := mimeType
	if idx := strings.Index(mimeDir, "/"); idx >= 0 {
		mimeDir = mimeDir[:idx]
	}
	if mimeDir == "" {
		mimeDir = "application"
	}
	dir := filepath.Join(s.MediaDir, mimeDir)
	if err := os.MkdirAll(dir, 0o700); err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	path := filepath.Join(dir, fileName)
	if err := os.WriteFile(path, data, 0o600); err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	if kind == "document" && strings.TrimSpace(title) == "" {
		title = header.Filename
	}
	var replyTo map[string]any
	if raw := r.FormValue("replyTo"); strings.TrimSpace(raw) != "" {
		_ = json.Unmarshal([]byte(raw), &replyTo)
	}
	var thumbnail []byte
	var aspect *float64
	if kind == "image" {
		thumbnail, aspect = imageThumbnail(data)
	}
	row, err := s.Notes.CreateMediaItem(groupId, kind, fileName, mimeType, title, path, int64(len(data)), aspect, "", thumbnail, replyTo)
	writeNoteRow(w, row, err)
}

func (s *Server) handleStarItem(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Starred bool `json:"starred"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	row, err := s.Notes.SetItemStarred(r.PathValue("id"), body.Starred)
	writeNoteRow(w, row, err)
}

func (s *Server) handlePinItem(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Pinned bool `json:"pinned"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	row, err := s.Notes.SetItemPinned(r.PathValue("id"), body.Pinned)
	writeNoteRow(w, row, err)
}

func (s *Server) handleCompleteItem(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Completed bool `json:"completed"`
	}
	if err := decodeBody(r, &body); err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	row, err := s.Notes.SetItemCompleted(r.PathValue("id"), body.Completed)
	writeNoteRow(w, row, err)
}

func (s *Server) handleArchiveItem(w http.ResponseWriter, r *http.Request) {
	row, err := s.Notes.ArchiveItem(r.PathValue("id"))
	writeNoteRow(w, row, err)
}

func (s *Server) handleRestoreItem(w http.ResponseWriter, r *http.Request) {
	row, err := s.Notes.RestoreItem(r.PathValue("id"))
	writeNoteRow(w, row, err)
}

func (s *Server) handleTrashItem(w http.ResponseWriter, r *http.Request) {
	row, err := s.Notes.TrashItem(r.PathValue("id"))
	writeNoteRow(w, row, err)
}

func (s *Server) handleUntrashItem(w http.ResponseWriter, r *http.Request) {
	row, err := s.Notes.UntrashItem(r.PathValue("id"))
	writeNoteRow(w, row, err)
}

func (s *Server) handleDeleteItem(w http.ResponseWriter, r *http.Request) {
	deleted, err := s.Notes.DeleteItem(r.PathValue("id"))
	if err != nil {
		writeError(w, http.StatusBadRequest, err)
		return
	}
	if !deleted {
		writeError(w, http.StatusNotFound, errors.New("not found"))
		return
	}
	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}

func (s *Server) handleSearchNotes(w http.ResponseWriter, r *http.Request) {
	rows, err := s.Notes.Search(r.URL.Query().Get("q"))
	writeNoteRows(w, rows, err)
}

func (s *Server) handleStarredNotes(w http.ResponseWriter, r *http.Request) {
	rows, err := s.Notes.StarredItems()
	writeNoteRows(w, rows, err)
}

func (s *Server) writeCollection(w http.ResponseWriter, categories, groups, items []map[string]any, err error) {
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"categories": categories,
		"groups":     groups,
		"items":      items,
	})
}

func (s *Server) handleArchive(w http.ResponseWriter, r *http.Request) {
	_ = s.Notes.PurgeTrash()
	categories, err := s.Notes.ArchivedCategories()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	groups, err := s.Notes.ArchivedGroups()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	items, err := s.Notes.ArchivedItems()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"categories": categories,
		"groups":     groups,
		"items":      items,
	})
}

func (s *Server) handleTrash(w http.ResponseWriter, r *http.Request) {
	if err := s.Notes.PurgeTrash(); err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	categories, err := s.Notes.TrashedCategories()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	groups, err := s.Notes.TrashedGroups()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	items, err := s.Notes.TrashedItems()
	if err != nil {
		writeError(w, http.StatusInternalServerError, err)
		return
	}
	s.writeCollection(w, categories, groups, items, nil)
}
