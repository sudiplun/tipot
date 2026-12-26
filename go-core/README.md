# tipot-core

Go core for the Tipot migration. It owns the parts that talk to Supabase: crypto, auth, account keys, devices, sync, media, and the local SQLite queue. Android and the Rust GPUI desktop app call it through the local HTTP API.

## Packages

| Package | Responsibility |
| --- | --- |
| `crypto` | Argon2id, XSalsa20-Poly1305 secretbox, XChaCha20-Poly1305 secretstream, BIP39, SHA-256, change envelopes |
| `wire` | Item and change enums, sync state machine, change enqueuer, encrypted row format |
| `store` | SQLite schema, change queue, preferences, settings, server row upsert, file and thumbnail stores |
| `supabase` | PostgREST, Storage, and Edge Function HTTP client |
| `auth` | Supabase Auth, device registration, keys, password rules, onboarding, plan status |
| `sync` | Map push/fetch, file and thumbnail services, sync engine, realtime listener |
| `server` | Local JSON API used by the clients |
| `cmd/tipot-core` | HTTP daemon, CLI client, and Unix control socket entry point |
| `mobile` | gomobile entry point that starts the HTTP API inside the Android app |

## Run

```bash
cd go-core
go test ./...
go run ./cmd/tipot-core serve -addr 127.0.0.1:8787 -db tipot.db
go run ./cmd/tipot-core socket -db tipot.db
```

`SUPABASE_URL` and `SUPABASE_KEY` come from the environment the nearest `.env` file, or `$XDG_CONFIG_HOME/tipot/.env` (fallback `~/.config/tipot/.env`), in that order. Without them the core works offline and reports that sync is not set up. The daemon listens on loopback only by default.

## API

All endpoints return JSON.

| Method and path | Purpose |
| --- | --- |
| `GET /health` | Liveness check |
| `POST /v1/auth/signin`, `signup`, `verify`, `resend`, `reset`, `password`, `signout` | Supabase Auth flows |
| `GET /v1/account/step` | Onboarding step (`signed_out`, `register_device`, `choose_key_type`, `unlock_password`, `unlock_access_key`, `ready`) |
| `POST /v1/account/register` | Register this device |
| `POST /v1/account/keys/access`, `keys/password`, `keys/password/change` | Create or change the master key wrapper |
| `POST /v1/account/unlock/password`, `unlock/access-key` | Unlock the master key |
| `GET /v1/account/plan`, `devices`, `access-key` | Account status |
| `POST /v1/account/devices/{id}/disable` | Disable a device |
| `POST /v1/sync/trigger`, `GET /v1/sync/status` | Run one push/fetch/media cycle and read its status |
| `GET`, `PUT`, `DELETE /v1/preferences/{key}` | Local preferences |
| `GET /v1/changes/count` | Pending change count |
| `POST /v1/media/download` | On-demand media download |
| `GET`, `POST /v1/notes/categories`, `PUT`, `DELETE /v1/notes/categories/{id}`, `POST .../archive`, `.../restore`, `.../trash`, `.../untrash` | Local categories with change queue |
| `GET`, `POST /v1/notes/groups`, `PUT`, `DELETE /v1/notes/groups/{id}`, `POST .../archive`, `.../restore`, `.../trash`, `.../untrash` | Local groups with change queue |
| `GET`, `POST /v1/notes/items`, `PUT`, `DELETE /v1/notes/items/{id}`, `POST .../star`, `.../pin`, `.../complete`, `.../archive`, `.../restore`, `.../trash`, `.../untrash` | Local notes and tasks with change queue |
| `GET /v1/notes/search?q=`, `starred`, `archive`, `trash`, `recent` | Search, starred notes, recent notes, archived items, and trashed items |
| `POST /v1/notes/items/{id}/type`, `.../move` | Change item type and move an item to another group |
| `POST /v1/notes/reorder` | Save category or group order |
| `GET /v1/notes/dnd-category` | Get the DND category id |
| `POST /v1/notes/media` | Upload a file, create a media item, and queue file sync |
| `POST /v1/backup/create`, `restore` | Create a KMP-compatible backup zip and restore it |

## Compatibility

The Go crypto and wire code is tested against compatibility fixtures:

- `crypto/testdata/crypto_fixtures.json`
- `wire/testdata/change_fixture.json`

The SQLite schema matches the legacy app schema.

## CLI and desktop control socket

`cmd/tipot-core` also works as a CLI client for a running core.

```bash
go run ./cmd/tipot-core serve -addr 127.0.0.1:8787 -db tipot.db

go run ./cmd/tipot-core status -addr 127.0.0.1:8787
go run ./cmd/tipot-core sync -addr 127.0.0.1:8787
go run ./cmd/tipot-core groups -addr 127.0.0.1:8787
go run ./cmd/tipot-core list -addr 127.0.0.1:8787
go run ./cmd/tipot-core create -addr 127.0.0.1:8787 -type task "Buy milk"
go run ./cmd/tipot-core update -addr 127.0.0.1:8787 <id> "Buy bread"
go run ./cmd/tipot-core complete -addr 127.0.0.1:8787 <id>
go run ./cmd/tipot-core delete -addr 127.0.0.1:8787 <id>
```

All commands print JSON. `socket` starts the HTTP API and a Unix control socket at `$XDG_RUNTIME_DIR/tipot/tipot.sock` (fallback `$XDG_STATE_HOME/tipot/tipot.sock`, then `~/.local/state/tipot/tipot.sock`). It also writes `$XDG_STATE_HOME/tipot/sync-status.json`. The socket uses the same JSON-line protocol as the Omarchy plugin in `omarchy-plugin/lun.tipot`: `status`, `sync`, `list`, `categories`, `groups`, `create_group`, `create`, `update`, `trash`, `untrash`, `delete`, `complete`, `quit`.

`-db` defaults to `$XDG_DATA_HOME/tipot/tipot.db` (fallback `~/.local/share/tipot/tipot.db`), and the command creates the data folder before it opens the database. A new XDG tree works without extra setup.

```bash
go run ./cmd/tipot-core socket
go run ./cmd/tipot-core socket -db tipot.db
```

## Android

`scripts/build_go_core_android.sh` builds `androidApp/libs/tipotcore.aar` with gomobile. The AAR must be rebuilt after Go core changes. The Android app starts the core on `127.0.0.1:8787` and calls the HTTP API.

## Android and desktop clients

- Native Android in `androidApp/` embeds the core through `androidApp/libs/tipotcore.aar` and calls the HTTP API.
- The Omarchy plugin in `omarchy-plugin/lun.tipot` calls the Unix control socket and reads `sync-status.json`.
- The Rust GPUI desktop app in `desktop/` calls the HTTP API and can share the same running core process as the plugin. See `docs/RUST_GPUI_PLAN.md` and `desktop/README.md`.

## Known gaps

- FTS search (`FtsManager`); the Go search uses `LIKE` on local rows.
- UI translations, the logs screen, and launch-time app lock on Android. See `docs/ANDROID_UI_MAP.md`.
- Automatic background sync and realtime updates in the HTTP server; sync runs on manual trigger or socket `sync` for now.
- Backup create writes into the media parent folder; there is no backup output path setting.
- Platform secure storage for Android Keystore and desktop secret storage; the core uses `0600` files.
- Image thumbnails on upload, audio waveform bars, drag reorder, and media probes.
