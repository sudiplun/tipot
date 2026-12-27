# Tipot desktop

A Rust and GPUI app for Linux, macOS, and Windows. It talks to the Go core on `http://127.0.0.1:8787`, and starts it when it is not running: `tipot-core socket` on Linux, `tipot-core serve` on macOS and Windows. [desktop/DESIGN.md](../desktop/DESIGN.md) has the design rules.

## Environment

- `TIPOT_CORE_BIN`: path to the `tipot-core` binary. Default `tipot-core` beside the app, then on `PATH`.
- `TIPOT_CORE_URL`: core base URL. Default `http://127.0.0.1:8787`.

This page uses the Linux keys. On macOS, use Cmd for Ctrl and Option for Alt.

## Layout

- From 1000 px: sidebar, group list, and notes.
- From 640 to 1000 px: the sidebar becomes a rail of icons.
- Below 640 px: one pane at a time, with a back button.

## Views

The sidebar opens Search, Recent, Starred, Archive, and Trash, then the categories. Groups without a category are under No category. The last row shows the account and the sync state, and opens the account. The gear opens the settings.

Notes sync a few seconds after a change and every minute. Settings > Sync changes the minute to any time from 10 seconds to one day. The Omarchy plugin uses the same core, so it follows this setting. Ctrl+R or the button in the settings syncs at once.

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
- Name replaces the email in the sidebar. It stays on this device, as `profile_name`.
- Press `?` outside a text field, or Ctrl+/ anywhere, for all keyboard shortcuts.

### App lock

App lock is off until you turn it on in the settings and choose a 6-digit PIN. Tipot then asks for the PIN when it opens, after 5 minutes without focus, and after Ctrl+Shift+L. After five wrong PINs, each further try has to wait 30 seconds.

The lock hides the notes in the desktop app only. It does not encrypt the database, and the Omarchy plugin still shows notes.

If you forget the PIN, sign out from the lock screen, which removes the notes from this device, and sign in again. While signed out, delete `app-lock.json` in the data folder.

### Account

`Continue with Google` opens the browser and returns to the core on `127.0.0.1`. The server needs the setup in [supabase/README.md](../supabase/README.md#google-sign-in).

The view follows the core step: signed out, register device, choose key type, unlock with access key or password, and ready. A new access key stays on screen until you confirm that you saved it. When ready, it shows the plan, storage, devices, and key. Sign out asks to keep or remove the notes on this device. Kept notes stay readable and editable, the app lock stays on, and they sync again when you sign in to the same account. Signing in to another account removes them.

## Single instance

The first start binds `$XDG_RUNTIME_DIR/tipot/desktop.lock`. A second start connects to that socket to ask the first window to focus, prints that Tipot is already running, and exits. Windows uses a local port instead, and keeps its number in `desktop.port` in the data folder.

## Paths

The app creates the data, state, and runtime folders before it starts the core. `tipot-core socket` also creates the database folder at startup, so a fresh XDG tree works.

- Data: `$XDG_DATA_HOME/tipot` or `~/.local/share/tipot`
- State: `$XDG_STATE_HOME/tipot` or `~/.local/state/tipot`
- Socket: `$XDG_RUNTIME_DIR/tipot/tipot.sock` (fallback to the state folder)
- Database: `$XDG_DATA_HOME/tipot/tipot.db`
- App lock PIN, hashed: `$XDG_DATA_HOME/tipot/app-lock.json`

On macOS, all of these are in `~/Library/Application Support/tipot`. On Windows, they are in `%LocalAppData%\tipot`.

## Packages

- Linux: `desktop/packaging/build-packages.sh`
- macOS: `desktop/packaging/build-macos.sh`, on a Mac. It makes one disk image for Apple and Intel processors.
- Windows: `desktop/packaging/build-windows.sh`, in Git Bash on Windows with Inno Setup 6.

CI builds the macOS and Windows packages for each desktop pull request and keeps them as the artifacts `Tipot-macos` and `Tipot-windows`.
