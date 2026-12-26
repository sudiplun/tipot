# Supabase backend

Tipot syncs end-to-end encrypted notes through a plain Supabase project:
Postgres for encrypted rows, Storage for encrypted media and thumbnails, and
Realtime for cross-device notifications. No other services are needed.

The Go core talks to this backend in only two ways:

- **Edge Functions** — `push_changes`, `fetch_changes`, `register_device`,
  `remove_device` (called from `go-core/sync` and `go-core/auth`).
- **PostgREST / Storage with the anon key** — `files`, `thmbs`, `keys`,
  `devices`, `plans`, `storage` rows and the `media` / `thmbs` buckets. RLS is
  what keeps users apart.

## Layout

```
supabase/
  config.toml                  Supabase CLI config (shared project "ntsapp")
  migrations_selfhost/         Apply in order: 0001 -> 0007
  functions/
    _shared/supabase.ts        JWT check, service client, rejection mapping
    push_changes/              Upsert encrypted rows, emit a sync_event
    fetch_changes/             Pull rows changed since the client cursor
    register_device/           Register a device, enforce the plan's device limit
    remove_device/             Delete (sign-out) or disable a device
```

`migrations_selfhost/` keeps its numeric names on purpose: it is applied as
plain SQL in order, not picked up by `supabase db push` (which expects
`<timestamp>_name.sql` files). Every migration is idempotent, so re-running is
safe.

## Schema (`public`)

| Table | Purpose |
| --- | --- |
| `category`, `itemgroup`, `item` | Encrypted sync rows (`cipher_text`/`cipher_nonce` plus the wrapped row key). `server_at` is the fetch cursor; `updated_at` (epoch ms) drives last-writer-wins. |
| `files` | Media registry: wrapped file key, size, part count, upload state. Bytes live in the private `media` bucket at `<userId>/<fileName>`. |
| `thmbs` | Wrapped thumbnail keys. Bytes live in the private `thmbs` bucket at `<userId>/<rowId>`. |
| `keys` | The user's master key, wrapped by a password-derived key or an access key. |
| `devices` | Registered devices and heartbeat (`status` 1 active / 0 disabled). |
| `plans` | One plan row per user; the free default is 5 GiB / 3 devices / no expiry. `b2_limit`, `b2_size` keep their legacy names. |
| `storage` | Per-user bytes used, kept in sync with `files` by `SECURITY DEFINER` delta triggers. |
| `profiles` | Server-side profile (id + email seeded at sign-up). |
| `sync_events` | Realtime fan-out: `push_changes` inserts a row, other devices fetch. Pruned to 2 days by `pg_cron`. |

Storage buckets are private and limited to 50 MiB per upload. Ownership is
enforced by RLS on the first path segment (`auth.uid()`).

`handle_new_user` (0004, extended in 0005) seeds `storage`, `profiles` and the
free `plans` row for every new auth user. Without those rows the first sync
fails with "Failed to fetch plan" / "Failed to fetch storage".

## Sync fast path (0007)

Every function makes exactly one database call: it verifies the JWT locally via
`auth.getClaims()` and then runs a single `SECURITY DEFINER` RPC. The RPCs are
executable by `service_role` only.

| RPC | What it does |
| --- | --- |
| `account_guard` | plan lookup + storage lookup + device heartbeat, in one statement |
| `sync_push` | per-table read + upsert + `sync_events` insert |
| `sync_fetch` | three table reads, returned as one result set with a table label |
| `sync_register_device` | device lookup + active count + insert, atomically |
| `sync_remove_device` | delete on sign-out, or disable |

The guard rejects with a short code (`plan`, `storage`, `expired`, `limit`,
`device`), which `_shared/supabase.ts` maps back to the response the app already
understands. `sync_push` keeps last-writer-wins in SQL: a row is only overwritten
when the incoming `updated_at` is newer, so no read-before-write is needed.
