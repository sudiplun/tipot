mod account_view;
mod actions;
mod composer;
mod dialogs;
mod groups;
mod lock_view;
mod notes_view;
mod settings_view;
mod sidebar;
mod widgets;

use std::collections::{HashMap, HashSet};
use std::path::PathBuf;
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::{Duration, Instant, SystemTime};

use gpui::{
    App, Context, Entity, FocusHandle, Focusable, KeyBinding, ListAlignment, ListOffset, ListState,
    Pixels, Point, Render, ScrollHandle, Subscription, Window, actions, deferred, div, prelude::*,
    px,
};

use self::lock_view::Lock;
use crate::account::{self, AccessKey, Device, Plan, Step};
use crate::core_client::{self, CoreSnapshot};
use crate::core_process::{self, CoreProcess, Paths};
use crate::dates;
use crate::notes::{self, Category, Collection, Group, Item, Library, Preview, Reply};
use crate::settings;
use crate::text_input::TextInput;
use crate::theme;

actions!(
    tipot,
    [
        OpenSearch,
        OpenSettings,
        NewGroup,
        NewCategory,
        FocusComposer,
        ToggleTaskMode,
        AttachFiles,
        SyncNow,
        ShowShortcuts,
        LockNow,
        Dismiss,
        PreviousGroup,
        NextGroup,
        FocusNext,
        FocusPrevious,
        TargetUp,
        TargetDown,
        TargetPick,
        NoteUp,
        NoteDown,
        NoteEdit,
        NoteReply,
        NoteCopy,
        NoteStar,
        NotePin,
        NoteMove,
        NoteComplete,
        NoteTrash,
        NoteSelectAll,
        Quit,
    ]
);

pub fn init(cx: &mut App) {
    let root = Some("Tipot");
    let list = Some("NoteList");
    let targets = Some("TargetList");
    cx.bind_keys([
        KeyBinding::new(primary!("k"), OpenSearch, root),
        KeyBinding::new(primary!("f"), OpenSearch, root),
        KeyBinding::new(primary!(","), OpenSettings, root),
        KeyBinding::new(primary!("n"), NewGroup, root),
        KeyBinding::new(primary!("shift-n"), NewCategory, root),
        KeyBinding::new(primary!("l"), FocusComposer, root),
        KeyBinding::new(primary!("t"), ToggleTaskMode, root),
        KeyBinding::new(primary!("o"), AttachFiles, root),
        KeyBinding::new(primary!("r"), SyncNow, root),
        KeyBinding::new("?", ShowShortcuts, Some("Tipot && !TextInput")),
        KeyBinding::new(primary!("/"), ShowShortcuts, root),
        KeyBinding::new(primary!("shift-l"), LockNow, root),
        KeyBinding::new("escape", Dismiss, root),
        KeyBinding::new("alt-up", PreviousGroup, root),
        KeyBinding::new("alt-down", NextGroup, root),
        KeyBinding::new("tab", FocusNext, root),
        KeyBinding::new("shift-tab", FocusPrevious, root),
        KeyBinding::new("up", TargetUp, targets),
        KeyBinding::new("down", TargetDown, targets),
        KeyBinding::new("enter", TargetPick, targets),
        KeyBinding::new("up", NoteUp, list),
        KeyBinding::new("down", NoteDown, list),
        KeyBinding::new("enter", NoteEdit, list),
        KeyBinding::new("e", NoteEdit, list),
        KeyBinding::new("r", NoteReply, list),
        KeyBinding::new(primary!("c"), NoteCopy, list),
        KeyBinding::new("s", NoteStar, list),
        KeyBinding::new("p", NotePin, list),
        KeyBinding::new("m", NoteMove, list),
        KeyBinding::new("space", NoteComplete, list),
        KeyBinding::new("delete", NoteTrash, list),
        KeyBinding::new(primary!("a"), NoteSelectAll, list),
    ]);
    cx.on_action(|_: &Quit, cx| cx.quit());
    #[cfg(target_os = "macos")]
    {
        cx.bind_keys([
            KeyBinding::new("backspace", NoteTrash, list),
            KeyBinding::new("cmd-q", Quit, None),
            KeyBinding::new("cmd-w", Quit, None),
        ]);
        cx.set_menus(
            [gpui::Menu::new("Tipot").items([gpui::MenuItem::action("Quit Tipot", Quit)])],
        );
    }
}

