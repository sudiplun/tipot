use gpui::{
    AnyElement, ClickEvent, Context, Div, FontWeight, MouseButton, Role, SharedString, anchored,
};

use super::widgets::{
    ButtonKind, button, choice, dot, heading, hint, icon_button, menu_item, menu_separator,
    option_card, pressable, switch,
};
use super::*;
use crate::icons::{self, Icon, icon};
use crate::keys;

const SHORTCUTS: [(&str, &str); 13] = [
    ("Ctrl K", "Search"),
    ("Ctrl N", "New group"),
    ("Ctrl Shift N", "New category"),
    ("Ctrl L", "Write a note"),
    ("Ctrl T", "Switch between notes and tasks"),
    ("Ctrl O", "Attach files"),
    ("Ctrl R", "Sync now"),
    ("Ctrl ,", "Settings"),
    ("Ctrl Shift L", "Lock Tipot"),
    ("Alt ↑ / ↓", "Previous or next group"),
    ("Esc", "Close, cancel or go back"),
    ("?", "Shortcuts, outside a text field"),
    ("Ctrl /", "Shortcuts, anywhere"),
];

const NOTE_SHORTCUTS: [(&str, &str); 14] = [
    ("Enter", "Add the note"),
    ("Shift Enter", "New line"),
    ("↑ in an empty note", "Select the last note"),
    ("↑ / ↓", "Move the selection"),
    ("Ctrl click", "Select several notes"),
    ("E", "Edit"),
    ("R", "Reply"),
    ("Space", "Complete a task"),
    ("S / P", "Star or pin"),
    ("M", "Move to another group"),
    ("Ctrl C", "Copy"),
    ("Ctrl A", "Select all"),
    ("R in archive or trash", "Restore"),
    ("Delete", "Move to trash"),
];

enum MoveRow {
    Section(String),
    Target(Group),
}

type MenuAction = Box<dyn Fn(&mut TipotApp, &mut Window, &mut Context<TipotApp>)>;

struct MenuEntry {
    source: Icon,
    label: &'static str,
    shortcut: &'static str,
    danger: bool,
    separated: bool,
    action: MenuAction,
}

fn entry(
    source: Icon,
    label: &'static str,
    shortcut: &'static str,
    action: impl Fn(&mut TipotApp, &mut Window, &mut Context<TipotApp>) + 'static,
) -> MenuEntry {
    MenuEntry {
        source,
        label,
        shortcut,
        danger: false,
        separated: false,
        action: Box::new(action),
    }
}

impl MenuEntry {
    fn danger(mut self) -> Self {
        self.danger = true;
        self.separated = true;
        self
    }
}

impl TipotApp {
    fn open_name_dialog(
        &mut self,
        dialog: Dialog,
        title: String,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        self.menu = None;
        self.dialog = Some(dialog);
        self.dialog_error = None;
        self.inputs
            .name
            .update(cx, |input, cx| input.set_text(title, cx));
        let handle = self.inputs.name.read(cx).focus_handle(cx);
        window.focus(&handle, cx);
        cx.notify();
    }

    pub(super) fn open_category_dialog(
        &mut self,
        id: Option<String>,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        let category = id.as_ref().and_then(|id| self.category(id)).cloned();
        self.dialog_color = category
            .as_ref()
            .and_then(|category| category.color.clone())
            .unwrap_or_else(|| {
                theme::PALETTE[self.library.categories.len() % theme::PALETTE.len()].to_string()
            });
        let title = category.map(|category| category.title).unwrap_or_default();
        self.open_name_dialog(Dialog::Category(id), title, window, cx);
    }

    pub(super) fn open_group_dialog(
        &mut self,
        id: Option<String>,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        let group = id.as_ref().and_then(|id| self.group(id)).cloned();
        let data = group.as_ref().and_then(|group| group.data.clone());
        self.dialog_color = group
            .as_ref()
            .and_then(|group| group.color.clone())
            .unwrap_or_else(|| DEFAULT_COLOR.to_string());
        self.dialog_category = match &group {
            Some(group) => self
                .category(&group.category_id)
                .map(|category| category.id.clone()),
            None => self.selected_category.clone(),
        };
        self.dialog_show_time = notes::flag(data.as_ref(), "date_time", true);
        self.dialog_border = notes::flag(data.as_ref(), "note_border", true);
        let title = group
            .map(|group| group.title)
            .unwrap_or_else(dates::group_title_for_today);
        self.open_name_dialog(Dialog::Group(id), title, window, cx);
    }

    pub(super) fn open_move_dialog(
        &mut self,
        ids: Vec<String>,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        if ids.is_empty() || matches!(self.view, View::Archive | View::Trash) {
            return;
        }
        self.menu = None;
        self.dialog = Some(Dialog::MoveNotes(ids));
        self.move_target = None;
        self.move_scroll = ScrollHandle::new();
        self.step_target(1, cx);
        window.focus(&self.dialog_focus, cx);
        cx.notify();
    }

