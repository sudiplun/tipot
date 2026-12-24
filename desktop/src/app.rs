use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

use gpui::{
    AnyElement, App, ClickEvent, ClipboardItem, Context, Entity, Focusable, FontWeight, Render,
    SharedString, Window, div, prelude::*, px,
};

use crate::account::{self, AccessKey, Device, Plan, Step};
use crate::core_client::{self, CoreSnapshot};
use crate::core_process::{self, CoreProcess, Paths};
use crate::notes::{self, Category, Group, Item};
use crate::settings;
use crate::text_input::TextInput;
use crate::theme;

#[derive(Clone, Debug, PartialEq)]
pub enum Phase {
    Checking,
    Starting,
    Online,
    Offline,
}

#[derive(Clone, Copy, Debug, PartialEq)]
enum View {
    Notes,
    Search,
    Starred,
    Recent,
    Archive,
    Trash,
    Settings,
    Account,
}

impl View {
    fn label(self) -> &'static str {
        match self {
            View::Notes => "Notes",
            View::Search => "Search",
            View::Starred => "Starred",
            View::Recent => "Recent",
            View::Archive => "Archive",
            View::Trash => "Trash",
            View::Settings => "Settings",
            View::Account => "Account",
        }
    }
}

const VIEWS: [View; 8] = [
    View::Notes,
    View::Search,
    View::Starred,
    View::Recent,
    View::Archive,
    View::Trash,
    View::Settings,
    View::Account,
];

#[derive(Clone, Copy, Debug, PartialEq)]
enum Form {
    None,
    New,
    EditCategory,
    EditGroup,
}

pub struct TipotApp {
    paths: Paths,
    core: CoreProcess,
    base_url: String,
    phase: Phase,
    snapshot: CoreSnapshot,
    view: View,
    categories: Vec<Category>,
    groups: Vec<Group>,
    items: Vec<Item>,
    selected_category: Option<String>,
    selected_group: Option<String>,
    selected_item: Option<String>,
    draft: Entity<TextInput>,
    editor: Entity<TextInput>,
    name_input: Entity<TextInput>,
    search_input: Entity<TextInput>,
    email_input: Entity<TextInput>,
    password_input: Entity<TextInput>,
    code_input: Entity<TextInput>,
    words_input: Entity<TextInput>,
    backup_input: Entity<TextInput>,
    media_input: Entity<TextInput>,
    date_input: Entity<TextInput>,
    form: Form,
    composer_task: bool,
    notes_menu: bool,
    note_menu: bool,
    edit_color: String,
    date_filter: String,
    search_query: String,
    media_form: bool,
    loading: bool,
    loaded: bool,
    notes_error: Option<SharedString>,
    status_message: Option<SharedString>,
    step: Option<Step>,
    plan: Option<Plan>,
    devices: Vec<Device>,
    access_key: Option<AccessKey>,
    email_address: String,
    theme_name: String,
    new_access_key: Option<String>,
    backup_path: String,
    focus_requested: Arc<AtomicBool>,
}

impl TipotApp {
    pub fn new(cx: &mut Context<Self>, focus_requested: Arc<AtomicBool>) -> Self {
        let paths = core_process::paths();
        let base_url = core_client::base_url();
        let listen_addr = core_client::listen_addr();
        let app_handle = cx.weak_entity();
        let draft = cx.new(|cx| {
            TextInput::new("Add note", cx)
                .frameless()
                .on_submit(move |window, cx| {
                    let _ = app_handle.update(cx, |app, cx| {
                        app.submit_draft(cx);
                        let focus = app.draft.read(cx).focus_handle(cx);
                        window.focus(&focus, cx);
                    });
                })
        });
        let editor = cx.new(|cx| TextInput::new("Note text", cx));
        let name_input = cx.new(|cx| TextInput::new("Name", cx));
        let search_input = cx.new(|cx| TextInput::new("Search notes", cx));
        let email_input = cx.new(|cx| TextInput::new("Email", cx));
        let password_input = cx.new(|cx| TextInput::new("Password", cx));
        let code_input = cx.new(|cx| TextInput::new("Code", cx));
        let words_input = cx.new(|cx| TextInput::new("Access key words", cx));
        let backup_input = cx.new(|cx| TextInput::new("Backup file path", cx));
        let media_input = cx.new(|cx| TextInput::new("File path", cx));
        let date_input = cx.new(|cx| TextInput::new("YYYY-MM-DD", cx));
        let app = Self {
            paths,
            core: CoreProcess::new(),
            base_url: base_url.clone(),
            phase: Phase::Checking,
            snapshot: CoreSnapshot::default(),
            view: View::Notes,
            categories: Vec::new(),
            groups: Vec::new(),
            items: Vec::new(),
            selected_category: None,
            selected_group: None,
            selected_item: None,
            draft,
            editor,
            name_input,
            search_input,
            email_input,
            password_input,
            code_input,
            words_input,
            backup_input,
            media_input,
            date_input,
            form: Form::None,
            composer_task: false,
            notes_menu: false,
            note_menu: false,
            edit_color: String::new(),
            date_filter: String::new(),
            search_query: String::new(),
            media_form: false,
            loading: false,
            loaded: false,
            notes_error: None,
            status_message: None,
            step: None,
            plan: None,
            devices: Vec::new(),
            access_key: None,
            email_address: String::new(),
            theme_name: theme::mode_name().to_string(),
            new_access_key: None,
            backup_path: String::new(),
            focus_requested,
        };
        cx.spawn(async move |this, cx| {
            let mut last_start: Option<Instant> = None;
            let mut settings_loaded = false;
            loop {
                if this
                    .update(cx, |app, cx| {
                        if app.focus_requested.swap(false, Ordering::Relaxed) {
                            cx.activate(true);
                        }
                        let due = !settings_loaded && app.phase == Phase::Online;
                        if due && app.view != View::Settings {
                            settings_loaded = true;
                            app.load_theme(cx);
                        }
                        cx.notify();
                    })
                    .is_err()
                {
                    break;
                }
                let base = base_url.clone();
                let healthy = cx
                    .background_executor()
                    .spawn(async move { core_client::healthy(&base) })
                    .await;
                if healthy {
                    let base = base_url.clone();
                    let snapshot = cx
                        .background_executor()
                        .spawn(async move { core_client::snapshot(&base) })
                        .await;
                    let _ = this.update(cx, |app, cx| {
                        app.phase = Phase::Online;
                        app.snapshot = snapshot;
                        if !app.loaded {
                            app.loaded = true;
                            app.reload_view(cx);
                        }
                        cx.notify();
                    });
                } else {
                    let due = last_start
                        .map(|at| at.elapsed() >= Duration::from_secs(5))
                        .unwrap_or(true);
                    if due {
                        last_start = Some(Instant::now());
                        let addr = listen_addr.clone();
                        let _ = this.update(cx, |app, cx| {
                            app.phase = Phase::Starting;
                            let paths = app.paths.clone();
                            match app.core.start(&paths, &addr) {
                                Ok(()) => {}
                                Err(error) => {
                                    app.notes_error = Some(SharedString::from(error));
                                }
                            }
                            cx.notify();
                        });
                    }
                    let _ = this.update(cx, |app, cx| {
                        app.loaded = false;
                        settings_loaded = false;
                        if !app.core.running() && app.phase == Phase::Starting {
                            app.phase = Phase::Offline;
                            cx.notify();
                        }
                    });
                }
                cx.background_executor().timer(Duration::from_secs(2)).await;
            }
        })
        .detach();
        app
    }

    pub fn draft(&self) -> &Entity<TextInput> {
        &self.draft
    }

