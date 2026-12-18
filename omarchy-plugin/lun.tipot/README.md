# lun.tipot

Omarchy bar widget for Tipot sync status and quick notes.

It reads `$XDG_STATE_HOME/tipot/sync-status.json` and sends JSON lines to `$XDG_STATE_HOME/tipot/tipot.sock` with `socat`.

## Run the core

```bash
cd go-core
go run ./cmd/tipot-core socket -db tipot.db
```

The socket server also serves the HTTP API on `127.0.0.1:8787` and writes the status file. The core uses the same state folder as the plugin.

## Install and check

```bash
cp -r omarchy-plugin/lun.tipot ~/.config/omarchy/plugins/
omarchy plugin validate ~/.config/omarchy/plugins/lun.tipot
omarchy agent look plugin ~/.config/omarchy/plugins/lun.tipot
omarchy bar put lun.tipot --section right
```

The widget needs `socat`. Right click syncs, middle click runs `tipot`, and left click opens the popup.