    pub(super) fn open_calendar(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        let newest = self
            .collection
            .items
            .iter()
            .map(|item| item.at)
            .max()
            .unwrap_or_else(dates::now_ms);
        let (year, month) = dates::year_month(newest);
        self.menu = None;
        self.dialog = Some(Dialog::GoToDate { year, month });
        window.focus(&self.dialog_focus, cx);
        cx.notify();
    }

    fn move_source(&self) -> Option<String> {
        match &self.dialog {
            Some(Dialog::MoveNotes(ids)) => {
                self.item(ids.first()?).map(|item| item.group_id.clone())
            }
            _ => None,
        }
    }

    fn move_rows(&self) -> Vec<MoveRow> {
        let section = |title: &str, groups: Vec<Group>| {
            let title = (!groups.is_empty()).then(|| MoveRow::Section(title.to_string()));
            title
                .into_iter()
                .chain(groups.into_iter().map(MoveRow::Target))
        };
        self.library
            .categories
            .iter()
            .flat_map(|category| {
                let groups = self
                    .library
                    .groups
                    .iter()
                    .filter(|group| group.category_id == category.id)
                    .cloned()
                    .collect();
                section(&category.title, groups)
            })
            .chain(section("No category", self.library.loose_groups.clone()))
            .collect()
    }

    fn step_target(&mut self, direction: isize, cx: &mut Context<Self>) {
        let source = self.move_source();
        let targets: Vec<(usize, String)> = self
            .move_rows()
            .into_iter()
            .enumerate()
            .filter_map(|(index, row)| match row {
                MoveRow::Target(group) if Some(&group.id) != source.as_ref() => {
                    Some((index, group.id))
                }
                _ => None,
            })
            .collect();
        let current = targets
            .iter()
            .position(|(_, id)| Some(id) == self.move_target.as_ref());
        let next = match current {
            Some(index) => index.checked_add_signed(direction),
            None => Some(0),
        };
        if let Some((index, id)) = next.and_then(|index| targets.get(index)) {
            self.move_target = Some(id.clone());
            self.move_scroll
                .scroll_to_item(if next == Some(0) { 0 } else { *index });
        }
        cx.notify();
    }

    fn pick_target(&mut self, id: String, window: &mut Window, cx: &mut Context<Self>) {
        let Some(Dialog::MoveNotes(ids)) = self.dialog.clone() else {
            return;
        };
        self.selected_notes.clear();
        self.close_dialog(window, cx);
        self.move_notes(ids, id, cx);
    }

    pub(super) fn close_dialog(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        self.dialog = None;
        self.dialog_error = None;
        self.clear_pins(cx);
        if self.lock == Lock::Locked {
            self.lock_focus = true;
            cx.notify();
            return;
        }
        match self.view {
            View::Notes if self.selected_notes.is_empty() => self.focus_draft(window, cx),
            View::Settings | View::Account => window.focus(&self.root_focus, cx),
            _ => window.focus(&self.list_focus, cx),
        }
        cx.notify();
    }

