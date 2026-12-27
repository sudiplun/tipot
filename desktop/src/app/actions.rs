use std::path::PathBuf;

use gpui::{
    ClipboardEntry, ClipboardItem, Context, Div, Focusable, ImageFormat, PathPromptOptions, Pixels,
    Point, Stateful, Window, prelude::*,
};

use super::*;

impl TipotApp {
    pub(super) fn bind_actions(&self, el: Stateful<Div>, cx: &mut Context<Self>) -> Stateful<Div> {
        el.on_action(
            cx.listener(|app, _: &OpenSearch, window, cx| app.open_view(View::Search, window, cx)),
        )
        .on_action(cx.listener(|app, _: &OpenSettings, window, cx| {
            app.open_view(View::Settings, window, cx)
        }))
        .on_action(cx.listener(|app, _: &NewGroup, _, cx| app.quick_create_group(cx)))
        .on_action(cx.listener(|app, _: &NewCategory, window, cx| {
            app.open_category_dialog(None, window, cx)
        }))
        .on_action(cx.listener(|app, _: &FocusComposer, window, cx| {
            app.open_view(View::Notes, window, cx);
            app.pane = Pane::Content;
            app.focus_draft(window, cx);
        }))
        .on_action(cx.listener(|app, _: &ToggleTaskMode, _, cx| app.toggle_task_mode(cx)))
        .on_action(cx.listener(|app, _: &AttachFiles, window, cx| app.pick_files(window, cx)))
        .on_action(cx.listener(|app, _: &SyncNow, _, cx| app.sync_now(cx)))
        .on_action(
            cx.listener(|app, _: &ShowShortcuts, window, cx| app.toggle_shortcuts(window, cx)),
        )
        .on_action(cx.listener(|app, _: &LockNow, _, cx| app.lock_now(cx)))
        .on_action(cx.listener(|app, _: &Dismiss, window, cx| app.dismiss(window, cx)))
        .on_action(cx.listener(|app, _: &PreviousGroup, window, cx| app.step_group(-1, window, cx)))
        .on_action(cx.listener(|app, _: &NextGroup, window, cx| app.step_group(1, window, cx)))
        .on_action(cx.listener(|app, _: &FocusNext, window, cx| app.step_focus(true, window, cx)))
        .on_action(
            cx.listener(|app, _: &FocusPrevious, window, cx| app.step_focus(false, window, cx)),
        )
    }

    pub(super) fn bind_lock_actions(
        &self,
        el: Stateful<Div>,
        cx: &mut Context<Self>,
    ) -> Stateful<Div> {
        el.on_action(cx.listener(|app, _: &Dismiss, window, cx| {
            if app.dialog.is_some() {
                app.close_dialog(window, cx);
            }
        }))
        .on_action(cx.listener(|app, _: &FocusNext, window, cx| app.step_focus(true, window, cx)))
        .on_action(
            cx.listener(|app, _: &FocusPrevious, window, cx| app.step_focus(false, window, cx)),
        )
    }

    pub(super) fn bind_note_actions(
        &self,
        el: Stateful<Div>,
        cx: &mut Context<Self>,
    ) -> Stateful<Div> {
        el.on_action(cx.listener(|app, _: &NoteUp, window, cx| app.step_note(-1, window, cx)))
            .on_action(cx.listener(|app, _: &NoteDown, window, cx| app.step_note(1, window, cx)))
            .on_action(cx.listener(|app, _: &NoteEdit, window, cx| {
                if let Some(id) = app.single_note() {
                    app.edit_note(id, window, cx);
                }
            }))
            .on_action(cx.listener(|app, _: &NoteReply, window, cx| {
                if matches!(app.view, View::Archive | View::Trash) {
                    app.restore_selected(cx);
                } else if let Some(id) = app.single_note() {
                    app.reply_note(id, window, cx);
                }
            }))
            .on_action(cx.listener(|app, _: &NoteCopy, _, cx| {
                app.copy_notes(app.selected_notes.clone(), cx)
            }))
            .on_action(cx.listener(|app, _: &NoteStar, _, cx| {
                app.toggle_star(app.selected_notes.clone(), cx)
            }))
            .on_action(
                cx.listener(|app, _: &NotePin, _, cx| {
                    app.toggle_pin(app.selected_notes.clone(), cx)
                }),
            )
            .on_action(cx.listener(|app, _: &NoteMove, window, cx| {
                app.open_move_dialog(app.selected_notes.clone(), window, cx)
            }))
            .on_action(cx.listener(|app, _: &NoteComplete, _, cx| {
                if let Some(id) = app.single_note() {
                    app.toggle_complete(id, cx);
                }
            }))
            .on_action(cx.listener(|app, _: &NoteTrash, window, cx| {
                if let Some((kind, id)) = app.selected_stored.clone() {
                    app.remove_stored(kind, id, window, cx);
                } else {
                    app.remove_notes(app.selected_notes.clone(), window, cx);
                }
            }))
            .on_action(cx.listener(|app, _: &NoteSelectAll, _, cx| {
                app.selected_stored = None;
                app.selected_notes = app
                    .rows
                    .iter()
                    .filter_map(|row| match row {
                        Row::Note(item) => Some(item.id.clone()),
                        _ => None,
                    })
                    .collect();
                cx.notify();
            }))
    }

