use gpui::{AnyElement, Context, Div, SharedString};

use super::settings_view::{card, column, page, section, setting};
use super::widgets::{ButtonKind, button, heading, hint, icon_button, option_card, spinner};
use super::*;
use crate::icons::{self, icon};

fn amount(bytes: i64) -> String {
    let value = bytes as f64;
    if value >= 1_000_000_000. {
        format!("{:.1} GB", value / 1_000_000_000.)
    } else {
        format!("{:.1} MB", value / 1_000_000.)
    }
}

impl TipotApp {
    fn step_kind(&self) -> &str {
        if self.new_access_key.is_some() {
            return "new_access_key";
        }
        if self.auth_mode == AuthMode::NewPassword {
            return "new_password";
        }
        self.step
            .as_ref()
            .map(|step| step.kind.as_str())
            .unwrap_or_default()
    }

    pub(super) fn focus_new_step(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        if self.view != View::Account {
            self.focused_step.clear();
            return;
        }
        let step = self.step_kind().to_string();
        if self.focused_step == step {
            return;
        }
        let handle = match step.as_str() {
            "signed_out" => self.inputs.email.read(cx).focus_handle(cx),
            "register_device" => self.inputs.device.read(cx).focus_handle(cx),
            "unlock_password" | "new_password" => self.inputs.password.read(cx).focus_handle(cx),
            "unlock_access_key" => self.inputs.words.read(cx).focus_handle(cx),
            _ => self.root_focus.clone(),
        };
        self.focused_step = step;
        window.defer(cx, move |window, cx| window.focus(&handle, cx));
    }

    fn set_auth_mode(&mut self, mode: AuthMode, window: &mut Window, cx: &mut Context<Self>) {
        self.auth_mode = mode;
        self.account_error = None;
        self.account_info = None;
        self.clear_secrets(cx);
        let first = match mode {
            AuthMode::Code | AuthMode::ResetCode => &self.inputs.code,
            AuthMode::NewPassword => &self.inputs.password,
            _ => &self.inputs.email,
        };
        let handle = first.read(cx).focus_handle(cx);
        window.focus(&handle, cx);
        cx.notify();
    }

    fn clear_secrets(&self, cx: &mut Context<Self>) {
        for input in [
            &self.inputs.password,
            &self.inputs.confirm,
            &self.inputs.code,
            &self.inputs.words,
        ] {
            input.update(cx, |input, cx| input.set_text("", cx));
        }
    }

