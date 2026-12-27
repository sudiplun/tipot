use std::path::Path;

use gpui::{
    AnyElement, ClickEvent, Context, ExternalPaths, FontWeight, HighlightStyle, InteractiveText,
    MouseButton, MouseDownEvent, ObjectFit, Role, SharedString, StyledText, UnderlineStyle, img,
    list,
};

use super::sidebar::DraggedNotes;
use super::widgets::{
    ButtonKind, DragLabel, button, dot, empty_state, icon_button, pressable, spinner, tooltip,
    top_bar,
};
use super::*;
use crate::icons::{self, Icon, icon};

const COLUMN: f32 = 760.;

fn size_label(bytes: i64) -> String {
    let value = bytes as f64;
    if value >= 1_000_000_000. {
        format!("{:.1} GB", value / 1_000_000_000.)
    } else if value >= 1_000_000. {
        format!("{:.1} MB", value / 1_000_000.)
    } else {
        format!("{} KB", (bytes / 1000).max(1))
    }
}

impl TipotApp {
    pub(super) fn notes_view(&mut self, cx: &mut Context<Self>) -> AnyElement {
        let base = div()
            .flex()
            .flex_col()
            .flex_1()
            .min_w(px(0.))
            .h_full()
            .bg(theme::background());
        match self.phase {
            Phase::Offline => {
                return base
                    .child(empty_state(
                        icons::OFFLINE,
                        "Tipot could not start its core",
                        self.start_error
                            .clone()
                            .unwrap_or_else(|| "Trying again in a few seconds.".to_string()),
                    ))
                    .into_any_element();
            }
            _ if !self.library_ready => {
                return base
                    .items_center()
                    .justify_center()
                    .child(spinner(28.))
                    .into_any_element();
            }
            _ => {}
        }
        let header = if self.selected_notes.len() > 1
            || (!self.selected_notes.is_empty() && self.editing.is_none())
        {
            self.selection_bar(cx)
        } else {
            self.notes_header(cx)
        };
        let loaded = self.rows_source == self.source();
        let body = if !loaded {
            div().flex_1().into_any_element()
        } else if self.rows.is_empty() {
            self.notes_empty(cx)
        } else {
            let content = list(self.list.clone(), cx.processor(Self::render_row)).size_full();
            div()
                .id("note-list")
                .key_context("NoteList")
                .track_focus(&self.list_focus)
                .map(|el| self.bind_note_actions(el, cx))
                .flex_1()
                .min_h(px(0.))
                .child(content)
                .into_any_element()
        };
        let writable = self.view == View::Notes && self.current_group().is_some();
        base.child(header)
            .child(
                div()
                    .id("notes-body")
                    .flex()
                    .flex_col()
                    .flex_1()
                    .min_h(px(0.))
                    .when(writable, |el| {
                        el.drag_over::<ExternalPaths>(|style, _, _, _| {
                            style.bg(theme::primary_container().opacity(0.35))
                        })
                        .on_drop(cx.listener(
                            |app, files: &ExternalPaths, _, cx| {
                                app.attach(files.paths().to_vec(), cx)
                            },
                        ))
                    })
                    .child(body)
                    .when(writable, |el| el.child(self.composer(cx))),
            )
            .into_any_element()
    }

    fn back_button(&self, cx: &mut Context<Self>) -> Option<AnyElement> {
        (self.window_layout == WindowLayout::Narrow).then(|| {
            icon_button("back", icons::BACK, "Back (Esc)")
                .on_click(cx.listener(|app, _, window, cx| app.step_back(window, cx)))
                .into_any_element()
        })
    }

    pub(super) fn plain_header(&self, title: &'static str, cx: &mut Context<Self>) -> gpui::Div {
        top_bar().children(self.back_button(cx)).child(
            div()
                .flex_1()
                .pl(px(6.))
                .text_size(theme::text_px(16.))
                .font_weight(FontWeight::SEMIBOLD)
                .child(title),
        )
    }