    fn step_focus(&self, forward: bool, window: &mut Window, cx: &mut Context<Self>) {
        for _ in 0..1000 {
            if forward {
                window.focus_next(cx);
            } else {
                window.focus_prev(cx);
            }
            if self.dialog.is_none() || self.dialog_area.contains_focused(window, cx) {
                break;
            }
        }
    }

    fn restore_selected(&mut self, cx: &mut Context<Self>) {
        let action = if self.view == View::Trash {
            "untrash"
        } else {
            "restore"
        };
        match self.selected_stored.clone() {
            Some((kind, id)) => self.change_state(kind, vec![id], action, cx),
            None => self.change_state(Kind::Items, self.selected_notes.clone(), action, cx),
        }
    }

    pub(super) fn remove_stored(
        &mut self,
        kind: Kind,
        id: String,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        if self.view == View::Trash {
            self.confirm_delete(kind, vec![id], window, cx);
        } else {
            self.change_state(kind, vec![id], "trash", cx);
        }
    }

    pub(super) fn click_stored(
        &mut self,
        kind: Kind,
        id: String,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        window.focus(&self.list_focus, cx);
        self.selected_notes.clear();
        let row = Some((kind, id));
        self.selected_stored = if self.selected_stored == row {
            None
        } else {
            row
        };
        cx.notify();
    }

    pub(super) fn focus_draft(&self, window: &mut Window, cx: &mut Context<Self>) {
        let handle = self.inputs.draft.read(cx).focus_handle(cx);
        window.focus(&handle, cx);
    }

    fn mutate(
        &self,
        cx: &mut Context<Self>,
        work: impl FnOnce(&str) -> Result<(), String> + Send + 'static,
        done: impl FnOnce(&mut Self, &mut Context<Self>) + 'static,
    ) {
        self.background(cx, work, move |app, result, cx| {
            match result {
                Ok(()) => done(app, cx),
                Err(error) => app.fail(error, cx),
            }
            app.refresh(cx);
        });
    }

    pub(super) fn open_view(&mut self, view: View, window: &mut Window, cx: &mut Context<Self>) {
        self.menu = None;
        self.pane = if view == View::Notes {
            Pane::Groups
        } else {
            Pane::Content
        };
        if self.view != view {
            self.view = view;
            self.selected_notes.clear();
            self.selected_stored = None;
            self.account_error = None;
            self.account_info = None;
            self.show_access_key = false;
            if matches!(view, View::Settings | View::Account) {
                self.load_account(cx);
            }
            self.refresh(cx);
        }
        match view {
            View::Search => {
                let handle = self.inputs.search.read(cx).focus_handle(cx);
                window.focus(&handle, cx);
            }
            View::Notes => self.focus_draft(window, cx),
            View::Settings | View::Account => window.focus(&self.root_focus, cx),
            _ => window.focus(&self.list_focus, cx),
        }
        cx.notify();
    }