const POLL: Duration = Duration::from_secs(2);
const GOOGLE_POLL: Duration = Duration::from_secs(1);
const TOAST_TIME: Duration = Duration::from_secs(6);
const DEFAULT_COLOR: &str = "#06b6d4";

#[derive(Clone, Debug, PartialEq)]
enum Phase {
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

#[derive(Clone, Copy, Debug, PartialEq)]
enum Pane {
    Nav,
    Groups,
    Content,
}

#[derive(Clone, Copy, Debug, PartialEq)]
enum WindowLayout {
    Wide,
    Medium,
    Narrow,
}

#[derive(Clone, Debug, PartialEq)]
enum Source {
    Nothing,
    Group(String),
    Search(String),
    Starred,
    Recent,
    Archive,
    Trash,
}

impl Source {
    fn fetch(&self, base: &str) -> Result<Collection, String> {
        let items = match self {
            Source::Nothing => Vec::new(),
            Source::Group(id) => notes::items(base, id)?,
            Source::Search(query) if query.is_empty() => Vec::new(),
            Source::Search(query) => notes::search(base, query)?,
            Source::Starred => notes::starred(base)?,
            Source::Recent => notes::recent(base)?,
            Source::Archive => return notes::archive_collection(base),
            Source::Trash => return notes::trash_collection(base),
        };
        Ok(Collection {
            items,
            ..Collection::default()
        })
    }
}

#[derive(Clone, Debug, PartialEq)]
enum Row {
    Day(i64),
    Section(&'static str),
    Note(Item),
    Group(Group),
    Category(Category),
}

impl Row {
    fn stored(&self) -> Option<(Kind, String)> {
        match self {
            Row::Group(group) => Some((Kind::Groups, group.id.clone())),
            Row::Category(category) => Some((Kind::Categories, category.id.clone())),
            _ => None,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
enum Kind {
    Items,
    Groups,
    Categories,
}

impl Kind {
    fn path(self) -> &'static str {
        match self {
            Kind::Items => "items",
            Kind::Groups => "groups",
            Kind::Categories => "categories",
        }
    }

    fn noun(self, count: usize) -> String {
        match (self, count) {
            (Kind::Items, 1) => "Note".to_string(),
            (Kind::Items, count) => format!("{count} notes"),
            (Kind::Groups, 1) => "Group".to_string(),
            (Kind::Groups, count) => format!("{count} groups"),
            (Kind::Categories, 1) => "Category".to_string(),
            (Kind::Categories, count) => format!("{count} categories"),
        }
    }
}

#[derive(Clone, Debug)]
struct Undo {
    kind: Kind,
    ids: Vec<String>,
    action: &'static str,
}

#[derive(Clone, Debug)]
struct Toast {
    id: u64,
    text: String,
    error: bool,
    undo: Option<Undo>,
}

#[derive(Clone, Debug, PartialEq)]
enum MenuKind {
    Note(String),
    Group(String),
    Category(String),
}

#[derive(Clone, Debug)]
struct Menu {
    kind: MenuKind,
    position: Point<Pixels>,
}

#[derive(Clone, Debug)]
enum ConfirmAction {
    DeleteForever { kind: Kind, ids: Vec<String> },
    EmptyTrash,
    DisableDevice(String),
    RestoreBackup(PathBuf),
}

#[derive(Clone, Debug)]
enum Dialog {
    Category(Option<String>),
    Group(Option<String>),
    MoveNotes(Vec<String>),
    GoToDate {
        year: i64,
        month: i64,
    },
    Confirm {
        title: String,
        body: String,
        label: &'static str,
        action: ConfirmAction,
    },
    ProfileName,
    SyncInterval,
    AppLock {
        on: bool,
    },
    SignOut {
        can_keep: bool,
    },
    Shortcuts,
}

#[derive(Clone, Copy, Debug, PartialEq)]
enum AuthMode {
    SignIn,
    SignUp,
    Code,
    Forgot,
    ResetCode,
    NewPassword,
}

struct Inputs {
    draft: Entity<TextInput>,
    name: Entity<TextInput>,
    seconds: Entity<TextInput>,
    search: Entity<TextInput>,
    email: Entity<TextInput>,
    password: Entity<TextInput>,
    confirm: Entity<TextInput>,
    code: Entity<TextInput>,
    words: Entity<TextInput>,
    device: Entity<TextInput>,
    pin: Entity<TextInput>,
    pin_again: Entity<TextInput>,
}

pub struct TipotApp {
    paths: Paths,
    core: CoreProcess,
    base_url: String,
    phase: Phase,
    snapshot: CoreSnapshot,
    view: View,
    pane: Pane,
    window_layout: WindowLayout,
    root_focus: FocusHandle,
    list_focus: FocusHandle,
    dialog_focus: FocusHandle,
    dialog_area: FocusHandle,
    move_scroll: ScrollHandle,
    move_target: Option<String>,
    inputs: Inputs,
    library: Library,
    previews: HashMap<String, Preview>,
    collection: Collection,
    rows: Vec<Row>,
    rows_source: Source,
    list: ListState,
    selected_category: Option<String>,
    selected_group: Option<String>,
    selected_notes: Vec<String>,
    selected_stored: Option<(Kind, String)>,
    search_query: String,
    drafts: HashMap<String, String>,
    reply_to: Option<Reply>,
    editing: Option<String>,
    stashed_draft: String,
    task_mode: bool,
    uploading: usize,
    pending_reveal: Option<String>,
    library_ready: bool,
    preferences_ready: bool,
    menu: Option<Menu>,
    dialog: Option<Dialog>,
    dialog_error: Option<String>,
    dialog_color: String,
    dialog_category: Option<String>,
    dialog_show_time: bool,
    dialog_border: bool,
    keep_notes: bool,
    toast: Option<Toast>,
    toast_count: u64,
    downloading: HashSet<String>,
    start_error: Option<String>,
    step: Option<Step>,
    plan: Option<Plan>,
    devices: Vec<Device>,
    access_key: Option<AccessKey>,
    show_access_key: bool,
    focused_step: String,
    email_address: String,
    kept_email: String,
    auth_mode: AuthMode,
    password_key: bool,
    change_password: bool,
    account_busy: bool,
    google_url: Option<String>,
    google_run: u64,
    account_error: Option<String>,
    account_info: Option<String>,
    new_access_key: Option<String>,
    hour24: bool,
    profile_name: String,
    sync_seconds: u32,
    device_id: String,
    lock: Lock,
    lock_on: bool,
    lock_busy: bool,
    lock_focus: bool,
    lock_error: Option<String>,
    left_at: Option<SystemTime>,
    backup_path: String,
    focus_requested: Arc<AtomicBool>,
    _subscriptions: Vec<Subscription>,
}

fn submit_handler(
    app: gpui::WeakEntity<TipotApp>,
    action: fn(&mut TipotApp, &mut Window, &mut Context<TipotApp>),
) -> impl Fn(&mut Window, &mut App) + 'static {
    move |window, cx| {
        let _ = app.update(cx, |app, cx| action(app, window, cx));
    }
}

impl TipotApp {
    pub fn new(
        window: &mut Window,
        cx: &mut Context<Self>,
        focus_requested: Arc<AtomicBool>,
    ) -> Self {
        let app = cx.weak_entity();
        let paste_app = app.clone();
        let account_input = |placeholder: &'static str, masked: bool, cx: &mut Context<Self>| {
            let app = cx.weak_entity();
            cx.new(|cx| {
                let input = TextInput::new(placeholder, cx)
                    .on_submit(submit_handler(app, TipotApp::submit_account));
                if masked { input.masked() } else { input }
            })
        };
        let pin_input = |placeholder: &'static str, cx: &mut Context<Self>| {
            let app = cx.weak_entity();
            cx.new(|cx| {
                TextInput::new(placeholder, cx)
                    .masked()
                    .on_submit(submit_handler(app.clone(), TipotApp::submit_pin))
                    .on_change(submit_handler(app, TipotApp::pin_changed))
            })
        };
        let inputs = Inputs {
            draft: cx.new(|cx| {
                TextInput::new("Add note", cx)
                    .frameless()
                    .multiline(8)
                    .on_submit(submit_handler(app.clone(), TipotApp::submit_draft))
                    .on_leave_up(submit_handler(app.clone(), TipotApp::select_last_note))
                    .on_paste(move |item, _, cx| {
                        paste_app
                            .update(cx, |app, cx| app.paste_files(item, cx))
                            .unwrap_or(false)
                    })
            }),
            name: cx.new(|cx| {
                TextInput::new("Name", cx)
                    .on_submit(submit_handler(app.clone(), TipotApp::submit_dialog))
            }),
            seconds: cx.new(|cx| {
                TextInput::new("Seconds", cx)
                    .on_submit(submit_handler(app.clone(), TipotApp::submit_dialog))
            }),
            search: cx.new(|cx| {
                TextInput::new("Search notes", cx)
                    .frameless()
                    .on_change(submit_handler(app.clone(), TipotApp::search_changed))
            }),
            email: account_input("Email", false, cx),
            password: account_input("Password", true, cx),
            confirm: account_input("Confirm password", true, cx),
            code: account_input("Code from the email", false, cx),
            words: account_input("24 access key words", false, cx),
            device: account_input("Device name", false, cx),
            pin: pin_input("6-digit PIN", cx),
            pin_again: pin_input("Repeat the PIN", cx),
        };
        inputs.device.update(cx, |input, cx| {
            input.set_text(core_process::DEVICE_NAME, cx)
        });
        let activation = cx.observe_window_activation(window, |app, window, cx| {
            if window.is_window_active() {
                app.window_returned(cx);
                app.refresh(cx);
            } else {
                app.window_left(cx);
            }
        });
        let quitting = cx.on_app_quit(|app, _| {
            app.core.stop();
            std::future::ready(())
        });
        theme::set_system_appearance(window.appearance());
        let appearance = cx.observe_window_appearance(window, |_, window, cx| {
            theme::set_system_appearance(window.appearance());
            cx.notify();
        });
        let app = Self {
            paths: core_process::paths(),
            core: CoreProcess::new(),
            base_url: core_client::base_url(),
            phase: Phase::Checking,
            snapshot: CoreSnapshot::default(),
            view: View::Notes,
            pane: Pane::Content,
            window_layout: WindowLayout::Wide,
            root_focus: cx.focus_handle(),
            list_focus: cx.focus_handle(),
            dialog_focus: cx.focus_handle().tab_stop(true),
            dialog_area: cx.focus_handle(),
            move_scroll: ScrollHandle::new(),
            move_target: None,
            inputs,
            library: Library::default(),
            previews: HashMap::new(),
            collection: Collection::default(),
            rows: Vec::new(),
            rows_source: Source::Nothing,
            list: ListState::new(0, ListAlignment::Bottom, px(600.)),
            selected_category: None,
            selected_group: None,
            selected_notes: Vec::new(),
            selected_stored: None,
            search_query: String::new(),
            drafts: HashMap::new(),
            reply_to: None,
            editing: None,
            stashed_draft: String::new(),
            task_mode: false,
            uploading: 0,
            pending_reveal: None,
            library_ready: false,
            preferences_ready: false,
            menu: None,
            dialog: None,
            dialog_error: None,
            dialog_color: DEFAULT_COLOR.to_string(),
            dialog_category: None,
            dialog_show_time: true,
            dialog_border: true,
            keep_notes: true,
            toast: None,
            toast_count: 0,
            downloading: HashSet::new(),
            start_error: None,
            step: None,
            plan: None,
            devices: Vec::new(),
            access_key: None,
            show_access_key: false,
            focused_step: String::new(),
            email_address: String::new(),
            kept_email: String::new(),
            auth_mode: AuthMode::SignIn,
            password_key: false,
            change_password: false,
            account_busy: false,
            google_url: None,
            google_run: 0,
            account_error: None,
            account_info: None,
            new_access_key: None,
            hour24: false,
            profile_name: String::new(),
            sync_seconds: settings::DEFAULT_SYNC_SECONDS,
            device_id: String::new(),
            lock: Lock::Unknown,
            lock_on: false,
            lock_busy: false,
            lock_focus: false,
            lock_error: None,
            left_at: None,
            backup_path: String::new(),
            focus_requested,
            _subscriptions: vec![activation, appearance, quitting],
        };
        app.watch_core(cx);
        app
    }

