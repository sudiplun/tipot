# Tipot

End-to-end encrypted, offline-first notes and tasks app built with **Kotlin Multiplatform** and **Compose Multiplatform**, targeting **Android** and **Linux Desktop** with encrypted sync powered by Supabase.

## Features

- **End-to-End Encryption**: Argon2id13 key derivation, XSalsa20-Poly1305 (`secretbox`), XChaCha20-Poly1305 (`secretstream`) for media, and BIP39 24-word or password-based master keys.
- **Offline-First Storage & Search**: Local SQLite database via SQLDelight with runtime FTS5/FTS4 full-text search (and `LIKE` fallback), WAL mode, and automatic seeding on first launch.
- **Notes & Tasks**: Categories, groups, text notes, and checklist tasks (including per-group Task Mode), starring, pinning, archiving/trash with restore and cascade delete, and drag-and-drop reordering.
- **Rich Media & Attachments**:
  - **Images & Video**: SHA-256 deduplicated media storage, 200 px PNG thumbnails, vertical paged media viewer with 3.5x pinch-to-zoom, and ExoPlayer playback on Android (system player on desktop).
  - **Audio**: In-app WAV recording with live waveform and pause/resume (`soundscape-recorder`), plus waveform scrubber playback (`soundscape-player`).
  - **Documents, Location & Contacts**: System file picker/opener, MapLibre coordinate picker on Android, and device contact import.
- **Views & Customization**: Home (categories + DND home-level groups), Recent, Starred, Search, DND, Trash, group color spectrum picker, Date/Time grouping with "Go to date…" jump, optional note borders, and H24/H12 time format.
- **Encrypted Sync**: Debounced push/fetch sync cycle, Realtime `sync_events` subscription with exponential backoff, encrypted thumbnail/file transfers, and on-demand download for large files.
- **Settings & Portability**: Light/dark theme, biometric lock, font scaling, language switcher, auto-open group, zip Backup & Restore, and in-app logging.

## Modules

| Module | Responsibility |
| --- | --- |
| `androidApp` | Android entry point (`MainActivity`, `NoteSafeApplication`), manifest, theme, release signing/R8 config, and `BuildConfig` Supabase keys |
| `composeApp` | Compose Multiplatform shared UI + JVM desktop entry point, `AppServices` composition root, and Compose resources |
| `shared:core` | Wire enums, map codec, domain models, secure storage, biometric auth, background sync, and platform integrations |
| `shared:crypto` | Argon2id13, XSalsa20-Poly1305 secretbox, XChaCha20-Poly1305 secretstream, and BIP39 mnemonics |
| `shared:database` | SQLDelight schema, platform drivers, change queue, and runtime FTS5/FTS4 manager |
| `shared:auth` | Email/password auth, secure session storage, device registration, master-key setup/unlock, and sign-out |
| `shared:sync` | `SyncEngine`, Supabase transports, thumbnail/file services, Realtime coordinator, and `NotesStore` |

## Go core (migration branch)

The `go-core/` module moves the Supabase-facing core (crypto, auth, keys, devices, sync, media, local queue) to Go. Android and the Rust GPUI desktop app can call it through a local HTTP API. The Kotlin app is unchanged and still builds from the same tree.

```bash
cd go-core
go test ./...
go run ./cmd/tipot-core -addr 127.0.0.1:8787 -db tipot.db
```

See [go-core/README.md](go-core/README.md) for packages, endpoints, and the parts not migrated yet.

## Prerequisites

- **JDK 21** (verified with `/usr/lib/jvm/java-21`). A **full JDK with `jmods/`** is required for Linux desktop packaging (`jlink`/`jpackage`).
- **Gradle 9.9.3** via the included `./gradlew` wrapper.
- **Android SDK** with `compileSdk 37.1` (`platforms;android-37.1`) and `minSdk 31`.

## Build & Run

See [BUILD.md](BUILD.md) for the concise agent build reference.

```bash
./gradlew testAll                        # JVM unit tests
./gradlew :androidApp:assembleDebug      # Debug Android APK
./gradlew :androidApp:assembleRelease    # Release Android APKs (split per ABI)
./gradlew :composeApp:run                # Run desktop app
./gradlew :composeApp:jvmJar             # Build desktop jar
```

### Linux desktop packaging

```bash
# Self-contained app image (no fakeroot/dpkg required):
./gradlew :composeApp:createDistributable
# Output: composeApp/build/compose/binaries/main/app/tipot/

# Debian package (requires dpkg-deb and fakeroot):
./gradlew :composeApp:packageDeb
```

## Configuration

### Supabase

Tipot reads `SUPABASE_URL` and `SUPABASE_KEY` from environment variables or a `.env` file:

- **Android**: `androidApp/build.gradle.kts` reads `SUPABASE_URL` and `SUPABASE_KEY` from environment variables (or `../.env` relative to the root project) into `BuildConfig`. Rebuild the APK after changing values.
- **Desktop**: Reads environment variables first, then walks up from the working directory for `.env`.

If the keys are empty, the app runs offline-only and background sync remains a no-op until signed in.

### Android Release Signing & Shrinking

`assembleRelease` enables R8 (`androidApp/proguard-rules.pro`) and splits APKs by ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`).

To sign release builds, create `androidApp/keystore.properties` (or export the same keys as environment variables):

```properties
storeFile=/path/to/keystore.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Without signing credentials, release APKs are built unsigned.

## Architecture Notes

- **Sync (`shared:sync`)**: `ChangeEnqueuer` builds encrypted `change.data` envelopes; `ChangeQueue` manages local batched changes; `SyncStateMachine` handles state transitions and media upload preservation; `MapSyncService` and `DefaultSyncEngine` coordinate push → fetch → media cycles; `RealtimeSyncCoordinator` listens on `sync_events` with retry backoff and fallback polling.
- **Auth (`shared:auth`)**: `SupabaseAuthGateway` and `SecureStorageSessionManager` manage sessions; `AccountService` drives sign-in/sign-up, device registration (`register_device`), and master-key setup/unlock (`OnboardingStep`).
- **Database (`shared:database`)**: `configureNoteSafeDatabase` enables `foreign_keys = ON`, `journal_mode = WAL`, and `busy_timeout = 5000`. Because SQLDelight does not model FTS virtual tables directly, `FtsManager` creates and maintains FTS5/FTS4 tables and triggers at runtime.
- **Localization**: `scripts/arb_to_compose_resources.py` converts ARB string files into Compose Multiplatform `composeResources/values*/` XML resources.

## Toolchain Notes

- **AGP 9.5.3 / Gradle 9.9.3 / Kotlin 2.5.0 / Compose 1.13.0** (requires `compileSdk 37.1`; Android app plugin lives in `androidApp/`).
- **LazySodium 5.2.0** (`lazysodium-java` + `lazysodium-android` via `jvmAndroidMain`).
- **Ktor 3.6.2** & **supabase-kt 3.9.0** (`SecureStorageSessionManager` implements both `loadSession()` and `loadSessionOrNull()`).
- **kotlinx-datetime 0.8.0** (`kotlin.time.Clock` / `Instant`).
- **soundscape 0.4.0** (`soundscape-player`, `soundscape-recorder`, `soundscape-ui-compose`; Android recordings are PCM/WAV with `RECORD_AUDIO` permission and `AndroidContextHolder.install(this)` in `NoteSafeApplication`).