    fn notes_header(&self, cx: &mut Context<Self>) -> AnyElement {
        match self.view {
            View::Notes => {}
            View::Search => {
                let empty = self.search_query.is_empty();
                return top_bar()
                    .children(self.back_button(cx))
                    .child(
                        div()
                            .ml(px(6.))
                            .child(icon(icons::SEARCH, 20., theme::dim())),
                    )
                    .child(
                        div()
                            .flex_1()
                            .min_w(px(0.))
                            .child(self.inputs.search.clone()),
                    )
                    .when(!empty, |el| {
                        el.child(icon_button("clear-search", icons::CLOSE, "Clear").on_click(
                            cx.listener(|app, _, window, cx| {
                                app.inputs
                                    .search
                                    .update(cx, |input, cx| input.set_text("", cx));
                                app.search_changed(window, cx);
                            }),
                        ))
                    })
                    .into_any_element();
            }
            View::Trash => {
                return self
                    .plain_header("Trash", cx)
                    .when(!self.rows.is_empty(), |el| {
                        el.child(
                            button("empty-trash", "Empty trash", ButtonKind::Text, true).on_click(
                                cx.listener(|app, _, window, cx| {
                                    app.confirm(
                                        "Empty trash?",
                                        "Everything in the trash is deleted forever.",
                                        "Empty trash",
                                        ConfirmAction::EmptyTrash,
                                        window,
                                        cx,
                                    )
                                }),
                            ),
                        )
                    })
                    .into_any_element();
            }
            view => return self.plain_header(view.label(), cx).into_any_element(),
        }
        let Some(group) = self.current_group().cloned() else {
            return self.plain_header("Notes", cx).into_any_element();
        };
        let id = group.id.clone();
        let title_id = group.id.clone();
        top_bar()
            .children(self.back_button(cx))
            .child(
                pressable("group-title")
                    .flex_initial()
                    .min_w(px(0.))
                    .justify_start()
                    .gap(px(10.))
                    .px(px(8.))
                    .py(px(5.))
                    .rounded(px(10.))
                    .hover(|style| style.bg(theme::surface()))
                    .tooltip(tooltip("Edit group"))
                    .on_click(cx.listener(move |app, _, window, cx| {
                        app.open_group_dialog(Some(title_id.clone()), window, cx)
                    }))
                    .child(dot(group.color.as_deref(), 12.))
                    .child(
                        div()
                            .min_w(px(0.))
                            .truncate()
                            .text_size(theme::text_px(16.))
                            .font_weight(FontWeight::SEMIBOLD)
                            .child(group.title.clone()),
                    ),
            )
            .child(div().flex_1())
            .when(!self.rows.is_empty(), |el| {
                el.child(
                    icon_button("go-to-date", icons::CALENDAR, "Go to date")
                        .on_click(cx.listener(|app, _, window, cx| app.open_calendar(window, cx))),
                )
            })
            .child(
                icon_button("group-more", icons::MORE, "Group options").on_click(cx.listener(
                    move |app, event: &ClickEvent, _, cx| {
                        app.open_menu(MenuKind::Group(id.clone()), event.position(), cx)
                    },
                )),
            )
            .into_any_element()
    }