    pub(super) fn dismiss(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        if self.menu.take().is_some() {
        } else if self.dialog.is_some() {
            self.close_dialog(window, cx);
        } else if self.editing.is_some() || self.reply_to.is_some() {
            self.cancel_compose(cx);
        } else if self.selected_stored.take().is_some() {
        } else if !self.selected_notes.is_empty() {
            self.selected_notes.clear();
            if self.view == View::Notes {
                self.focus_draft(window, cx);
            }
        } else if self.window_layout == WindowLayout::Narrow {
            self.step_back(window, cx);
        } else if self.view != View::Notes {
            self.open_view(View::Notes, window, cx);
        } else {
            self.toast = None;
        }
        cx.notify();
    }

    pub(super) fn step_back(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        self.pane = match (self.pane, self.view) {
            (Pane::Content, View::Notes) => Pane::Groups,
            _ => Pane::Nav,
        };
        window.focus(&self.root_focus, cx);
        cx.notify();
    }

    pub(super) fn select_category(
        &mut self,
        id: Option<String>,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        let first = match &id {
            None => self.library.loose_groups.first(),
            Some(id) => self
                .library
                .groups
                .iter()
                .find(|group| &group.category_id == id),
        }
        .map(|group| group.id.clone());
        let changed = self.selected_category != id;
        self.selected_category = id;
        if changed {
            self.switch_group(first, cx);
        }
        self.open_view(View::Notes, window, cx);
        self.refresh(cx);
    }

    fn switch_group(&mut self, id: Option<String>, cx: &mut Context<Self>) {
        if self.selected_group == id {
            return;
        }
        self.cancel_compose(cx);
        let text = self.inputs.draft.read(cx).value().to_string();
        if let Some(previous) = self.selected_group.clone() {
            if text.trim().is_empty() {
                self.drafts.remove(&previous);
            } else {
                self.drafts.insert(previous, text);
            }
        }
        let draft = id
            .as_ref()
            .and_then(|id| self.drafts.get(id).cloned())
            .unwrap_or_default();
        self.inputs
            .draft
            .update(cx, |input, cx| input.set_text(draft, cx));
        self.selected_notes.clear();
        if let Some(id) = &id {
            self.save_preference("desktop_last_group", id.clone(), cx);
        }
        self.selected_group = id;
    }

    pub(super) fn select_group(&mut self, id: String, window: &mut Window, cx: &mut Context<Self>) {
        self.switch_group(Some(id), cx);
        self.pane = Pane::Content;
        self.focus_draft(window, cx);
        self.refresh(cx);
        cx.notify();
    }

    fn step_group(&mut self, direction: isize, window: &mut Window, cx: &mut Context<Self>) {
        if self.view != View::Notes {
            return;
        }
        let groups = self.visible_groups();
        let current = groups
            .iter()
            .position(|group| Some(&group.id) == self.selected_group.as_ref());
        let Some(target) = current.and_then(|index| index.checked_add_signed(direction)) else {
            return;
        };
        if let Some(group) = groups.get(target) {
            self.select_group(group.id.clone(), window, cx);
        }
    }

    pub(super) fn open_in_group(&mut self, id: &str, window: &mut Window, cx: &mut Context<Self>) {
        let Some(group_id) = self.item(id).map(|item| item.group_id.clone()) else {
            return;
        };
        let Some(category_id) = self.group(&group_id).map(|group| group.category_id.clone()) else {
            self.fail("The group of this note is archived or in the trash", cx);
            return;
        };
        self.selected_category = self
            .category(&category_id)
            .map(|category| category.id.clone());
        self.switch_group(Some(group_id), cx);
        self.pending_reveal = Some(id.to_string());
        self.open_view(View::Notes, window, cx);
        self.pane = Pane::Content;
        window.focus(&self.list_focus, cx);
    }

    pub(super) fn search_changed(&mut self, _: &mut Window, cx: &mut Context<Self>) {
        self.search_query = self.inputs.search.read(cx).value().to_string();
        self.selected_notes.clear();
        self.refresh(cx);
        cx.notify();
    }

    pub(super) fn single_note(&self) -> Option<String> {
        match self.selected_notes.as_slice() {
            [id] => Some(id.clone()),
            _ => None,
        }
    }