    pub fn initial_focus(&self, cx: &App) -> FocusHandle {
        self.inputs.draft.read(cx).focus_handle(cx)
    }

    fn watch_core(&self, cx: &mut Context<Self>) {
        let base_url = self.base_url.clone();
        let listen_addr = core_client::listen_addr();
        cx.spawn(async move |this, cx| {
            let mut last_start: Option<Instant> = None;
            let mut tick: u64 = 0;
            loop {
                let raised = this.update(cx, |app, cx| {
                    if app.focus_requested.swap(false, Ordering::Relaxed) {
                        cx.activate(true);
                    }
                });
                if raised.is_err() {
                    break;
                }
                let base = base_url.clone();
                let with_step = tick.is_multiple_of(5);
                let snapshot = cx
                    .background_executor()
                    .spawn(async move {
                        core_client::healthy(&base).then(|| core_client::snapshot(&base, with_step))
                    })
                    .await;
                let _ = this.update(cx, |app, cx| match snapshot {
                    Some(snapshot) => app.core_answered(snapshot, tick, cx),
                    None => {
                        let due = last_start
                            .map(|at| at.elapsed() >= Duration::from_secs(5))
                            .unwrap_or(true);
                        if due {
                            last_start = Some(Instant::now());
                            app.start_core(&listen_addr, cx);
                        }
                    }
                });
                tick += 1;
                let wait = if snapshot_pending(&this, cx) {
                    Duration::from_millis(300)
                } else {
                    POLL
                };
                cx.background_executor().timer(wait).await;
            }
        })
        .detach();
    }