    fn account_task<T: Send + 'static>(
        &mut self,
        window: &mut Window,
        cx: &mut Context<Self>,
        work: impl FnOnce(&str) -> Result<T, String> + Send + 'static,
        done: impl FnOnce(&mut Self, T, &mut Window, &mut Context<Self>) + 'static,
    ) {
        if self.account_busy {
            return;
        }
        self.account_busy = true;
        self.account_error = None;
        self.account_info = None;
        let base = self.base_url.clone();
        cx.spawn_in(window, async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { work(&base) })
                .await;
            let _ = this.update_in(cx, |app, window, cx| {
                app.account_busy = false;
                match result {
                    Ok(value) => done(app, value, window, cx),
                    Err(error) => app.account_error = Some(error),
                }
                app.load_account(cx);
                cx.notify();
            });
        })
        .detach();
        cx.notify();
    }

    fn start_google(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        self.account_task(window, cx, account::google_start, |app, start, _, cx| {
            if !start.url.starts_with("https://") {
                app.account_error = Some("The server sent a wrong sign-in address.".to_string());
                return;
            }
            cx.open_url(&start.url);
            app.google_url = Some(start.url);
            app.google_run += 1;
            app.wait_for_google(app.google_run, cx);
        });
    }

    fn wait_for_google(&self, run: u64, cx: &mut Context<Self>) {
        let base = self.base_url.clone();
        cx.spawn(async move |this, cx| {
            loop {
                cx.background_executor().timer(GOOGLE_POLL).await;
                let address = base.clone();
                let status = cx
                    .background_executor()
                    .spawn(async move { account::google_status(&address) })
                    .await;
                let waiting = this.update(cx, |app, cx| app.google_answered(run, status, cx));
                if !waiting.unwrap_or(false) {
                    break;
                }
            }
        })
        .detach();
    }

    fn google_answered(
        &mut self,
        run: u64,
        status: Result<account::GoogleStatus, String>,
        cx: &mut Context<Self>,
    ) -> bool {
        if self.google_run != run || self.google_url.is_none() {
            return false;
        }
        let error = match status {
            Ok(status) if status.state == "waiting" => return true,
            Ok(status) if status.state == "done" && status.outcome.success() => None,
            Ok(status) if status.state == "done" => Some(status.outcome.label()),
            Ok(_) => Some("Google sign-in took too long. Try again.".to_string()),
            Err(error) => Some(error),
        };
        self.google_url = None;
        self.account_error = error;
        self.load_account(cx);
        cx.notify();
        false
    }

    fn cancel_google(&mut self, cx: &mut Context<Self>) {
        self.google_url = None;
        self.background(cx, account::google_cancel, |app, _, cx| {
            app.load_account(cx)
        });
        cx.notify();
    }

    fn new_password_value(&mut self, cx: &mut Context<Self>) -> Option<String> {
        let password = self.inputs.password.read(cx).value().to_string();
        let problem = account::password_problem(&password).or_else(|| {
            (password != self.inputs.confirm.read(cx).value())
                .then_some("The two passwords do not match.")
        });
        if let Some(problem) = problem {
            self.account_error = Some(problem.to_string());
            cx.notify();
            return None;
        }
        Some(password)
    }

    pub(super) fn submit_account(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        let email = self.inputs.email.read(cx).value().trim().to_string();
        let password = self.inputs.password.read(cx).value().to_string();
        let keys = self
            .step
            .as_ref()
            .and_then(|step| step.keys.clone())
            .unwrap_or_default();
        match self.step_kind() {
            "new_access_key" => {}
            "new_password" => {
                let Some(password) = self.new_password_value(cx) else {
                    return;
                };
                self.account_task(
                    window,
                    cx,
                    move |base| account::update_password(base, &password),
                    |app, outcome, _, cx| {
                        if outcome.success() {
                            app.auth_mode = AuthMode::SignIn;
                            app.clear_secrets(cx);
                            app.account_info = Some("Your password is changed.".to_string());
                        } else {
                            app.account_error = Some(outcome.label());
                        }
                    },
                );
            }
            "register_device" => {
                let title = self.inputs.device.read(cx).value().trim().to_string();
                if title.is_empty() {
                    self.account_error = Some("Enter a name for this device.".to_string());
                    cx.notify();
                    return;
                }
                self.account_task(
                    window,
                    cx,
                    move |base| account::register_device(base, &title),
                    |app, outcome, _, _| {
                        if !outcome.success() {
                            app.account_error = Some(outcome.label());
                        }
                    },
                );
            }
            "choose_key_type" if self.password_key => {
                let Some(password) = self.new_password_value(cx) else {
                    return;
                };
                self.account_task(
                    window,
                    cx,
                    move |base| account::create_password_key(base, &password),
                    |app, _, _, cx| app.account_ready(cx),
                );
            }
            "choose_key_type" => self.account_task(
                window,
                cx,
                account::create_access_key,
                |app, words, _, cx| {
                    app.new_access_key = Some(words);
                    app.clear_secrets(cx);
                },
            ),
            "unlock_password" => self.account_task(
                window,
                cx,
                move |base| account::unlock_password(base, &password, &keys),
                |app, _, _, cx| app.account_ready(cx),
            ),
            "unlock_access_key" => {
                let words = self
                    .inputs
                    .words
                    .read(cx)
                    .value()
                    .split_whitespace()
                    .collect::<Vec<_>>()
                    .join(" ")
                    .to_lowercase();
                self.account_task(
                    window,
                    cx,
                    move |base| account::unlock_access_key(base, &words, &keys),
                    |app, _, _, cx| app.account_ready(cx),
                );
            }
            "ready" if self.change_password => {
                let Some(password) = self.new_password_value(cx) else {
                    return;
                };
                self.account_task(
                    window,
                    cx,
                    move |base| account::change_password_key(base, &password),
                    |app, _, _, cx| {
                        app.change_password = false;
                        app.clear_secrets(cx);
                        app.say("Encryption password changed", None, cx);
                    },
                );
            }
            "signed_out" => self.submit_auth(email, password, window, cx),
            _ => {}
        }
    }

    fn account_ready(&mut self, cx: &mut Context<Self>) {
        self.clear_secrets(cx);
        self.password_key = false;
        self.refresh(cx);
    }

    fn submit_auth(
        &mut self,
        email: String,
        password: String,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        if !email.contains('@') {
            self.account_error = Some("Enter your email address.".to_string());
            cx.notify();
            return;
        }
        let code = self.inputs.code.read(cx).value().trim().to_string();
        match self.auth_mode {
            AuthMode::SignIn => self.account_task(
                window,
                cx,
                move |base| account::sign_in(base, &email, &password),
                Self::auth_answered,
            ),
            AuthMode::SignUp => {
                let Some(password) = self.new_password_value(cx) else {
                    return;
                };
                self.account_task(
                    window,
                    cx,
                    move |base| account::sign_up(base, &email, &password),
                    Self::auth_answered,
                );
            }
            AuthMode::Forgot => self.account_task(
                window,
                cx,
                move |base| account::reset_password(base, &email),
                |app, outcome, window, cx| {
                    if outcome.success() || outcome.kind == "confirmation_required" {
                        app.set_auth_mode(AuthMode::ResetCode, window, cx);
                    } else {
                        app.account_error = Some(outcome.label());
                    }
                },
            ),
            AuthMode::Code | AuthMode::ResetCode => {
                let reset = self.auth_mode == AuthMode::ResetCode;
                let purpose = if reset { "PASSWORD_RESET" } else { "SIGN_UP" };
                self.account_task(
                    window,
                    cx,
                    move |base| account::verify_code(base, &email, &code, purpose),
                    move |app, outcome, window, cx| {
                        if outcome.success() && reset {
                            app.set_auth_mode(AuthMode::NewPassword, window, cx);
                        } else {
                            app.auth_answered(outcome, window, cx);
                        }
                    },
                );
            }
            AuthMode::NewPassword => {}
        }
    }

    fn auth_answered(
        &mut self,
        outcome: account::Outcome,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        if outcome.success() {
            self.set_auth_mode(AuthMode::SignIn, window, cx);
        } else if outcome.kind == "confirmation_required" {
            self.set_auth_mode(AuthMode::Code, window, cx);
        } else {
            self.account_error = Some(outcome.label());
        }
    }

    pub(super) fn ask_sign_out(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        self.menu = None;
        self.keep_notes = true;
        self.dialog = Some(Dialog::SignOut {
            can_keep: self.lock == Lock::Open,
        });
        window.focus(&self.dialog_focus, cx);
        cx.notify();
    }

    pub(super) fn sign_out(&mut self, keep_notes: bool, cx: &mut Context<Self>) {
        self.account_busy = true;
        self.background(
            cx,
            move |base| account::sign_out(base, keep_notes).map(|_| ()),
            move |app, result, cx| {
                app.account_busy = false;
                match result {
                    Ok(()) => {
                        if !keep_notes {
                            app.lock = Lock::Open;
                            app.lock_on = false;
                        }
                        app.auth_mode = AuthMode::SignIn;
                        app.show_access_key = false;
                        app.change_password = false;
                        app.clear_secrets(cx);
                        app.say(
                            if keep_notes {
                                "Signed out. Your notes are still on this device."
                            } else {
                                "Signed out"
                            },
                            None,
                            cx,
                        );
                    }
                    Err(error) => app.fail(error, cx),
                }
                app.load_account(cx);
                app.refresh(cx);
            },
        );
    }

    pub(super) fn set_kept_email(&mut self, email: String, cx: &mut Context<Self>) {
        if self.kept_email == email {
            return;
        }
        if !email.is_empty() {
            self.inputs
                .email
                .update(cx, |input, cx| input.set_text(email.clone(), cx));
        }
        self.kept_email = email;
    }

    fn kept_notice(&self) -> Option<Div> {
        (!self.kept_email.is_empty()).then(|| {
            hint(format!(
                "The notes on this device belong to {}. Sign in to that account to sync them again. Another account removes them.",
                self.kept_email
            ))
        })
    }

    pub(super) fn account_view(&mut self, cx: &mut Context<Self>) -> AnyElement {
        let content = match self.step_kind() {
            "" => div()
                .flex_1()
                .flex()
                .flex_col()
                .items_center()
                .justify_center()
                .gap(px(14.))
                .child(spinner(28.))
                .child(
                    button("retry-account", "Try again", ButtonKind::Text, true)
                        .on_click(cx.listener(|app, _, _, cx| app.load_account(cx))),
                )
                .into_any_element(),
            "ready" => self.account_overview(cx),
            _ => {
                let form = self.account_form(cx);
                page("account-form")
                    .flex()
                    .flex_col()
                    .items_center()
                    .child(
                        div()
                            .w_full()
                            .max_w(px(420.))
                            .mt(px(48.))
                            .flex()
                            .flex_col()
                            .gap(px(14.))
                            .p(px(24.))
                            .rounded(px(18.))
                            .bg(theme::surface_low())
                            .border_1()
                            .border_color(theme::divider())
                            .child(form),
                    )
                    .into_any_element()
            }
        };
        div()
            .flex()
            .flex_col()
            .flex_1()
            .min_w(px(0.))
            .h_full()
            .child(self.plain_header("Account", cx))
            .child(content)
            .into_any_element()
    }

    fn messages(&self) -> Div {
        div()
            .flex()
            .flex_col()
            .text_size(theme::text_px(13.))
            .when_some(self.account_error.clone(), |el, error| {
                el.child(div().text_color(theme::error()).child(error))
            })
            .when_some(self.account_info.clone(), |el, info| {
                el.child(div().text_color(theme::primary()).child(info))
            })
    }

    fn submit_button(&self, label: &'static str, cx: &mut Context<Self>) -> AnyElement {
        button(
            "account-submit",
            if self.account_busy {
                "Please wait…"
            } else {
                label
            },
            ButtonKind::Primary,
            !self.account_busy,
        )
        .w_full()
        .min_h(px(42.))
        .on_click(cx.listener(|app, _, window, cx| app.submit_account(window, cx)))
        .into_any_element()
    }

    fn google_button(&self, cx: &mut Context<Self>) -> AnyElement {
        button(
            "google",
            "Continue with Google",
            ButtonKind::Tonal,
            !self.account_busy,
        )
        .w_full()
        .min_h(px(42.))
        .on_click(cx.listener(|app, _, window, cx| app.start_google(window, cx)))
        .into_any_element()
    }

    fn mode_link(&self, label: &'static str, mode: AuthMode, cx: &mut Context<Self>) -> AnyElement {
        button(label, label, ButtonKind::Text, !self.account_busy)
            .on_click(cx.listener(move |app, _, window, cx| app.set_auth_mode(mode, window, cx)))
            .into_any_element()
    }

    fn sign_out_link(&self, cx: &mut Context<Self>) -> AnyElement {
        button(
            "leave",
            "Use another account",
            ButtonKind::Text,
            !self.account_busy,
        )
        .on_click(cx.listener(|app, _, window, cx| app.ask_sign_out(window, cx)))
        .into_any_element()
    }

    fn account_form(&self, cx: &mut Context<Self>) -> Div {
        let form = div().flex().flex_col().gap(px(14.));
        let inputs = &self.inputs;
        let email = inputs.email.read(cx).value().to_string();
        match self.step_kind() {
            "new_access_key" => {
                let words = self.new_access_key.clone().unwrap_or_default();
                form.child(heading("Save your access key"))
                    .child(hint(
                        "These 24 words are the only way to read your notes on another device. Nobody can recover them for you. Write them down and keep them safe.",
                    ))
                    .child(self.word_grid(&words))
                    .child(
                        button("copy-key", "Copy words", ButtonKind::Tonal, true)
                            .w_full()
                            .on_click(cx.listener(move |app, _, _, cx| {
                                app.copy_text(words.clone(), cx)
                            })),
                    )
                    .child(
                        button("key-saved", "I saved the words", ButtonKind::Primary, true)
                            .w_full()
                            .on_click(cx.listener(|app, _, _, cx| {
                                app.new_access_key = None;
                                app.load_account(cx);
                                cx.notify();
                            })),
                    )
            }
            "new_password" => form
                .child(heading("Choose a new password"))
                .child(inputs.password.clone())
                .child(inputs.confirm.clone())
                .child(self.messages())
                .child(self.submit_button("Save password", cx)),
            "register_device" => form
                .child(heading("Name this device"))
                .child(hint("The name shows up in the device list of your account."))
                .child(inputs.device.clone())
                .child(self.messages())
                .child(self.submit_button("Continue", cx))
                .child(self.sign_out_link(cx)),
            "choose_key_type" => form
                .child(heading("Protect your notes"))
                .child(hint(
                    "Notes are encrypted on this device before they sync. Choose what unlocks them on your other devices.",
                ))
                .child(self.key_choice(
                    false,
                    "Access key",
                    "24 random words. Strongest, but you must keep them.",
                    cx,
                ))
                .child(self.key_choice(
                    true,
                    "Encryption password",
                    "A password you choose and remember.",
                    cx,
                ))
                .when(self.password_key, |el| {
                    el.child(inputs.password.clone())
                        .child(inputs.confirm.clone())
                })
                .child(self.messages())
                .child(self.submit_button("Continue", cx))
                .child(self.sign_out_link(cx)),
            "unlock_password" => form
                .child(heading("Unlock your notes"))
                .child(hint("Enter the encryption password of this account."))
                .child(inputs.password.clone())
                .child(self.messages())
                .child(self.submit_button("Unlock", cx))
                .child(self.sign_out_link(cx)),
            "unlock_access_key" => form
                .child(heading("Unlock your notes"))
                .child(hint("Enter the 24 words of your access key, separated by spaces."))
                .child(inputs.words.clone())
                .child(self.messages())
                .child(self.submit_button("Unlock", cx))
                .child(self.sign_out_link(cx)),
            _ => match self.auth_mode {
                _ if self.google_url.is_some() => form
                    .child(heading("Continue in your browser"))
                    .child(hint(
                        "Choose your Google account there. Tipot goes on by itself when you are done.",
                    ))
                    .child(
                        button("google-again", "Open the browser again", ButtonKind::Tonal, true)
                            .w_full()
                            .on_click(cx.listener(|app, _, _, cx| {
                                if let Some(url) = app.google_url.as_ref() {
                                    cx.open_url(url);
                                }
                            })),
                    )
                    .child(
                        button("google-cancel", "Cancel", ButtonKind::Text, true)
                            .on_click(cx.listener(|app, _, _, cx| app.cancel_google(cx))),
                    ),
                AuthMode::SignUp => form
                    .child(heading("Create an account"))
                    .child(hint("Sync your notes between devices, encrypted end to end."))
                    .children(self.kept_notice())
                    .child(inputs.email.clone())
                    .child(inputs.password.clone())
                    .child(inputs.confirm.clone())
                    .child(hint(
                        "At least 10 characters with upper case, lower case, a digit and a symbol.",
                    ))
                    .child(self.messages())
                    .child(self.submit_button("Create account", cx))
                    .child(self.google_button(cx))
                    .child(self.mode_link("I have an account", AuthMode::SignIn, cx)),
                AuthMode::Code | AuthMode::ResetCode => form
                    .child(heading("Check your email"))
                    .child(hint(format!("We sent a code to {email}.")))
                    .child(inputs.code.clone())
                    .child(self.messages())
                    .child(self.submit_button("Confirm", cx))
                    .child(
                        button("resend", "Send the code again", ButtonKind::Text, !self.account_busy)
                            .on_click(cx.listener(|app, _, window, cx| {
                                app.resend(window, cx)
                            })),
                    )
                    .child(self.mode_link("Back to sign in", AuthMode::SignIn, cx)),
                AuthMode::Forgot => form
                    .child(heading("Reset your password"))
                    .child(hint("We send a code to your email address."))
                    .child(inputs.email.clone())
                    .child(self.messages())
                    .child(self.submit_button("Send code", cx))
                    .child(self.mode_link("Back to sign in", AuthMode::SignIn, cx)),
                _ => form
                    .child(heading("Sign in to Tipot"))
                    .child(hint(
                        "Sync your notes between devices, encrypted end to end. Tipot also works without an account.",
                    ))
                    .children(self.kept_notice())
                    .child(inputs.email.clone())
                    .child(inputs.password.clone())
                    .child(self.messages())
                    .child(self.submit_button("Sign in", cx))
                    .child(self.google_button(cx))
                    .child(
                        div()
                            .flex()
                            .flex_wrap()
                            .justify_between()
                            .child(self.mode_link("Create an account", AuthMode::SignUp, cx))
                            .child(self.mode_link("Forgot password", AuthMode::Forgot, cx)),
                    ),
            },
        }
    }

    fn resend(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        let email = self.inputs.email.read(cx).value().trim().to_string();
        let reset = self.auth_mode == AuthMode::ResetCode;
        self.account_task(
            window,
            cx,
            move |base| {
                if reset {
                    account::reset_password(base, &email).map(|_| ())
                } else {
                    account::resend_code(base, &email).map(|_| ())
                }
            },
            |app, _, _, _| app.account_info = Some("A new code is on its way.".to_string()),
        );
    }

    fn key_choice(
        &self,
        password: bool,
        title: &'static str,
        body: &'static str,
        cx: &mut Context<Self>,
    ) -> AnyElement {
        option_card(title, title, body, self.password_key == password)
            .on_click(cx.listener(move |app, _, _, cx| {
                app.password_key = password;
                app.account_error = None;
                cx.notify();
            }))
            .into_any_element()
    }

    fn word_grid(&self, words: &str) -> Div {
        div()
            .flex()
            .flex_wrap()
            .p(px(12.))
            .rounded(px(12.))
            .bg(theme::surface())
            .text_size(theme::text_px(13.))
            .children(words.split_whitespace().enumerate().map(|(index, word)| {
                div()
                    .flex()
                    .gap(px(6.))
                    .w(gpui::relative(1. / 3.))
                    .py(px(4.))
                    .child(
                        div()
                            .w(px(20.))
                            .text_color(theme::dim())
                            .child((index + 1).to_string()),
                    )
                    .child(word.to_string())
            }))
    }

    fn account_overview(&self, cx: &mut Context<Self>) -> AnyElement {
        let plan = self.plan.clone().unwrap_or_default();
        let email = if self.email_address.is_empty() {
            "Signed in".to_string()
        } else {
            self.email_address.clone()
        };
        let plan_label = if plan.plan_expired {
            "Your plan has expired. Sync is paused."
        } else if plan.has_plan {
            "Your plan is active."
        } else {
            "No active plan."
        };
        let password_key = plan
            .key_type
            .as_deref()
            .is_some_and(|key| key.contains("password"));
        let used = if plan.total_storage_bytes > 0 {
            (plan.used_storage_bytes as f32 / plan.total_storage_bytes as f32).clamp(0., 1.)
        } else {
            0.
        };
        page("account-page")
            .child(
                column()
                    .child(section("Account"))
                    .child(
                        card()
                            .child(
                                setting(email, plan_label).child(
                                    button(
                                        "sign-out",
                                        "Sign out",
                                        ButtonKind::Danger,
                                        !self.account_busy,
                                    )
                                    .on_click(cx.listener(
                                        |app, _, window, cx| app.ask_sign_out(window, cx),
                                    )),
                                ),
                            )
                            .when(plan.total_storage_bytes > 0, |el| {
                                el.child(
                                    div()
                                        .px(px(16.))
                                        .pb(px(16.))
                                        .child(
                                            div()
                                                .h(px(6.))
                                                .w_full()
                                                .rounded(px(3.))
                                                .bg(theme::surface_highest())
                                                .child(
                                                    div()
                                                        .h_full()
                                                        .w(gpui::relative(used))
                                                        .rounded(px(3.))
                                                        .bg(theme::primary()),
                                                ),
                                        )
                                        .child(
                                            hint(format!(
                                                "{} of {} used",
                                                amount(plan.used_storage_bytes),
                                                amount(plan.total_storage_bytes)
                                            ))
                                            .mt(px(6.))
                                            .text_size(theme::text_px(12.)),
                                        ),
                                )
                            }),
                    )
                    .child(section("Encryption"))
                    .child(self.encryption_card(password_key, cx))
                    .child(section("Devices"))
                    .child(card().children(self.devices.iter().map(|device| {
                        let id = device.id.clone();
                        let title = if device.title.is_empty() {
                            "Unnamed device".to_string()
                        } else {
                            device.title.clone()
                        };
                        let current = device.id == self.device_id;
                        let detail = match (device.enabled(), device.last_at) {
                            (false, _) => "Disabled".to_string(),
                            _ if current => "This device".to_string(),
                            (true, 0) => "Active".to_string(),
                            (true, at) => format!("Last used {}", dates::ago(at)),
                        };
                        let question = format!("Disable {title}?");
                        let body = "It stops syncing with your account.";
                        div()
                            .flex()
                            .items_center()
                            .pl(px(16.))
                            .child(icon(icons::DEVICE, 20., theme::dim()))
                            .child(setting(title, detail).flex_1())
                            .when(device.enabled() && !current, |el| {
                                el.child(
                                    icon_button(
                                        SharedString::from(format!("device-{}", device.id)),
                                        icons::CLOSE,
                                        "Disable device",
                                    )
                                    .mr(px(12.))
                                    .on_click(cx.listener(
                                        move |app, _, window, cx| {
                                            app.confirm(
                                                question.clone(),
                                                body,
                                                "Disable",
                                                ConfirmAction::DisableDevice(id.clone()),
                                                window,
                                                cx,
                                            )
                                        },
                                    )),
                                )
                            })
                    }))),
            )
            .into_any_element()
    }

    fn encryption_card(&self, password_key: bool, cx: &mut Context<Self>) -> Div {
        let key = self.access_key.clone().filter(|key| key.available);
        card()
            .when_some(key, |el, key| {
                let shown = self.show_access_key;
                let words = key.words.clone();
                el.child(
                    setting(
                        "Access key",
                        "The 24 words that unlock your notes on another device.",
                    )
                    .when(shown, |el| {
                        el.child(
                            icon_button("copy-access-key", icons::COPY, "Copy words").on_click(
                                cx.listener(move |app, _, _, cx| app.copy_text(words.clone(), cx)),
                            ),
                        )
                    })
                    .child(
                        button(
                            "show-access-key",
                            if shown { "Hide" } else { "Show" },
                            ButtonKind::Tonal,
                            true,
                        )
                        .on_click(cx.listener(|app, _, _, cx| {
                            app.show_access_key = !app.show_access_key;
                            cx.notify();
                        })),
                    ),
                )
                .when(shown, |el| {
                    el.child(
                        div()
                            .px(px(16.))
                            .pb(px(16.))
                            .child(self.word_grid(&key.words)),
                    )
                })
            })
            .when(password_key, |el| {
                el.child(
                    setting(
                        "Encryption password",
                        "Unlocks your notes on another device.",
                    )
                    .child(
                        button(
                            "change-password",
                            if self.change_password {
                                "Cancel"
                            } else {
                                "Change"
                            },
                            ButtonKind::Tonal,
                            true,
                        )
                        .on_click(cx.listener(|app, _, _, cx| {
                            app.change_password = !app.change_password;
                            app.account_error = None;
                            app.clear_secrets(cx);
                            cx.notify();
                        })),
                    ),
                )
                .when(self.change_password, |el| {
                    el.child(
                        div()
                            .flex()
                            .flex_col()
                            .gap(px(12.))
                            .px(px(16.))
                            .pb(px(16.))
                            .child(self.inputs.password.clone())
                            .child(self.inputs.confirm.clone())
                            .child(self.messages())
                            .child(self.submit_button("Change password", cx)),
                    )
                })
            })
            .when(
                !password_key && !self.access_key.as_ref().is_some_and(|key| key.available),
                |el| {
                    el.child(setting(
                        "Encrypted end to end",
                        "Only your devices can read your notes.",
                    ))
                },
            )
    }
}
