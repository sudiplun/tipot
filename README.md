# Note Safe — Kotlin Multiplatform

Greenfield rewrite of the Flutter app in Kotlin Multiplatform + Compose
Multiplatform. The Flutter project at the repository root remains the reference
implementation; this directory is built in parallel until feature parity is
reached. See [`../PLAN.md`](../PLAN.md) for the phased migration plan.

Targets: **Android + Linux Desktop first**, sharing domain, crypto, database,
sync, and Compose UI code.

## Status

| Phase | Scope | State |
| --- | --- | --- |
| 0 | Crypto cross-verification spike (Dart ⇄ Kotlin) | ✅ Verified both directions |
| 0 | Linux desktop packaging spike | ✅ `createDistributable` produces a self-contained app image |
| 1 | Gradle scaffold, models, SQLDelight, crypto, ARB resources | ✅ Builds & tests pass |
| 2 | Supabase + `SyncEngine` | ✅ Maps, thumbnails, files, Realtime, offline integration test |
| 3 | Platform services (keystore, biometrics, background sync, system integrations) | ✅ Backends + `AppServices` composition root wired into the shell |
| 4 | Rich media & maps | ⬜ Not started |
| 5 | Full Compose UI port | 🚧 Shell + localization resources |
| 6 | CI/CD & release packaging | ⬜ Not started |

## Modules

| Module | Responsibility |
| --- | --- |
| `composeApp` | Compose Multiplatform app (Android + JVM desktop), `AppServices` composition root, ARB-derived resources |
| `shared:core` | Wire enums, map codec, models, secure storage, biometric auth, background sync, system integrations |
| `shared:crypto` | Argon2id13, XSalsa20-Poly1305 secretbox, XChaCha20-Poly1305 secretstream, BIP39 |
| `shared:database` | SQLDelight schema (v17), platform drivers, runtime FTS5/FTS4 manager |
| `shared:sync` | `SyncEngine`, Supabase transports, thumbnail/file services, Realtime |
| `shared:presentation` | MVI view models consumed by the Compose layer |

## Prerequisites

- JDK 21 (the build is verified with `/usr/lib/jvm/java-21`)
- A **full JDK with `jmods/`** for desktop packaging (`jpackage`/`jlink`).
  Distro JRE images and some JDK packages omit `jmods`; use Temurin/Adoptium
  or install the matching `java-21-openjdk-jmods` package.
- Android SDK with `compileSdk = 36`, `minSdk = 24`
- Dart 3.x only for the crypto interop scripts and ARB conversion

## Build & test

```bash
cd ntsapp-kmp
JAVA_HOME=/usr/lib/jvm/java-21 ./gradlew testAll          # JVM unit tests
JAVA_HOME=/usr/lib/jvm/java-21 ./gradlew :composeApp:assembleDebug
JAVA_HOME=/usr/lib/jvm/java-21 ./gradlew :composeApp:run  # desktop app
```

## Linux desktop packaging (Phase 0 spike)

```bash
# Self-contained app image (works without fakeroot/dpkg):
JAVA_HOME=/path/to/full-jdk ./gradlew :composeApp:createDistributable
# Output: composeApp/build/compose/binaries/main/app/notesafe/

# Debian package (requires dpkg-deb + fakeroot on the build host):
JAVA_HOME=/path/to/full-jdk ./gradlew :composeApp:packageDeb
```

The generated runtime currently bundles `java.base java.datatransfer java.xml
java.prefs java.desktop java.logging jdk.crypto.ec`. Phase 6 will add any extra
modules (e.g. `java.sql`, `java.naming`) required by Supabase/Ktor and wire up
AppImage/deb release jobs.

## Crypto interop (Phase 0)

The Kotlin crypto module must be byte-compatible with the Flutter app, because
both clients read the same encrypted rows. Verification runs in both directions:

```bash
ntsapp-kmp/scripts/verify_crypto_interop.sh
```

1. `dart run tool/crypto_fixtures.dart` encrypts fixed vectors with the Flutter
   `sodium`/`bip39` packages → `shared/crypto/src/jvmTest/resources/crypto_fixtures.json`.
2. `:shared:crypto:jvmTest` decrypts them and emits Kotlin-encrypted payloads.
3. `dart run tool/verify_kotlin_crypto.dart` decrypts the Kotlin output.

Covered: Argon2id13 key derivation, secretbox, secretstream framing for partial,
exact-4096-byte and empty files, BIP39 24-word mnemonics, SHA-256, and the
encrypted `change` envelope (row key wrapped by the master key) consumed by the
sync engine.

## Sync (Phase 2, in progress)

Implemented in `shared:sync`:

- `ChangeEnqueuer` — ports `encryptAndPushChange`: builds the `change.data`
  envelope (`id`, `user_id`, `updated_at`, `device_id`, `cipher_text`,
  `cipher_nonce`, `key_cipher`, `key_nonce`) and selects the next
  `SyncChangeTask`.
- `ChangeQueue` (in `shared:database`) — typed CRUD for the local `change`
  queue, including table/type filters and the 100-row item batch limit.
- `SyncStateMachine` (in `shared:core`) — task/state transitions and media
  upload preservation, exhaustively tested.
- `MapSyncService` — ports `pushMapChanges` / `fetchMapChanges`: single batched
  push in table order, one retry for failed fetched rows, cursor-before-fetch
  semantics, and media download task enqueueing.
- `RemoteSyncApi` / `SyncPreferences` / `LocalRowStore` — seams for the Supabase
  edge functions (`push_changes`, `fetch_changes`), preferences, and
  `upcertFromServer`-style local application.

Still to land: Supabase transport for `RemoteSyncApi`, the SQLDelight
`LocalRowStore`/preferences implementations, thumbnail and file services,
Realtime `sync_events`, and the 60-second fallback loop.

## Localization

`lib/l10n/app_*.arb` is the single source of truth. Regenerate Compose resources
after string changes:

```bash
python3 ntsapp-kmp/scripts/arb_to_compose_resources.py
```

`app_en.arb` → `composeResources/values/`, other locales → `values-<lang>/`.

## Toolchain notes

- **LazySodium** (`5.2.0`): `lazysodium-java` bundles Linux/Windows/macOS
  natives for desktop; `lazysodium-android` ships JNI `.so` files per ABI.
  Both are used through a shared `jvmAndroidMain` source set.
- **SQLDelight** cannot model FTS virtual tables, so `FtsManager` creates the
  FTS5/FTS4 tables and triggers with raw SQL at runtime.
- **Ktor 3.2.4** is forced via a resolution strategy: Ktor 3.2.0 contained a
  method name with a space that D8 rejects below DEX 040.
- **AGP 8.13.2** is required for that DEX support; Kotlin stays on 2.2.0 because
  supabase-kt 3.3+ requires Kotlin 2.3+.