    pub(super) fn click_note(
        &mut self,
        id: String,
        extend: bool,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        window.focus(&self.list_focus, cx);
        self.selected_stored = None;
        if extend {
            if let Some(index) = self.selected_notes.iter().position(|other| other == &id) {
                self.selected_notes.remove(index);
            } else {
                self.selected_notes.push(id);
            }
        } else if self.selected_notes.as_slice() == [id.clone()] {
            self.selected_notes.clear();
        } else {
            self.selected_notes = vec![id];
        }
        cx.notify();
    }

    pub(super) fn select_last_note(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        let last = self.rows.iter().rev().find_map(|row| match row {
            Row::Note(item) => Some(item.id.clone()),
            _ => None,
        });
        if let Some(id) = last {
            self.reveal(&id);
            window.focus(&self.list_focus, cx);
            cx.notify();
        }
    }

    fn step_note(&mut self, direction: isize, window: &mut Window, cx: &mut Context<Self>) {
        let rows: Vec<usize> = (0..self.rows.len())
            .filter(|index| !matches!(self.rows[*index], Row::Day(_) | Row::Section(_)))
            .collect();
        let current = rows.iter().position(|index| match &self.rows[*index] {
            Row::Note(item) => self.selected_notes.last() == Some(&item.id),
            row => self.selected_stored.is_some() && row.stored() == self.selected_stored,
        });
        let target = match current {
            Some(index) => index.checked_add_signed(direction),
            None if direction > 0 => Some(0),
            None => rows.len().checked_sub(1),
        };
        match target.and_then(|index| rows.get(index).copied()) {
            Some(index) => {
                self.list.scroll_to_reveal_item(index);
                self.selected_stored = self.rows[index].stored();
                self.selected_notes = match &self.rows[index] {
                    Row::Note(item) => vec![item.id.clone()],
                    _ => Vec::new(),
                };
            }
            None if direction > 0 && self.view == View::Notes => {
                self.selected_notes.clear();
                self.focus_draft(window, cx);
            }
            None => {}
        }
        cx.notify();
    }

    pub(super) fn toggle_task_mode(&mut self, cx: &mut Context<Self>) {
        self.task_mode = !self.task_mode;
        let placeholder = if self.task_mode {
            "Add task"
        } else {
            "Add note"
        };
        self.inputs
            .draft
            .update(cx, |input, cx| input.set_placeholder(placeholder, cx));
        cx.notify();
    }

    pub(super) fn cancel_compose(&mut self, cx: &mut Context<Self>) {
        self.reply_to = None;
        if self.editing.take().is_some() {
            let draft = std::mem::take(&mut self.stashed_draft);
            self.inputs
                .draft
                .update(cx, |input, cx| input.set_text(draft, cx));
        }
        cx.notify();
    }

    pub(super) fn edit_note(&mut self, id: String, window: &mut Window, cx: &mut Context<Self>) {
        let Some(item) = self.item(&id).cloned() else {
            return;
        };
        if self.view != View::Notes {
            self.open_in_group(&id, window, cx);
            if self.view != View::Notes {
                return;
            }
        }
        if !item.is_editable() {
            if let Some(path) = item.media_path() {
                self.open_file(path, cx);
            }
            return;
        }
        if self.editing.is_none() {
            self.stashed_draft = self.inputs.draft.read(cx).value().to_string();
        }
        self.reply_to = None;
        self.editing = Some(id);
        self.inputs
            .draft
            .update(cx, |input, cx| input.set_text(item.text, cx));
        self.focus_draft(window, cx);
        cx.notify();
    }

    pub(super) fn reply_note(&mut self, id: String, window: &mut Window, cx: &mut Context<Self>) {
        let Some(item) = self.item(&id).cloned() else {
            return;
        };
        self.cancel_compose(cx);
        self.reply_to = Some(Reply {
            id,
            text: item.summary(),
            item_type: item.item_type,
        });
        self.selected_notes.clear();
        self.focus_draft(window, cx);
        cx.notify();
    }