    fn selection_bar(&self, cx: &mut Context<Self>) -> AnyElement {
        let count = self.selected_notes.len();
        let single = self.single_note();
        let archive_view = self.view == View::Archive;
        let trash_view = self.view == View::Trash;
        let editable = single
            .as_ref()
            .and_then(|id| self.item(id))
            .is_some_and(Item::is_editable);
        top_bar()
            .bg(theme::surface_low())
            .child(
                icon_button("clear-selection", icons::CLOSE, "Clear selection (Esc)").on_click(
                    cx.listener(|app, _, _, cx| {
                        app.selected_notes.clear();
                        cx.notify();
                    }),
                ),
            )
            .child(
                div()
                    .flex_1()
                    .min_w(px(0.))
                    .truncate()
                    .font_weight(FontWeight::MEDIUM)
                    .child(format!("{count} selected")),
            )
            .when(!archive_view && !trash_view, |el| {
                el.when_some(single, |el, id| {
                    let edit_id = id.clone();
                    el.when(self.view == View::Notes, |el| {
                        el.child(icon_button("reply", icons::REPLY, "Reply (R)").on_click(
                            cx.listener(move |app, _, window, cx| {
                                app.reply_note(id.clone(), window, cx)
                            }),
                        ))
                    })
                    .when(editable, |el| {
                        el.child(icon_button("edit", icons::EDIT, "Edit (E)").on_click(
                            cx.listener(move |app, _, window, cx| {
                                app.edit_note(edit_id.clone(), window, cx)
                            }),
                        ))
                    })
                })
                .child(icon_button("star", icons::STAR, "Star (S)").on_click(
                    cx.listener(|app, _, _, cx| app.toggle_star(app.selected_notes.clone(), cx)),
                ))
                .child(icon_button("pin", icons::PIN, "Pin (P)").on_click(
                    cx.listener(|app, _, _, cx| app.toggle_pin(app.selected_notes.clone(), cx)),
                ))
                .child(
                    icon_button("move", icons::FOLDER, "Move to group (M)").on_click(cx.listener(
                        |app, _, window, cx| {
                            app.open_move_dialog(app.selected_notes.clone(), window, cx)
                        },
                    )),
                )
            })
            .child(icon_button("copy", icons::COPY, "Copy (Ctrl+C)").on_click(
                cx.listener(|app, _, _, cx| app.copy_notes(app.selected_notes.clone(), cx)),
            ))
            .when(!archive_view && !trash_view, |el| {
                el.child(
                    icon_button("archive", icons::ARCHIVE, "Archive").on_click(cx.listener(
                        |app, _, _, cx| {
                            app.change_state(Kind::Items, app.selected_notes.clone(), "archive", cx)
                        },
                    )),
                )
            })
            .when(archive_view || trash_view, |el| {
                let action = if archive_view { "restore" } else { "untrash" };
                el.child(
                    icon_button("restore", icons::RESTORE, "Restore").on_click(cx.listener(
                        move |app, _, _, cx| {
                            app.change_state(Kind::Items, app.selected_notes.clone(), action, cx)
                        },
                    )),
                )
            })
            .child(
                icon_button(
                    "trash",
                    icons::TRASH,
                    if trash_view {
                        "Delete forever (Del)"
                    } else {
                        "Move to trash (Del)"
                    },
                )
                .on_click(cx.listener(|app, _, window, cx| {
                    app.remove_notes(app.selected_notes.clone(), window, cx)
                })),
            )
            .into_any_element()
    }

    fn notes_empty(&self, cx: &mut Context<Self>) -> AnyElement {
        let (source, title, body): (Icon, &'static str, &'static str) = match self.view {
            View::Search if self.search_query.trim().is_empty() => (
                icons::SEARCH,
                "Search your notes",
                "Type a word to look in every group.",
            ),
            View::Search => (icons::SEARCH, "No results", "Try another word."),
            View::Starred => (
                icons::STAR,
                "No starred notes",
                "Star a note to keep it here.",
            ),
            View::Recent => (icons::RECENT, "Nothing recent", "New notes show up here."),
            View::Archive => (
                icons::ARCHIVE,
                "The archive is empty",
                "Archived notes, groups and categories stay here.",
            ),
            View::Trash => (
                icons::TRASH,
                "The trash is empty",
                "Deleted notes, groups and categories can be restored from here.",
            ),
            _ if self.current_group().is_none() => {
                return empty_state(
                    icons::FOLDER,
                    "Start with a group",
                    "A group holds one stream of notes and tasks.",
                )
                .child(
                    button("start-group", "New group", ButtonKind::Primary, true)
                        .mt(px(8.))
                        .on_click(cx.listener(|app, _, _, cx| app.quick_create_group(cx))),
                )
                .into_any_element();
            }
            _ => (
                icons::EDIT,
                "No notes here yet",
                "Write below, or drop files into this window.",
            ),
        };
        empty_state(source, title, body).into_any_element()
    }