    fn start_core(&mut self, addr: &str, cx: &mut Context<Self>) {
        self.library_ready = false;
        match self.core.start(&self.paths.clone(), addr) {
            Ok(()) => {
                self.phase = Phase::Starting;
                self.start_error = None;
            }
            Err(error) => {
                self.phase = Phase::Offline;
                self.start_error = Some(error);
            }
        }
        cx.notify();
    }

    fn core_answered(&mut self, mut snapshot: CoreSnapshot, tick: u64, cx: &mut Context<Self>) {
        if snapshot.account_state.is_empty() {
            snapshot.account_state = self.snapshot.account_state.clone();
        }
        let synced = snapshot.last_synced_at != self.snapshot.last_synced_at;
        let account_changed = snapshot.account_state != self.snapshot.account_state;
        let changed = self.snapshot != snapshot || self.phase != Phase::Online;
        self.phase = Phase::Online;
        self.snapshot = snapshot;
        if self.lock == Lock::Unknown {
            self.load_lock(cx);
        }
        if !self.preferences_ready {
            self.preferences_ready = true;
            self.load_preferences(cx);
        } else if !self.library_ready || synced || tick.is_multiple_of(2) {
            self.refresh(cx);
        }
        if account_changed && !self.account_busy {
            self.load_account(cx);
        }
        if changed || tick.is_multiple_of(15) {
            cx.notify();
        }
    }