    pub(super) fn submit_draft(&mut self, _: &mut Window, cx: &mut Context<Self>) {
        let text = self.inputs.draft.read(cx).value().trim().to_string();
        if text.is_empty() {
            return;
        }
        if let Some(id) = self.editing.clone() {
            let saved = id.clone();
            self.mutate(
                cx,
                move |base| notes::update_text(base, &id, &text).map(|_| ()),
                move |app, cx| {
                    if app.editing.as_ref() == Some(&saved) {
                        app.cancel_compose(cx);
                    }
                },
            );
            return;
        }
        let Some(group_id) = self.selected_group.clone() else {
            self.fail("Create a group first", cx);
            return;
        };
        let item_type = if self.task_mode {
            notes::ITEM_TASK
        } else {
            notes::ITEM_TEXT
        };
        let reply = self.reply_to.take();
        let restore = (text.clone(), reply.clone(), group_id.clone());
        self.inputs
            .draft
            .update(cx, |input, cx| input.set_text("", cx));
        self.list.scroll_to_end();
        self.background(
            cx,
            move |base| notes::create_item(base, &group_id, &text, item_type, reply.as_ref()),
            move |app, result, cx| {
                match result {
                    Ok(_) => app.list.scroll_to_end(),
                    Err(error) => {
                        let (text, reply, group_id) = restore;
                        if app.selected_group.as_ref() != Some(&group_id) {
                            app.drafts.insert(group_id, text);
                        } else if app.inputs.draft.read(cx).value().is_empty() {
                            app.reply_to = reply;
                            app.inputs
                                .draft
                                .update(cx, |input, cx| input.set_text(text, cx));
                        }
                        app.fail(error, cx);
                    }
                }
                app.refresh(cx);
            },
        );
    }

    pub(super) fn attach(&mut self, paths: Vec<PathBuf>, cx: &mut Context<Self>) {
        let Some(group_id) = self.selected_group.clone() else {
            self.fail("Create a group first", cx);
            return;
        };
        for path in paths {
            let group_id = group_id.clone();
            let reply = self.reply_to.take();
            let pasted = path.starts_with(&self.paths.runtime_dir);
            self.uploading += 1;
            self.background(
                cx,
                move |base| {
                    let result = notes::upload_media(base, &group_id, &path, reply.as_ref());
                    if pasted {
                        let _ = std::fs::remove_file(&path);
                    }
                    result
                },
                |app, result, cx| {
                    app.uploading -= 1;
                    match result {
                        Ok(_) => app.list.scroll_to_end(),
                        Err(error) => app.fail(error, cx),
                    }
                    app.refresh(cx);
                },
            );
        }
        cx.notify();
    }

    pub(super) fn pick_files(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        if self.view != View::Notes {
            return;
        }
        self.pick_paths(true, "Attach", window, cx, |app, paths, _, cx| {
            app.attach(paths, cx)
        });
    }

    pub(super) fn pick_paths(
        &mut self,
        multiple: bool,
        prompt: &'static str,
        window: &mut Window,
        cx: &mut Context<Self>,
        done: impl FnOnce(&mut Self, Vec<PathBuf>, &mut Window, &mut Context<Self>) + 'static,
    ) {
        let picked = cx.prompt_for_paths(PathPromptOptions {
            files: true,
            directories: false,
            multiple,
            prompt: Some(prompt.into()),
        });
        cx.spawn_in(window, async move |this, cx| {
            let picked = picked.await;
            let _ = this.update_in(cx, |app, window, cx| match picked {
                Ok(Ok(Some(paths))) => done(app, paths, window, cx),
                Ok(Ok(None)) | Err(_) => {}
                Ok(Err(error)) => app.fail(format!("Could not open the file picker: {error}"), cx),
            });
        })
        .detach();
    }

    pub(super) fn paste_files(&mut self, item: &ClipboardItem, cx: &mut Context<Self>) -> bool {
        if self.editing.is_some() {
            return false;
        }
        let mut paths = Vec::new();
        for entry in item.entries() {
            match entry {
                ClipboardEntry::ExternalPaths(files) => paths.extend_from_slice(files.paths()),
                ClipboardEntry::Image(image) => {
                    let extension = match image.format {
                        ImageFormat::Jpeg => "jpg",
                        ImageFormat::Webp => "webp",
                        ImageFormat::Gif => "gif",
                        ImageFormat::Bmp => "bmp",
                        _ => "png",
                    };
                    let path = self
                        .paths
                        .runtime_dir
                        .join(format!("pasted-{:x}.{extension}", image.id));
                    if let Err(error) = std::fs::write(&path, &image.bytes) {
                        self.fail(format!("Could not paste the image: {error}"), cx);
                        return true;
                    }
                    paths.push(path);
                }
                ClipboardEntry::String(_) => return false,
            }
        }
        if paths.is_empty() {
            return false;
        }
        self.attach(paths, cx);
        true
    }

