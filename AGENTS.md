# AGENTS.md

## Build and verify

- JDK 21 (`JAVA_HOME=/usr/lib/jvm/java-21`); use the Gradle wrapper only.
- Verify locally with `cd go-core && go test ./... && go vet ./...` and `./gradlew spotlessCheck`. Do not run `./gradlew :androidApp:assembleDebug` on this laptop. Push and check CI on the PR instead; fix errors here.
- One focused check after a change is enough. Report skipped or failed checks as such.
- `.env`, `local.properties` and keystores stay untracked; never commit secrets.

## Code rules

- No comments anywhere, in any language: no `//`, `/* */`, `--`, `#`, `<!-- -->`, KDoc, docstrings, section banners, TODOs or commented-out code.
- Name things so the code explains itself; if a comment feels necessary, rename or restructure instead.
- Keep edits minimal and in the project's existing style; no drive-by refactors or new dependencies.
- Schema changes go in `supabase/migrations_selfhost/` as a new idempotent file, applied in numeric order.
- Edge functions live in `supabase/functions/`; only `push_changes`, `fetch_changes`, `register_device` and `remove_device` are used by the app.
- Keep legacy column names (`b2_size`, `b2_limit`, `b2_id`) unless a migration renames them with the code.

## AI pact

1. Change only what the request asks and touch nothing else.
2. Read the relevant files before writing; never invent APIs, paths or results.
3. Never add comments, docstrings or commented-out code.
4. Keep every edit reversible; run no destructive commands without being asked.
5. Verify with a real command, and report failures and gaps as failures and gaps.
6. Ask only when a wrong guess would waste real work; otherwise choose and say what you chose.
7. Leave code, migrations and docs consistent with each other.
