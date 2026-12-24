# Tipot

End-to-end encrypted, offline-first notes and tasks app with encrypted sync powered by Supabase. The active stack is a shared **Go core**, a **native Android** app, and a **Rust GPUI** Linux desktop app.

## Features

- **End-to-End Encryption**: Argon2id13 key derivation, XSalsa20-Poly1305 (`secretbox`), XChaCha20-Poly1305 (`secretstream`) for media, and BIP39 24-word or password-based master keys.
- **Offline-First Storage & Search**: Local SQLite database with WAL mode, full-text search, and automatic seeding on first launch.
- **Notes & Tasks**: Categories, groups, text notes, and checklist tasks (including per-group Task Mode), starring, pinning, archiving/trash with restore and cascade delete, and drag-and-drop reordering.
- **Rich Media & Attachments**:
  - **Images & Video**: SHA-256 deduplicated media storage, 200 px PNG thumbnails, vertical paged media viewer with 3.5x pinch-to-zoom, and ExoPlayer playback on Android (system player on desktop).
  - **Audio**: In-app WAV recording with live waveform and pause/resume (`soundscape-recorder`), plus waveform scrubber playback (`soundscape-player`).
  - **Documents, Location & Contacts**: System file picker/opener, MapLibre coordinate picker on Android, and device contact import.
- **Views & Customization**: Home (categories + DND home-level groups), Recent, Starred, Search, DND, Trash, group color spectrum picker, Date/Time grouping with "Go to date…" jump, optional note borders, and H24/H12 time format.
- **Encrypted Sync**: Debounced push/fetch sync cycle, Realtime `sync_events` subscription with exponential backoff, encrypted thumbnail/file transfers, and on-demand download for large files.
- **Settings & Portability**: Light/dark theme, biometric lock, font scaling, language switcher, auto-open group, zip Backup & Restore, and in-app logging.

## Status

The `go-core/` module owns crypto, auth, account keys, devices, sync, media, local notes, backup, preferences, the CLI, and the desktop control socket. Native Android in `androidApp/` calls the embedded Go core over `http://127.0.0.1:8787`.

The legacy Kotlin Multiplatform modules were removed from the repository. See [docs/RUST_GPUI_PLAN.md](docs/RUST_GPUI_PLAN.md) and [docs/ANDROID_UI_MAP.md](docs/ANDROID_UI_MAP.md).

## Modules

| Module | Responsibility |
| --- | --- |
| `go-core` | Go core HTTP API, embedded Android AAR, CLI, and Unix control socket |
| `androidApp` | Native Jetpack Compose Android app on the embedded Go core; signing/R8 config and `BuildConfig` Supabase keys |
| `omarchy-plugin/lun.tipot` | Omarchy bar widget for sync status and quick notes through the Go core control socket |
| `desktop` | Rust GPUI Linux desktop app on the Go core: notes, collections, settings, account, and a single-instance lock |

## Run the Go core

```bash
cd go-core
go test ./...
go run ./cmd/tipot-core serve -addr 127.0.0.1:8787 -db tipot.db

# Desktop control socket and status file for the Omarchy plugin
go run ./cmd/tipot-core socket -db tipot.db
go run ./cmd/tipot-core status
```

See [go-core/README.md](go-core/README.md) for packages, endpoints, CLI commands, socket protocol, and known gaps.

## Run the desktop app

```bash
cd go-core && go build -o tipot-core ./cmd/tipot-core
cd ../desktop && TIPOT_CORE_BIN=$PWD/../go-core/tipot-core cargo run
```

The app checks `http://127.0.0.1:8787/health`. If the core is not running, it starts `tipot-core socket` with XDG paths and creates the folders it needs. See [desktop/README.md](desktop/README.md) for views, settings, install, and paths.

## Prerequisites

- **JDK 21** (verified with `/usr/lib/jvm/java-21-openjdk`).
- **Go** with `gomobile` on `PATH` for rebuilding the Android AAR.
- **Rust and Cargo** for the GPUI desktop app. It needs a Wayland or X11 session and a GPU, EGL, or Vulkan runtime.
- **Gradle 9.9.3** via the included `./gradlew` wrapper.
- **Android SDK** with `compileSdk 37.1` (`platforms;android-37.1`) and `minSdk 31`.

## Build & Run

See [BUILD.md](BUILD.md) for the concise agent build reference.

See [docs/BUILD_LOCAL.md](docs/BUILD_LOCAL.md) for direct laptop builds and [docs/BUILD_MUTAGEN.md](docs/BUILD_MUTAGEN.md) for builds on a remote machine with Mutagen.

```bash
cd go-core && go test ./...              # Go core unit tests
scripts/build_go_core_android.sh         # Rebuild the Android Go core AAR
./gradlew :androidApp:assembleDebug      # Debug native Android APK
./gradlew :androidApp:assembleRelease    # Release native Android APKs (split per ABI)
```

## Configuration

### Supabase

Tipot reads `SUPABASE_URL` and `SUPABASE_KEY` from environment variables or a `.env` file:

- **Android**: `androidApp/build.gradle.kts` reads `SUPABASE_URL` and `SUPABASE_KEY` from environment variables (or `../.env` relative to the root project) into `BuildConfig`. Rebuild the APK after changing values.
- **Go core**: Reads environment variables first, then walks up from the working directory for `.env`.

If the keys are empty, the app runs offline-only and background sync remains a no-op until signed in.

### Android Release Signing & Shrinking

`assembleRelease` enables R8 (`androidApp/proguard-rules.pro`) and splits APKs by ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`).

To sign release builds, create `androidApp/keystore.properties` or export environment variables:

```properties
storeFile=/path/to/keystore.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Environment aliases: `STORE_FILE`, `STORE_PASSWORD` or `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Missing signing credentials fail the release build so unsigned APKs cannot be published.

## Architecture Notes

- **Go core**: owns crypto, auth, sync, media, local notes, backup, preferences, the CLI, and the desktop control socket. See [go-core/README.md](go-core/README.md).
- **Native Android**: `androidApp` is Jetpack Compose and talks to the embedded Go core. `docs/ANDROID_UI_MAP.md` lists parity and gaps.
- **Rust desktop**: `desktop/` is a GPUI app that calls the Go core over HTTP and shares the core control socket with the Omarchy plugin. Status and gaps are in `docs/RUST_GPUI_PLAN.md`, and the app reference is in `desktop/README.md`.

## Toolchain Notes

- **AGP 9.5.3 / Gradle 9.9.3 / Kotlin 2.5.0 / Compose 1.13.0** (requires `compileSdk 37.1`; Android app plugin lives in `androidApp/`).
- **Go 1.27** for `go-core` and the gomobile Android AAR.