    pub(super) fn open_file(&mut self, path: String, cx: &mut Context<Self>) {
        let path = PathBuf::from(path);
        if path.exists() {
            cx.open_with_system(&path);
        } else {
            self.fail("The file is not on this device", cx);
        }
    }

    pub(super) fn download(&mut self, item: Item, cx: &mut Context<Self>) {
        let id = item.id.clone();
        if !self.downloading.insert(id.clone()) {
            return;
        }
        self.background(
            cx,
            move |base| notes::download_media(base, &item),
            move |app, result, cx| {
                app.downloading.remove(&id);
                if let Err(error) = result {
                    app.fail(error, cx);
                }
                app.refresh(cx);
            },
        );
        cx.notify();
    }

    pub(super) fn copy_text(&mut self, text: String, cx: &mut Context<Self>) {
        cx.write_to_clipboard(ClipboardItem::new_string(text));
        self.say("Copied to clipboard", None, cx);
    }

    pub(super) fn copy_notes(&mut self, ids: Vec<String>, cx: &mut Context<Self>) {
        let text = self
            .rows
            .iter()
            .filter_map(|row| match row {
                Row::Note(item) if ids.contains(&item.id) => Some(item.copy_text()),
                _ => None,
            })
            .collect::<Vec<_>>()
            .join("\n");
        if !text.is_empty() {
            self.copy_text(text, cx);
        }
    }

    pub(super) fn toggle_complete(&mut self, id: String, cx: &mut Context<Self>) {
        let Some(item) = self.item(&id).filter(|item| item.is_task()) else {
            return;
        };
        let completed = !item.is_done();
        self.mutate(
            cx,
            move |base| notes::set_completed(base, &id, completed).map(|_| ()),
            |_, _| {},
        );
    }

    pub(super) fn toggle_task_type(&mut self, id: String, cx: &mut Context<Self>) {
        let Some(item) = self.item(&id) else {
            return;
        };
        let target = if item.is_task() {
            notes::ITEM_TEXT
        } else {
            notes::ITEM_TASK
        };
        self.mutate(
            cx,
            move |base| notes::set_type(base, &id, target).map(|_| ()),
            |_, _| {},
        );
    }

    pub(super) fn toggle_star(&mut self, ids: Vec<String>, cx: &mut Context<Self>) {
        let starred = ids
            .iter()
            .filter_map(|id| self.item(id))
            .any(|item| item.starred == 0);
        self.mutate(
            cx,
            move |base| {
                ids.iter()
                    .try_for_each(|id| notes::set_starred(base, id, starred).map(|_| ()))
            },
            |_, _| {},
        );
    }

    pub(super) fn toggle_pin(&mut self, ids: Vec<String>, cx: &mut Context<Self>) {
        let pinned = ids
            .iter()
            .filter_map(|id| self.item(id))
            .any(|item| item.pinned == 0);
        self.mutate(
            cx,
            move |base| {
                ids.iter()
                    .try_for_each(|id| notes::set_pinned(base, id, pinned).map(|_| ()))
            },
            |_, _| {},
        );
    }

    pub(super) fn change_state(
        &mut self,
        kind: Kind,
        ids: Vec<String>,
        action: &'static str,
        cx: &mut Context<Self>,
    ) {
        if ids.is_empty() {
            return;
        }
        let noun = kind.noun(ids.len());
        let (text, reverse) = match action {
            "archive" => (format!("{noun} archived"), Some("restore")),
            "trash" => (format!("{noun} moved to trash"), Some("untrash")),
            _ => (format!("{noun} restored"), None),
        };
        let undo = reverse.map(|action| Undo {
            kind,
            ids: ids.clone(),
            action,
        });
        if kind == Kind::Items && self.editing.as_ref().is_some_and(|id| ids.contains(id)) {
            self.cancel_compose(cx);
        }
        self.mutate(
            cx,
            move |base| {
                ids.iter().try_for_each(|id| {
                    notes::change_state(base, kind.path(), id, action).map(|_| ())
                })
            },
            move |app, cx| app.say(text, undo, cx),
        );
    }