    fn phase_label(&self) -> &'static str {
        match self.phase {
            Phase::Checking => "Checking the core",
            Phase::Starting => "Starting the core",
            Phase::Online => "Core online",
            Phase::Offline => "Core offline",
        }
    }

    fn phase_color(&self) -> gpui::Rgba {
        match self.phase {
            Phase::Checking => theme::dim(),
            Phase::Starting => theme::primary(),
            Phase::Online => theme::success(),
            Phase::Offline => theme::error(),
        }
    }

    fn sync_label(&self) -> String {
        if self.phase != Phase::Online || !self.snapshot.online {
            return "unknown".to_string();
        }
        if self.snapshot.offline {
            return "offline".to_string();
        }
        if self.snapshot.running {
            return "syncing".to_string();
        }
        if self.snapshot.error.is_some() {
            return "error".to_string();
        }
        "synced".to_string()
    }

    fn account_label(&self) -> String {
        match self.snapshot.account_state.as_str() {
            "ready" => "Signed in".to_string(),
            "signed_out" | "" => "Signed out".to_string(),
            "register_device" => "Device registration needed".to_string(),
            "choose_key_type" => "Choose a key type".to_string(),
            "unlock_access_key" => "Unlock with access key".to_string(),
            "unlock_password" => "Unlock with password".to_string(),
            other => other.replace('_', " "),
        }
    }

    fn last_sync_label(&self) -> String {
        let Some(synced_at) = self.snapshot.last_synced_at else {
            return "never".to_string();
        };
        let now = now_ms();
        let seconds = ((now - synced_at).max(0)) / 1000;
        if seconds < 60 {
            format!("{seconds}s ago")
        } else if seconds < 3600 {
            format!("{}m ago", seconds / 60)
        } else {
            format!("{}h ago", seconds / 3600)
        }
    }

    fn group_title(&self) -> String {
        let Some(id) = self.selected_group.as_deref() else {
            return match self.view {
                View::Notes => "Choose a group".to_string(),
                _ => self.view.label().to_string(),
            };
        };
        self.groups
            .iter()
            .find(|group| group.id == id)
            .map(|group| group.title.clone())
            .unwrap_or_else(|| self.view.label().to_string())
    }

    fn clear_editor(&mut self, cx: &mut Context<Self>) {
        self.selected_item = None;
        self.editor.update(cx, |input, cx| input.set_text("", cx));
    }

    fn apply_items(&mut self, items: Vec<Item>, cx: &mut Context<Self>) {
        self.items = items;
        let keep = self
            .selected_item
            .clone()
            .filter(|id| self.items.iter().any(|item| &item.id == id));
        self.selected_item = keep;
        if self.selected_item.is_none() {
            self.clear_editor(cx);
        }
    }

    fn reload_view(&mut self, cx: &mut Context<Self>) {
        match self.view {
            View::Notes => self.load_categories(cx),
            View::Search => self.load_search(cx),
            View::Starred => self.load_items_with(cx, notes::starred),
            View::Recent => self.load_items_with(cx, notes::recent),
            View::Archive => self.load_collection(cx, notes::archive_collection),
            View::Trash => self.load_collection(cx, notes::trash_collection),
            View::Settings => self.load_settings(cx),
            View::Account => self.load_step(cx),
        }
    }

    fn select_view(&mut self, view: View, cx: &mut Context<Self>) {
        if self.view == view {
            return;
        }
        self.view = view;
        self.form = Form::None;
        self.media_form = false;
        self.notes_error = None;
        self.status_message = None;
        self.clear_editor(cx);
        self.reload_view(cx);
        cx.notify();
    }

    fn load_items_with(
        &mut self,
        cx: &mut Context<Self>,
        fetch: fn(&str) -> Result<Vec<Item>, String>,
    ) {
        let base = self.base_url.clone();
        self.loading = true;
        self.notes_error = None;
        cx.spawn(async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { fetch(&base) })
                .await;
            let _ = this.update(cx, |app, cx| {
                app.loading = false;
                match result {
                    Ok(items) => app.apply_items(items, cx),
                    Err(error) => app.notes_error = Some(SharedString::from(error)),
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn load_collection(
        &mut self,
        cx: &mut Context<Self>,
        fetch: fn(&str) -> Result<notes::Collection, String>,
    ) {
        let base = self.base_url.clone();
        self.loading = true;
        self.notes_error = None;
        cx.spawn(async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { fetch(&base) })
                .await;
            let _ = this.update(cx, |app, cx| {
                app.loading = false;
                match result {
                    Ok(collection) => app.apply_items(collection.items, cx),
                    Err(error) => app.notes_error = Some(SharedString::from(error)),
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn load_search(&mut self, cx: &mut Context<Self>) {
        let query = self.search_query.trim().to_string();
        if query.is_empty() {
            self.items.clear();
            self.clear_editor(cx);
            cx.notify();
            return;
        }
        self.loading = true;
        self.notes_error = None;
        let base = self.base_url.clone();
        cx.spawn(async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { notes::search(&base, &query) })
                .await;
            let _ = this.update(cx, |app, cx| {
                app.loading = false;
                match result {
                    Ok(items) => app.apply_items(items, cx),
                    Err(error) => app.notes_error = Some(SharedString::from(error)),
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn load_categories(&mut self, cx: &mut Context<Self>) {
        let base = self.base_url.clone();
        self.loading = true;
        self.notes_error = None;
        cx.spawn(async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { notes::categories(&base) })
                .await;
            let _ = this.update(cx, |app, cx| {
                app.loading = false;
                match result {
                    Ok(categories) => {
                        app.categories = categories;
                        app.selected_category = app
                            .selected_category
                            .clone()
                            .filter(|id| app.categories.iter().any(|category| &category.id == id));
                        app.load_groups(cx);
                    }
                    Err(error) => app.notes_error = Some(SharedString::from(error)),
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn load_groups(&mut self, cx: &mut Context<Self>) {
        let category_id = self.selected_category.clone().unwrap_or_default();
        let base = self.base_url.clone();
        self.loading = true;
        cx.spawn(async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { notes::groups(&base, &category_id) })
                .await;
            let _ = this.update(cx, |app, cx| {
                app.loading = false;
                match result {
                    Ok(groups) => {
                        app.groups = groups;
                        let keep = app
                            .selected_group
                            .clone()
                            .filter(|id| app.groups.iter().any(|group| &group.id == id));
                        app.selected_group =
                            keep.or_else(|| app.groups.first().map(|group| group.id.clone()));
                        if app.selected_group.is_none() {
                            app.items.clear();
                            app.clear_editor(cx);
                        }
                        app.load_items(cx);
                    }
                    Err(error) => app.notes_error = Some(SharedString::from(error)),
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn load_items(&mut self, cx: &mut Context<Self>) {
        let Some(group_id) = self.selected_group.clone() else {
            self.items.clear();
            self.clear_editor(cx);
            cx.notify();
            return;
        };
        let base = self.base_url.clone();
        self.loading = true;
        cx.spawn(async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { notes::items(&base, &group_id) })
                .await;
            let _ = this.update(cx, |app, cx| {
                app.loading = false;
                match result {
                    Ok(items) => app.apply_items(items, cx),
                    Err(error) => app.notes_error = Some(SharedString::from(error)),
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn select_category(&mut self, id: String, cx: &mut Context<Self>) {
        self.selected_category = if self.selected_category.as_deref() == Some(id.as_str()) {
            None
        } else {
            Some(id)
        };
        self.selected_group = None;
        self.groups.clear();
        self.items.clear();
        self.form = Form::None;
        self.clear_editor(cx);
        self.load_groups(cx);
        cx.notify();
    }

    fn select_group(&mut self, id: String, cx: &mut Context<Self>) {
        if self.selected_group.as_deref() == Some(id.as_str()) {
            return;
        }
        self.selected_group = Some(id);
        self.items.clear();
        self.form = Form::None;
        self.clear_editor(cx);
        self.load_items(cx);
        cx.notify();
    }

    fn select_item(&mut self, id: String, window: &mut Window, cx: &mut Context<Self>) {
        let Some(item) = self.items.iter().find(|item| item.id == id).cloned() else {
            return;
        };
        self.selected_item = Some(item.id.clone());
        self.editor
            .update(cx, |input, cx| input.set_text(item.text, cx));
        let focus = self.editor.read(cx).focus_handle(cx);
        window.focus(&focus, cx);
        cx.notify();
    }

    fn run<F>(&mut self, cx: &mut Context<Self>, action: F)
    where
        F: FnOnce(&str) -> Result<(), String> + Send + 'static,
    {
        let base = self.base_url.clone();
        self.loading = true;
        self.notes_error = None;
        cx.spawn(async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { action(&base) })
                .await;
            let _ = this.update(cx, |app, cx| {
                app.loading = false;
                match result {
                    Ok(()) => app.reload_view(cx),
                    Err(error) => app.notes_error = Some(SharedString::from(error)),
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn submit_draft(&mut self, cx: &mut Context<Self>) {
        let item_type = if self.composer_task {
            notes::ITEM_TASK
        } else {
            notes::ITEM_TEXT
        };
        self.create(item_type, cx);
    }

    fn create(&mut self, item_type: i64, cx: &mut Context<Self>) {
        let Some(group_id) = self.selected_group.clone() else {
            self.notes_error = Some(SharedString::from("Choose a group first"));
            cx.notify();
            return;
        };
        let text = self.draft.read(cx).value().trim().to_string();
        if text.is_empty() {
            self.notes_error = Some(SharedString::from("A note needs text"));
            cx.notify();
            return;
        }
        self.draft.update(cx, |input, cx| input.set_text("", cx));
        self.run(cx, move |base| {
            notes::create_item(base, &group_id, &text, item_type).map(|_| ())
        });
    }

    fn save_editor(&mut self, cx: &mut Context<Self>) {
        let Some(id) = self.selected_item.clone() else {
            return;
        };
        let text = self.editor.read(cx).value().trim().to_string();
        if text.is_empty() {
            self.notes_error = Some(SharedString::from("A note needs text"));
            cx.notify();
            return;
        }
        self.run(cx, move |base| {
            notes::update_text(base, &id, &text).map(|_| ())
        });
    }

    fn toggle_complete(&mut self, id: String, completed: bool, cx: &mut Context<Self>) {
        self.run(cx, move |base| {
            notes::set_completed(base, &id, completed).map(|_| ())
        });
    }

    fn toggle_star(&mut self, id: String, starred: bool, cx: &mut Context<Self>) {
        self.run(cx, move |base| {
            notes::set_starred(base, &id, starred).map(|_| ())
        });
    }

    fn toggle_pin(&mut self, id: String, pinned: bool, cx: &mut Context<Self>) {
        self.run(cx, move |base| {
            notes::set_pinned(base, &id, pinned).map(|_| ())
        });
    }

    fn archive_item(&mut self, id: String, cx: &mut Context<Self>) {
        self.run(cx, move |base| notes::archive_item(base, &id).map(|_| ()));
    }

    fn restore_item(&mut self, id: String, cx: &mut Context<Self>) {
        self.run(cx, move |base| notes::restore_item(base, &id).map(|_| ()));
    }

    fn untrash_item(&mut self, id: String, cx: &mut Context<Self>) {
        self.run(cx, move |base| notes::untrash_item(base, &id).map(|_| ()));
    }

    fn trash_item(&mut self, id: String, cx: &mut Context<Self>) {
        self.run(cx, move |base| notes::trash_item(base, &id).map(|_| ()));
    }

    fn delete_item(&mut self, id: String, cx: &mut Context<Self>) {
        self.run(cx, move |base| notes::delete_item(base, &id).map(|_| ()));
    }

    fn move_item(&mut self, group_id: String, cx: &mut Context<Self>) {
        let Some(id) = self.selected_item.clone() else {
            return;
        };
        self.run(cx, move |base| {
            notes::move_item(base, &id, &group_id).map(|_| ())
        });
    }

    fn archive_selected_category(&mut self, cx: &mut Context<Self>) {
        let Some(id) = self.selected_category.clone() else {
            return;
        };
        self.run(cx, move |base| {
            notes::archive_category(base, &id).map(|_| ())
        });
    }

    fn delete_selected_category(&mut self, cx: &mut Context<Self>) {
        let Some(id) = self.selected_category.clone() else {
            return;
        };
        self.selected_category = None;
        self.form = Form::None;
        self.run(cx, move |base| {
            notes::delete_category(base, &id).map(|_| ())
        });
    }

    fn archive_selected_group(&mut self, cx: &mut Context<Self>) {
        let Some(id) = self.selected_group.clone() else {
            return;
        };
        self.run(cx, move |base| notes::archive_group(base, &id).map(|_| ()));
    }

    fn delete_selected_group(&mut self, cx: &mut Context<Self>) {
        let Some(id) = self.selected_group.clone() else {
            return;
        };
        self.selected_group = None;
        self.form = Form::None;
        self.run(cx, move |base| notes::delete_group(base, &id).map(|_| ()));
    }

    fn open_form(&mut self, form: Form, window: &mut Window, cx: &mut Context<Self>) {
        self.form = form;
        self.notes_error = None;
        let (title, color) = match form {
            Form::EditCategory => self
                .selected_category
                .clone()
                .and_then(|id| {
                    self.categories
                        .iter()
                        .find(|category| category.id == id)
                        .map(|category| (category.title.clone(), category.color.clone()))
                })
                .unwrap_or_default_pair(),
            Form::EditGroup => self
                .selected_group
                .clone()
                .and_then(|id| {
                    self.groups
                        .iter()
                        .find(|group| group.id == id)
                        .map(|group| (group.title.clone(), group.color.clone()))
                })
                .unwrap_or_default_pair(),
            _ => (String::new(), None),
        };
        self.edit_color = color.unwrap_or_else(|| "#06b6d4".to_string());
        let focus = self.name_input.read(cx).focus_handle(cx);
        self.name_input
            .update(cx, |input, cx| input.set_text(title, cx));
        window.focus(&focus, cx);
        cx.notify();
    }

    fn close_form(&mut self, cx: &mut Context<Self>) {
        self.form = Form::None;
        self.name_input
            .update(cx, |input, cx| input.set_text("", cx));
        cx.notify();
    }

    fn submit_form(&mut self, cx: &mut Context<Self>) {
        let name = self.name_input.read(cx).value().trim().to_string();
        if name.is_empty() {
            self.notes_error = Some(SharedString::from("A name is needed"));
            cx.notify();
            return;
        }
        let color = self.edit_color.clone();
        match self.form {
            Form::New => {}
            Form::EditCategory => {
                let Some(id) = self.selected_category.clone() else {
                    return;
                };
                self.form = Form::None;
                self.run(cx, move |base| {
                    notes::update_category(base, &id, &name, &color).map(|_| ())
                });
            }
            Form::EditGroup => {
                let Some(id) = self.selected_group.clone() else {
                    return;
                };
                let category_id = self
                    .groups
                    .iter()
                    .find(|group| group.id == id)
                    .map(|group| group.category_id.clone())
                    .or_else(|| self.selected_category.clone())
                    .unwrap_or_default();
                self.form = Form::None;
                self.run(cx, move |base| {
                    notes::update_group(base, &id, &name, &category_id, &color).map(|_| ())
                });
            }
            Form::None => {}
        }
    }

    fn submit_new(&mut self, category: bool, cx: &mut Context<Self>) {
        let name = self.name_input.read(cx).value().trim().to_string();
        if name.is_empty() {
            self.notes_error = Some(SharedString::from("A name is needed"));
            cx.notify();
            return;
        }
        if category {
            self.create_category(name, cx);
            return;
        }
        let category_id = self.selected_category.clone().unwrap_or_default();
        self.form = Form::None;
        self.name_input
            .update(cx, |input, cx| input.set_text("", cx));
        self.loading = true;
        let base = self.base_url.clone();
        cx.spawn(async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { notes::create_group(&base, &category_id, &name) })
                .await;
            let _ = this.update(cx, |app, cx| {
                app.loading = false;
                match result {
                    Ok(group) => {
                        app.selected_group = Some(group.id);
                        app.groups.clear();
                        app.items.clear();
                        app.clear_editor(cx);
                        app.load_groups(cx);
                    }
                    Err(error) => app.notes_error = Some(SharedString::from(error)),
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn quick_create_group(&mut self, cx: &mut Context<Self>) {
        self.form = Form::None;
        self.notes_error = None;
        let category_id = self.selected_category.clone().unwrap_or_default();
        let title = format_group_date_title();
        self.loading = true;
        let base = self.base_url.clone();
        cx.spawn(async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { notes::create_group(&base, &category_id, &title) })
                .await;
            let _ = this.update(cx, |app, cx| {
                app.loading = false;
                match result {
                    Ok(group) => {
                        app.selected_group = Some(group.id);
                        app.groups.clear();
                        app.items.clear();
                        app.clear_editor(cx);
                        app.load_groups(cx);
                    }
                    Err(error) => app.notes_error = Some(SharedString::from(error)),
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn create_category(&mut self, name: String, cx: &mut Context<Self>) {
        self.form = Form::None;
        self.name_input
            .update(cx, |input, cx| input.set_text("", cx));
        self.loading = true;
        let base = self.base_url.clone();
        cx.spawn(async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { notes::create_category(&base, &name) })
                .await;
            let _ = this.update(cx, |app, cx| {
                app.loading = false;
                match result {
                    Ok(category) => {
                        app.selected_category = Some(category.id);
                        app.selected_group = None;
                        app.groups.clear();
                        app.items.clear();
                        app.clear_editor(cx);
                        app.load_categories(cx);
                    }
                    Err(error) => app.notes_error = Some(SharedString::from(error)),
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn create_media(&mut self, kind: &'static str, cx: &mut Context<Self>) {
        let Some(group_id) = self.selected_group.clone() else {
            self.notes_error = Some(SharedString::from("Choose a group first"));
            cx.notify();
            return;
        };
        let path = self.media_input.read(cx).value().trim().to_string();
        if path.is_empty() {
            self.notes_error = Some(SharedString::from("Enter a file path"));
            cx.notify();
            return;
        }
        self.media_form = false;
        self.media_input
            .update(cx, |input, cx| input.set_text("", cx));
        self.run(cx, move |base| {
            notes::upload_media(base, &group_id, kind, &path).map(|_| ())
        });
    }

    fn open_media(&mut self, path: String, cx: &mut Context<Self>) {
        self.status_message = Some(SharedString::from("Opening file"));
        cx.spawn(async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move {
                    std::process::Command::new("xdg-open")
                        .arg(&path)
                        .status()
                        .map(|_| ())
                        .map_err(|error| error.to_string())
                })
                .await;
            let _ = this.update(cx, |app, cx| {
                match result {
                    Ok(()) => app.status_message = None,
                    Err(error) => app.notes_error = Some(SharedString::from(error)),
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn move_category(&mut self, direction: i32, cx: &mut Context<Self>) {
        let Some(id) = self.selected_category.clone() else {
            return;
        };
        let Some(index) = self
            .categories
            .iter()
            .position(|category| category.id == id)
        else {
            return;
        };
        let target = index as i32 + direction;
        if target < 0 || target >= self.categories.len() as i32 {
            return;
        }
        let mut ids: Vec<String> = self
            .categories
            .iter()
            .map(|category| category.id.clone())
            .collect();
        ids.swap(index, target as usize);
        self.run(cx, move |base| {
            notes::reorder(base, "category", &ids).map(|_| ())
        });
    }

    fn move_group(&mut self, direction: i32, cx: &mut Context<Self>) {
        let Some(id) = self.selected_group.clone() else {
            return;
        };
        let Some(index) = self.groups.iter().position(|group| group.id == id) else {
            return;
        };
        let target = index as i32 + direction;
        if target < 0 || target >= self.groups.len() as i32 {
            return;
        }
        let mut ids: Vec<String> = self.groups.iter().map(|group| group.id.clone()).collect();
        ids.swap(index, target as usize);
        self.run(cx, move |base| {
            notes::reorder(base, "group", &ids).map(|_| ())
        });
    }

    fn load_theme(&mut self, cx: &mut Context<Self>) {
        let base = self.base_url.clone();
        cx.spawn(async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { settings::preferences(&base) })
                .await;
            let _ = this.update(cx, |app, cx| {
                if let Ok(preferences) = result
                    && let Some(mode) = preferences.get("desktop_theme")
                {
                    theme::set_mode(mode);
                    app.theme_name = theme::mode_name().to_string();
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn load_settings(&mut self, cx: &mut Context<Self>) {
        let base = self.base_url.clone();
        self.loading = true;
        self.notes_error = None;
        cx.spawn(async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move {
                    let plan = account::plan(&base).ok();
                    let email = account::email(&base)
                        .map(|email| email.email)
                        .unwrap_or_default();
                    let devices = account::devices(&base).unwrap_or_default();
                    let access_key = account::access_key(&base).ok();
                    let preferences = settings::preferences(&base).unwrap_or_default();
                    (plan, email, devices, access_key, preferences)
                })
                .await;
            let _ = this.update(cx, |app, cx| {
                app.loading = false;
                app.plan = result.0;
                app.email_address = result.1;
                app.devices = result.2;
                app.access_key = result.3;
                if let Some(mode) = result.4.get("desktop_theme") {
                    theme::set_mode(mode);
                    app.theme_name = theme::mode_name().to_string();
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn set_theme(&mut self, mode: &'static str, cx: &mut Context<Self>) {
        theme::set_mode(mode);
        self.theme_name = theme::mode_name().to_string();
        let base = self.base_url.clone();
        cx.spawn(async move |this, cx| {
            let result =
                cx.background_executor()
                    .spawn(async move {
                        settings::put_preference(&base, "desktop_theme", mode).map(|_| ())
                    })
                    .await;
            let _ = this.update(cx, |app, cx| {
                if let Err(error) = result {
                    app.notes_error = Some(SharedString::from(error));
                }
                cx.notify();
            });
        })
        .detach();
        cx.notify();
    }

    fn backup_create(&mut self, cx: &mut Context<Self>) {
        self.loading = true;
        let base = self.base_url.clone();
        cx.spawn(async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { settings::backup_create(&base) })
                .await;
            let _ = this.update(cx, |app, cx| {
                app.loading = false;
                match result {
                    Ok(path) => {
                        app.backup_path = path.clone();
                        app.status_message = Some(SharedString::from("Backup created"));
                        app.backup_input
                            .update(cx, |input, cx| input.set_text(path, cx));
                    }
                    Err(error) => app.notes_error = Some(SharedString::from(error)),
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn backup_restore(&mut self, cx: &mut Context<Self>) {
        let path = self.backup_input.read(cx).value().trim().to_string();
        if path.is_empty() {
            self.notes_error = Some(SharedString::from("Enter a backup path"));
            cx.notify();
            return;
        }
        self.run(cx, move |base| {
            settings::backup_restore(base, &path).map(|_| ())
        });
    }

    fn sync_now(&mut self, cx: &mut Context<Self>) {
        self.run(cx, |base| settings::sync_now(base).map(|_| ()));
    }

    fn disable_device(&mut self, id: String, cx: &mut Context<Self>) {
        self.run(cx, move |base| {
            account::disable_device(base, &id).map(|_| ())
        });
    }

    fn load_step(&mut self, cx: &mut Context<Self>) {
        let base = self.base_url.clone();
        self.loading = true;
        self.notes_error = None;
        cx.spawn(async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { account::step(&base) })
                .await;
            let _ = this.update(cx, |app, cx| {
                app.loading = false;
                match result {
                    Ok(step) => app.step = Some(step),
                    Err(error) => app.notes_error = Some(SharedString::from(error)),
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn account_result<F>(&mut self, cx: &mut Context<Self>, action: F)
    where
        F: FnOnce(&str) -> Result<String, String> + Send + 'static,
    {
        let base = self.base_url.clone();
        self.loading = true;
        self.notes_error = None;
        cx.spawn(async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { action(&base) })
                .await;
            let _ = this.update(cx, |app, cx| {
                app.loading = false;
                match result {
                    Ok(message) => {
                        app.status_message = Some(SharedString::from(message));
                        app.load_step(cx);
                    }
                    Err(error) => app.notes_error = Some(SharedString::from(error)),
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn sign_in(&mut self, cx: &mut Context<Self>) {
        let email = self.email_input.read(cx).value().trim().to_string();
        let password = self.password_input.read(cx).value().to_string();
        self.account_result(cx, move |base| {
            let outcome = account::sign_in(base, &email, &password)?;
            if outcome.success() {
                Ok("Signed in".to_string())
            } else {
                Err(outcome.label())
            }
        });
    }

    fn sign_up(&mut self, cx: &mut Context<Self>) {
        let email = self.email_input.read(cx).value().trim().to_string();
        let password = self.password_input.read(cx).value().to_string();
        self.account_result(cx, move |base| {
            let outcome = account::sign_up(base, &email, &password)?;
            match outcome.kind.as_str() {
                "success" => Ok("Account created".to_string()),
                "confirmation_required" => Ok("Check the email for a code".to_string()),
                _ => Err(outcome.label()),
            }
        });
    }

    fn verify_code(&mut self, cx: &mut Context<Self>) {
        let email = self.email_input.read(cx).value().trim().to_string();
        let token = self.code_input.read(cx).value().trim().to_string();
        self.account_result(cx, move |base| {
            let outcome = account::verify_code(base, &email, &token)?;
            if outcome.success() {
                Ok("Email verified".to_string())
            } else {
                Err(outcome.label())
            }
        });
    }

    fn resend_code(&mut self, cx: &mut Context<Self>) {
        let email = self.email_input.read(cx).value().trim().to_string();
        self.account_result(cx, move |base| {
            account::resend_code(base, &email).map(|_| "Code sent".to_string())
        });
    }

    fn reset_password(&mut self, cx: &mut Context<Self>) {
        let email = self.email_input.read(cx).value().trim().to_string();
        self.account_result(cx, move |base| {
            account::reset_password(base, &email).map(|_| "Reset code sent".to_string())
        });
    }

    fn sign_out(&mut self, cx: &mut Context<Self>) {
        self.account_result(cx, |base| {
            account::sign_out(base).map(|_| "Signed out".to_string())
        });
    }

    fn register_device(&mut self, cx: &mut Context<Self>) {
        let title = self.name_input.read(cx).value().trim().to_string();
        let title = if title.is_empty() {
            "Linux desktop".to_string()
        } else {
            title
        };
        self.account_result(cx, move |base| {
            let outcome = account::register_device(base, &title)?;
            if outcome.success() {
                Ok("Device registered".to_string())
            } else {
                Err(outcome.label())
            }
        });
    }

    fn create_access_key(&mut self, cx: &mut Context<Self>) {
        let base = self.base_url.clone();
        self.loading = true;
        cx.spawn(async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { account::create_access_key(&base) })
                .await;
            let _ = this.update(cx, |app, cx| {
                app.loading = false;
                match result {
                    Ok(words) => {
                        app.new_access_key = Some(words);
                        app.status_message = Some(SharedString::from("Access key created"));
                        app.load_step(cx);
                    }
                    Err(error) => app.notes_error = Some(SharedString::from(error)),
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn create_password_key(&mut self, cx: &mut Context<Self>) {
        let password = self.password_input.read(cx).value().to_string();
        self.account_result(cx, move |base| {
            account::create_password_key(base, &password)
                .map(|_| "Password key created".to_string())
        });
    }

    fn change_key_password(&mut self, cx: &mut Context<Self>) {
        let password = self.password_input.read(cx).value().to_string();
        self.account_result(cx, move |base| {
            account::change_password_key(base, &password)
                .map(|_| "Key password changed".to_string())
        });
    }

    fn unlock_password(&mut self, cx: &mut Context<Self>) {
        let password = self.password_input.read(cx).value().to_string();
        let keys = self.step.as_ref().and_then(|step| step.keys.clone());
        let Some(keys) = keys else {
            self.notes_error = Some(SharedString::from("No keys to unlock with"));
            cx.notify();
            return;
        };
        self.account_result(cx, move |base| {
            let value = account::unlock_password(base, &password, &keys)?;
            if value.get("ok").and_then(|ok| ok.as_bool()).unwrap_or(false) {
                Ok("Unlocked".to_string())
            } else {
                Err("Unlock failed".to_string())
            }
        });
    }

    fn unlock_access_key(&mut self, cx: &mut Context<Self>) {
        let words = self.words_input.read(cx).value().trim().to_string();
        let keys = self.step.as_ref().and_then(|step| step.keys.clone());
        let Some(keys) = keys else {
            self.notes_error = Some(SharedString::from("No keys to unlock with"));
            cx.notify();
            return;
        };
        self.account_result(cx, move |base| {
            let value = account::unlock_access_key(base, &words, &keys)?;
            if value.get("ok").and_then(|ok| ok.as_bool()).unwrap_or(false) {
                Ok("Unlocked".to_string())
            } else {
                Err("Unlock failed".to_string())
            }
        });
    }

    fn copy_text(&mut self, text: String, cx: &mut Context<Self>) {
        cx.write_to_clipboard(ClipboardItem::new_string(text));
        self.status_message = Some(SharedString::from("Copied"));
        cx.notify();
    }

    fn header(&self) -> impl IntoElement {
        div()
            .flex()
            .items_center()
            .justify_between()
            .px(px(20.))
            .py(px(10.))
            .border_b_1()
            .border_color(theme::outline())
            .child(
                div()
                    .flex()
                    .items_center()
                    .gap(px(10.))
                    .child(
                        div()
                            .text_size(px(20.))
                            .font_weight(FontWeight::BOLD)
                            .child("Tipot"),
                    )
                    .child(
                        div()
                            .text_size(px(12.))
                            .text_color(theme::dim())
                            .child(self.view.label()),
                    ),
            )
            .child(
                div()
                    .flex()
                    .items_center()
                    .gap(px(8.))
                    .child(div().size(px(9.)).rounded(px(999.)).bg(self.phase_color()))
                    .child(
                        div()
                            .text_size(px(12.))
                            .text_color(self.phase_color())
                            .child(self.phase_label()),
                    )
                    .when(self.loading, |el| {
                        el.child(
                            div()
                                .text_size(px(12.))
                                .text_color(theme::dim())
                                .child("Loading"),
                        )
                    }),
            )
    }

    fn rail(&self, cx: &mut Context<Self>) -> impl IntoElement {
        let mut buttons: Vec<AnyElement> = Vec::new();
        for view in VIEWS {
            let active = self.view == view;
            buttons.push(
                div()
                    .id(SharedString::from(format!("rail-{}", view.label())))
                    .px(px(12.))
                    .py(px(8.))
                    .rounded(px(8.))
                    .cursor_pointer()
                    .text_size(px(13.))
                    .bg(if active {
                        theme::surface()
                    } else {
                        theme::background()
                    })
                    .text_color(if active { theme::text() } else { theme::dim() })
                    .hover(|style| style.bg(theme::surface()))
                    .on_click(cx.listener(move |this, _, _, cx| this.select_view(view, cx)))
                    .child(view.label())
                    .into_any_element(),
            );
        }
        div()
            .w(px(150.))
            .h_full()
            .flex()
            .flex_col()
            .gap(px(2.))
            .p(px(10.))
            .border_r_1()
            .border_color(theme::outline())
            .children(buttons)
    }

    fn workspace(&self, compact: bool, cx: &mut Context<Self>) -> impl IntoElement {
        div()
            .flex_1()
            .min_h(px(0.))
            .w_full()
            .flex()
            .child(self.rail(cx))
            .child(match self.view {
                View::Notes => self.notes_view(compact, cx).into_any_element(),
                View::Search | View::Starred | View::Recent | View::Archive | View::Trash => {
                    self.collection_view(compact, cx).into_any_element()
                }
                View::Settings => self.settings_view(cx).into_any_element(),
                View::Account => self.account_view(cx).into_any_element(),
            })
    }

    fn notes_view(&self, compact: bool, cx: &mut Context<Self>) -> impl IntoElement {
        div()
            .flex_1()
            .min_w(px(0.))
            .h_full()
            .flex()
            .child(self.sidebar(compact, cx))
            .child(self.group_column(compact, cx))
            .child(self.list_column(cx))
    }

    fn collection_view(&self, _compact: bool, cx: &mut Context<Self>) -> impl IntoElement {
        let title = match self.view {
            View::Search => "Search",
            View::Starred => "Starred",
            View::Recent => "Recent",
            View::Archive => "Archive",
            _ => "Trash",
        };
        div()
            .flex_1()
            .min_w(px(0.))
            .h_full()
            .flex()
            .flex_col()
            .child(
                div()
                    .flex()
                    .items_center()
                    .justify_between()
                    .px(px(18.))
                    .py(px(12.))
                    .border_b_1()
                    .border_color(theme::outline())
                    .child(
                        div()
                            .text_size(px(16.))
                            .font_weight(FontWeight::BOLD)
                            .child(title),
                    )
                    .child(action_button(
                        SharedString::from("refresh-collection"),
                        "Refresh",
                        false,
                        cx.listener(|this, _, _, cx| this.reload_view(cx)),
                    )),
            )
            .when(self.view == View::Search, |el| {
                el.child(
                    div()
                        .flex()
                        .items_center()
                        .gap(px(8.))
                        .px(px(18.))
                        .py(px(12.))
                        .child(
                            div()
                                .flex_1()
                                .min_w(px(0.))
                                .child(self.search_input.clone()),
                        )
                        .child(action_button(
                            SharedString::from("run-search"),
                            "Search",
                            true,
                            cx.listener(|this, _, _, cx| {
                                this.search_query = this.search_input.read(cx).value().to_string();
                                this.load_search(cx);
                            }),
                        )),
                )
            })
            .child(self.notice_line())
            .child(
                div()
                    .flex_1()
                    .min_h(px(0.))
                    .flex()
                    .child(
                        div()
                            .id("collection-list")
                            .flex_1()
                            .min_w(px(0.))
                            .min_h(px(0.))
                            .overflow_y_scroll()
                            .px(px(18.))
                            .py(px(6.))
                            .flex()
                            .flex_col()
                            .gap(px(6.))
                            .children(self.item_rows(cx)),
                    ),
            )
    }

    fn sidebar(&self, compact: bool, cx: &mut Context<Self>) -> impl IntoElement {
        let mut rows: Vec<AnyElement> = Vec::new();
        for category in &self.categories {
            let selected = self.selected_category.as_deref() == Some(category.id.as_str());
            let id = category.id.clone();
            rows.push(
                div()
                    .id(SharedString::from(format!("category-{}", category.id)))
                    .flex()
                    .items_center()
                    .gap(px(6.))
                    .px(px(10.))
                    .py(px(7.))
                    .rounded(px(8.))
                    .cursor_pointer()
                    .bg(if selected {
                        theme::surface()
                    } else {
                        theme::background()
                    })
                    .hover(|style| style.bg(theme::surface()))
                    .on_click(
                        cx.listener(move |this, _, _, cx| this.select_category(id.clone(), cx)),
                    )
                    .child(div().size(px(8.)).rounded(px(999.)).bg(theme::parse_hex(
                        category.color.as_deref(),
                        theme::primary(),
                    )))
                    .child(
                        div()
                            .flex_1()
                            .min_w(px(0.))
                            .text_size(px(13.))
                            .child(category.title.clone()),
                    )
                    .when(selected, |el| {
                        el.child(icon_button(
                            SharedString::from("category-edit"),
                            "\u{270E}",
                            false,
                            cx.listener(|this, _, window, cx| {
                                cx.stop_propagation();
                                this.open_form(Form::EditCategory, window, cx)
                            }),
                        ))
                        .child(icon_button(
                            SharedString::from("category-up"),
                            "\u{2191}",
                            false,
                            cx.listener(|this, _, _, cx| {
                                cx.stop_propagation();
                                this.move_category(-1, cx)
                            }),
                        ))
                        .child(icon_button(
                            SharedString::from("category-down"),
                            "\u{2193}",
                            false,
                            cx.listener(|this, _, _, cx| {
                                cx.stop_propagation();
                                this.move_category(1, cx)
                            }),
                        ))
                    })
                    .into_any_element(),
            );
        }
        if rows.is_empty() && !self.loading {
            rows.push(
                div()
                    .p(px(10.))
                    .text_size(px(12.))
                    .text_color(theme::dim())
                    .child("No categories yet. Use +.")
                    .into_any_element(),
            );
        }
        div()
            .w(px(if compact { 190. } else { 230. }))
            .flex_none()
            .h_full()
            .flex()
            .flex_col()
            .gap(px(6.))
            .p(px(10.))
            .border_r_1()
            .border_color(theme::outline())
            .child(
                div()
                    .flex()
                    .items_center()
                    .justify_between()
                    .child(section_label("Categories"))
                    .child(icon_button(
                        SharedString::from("toggle-new"),
                        "+",
                        false,
                        cx.listener(|this, _, window, cx| this.open_form(Form::New, window, cx)),
                    )),
            )
            .when(matches!(self.form, Form::New | Form::EditCategory), |el| {
                el.child(self.form_panel(cx))
            })
            .child(
                div()
                    .id("category-list")
                    .flex_1()
                    .min_h(px(0.))
                    .flex()
                    .flex_col()
                    .gap(px(2.))
                    .overflow_y_scroll()
                    .children(rows),
            )
    }

    fn group_column(&self, compact: bool, cx: &mut Context<Self>) -> impl IntoElement {
        let mut rows: Vec<AnyElement> = Vec::new();
        for group in &self.groups {
            let active = self.selected_group.as_deref() == Some(group.id.as_str());
            let group_id = group.id.clone();
            rows.push(
                div()
                    .id(SharedString::from(format!("group-{}", group.id)))
                    .flex()
                    .items_center()
                    .gap(px(6.))
                    .px(px(10.))
                    .py(px(7.))
                    .rounded(px(8.))
                    .cursor_pointer()
                    .bg(if active {
                        theme::surface()
                    } else {
                        theme::background()
                    })
                    .hover(|style| style.bg(theme::surface()))
                    .on_click(cx.listener(move |this, _, _, cx| {
                        this.select_group(group_id.clone(), cx)
                    }))
                    .child(
                        div()
                            .size(px(8.))
                            .rounded(px(999.))
                            .bg(theme::parse_hex(group.color.as_deref(), theme::dim())),
                    )
                    .child(
                        div()
                            .flex_1()
                            .min_w(px(0.))
                            .text_size(px(13.))
                            .text_color(if active { theme::text() } else { theme::dim() })
                            .child(group.title.clone()),
                    )
                    .when(active, |el| {
                        el.child(icon_button(
                            SharedString::from("group-edit"),
                            "\u{270E}",
                            false,
                            cx.listener(|this, _, window, cx| {
                                cx.stop_propagation();
                                this.open_form(Form::EditGroup, window, cx)
                            }),
                        ))
                        .child(icon_button(
                            SharedString::from("group-up"),
                            "\u{2191}",
                            false,
                            cx.listener(|this, _, _, cx| {
                                cx.stop_propagation();
                                this.move_group(-1, cx)
                            }),
                        ))
                        .child(icon_button(
                            SharedString::from("group-down"),
                            "\u{2193}",
                            false,
                            cx.listener(|this, _, _, cx| {
                                cx.stop_propagation();
                                this.move_group(1, cx)
                            }),
                        ))
                    })
                    .into_any_element(),
            );
        }
        if rows.is_empty() && !self.loading {
            rows.push(
                div()
                    .p(px(10.))
                    .text_size(px(12.))
                    .text_color(theme::dim())
                    .child("No groups here.")
                    .into_any_element(),
            );
        }
        div()
            .w(px(if compact { 200. } else { 240. }))
            .flex_none()
            .h_full()
            .flex()
            .flex_col()
            .gap(px(6.))
            .p(px(10.))
            .border_r_1()
            .border_color(theme::outline())
            .child(
                div()
                    .flex()
                    .items_center()
                    .justify_between()
                    .child(
                        div()
                            .flex()
                            .flex_col()
                            .child(section_label("Groups"))
                            .child(
                                div()
                                    .text_size(px(11.))
                                    .text_color(theme::dim())
                                    .child(self.selected_category_title()),
                            ),
                    )
                    .child(action_button(
                        SharedString::from("quick-add-group"),
                        "Add group",
                        true,
                        cx.listener(|this, _, _, cx| this.quick_create_group(cx)),
                    )),
            )
            .when(self.form == Form::EditGroup, |el| {
                el.child(self.form_panel(cx))
            })
            .child(
                div()
                    .id("group-list")
                    .flex_1()
                    .min_h(px(0.))
                    .flex()
                    .flex_col()
                    .gap(px(2.))
                    .overflow_y_scroll()
                    .children(rows),
            )
    }

    fn selected_category_title(&self) -> String {
        match self.selected_category.as_deref() {
            None => "Uncategorized".to_string(),
            Some(id) => self
                .categories
                .iter()
                .find(|category| category.id == id)
                .map(|category| category.title.clone())
                .unwrap_or_else(|| "Uncategorized".to_string()),
        }
    }

    fn form_panel(&self, cx: &mut Context<Self>) -> impl IntoElement {
        let heading = match self.form {
            Form::New => "New",
            Form::EditCategory => "Edit category",
            Form::EditGroup => "Edit group",
            Form::None => "",
        };
        let color_buttons: Vec<AnyElement> = [
            "#06b6d4", "#3b82f6", "#8b5cf6", "#ec4899", "#22c55e", "#eab308", "#f97316", "#ef4444",
        ]
        .iter()
        .map(|color| {
            let value = color.to_string();
            let active = self.edit_color == value;
            action_button(
                SharedString::from(format!("color-{color}")),
                "",
                active,
                cx.listener(move |this, _, _, cx| {
                    this.edit_color = value.clone();
                    cx.notify();
                }),
            )
            .into_any_element()
        })
        .collect();
        div()
            .flex()
            .flex_col()
            .gap(px(6.))
            .p(px(8.))
            .rounded(px(8.))
            .border_1()
            .border_color(theme::outline())
            .bg(theme::surface())
            .child(
                div()
                    .text_size(px(11.))
                    .text_color(theme::dim())
                    .child(heading),
            )
            .child(self.name_input.clone())
            .when(self.form != Form::New, |el| {
                el.child(div().flex().flex_wrap().gap(px(4.)).children(color_buttons))
            })
            .child(
                div()
                    .flex()
                    .flex_wrap()
                    .gap(px(4.))
                    .when(self.form == Form::New, |el| {
                        el                        .child(action_button(
                            SharedString::from("add-category"),
                            "Add category",
                            true,
                            cx.listener(|this, _, _, cx| this.submit_new(true, cx)),
                        ))
                    })
                    .when(self.form != Form::New, |el| {
                        el.child(action_button(
                            SharedString::from("save-form"),
                            "Save",
                            true,
                            cx.listener(|this, _, _, cx| this.submit_form(cx)),
                        ))
                    })
                    .child(action_button(
                        SharedString::from("cancel-form"),
                        "Cancel",
                        false,
                        cx.listener(|this, _, _, cx| this.close_form(cx)),
                    )),
            )
            .when(self.form == Form::EditCategory, |el| {
                el.child(
                    div()
                        .flex()
                        .flex_wrap()
                        .gap(px(4.))
                        .child(action_button(
                            SharedString::from("archive-category"),
                            "Archive",
                            false,
                            cx.listener(|this, _, _, cx| this.archive_selected_category(cx)),
                        ))
                        .child(action_button(
                            SharedString::from("delete-category"),
                            "Delete",
                            false,
                            cx.listener(|this, _, _, cx| this.delete_selected_category(cx)),
                        )),
                )
            })
            .when(self.form == Form::EditGroup, |el| {
                el.child(
                    div()
                        .flex()
                        .flex_wrap()
                        .gap(px(4.))
                        .child(action_button(
                            SharedString::from("archive-group"),
                            "Archive",
                            false,
                            cx.listener(|this, _, _, cx| this.archive_selected_group(cx)),
                        ))
                        .child(action_button(
                            SharedString::from("delete-group"),
                            "Delete",
                            false,
                            cx.listener(|this, _, _, cx| this.delete_selected_group(cx)),
                        )),
                )
            })
            .when(self.form == Form::EditGroup, |el| {
                el.child(
                    div()
                        .flex()
                        .flex_col()
                        .gap(px(4.))
                        .child(
                            div()
                                .text_size(px(11.))
                                .text_color(theme::dim())
                                .child("Move to category"),
                        )
                        .children(
                            self.categories
                                .iter()
                                .map(|category| {
                                    let target = category.id.clone();
                                    let label: &'static str = "Move";
                                    action_button(
                                        SharedString::from(format!("move-group-{}", category.id)),
                                        label,
                                        false,
                                        cx.listener(move |this, _, _, cx| {
                                            this.move_group_to_category(target.clone(), cx)
                                        }),
                                    )
                                    .into_any_element()
                                })
                                .collect::<Vec<_>>(),
                        )
                        .child(
                            div().text_size(px(10.)).text_color(theme::dim()).child(
                                self.categories
                                    .iter()
                                    .map(|category| category.title.clone())
                                    .collect::<Vec<_>>()
                                    .join(" / "),
                            ),
                        ),
                )
            })
    }

    fn move_group_to_category(&mut self, category_id: String, cx: &mut Context<Self>) {
        let Some(group_id) = self.selected_group.clone() else {
            return;
        };
        let Some(group) = self
            .groups
            .iter()
            .find(|group| group.id == group_id)
            .cloned()
        else {
            return;
        };
        let title = group.title.clone();
        let color = group.color.clone().unwrap_or_default();
        self.form = Form::None;
        self.loading = true;
        let base = self.base_url.clone();
        cx.spawn(async move |this, cx| {
            let target = category_id.clone();
            let result = cx
                .background_executor()
                .spawn(async move {
                    notes::update_group(&base, &group_id, &title, &target, &color).map(|_| ())
                })
                .await;
            let _ = this.update(cx, |app, cx| {
                app.loading = false;
                match result {
                    Ok(()) => {
                        app.selected_group = None;
                        app.groups.clear();
                        app.items.clear();
                        app.clear_editor(cx);
                        app.load_groups(cx);
                    }
                    Err(error) => app.notes_error = Some(SharedString::from(error)),
                }
                cx.notify();
            });
        })
        .detach();
    }

    fn list_column(&self, cx: &mut Context<Self>) -> impl IntoElement {
        let selected_note = self
            .selected_item
            .as_deref()
            .and_then(|id| self.items.iter().find(|item| item.id == id))
            .cloned();
        let note_menu = if self.note_menu {
            if let Some(item) = selected_note.clone() {
                let star_id = item.id.clone();
                let pin_id = item.id.clone();
                let archive_id = item.id.clone();
                let trash_id = item.id.clone();
                let starred = item.starred != 0;
                let pinned = item.pinned != 0;
                Some(
                    div()
                        .flex()
                        .flex_wrap()
                        .items_center()
                        .justify_end()
                        .gap(px(6.))
                        .px(px(14.))
                        .py(px(8.))
                        .border_b_1()
                        .border_color(theme::outline())
                        .bg(theme::surface())
                        .child(action_button(
                            SharedString::from("menu-star"),
                            if starred { "Unstar" } else { "Star" },
                            false,
                            cx.listener(move |this, _, _, cx| {
                                this.toggle_star(star_id.clone(), !starred, cx)
                            }),
                        ))
                        .child(action_button(
                            SharedString::from("menu-pin"),
                            if pinned { "Unpin" } else { "Pin" },
                            false,
                            cx.listener(move |this, _, _, cx| {
                                this.toggle_pin(pin_id.clone(), !pinned, cx)
                            }),
                        ))
                        .child(action_button(
                            SharedString::from("menu-archive"),
                            "Archive",
                            false,
                            cx.listener(move |this, _, _, cx| {
                                this.archive_item(archive_id.clone(), cx)
                            }),
                        ))
                        .child(action_button(
                            SharedString::from("menu-trash"),
                            "Trash",
                            false,
                            cx.listener(move |this, _, _, cx| {
                                this.trash_item(trash_id.clone(), cx)
                            }),
                        ))
                        .into_any_element(),
                )
            } else {
                Some(
                    div()
                        .px(px(14.))
                        .py(px(8.))
                        .border_b_1()
                        .border_color(theme::outline())
                        .bg(theme::surface())
                        .text_size(px(12.))
                        .text_color(theme::dim())
                        .child("Select a note first")
                        .into_any_element(),
                )
            }
        } else {
            None
        };
        let attach_menu = if self.notes_menu {
            Some(
                div()
                    .flex()
                    .items_center()
                    .justify_end()
                    .gap(px(6.))
                    .px(px(10.))
                    .py(px(6.))
                    .border_t_1()
                    .border_color(theme::outline())
                    .bg(theme::surface())
                    .child(action_button(
                        SharedString::from("menu-attach"),
                        "Attach",
                        false,
                        cx.listener(|this, _, _, cx| {
                            this.media_form = !this.media_form;
                            this.notes_menu = false;
                            cx.notify();
                        }),
                    ))
                    .child(action_button(
                        SharedString::from("menu-refresh"),
                        "Refresh",
                        false,
                        cx.listener(|this, _, _, cx| {
                            this.notes_menu = false;
                            this.reload_view(cx);
                        }),
                    ))
                    .into_any_element(),
            )
        } else {
            None
        };
        div()
            .flex_1()
            .min_w(px(320.))
            .h_full()
            .flex()
            .flex_col()
            .child(
                div()
                    .flex()
                    .flex_wrap()
                    .items_center()
                    .gap(px(8.))
                    .px(px(14.))
                    .py(px(10.))
                    .border_b_1()
                    .border_color(theme::outline())
                    .child(
                        div()
                            .flex_1()
                            .min_w(px(110.))
                            .text_size(px(16.))
                            .font_weight(FontWeight::BOLD)
                            .child(self.group_title()),
                    )
                    .child(icon_button(
                        SharedString::from("note-menu-toggle"),
                        "\u{22EE}",
                        self.note_menu,
                        cx.listener(|this, _, _, cx| {
                            this.note_menu = !this.note_menu;
                            cx.notify();
                        }),
                    )),
            )
            .when_some(note_menu, |el, menu| el.child(menu))
            .when(self.media_form, |el| el.child(self.media_panel(cx)))
            .child(
                div()
                    .flex()
                    .flex_wrap()
                    .items_center()
                    .gap(px(8.))
                    .px(px(14.))
                    .py(px(6.))
                    .child(div().w(px(120.)).flex_none().child(self.date_input.clone()))
                    .child(action_button(
                        SharedString::from("filter-date"),
                        "Filter date",
                        false,
                        cx.listener(|this, _, _, cx| {
                            this.date_filter = this.date_input.read(cx).value().trim().to_string();
                            cx.notify();
                        }),
                    ))
                    .child(action_button(
                        SharedString::from("clear-date"),
                        "Clear",
                        false,
                        cx.listener(|this, _, _, cx| {
                            this.date_filter.clear();
                            this.date_input
                                .update(cx, |input, cx| input.set_text("", cx));
                            cx.notify();
                        }),
                    )),
            )
            .child(self.notice_line())
            .child(
                div()
                    .id("item-list")
                    .flex_1()
                    .min_h(px(0.))
                    .overflow_y_scroll()
                    .px(px(8.))
                    .py(px(4.))
                    .flex()
                    .flex_col()
                    .gap(px(2.))
                    .children(self.item_rows(cx)),
            )
            .when_some(attach_menu, |el, menu| el.child(menu))
            .child(
                div()
                    .flex()
                    .items_end()
                    .gap(px(4.))
                    .px(px(8.))
                    .py(px(8.))
                    .border_t_1()
                    .border_color(theme::outline())
                    .child(
                        div()
                            .flex_1()
                            .min_w(px(120.))
                            .min_h(px(55.))
                            .flex()
                            .items_center()
                            .gap(px(6.))
                            .px(px(15.))
                            .py(px(10.))
                            .rounded(px(25.))
                            .border_1()
                            .border_color(theme::outline())
                            .bg(theme::background())
                            .child(div().flex_1().min_w(px(0.)).child(self.draft.clone()))
                            .child(
                                div()
                                    .id(SharedString::from("composer-attach"))
                                    .flex()
                                    .items_center()
                                    .justify_center()
                                    .size(px(32.))
                                    .rounded(px(999.))
                                    .cursor_pointer()
                                    .text_color(theme::dim())
                                    .text_size(px(22.))
                                    .hover(|style| style.bg(theme::surface()))
                                    .on_click(cx.listener(|this, _, _, cx| {
                                        this.notes_menu = !this.notes_menu;
                                        cx.notify();
                                    }))
                                    .child("+"),
                            ),
                    )
                    .child(
                        div()
                            .id(SharedString::from("toggle-task"))
                            .flex()
                            .items_center()
                            .justify_center()
                            .size(px(44.))
                            .rounded(px(999.))
                            .cursor_pointer()
                            .bg(if self.composer_task {
                                theme::primary()
                            } else {
                                theme::surface()
                            })
                            .text_color(if self.composer_task {
                                theme::background()
                            } else {
                                theme::text()
                            })
                            .text_size(px(18.))
                            .on_click(cx.listener(|this, _, _, cx| {
                                this.composer_task = !this.composer_task;
                                let placeholder = if this.composer_task {
                                    "Add task"
                                } else {
                                    "Add note"
                                };
                                this.draft
                                    .update(cx, |input, cx| input.set_placeholder(placeholder, cx));
                                cx.notify();
                            }))
                            .child("\u{2713}"),
                    )
                    .child(
                        div()
                            .id(SharedString::from("add-note"))
                            .flex()
                            .items_center()
                            .justify_center()
                            .size(px(44.))
                            .rounded(px(999.))
                            .cursor_pointer()
                            .bg(theme::primary())
                            .text_color(theme::background())
                            .text_size(px(18.))
                            .on_click(cx.listener(|this, _, _, cx| this.submit_draft(cx)))
                            .child(if self.composer_task {
                                "\u{2713}"
                            } else {
                                "\u{27A4}"
                            }),
                    ),
            )
    }

    fn media_panel(&self, cx: &mut Context<Self>) -> impl IntoElement {
        div()
            .flex()
            .flex_col()
            .gap(px(6.))
            .px(px(18.))
            .pb(px(10.))
            .child(self.media_input.clone())
            .child(
                div()
                    .flex()
                    .gap(px(6.))
                    .child(action_button(
                        SharedString::from("attach-image"),
                        "Image",
                        false,
                        cx.listener(|this, _, _, cx| this.create_media("image", cx)),
                    ))
                    .child(action_button(
                        SharedString::from("attach-document"),
                        "Document",
                        false,
                        cx.listener(|this, _, _, cx| this.create_media("document", cx)),
                    ))
                    .child(action_button(
                        SharedString::from("attach-audio"),
                        "Audio",
                        false,
                        cx.listener(|this, _, _, cx| this.create_media("audio", cx)),
                    ))
                    .child(action_button(
                        SharedString::from("attach-video"),
                        "Video",
                        false,
                        cx.listener(|this, _, _, cx| this.create_media("video", cx)),
                    )),
            )
    }

    fn filtered_items(&self) -> Vec<Item> {
        if self.date_filter.trim().is_empty() {
            return self.items.clone();
        }
        self.items
            .iter()
            .filter(|item| date_string(item.at) == self.date_filter.trim())
            .cloned()
            .collect()
    }

    fn item_rows(&self, cx: &mut Context<Self>) -> Vec<AnyElement> {
        let items = self.filtered_items();
        if items.is_empty() {
            return vec![
                div()
                    .p(px(12.))
                    .text_size(px(13.))
                    .text_color(theme::dim())
                    .child(if self.loading {
                        "Loading notes..."
                    } else {
                        "No notes here."
                    })
                    .into_any_element(),
            ];
        }
        let mut rows = Vec::new();
        let mut last_day = String::new();
        for item in items {
            let time = if item.at > 0 { item.at } else { now_ms() };
            let day = date_string(time);
            if day != last_day {
                last_day = day;
                rows.push(
                    div()
                        .w_full()
                        .flex()
                        .justify_center()
                        .py(px(6.))
                        .child(
                            div()
                                .px(px(10.))
                                .py(px(4.))
                                .rounded(px(18.))
                                .bg(theme::surface())
                                .child(
                                    div()
                                        .text_size(px(11.))
                                        .font_weight(FontWeight::BOLD)
                                        .text_color(theme::dim())
                                        .child(date_title(time)),
                                ),
                        )
                        .into_any_element(),
                );
            }
            let selected = self.selected_item.as_deref() == Some(item.id.as_str());
            let done = item.is_done();
            let task = item.is_task();
            let media = item.is_media();
            let id = item.id.clone();
            let toggle_id = item.id.clone();
            let media_path = item.media_path();
            let mut bubble = div()
                .flex()
                .flex_col()
                .items_end()
                .w_full()
                .child(
                    div()
                        .id(SharedString::from(format!("item-{}", item.id)))
                        .flex()
                        .gap(px(6.))
                        .items_start()
                        .max_w(px(520.))
                        .mr(px(10.))
                        .my(px(5.))
                        .px(px(8.))
                        .py(px(8.))
                        .rounded(px(20.))
                        .cursor_pointer()
                        .border_1()
                        .border_color(if selected {
                            theme::primary()
                        } else {
                            theme::surface()
                        })
                        .bg(theme::surface())
                        .on_click(cx.listener(move |this, _, window, cx| {
                            this.select_item(id.clone(), window, cx)
                        }))
                        .when(task, |el| {
                            el.child(
                                div()
                                    .id(SharedString::from(format!("done-{}", item.id)))
                                    .mt(px(2.))
                                    .size(px(18.))
                                    .rounded(px(4.))
                                    .border_1()
                                    .border_color(if done {
                                        theme::success()
                                    } else {
                                        theme::dim()
                                    })
                                    .when(done, |el| el.bg(theme::success()))
                                    .cursor_pointer()
                                    .on_click(cx.listener(move |this, _, _, cx| {
                                        cx.stop_propagation();
                                        this.toggle_complete(toggle_id.clone(), !done, cx);
                                    })),
                            )
                        })
                        .child(
                            div()
                                .flex_1()
                                .min_w(px(0.))
                                .flex()
                                .flex_col()
                                .gap(px(2.))
                                .child(
                                    div()
                                        .text_size(px(14.))
                                        .text_color(if done {
                                            theme::dim()
                                        } else {
                                            theme::text()
                                        })
                                        .child(item_label(&item)),
                                )
                                .child(
                                    div()
                                        .flex()
                                        .items_center()
                                        .gap(px(6.))
                                        .text_size(px(10.))
                                        .text_color(theme::dim())
                                        .child(item.type_label())
                                        .child(relative_time(time))
                                        .when(item.starred != 0, |el| el.child("Starred"))
                                        .when(item.pinned != 0, |el| el.child("Pinned")),
                                ),
                        ),
                );
            if selected {
                let star_id = item.id.clone();
                let pin_id = item.id.clone();
                let archive_id = item.id.clone();
                let trash_id = item.id.clone();
                let restore_id = item.id.clone();
                let delete_id = item.id.clone();
                let restore_archive_id = item.id.clone();
                let trash_archive_id = item.id.clone();
                let starred = item.starred != 0;
                let pinned = item.pinned != 0;
                bubble = bubble.child(
                    div()
                        .max_w(px(520.))
                        .mr(px(10.))
                        .mb(px(8.))
                        .p(px(8.))
                        .rounded(px(12.))
                        .border_1()
                        .border_color(theme::outline())
                        .bg(theme::background())
                        .flex()
                        .flex_col()
                        .gap(px(6.))
                        .when(!media, |el| el.child(self.editor.clone()))
                        .when(media, |el| {
                            el.child(
                                div()
                                    .text_size(px(12.))
                                    .text_color(theme::dim())
                                    .child(format!(
                                        "{} / {}",
                                        item.type_label(),
                                        format_bytes(item.media_size().unwrap_or(0))
                                    )),
                            )
                        })
                        .child(
                            div()
                                .flex()
                                .flex_wrap()
                                .gap(px(6.))
                                .when(media, |el| {
                                    let path = media_path.clone();
                                    el.child(action_button(
                                        SharedString::from("open-media"),
                                        "Open",
                                        true,
                                        cx.listener(move |this, _, _, cx| {
                                            if let Some(path) = path.clone() {
                                                this.open_media(path, cx);
                                            }
                                        }),
                                    ))
                                })
                                .when(!media, |el| {
                                    el.child(action_button(
                                        SharedString::from("save-note"),
                                        "Save",
                                        true,
                                        cx.listener(|this, _, _, cx| this.save_editor(cx)),
                                    ))
                                })
                                .when(self.view == View::Trash, |el| {
                                    el.child(action_button(
                                        SharedString::from("restore-note"),
                                        "Restore",
                                        false,
                                        cx.listener(move |this, _, _, cx| {
                                            this.untrash_item(restore_id.clone(), cx)
                                        }),
                                    ))
                                    .child(action_button(
                                        SharedString::from("delete-note"),
                                        "Delete",
                                        false,
                                        cx.listener(move |this, _, _, cx| {
                                            this.delete_item(delete_id.clone(), cx)
                                        }),
                                    ))
                                })
                                .when(self.view == View::Archive, |el| {
                                    el.child(action_button(
                                        SharedString::from("restore-archived"),
                                        "Restore",
                                        false,
                                        cx.listener(move |this, _, _, cx| {
                                            this.restore_item(restore_archive_id.clone(), cx)
                                        }),
                                    ))
                                    .child(action_button(
                                        SharedString::from("trash-archived"),
                                        "Trash",
                                        false,
                                        cx.listener(move |this, _, _, cx| {
                                            this.trash_item(trash_archive_id.clone(), cx)
                                        }),
                                    ))
                                })
                                .when(
                                    !matches!(self.view, View::Trash | View::Archive),
                                    |el| {
                                        el.child(action_button(
                                            SharedString::from("toggle-star"),
                                            if starred { "Unstar" } else { "Star" },
                                            false,
                                            cx.listener(move |this, _, _, cx| {
                                                this.toggle_star(star_id.clone(), !starred, cx)
                                            }),
                                        ))
                                        .child(action_button(
                                            SharedString::from("toggle-pin"),
                                            if pinned { "Unpin" } else { "Pin" },
                                            false,
                                            cx.listener(move |this, _, _, cx| {
                                                this.toggle_pin(pin_id.clone(), !pinned, cx)
                                            }),
                                        ))
                                        .child(action_button(
                                            SharedString::from("archive-note"),
                                            "Archive",
                                            false,
                                            cx.listener(move |this, _, _, cx| {
                                                this.archive_item(archive_id.clone(), cx)
                                            }),
                                        ))
                                        .child(action_button(
                                            SharedString::from("trash-note"),
                                            "Trash",
                                            false,
                                            cx.listener(move |this, _, _, cx| {
                                                this.trash_item(trash_id.clone(), cx)
                                            }),
                                        ))
                                    },
                                ),
                        )
                        .when(
                            self.view == View::Notes && !self.groups.is_empty(),
                            |el| {
                                el.child(
                                    div()
                                        .flex()
                                        .flex_col()
                                        .gap(px(4.))
                                        .child(
                                            div()
                                                .text_size(px(11.))
                                                .text_color(theme::dim())
                                                .child("Move to group"),
                                        )
                                        .children(
                                            self.groups
                                                .iter()
                                                .filter(|group| {
                                                    Some(&group.id)
                                                        != self.selected_group.as_ref()
                                                })
                                                .map(|group| {
                                                    let target = group.id.clone();
                                                    action_button(
                                                        SharedString::from(format!(
                                                            "move-item-{}",
                                                            group.id
                                                        )),
                                                        "Move",
                                                        false,
                                                        cx.listener(move |this, _, _, cx| {
                                                            this.move_item(target.clone(), cx)
                                                        }),
                                                    )
                                                    .into_any_element()
                                                })
                                                .collect::<Vec<_>>(),
                                        ),
                                )
                            },
                        ),
                );
            }
            rows.push(bubble.into_any_element());
        }
        rows
    }

    #[allow(dead_code)]
    fn editor_panel(&self, compact: bool, cx: &mut Context<Self>) -> impl IntoElement {
        let item = self
            .selected_item
            .as_deref()
            .and_then(|id| self.items.iter().find(|item| item.id == id))
            .cloned();
        div()
            .w(px(if compact { 250. } else { 320. }))
            .flex_none()
            .h_full()
            .flex()
            .flex_col()
            .gap(px(8.))
            .p(px(14.))
            .border_l_1()
            .border_color(theme::outline())
            .child(section_label("Note"))
            .when_some(item, |panel, item| {
                let done = item.is_done();
                let starred = item.starred != 0;
                let pinned = item.pinned != 0;
                let media = item.is_media();
                let complete_id = item.id.clone();
                let star_id = item.id.clone();
                let pin_id = item.id.clone();
                let trash_id = item.id.clone();
                let restore_id = item.id.clone();
                let delete_id = item.id.clone();
                let archive_id = item.id.clone();
                let restore_archive_id = item.id.clone();
                let trash_archive_id = item.id.clone();
                let media_path = item.media_path();
                panel
                    .when(!media, |panel| panel.child(self.editor.clone()))
                    .when(media, |panel| {
                        panel.child(
                            div()
                                .flex()
                                .flex_col()
                                .gap(px(4.))
                                .child(
                                    div().text_size(px(13.)).child(
                                        item.media_name().unwrap_or_else(|| item.text.clone()),
                                    ),
                                )
                                .child(div().text_size(px(11.)).text_color(theme::dim()).child(
                                    format!(
                                        "{} / {}",
                                        item.type_label(),
                                        format_bytes(item.media_size().unwrap_or(0))
                                    ),
                                )),
                        )
                    })
                    .child(
                        div()
                            .flex()
                            .items_center()
                            .gap(px(8.))
                            .text_size(px(11.))
                            .text_color(theme::dim())
                            .child(relative_time(item.at))
                            .child(item.type_label()),
                    )
                    .when(media, |panel| {
                        let path = media_path.clone();
                        panel.child(action_button(
                            SharedString::from("open-media"),
                            "Open",
                            true,
                            cx.listener(move |this, _, _, cx| {
                                if let Some(path) = path.clone() {
                                    this.open_media(path, cx);
                                }
                            }),
                        ))
                    })
                    .when(!media, |panel| {
                        panel.child(action_button(
                            SharedString::from("save-note"),
                            "Save",
                            true,
                            cx.listener(|this, _, _, cx| this.save_editor(cx)),
                        ))
                    })
                    .when(self.view == View::Trash, |panel| {
                        panel.child(
                            div()
                                .flex()
                                .gap(px(6.))
                                .child(action_button(
                                    SharedString::from("restore-note"),
                                    "Restore",
                                    true,
                                    cx.listener(move |this, _, _, cx| {
                                        this.untrash_item(restore_id.clone(), cx)
                                    }),
                                ))
                                .child(action_button(
                                    SharedString::from("delete-note"),
                                    "Delete",
                                    false,
                                    cx.listener(move |this, _, _, cx| {
                                        this.delete_item(delete_id.clone(), cx)
                                    }),
                                )),
                        )
                    })
                    .when(self.view == View::Archive, |panel| {
                        panel.child(
                            div()
                                .flex()
                                .gap(px(6.))
                                .child(action_button(
                                    SharedString::from("restore-archived"),
                                    "Restore",
                                    true,
                                    cx.listener(move |this, _, _, cx| {
                                        this.restore_item(restore_archive_id.clone(), cx)
                                    }),
                                ))
                                .child(action_button(
                                    SharedString::from("trash-archived"),
                                    "Trash",
                                    false,
                                    cx.listener(move |this, _, _, cx| {
                                        this.trash_item(trash_archive_id.clone(), cx)
                                    }),
                                )),
                        )
                    })
                    .when(!matches!(self.view, View::Trash | View::Archive), |panel| {
                        panel
                            .child(
                                div()
                                    .flex()
                                    .flex_wrap()
                                    .gap(px(6.))
                                    .child(action_button(
                                        SharedString::from("toggle-done"),
                                        if done { "Undo" } else { "Done" },
                                        false,
                                        cx.listener(move |this, _, _, cx| {
                                            this.toggle_complete(complete_id.clone(), !done, cx)
                                        }),
                                    ))
                                    .child(action_button(
                                        SharedString::from("toggle-star"),
                                        if starred { "Unstar" } else { "Star" },
                                        false,
                                        cx.listener(move |this, _, _, cx| {
                                            this.toggle_star(star_id.clone(), !starred, cx)
                                        }),
                                    ))
                                    .child(action_button(
                                        SharedString::from("toggle-pin"),
                                        if pinned { "Unpin" } else { "Pin" },
                                        false,
                                        cx.listener(move |this, _, _, cx| {
                                            this.toggle_pin(pin_id.clone(), !pinned, cx)
                                        }),
                                    ))
                                    .child(action_button(
                                        SharedString::from("archive-note"),
                                        "Archive",
                                        false,
                                        cx.listener(move |this, _, _, cx| {
                                            this.archive_item(archive_id.clone(), cx)
                                        }),
                                    ))
                                    .child(action_button(
                                        SharedString::from("trash-note"),
                                        "Trash",
                                        false,
                                        cx.listener(move |this, _, _, cx| {
                                            this.trash_item(trash_id.clone(), cx)
                                        }),
                                    )),
                            )
                            .when(
                                self.view == View::Notes && !self.groups.is_empty(),
                                |panel| {
                                    panel.child(
                                        div()
                                            .flex()
                                            .flex_col()
                                            .gap(px(4.))
                                            .child(
                                                div()
                                                    .text_size(px(11.))
                                                    .text_color(theme::dim())
                                                    .child("Move to group"),
                                            )
                                            .children(
                                                self.groups
                                                    .iter()
                                                    .filter(|group| {
                                                        Some(&group.id)
                                                            != self.selected_group.as_ref()
                                                    })
                                                    .map(|group| {
                                                        let target = group.id.clone();
                                                        action_button(
                                                            SharedString::from(format!(
                                                                "move-item-{}",
                                                                group.id
                                                            )),
                                                            "Move",
                                                            false,
                                                            cx.listener(move |this, _, _, cx| {
                                                                this.move_item(target.clone(), cx)
                                                            }),
                                                        )
                                                        .into_any_element()
                                                    })
                                                    .collect::<Vec<_>>(),
                                            )
                                            .child(
                                                div()
                                                    .text_size(px(10.))
                                                    .text_color(theme::dim())
                                                    .child(
                                                        self.groups
                                                            .iter()
                                                            .filter(|group| {
                                                                Some(&group.id)
                                                                    != self.selected_group.as_ref()
                                                            })
                                                            .map(|group| group.title.clone())
                                                            .collect::<Vec<_>>()
                                                            .join(" / "),
                                                    ),
                                            ),
                                    )
                                },
                            )
                    })
            })
            .when(self.selected_item.is_none(), |panel| {
                panel.child(
                    div()
                        .text_size(px(13.))
                        .text_color(theme::dim())
                        .child("Select a note to open the editor."),
                )
            })
            .into_any_element()
    }

    fn notice_line(&self) -> impl IntoElement {
        let error = self
            .notes_error
            .clone()
            .or_else(|| self.snapshot.error.clone().map(SharedString::from));
        div()
            .px(px(18.))
            .py(px(2.))
            .text_size(px(12.))
            .text_color(theme::error())
            .child(error.unwrap_or_default())
            .when_some(self.status_message.clone(), |el, message| {
                el.child(div().text_color(theme::success()).child(message))
            })
    }

    fn settings_view(&self, cx: &mut Context<Self>) -> impl IntoElement {
        let storage = self
            .plan
            .as_ref()
            .map(|plan| {
                format!(
                    "{} of {}",
                    format_bytes(plan.used_storage_bytes),
                    format_bytes(plan.total_storage_bytes)
                )
            })
            .unwrap_or_else(|| "unknown".to_string());
        let plan_label = self
            .plan
            .as_ref()
            .map(|plan| {
                if plan.plan_expired {
                    "expired".to_string()
                } else if plan.has_plan {
                    "active".to_string()
                } else {
                    "free".to_string()
                }
            })
            .unwrap_or_else(|| "unknown".to_string());
        let key_type = self
            .plan
            .as_ref()
            .and_then(|plan| plan.key_type.clone())
            .unwrap_or_else(|| "none".to_string());
        let devices: Vec<AnyElement> = self
            .devices
            .iter()
            .map(|device| {
                let id = device.id.clone();
                div()
                    .flex()
                    .items_center()
                    .justify_between()
                    .py(px(4.))
                    .child(div().text_size(px(12.)).child(format!(
                        "{} / {}",
                        device.title,
                        relative_time(device.last_at)
                    )))
                    .child(action_button(
                        SharedString::from(format!("disable-{}", device.id)),
                        "Disable",
                        false,
                        cx.listener(move |this, _, _, cx| this.disable_device(id.clone(), cx)),
                    ))
                    .into_any_element()
            })
            .collect();
        let access_words = self
            .access_key
            .as_ref()
            .filter(|key| key.available)
            .map(|key| key.words.clone());
        div()
            .id("settings")
            .flex_1()
            .min_w(px(0.))
            .h_full()
            .overflow_y_scroll()
            .p(px(20.))
            .flex()
            .flex_col()
            .gap(px(16.))
            .child(section_title("Appearance"))
            .child(
                div()
                    .flex()
                    .gap(px(6.))
                    .child(action_button(
                        SharedString::from("theme-dark"),
                        "Dark",
                        self.theme_name == "dark",
                        cx.listener(|this, _, _, cx| this.set_theme("dark", cx)),
                    ))
                    .child(action_button(
                        SharedString::from("theme-light"),
                        "Light",
                        self.theme_name == "light",
                        cx.listener(|this, _, _, cx| this.set_theme("light", cx)),
                    ))
                    .child(action_button(
                        SharedString::from("theme-amoled"),
                        "AMOLED",
                        self.theme_name == "amoled",
                        cx.listener(|this, _, _, cx| this.set_theme("amoled", cx)),
                    )),
            )
            .child(section_title("Account"))
            .child(self.detail_row("Email", self.email_address.clone()))
            .child(self.detail_row("Plan", plan_label))
            .child(self.detail_row("Storage", storage))
            .child(self.detail_row("Key type", key_type))
            .child(
                div()
                    .flex()
                    .flex_col()
                    .gap(px(4.))
                    .child(
                        div()
                            .text_size(px(12.))
                            .text_color(theme::dim())
                            .child("Devices"),
                    )
                    .children(devices)
                    .when(self.devices.is_empty(), |el| {
                        el.child(
                            div()
                                .text_size(px(12.))
                                .text_color(theme::dim())
                                .child("No devices."),
                        )
                    }),
            )
            .child(
                div()
                    .flex()
                    .flex_col()
                    .gap(px(4.))
                    .child(
                        div()
                            .text_size(px(12.))
                            .text_color(theme::dim())
                            .child("Access key"),
                    )
                    .when_some(access_words, |el, words| {
                        el.child(div().text_size(px(12.)).child(words.clone()))
                            .child(action_button(
                                SharedString::from("copy-access-key"),
                                "Copy",
                                false,
                                cx.listener(move |this, _, _, cx| {
                                    this.copy_text(words.clone(), cx)
                                }),
                            ))
                    })
                    .when(
                        self.access_key
                            .as_ref()
                            .map(|key| !key.available)
                            .unwrap_or(true),
                        |el| {
                            el.child(
                                div()
                                    .text_size(px(12.))
                                    .text_color(theme::dim())
                                    .child("Not available on this device."),
                            )
                        },
                    ),
            )
            .child(section_title("Sync"))
            .child(self.detail_row("State", self.sync_label()))
            .child(self.detail_row("Pending", self.snapshot.pending_changes.to_string()))
            .child(self.detail_row("Last sync", self.last_sync_label()))
            .child(
                div()
                    .flex()
                    .gap(px(6.))
                    .child(action_button(
                        SharedString::from("sync-now"),
                        "Sync now",
                        true,
                        cx.listener(|this, _, _, cx| this.sync_now(cx)),
                    ))
                    .child(action_button(
                        SharedString::from("reload-settings"),
                        "Reload",
                        false,
                        cx.listener(|this, _, _, cx| this.load_settings(cx)),
                    )),
            )
            .child(section_title("Backup"))
            .child(self.backup_input.clone())
            .child(
                div()
                    .flex()
                    .gap(px(6.))
                    .child(action_button(
                        SharedString::from("backup-create"),
                        "Create backup",
                        true,
                        cx.listener(|this, _, _, cx| this.backup_create(cx)),
                    ))
                    .child(action_button(
                        SharedString::from("backup-restore"),
                        "Restore",
                        false,
                        cx.listener(|this, _, _, cx| this.backup_restore(cx)),
                    )),
            )
            .when(!self.backup_path.is_empty(), |el| {
                el.child(
                    div()
                        .text_size(px(11.))
                        .text_color(theme::dim())
                        .child(self.backup_path.clone()),
                )
            })
            .child(self.notice_line())
    }

    fn detail_row(&self, label: &'static str, value: String) -> impl IntoElement {
        div()
            .flex()
            .items_center()
            .justify_between()
            .py(px(3.))
            .child(
                div()
                    .text_size(px(12.))
                    .text_color(theme::dim())
                    .child(label),
            )
            .child(div().text_size(px(12.)).child(value))
    }

    fn account_view(&self, cx: &mut Context<Self>) -> impl IntoElement {
        let kind = self
            .step
            .as_ref()
            .map(|step| step.kind.clone())
            .unwrap_or_default();
        let keys_ready = self
            .step
            .as_ref()
            .and_then(|step| step.keys.as_ref())
            .is_some();
        let new_key = self.new_access_key.clone();
        div()
            .id("account")
            .flex_1()
            .min_w(px(0.))
            .h_full()
            .overflow_y_scroll()
            .p(px(20.))
            .flex()
            .flex_col()
            .gap(px(12.))
            .child(section_title("Account state"))
            .child(div().text_size(px(14.)).child(if kind.is_empty() {
                "Unknown".to_string()
            } else {
                kind.replace('_', " ")
            }))
            .child(action_button(
                SharedString::from("refresh-step"),
                "Refresh",
                false,
                cx.listener(|this, _, _, cx| this.load_step(cx)),
            ))
            .when(kind == "signed_out", |el| {
                el.child(section_title("Sign in or sign up"))
                    .child(self.email_input.clone())
                    .child(self.password_input.clone())
                    .child(
                        div()
                            .flex()
                            .flex_wrap()
                            .gap(px(6.))
                            .child(action_button(
                                SharedString::from("sign-in"),
                                "Sign in",
                                true,
                                cx.listener(|this, _, _, cx| this.sign_in(cx)),
                            ))
                            .child(action_button(
                                SharedString::from("sign-up"),
                                "Sign up",
                                false,
                                cx.listener(|this, _, _, cx| this.sign_up(cx)),
                            ))
                            .child(action_button(
                                SharedString::from("reset-password"),
                                "Send reset code",
                                false,
                                cx.listener(|this, _, _, cx| this.reset_password(cx)),
                            ))
                            .child(action_button(
                                SharedString::from("resend-code"),
                                "Resend code",
                                false,
                                cx.listener(|this, _, _, cx| this.resend_code(cx)),
                            )),
                    )
                    .child(section_title("Email code"))
                    .child(self.code_input.clone())
                    .child(action_button(
                        SharedString::from("verify-code"),
                        "Verify",
                        false,
                        cx.listener(|this, _, _, cx| this.verify_code(cx)),
                    ))
            })
            .when(kind == "register_device", |el| {
                el.child(section_title("Register this device"))
                    .child(self.name_input.clone())
                    .child(action_button(
                        SharedString::from("register-device"),
                        "Register device",
                        true,
                        cx.listener(|this, _, _, cx| this.register_device(cx)),
                    ))
            })
            .when(kind == "choose_key_type", |el| {
                el.child(section_title("Choose a key type"))
                    .child(
                        div().text_size(px(12.)).text_color(theme::dim()).child(
                            "Use an access key or a password to protect the encryption key.",
                        ),
                    )
                    .child(
                        div()
                            .flex()
                            .gap(px(6.))
                            .child(action_button(
                                SharedString::from("create-access-key"),
                                "Use access key",
                                true,
                                cx.listener(|this, _, _, cx| this.create_access_key(cx)),
                            ))
                            .child(action_button(
                                SharedString::from("create-password-key"),
                                "Use password",
                                false,
                                cx.listener(|this, _, _, cx| this.create_password_key(cx)),
                            )),
                    )
                    .child(self.password_input.clone())
                    .when_some(new_key.clone(), |el, words| {
                        el.child(div().text_size(px(12.)).child(words.clone()))
                            .child(action_button(
                                SharedString::from("copy-new-key"),
                                "Copy access key",
                                false,
                                cx.listener(move |this, _, _, cx| {
                                    this.copy_text(words.clone(), cx)
                                }),
                            ))
                    })
            })
            .when(kind == "unlock_password", |el| {
                el.child(section_title("Unlock with password"))
                    .child(self.password_input.clone())
                    .child(action_button(
                        SharedString::from("unlock-password"),
                        "Unlock",
                        true,
                        cx.listener(|this, _, _, cx| this.unlock_password(cx)),
                    ))
            })
            .when(kind == "unlock_access_key", |el| {
                el.child(section_title("Unlock with access key"))
                    .child(self.words_input.clone())
                    .child(action_button(
                        SharedString::from("unlock-access-key"),
                        "Unlock",
                        true,
                        cx.listener(|this, _, _, cx| this.unlock_access_key(cx)),
                    ))
            })
            .when(!keys_ready && kind.starts_with("unlock_"), |el| {
                el.child(
                    div()
                        .text_size(px(12.))
                        .text_color(theme::error())
                        .child("The core did not send keys for this device."),
                )
            })
            .when(kind == "ready", |el| {
                el.child(section_title("Signed in"))
                    .child(self.email_input.clone())
                    .child(
                        div()
                            .flex()
                            .gap(px(6.))
                            .child(action_button(
                                SharedString::from("sign-out"),
                                "Sign out",
                                false,
                                cx.listener(|this, _, _, cx| this.sign_out(cx)),
                            ))
                            .child(action_button(
                                SharedString::from("refresh-account"),
                                "Refresh",
                                false,
                                cx.listener(|this, _, _, cx| this.load_step(cx)),
                            )),
                    )
                    .child(section_title("Change key password"))
                    .child(self.password_input.clone())
                    .child(action_button(
                        SharedString::from("change-key-password"),
                        "Change key password",
                        false,
                        cx.listener(|this, _, _, cx| this.change_key_password(cx)),
                    ))
            })
            .child(self.notice_line())
    }

    fn footer(&self) -> impl IntoElement {
        div()
            .flex()
            .items_center()
            .justify_between()
            .px(px(20.))
            .py(px(7.))
            .border_t_1()
            .border_color(theme::outline())
            .child(
                div()
                    .text_size(px(11.))
                    .text_color(theme::dim())
                    .child(format!(
                        "{} / {} / {} pending / last sync {}",
                        self.phase_label(),
                        self.sync_label(),
                        self.snapshot.pending_changes,
                        self.last_sync_label()
                    )),
            )
            .child(
                div()
                    .text_size(px(11.))
                    .text_color(theme::dim())
                    .child(format!("{} / {}", self.account_label(), self.base_url)),
            )
    }
}

impl Render for TipotApp {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let compact = window.bounds().size.width < px(1120.);
        div()
            .size_full()
            .flex()
            .flex_col()
            .bg(theme::background())
            .text_color(theme::text())
            .child(self.header())
            .child(self.workspace(compact, cx))
            .child(self.footer())
    }
}

trait DefaultPair {
    fn unwrap_or_default_pair(self) -> (String, Option<String>);
}

impl DefaultPair for Option<(String, Option<String>)> {
    fn unwrap_or_default_pair(self) -> (String, Option<String>) {
        self.unwrap_or((String::new(), None))
    }
}

fn section_label(text: &'static str) -> impl IntoElement {
    div()
        .text_size(px(11.))
        .text_color(theme::dim())
        .child(text)
}

fn section_title(text: &'static str) -> impl IntoElement {
    div()
        .text_size(px(13.))
        .font_weight(FontWeight::BOLD)
        .child(text)
}

fn action_button(
    id: SharedString,
    label: &'static str,
    primary: bool,
    listener: impl Fn(&ClickEvent, &mut Window, &mut App) + 'static,
) -> impl IntoElement {
    div()
        .id(id)
        .flex()
        .items_center()
        .justify_center()
        .px(px(12.))
        .py(px(7.))
        .rounded(px(8.))
        .cursor_pointer()
        .bg(if primary {
            theme::primary()
        } else {
            theme::surface()
        })
        .text_color(if primary {
            theme::background()
        } else {
            theme::text()
        })
        .text_size(px(12.))
        .on_click(listener)
        .child(label)
}

fn icon_button(
    id: SharedString,
    glyph: &'static str,
    primary: bool,
    listener: impl Fn(&ClickEvent, &mut Window, &mut App) + 'static,
) -> impl IntoElement {
    div()
        .id(id)
        .flex()
        .items_center()
        .justify_center()
        .size(px(26.))
        .rounded(px(8.))
        .cursor_pointer()
        .bg(if primary {
            theme::primary()
        } else {
            theme::surface()
        })
        .text_color(if primary {
            theme::background()
        } else {
            theme::text()
        })
        .text_size(px(14.))
        .on_click(listener)
        .child(glyph)
}

fn item_label(item: &Item) -> String {
    if item.is_media() {
        return item.media_name().unwrap_or_else(|| item.text.clone());
    }
    item.text.clone()
}

fn relative_time(at: i64) -> String {
    if at <= 0 {
        return String::new();
    }
    let seconds = ((now_ms() - at).max(0)) / 1000;
    if seconds < 60 {
        format!("{seconds}s")
    } else if seconds < 3600 {
        format!("{}m", seconds / 60)
    } else if seconds < 86_400 {
        format!("{}h", seconds / 3600)
    } else {
        format!("{}d", seconds / 86_400)
    }
}

fn now_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|elapsed| elapsed.as_millis() as i64)
        .unwrap_or(0)
}

#[repr(C)]
struct LocalTime {
    tm_sec: i32,
    tm_min: i32,
    tm_hour: i32,
    tm_mday: i32,
    tm_mon: i32,
    tm_year: i32,
    tm_wday: i32,
    tm_yday: i32,
    tm_isdst: i32,
    tm_gmtoff: i64,
    tm_zone: *const i8,
}

unsafe extern "C" {
    fn localtime_r(timep: *const i64, result: *mut LocalTime) -> *mut LocalTime;
}

const WEEKDAYS: [&str; 7] = [
    "Sunday",
    "Monday",
    "Tuesday",
    "Wednesday",
    "Thursday",
    "Friday",
    "Saturday",
];

const MONTHS: [&str; 12] = [
    "January",
    "February",
    "March",
    "April",
    "May",
    "June",
    "July",
    "August",
    "September",
    "October",
    "November",
    "December",
];

fn local_parts(ms: i64) -> (i64, i64, i64) {
    let seconds = ms.div_euclid(1000);
    let mut time: LocalTime = unsafe { std::mem::zeroed() };
    let result = unsafe { localtime_r(&seconds, &mut time) };
    if result.is_null() {
        return (1970, 1, 1);
    }
    (
        i64::from(time.tm_year) + 1900,
        i64::from(time.tm_mon) + 1,
        i64::from(time.tm_mday),
    )
}

fn days_from_civil(year: i64, month: i64, day: i64) -> i64 {
    let y = year - i64::from(month <= 2);
    let era = if y >= 0 { y } else { y - 399 } / 400;
    let yoe = y - era * 400;
    let mp = month + if month > 2 { -3 } else { 9 };
    let doy = (153 * mp + 2) / 5 + day - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    era * 146_097 + doe - 719_468
}

fn local_day_number(ms: i64) -> i64 {
    let (year, month, day) = local_parts(ms);
    days_from_civil(year, month, day)
}

fn weekday_name(days: i64) -> &'static str {
    WEEKDAYS[(days + 4).rem_euclid(7) as usize]
}

fn date_title(ms: i64) -> String {
    let days = local_day_number(ms);
    let today = local_day_number(now_ms());
    let diff = today - days;
    if diff <= 0 {
        return "Today".to_string();
    }
    if diff == 1 {
        return "Yesterday".to_string();
    }
    if diff <= 6 {
        return weekday_name(days).to_string();
    }
    let (year, month, day) = local_parts(ms);
    format!("{} {}, {}", MONTHS[(month - 1) as usize], day, year)
}

fn format_group_date_title() -> String {
    let days = local_day_number(now_ms());
    let (_, month, day) = local_parts(now_ms());
    format!("{} {:02}, {}", MONTHS[(month - 1) as usize], day, weekday_name(days))
}

fn date_string(ms: i64) -> String {
    let (year, month, day) = local_parts(ms);
    format!("{year:04}-{month:02}-{day:02}")
}

fn format_bytes(bytes: i64) -> String {
    const KB: f64 = 1024.0;
    const MB: f64 = KB * 1024.0;
    const GB: f64 = MB * 1024.0;
    let value = bytes.max(0) as f64;
    if value >= GB {
        format!("{:.1} GB", value / GB)
    } else if value >= MB {
        format!("{:.1} MB", value / MB)
    } else if value >= KB {
        format!("{:.1} KB", value / KB)
    } else {
        format!("{bytes} B")
    }
}
