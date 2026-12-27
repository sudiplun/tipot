use gpui::{AnyElement, Context, Div, FontWeight, SharedString};

use super::widgets::{ButtonKind, button, choice, hint, segmented, spinner};
use super::*;

const SYNC_CHOICES: [(u32, &str); 3] = [(30, "30 sec"), (60, "1 min"), (300, "5 min")];

const FONT_SIZES: [(u32, &str); 4] = [
    (90, "Small"),
    (100, "Normal"),
    (115, "Large"),
    (130, "Huge"),
];

pub(super) fn card() -> Div {
    div()
        .flex()
        .flex_col()
        .rounded(px(16.))
        .bg(theme::surface())
        .overflow_hidden()
}

pub(super) fn section(title: &'static str) -> Div {
    div()
        .mt(px(22.))
        .mb(px(8.))
        .px(px(4.))
        .text_size(theme::text_px(13.))
        .font_weight(FontWeight::MEDIUM)
        .text_color(theme::primary())
        .child(title)
}

pub(super) fn setting(title: impl Into<SharedString>, detail: impl Into<SharedString>) -> Div {
    let detail: SharedString = detail.into();
    div()
        .flex()
        .flex_wrap()
        .items_center()
        .gap(px(12.))
        .min_h(px(56.))
        .px(px(16.))
        .py(px(10.))
        .child(
            div()
                .flex_1()
                .min_w(px(160.))
                .child(title.into())
                .when(!detail.is_empty(), |el| {
                    el.child(hint(detail).text_size(theme::text_px(12.)))
                }),
        )
}

pub(super) fn page(id: &'static str) -> gpui::Stateful<Div> {
    div()
        .id(id)
        .flex_1()
        .min_h(px(0.))
        .overflow_y_scroll()
        .px(px(20.))
        .pb(px(32.))
}

pub(super) fn column() -> Div {
    div().w_full().max_w(px(640.)).mx_auto().flex().flex_col()
}

impl TipotApp {
    pub(super) fn settings_view(&mut self, cx: &mut Context<Self>) -> AnyElement {
        let mode = theme::mode_name();
        let font = theme::font_percent();
        let ready = self.snapshot.account_state == "ready";
        let (sync_title, _) = self.sync_label();
        let sync_detail = self.snapshot.error.clone().unwrap_or_else(|| {
            if ready {
                "Your notes are encrypted before they leave this device.".to_string()
            } else {
                "Sign in to keep your notes on all your devices.".to_string()
            }
        });
        div()
            .flex()
            .flex_col()
            .flex_1()
            .min_w(px(0.))
            .h_full()
            .child(self.plain_header("Settings", cx))
            .child(
                page("settings-page").child(
                    column()
                        .when(ready, |el| {
                            let name = if self.profile_name.is_empty() {
                                "Not set. The sidebar shows your email.".to_string()
                            } else {
                                self.profile_name.clone()
                            };
                            el.child(section("Profile")).child(
                                card().child(
                                    setting("Name", name).child(
                                        button("profile-name", "Change", ButtonKind::Tonal, true)
                                            .on_click(cx.listener(|app, _, window, cx| {
                                                app.open_profile_dialog(window, cx)
                                            })),
                                    ),
                                ),
                            )
                        })
                        .child(section("Appearance"))
                        .child(
                            card()
                                .child(
                                    setting("Theme", "").child(
                                        segmented().children(
                                            [
                                                ("system", "System"),
                                                ("dark", "Dark"),
                                                ("light", "Light"),
                                                ("amoled", "Black"),
                                            ]
                                            .map(
                                                |(value, label)| {
                                                    choice(value, label, mode == value).on_click(
                                                        cx.listener(move |app, _, _, cx| {
                                                            theme::set_mode(value);
                                                            app.save_preference(
                                                                "desktop_theme",
                                                                value.to_string(),
                                                                cx,
                                                            );
                                                            cx.notify();
                                                        }),
                                                    )
                                                },
                                            ),
                                        ),
                                    ),
                                )
                                .child(setting("Text size", "").child(segmented().children(
                                    FONT_SIZES.map(|(percent, label)| {
                                        choice(label, label, font == percent).on_click(cx.listener(
                                            move |app, _, _, cx| {
                                                theme::set_font_percent(percent);
                                                app.save_preference(
                                                    "desktop_font_percent",
                                                    percent.to_string(),
                                                    cx,
                                                );
                                                app.list.remeasure();
                                                cx.notify();
                                            },
                                        ))
                                    }),
                                )))
                                .child(setting("Clock", "").child(segmented().children(
                                    [(false, "12 hour"), (true, "24 hour")].map(
                                        |(hour24, label)| {
                                            choice(label, label, self.hour24 == hour24).on_click(
                                                cx.listener(move |app, _, _, cx| {
                                                    app.hour24 = hour24;
                                                    let value = if hour24 { "H24" } else { "H12" };
                                                    app.save_preference(
                                                        "time_format",
                                                        value.to_string(),
                                                        cx,
                                                    );
                                                    cx.notify();
                                                }),
                                            )
                                        },
                                    ),
                                ))),
                        )
                        .child(section("Sync"))
                        .child(
                            card()
                                .child(setting(sync_title, sync_detail).child(
                                    if self.snapshot.running {
                                        spinner(22.).into_any_element()
                                    } else if ready {
                                        button("sync-now", "Sync now", ButtonKind::Tonal, true)
                                            .on_click(cx.listener(|app, _, _, cx| app.sync_now(cx)))
                                            .into_any_element()
                                    } else {
                                        button(
                                            "open-account",
                                            "Open account",
                                            ButtonKind::Primary,
                                            true,
                                        )
                                        .on_click(cx.listener(|app, _, window, cx| {
                                            app.open_view(View::Account, window, cx)
                                        }))
                                        .into_any_element()
                                    },
                                ))
                                .child(self.sync_interval_setting(cx)),
                        )
                        .child(section("Privacy"))
                        .child(card().child(self.lock_setting(cx)))
                        .child(section("Backup"))
                        .child(self.backup_card(cx))
                        .child(section("Keyboard"))
                        .child(
                            card().child(
                                setting(
                                    "Keyboard shortcuts",
                                    crate::keys::label(
                                        "Press ? outside a text field, or Ctrl+/ anywhere.",
                                    ),
                                )
                                .child(
                                    button("show-shortcuts", "Show", ButtonKind::Tonal, true)
                                        .on_click(cx.listener(|app, _, window, cx| {
                                            app.toggle_shortcuts(window, cx)
                                        })),
                                ),
                            ),
                        )
                        .child(
                            hint(format!(
                                "Tipot {}",
                                option_env!("VERSION_NAME").unwrap_or(env!("CARGO_PKG_VERSION"))
                            ))
                            .mt(px(20.))
                            .text_center(),
                        ),
                ),
            )
            .into_any_element()
    }

