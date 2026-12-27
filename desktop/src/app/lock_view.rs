use std::time::SystemTime;

use gpui::{AnyElement, Context, Div, Focusable, Window};

use super::widgets::{ButtonKind, button, heading, hint, switch};
use super::*;
use crate::icons::{self, icon};

const PIN_DIGITS: usize = 6;
const AWAY_LIMIT: Duration = Duration::from_secs(5 * 60);

#[derive(Clone, Copy, Debug, PartialEq)]
pub(super) enum Lock {
    Unknown,
    Open,
    Locked,
}

fn pin_digits(text: &str) -> String {
    text.chars()
        .filter(char::is_ascii_digit)
        .take(PIN_DIGITS)
        .collect()
}

impl TipotApp {
    pub(super) fn load_lock(&mut self, cx: &mut Context<Self>) {
        self.background(cx, settings::lock_enabled, |app, result, cx| {
            let Ok(enabled) = result else {
                return;
            };
            if app.lock != Lock::Unknown {
                return;
            }
            app.lock_on = enabled;
            app.lock = Lock::Open;
            app.lock_now(cx);
        });
    }

    pub(super) fn lock_now(&mut self, cx: &mut Context<Self>) {
        if !self.lock_on || self.lock == Lock::Locked {
            return;
        }
        self.lock = Lock::Locked;
        self.lock_focus = true;
        self.lock_error = None;
        self.menu = None;
        self.dialog = None;
        self.toast = None;
        self.show_access_key = false;
        self.clear_pins(cx);
        cx.notify();
    }

    pub(super) fn window_left(&mut self, cx: &mut Context<Self>) {
        let left = SystemTime::now();
        self.left_at = Some(left);
        cx.spawn(async move |this, cx| {
            cx.background_executor().timer(AWAY_LIMIT).await;
            let _ = this.update(cx, |app, cx| {
                if app.left_at == Some(left) {
                    app.lock_now(cx);
                }
            });
        })
        .detach();
    }

    pub(super) fn window_returned(&mut self, cx: &mut Context<Self>) {
        let away = self
            .left_at
            .take()
            .and_then(|left| left.elapsed().ok())
            .unwrap_or_default();
        if away >= AWAY_LIMIT {
            self.lock_now(cx);
        }
    }

    pub(super) fn clear_pins(&self, cx: &mut Context<Self>) {
        for input in [&self.inputs.pin, &self.inputs.pin_again] {
            input.update(cx, |input, cx| input.set_text("", cx));
        }
    }

    pub(super) fn focus_lock(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        if std::mem::take(&mut self.lock_focus) {
            let handle = self.inputs.pin.read(cx).focus_handle(cx);
            window.focus(&handle, cx);
        }
    }

    pub(super) fn pin_changed(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        for input in [&self.inputs.pin, &self.inputs.pin_again] {
            let digits = pin_digits(input.read(cx).value());
            if input.read(cx).value() != digits {
                input.update(cx, |input, cx| input.set_text(digits, cx));
            }
        }
        if self.lock == Lock::Locked && self.inputs.pin.read(cx).value().len() == PIN_DIGITS {
            self.submit_pin(window, cx);
        }
    }