    fn background<T: Send + 'static>(
        &self,
        cx: &mut Context<Self>,
        work: impl FnOnce(&str) -> T + Send + 'static,
        done: impl FnOnce(&mut Self, T, &mut Context<Self>) + 'static,
    ) {
        let base = self.base_url.clone();
        cx.spawn(async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { work(&base) })
                .await;
            let _ = this.update(cx, |app, cx| {
                done(app, result, cx);
                cx.notify();
            });
        })
        .detach();
    }

    fn load_preferences(&mut self, cx: &mut Context<Self>) {
        self.background(cx, settings::preferences, |app, result, cx| {
            let Ok(preferences) = result else {
                app.preferences_ready = false;
                return;
            };
            if let Some(mode) = preferences.get("desktop_theme") {
                theme::set_mode(mode);
            }
            if let Some(percent) = preferences
                .get("desktop_font_percent")
                .and_then(|value| value.parse().ok())
            {
                theme::set_font_percent(percent);
            }
            app.hour24 = preferences
                .get("time_format")
                .is_some_and(|format| format == "H24");
            app.profile_name = preferences.get("profile_name").cloned().unwrap_or_default();
            app.sync_seconds = preferences
                .get("sync_interval_seconds")
                .and_then(|value| settings::sync_seconds(value))
                .unwrap_or(settings::DEFAULT_SYNC_SECONDS);
            if app.selected_group.is_none() {
                app.selected_group = preferences.get("desktop_last_group").cloned();
            }
            app.refresh(cx);
        });
    }

    fn save_preference(&self, key: &'static str, value: String, cx: &mut Context<Self>) {
        self.background(
            cx,
            move |base| settings::put_preference(base, key, &value).map(|_| ()),
            |app, result, cx| {
                if let Err(error) = result {
                    app.fail(error, cx);
                }
            },
        );
    }

    fn source(&self) -> Source {
        match self.view {
            View::Notes => match &self.selected_group {
                Some(id) => Source::Group(id.clone()),
                None => Source::Nothing,
            },
            View::Search => Source::Search(self.search_query.trim().to_string()),
            View::Starred => Source::Starred,
            View::Recent => Source::Recent,
            View::Archive => Source::Archive,
            View::Trash => Source::Trash,
            View::Settings | View::Account => Source::Nothing,
        }
    }

    fn refresh(&mut self, cx: &mut Context<Self>) {
        if self.phase != Phase::Online {
            return;
        }
        let source = self.source();
        let request = source.clone();
        self.background(
            cx,
            move |base| (notes::library(base), request.fetch(base)),
            move |app, (library, content), cx| {
                match library {
                    Ok(library) => app.apply_library(library),
                    Err(error) => {
                        app.fail(error, cx);
                        return;
                    }
                }
                if app.source() != source {
                    app.refresh(cx);
                    return;
                }
                match content {
                    Ok(content) => app.apply_content(source, content),
                    Err(error) => app.fail(error, cx),
                }
            },
        );
    }

    fn apply_library(&mut self, library: Library) {
        if self.library != library {
            self.previews = library
                .previews
                .iter()
                .map(|preview| (preview.group_id.clone(), preview.clone()))
                .collect();
            self.library = library;
        }
        let first = !self.library_ready;
        self.library_ready = true;
        if let Some(id) = self.selected_category.as_ref()
            && !self
                .library
                .categories
                .iter()
                .any(|category| &category.id == id)
        {
            self.selected_category = None;
        }
        if first {
            let owner = self
                .selected_group
                .as_ref()
                .and_then(|id| self.library.groups.iter().find(|group| &group.id == id))
                .map(|group| group.category_id.clone());
            if owner.is_some() {
                self.selected_category = owner;
            } else if self.selected_category.is_none() && self.library.loose_groups.is_empty() {
                self.selected_category = self
                    .library
                    .categories
                    .iter()
                    .find(|category| {
                        self.library
                            .groups
                            .iter()
                            .any(|group| group.category_id == category.id)
                    })
                    .or(self.library.categories.first())
                    .map(|category| category.id.clone());
            }
        }
        let groups = self.visible_groups();
        let kept = self
            .selected_group
            .as_ref()
            .is_some_and(|id| groups.iter().any(|group| &group.id == id));
        if !kept {
            self.selected_group = groups.first().map(|group| group.id.clone());
        }
    }

    fn visible_groups(&self) -> Vec<Group> {
        match &self.selected_category {
            None => self.library.loose_groups.clone(),
            Some(id) => self
                .library
                .groups
                .iter()
                .filter(|group| &group.category_id == id)
                .cloned()
                .collect(),
        }
    }

    fn group(&self, id: &str) -> Option<&Group> {
        self.library
            .groups
            .iter()
            .chain(&self.library.loose_groups)
            .find(|group| group.id == id)
    }

    fn current_group(&self) -> Option<&Group> {
        self.group(self.selected_group.as_deref()?)
    }

    fn category(&self, id: &str) -> Option<&Category> {
        self.library
            .categories
            .iter()
            .find(|category| category.id == id)
    }

    fn item(&self, id: &str) -> Option<&Item> {
        self.collection.items.iter().find(|item| item.id == id)
    }

    fn apply_content(&mut self, source: Source, content: Collection) {
        let same = self.rows_source == source;
        if same && self.collection == content && self.pending_reveal.is_none() {
            return;
        }
        let rows = build_rows(&source, &content);
        if same {
            let prefix = self
                .rows
                .iter()
                .zip(&rows)
                .take_while(|(old, new)| old == new)
                .count();
            let suffix = self.rows[prefix..]
                .iter()
                .rev()
                .zip(rows[prefix..].iter().rev())
                .take_while(|(old, new)| old == new)
                .count();
            self.list.splice(
                prefix..self.rows.len() - suffix,
                rows.len() - prefix - suffix,
            );
        } else {
            let alignment = if matches!(source, Source::Group(_)) {
                ListAlignment::Bottom
            } else {
                ListAlignment::Top
            };
            self.list = ListState::new(rows.len(), alignment, px(600.));
        }
        self.rows = rows;
        self.rows_source = source;
        self.collection = content;
        let mut selected = std::mem::take(&mut self.selected_notes);
        selected.retain(|id| self.item(id).is_some());
        self.selected_notes = selected;
        let stored = self.selected_stored.take();
        self.selected_stored = stored.filter(|stored| {
            self.rows
                .iter()
                .any(|row| row.stored().as_ref() == Some(stored))
        });
        if let Some(id) = self.pending_reveal.take() {
            self.reveal(&id);
        }
    }

    fn reveal(&mut self, id: &str) -> bool {
        let found = self
            .rows
            .iter()
            .position(|row| matches!(row, Row::Note(item) if item.id == id));
        if let Some(index) = found {
            self.list.scroll_to_reveal_item(index);
            self.selected_notes = vec![id.to_string()];
            self.selected_stored = None;
        }
        found.is_some()
    }

    fn scroll_to_day(&mut self, day: i64) {
        let target = self
            .rows
            .iter()
            .position(|row| matches!(row, Row::Day(at) if dates::day_number(*at) >= day));
        if let Some(item_ix) = target {
            self.list.scroll_to(ListOffset {
                item_ix,
                offset_in_item: px(0.),
            });
        }
    }

    fn say(&mut self, text: impl Into<String>, undo: Option<Undo>, cx: &mut Context<Self>) {
        self.show_toast(text.into(), false, undo, cx);
    }

    fn fail(&mut self, text: impl Into<String>, cx: &mut Context<Self>) {
        self.show_toast(text.into(), true, None, cx);
    }

    fn show_toast(
        &mut self,
        text: String,
        error: bool,
        undo: Option<Undo>,
        cx: &mut Context<Self>,
    ) {
        self.toast_count += 1;
        let id = self.toast_count;
        self.toast = Some(Toast {
            id,
            text,
            error,
            undo,
        });
        cx.spawn(async move |this, cx| {
            cx.background_executor().timer(TOAST_TIME).await;
            let _ = this.update(cx, |app, cx| {
                if app.toast.as_ref().is_some_and(|toast| toast.id == id) {
                    app.toast = None;
                    cx.notify();
                }
            });
        })
        .detach();
        cx.notify();
    }

    fn load_account(&mut self, cx: &mut Context<Self>) {
        self.background(
            cx,
            |base| {
                let step = account::step(base)?;
                if step.kind != "ready" {
                    let kept = account::email(base)
                        .ok()
                        .and_then(|email| email.kept_email)
                        .unwrap_or_default();
                    return Ok((step, None, kept, Vec::new(), None, String::new()));
                }
                let plan = account::plan(base).ok();
                let email = account::email(base)
                    .map(|email| email.email)
                    .unwrap_or_default();
                let devices = account::devices(base).unwrap_or_default();
                let key = account::access_key(base).ok();
                let device_id = settings::preferences(base)
                    .unwrap_or_default()
                    .remove("device_id")
                    .unwrap_or_default();
                Ok((step, plan, email, devices, key, device_id))
            },
            |app, result: Result<_, String>, cx| match result {
                Ok((step, plan, email, devices, key, device_id)) => {
                    app.device_id = device_id;
                    app.snapshot.account_state = step.kind.clone();
                    if step.kind == "ready" {
                        app.kept_email.clear();
                        app.plan = plan.or(app.plan.take());
                        app.devices = devices;
                        app.access_key = key;
                        if !email.is_empty() {
                            app.email_address = email;
                        }
                    } else {
                        app.plan = None;
                        app.devices.clear();
                        app.access_key = None;
                        app.email_address.clear();
                        app.set_kept_email(email, cx);
                    }
                    app.step = Some(step);
                }
                Err(error) if app.view == View::Account => app.fail(error, cx),
                Err(_) => {}
            },
        );
    }
}

