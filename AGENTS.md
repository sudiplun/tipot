# AGENTS.md

- Run every build and test on the remote machine (`aws`), through `./dev` or over SSH; see [docs/BUILD_MUTAGEN.md](docs/BUILD_MUTAGEN.md). Use [BUILD.md](BUILD.md) on the laptop only when the user asks for it.
- If the remote machine cannot be reached, stop and ask the user what to do. Do not fall back to the laptop.
- Copy `mutagen.yml.example` to ignored `mutagen.yml`, set the `beta` endpoint to a local SSH alias and remote project path, then run `./dev setup` once.
- Use `./dev android`, `./dev android release`, `./dev desktop`, `./dev tipot-core`, or `./dev all`; artifacts download under `build/remote-artifacts/`.
- Do not modify GitHub Actions workflows unless explicitly requested.
- Keep `.env`, `local.properties`, and keystores untracked and out of sync; never commit secrets.
- Add no comments, docstrings, TODOs, or commented-out code in any language.
- Follow [desktop/DESIGN.md](desktop/DESIGN.md) for every desktop UI change and update it in the same commit when a rule changes.
- Keep changes minimal and consistent with existing style; add no dependencies for routine fixes.
- Put idempotent schema changes in `supabase/migrations_selfhost/` with a new numeric migration id.
- Edge functions live in `supabase/functions/`; app functions are `push_changes`, `fetch_changes`, `register_device`, and `remove_device`.
- Preserve legacy columns `b2_size`, `b2_limit`, and `b2_id` unless a migration renames them with the code.
- Verify relevant changes with a real command and report failures or skipped checks clearly.
