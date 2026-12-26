# Tipot desktop

Rust GPUI desktop frontend for the Go core. It has notes, tasks, files, search, settings, account onboarding, and a single-instance lock.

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

- From 1000 px: sidebar, group list, and notes.
- From 640 to 1000 px: the sidebar becomes a rail of icons.
- Below 640 px: one pane at a time, with a back button.

## Views

The sidebar opens Search, Recent, Starred, Archive, and Trash, then the categories. Groups without a category are under No category. The last row shows the account and the sync state, and opens the account. The gear opens the settings.

### Notes

- Notes run from oldest to newest, with the composer below. Enter adds the note and Shift+Enter starts a new line. Each group keeps its own draft.
- The checkbox in the composer switches between notes and tasks. The plus button attaches files. Files can also be dropped or pasted. Files can be up to 50 MB.
- Click selects a note, Ctrl+click selects several, and double click edits. The header shows the actions for the selection. Right click opens a menu.
- Click a link to open it, a quote to go to the original note, an image or file to open it. A file that is not on this device is downloaded.
- Drag notes to a group, groups to a category, and groups or categories to change the order.
- The calendar button goes to a day.
- Click the group title to change its name, color, category, and how its notes look.
- Archive and trash can be undone from the message that appears. Delete forever is only in the trash and asks first.

### Settings

- The theme follows the system light or dark setting until you choose one in Settings.
- Theme, text size, and clock are stored in the core as `desktop_theme`, `desktop_font_percent`, and `time_format`.
- Back up writes a zip under the core data folder. Restore replaces all notes on this device with a backup file.
- The settings list all keyboard shortcuts.

### Account

The view follows the core step: signed out, register device, choose key type, unlock with access key or password, and ready. A new access key stays on screen until you confirm that you saved it. When ready, it shows the plan, storage, devices, and key. Sign out removes all notes from this device, so it asks first.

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

`./dev desktop package` runs the same script on the remote build machine and downloads the packages to `build/remote-artifacts/<run-id>/packages/`.

- `tipot-desktop_0.2.0_amd64.deb` for Debian and Ubuntu: `sudo apt install ./tipot-desktop_0.2.0_amd64.deb`
- `tipot-desktop-0.2.0-1.x86_64.rpm` for Fedora and openSUSE: `sudo dnf install ./tipot-desktop-0.2.0-1.x86_64.rpm`
- `tipot-desktop-0.2.0-1-x86_64.pkg.tar.zst` for Arch and Omarchy: `sudo pacman -U tipot-desktop-0.2.0-1-x86_64.pkg.tar.zst`

The version comes from `Cargo.toml`. Each package installs `tipot-desktop`, `tipot-core`, and `tipot-service` in `/usr/bin`, the systemd user unit `tipot.service` in `/usr/lib/systemd/user`, the desktop entry, and the icon. The packages need `nfpm` on `PATH`: `go install github.com/goreleaser/nfpm/v2/cmd/nfpm@latest`.

Use `tipot-service start|stop|restart|status|enable|disable|logs` to manage the `tipot.service` user unit.

The packages contain no server settings. To sign in and sync, put `SUPABASE_URL` and `SUPABASE_KEY` in `~/.config/tipot/.env`, then restart Tipot. Without them the app works offline.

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