fn snapshot_pending(this: &gpui::WeakEntity<TipotApp>, cx: &mut gpui::AsyncApp) -> bool {
    this.update(cx, |app, _| {
        matches!(app.phase, Phase::Checking | Phase::Starting)
    })
    .unwrap_or(false)
}

fn build_rows(source: &Source, content: &Collection) -> Vec<Row> {
    let mut rows = Vec::new();
    if matches!(source, Source::Archive | Source::Trash) {
        if !content.categories.is_empty() {
            rows.push(Row::Section("Categories"));
            rows.extend(content.categories.iter().cloned().map(Row::Category));
        }
        if !content.groups.is_empty() {
            rows.push(Row::Section("Groups"));
            rows.extend(content.groups.iter().cloned().map(Row::Group));
        }
        if !content.items.is_empty() {
            rows.push(Row::Section("Notes"));
            rows.extend(content.items.iter().cloned().map(Row::Note));
        }
        return rows;
    }
    let mut items: Vec<&Item> = content.items.iter().collect();
    if matches!(source, Source::Group(_)) {
        items.sort_by_key(|item| item.at);
    }
    let mut last_day = None;
    for item in items {
        let day = dates::day_number(item.at);
        if last_day != Some(day) {
            last_day = Some(day);
            rows.push(Row::Day(item.at));
        }
        rows.push(Row::Note(item.clone()));
    }
    rows
}