    fn render_row(&mut self, ix: usize, _: &mut Window, cx: &mut Context<Self>) -> AnyElement {
        let Some(row) = self.rows.get(ix).cloned() else {
            return div().into_any_element();
        };
        let last = ix + 1 == self.rows.len();
        let content = match row {
            Row::Day(at) => div()
                .flex()
                .justify_center()
                .pt(px(14.))
                .pb(px(8.))
                .child(
                    div()
                        .px(px(12.))
                        .py(px(4.))
                        .rounded(px(12.))
                        .bg(theme::surface())
                        .text_size(theme::text_px(12.))
                        .text_color(theme::dim())
                        .child(dates::day_title(at)),
                )
                .into_any_element(),
            Row::Section(title) => div()
                .pt(px(18.))
                .pb(px(8.))
                .text_size(theme::text_px(12.))
                .font_weight(FontWeight::MEDIUM)
                .text_color(theme::dim())
                .child(title)
                .into_any_element(),
            Row::Note(item) => self.note_row(item, cx),
            Row::Group(group) => {
                self.stored_row(Kind::Groups, group.id, group.title, group.color, cx)
            }
            Row::Category(category) => self.stored_row(
                Kind::Categories,
                category.id,
                category.title,
                category.color,
                cx,
            ),
        };
        div()
            .w_full()
            .px(px(16.))
            .flex()
            .justify_center()
            .when(last, |el| el.pb(px(8.)))
            .child(div().w_full().max_w(px(COLUMN)).child(content))
            .into_any_element()
    }

    fn stored_row(
        &self,
        kind: Kind,
        id: String,
        title: String,
        color: Option<String>,
        cx: &mut Context<Self>,
    ) -> AnyElement {
        let trash = self.view == View::Trash;
        let action = if trash { "untrash" } else { "restore" };
        let restore_id = id.clone();
        let remove_id = id.clone();
        let click_id = id.clone();
        let selected = self.selected_stored == Some((kind, id.clone()));
        div()
            .id(SharedString::from(id))
            .flex()
            .items_center()
            .gap(px(12.))
            .mb(px(6.))
            .pl(px(14.))
            .pr(px(8.))
            .py(px(6.))
            .rounded(px(12.))
            .border_1()
            .border_color(if selected {
                theme::primary()
            } else {
                gpui::rgba(0)
            })
            .bg(if selected {
                theme::primary_container().opacity(0.45)
            } else {
                theme::surface()
            })
            .role(Role::ListItem)
            .aria_label(title.clone())
            .aria_selected(selected)
            .on_click(cx.listener(move |app, _, window, cx| {
                app.click_stored(kind, click_id.clone(), window, cx)
            }))
            .child(dot(color.as_deref(), 12.))
            .child(div().flex_1().min_w(px(0.)).truncate().child(title))
            .child(
                icon_button("restore", icons::RESTORE, "Restore").on_click(cx.listener(
                    move |app, _, _, cx| {
                        cx.stop_propagation();
                        app.change_state(kind, vec![restore_id.clone()], action, cx)
                    },
                )),
            )
            .child(
                icon_button(
                    "remove",
                    icons::TRASH,
                    if trash {
                        "Delete forever"
                    } else {
                        "Move to trash"
                    },
                )
                .on_click(cx.listener(move |app, _, window, cx| {
                    cx.stop_propagation();
                    app.remove_stored(kind, remove_id.clone(), window, cx)
                })),
            )
            .into_any_element()
    }