    pub(super) fn undo_change(&mut self, undo: Undo, cx: &mut Context<Self>) {
        self.toast = None;
        self.change_state(undo.kind, undo.ids, undo.action, cx);
    }

    pub(super) fn remove_notes(
        &mut self,
        ids: Vec<String>,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        if self.view == View::Trash {
            self.confirm_delete(Kind::Items, ids, window, cx);
        } else {
            self.change_state(Kind::Items, ids, "trash", cx);
        }
    }

    pub(super) fn move_notes(
        &mut self,
        ids: Vec<String>,
        group_id: String,
        cx: &mut Context<Self>,
    ) {
        let title = self
            .group(&group_id)
            .map(|group| group.title.clone())
            .unwrap_or_default();
        let noun = Kind::Items.noun(ids.len());
        self.mutate(
            cx,
            move |base| {
                ids.iter()
                    .try_for_each(|id| notes::move_item(base, id, &group_id).map(|_| ()))
            },
            move |app, cx| app.say(format!("{noun} moved to {title}"), None, cx),
        );
    }

    pub(super) fn move_group_to(
        &mut self,
        id: String,
        category_id: Option<String>,
        cx: &mut Context<Self>,
    ) {
        let Some(group) = self.group(&id).cloned() else {
            return;
        };
        if self
            .category(&group.category_id)
            .map(|category| &category.id)
            == category_id.as_ref()
        {
            return;
        }
        self.mutate(
            cx,
            move |base| {
                let target = match category_id {
                    Some(id) => id,
                    None => notes::loose_category_id(base)?,
                };
                let color = group.color.unwrap_or_default();
                notes::update_group(base, &id, &group.title, &target, &color, None).map(|_| ())
            },
            |app, cx| app.say("Group moved", None, cx),
        );
    }

    pub(super) fn quick_create_group(&mut self, cx: &mut Context<Self>) {
        let title = dates::group_title_for_today();
        self.create_group(
            title,
            String::new(),
            None,
            self.selected_category.clone(),
            cx,
        );
    }

    pub(super) fn create_group(
        &mut self,
        title: String,
        color: String,
        data: Option<serde_json::Value>,
        category: Option<String>,
        cx: &mut Context<Self>,
    ) {
        let target = category.clone();
        self.background(
            cx,
            move |base| {
                let target = target.unwrap_or_default();
                let group = notes::create_group(base, &target, &title, &color)?;
                if let Some(data) = data {
                    let color = group.color.clone().unwrap_or_default();
                    notes::update_group(
                        base,
                        &group.id,
                        &group.title,
                        &group.category_id,
                        &color,
                        Some(&data),
                    )?;
                }
                Ok(group)
            },
            move |app, result: Result<Group, String>, cx| match result {
                Ok(group) => {
                    if category.is_none() {
                        app.library.loose_groups.insert(0, group.clone());
                    } else {
                        app.library.groups.insert(0, group.clone());
                    }
                    app.selected_category = category;
                    app.switch_group(Some(group.id), cx);
                    app.view = View::Notes;
                    app.pane = Pane::Content;
                    app.refresh(cx);
                }
                Err(error) => app.fail(error, cx),
            },
        );
    }

    fn reorder_ids(&self, kind: Kind) -> Vec<String> {
        match kind {
            Kind::Categories => self
                .library
                .categories
                .iter()
                .map(|category| category.id.clone())
                .collect(),
            _ => self
                .visible_groups()
                .into_iter()
                .map(|group| group.id)
                .collect(),
        }
    }

    pub(super) fn shift(&mut self, kind: Kind, id: &str, direction: isize, cx: &mut Context<Self>) {
        let mut ids = self.reorder_ids(kind);
        let Some(index) = ids.iter().position(|other| other == id) else {
            return;
        };
        let Some(target) = index
            .checked_add_signed(direction)
            .filter(|target| *target < ids.len())
        else {
            return;
        };
        ids.swap(index, target);
        self.save_order(kind, ids, cx);
    }