impl Focusable for TipotApp {
    fn focus_handle(&self, _: &App) -> FocusHandle {
        self.root_focus.clone()
    }
}

impl Render for TipotApp {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        self.focus_lock(window, cx);
        let locked = self.lock == Lock::Locked;
        let hidden = locked || (self.lock == Lock::Unknown && self.phase == Phase::Online);
        if !hidden {
            self.focus_new_step(window, cx);
        }
        let width = window.viewport_size().width;
        self.window_layout = if width >= px(1000.) {
            WindowLayout::Wide
        } else if width >= px(640.) {
            WindowLayout::Medium
        } else {
            WindowLayout::Narrow
        };
        let narrow = self.window_layout == WindowLayout::Narrow;
        let show_nav = !hidden && (!narrow || self.pane == Pane::Nav);
        let show_groups =
            !hidden && self.view == View::Notes && (!narrow || self.pane == Pane::Groups);
        let show_content = !hidden && (!narrow || self.pane == Pane::Content);
        div()
            .id("root")
            .key_context("Tipot")
            .track_focus(&self.root_focus)
            .relative()
            .size_full()
            .flex()
            .bg(theme::background())
            .font_family("Inter")
            .text_size(theme::text_px(14.))
            .text_color(theme::text())
            .map(|el| {
                if hidden {
                    self.bind_lock_actions(el, cx)
                } else {
                    self.bind_actions(el, cx)
                }
            })
            .when(locked, |el| el.child(self.lock_view(cx)))
            .when(show_nav, |el| el.child(self.sidebar(cx)))
            .when(show_groups, |el| el.child(self.group_column(cx)))
            .when(show_content, |el| {
                el.child(match self.view {
                    View::Settings => self.settings_view(cx),
                    View::Account => self.account_view(cx),
                    _ => self.notes_view(cx),
                })
            })
            .when_some(self.toast.clone(), |el, toast| {
                el.child(deferred(self.toast_view(toast, cx)).with_priority(2))
            })
            .when_some(self.dialog.clone(), |el, dialog| {
                el.child(deferred(self.dialog_view(dialog, cx)).with_priority(3))
            })
            .when_some(self.menu.clone(), |el, menu| {
                el.child(deferred(self.menu_view(menu, cx)).with_priority(4))
            })
    }
}