    fn note_row(&self, item: Item, cx: &mut Context<Self>) -> AnyElement {
        let selected = self.selected_notes.contains(&item.id);
        let editing = self.editing.as_ref() == Some(&item.id);
        let group = self.group(&item.group_id);
        let data = group.and_then(|group| group.data.as_ref());
        let in_group = self.view == View::Notes;
        let show_time = !in_group || notes::flag(data, "date_time", true);
        let border = !in_group || notes::flag(data, "note_border", true);
        let name = SharedString::from(format!("note-{}", item.id));
        let place = (!in_group)
            .then(|| group.map(|group| (group.title.clone(), group.color.clone())))
            .flatten();
        let click_id = item.id.clone();
        let menu_id = item.id.clone();
        let more_id = item.id.clone();
        let dragged = if selected {
            self.selected_notes.clone()
        } else {
            vec![item.id.clone()]
        };
        let trash_like = matches!(self.view, View::Archive | View::Trash);
        let meta = div()
            .flex()
            .flex_none()
            .items_center()
            .gap(px(5.))
            .h(theme::text_px(20.))
            .when(item.pinned != 0, |el| {
                el.child(icon(icons::PIN, 13., theme::dim()))
            })
            .when(item.starred != 0, |el| {
                el.child(icon(icons::STAR, 13., theme::primary()))
            })
            .when(show_time, |el| {
                el.child(
                    div()
                        .text_size(theme::text_px(11.))
                        .text_color(theme::dim())
                        .child(dates::clock(item.at, self.hour24)),
                )
            });
        div()
            .group(name.clone())
            .flex()
            .items_start()
            .gap(px(4.))
            .mb(px(6.))
            .child(
                div()
                    .id(name.clone())
                    .role(Role::ListItem)
                    .aria_label(item.summary())
                    .aria_selected(selected)
                    .min_w(px(0.))
                    .flex_initial()
                    .px(px(14.))
                    .py(px(9.))
                    .rounded(px(14.))
                    .border_1()
                    .border_color(if selected || editing {
                        theme::primary()
                    } else {
                        gpui::rgba(0)
                    })
                    .when(border || selected, |el| {
                        el.bg(if selected {
                            theme::primary_container().opacity(0.45)
                        } else {
                            theme::surface()
                        })
                    })
                    .when(!border && !selected, |el| {
                        el.hover(|style| style.bg(theme::surface().opacity(0.6)))
                    })
                    .on_click(cx.listener(move |app, event: &ClickEvent, window, cx| {
                        if event.click_count() == 2 {
                            app.selected_notes = vec![click_id.clone()];
                            if trash_like {
                                cx.notify();
                            } else if app.view == View::Notes {
                                app.edit_note(click_id.clone(), window, cx);
                            } else {
                                app.open_in_group(&click_id, window, cx);
                            }
                            return;
                        }
                        let modifiers = event.modifiers();
                        app.click_note(
                            click_id.clone(),
                            modifiers.secondary(cx) || modifiers.shift,
                            window,
                            cx,
                        );
                    }))
                    .on_mouse_down(
                        MouseButton::Right,
                        cx.listener(move |app, event: &MouseDownEvent, _, cx| {
                            app.open_menu(MenuKind::Note(menu_id.clone()), event.position, cx)
                        }),
                    )
                    .when(in_group, |el| {
                        el.on_drag(DraggedNotes(dragged), |dragged, _, _, cx| {
                            let label = Kind::Items.noun(dragged.0.len());
                            cx.new(|_| DragLabel(label.into()))
                        })
                    })
                    .when_some(place, |el, (title, color)| {
                        el.child(
                            div()
                                .flex()
                                .items_center()
                                .gap(px(6.))
                                .mb(px(4.))
                                .text_size(theme::text_px(12.))
                                .text_color(theme::dim())
                                .child(dot(color.as_deref(), 8.))
                                .child(div().min_w(px(0.)).truncate().child(title)),
                        )
                    })
                    .when_some(item.reply(), |el, reply| el.child(self.quote(reply, cx)))
                    .child(
                        div()
                            .flex()
                            .items_end()
                            .gap(px(12.))
                            .child(self.note_content(&item, cx))
                            .child(meta),
                    ),
            )
            .child(
                pressable(SharedString::from(format!("more-{}", item.id)))
                    .mt(px(6.))
                    .size(px(28.))
                    .rounded(px(8.))
                    .invisible()
                    .group_hover(name, |style| style.visible())
                    .hover(|style| style.bg(theme::surface_high()))
                    .tab_stop(false)
                    .role(Role::Button)
                    .aria_label("More actions")
                    .child(icon(icons::MORE, 18., theme::dim()))
                    .on_click(cx.listener(move |app, event: &ClickEvent, _, cx| {
                        app.open_menu(MenuKind::Note(more_id.clone()), event.position(), cx)
                    })),
            )
            .into_any_element()
    }

