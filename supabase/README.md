# Supabase backend

Tipot syncs end-to-end encrypted notes through a plain Supabase project:
Postgres for encrypted rows, Storage for encrypted media and thumbnails, and
Realtime for cross-device notifications. There are no proprietary services and
no B2/RevenueCat/FCM dependencies.

The Kotlin client talks to this backend in only two ways:

- **Edge Functions** — `push_changes`, `fetch_changes`, `register_device`,
  `remove_device` (called from `shared/sync` and `shared/auth`).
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

## Apply the schema

Pick one target: a hosted project (dashboard SQL editor / `psql`) or a local
stack (`supabase start`).

With `psql` against the project's database URL:

```bash
for f in supabase/migrations_selfhost/000*.sql; do
  psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f "$f"
done
```

Or open each file in the dashboard SQL editor in numeric order. The
`storage.objects` guard in 0002 (and 0005) requires the Storage service to have
started; re-run that file if it raises `storage.objects not found`.

0007 enables `pg_cron` when the platform allows it and schedules the
`sync_events` retention job; without the extension the migration still applies
and pruning is skipped.

For the local stack the database URL is
`postgresql://postgres:postgres@127.0.0.1:54322/postgres`. Seed is disabled in
`config.toml` because the schema comes from these files, not `db reset`.

## Deploy the functions

```bash
supabase link --project-ref <your-project-ref>
supabase functions deploy push_changes fetch_changes register_device remove_device
```

`SUPABASE_URL`, `SUPABASE_ANON_KEY` and `SUPABASE_SERVICE_ROLE_KEY` are injected
by the platform, so no extra secrets are needed. The service role is used for
row writes, the device heartbeat, and `sync_events` inserts — never in the
client.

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

## Wiring the app

Set `SUPABASE_URL` and `SUPABASE_KEY` (anon key) in the environment or in
`.env` at the repository root; see [BUILD.md](../BUILD.md). With empty values
the app runs offline-only.
