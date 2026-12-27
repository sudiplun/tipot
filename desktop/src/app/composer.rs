use gpui::{AnyElement, Context, FontWeight};

use super::widgets::{icon_button, spinner, tooltip};
use super::*;
use crate::icons::{self, icon};
use crate::keys;

impl TipotApp {
    pub(super) fn composer(&mut self, cx: &mut Context<Self>) -> AnyElement {
        let editing = self.editing.is_some();
        let ready = !self.inputs.draft.read(cx).value().trim().is_empty();
        let banner = if editing {
            Some((
                icons::EDIT,
                "Editing note".to_string(),
                self.editing
                    .as_ref()
                    .and_then(|id| self.item(id))
                    .map(Item::summary)
                    .unwrap_or_default(),
            ))
        } else {
            self.reply_to.as_ref().map(|reply| {
                (
                    icons::REPLY,
                    "Replying to".to_string(),
                    notes::summary(reply.item_type, &reply.text),
                )
            })
        };
        div()
            .flex_none()
            .w_full()
            .px(px(16.))
            .pb(px(16.))
            .pt(px(6.))
            .flex()
            .justify_center()
            .child(
                div()
                    .w_full()
                    .max_w(px(760.))
                    .rounded(px(18.))
                    .bg(theme::surface())
                    .border_1()
                    .border_color(theme::divider())
                    .when_some(banner, |el, (source, title, text)| {
                        el.child(
                            div()
                                .flex()
                                .items_center()
                                .gap(px(10.))
                                .pl(px(14.))
                                .pr(px(8.))
                                .pt(px(6.))
                                .child(icon(source, 18., theme::primary()))
                                .child(
                                    div()
                                        .flex_1()
                                        .min_w(px(0.))
                                        .text_size(theme::text_px(12.))
                                        .child(
                                            div()
                                                .font_weight(FontWeight::MEDIUM)
                                                .text_color(theme::primary())
                                                .child(title),
                                        )
                                        .child(
                                            div().truncate().text_color(theme::dim()).child(text),
                                        ),
                                )
                                .child(
                                    icon_button("cancel-compose", icons::CLOSE, "Cancel (Esc)")
                                        .on_click(
                                            cx.listener(|app, _, _, cx| app.cancel_compose(cx)),
                                        ),
                                ),
                        )
                    })
                    .child(
                        div()
                            .flex()
                            .items_end()
                            .gap(px(2.))
                            .p(px(6.))
                            .when(!editing, |el| {
                                el.child(if self.uploading > 0 {
                                    div()
                                        .id("uploading")
                                        .size(px(34.))
                                        .flex()
                                        .items_center()
                                        .justify_center()
                                        .tooltip(tooltip("Adding files"))
                                        .child(spinner(20.))
                                        .into_any_element()
                                } else {
                                    icon_button("attach", icons::ADD, "Attach files (Ctrl+O)")
                                        .on_click(cx.listener(|app, _, window, cx| {
                                            app.pick_files(window, cx)
                                        }))
                                        .into_any_element()
                                })
                                .child(
                                    super::widgets::pressable("task-mode")
                                        .size(px(34.))
                                        .rounded(px(10.))
                                        .hover(|style| style.bg(theme::surface_high()))
                                        .tooltip(tooltip(keys::label("Write tasks (Ctrl+T)")))
                                        .child(icon(
                                            if self.task_mode {
                                                icons::CHECKBOX_ON
                                            } else {
                                                icons::CHECKBOX_OFF
                                            },
                                            20.,
                                            if self.task_mode {
                                                theme::primary()
                                            } else {
                                                theme::dim()
                                            },
                                        ))
                                        .on_click(
                                            cx.listener(|app, _, _, cx| app.toggle_task_mode(cx)),
                                        ),
                                )
                            })
                            .child(
                                div()
                                    .flex_1()
                                    .min_w(px(0.))
                                    .min_h(px(34.))
                                    .flex()
                                    .flex_col()
                                    .justify_center()
                                    .px(px(8.))
                                    .child(self.inputs.draft.clone()),
                            )
                            .child(
                                super::widgets::pressable("send")
                                    .size(px(34.))
                                    .rounded(px(17.))
                                    .tooltip(tooltip(if editing {
                                        "Save (Enter)"
                                    } else {
                                        "Add (Enter)"
                                    }))
                                    .when(ready, |el| {
                                        el.bg(theme::primary())
                                            .hover(|style| style.bg(theme::primary().opacity(0.88)))
                                    })
                                    .when(!ready, |el| el.cursor_default())
                                    .child(icon(
                                        if editing { icons::CHECK } else { icons::SEND },
                                        18.,
                                        if ready {
                                            theme::on_primary()
                                        } else {
                                            theme::outline()
                                        },
                                    ))
                                    .on_click(cx.listener(|app, _, window, cx| {
                                        app.submit_draft(window, cx);
                                        app.focus_draft(window, cx);
                                    })),
                            ),
                    ),
            )
            .into_any_element()
    }
}
