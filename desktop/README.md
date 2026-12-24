# Tipot desktop

Rust GPUI desktop frontend for the Go core. It has notes, collections, settings, account onboarding, and a single-instance lock.

The app uses the Go core over `http://127.0.0.1:8787`. If `/health` fails, it starts `tipot-core socket` with XDG paths and creates the desktop lock in the runtime folder.

## Run

```bash
cd go-core && go build -o tipot-core ./cmd/tipot-core
cd ../desktop && TIPOT_CORE_BIN=$PWD/../go-core/tipot-core cargo run
```

The first window takes about 10 seconds in a debug build. The window class is `tipot-desktop`.

Environment:

- `TIPOT_CORE_BIN`: path to the `tipot-core` binary. Default `tipot-core` on `PATH`.
- `TIPOT_CORE_URL`: core base URL. Default `http://127.0.0.1:8787`.

## Window backends

`gpui_platform` needs the `wayland` and `x11` features in `Cargo.toml`. Without them the app runs headless, opens no window, and prints only the core log. If no window appears, check that line first.

## Layout

- The rail is 150 px wide.
- Below 1120 px of window width the app uses the compact layout: a 200 px sidebar and a 250 px editor. Above it the sidebar is 250 px and the editor is 320 px.
- Button rows and the note draft row wrap to a new line when the space is short. The note list keeps at least 230 px.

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
- Select a note to open it in the editor. The editor has Save, Done, Star, Pin, Archive, Trash, and Move to group.
- Filter date shows only notes whose date matches `YYYY-MM-DD`. Clear removes the filter.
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

Install the core beside it, because the app starts `tipot-core` from `PATH`:

```bash
cd go-core && go build -o ~/.local/bin/tipot-core ./cmd/tipot-core
```

## Packages

`packaging/build-packages.sh` builds the core and the app, then writes three packages to `build/packages/`:

```bash
bash desktop/packaging/build-packages.sh
```

- `tipot-desktop_0.1.0_amd64.deb` for Debian and Ubuntu: `sudo apt install ./tipot-desktop_0.1.0_amd64.deb`
- `tipot-desktop-0.1.0-1.x86_64.rpm` for Fedora and openSUSE: `sudo dnf install ./tipot-desktop-0.1.0-1.x86_64.rpm`
- `tipot-desktop-0.1.0-1-x86_64.pkg.tar.zst` for Arch and Omarchy: `sudo pacman -U tipot-desktop-0.1.0-1-x86_64.pkg.tar.zst`

The version comes from `Cargo.toml`. Each package installs `tipot-desktop`, `tipot-core`, and `tipot-service` in `/usr/bin`, the systemd user unit `tipot.service` in `/usr/lib/systemd/user`, the desktop entry, and the icon. The packages need `nfpm` on `PATH`: `go install github.com/goreleaser/nfpm/v2/cmd/nfpm@latest`.

Use `tipot-service start|stop|restart|status|enable|disable|logs` to manage the `tipot.service` user unit.

The packages do not include the Omarchy bar plugin. Install it with the steps in `omarchy-plugin/lun.tipot/README.md`.

## Check

```bash
cargo fmt --check
cargo clippy -- -D warnings
cargo test
```

## Paths

The app creates the data, state, and runtime folders before it starts the core. `tipot-core socket` also creates the database folder at startup, so a fresh XDG tree works.

- Data: `$XDG_DATA_HOME/tipot` or `~/.local/share/tipot`
- State: `$XDG_STATE_HOME/tipot` or `~/.local/state/tipot`
- Socket: `$XDG_RUNTIME_DIR/tipot/tipot.sock` (fallback to the state folder)
- Database: `$XDG_DATA_HOME/tipot/tipot.db`