    fn dialog_finished(
        &mut self,
        result: Result<(), String>,
        text: &'static str,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        match result {
            Ok(()) => {
                self.close_dialog(window, cx);
                self.say(text, None, cx);
            }
            Err(error) => self.dialog_error = Some(error),
        }
        self.refresh(cx);
        cx.notify();
    }

    fn save_dialog(
        &self,
        text: &'static str,
        work: impl FnOnce(&str) -> Result<(), String> + Send + 'static,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        let base = self.base_url.clone();
        cx.spawn_in(window, async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { work(&base) })
                .await;
            let _ = this.update_in(cx, |app, window, cx| {
                app.dialog_finished(result, text, window, cx)
            });
        })
        .detach();
    }

    pub(super) fn submit_dialog(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        let title = self.inputs.name.read(cx).value().trim().to_string();
        let color = self.dialog_color.clone();
        match self.dialog.clone() {
            Some(Dialog::Category(_)) | Some(Dialog::Group(_)) if title.is_empty() => {
                self.dialog_error = Some("Enter a name".to_string());
                cx.notify();
            }
            Some(Dialog::Category(Some(id))) => self.save_dialog(
                "Category saved",
                move |base| notes::update_category(base, &id, &title, &color).map(|_| ()),
                window,
                cx,
            ),
            Some(Dialog::Category(None)) => {
                let base = self.base_url.clone();
                cx.spawn_in(window, async move |this, cx| {
                    let result = cx
                        .background_executor()
                        .spawn(async move { notes::create_category(&base, &title, &color) })
                        .await;
                    let _ = this.update_in(cx, |app, window, cx| match result {
                        Ok(category) => {
                            app.close_dialog(window, cx);
                            app.library.categories.insert(0, category.clone());
                            app.select_category(Some(category.id), window, cx);
                        }
                        Err(error) => {
                            app.dialog_error = Some(error);
                            cx.notify();
                        }
                    });
                })
                .detach();
            }
            Some(Dialog::Group(id)) => {
                let existing = id.as_ref().and_then(|id| self.group(id)).cloned();
                let mut data = existing
                    .as_ref()
                    .and_then(|group| group.data.clone())
                    .filter(|data| data.is_object())
                    .unwrap_or_else(|| serde_json::json!({}));
                data["date_time"] = i64::from(self.dialog_show_time).into();
                data["note_border"] = i64::from(self.dialog_border).into();
                let category = self.dialog_category.clone();
                match existing {
                    None => {
                        self.close_dialog(window, cx);
                        self.create_group(title, color, Some(data), category, cx);
                    }
                    Some(group) => {
                        if self.selected_group.as_ref() == Some(&group.id) {
                            self.selected_category = category.clone();
                        }
                        self.save_dialog(
                            "Group saved",
                            move |base| {
                                let target = match category {
                                    Some(id) => id,
                                    None => notes::loose_category_id(base)?,
                                };
                                notes::update_group(
                                    base,
                                    &group.id,
                                    &title,
                                    &target,
                                    &color,
                                    Some(&data),
                                )
                                .map(|_| ())
                            },
                            window,
                            cx,
                        );
                    }
                }
            }
            Some(Dialog::Confirm { action, .. }) => {
                self.close_dialog(window, cx);
                self.run_confirmed(action, cx);
            }
            Some(Dialog::SyncInterval) => {
                match settings::sync_seconds(self.inputs.seconds.read(cx).value()) {
                    Some(seconds) => {
                        self.set_sync_seconds(seconds, cx);
                        self.close_dialog(window, cx);
                    }
                    None => {
                        self.dialog_error =
                            Some("Enter a whole number from 10 to 86400.".to_string());
                        cx.notify();
                    }
                }
            }
            Some(Dialog::ProfileName) => {
                self.profile_name = title.clone();
                self.save_preference("profile_name", title, cx);
                self.close_dialog(window, cx);
            }
            Some(Dialog::AppLock { .. }) => self.submit_pin(window, cx),
            Some(Dialog::SignOut { can_keep }) => {
                self.close_dialog(window, cx);
                self.sign_out(can_keep && self.keep_notes, cx);
            }
            Some(Dialog::Shortcuts) => self.close_dialog(window, cx),
            Some(Dialog::MoveNotes(_)) | Some(Dialog::GoToDate { .. }) | None => {}
        }
    }

    pub(super) fn dialog_view(&mut self, dialog: Dialog, cx: &mut Context<Self>) -> AnyElement {
        let width = match dialog {
            Dialog::GoToDate { .. } => 340.,
            Dialog::Shortcuts => 760.,
            _ => 440.,
        };
        let content = match dialog {
            Dialog::Category(id) => self.category_form(id.is_some(), cx),
            Dialog::Group(id) => self.group_form(id.is_some(), cx),
            Dialog::MoveNotes(ids) => self.move_form(ids, cx),
            Dialog::GoToDate { year, month } => self.calendar(year, month, cx),
            Dialog::Confirm {
                title, body, label, ..
            } => self.confirm_form(title, body, label, cx),
            Dialog::ProfileName => self.profile_form(cx),
            Dialog::SyncInterval => self.sync_interval_form(cx),
            Dialog::AppLock { on } => self.lock_form(on, cx),
            Dialog::SignOut { can_keep } => self.sign_out_form(can_keep, cx),
            Dialog::Shortcuts => self.shortcuts_form(cx),
        };
        div()
            .id("dialog-backdrop")
            .absolute()
            .inset_0()
            .occlude()
            .flex()
            .items_center()
            .justify_center()
            .p(px(16.))
            .bg(gpui::rgba(0x00000099))
            .on_click(cx.listener(|app, _, window, cx| app.close_dialog(window, cx)))
            .child(
                div()
                    .id("dialog")
                    .track_focus(&self.dialog_area)
                    .role(Role::Dialog)
                    .occlude()
                    .w_full()
                    .max_w(px(width))
                    .max_h_full()
                    .overflow_y_scroll()
                    .flex()
                    .flex_col()
                    .gap(px(16.))
                    .p(px(22.))
                    .rounded(px(18.))
                    .bg(theme::surface_low())
                    .border_1()
                    .border_color(theme::divider())
                    .on_click(|_, _, cx| cx.stop_propagation())
                    .child(content),
            )
            .into_any_element()
    }

    pub(super) fn dialog_buttons(&self, label: &'static str, cx: &mut Context<Self>) -> Div {
        div()
            .flex()
            .justify_end()
            .gap(px(8.))
            .child(
                button("dialog-cancel", "Cancel", ButtonKind::Text, true)
                    .on_click(cx.listener(|app, _, window, cx| app.close_dialog(window, cx))),
            )
            .child(
                button("dialog-save", label, ButtonKind::Primary, true)
                    .on_click(cx.listener(|app, _, window, cx| app.submit_dialog(window, cx))),
            )
    }

    pub(super) fn dialog_problem(&self) -> Option<Div> {
        self.dialog_error.clone().map(|error| {
            div()
                .text_size(theme::text_px(13.))
                .text_color(theme::error())
                .child(error)
        })
    }

    fn color_picker(&self, cx: &mut Context<Self>) -> Div {
        let known = theme::PALETTE
            .iter()
            .any(|color| color.eq_ignore_ascii_case(&self.dialog_color));
        let mut colors: Vec<String> = theme::PALETTE
            .iter()
            .map(|color| color.to_string())
            .collect();
        if !known {
            colors.insert(0, self.dialog_color.clone());
        }
        div()
            .flex()
            .flex_wrap()
            .gap(px(6.))
            .children(colors.into_iter().map(|color| {
                let active = color.eq_ignore_ascii_case(&self.dialog_color);
                let value = color.clone();
                pressable(SharedString::from(color.clone()))
                    .role(Role::Button)
                    .aria_label(format!("Color {color}"))
                    .aria_selected(active)
                    .size(px(34.))
                    .rounded(px(17.))
                    .border_2()
                    .when(active, |el| el.border_color(theme::text()))
                    .child(dot(Some(&color), 24.))
                    .on_click(cx.listener(move |app, _, _, cx| {
                        app.dialog_color = value.clone();
                        cx.notify();
                    }))
            }))
    }

    pub(super) fn open_profile_dialog(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        self.open_name_dialog(Dialog::ProfileName, self.profile_name.clone(), window, cx);
    }

    pub(super) fn open_sync_dialog(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        self.menu = None;
        self.dialog = Some(Dialog::SyncInterval);
        self.dialog_error = None;
        let seconds = self.sync_seconds.to_string();
        self.inputs
            .seconds
            .update(cx, |input, cx| input.set_text(seconds, cx));
        let handle = self.inputs.seconds.read(cx).focus_handle(cx);
        window.focus(&handle, cx);
        cx.notify();
    }

    fn sync_interval_form(&self, cx: &mut Context<Self>) -> Div {
        div()
            .flex()
            .flex_col()
            .gap(px(16.))
            .child(heading("Sync every"))
            .child(hint(
                "How many seconds to wait between syncs, from 10 to 86400 (one day).",
            ))
            .child(self.inputs.seconds.clone())
            .children(self.dialog_problem())
            .child(self.dialog_buttons("Save", cx))
    }

    fn profile_form(&self, cx: &mut Context<Self>) -> Div {
        div()
            .flex()
            .flex_col()
            .gap(px(16.))
            .child(heading("Your name"))
            .child(hint(
                "Shown in the sidebar instead of your email. It stays on this device. Leave it empty to show your email.",
            ))
            .child(self.inputs.name.clone())
            .child(self.dialog_buttons("Save", cx))
    }

    pub(super) fn toggle_shortcuts(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        match self.dialog {
            Some(Dialog::Shortcuts) => self.close_dialog(window, cx),
            Some(_) => {}
            None => {
                self.menu = None;
                self.dialog = Some(Dialog::Shortcuts);
                window.focus(&self.dialog_focus, cx);
                cx.notify();
            }
        }
    }

    fn shortcuts_form(&self, cx: &mut Context<Self>) -> Div {
        let list = |title: &'static str, rows: &[(&'static str, &'static str)]| {
            div()
                .flex_1()
                .min_w(px(280.))
                .child(
                    div()
                        .mb(px(6.))
                        .text_size(theme::text_px(13.))
                        .font_weight(FontWeight::MEDIUM)
                        .text_color(theme::primary())
                        .child(title),
                )
                .children(rows.iter().map(|(shortcut, action)| {
                    div()
                        .flex()
                        .items_center()
                        .gap(px(12.))
                        .py(px(4.))
                        .text_size(theme::text_px(13.))
                        .child(div().flex_1().child(*action))
                        .child(
                            div()
                                .px(px(8.))
                                .py(px(2.))
                                .rounded(px(6.))
                                .bg(theme::surface_high())
                                .text_size(theme::text_px(12.))
                                .text_color(theme::dim())
                                .child(keys::label(shortcut)),
                        )
                }))
        };
        div()
            .flex()
            .flex_col()
            .gap(px(16.))
            .child(heading("Keyboard shortcuts"))
            .child(
                div()
                    .flex()
                    .flex_wrap()
                    .gap_x(px(24.))
                    .gap_y(px(16.))
                    .child(list("Anywhere", &SHORTCUTS))
                    .child(list("Notes", &NOTE_SHORTCUTS)),
            )
            .child(
                div().flex().justify_end().child(
                    button("dialog-close", "Close", ButtonKind::Text, true)
                        .track_focus(&self.dialog_focus)
                        .on_click(cx.listener(|app, _, window, cx| app.close_dialog(window, cx))),
                ),
            )
    }

    fn category_form(&self, existing: bool, cx: &mut Context<Self>) -> Div {
        div()
            .flex()
            .flex_col()
            .gap(px(16.))
            .child(heading(if existing {
                "Edit category"
            } else {
                "New category"
            }))
            .child(self.inputs.name.clone())
            .child(self.color_picker(cx))
            .children(self.dialog_problem())
            .child(self.dialog_buttons(if existing { "Save" } else { "Create" }, cx))
    }

    fn group_form(&self, existing: bool, cx: &mut Context<Self>) -> Div {
        let options = std::iter::once((None, "No category".to_string())).chain(
            self.library
                .categories
                .iter()
                .map(|category| (Some(category.id.clone()), category.title.clone())),
        );
        div()
            .flex()
            .flex_col()
            .gap(px(16.))
            .child(heading(if existing { "Edit group" } else { "New group" }))
            .child(self.inputs.name.clone())
            .child(self.color_picker(cx))
            .child(
                div()
                    .flex()
                    .flex_col()
                    .gap(px(6.))
                    .child(hint("Category"))
                    .child(div().flex().flex_wrap().gap(px(4.)).children(options.map(
                        |(id, title)| {
                            let active = self.dialog_category == id;
                            choice(
                                SharedString::from(format!(
                                    "option-{}",
                                    id.clone().unwrap_or_default()
                                )),
                                title,
                                active,
                            )
                            .on_click(cx.listener(
                                move |app, _, _, cx| {
                                    app.dialog_category = id.clone();
                                    cx.notify();
                                },
                            ))
                        },
                    ))),
            )
            .child(
                div()
                    .flex()
                    .items_center()
                    .child(div().flex_1().child("Show time on notes"))
                    .child(
                        switch("show-time", "Show time on notes", self.dialog_show_time).on_click(
                            cx.listener(|app, _, _, cx| {
                                app.dialog_show_time = !app.dialog_show_time;
                                cx.notify();
                            }),
                        ),
                    ),
            )
            .child(
                div()
                    .flex()
                    .items_center()
                    .child(div().flex_1().child("Show notes as bubbles"))
                    .child(
                        switch("show-border", "Show notes as bubbles", self.dialog_border)
                            .on_click(cx.listener(|app, _, _, cx| {
                                app.dialog_border = !app.dialog_border;
                                cx.notify();
                            })),
                    ),
            )
            .children(self.dialog_problem())
            .child(self.dialog_buttons(if existing { "Save" } else { "Create" }, cx))
    }

    fn move_form(&self, ids: Vec<String>, cx: &mut Context<Self>) -> Div {
        let source = self.move_source();
        div()
            .flex()
            .flex_col()
            .gap(px(12.))
            .child(heading(if ids.len() == 1 {
                "Move note to".to_string()
            } else {
                format!("Move {} notes to", ids.len())
            }))
            .child(
                div()
                    .id("move-targets")
                    .key_context("TargetList")
                    .track_focus(&self.dialog_focus)
                    .track_scroll(&self.move_scroll)
                    .on_action(cx.listener(|app, _: &TargetUp, _, cx| app.step_target(-1, cx)))
                    .on_action(cx.listener(|app, _: &TargetDown, _, cx| app.step_target(1, cx)))
                    .on_action(cx.listener(|app, _: &TargetPick, window, cx| {
                        if let Some(id) = app.move_target.clone() {
                            app.pick_target(id, window, cx);
                        }
                    }))
                    .flex()
                    .flex_col()
                    .gap(px(2.))
                    .max_h(px(380.))
                    .overflow_y_scroll()
                    .children(self.move_rows().into_iter().map(|row| match row {
                        MoveRow::Section(title) => {
                            hint(title).px(px(10.)).py(px(6.)).into_any_element()
                        }
                        MoveRow::Target(group) => {
                            let here = source.as_ref() == Some(&group.id);
                            let active = self.move_target.as_ref() == Some(&group.id);
                            let id = group.id.clone();
                            super::widgets::nav_row(
                                SharedString::from(format!("target-{}", group.id)),
                                active,
                            )
                            .tab_stop(false)
                            .aria_label(group.title.clone())
                            .child(dot(group.color.as_deref(), 10.))
                            .child(
                                div()
                                    .flex_1()
                                    .min_w(px(0.))
                                    .truncate()
                                    .child(group.title.clone()),
                            )
                            .when(here, |el| el.opacity(0.5).child(hint("Current")))
                            .when(!here, |el| {
                                el.on_click(cx.listener(move |app, _, window, cx| {
                                    app.pick_target(id.clone(), window, cx)
                                }))
                            })
                            .into_any_element()
                        }
                    })),
            )
            .child(
                div().flex().justify_end().child(
                    button("dialog-cancel", "Cancel", ButtonKind::Text, true)
                        .on_click(cx.listener(|app, _, window, cx| app.close_dialog(window, cx))),
                ),
            )
    }

    fn calendar(&self, year: i64, month: i64, cx: &mut Context<Self>) -> Div {
        let first = dates::days_from_civil(year, month, 1);
        let lead = (dates::weekday_index(first) + 6) % 7;
        let days = dates::days_in_month(year, month);
        let today = dates::day_number(dates::now_ms());
        let noted: HashSet<i64> = self
            .collection
            .items
            .iter()
            .map(|item| dates::day_number(item.at))
            .collect();
        let shift = |delta: i64| {
            move |app: &mut TipotApp, _: &ClickEvent, _: &mut Window, cx: &mut Context<TipotApp>| {
                let (year, month) = dates::shift_month(year, month, delta);
                app.dialog = Some(Dialog::GoToDate { year, month });
                cx.notify();
            }
        };
        let cell = || {
            div()
                .flex()
                .items_center()
                .justify_center()
                .w(gpui::relative(1. / 7.))
                .h(px(38.))
        };
        div()
            .flex()
            .flex_col()
            .gap(px(8.))
            .child(
                div()
                    .flex()
                    .items_center()
                    .child(
                        div()
                            .flex_1()
                            .text_size(theme::text_px(16.))
                            .font_weight(FontWeight::SEMIBOLD)
                            .child(dates::month_title(year, month)),
                    )
                    .child(
                        icon_button("month-before", icons::LEFT, "Previous month")
                            .track_focus(&self.dialog_focus)
                            .on_click(cx.listener(shift(-1))),
                    )
                    .child(
                        icon_button("month-after", icons::RIGHT, "Next month")
                            .on_click(cx.listener(shift(1))),
                    ),
            )
            .child(
                div()
                    .flex()
                    .flex_wrap()
                    .children(["M", "T", "W", "T", "F", "S", "S"].map(|name| {
                        cell()
                            .text_size(theme::text_px(12.))
                            .text_color(theme::dim())
                            .child(name)
                    }))
                    .children((0..lead).map(|_| cell()))
                    .children((1..=days).map(|day| {
                        let number = first + day - 1;
                        let has_notes = noted.contains(&number);
                        cell().child(
                            pressable(("day", day as usize))
                                .role(Role::Button)
                                .aria_label(format!("{day} {}", dates::month_title(year, month)))
                                .size(px(34.))
                                .rounded(px(17.))
                                .text_size(theme::text_px(13.))
                                .when(number == today, |el| el.border_color(theme::primary()))
                                .when(has_notes, |el| {
                                    el.bg(theme::selected())
                                        .text_color(theme::on_selected())
                                        .hover(|style| style.bg(theme::primary_container()))
                                        .on_click(cx.listener(move |app, _, window, cx| {
                                            app.close_dialog(window, cx);
                                            app.scroll_to_day(number);
                                        }))
                                })
                                .when(!has_notes, |el| {
                                    el.cursor_default()
                                        .tab_stop(false)
                                        .text_color(theme::outline())
                                })
                                .child(day.to_string()),
                        )
                    })),
            )
            .child(hint("Days with notes are highlighted."))
    }

    fn confirm_form(
        &self,
        title: String,
        body: String,
        label: &'static str,
        cx: &mut Context<Self>,
    ) -> Div {
        div()
            .flex()
            .flex_col()
            .gap(px(12.))
            .child(heading(title))
            .child(hint(body))
            .child(self.confirm_buttons(label, cx))
    }

    fn confirm_buttons(&self, label: &'static str, cx: &mut Context<Self>) -> Div {
        div()
            .mt(px(4.))
            .flex()
            .justify_end()
            .gap(px(8.))
            .child(
                button("dialog-cancel", "Cancel", ButtonKind::Text, true)
                    .on_click(cx.listener(|app, _, window, cx| app.close_dialog(window, cx))),
            )
            .child(
                button("dialog-confirm", label, ButtonKind::Danger, true)
                    .track_focus(&self.dialog_focus)
                    .on_click(cx.listener(|app, _, window, cx| app.submit_dialog(window, cx))),
            )
    }

    fn sign_out_form(&self, can_keep: bool, cx: &mut Context<Self>) -> Div {
        let synced = self.snapshot.account_state == "ready"
            && self.snapshot.pending_changes == 0
            && self.snapshot.last_synced_at.is_some();
        let removed = if synced {
            "They stay in your account, and you need your access key or encryption password to unlock them again."
        } else {
            "Some have not synced to your account yet. Those are lost for good. Sync first or save a backup in Settings."
        };
        let form = div()
            .flex()
            .flex_col()
            .gap(px(12.))
            .child(heading("Sign out?"));
        if !can_keep {
            return form
                .child(hint(format!(
                    "All notes are removed from this device. {removed}"
                )))
                .child(self.confirm_buttons("Sign out and remove notes", cx));
        }
        form.child(
            option_card(
                "keep-notes",
                "Keep notes on this device",
                "You can still read and edit them. They sync again when you sign in to this account. Signing in to another account removes them.",
                self.keep_notes,
            )
            .on_click(cx.listener(|app, _, _, cx| {
                app.keep_notes = true;
                cx.notify();
            })),
        )
        .child(
            option_card(
                "remove-notes",
                "Remove notes from this device",
                removed,
                !self.keep_notes,
            )
            .on_click(cx.listener(|app, _, _, cx| {
                app.keep_notes = false;
                cx.notify();
            })),
        )
        .child(self.confirm_buttons(
            if self.keep_notes {
                "Sign out"
            } else {
                "Sign out and remove notes"
            },
            cx,
        ))
    }

    fn menu_entries(&self, kind: MenuKind) -> Vec<MenuEntry> {
        match kind {
            MenuKind::Note(id) => self.note_entries(id),
            MenuKind::Group(id) => {
                let (edit, up, down, archive, trash) =
                    (id.clone(), id.clone(), id.clone(), id.clone(), id);
                vec![
                    entry(icons::EDIT, "Edit", "", move |app, window, cx| {
                        app.open_group_dialog(Some(edit.clone()), window, cx)
                    }),
                    entry(icons::UP, "Move up", "", move |app, _, cx| {
                        app.shift(Kind::Groups, &up, -1, cx)
                    }),
                    entry(icons::DOWN, "Move down", "", move |app, _, cx| {
                        app.shift(Kind::Groups, &down, 1, cx)
                    }),
                    entry(icons::ARCHIVE, "Archive", "", move |app, _, cx| {
                        app.change_state(Kind::Groups, vec![archive.clone()], "archive", cx)
                    }),
                    entry(icons::TRASH, "Move to trash", "", move |app, _, cx| {
                        app.change_state(Kind::Groups, vec![trash.clone()], "trash", cx)
                    })
                    .danger(),
                ]
            }
            MenuKind::Category(id) => {
                let (edit, group, up, down, archive, trash) = (
                    id.clone(),
                    id.clone(),
                    id.clone(),
                    id.clone(),
                    id.clone(),
                    id,
                );
                vec![
                    entry(icons::ADD, "New group", "", move |app, window, cx| {
                        app.select_category(Some(group.clone()), window, cx);
                        app.open_group_dialog(None, window, cx);
                    }),
                    entry(icons::EDIT, "Edit", "", move |app, window, cx| {
                        app.open_category_dialog(Some(edit.clone()), window, cx)
                    }),
                    entry(icons::UP, "Move up", "", move |app, _, cx| {
                        app.shift(Kind::Categories, &up, -1, cx)
                    }),
                    entry(icons::DOWN, "Move down", "", move |app, _, cx| {
                        app.shift(Kind::Categories, &down, 1, cx)
                    }),
                    entry(icons::ARCHIVE, "Archive", "", move |app, _, cx| {
                        app.change_state(Kind::Categories, vec![archive.clone()], "archive", cx)
                    }),
                    entry(icons::TRASH, "Move to trash", "", move |app, _, cx| {
                        app.change_state(Kind::Categories, vec![trash.clone()], "trash", cx)
                    })
                    .danger(),
                ]
            }
        }
    }

    fn note_entries(&self, id: String) -> Vec<MenuEntry> {
        let Some(item) = self.item(&id).cloned() else {
            return Vec::new();
        };
        let ids = if self.selected_notes.contains(&id) {
            self.selected_notes.clone()
        } else {
            vec![id.clone()]
        };
        let single = ids.len() == 1;
        let mut entries = Vec::new();
        let copy = ids.clone();
        let copy_entry = entry(icons::COPY, "Copy", "Ctrl C", move |app, _, cx| {
            app.copy_notes(copy.clone(), cx)
        });
        if matches!(self.view, View::Archive | View::Trash) {
            let trash = self.view == View::Trash;
            let (restore, remove) = (ids.clone(), ids);
            entries.push(entry(icons::RESTORE, "Restore", "R", move |app, _, cx| {
                let action = if trash { "untrash" } else { "restore" };
                app.change_state(Kind::Items, restore.clone(), action, cx)
            }));
            entries.push(copy_entry);
            entries.push(
                entry(
                    icons::TRASH,
                    if trash {
                        "Delete forever"
                    } else {
                        "Move to trash"
                    },
                    "Del",
                    move |app, window, cx| app.remove_notes(remove.clone(), window, cx),
                )
                .danger(),
            );
            return entries;
        }
        if single {
            if self.view == View::Notes {
                let reply = id.clone();
                entries.push(entry(icons::REPLY, "Reply", "R", move |app, window, cx| {
                    app.reply_note(reply.clone(), window, cx)
                }));
            } else {
                let open = id.clone();
                entries.push(entry(
                    icons::FOLDER,
                    "Show in group",
                    "",
                    move |app, window, cx| app.open_in_group(&open, window, cx),
                ));
            }
            if item.is_editable() {
                let edit = id.clone();
                let convert = id.clone();
                entries.push(entry(icons::EDIT, "Edit", "E", move |app, window, cx| {
                    app.edit_note(edit.clone(), window, cx)
                }));
                entries.push(entry(
                    icons::CHECKBOX_OFF,
                    if item.is_task() {
                        "Turn into note"
                    } else {
                        "Turn into task"
                    },
                    "",
                    move |app, _, cx| app.toggle_task_type(convert.clone(), cx),
                ));
            }
        }
        entries.push(copy_entry);
        let (star, pin, target, archive, trash) =
            (ids.clone(), ids.clone(), ids.clone(), ids.clone(), ids);
        entries.push(entry(
            icons::STAR,
            if item.starred != 0 { "Unstar" } else { "Star" },
            "S",
            move |app, _, cx| app.toggle_star(star.clone(), cx),
        ));
        entries.push(entry(
            icons::PIN,
            if item.pinned != 0 { "Unpin" } else { "Pin" },
            "P",
            move |app, _, cx| app.toggle_pin(pin.clone(), cx),
        ));
        entries.push(entry(
            icons::FOLDER,
            "Move to group",
            "M",
            move |app, window, cx| app.open_move_dialog(target.clone(), window, cx),
        ));
        entries.push(entry(icons::ARCHIVE, "Archive", "", move |app, _, cx| {
            app.change_state(Kind::Items, archive.clone(), "archive", cx)
        }));
        entries.push(
            entry(icons::TRASH, "Move to trash", "Del", move |app, _, cx| {
                app.change_state(Kind::Items, trash.clone(), "trash", cx)
            })
            .danger(),
        );
        entries
    }

    pub(super) fn menu_view(&mut self, menu: Menu, cx: &mut Context<Self>) -> AnyElement {
        let mut rows: Vec<AnyElement> = Vec::new();
        for (index, item) in self.menu_entries(menu.kind).into_iter().enumerate() {
            if item.separated {
                rows.push(menu_separator().into_any_element());
            }
            let action = item.action;
            rows.push(
                menu_item(
                    ("menu", index),
                    item.source,
                    item.label,
                    item.shortcut,
                    item.danger,
                )
                .on_click(cx.listener(move |app, _, window, cx| {
                    app.menu = None;
                    action(app, window, cx);
                    cx.notify();
                }))
                .into_any_element(),
            );
        }
        anchored()
            .position(menu.position)
            .snap_to_window_with_margin(px(8.))
            .child(
                div()
                    .id("menu")
                    .role(Role::Menu)
                    .occlude()
                    .w(px(220.))
                    .p(px(6.))
                    .rounded(px(14.))
                    .bg(theme::surface_high())
                    .border_1()
                    .border_color(theme::divider())
                    .shadow_lg()
                    .on_mouse_down_out(cx.listener(|app, _, _, cx| {
                        app.menu = None;
                        cx.notify();
                    }))
                    .children(rows),
            )
            .into_any_element()
    }

    pub(super) fn toast_view(&mut self, toast: Toast, cx: &mut Context<Self>) -> AnyElement {
        let above_composer = self.view == View::Notes;
        let left = match (self.window_layout, above_composer) {
            (WindowLayout::Wide, true) => 496.,
            (WindowLayout::Wide, false) => 232.,
            (WindowLayout::Medium, true) => 280.,
            (WindowLayout::Medium, false) => 60.,
            (WindowLayout::Narrow, _) => 0.,
        };
        div()
            .absolute()
            .left(px(left))
            .right_0()
            .bottom(px(if above_composer { 84. } else { 24. }))
            .flex()
            .justify_center()
            .px(px(16.))
            .child(
                div()
                    .id("toast")
                    .occlude()
                    .flex()
                    .items_center()
                    .gap(px(10.))
                    .max_w(px(520.))
                    .pl(px(16.))
                    .pr(px(8.))
                    .py(px(6.))
                    .rounded(px(14.))
                    .bg(theme::surface_highest())
                    .border_1()
                    .border_color(theme::divider())
                    .shadow_lg()
                    .text_size(theme::text_px(13.))
                    .on_mouse_down(MouseButton::Left, |_, _, cx| cx.stop_propagation())
                    .child(
                        div()
                            .flex_1()
                            .min_w(px(0.))
                            .py(px(6.))
                            .when(toast.error, |el| el.text_color(theme::error()))
                            .child(toast.text),
                    )
                    .when_some(toast.undo, |el, undo| {
                        el.child(button("undo", "Undo", ButtonKind::Text, true).on_click(
                            cx.listener(move |app, _, _, cx| app.undo_change(undo.clone(), cx)),
                        ))
                    })
                    .child(
                        pressable("dismiss-toast")
                            .role(Role::Button)
                            .aria_label("Close message")
                            .size(px(30.))
                            .rounded(px(8.))
                            .hover(|style| style.bg(theme::surface_high()))
                            .child(icon(icons::CLOSE, 16., theme::dim()))
                            .on_click(cx.listener(|app, _, _, cx| {
                                app.toast = None;
                                cx.notify();
                            })),
                    ),
            )
            .into_any_element()
    }
}