    fn quote(&self, reply: Reply, cx: &mut Context<Self>) -> AnyElement {
        let id = reply.id.clone();
        div()
            .id("quote")
            .mb(px(6.))
            .pl(px(10.))
            .pr(px(10.))
            .py(px(4.))
            .rounded(px(6.))
            .border_l_2()
            .border_color(theme::primary())
            .bg(theme::background().opacity(0.4))
            .text_size(theme::text_px(12.))
            .text_color(theme::dim())
            .cursor_pointer()
            .on_click(cx.listener(move |app, _, _, cx| {
                cx.stop_propagation();
                if !app.reveal(&id) {
                    app.fail("The original note is not in this group", cx);
                }
                cx.notify();
            }))
            .child(
                div()
                    .truncate()
                    .child(notes::summary(reply.item_type, &reply.text)),
            )
            .into_any_element()
    }

    fn note_content(&self, item: &Item, cx: &mut Context<Self>) -> AnyElement {
        match item.item_type {
            notes::ITEM_IMAGE => self.image_content(item, cx),
            _ if item.is_media() => self.file_content(item, cx),
            notes::ITEM_LOCATION => self.location_content(item, cx),
            notes::ITEM_CONTACT => div()
                .flex_1()
                .min_w(px(0.))
                .flex()
                .gap(px(10.))
                .child(icon(icons::PERSON, 22., theme::primary()))
                .child(
                    div()
                        .child(div().font_weight(FontWeight::MEDIUM).child(item.title()))
                        .children(item.details().into_iter().map(|detail| {
                            div()
                                .text_size(theme::text_px(13.))
                                .text_color(theme::dim())
                                .child(detail)
                        })),
                )
                .into_any_element(),
            _ => self.text_content(item, cx),
        }
    }

    fn text_content(&self, item: &Item, cx: &mut Context<Self>) -> AnyElement {
        let done = item.is_done();
        let ranges = notes::links(&item.text);
        let targets: Vec<String> = ranges
            .iter()
            .map(|range| item.text[range.clone()].to_string())
            .collect();
        let link = HighlightStyle {
            color: Some(theme::primary().into()),
            underline: Some(UnderlineStyle {
                thickness: px(1.),
                color: Some(theme::primary().into()),
                wavy: false,
            }),
            ..HighlightStyle::default()
        };
        let styled = StyledText::new(item.text.clone())
            .with_highlights(ranges.iter().cloned().map(|range| (range, link)));
        let text = if ranges.is_empty() {
            styled.into_any_element()
        } else {
            InteractiveText::new(SharedString::from(format!("text-{}", item.id)), styled)
                .on_click(ranges, move |index, _, cx| {
                    cx.stop_propagation();
                    if let Some(url) = targets.get(index) {
                        cx.open_url(url);
                    }
                })
                .into_any_element()
        };
        let id = item.id.clone();
        div()
            .flex_initial()
            .min_w(px(0.))
            .flex()
            .items_start()
            .gap(px(10.))
            .line_height(theme::text_px(20.))
            .when(item.is_task(), |el| {
                el.child(
                    div()
                        .id("check")
                        .flex()
                        .flex_none()
                        .items_center()
                        .h(theme::text_px(20.))
                        .cursor_pointer()
                        .child(icon(
                            if done {
                                icons::CHECKBOX_ON
                            } else {
                                icons::CHECKBOX_OFF
                            },
                            20.,
                            if done { theme::primary() } else { theme::dim() },
                        ))
                        .on_click(cx.listener(move |app, _, _, cx| {
                            cx.stop_propagation();
                            app.toggle_complete(id.clone(), cx)
                        })),
                )
            })
            .child(
                div()
                    .flex_initial()
                    .min_w(px(0.))
                    .when(done, |el| el.line_through().text_color(theme::dim()))
                    .child(text),
            )
            .into_any_element()
    }

