# Tipot desktop

Rust GPUI desktop frontend for the Go core. It has notes, collections, settings, account onboarding, and a single-instance lock.

The app uses the Go core over `http://127.0.0.1:8787`. If `/health` fails, it starts `tipot-core socket` with XDG paths and creates the desktop lock in the runtime folder.

## Run

```bash
cd go-core && go build -o tipot-core ./cmd/tipot-core
cd ../desktop && cargo run
```

Environment:

- `TIPOT_CORE_BIN`: path to the `tipot-core` binary. Default `tipot-core` on `PATH`.
- `TIPOT_CORE_URL`: core base URL. Default `http://127.0.0.1:8787`.

## Views

The rail on the left opens these views:

- Notes: categories and groups on the left, notes in the middle, editor on the right.
- Search: search all notes by text.
- Starred, Recent, Archive, Trash: collections of notes with restore and delete actions.
- Settings: theme, plan and storage, devices, access key, sync state, backup.
- Account: sign in, sign up, email code, device registration, key setup, unlock, sign out.

### Notes

- New adds a category, or a group in the open category. Edit changes the title, color, archive state, and delete state. Up and Down change the order.
- Add a note or a task with the buttons next to the draft input.
- Select a note to edit it, mark it done, star it, pin it, archive it, trash it, or move it to another group.
- Filter date shows only notes whose date matches `YYYY-MM-DD`.
- Attach opens a file path field with Image, Document, Audio, and Video buttons. The core stores the file and adds a note.
- Open on a media note starts `xdg-open` for the stored file.

### Settings

- Dark, Light, and AMOLED themes are stored in the core under the `desktop_theme` preference.
- The account section shows email, plan, storage, key type, devices with Disable, and the access key with Copy.
- Sync now triggers a sync. Reload reads the account data again.
- Create backup writes a zip under the core data folder. Restore reads the path in the field.

### Account

The view follows the core step: signed out, register device, choose key type, unlock with access key or password, and ready. Sign in, sign up, resend code, reset code, verify code, register device, create access key, create password key, change key password, and sign out use the core endpoints.

## Single instance

The first start binds `$XDG_RUNTIME_DIR/tipot/desktop.lock`. A second start connects to that socket to ask the first window to focus, prints that Tipot is already running, and exits.

## Install

```bash
cargo build --release
install -Dm755 target/release/tipot-desktop ~/.local/bin/tipot-desktop
install -Dm644 packaging/tipot-desktop.desktop ~/.local/share/applications/tipot-desktop.desktop
install -Dm644 packaging/tipot-icon.svg ~/.local/share/icons/hicolor/scalable/apps/tipot.svg
```

## Check

```bash
cargo fmt --check
cargo clippy -- -D warnings
cargo test
```

## Paths

- Data: `$XDG_DATA_HOME/tipot` or `~/.local/share/tipot`
- State: `$XDG_STATE_HOME/tipot` or `~/.local/state/tipot`
- Socket: `$XDG_RUNTIME_DIR/tipot/tipot.sock` (fallback to the state folder)
- Database: `$XDG_DATA_HOME/tipot/tipot.db`