#[cfg(test)]
mod tests {
    use super::{Row, Source, build_rows};
    use crate::notes::{Collection, Group, Item};

    const DAY: i64 = 86_400_000;

    fn item(id: &str, at: i64) -> Item {
        Item {
            id: id.to_string(),
            at,
            ..Item::default()
        }
    }

    fn ids(rows: &[Row]) -> Vec<String> {
        rows.iter()
            .map(|row| match row {
                Row::Day(_) => "day".to_string(),
                Row::Section(title) => title.to_string(),
                Row::Note(item) => item.id.clone(),
                Row::Group(group) => group.id.clone(),
                Row::Category(category) => category.id.clone(),
            })
            .collect()
    }

    #[test]
    fn group_rows_are_oldest_first_with_days() {
        let content = Collection {
            items: vec![
                item("c", 20 * DAY),
                item("b", 10 * DAY + 5),
                item("a", 10 * DAY),
            ],
            ..Collection::default()
        };
        let rows = build_rows(&Source::Group("g".to_string()), &content);
        assert_eq!(ids(&rows), ["day", "a", "b", "day", "c"]);
    }

    #[test]
    fn search_rows_keep_newest_first() {
        let content = Collection {
            items: vec![item("b", 20 * DAY), item("a", 10 * DAY)],
            ..Collection::default()
        };
        let rows = build_rows(&Source::Starred, &content);
        assert_eq!(ids(&rows), ["day", "b", "day", "a"]);
    }

    #[test]
    fn trash_rows_show_groups_and_notes() {
        let content = Collection {
            groups: vec![Group {
                id: "g".to_string(),
                ..Group::default()
            }],
            items: vec![item("a", DAY)],
            ..Collection::default()
        };
        let rows = build_rows(&Source::Trash, &content);
        assert_eq!(ids(&rows), ["Groups", "g", "Notes", "a"]);
    }
}