    pub(super) fn set_sync_seconds(&mut self, seconds: u32, cx: &mut Context<Self>) {
        self.sync_seconds = seconds;
        self.save_preference("sync_interval_seconds", seconds.to_string(), cx);
        cx.notify();
    }

    fn sync_interval_setting(&self, cx: &mut Context<Self>) -> Div {
        let current = self.sync_seconds;
        let custom = SYNC_CHOICES.iter().all(|(seconds, _)| *seconds != current);
        setting(
            "Sync every",
            format!(
                "{}. Your own changes sync within seconds.",
                settings::duration_label(current)
            ),
        )
        .child(
            segmented()
                .children(SYNC_CHOICES.map(|(seconds, label)| {
                    choice(label, label, current == seconds).on_click(
                        cx.listener(move |app, _, _, cx| app.set_sync_seconds(seconds, cx)),
                    )
                }))
                .child(
                    choice("custom-sync", "Custom", custom).on_click(
                        cx.listener(|app, _, window, cx| app.open_sync_dialog(window, cx)),
                    ),
                ),
        )
    }

    fn backup_card(&self, cx: &mut Context<Self>) -> Div {
        let saved = self.backup_path.clone();
        card()
            .child(
                setting(
                    "Save a backup",
                    if saved.is_empty() {
                        "Writes all notes on this device to one file.".to_string()
                    } else {
                        format!("Saved to {saved}")
                    },
                )
                .when(!saved.is_empty(), |el| {
                    el.child(
                        button("show-backup", "Show file", ButtonKind::Text, true).on_click(
                            cx.listener(move |_, _, _, cx| {
                                cx.reveal_path(&PathBuf::from(&saved));
                            }),
                        ),
                    )
                })
                .child(
                    button("backup", "Back up", ButtonKind::Tonal, true).on_click(cx.listener(
                        |app, _, _, cx| {
                            app.background(cx, settings::backup_create, |app, result, cx| {
                                match result {
                                    Ok(path) => app.backup_path = path,
                                    Err(error) => app.fail(error, cx),
                                }
                            });
                        },
                    )),
                ),
            )
            .child(
                setting(
                    "Restore a backup",
                    "Choose a backup file made by Tipot.",
                )
                .child(
                    button("restore-backup", "Choose file", ButtonKind::Tonal, true).on_click(
                        cx.listener(|app, _, window, cx| {
                            app.pick_paths(false, "Restore", window, cx, |app, paths, window, cx| {
                                let Some(path) = paths.into_iter().next() else {
                                    return;
                                };
                                let name = path
                                    .file_name()
                                    .map(|name| name.to_string_lossy().to_string())
                                    .unwrap_or_default();
                                app.confirm(
                                    "Restore this backup?",
                                    format!("Every note on this device is replaced with the notes in {name}. Save a backup first if you want to keep them."),
                                    "Restore",
                                    ConfirmAction::RestoreBackup(path),
                                    window,
                                    cx,
                                );
                            })
                        }),
                    ),
                ),
            )
    }
}
