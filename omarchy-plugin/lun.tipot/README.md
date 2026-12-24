# lun.tipot

Omarchy bar widget for Tipot sync status and quick notes.

It reads `$XDG_STATE_HOME/tipot/sync-status.json` and sends JSON lines to `$XDG_RUNTIME_DIR/tipot/tipot.sock` with `socat` (fallback `$XDG_STATE_HOME/tipot/tipot.sock`).

## Run the core

```bash
cd go-core && go build -o tipot-core ./cmd/tipot-core
./tipot-core socket
```

The socket server also serves the HTTP API on `127.0.0.1:8787` and writes the status file. The core puts the socket in the runtime folder and the status file in the state folder, the same folders as the plugin. Without flags, the core uses `$XDG_DATA_HOME/tipot/tipot.db` and creates the data folder.

You do not need to start the core yourself: the Tipot desktop app starts it on first launch and uses the same socket and status file. Run one core per user.

## Install and check

```bash
cp -r omarchy-plugin/lun.tipot ~/.config/omarchy/plugins/
omarchy plugin validate ~/.config/omarchy/plugins/lun.tipot
omarchy agent look plugin ~/.config/omarchy/plugins/lun.tipot
omarchy bar put lun.tipot --section right
```

The widget needs `socat`. Left click opens the popup, right click syncs, and middle click starts `tipot-desktop`.

## Protocol

The widget sends one JSON line to the socket and reads one JSON line back:

- `{"cmd":"list"}` returns `items` and the default group title.
- `{"cmd":"create","text":"...","type":"text"|"task"}` adds a note to the most recently used group.
- `{"cmd":"update","id":"...","text":"..."}` changes the text.
- `{"cmd":"complete","id":"...","completed":true}` sets the task state.
- `{"cmd":"delete","id":"..."}` deletes the note.
- `{"cmd":"sync"}` triggers a sync and returns `sync_failed` while signed out.

A reply has `ok: true` with data, or `ok: false` and an `error` code. The widget maps each code to `i18n/en.json`.

When `socat` cannot connect, the widget treats the core as not running, even if the status file is stale.