    pub(super) fn drop_on(&mut self, kind: Kind, id: &str, target: &str, cx: &mut Context<Self>) {
        let mut ids = self.reorder_ids(kind);
        let from = ids.iter().position(|other| other == id);
        let to = ids.iter().position(|other| other == target);
        let (Some(from), Some(to)) = (from, to) else {
            return;
        };
        if from == to {
            return;
        }
        let moved = ids.remove(from);
        ids.insert(to, moved);
        self.save_order(kind, ids, cx);
    }

    fn save_order(&mut self, kind: Kind, ids: Vec<String>, cx: &mut Context<Self>) {
        let name = if kind == Kind::Categories {
            "category"
        } else {
            "group"
        };
        self.mutate(
            cx,
            move |base| notes::reorder(base, name, &ids).map(|_| ()),
            |_, _| {},
        );
    }

    pub(super) fn sync_now(&mut self, cx: &mut Context<Self>) {
        if self.snapshot.account_state != "ready" {
            self.fail("Sign in to sync your notes", cx);
            return;
        }
        self.snapshot.running = true;
        self.mutate(cx, |base| settings::sync_now(base).map(|_| ()), |_, _| {});
        cx.notify();
    }

    pub(super) fn open_menu(
        &mut self,
        kind: MenuKind,
        position: Point<Pixels>,
        cx: &mut Context<Self>,
    ) {
        self.menu = Some(Menu { kind, position });
        cx.notify();
    }

    pub(super) fn confirm_delete(
        &mut self,
        kind: Kind,
        ids: Vec<String>,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        if ids.is_empty() {
            return;
        }
        let noun = kind.noun(ids.len()).to_lowercase();
        let body = match kind {
            Kind::Items => "This cannot be undone.",
            Kind::Groups => "The notes inside are deleted too. This cannot be undone.",
            Kind::Categories => {
                "The groups and notes inside are deleted too. This cannot be undone."
            }
        };
        self.confirm(
            format!("Delete {noun} forever?"),
            body,
            "Delete",
            ConfirmAction::DeleteForever { kind, ids },
            window,
            cx,
        );
    }

    pub(super) fn confirm(
        &mut self,
        title: impl Into<String>,
        body: impl Into<String>,
        label: &'static str,
        action: ConfirmAction,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        self.menu = None;
        self.dialog = Some(Dialog::Confirm {
            title: title.into(),
            body: body.into(),
            label,
            action,
        });
        window.focus(&self.dialog_focus, cx);
        cx.notify();
    }

    pub(super) fn run_confirmed(&mut self, action: ConfirmAction, cx: &mut Context<Self>) {
        match action {
            ConfirmAction::DeleteForever { kind, ids } => {
                let text = format!("{} deleted", kind.noun(ids.len()));
                self.mutate(
                    cx,
                    move |base| {
                        ids.iter().try_for_each(|id| {
                            notes::delete_forever(base, kind.path(), id).map(|_| ())
                        })
                    },
                    move |app, cx| app.say(text, None, cx),
                );
            }
            ConfirmAction::EmptyTrash => self.mutate(
                cx,
                |base| {
                    let trash = notes::trash_collection(base)?;
                    for item in &trash.items {
                        notes::delete_forever(base, Kind::Items.path(), &item.id)?;
                    }
                    for group in &trash.groups {
                        notes::delete_forever(base, Kind::Groups.path(), &group.id)?;
                    }
                    for category in &trash.categories {
                        notes::delete_forever(base, Kind::Categories.path(), &category.id)?;
                    }
                    Ok(())
                },
                |app, cx| app.say("Trash emptied", None, cx),
            ),
            ConfirmAction::SignOut => self.sign_out(cx),
            ConfirmAction::DisableDevice(id) => {
                self.background(
                    cx,
                    move |base| account::disable_device(base, &id).map(|_| ()),
                    |app, result, cx| {
                        match result {
                            Ok(()) => app.say("Device disabled", None, cx),
                            Err(error) => app.fail(error, cx),
                        }
                        app.load_account(cx);
                    },
                );
            }
            ConfirmAction::RestoreBackup(path) => self.mutate(
                cx,
                move |base| settings::backup_restore(base, &path.to_string_lossy()).map(|_| ()),
                |app, cx| app.say("Backup restored", None, cx),
            ),
        }
    }
}
