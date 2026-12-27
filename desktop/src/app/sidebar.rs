use gpui::{
    AnyElement, ClickEvent, Context, FontWeight, MouseButton, MouseDownEvent, SharedString,
};

use super::widgets::{DragLabel, dot, icon_button, nav_row, spinner, tooltip};
use super::*;
use crate::icons::{self, Icon, icon};
use crate::keys;

#[derive(Clone)]
pub(super) struct DraggedCategory(pub String, pub String);

#[derive(Clone)]
pub(super) struct DraggedGroup(pub String, pub String);

#[derive(Clone)]
pub(super) struct DraggedNotes(pub Vec<String>);

impl TipotApp {
    pub(super) fn sidebar(&mut self, cx: &mut Context<Self>) -> AnyElement {
        let rail = self.window_layout == WindowLayout::Medium;
        let narrow = self.window_layout == WindowLayout::Narrow;
        div()
            .flex()
            .flex_col()
            .flex_none()
            .h_full()
            .bg(theme::surface_low())
            .when(rail, |el| el.w(px(60.)))
            .when(narrow, |el| el.w_full())
            .when(!rail && !narrow, |el| el.w(px(232.)))
            .child(
                div()
                    .flex()
                    .flex_none()
                    .flex_col()
                    .gap(px(2.))
                    .p(px(10.))
                    .child(self.nav_entry(View::Search, icons::SEARCH, rail, cx))
                    .child(self.nav_entry(View::Recent, icons::RECENT, rail, cx))
                    .child(self.nav_entry(View::Starred, icons::STAR, rail, cx))
                    .child(self.nav_entry(View::Archive, icons::ARCHIVE, rail, cx))
                    .child(self.nav_entry(View::Trash, icons::TRASH, rail, cx)),
            )
            .child(self.category_header(rail, cx))
            .child(
                div()
                    .id("categories")
                    .flex()
                    .flex_col()
                    .flex_1()
                    .min_h(px(0.))
                    .gap(px(2.))
                    .px(px(10.))
                    .pb(px(10.))
                    .overflow_y_scroll()
                    .children(
                        self.library
                            .categories
                            .clone()
                            .into_iter()
                            .map(|category| self.category_row(category, rail, cx)),
                    )
                    .child(self.loose_row(rail, cx)),
            )
            .child(self.sidebar_footer(rail, cx))
            .into_any_element()
    }

    fn nav_entry(
        &self,
        view: View,
        source: Icon,
        rail: bool,
        cx: &mut Context<Self>,
    ) -> AnyElement {
        let active = self.view == view;
        nav_row(view.label(), active)
            .aria_label(view.label())
            .when(rail, |el| {
                el.justify_center().tooltip(tooltip(view.label()))
            })
            .on_click(cx.listener(move |app, _, window, cx| app.open_view(view, window, cx)))
            .child(icon(
                source,
                20.,
                if active {
                    theme::on_selected()
                } else {
                    theme::dim()
                },
            ))
            .when(!rail, |el| {
                el.child(div().flex_1().child(view.label()))
                    .when(view == View::Search, |el| {
                        el.child(
                            div()
                                .text_size(theme::text_px(11.))
                                .text_color(theme::dim_on(active))
                                .child(keys::label("Ctrl K")),
                        )
                    })
            })
            .into_any_element()
    }

    fn category_header(&self, rail: bool, cx: &mut Context<Self>) -> AnyElement {
        div()
            .flex()
            .flex_none()
            .items_center()
            .h(px(38.))
            .mx(px(10.))
            .when(rail, |el| el.justify_center())
            .when(!rail, |el| {
                el.pl(px(10.)).child(
                    div()
                        .flex_1()
                        .text_size(theme::text_px(12.))
                        .font_weight(FontWeight::MEDIUM)
                        .text_color(theme::dim())
                        .child("Categories"),
                )
            })
            .child(
                icon_button("new-category", icons::ADD, "New category (Ctrl+Shift+N)").on_click(
                    cx.listener(|app, _, window, cx| app.open_category_dialog(None, window, cx)),
                ),
            )
            .into_any_element()
    }

    fn category_row(&self, category: Category, rail: bool, cx: &mut Context<Self>) -> AnyElement {
        let active = self.view == View::Notes
            && self.selected_category.as_deref() == Some(category.id.as_str());
        let id = category.id.clone();
        let menu_id = category.id.clone();
        let more_id = category.id.clone();
        let drop_id = category.id.clone();
        let group_drop_id = category.id.clone();
        let hover = SharedString::from(format!("category-{}", category.id));
        nav_row(hover.clone(), active)
            .aria_label(category.title.clone())
            .group(hover.clone())
            .when(rail, |el| {
                el.justify_center().tooltip(tooltip(category.title.clone()))
            })
            .on_click(cx.listener(move |app, _, window, cx| {
                app.select_category(Some(id.clone()), window, cx)
            }))
            .on_mouse_down(
                MouseButton::Right,
                cx.listener(move |app, event: &MouseDownEvent, _, cx| {
                    app.open_menu(MenuKind::Category(menu_id.clone()), event.position, cx)
                }),
            )
            .on_drag(
                DraggedCategory(category.id.clone(), category.title.clone()),
                |dragged, _, _, cx| cx.new(|_| DragLabel(dragged.1.clone().into())),
            )
            .drag_over::<DraggedCategory>(|style, _, _, _| style.bg(theme::surface_highest()))
            .drag_over::<DraggedGroup>(|style, _, _, _| style.bg(theme::primary_container()))
            .on_drop(cx.listener(move |app, dragged: &DraggedCategory, _, cx| {
                app.drop_on(Kind::Categories, &dragged.0, &drop_id, cx)
            }))
            .on_drop(cx.listener(move |app, dragged: &DraggedGroup, _, cx| {
                app.move_group_to(dragged.0.clone(), Some(group_drop_id.clone()), cx)
            }))
            .child(
                div()
                    .flex()
                    .flex_none()
                    .size(px(20.))
                    .items_center()
                    .justify_center()
                    .child(dot(category.color.as_deref(), 12.)),
            )
            .when(!rail, |el| {
                el.child(
                    div()
                        .flex_1()
                        .min_w(px(0.))
                        .truncate()
                        .child(category.title.clone()),
                )
                .child(
                    div()
                        .id("more")
                        .invisible()
                        .group_hover(hover, |style| style.visible())
                        .child(icon(icons::MORE, 18., theme::dim_on(active)))
                        .on_click(cx.listener(move |app, event: &ClickEvent, _, cx| {
                            cx.stop_propagation();
                            app.open_menu(MenuKind::Category(more_id.clone()), event.position(), cx)
                        })),
                )
            })
            .into_any_element()
    }