    fn image_content(&self, item: &Item, cx: &mut Context<Self>) -> AnyElement {
        let Some(path) = item.media_path().filter(|path| Path::new(path).exists()) else {
            return self.file_content(item, cx);
        };
        let aspect = item
            .data
            .as_ref()
            .and_then(|data| data.get("aspect"))
            .and_then(|aspect| aspect.as_f64())
            .filter(|aspect| *aspect > 0.05 && *aspect < 20.)
            .unwrap_or(1.4) as f32;
        let width = (300. * aspect).min(420.);
        let open = path.clone();
        div()
            .id("image")
            .flex_initial()
            .min_w(px(0.))
            .w(px(width))
            .aspect_ratio(aspect.max(width / 420.))
            .rounded(px(10.))
            .overflow_hidden()
            .cursor_pointer()
            .tooltip(tooltip("Open image"))
            .on_click(cx.listener(move |app, _, _, cx| {
                cx.stop_propagation();
                app.open_file(open.clone(), cx)
            }))
            .child(
                img(PathBuf::from(path))
                    .size_full()
                    .rounded(px(10.))
                    .object_fit(ObjectFit::Cover),
            )
            .into_any_element()
    }

    fn file_content(&self, item: &Item, cx: &mut Context<Self>) -> AnyElement {
        let source = match item.item_type {
            notes::ITEM_IMAGE => icons::IMAGE,
            notes::ITEM_VIDEO => icons::VIDEO,
            notes::ITEM_AUDIO => icons::AUDIO,
            _ => icons::DOCUMENT,
        };
        let path = item.media_path().unwrap_or_default();
        let present = Path::new(&path).is_file();
        let busy = self.downloading.contains(&item.id);
        let title = item
            .data
            .as_ref()
            .and_then(|data| data.get("title"))
            .and_then(|title| title.as_str())
            .filter(|title| !title.is_empty())
            .map(str::to_string)
            .unwrap_or_else(|| notes::type_label(item.item_type).to_string());
        let size = item.media_size().map(size_label).unwrap_or_default();
        let details = match (busy, present) {
            (true, _) => "Downloading…".to_string(),
            (_, true) => size,
            _ if size.is_empty() => "Click to download".to_string(),
            _ => format!("{size} · Click to download"),
        };
        let target = item.clone();
        div()
            .id("file")
            .flex_initial()
            .min_w(px(0.))
            .flex()
            .items_center()
            .gap(px(12.))
            .cursor_pointer()
            .on_click(cx.listener(move |app, _, _, cx| {
                cx.stop_propagation();
                if present {
                    app.open_file(path.clone(), cx)
                } else {
                    app.download(target.clone(), cx)
                }
            }))
            .child(
                div()
                    .flex()
                    .flex_none()
                    .items_center()
                    .justify_center()
                    .size(px(40.))
                    .rounded(px(10.))
                    .bg(theme::primary_container())
                    .child(if busy {
                        spinner(20.).into_any_element()
                    } else {
                        icon(source, 22., theme::on_primary_container()).into_any_element()
                    }),
            )
            .child(
                div()
                    .min_w(px(0.))
                    .child(div().truncate().child(title))
                    .child(
                        div()
                            .text_size(theme::text_px(12.))
                            .text_color(theme::dim())
                            .child(details),
                    ),
            )
            .into_any_element()
    }

    fn location_content(&self, item: &Item, cx: &mut Context<Self>) -> AnyElement {
        let place = item.coordinates();
        div()
            .id("location")
            .flex_initial()
            .min_w(px(0.))
            .flex()
            .items_center()
            .gap(px(10.))
            .cursor_pointer()
            .on_click(cx.listener(move |_, _, _, cx| {
                cx.stop_propagation();
                if let Some((lat, lng)) = place {
                    cx.open_url(&format!(
                        "https://www.openstreetmap.org/?mlat={lat}&mlon={lng}#map=16/{lat}/{lng}"
                    ));
                }
            }))
            .child(icon(icons::LOCATION, 22., theme::primary()))
            .child(div().min_w(px(0.)).truncate().child(item.title()))
            .into_any_element()
    }
}
