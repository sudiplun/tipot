# Tipot server

Needs a Supabase project, `psql`, and the Supabase CLI. Run from the repository root:

```bash
for f in supabase/migrations_selfhost/0*.sql; do
  psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f "$f"
done

supabase link --project-ref <project-ref>
supabase functions deploy push_changes fetch_changes register_device remove_device
```

If a file fails with `storage.objects not found`, wait until Storage has started and run the loop again. This is safe to repeat.

Then give the apps the project URL and publishable key:

- Desktop: `~/.config/tipot/.env`, see [desktop/README.md](../desktop/README.md#turn-on-sync).
- Android: `.env` in the repository root, then rebuild the APK, see [BUILD.md](../BUILD.md).

## Google sign-in

1. In Google Cloud, create a **Web application** client. Add `https://<project-ref>.supabase.co/auth/v1/callback` to its authorized redirect URIs. Android also needs an Android client, see [BUILD.md](../BUILD.md#server-settings).
2. In Supabase, open Authentication, Providers, Google. Turn it on and enter the Web client's ID and secret. Desktop needs the secret.
3. In Supabase, open Authentication, URL Configuration. Add `http://127.0.0.1:*/**` to the redirect URLs, so the browser can return to Tipot on the desktop.

Reference: [docs/SUPABASE.md](../docs/SUPABASE.md)