    fn loose_row(&self, rail: bool, cx: &mut Context<Self>) -> AnyElement {
        let active = self.view == View::Notes && self.selected_category.is_none();
        nav_row("loose", active)
            .aria_label("No category")
            .when(rail, |el| {
                el.justify_center().tooltip(tooltip("No category"))
            })
            .on_click(cx.listener(|app, _, window, cx| app.select_category(None, window, cx)))
            .drag_over::<DraggedGroup>(|style, _, _, _| style.bg(theme::primary_container()))
            .on_drop(cx.listener(|app, dragged: &DraggedGroup, _, cx| {
                app.move_group_to(dragged.0.clone(), None, cx)
            }))
            .child(icon(
                icons::INBOX,
                20.,
                if active {
                    theme::on_selected()
                } else {
                    theme::dim()
                },
            ))
            .when(!rail, |el| el.child(div().flex_1().child("No category")))
            .into_any_element()
    }

    pub(super) fn sync_label(&self) -> (String, bool) {
        match self.phase {
            Phase::Checking | Phase::Starting => return ("Starting…".to_string(), false),
            Phase::Offline => return ("Core not running".to_string(), true),
            Phase::Online => {}
        }
        if self.snapshot.account_state.is_empty() {
            return ("Connecting…".to_string(), false);
        }
        if self.snapshot.account_state == "signed_out" {
            return ("On this device only".to_string(), false);
        }
        if self.snapshot.account_state != "ready" {
            return ("Finish setting up sync".to_string(), true);
        }
        if self.snapshot.running {
            return ("Syncing…".to_string(), false);
        }
        if self.snapshot.offline {
            return ("Offline".to_string(), false);
        }
        if self.snapshot.error.is_some() {
            return ("Sync failed".to_string(), true);
        }
        match (self.snapshot.pending_changes, self.snapshot.last_synced_at) {
            (0, Some(at)) => (format!("Synced {}", dates::ago(at)), false),
            (0, None) => ("Not synced yet".to_string(), false),
            (1, _) => ("1 change to sync".to_string(), false),
            (count, _) => (format!("{count} changes to sync"), false),
        }
    }

    fn sidebar_footer(&self, rail: bool, cx: &mut Context<Self>) -> AnyElement {
        let (label, warning) = self.sync_label();
        let ready = self.snapshot.account_state == "ready";
        let title = if ready && !self.profile_name.is_empty() {
            self.profile_name.clone()
        } else if !self.email_address.is_empty() {
            self.email_address.clone()
        } else if !matches!(self.snapshot.account_state.as_str(), "" | "signed_out") {
            "Account".to_string()
        } else {
            "Sign in".to_string()
        };
        let active = self.view == View::Account;
        let account = nav_row("account", active)
            .aria_label(format!("{title}, {label}"))
            .min_h(px(44.))
            .flex_1()
            .min_w(px(0.))
            .on_click(cx.listener(|app, _, window, cx| app.open_view(View::Account, window, cx)))
            .when(rail, |el| {
                el.flex_none()
                    .justify_center()
                    .tooltip(tooltip(format!("{title} · {label}")))
            })
            .child(if self.snapshot.running {
                spinner(20.).into_any_element()
            } else {
                icon(
                    if self.snapshot.offline && ready {
                        icons::OFFLINE
                    } else {
                        icons::PERSON
                    },
                    20.,
                    if warning {
                        theme::error()
                    } else {
                        theme::dim()
                    },
                )
                .into_any_element()
            })
            .when(!rail, |el| {
                el.child(
                    div()
                        .flex_1()
                        .min_w(px(0.))
                        .child(
                            div()
                                .text_size(theme::text_px(13.))
                                .truncate()
                                .child(title.clone()),
                        )
                        .child(
                            div()
                                .text_size(theme::text_px(11.))
                                .text_color(if warning {
                                    theme::error()
                                } else {
                                    theme::dim_on(active)
                                })
                                .truncate()
                                .child(label.clone()),
                        ),
                )
            });
        div()
            .flex()
            .flex_none()
            .items_center()
            .gap(px(2.))
            .p(px(10.))
            .border_t_1()
            .border_color(theme::divider())
            .when(rail, |el| el.flex_col())
            .child(account)
            .child(
                icon_button("settings", icons::SETTINGS, "Settings (Ctrl+,)")
                    .when(self.view == View::Settings, |el| el.bg(theme::selected()))
                    .on_click(
                        cx.listener(|app, _, window, cx| app.open_view(View::Settings, window, cx)),
                    ),
            )
            .into_any_element()
    }
}
