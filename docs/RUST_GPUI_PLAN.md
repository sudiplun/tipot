# Rust GPUI desktop plan

## Goal

Build the Tipot Linux desktop app with Rust and GPUI. The desktop app is a local frontend. The Go core owns auth, encryption, sync, notes, media, backup, and the local database.

The app must match the useful desktop features of the Android app. It must also work with the Omarchy bar plugin through the Go core control socket.

This plan covers the research, architecture, phases, and known gaps. The crate in `desktop/` now covers Phases 0 to 3 and parts of Phases 4 to 6. See [Current state](#current-state) for what works and what is still open. The app reference is in [desktop/README.md](../desktop/README.md).

## Current state

| Phase | State |
| --- | --- |
| 0: foundation | Done. Window, text input, health check, core start, single-instance lock. |
| 1: onboarding and unlock | Done against the core endpoints. Google sign-in is not included. |
| 2: notes core | Done for categories, groups, items, tasks, star, pin, complete, archive, trash, search, starred, recent, and reorder. |
| 3: editors and organization | Done for category and group forms, move item, and up/down reorder. |
| 4: settings, account, backup | Partial. Themes, plan, storage, devices, access key, sync, and backup work. Font scale, language, and the logs view are open. |
| 5: rich notes | Partial. Attach by file path and Open with `xdg-open` work. Inline preview, recording, location, and contact are open. |
| 6: integration and packaging | Partial. Desktop entry, icon, and the single-instance lock exist. Release builds and the Omarchy socket are not checked yet. |

Checks: `cargo fmt --check`, `cargo clippy -- -D warnings`, and `cargo test`. The layout was checked on a Wayland session at 957 px of window width. The default 1180x760 window and X11 are not checked.

## Repository and merge strategy

- Keep the Go core, native Android app, Rust desktop app, and Omarchy plugin in one repo. They share the API, crypto, backup format, and release version.
- Merge the `go-core` branch into `main` after a short real-device check of the native Android app.
- Start Rust work on a new branch from updated `main`, for example `feat/rust-gpui`.
- The legacy KMP modules were removed from the repository.
- Move the core to another repo only if another product will use it as a separate package with its own release cycle.

## Research summary

### What exists today

- `go-core` is a local HTTP API on `127.0.0.1:8787`.
- The core owns the SQLite queue, crypto, Supabase auth, account keys, devices, sync, notes, media upload/download, backup, and preferences.
- `tipot-core` is also a CLI and a desktop control socket server.
- `tipot-core socket` serves HTTP and a Unix socket at `$XDG_RUNTIME_DIR/tipot/tipot.sock` (fallback `$XDG_STATE_HOME/tipot/tipot.sock`). It writes `$XDG_STATE_HOME/tipot/sync-status.json`.
- The Omarchy plugin uses the same socket with JSON lines: `status`, `sync`, `list`, `groups`, `create`, `update`, `delete`, `complete`, `quit`.
- `androidApp` is the native Android port on the same Go core. `docs/ANDROID_UI_MAP.md` lists parity and gaps.
- The KMP desktop app under `composeApp` was removed.
- `desktop/` holds the Rust GPUI app. It opens a real window only when `gpui_platform` has the `wayland` or `x11` feature; without them it runs headless.

### KMP desktop features to port

- Sign in, sign up, email code verification, resend, forgot password, and reset password.
- Device registration, access key setup or view, password key setup, unlock with password or access key.
- Account overview, plan and storage usage, device list, disable device, change key password, sign out.
- Home categories, DND groups, groups, date sections, item list, draft input bar with task mode.
- Text, task, and completed task items.
- Edit item, star, pin, task type, move group, archive, delete, reply, copy, share.
- Search, recent, starred, and trash tabs with multi-select restore and delete.
- Category and group editors with color, category picker, date-time switch, and note border switch.
- Reorder categories and groups.
- Image and file attachments, image viewer with zoom, basic video and audio playback, audio recording.
- Location items, contact items, and map open.
- Settings: light/dark/system theme, AMOLED dark, font size, time format, language preference, auto open group, backup and restore, logs.
- Desktop integrations in the KMP app: `.env` lookup, `xdg-open`, file picker by `zenity` or `kdialog`, microphone, periodic background sync, local log file, secret storage by `secret-tool`, no biometric auth.

### Go core API available now

- Auth and onboarding: `POST /v1/auth/signin`, `signup`, `verify`, `resend`, `reset`, `password`, `signout`.
- Account: `GET /v1/account/step`, `POST /v1/account/register`, `POST /v1/account/keys/access`, `POST /v1/account/keys/password`, `POST /v1/account/keys/password/change`, `POST /v1/account/unlock/password`, `POST /v1/account/unlock/access-key`.
- Account data: `GET /v1/account/plan`, `GET /v1/account/devices`, `POST /v1/account/devices/{id}/disable`, `GET /v1/account/access-key`.
- Sync: `POST /v1/sync/trigger`, `GET /v1/sync/status`, `GET /v1/changes/count`.
- Preferences: `GET`, `PUT`, `DELETE /v1/preferences/{key}`.
- Notes: categories, groups, items, item type, item move, archive, restore, delete, star, pin, complete, search, starred, trash, recent, DND category, reorder.
- Media: `POST /v1/notes/media` (multipart upload), `POST /v1/media/download`.
- Backup: `POST /v1/backup/create`, `POST /v1/backup/restore`.
- Health: `GET /health`.

### Go core gaps for desktop

- `tipot-core socket` defaults `-db` to `$XDG_DATA_HOME/tipot/tipot.db` and the socket to `$XDG_RUNTIME_DIR/tipot/tipot.sock`, and creates the data folder at startup. The desktop passes explicit paths, so this is no longer a gap.
- The core has a sync engine and realtime code, but the HTTP server only syncs on an explicit trigger or socket `sync` command. Desktop needs periodic or automatic sync, or a clear manual sync and background timer.
- There is no log API or log file for the desktop logs screen.
- Backup create writes into the media parent directory and returns that local path. The desktop must show or share that path, and restore needs a path chosen by the user.
- Secure storage uses `0600` files in the secure directory, not desktop secret storage. This is a known gap from the core README.
- The core status endpoint only reports the last in-process sync result after a trigger. The desktop should poll after commands or read the status file.
- Media upload stores files with random names under `MediaDir/<mime>/`. Image thumbnails are not generated on upload.

### GPUI research

- Current crate: `gpui = "0.3.0"` with `gpui-platform = "0.3.0"`.
- Rust toolchain: `rustc 1.100.1`, `cargo 1.100.1`. GPUI targets current stable Rust and edition 2024.
- GPUI is pre-1.0, so pin the exact version and check API changes on upgrade.
- GPUI supports Wayland and X11 on Linux, but `gpui_platform` does not turn those backends on by default. Without the `wayland` or `x11` feature the app runs headless and opens no window. A working GPU/EGL/Vulkan stack is needed at runtime.
- GPUI gives flexbox-style layout, colors, borders, rounded corners, hover states, clipping, scroll containers, and `div` builders.
- GPUI has no built-in text field in the core crate. A reusable text input must be built from the GPUI `Element` and `EntityInputHandler` pattern. It must support focus, caret, selection, paste, cut, copy, backspace, delete, enter, and IME.
- GPUI has `cx.spawn` plus `background_executor` for async work and timers. HTTP calls must run off the UI thread.
- GPUI has clipboard read/write (`ClipboardItem`) and `cx.open_url`.
- GPUI examples show app startup with `gpui_platform::application().run`, `cx.open_window`, `WindowOptions`, `Render`, and `track_focus`.
- File pickers are not in GPUI core. The desktop can use `zenity` or `kdialog` like the KMP desktop app, or use a portal command.
- Opening URLs and files can use `xdg-open`, matching the KMP desktop app.
- There is no built-in system tray support in the reviewed GPUI examples. Tray support is not required for the first desktop version.

## Architecture choice

Use a thin Rust frontend and keep all storage and crypto in the Go core.

- Add a new `desktop/` Rust crate for the GPUI app.
- The desktop talks to the core over HTTP on `127.0.0.1:8787`.
- The desktop can start the core as a child process when `/health` fails.
- Use one core process per user. The core owns the SQLite database, secure files, media folder, control socket, and status file. This avoids two processes writing the same database.
- The desktop starts `tipot-core socket` or `tipot-core serve` with explicit paths.
- Preferred desktop paths:
  - Data: `$XDG_DATA_HOME/tipot` or `~/.local/share/tipot`
  - Database: `$XDG_DATA_HOME/tipot/tipot.db`
  - Secure: `$XDG_DATA_HOME/tipot/secure`
  - Media: `$XDG_DATA_HOME/tipot/ntsmedia`
  - State: `$XDG_STATE_HOME/tipot` or `~/.local/state/tipot`
  - Socket: `$XDG_RUNTIME_DIR/tipot/tipot.sock` (fallback `$XDG_STATE_HOME/tipot/tipot.sock`)
  - Status: `$XDG_STATE_HOME/tipot/sync-status.json`
- If the user already runs the core as a service or from the CLI, the desktop uses it and does not start a second one.
- The desktop shows a clear screen when the core is not running and cannot be started.
- The core reads `SUPABASE_URL` and `SUPABASE_KEY` from the environment or `.env`, the same as the KMP desktop app.

## Core work needed before or with the desktop

1. Add XDG defaults and explicit flags for data, state, database, secure, media, socket, and status paths.
2. Add a desktop-friendly core mode that starts HTTP and the control socket with those defaults.
3. Add automatic sync support: periodic sync, trigger after local note changes, or use the existing sync engine scheduler. Keep manual sync available.
4. Add a logs endpoint or log file path so the desktop logs screen can show real core logs.
5. Add a backup folder setting or explicit backup output path so desktop backup and restore are predictable.
6. Keep core API errors in a stable shape: `{"error": "..."}` with clear HTTP status codes.
7. Add API tests for every desktop flow that needs new core behavior.

## Desktop crate layout

Modules inside `desktop/src/`:

- `main` — GPUI application startup, window setup, the single-instance lock, and the focus listener.
- `app` — the root `TipotApp`: all views, forms, actions, and the layout. The layout switches to a compact mode below 1120 px.
- `core_client` — health check, sync snapshot, and the base URL.
- `core_process` — XDG paths, child process start and stop.
- `http` — shared JSON request helpers and query encoding.
- `notes` — categories, groups, items, media, search, and collections.
- `account` — auth and key endpoints.
- `settings` — preferences, backup, and sync.
- `text_input` — reusable GPUI text input entity with focus and IME support.
- `theme` — light, dark, and AMOLED colors, with a global mode switch.

Use a small local design system instead of a large UI dependency. Use system fonts and simple text glyphs or short labels. Pin dependencies in `Cargo.toml`.

## UI mapping

| KMP desktop area | GPUI view | Core endpoints |
| --- | --- | --- |
| Startup and core connection | startup screen | `GET /health` |
| Sign in, sign up, verify, resend, reset | onboarding | `/v1/auth/*` |
| Device registration | onboarding | `POST /v1/account/register` |
| Choose key type, show access key, create password | onboarding | `POST /v1/account/keys/*` |
| Unlock with password or access key | unlock screen | `POST /v1/account/unlock/*` |
| Home categories, DND, groups | sidebar | `GET /v1/notes/categories`, `GET /v1/notes/groups`, `GET /v1/notes/dnd-category` |
| Group items and date sections | note list | `GET /v1/notes/items` |
| Add text and task | draft bar | `POST /v1/notes/items` |
| Edit, star, pin, complete, archive, delete | item row and editor | item endpoints |
| Search, recent, starred | top tabs | search, recent, starred endpoints |
| Trash tabs and bulk actions | trash view | trash, restore, delete endpoints |
| Category and group editors | dialogs | category and group endpoints |
| Reorder | up and down controls first | `POST /v1/notes/reorder` |
| Settings | settings view | preferences endpoints |
| Backup and restore | settings view | backup endpoints and file picker |
| Account and devices | account view | account endpoints |
| Logs | logs dialog | new core logs endpoint or file |
| Rich media and location/contact | later phase | media endpoint and open helpers |

## Phases

### Phase 0: foundation

- Create the Rust crate and build files.
- Pin GPUI and HTTP dependencies.
- Open a GPUI window with a basic layout.
- Add the reusable text input.
- Add a health check and startup screen.
- Add core process discovery and start behavior.
- Check with `cargo check`, `cargo test`, and a local window run.

Acceptance: the app opens, finds or starts the core, shows core status, and exits cleanly.

### Phase 1: onboarding and unlock

- Sign in, sign up, email verification, resend, forgot password, and reset password.
- Register device.
- Choose access key or password key.
- Show and copy access key.
- Unlock with password or access key.
- Sign out and return to sign in.

Acceptance: a new user can finish onboarding against a test Supabase project, and a returning user can unlock.

### Phase 2: notes core

- Category and group sidebar, including DND.
- Group item list with date sections.
- Add text and task items.
- Complete and uncomplete tasks.
- Edit, star, pin, delete, archive, and restore items.
- Selection bar with reply, copy, task type, edit, star, pin, and trash.
- Search, recent, starred, and trash tabs.
- Trash multi-select restore and delete.

Acceptance: common daily note and task work is done from the desktop app without the KMP app.

### Phase 3: editors and organization

- Category editor: title, color, archive, delete.
- Group editor: title, color, category, date-time switch, note border switch, archive, delete.
- Move item to another group.
- Reorder categories and groups with buttons first. Drag reorder comes later.
- Go to date.
- Auto open group setting behavior.

Acceptance: users can organize notes the same way as in the KMP app.

### Phase 4: settings, account, backup, logs

- Theme system, light, dark, AMOLED.
- Font scale, time format, language preference.
- Plan, storage usage, devices, disable device.
- Access key view and copy, change key password.
- Backup create and show path.
- Restore from a chosen backup file.
- Logs view with search and simple tag filters.
- Refresh and periodic sync status.

Acceptance: account and settings match the Android and KMP coverage, except known gaps listed below.

### Phase 5: rich notes

- Image and document attach from file picker.
- Image viewer with zoom.
- Open documents, audio, and video with desktop helpers.
- Audio recording from microphone.
- Location item with open map.
- Contact item with manual fields.
- Reply with preview.
- Media download on demand.

Acceptance: rich note types work at the same level as the native Android port.

### Phase 6: desktop integration and packaging

- Single-instance check and focus of an existing window.
- Desktop entry and app icon.
- Optional autostart service docs.
- Optional integration with the Omarchy socket and status file.
- Release build notes and runtime checks on Wayland and X11.

Acceptance: the app installs and runs as a normal Linux desktop app, and the Omarchy plugin still works with the same core.

## State and data flow

- Keep a single root `DesktopApp` entity with child state for onboarding, home, dialogs, settings, and account.
- Run HTTP calls on the background executor.
- Update the entity on the foreground executor, then call `cx.notify`.
- After a note change, reload the current group or active tab.
- Poll core status on a timer while the window is open.
- Keep draft text and selection state in the app model, not in render-only locals.
- Use clear loading, empty, and error states for every core call.
- Do not block the UI thread with file dialogs, backup, or media work.

## Theme and visual direction

- Reuse the KMP color roles: background, surface, primary, on-surface, outline, error, urgent.
- Respect system dark mode when theme is not set.
- Support AMOLED black by making background true black.
- Scale text with the saved font scale.
- Keep controls compact like the Android and KMP apps.
- Use plain text for user content.
- Use simple labels or monochrome glyphs first. Do not depend on a large icon font at startup.

## Testing and verification

- Unit tests for the HTTP client with a local mock server.
- Unit tests for state transitions in onboarding and note edits.
- Core API tests for new desktop-only endpoints or changes.
- `cargo fmt --check`, `cargo clippy`, `cargo check`, and `cargo test`.
- Manual smoke test with a temporary Go core database.
- Manual test of onboarding with a test Supabase project.
- Manual test of backup create and restore against a temporary database.
- Manual check of the Omarchy plugin with the same core socket and status file.
- Visual check of the desktop window in light, dark, and AMOLED modes.

Automated tests must not depend on a real Supabase account.

## Risks and open questions

- GPUI is pre-1.0. Pin versions and budget for API changes.
- A custom text input is required. It is the highest-risk UI component because of focus, IME, selection, and clipboard behavior.
- Linux runtime needs a working GPU stack. Test on the actual Omarchy Wayland session and on X11.
- File pickers and audio recording depend on external tools or portal support.
- Desktop secret storage is weaker than `secret-tool` because the Go core uses local files. A later core change can add platform secure storage.
- Background sync is not active by default in the HTTP server. The core needs a timer or desktop needs a regular trigger.
- The core currently has one status model. Decide whether desktop and plugin share the same running `tipot-core socket` process. Shared process is the recommended default.
- Language selection can save the preference, but translations are not yet implemented in the native Android port either. Desktop should keep English first and match that gap.
- Logs need core support because native clients cannot read JVM log files.
- Media thumbnails are not generated on upload. Image preview may need the full file or a later thumbnail step.

## Next steps

1. Check the default 1180x760 window and an X11 session.
2. Run the release build and install it from the desktop entry.
3. Add automatic sync, a backup output path, and a logs view, which need core work first.
4. Add inline media preview, file picking, and audio recording for rich notes.