    pub(super) fn submit_pin(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        let pin = self.inputs.pin.read(cx).value().to_string();
        let again = self.inputs.pin_again.read(cx).value().to_string();
        let locked = self.lock == Lock::Locked;
        let turn_on = matches!(self.dialog, Some(Dialog::AppLock { on: true }));
        if self.lock_busy {
            return;
        }
        if pin.len() != PIN_DIGITS {
            self.pin_failed("Enter 6 digits.".to_string(), cx);
            return;
        }
        if !locked && turn_on && pin != again {
            self.pin_failed("The PINs do not match.".to_string(), cx);
            return;
        }
        self.lock_busy = true;
        let base = self.base_url.clone();
        cx.spawn_in(window, async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move {
                    if locked {
                        settings::lock_check(&base, &pin)
                    } else if turn_on {
                        settings::lock_set(&base, &pin)
                    } else {
                        settings::lock_remove(&base, &pin)
                    }
                })
                .await;
            let _ = this.update_in(cx, |app, window, cx| {
                app.lock_busy = false;
                match result {
                    Err(error) => {
                        app.clear_pins(cx);
                        app.pin_failed(error, cx);
                    }
                    Ok(()) if locked => {
                        app.lock = Lock::Open;
                        app.close_dialog(window, cx);
                        app.refresh(cx);
                    }
                    Ok(()) => {
                        app.lock_on = turn_on;
                        app.close_dialog(window, cx);
                    }
                }
                cx.notify();
            });
        })
        .detach();
        cx.notify();
    }

    fn pin_failed(&mut self, error: String, cx: &mut Context<Self>) {
        if self.lock == Lock::Locked {
            self.lock_error = Some(error);
        } else {
            self.dialog_error = Some(error);
        }
        cx.notify();
    }

    pub(super) fn open_lock_dialog(
        &mut self,
        on: bool,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        self.menu = None;
        self.clear_pins(cx);
        self.dialog_error = None;
        self.dialog = Some(Dialog::AppLock { on });
        let handle = self.inputs.pin.read(cx).focus_handle(cx);
        window.focus(&handle, cx);
        cx.notify();
    }

    pub(super) fn lock_form(&self, on: bool, cx: &mut Context<Self>) -> Div {
        let ready = self.snapshot.account_state == "ready";
        let (title, text, label) = if on {
            (
                "Turn on app lock",
                if ready {
                    "Choose a 6-digit PIN. If you forget it, you have to sign out, which removes the notes from this device."
                } else {
                    "Choose a 6-digit PIN and keep it somewhere safe. Tipot cannot recover it."
                },
                "Turn on",
            )
        } else {
            ("Turn off app lock", "Enter your PIN.", "Turn off")
        };
        div()
            .flex()
            .flex_col()
            .gap(px(16.))
            .child(heading(title))
            .child(hint(text))
            .child(self.inputs.pin.clone())
            .when(on, |el| el.child(self.inputs.pin_again.clone()))
            .children(self.dialog_problem())
            .child(self.dialog_buttons(label, cx))
    }

    pub(super) fn lock_setting(&self, cx: &mut Context<Self>) -> Div {
        let on = self.lock_on;
        settings_view::setting(
            "App lock",
            "Asks for a PIN when Tipot opens, and after 5 minutes in other windows.",
        )
        .when(on, |el| {
            el.child(
                button("lock-now", "Lock now", ButtonKind::Tonal, true)
                    .on_click(cx.listener(|app, _, _, cx| app.lock_now(cx))),
            )
        })
        .child(
            switch("app-lock", "App lock", on).on_click(
                cx.listener(move |app, _, window, cx| app.open_lock_dialog(!on, window, cx)),
            ),
        )
    }

    pub(super) fn lock_view(&self, cx: &mut Context<Self>) -> AnyElement {
        let signed_in = !matches!(self.snapshot.account_state.as_str(), "" | "signed_out");
        let label = if self.lock_busy {
            "Please wait…"
        } else {
            "Unlock"
        };
        div()
            .size_full()
            .flex()
            .items_center()
            .justify_center()
            .p(px(16.))
            .child(
                div()
                    .w_full()
                    .max_w(px(340.))
                    .flex()
                    .flex_col()
                    .gap(px(14.))
                    .child(
                        div()
                            .flex()
                            .flex_col()
                            .items_center()
                            .gap(px(8.))
                            .child(icon(icons::LOCK, 40., theme::primary()))
                            .child(heading("Tipot is locked"))
                            .child(hint("Enter your 6-digit PIN.")),
                    )
                    .child(self.inputs.pin.clone())
                    .when_some(self.lock_error.clone(), |el, error| {
                        el.child(
                            div()
                                .text_size(theme::text_px(13.))
                                .text_color(theme::error())
                                .child(error),
                        )
                    })
                    .child(
                        button("unlock", label, ButtonKind::Primary, !self.lock_busy)
                            .min_h(px(42.))
                            .on_click(cx.listener(|app, _, window, cx| app.submit_pin(window, cx))),
                    )
                    .when(signed_in, |el| {
                        el.child(
                            button("forgot-pin", "Forgot PIN", ButtonKind::Text, true).on_click(
                                cx.listener(|app, _, window, cx| app.ask_sign_out(window, cx)),
                            ),
                        )
                    }),
            )
            .into_any_element()
    }
}

#[cfg(test)]
mod tests {
    use super::pin_digits;

    #[test]
    fn pins_keep_only_six_digits() {
        assert_eq!(pin_digits("12a 34-5678"), "123456");
        assert_eq!(pin_digits("٣x"), "");
    }
}
