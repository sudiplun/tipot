# lun.tipot

Omarchy bar widget for Tipot sync status and quick notes.

It reads `$XDG_STATE_HOME/tipot/sync-status.json` and sends JSON lines to `$XDG_RUNTIME_DIR/tipot/tipot.sock` (fallback `$XDG_STATE_HOME/tipot/tipot.sock`).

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

Left click opens the panel, right click syncs, and middle click starts `tipot-desktop`. To open the panel with a hotkey, bind `omarchy-shell shell toggle lun.tipot`.

## Use

The panel has three columns: categories, groups, and notes. The composer has the focus when the panel opens.

| Key | Action |
| --- | --- |
| Enter | Add the note, or save the edit |
| Shift+Enter | New line |
| Ctrl+T | Switch between note and task |
| Alt+Up, Alt+Down | Previous or next group |
| Ctrl+R | Sync |
| Escape | Cancel the edit, or close the panel |

Hover a note to copy it, edit it, or move it to the trash. Undo stays visible for six seconds. The plus button selects the group for today and creates it if it does not exist. Photos and other media notes are visible only in the Tipot app.

## Protocol

Each request opens a connection, sends one JSON line, and reads one JSON line back:

- `{"cmd":"categories"}` returns `categories` with colors, and `hour24`.
- `{"cmd":"groups"}` returns `groups` that have a category, and `uncategorized` groups.
- `{"cmd":"create_group","title":"...","categoryId":"..."}` adds a group. An empty `categoryId` adds it without a category.
- `{"cmd":"list","groupId":"..."}` returns the newest 100 `items` of a group. Without `groupId` it returns the most recent items of all groups.
- `{"cmd":"create","text":"...","type":"text"|"task","groupId":"..."}` adds a note. Without `groupId` it uses the default group.
- `{"cmd":"update","id":"...","text":"..."}` changes the text.
- `{"cmd":"complete","id":"...","completed":true}` sets the task state.
- `{"cmd":"trash","id":"..."}` moves the note to the trash, and `untrash` restores it.
- `{"cmd":"delete","id":"..."}` deletes the note permanently. The widget does not use it.
- `{"cmd":"sync"}` triggers a sync and returns `sync_failed` while signed out.

A reply has `ok: true` with data, or `ok: false` and an `error` code. The widget maps each code to `i18n/en.json`. A core without `trash`, `untrash`, and `create_group` replies `unknown_command`, and the widget asks for an update.

When the socket does not answer, the widget treats the core as not running, even if the status file is stale.
