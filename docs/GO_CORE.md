# Tipot core

The Go core owns crypto, auth, account keys, devices, sync, notes, media, backup, and the local SQLite database. Android and the desktop app call it through the local HTTP API. The Omarchy plugin uses its Unix socket.

## Packages

| Package | Responsibility |
| --- | --- |
| `crypto` | Argon2id, XSalsa20-Poly1305 secretbox, XChaCha20-Poly1305 secretstream, BIP39, SHA-256, change envelopes |
| `wire` | Item and change enums, sync state machine, change enqueuer, encrypted row format |
| `store` | SQLite schema, change queue, preferences, settings, server row upsert, file and thumbnail stores |
| `supabase` | PostgREST, Storage, and Edge Function HTTP client |
| `notes` | Categories, groups, notes, search, order, backup, and the change queue |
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

`SUPABASE_URL` and `SUPABASE_KEY` come from the environment, the nearest `.env` file, or `$XDG_CONFIG_HOME/tipot/.env` (fallback `~/.config/tipot/.env`), in that order. Without them the core works offline and reports that sync is not set up. The daemon listens on loopback only by default.

## API

All endpoints return JSON.

| Method and path | Purpose |
| --- | --- |
| `GET /health` | Liveness check, and `configured` when server settings exist |
| `POST /v1/auth/signin`, `signup`, `verify`, `resend`, `reset`, `password`, `google`, `signout` | Supabase Auth flows |
| `POST /v1/auth/google/start`, `GET .../status`, `POST .../cancel`, `GET .../callback/{id}` | Google sign-in through the browser for desktop: get the address to open, read the result, stop waiting, and the page Google returns to |
| `POST /v1/auth/signout` with `{"keepNotes": true}` | Sign out but keep notes, unsynced changes and the app lock. `GET /v1/account/email` then returns `keptEmail`. Signing in to another account removes the kept notes. Notes deleted forever while signed out come back with the next sync |
| `GET /v1/account/step` | Onboarding step (`signed_out`, `register_device`, `choose_key_type`, `unlock_password`, `unlock_access_key`, `ready`) |
| `POST /v1/account/register` | Register this device |
| `POST /v1/account/keys/access`, `keys/password`, `keys/password/change` | Create or change the master key wrapper |
| `POST /v1/account/unlock/password`, `unlock/access-key` | Unlock the master key |
| `GET /v1/account/plan`, `devices`, `access-key`, `email` | Account status |
| `POST /v1/account/devices/{id}/disable` | Disable a device |
| `POST /v1/sync/trigger`, `GET /v1/sync/status` | Run one push/fetch/media cycle and read its status |
| `GET /v1/preferences`, `GET`, `PUT`, `DELETE /v1/preferences/{key}` | Local preferences |
| `GET`, `PUT /v1/lock`, `POST /v1/lock/check`, `remove` | PIN app lock on desktop and Android: state, set a PIN, check it, and turn it off |
| `GET /v1/changes/count` | Pending change count |
| `POST /v1/media/download` | On-demand media download |
| `GET`, `POST /v1/notes/categories`, `PUT`, `DELETE /v1/notes/categories/{id}`, `POST .../archive`, `.../restore`, `.../trash`, `.../untrash` | Local categories with change queue |
| `GET`, `POST /v1/notes/groups`, `PUT`, `DELETE /v1/notes/groups/{id}`, `POST .../archive`, `.../restore`, `.../trash`, `.../untrash` | Local groups with change queue |
| `GET`, `POST /v1/notes/items`, `PUT`, `DELETE /v1/notes/items/{id}`, `POST .../star`, `.../pin`, `.../complete`, `.../archive`, `.../restore`, `.../trash`, `.../untrash` | Local notes and tasks with change queue |
| `GET /v1/notes/search?q=`, `starred`, `archive`, `trash`, `recent` | Search, starred notes, recent notes, archived items, and trashed items |
| `POST /v1/notes/items/{id}/type`, `.../move` | Change item type and move an item to another group |
| `POST /v1/notes/reorder` | Save category or group order |
| `GET /v1/notes/dnd-category` | Get the category id for groups without a category |
| `GET /v1/notes/previews` | Latest note of each group |
| `POST /v1/notes/media` | Upload a file, create a media item, and queue file sync |
| `POST /v1/backup/create`, `restore` | Create a backup zip and restore it |

## Compatibility

The Go crypto and wire code is tested against compatibility fixtures:

- `crypto/testdata/crypto_fixtures.json`
- `wire/testdata/change_fixture.json`

Backups and the SQLite schema stay compatible with the first Kotlin version of Tipot.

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

All commands print JSON. `socket` starts the HTTP API and a Unix control socket at `$XDG_RUNTIME_DIR/tipot/tipot.sock` (fallback `$XDG_STATE_HOME/tipot/tipot.sock`, then `~/.local/state/tipot/tipot.sock`). It also writes `$XDG_STATE_HOME/tipot/sync-status.json`. The socket uses one JSON line per request and reply, see [OMARCHY_PLUGIN.md](OMARCHY_PLUGIN.md): `status`, `sync`, `list`, `categories`, `groups`, `create_group`, `create`, `update`, `trash`, `untrash`, `delete`, `complete`, `quit`.

`-db` defaults to `$XDG_DATA_HOME/tipot/tipot.db` (fallback `~/.local/share/tipot/tipot.db`), and the command creates the data folder before it opens the database. A new XDG tree works without extra setup.

## Automatic sync

`tipot-core serve` and `tipot-core socket` sync on their own while the user is signed in and the key is unlocked:

- at start and after sign-in,
- 2 seconds after the last change, at most once every 8 seconds,
- every minute, or every `sync_interval_seconds` (a preference from 10 to 86400),
- at most a minute after a failure.

The embedded Android core does not, because the Android app starts its own syncs. It follows the same preference while it is open. The preference is per device and does not sync.

## Android

`scripts/build_go_core_android.sh` builds `androidApp/libs/tipotcore.aar` with gomobile. The AAR must be rebuilt after Go core changes. The Android app starts the core on `127.0.0.1:8787` and calls the HTTP API.

## Known gaps

- The realtime listener in `sync` is not connected to the server yet, so changes from other devices arrive with the next interval, by default within a minute.
- Search uses `LIKE`, not a full-text index.
- Secrets are `0600` files, not Android Keystore or a desktop keyring.
- Backups are written next to the media folder. There is no setting for another folder.
- There is no log screen. Android saves the language setting, but the text is English only.
