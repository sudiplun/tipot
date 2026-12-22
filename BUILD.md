# Build Guide (Agents)

## Environment

- **JDK**: `JAVA_HOME=/usr/lib/jvm/java-21-openjdk` (or a full JDK 21 install with `jmods/` for Linux `createDistributable` / `packageDeb`).
- **Android SDK**: `/home/lun/Android/Sdk`, with `compileSdk 37.1` and `minSdk 31`.
- **Android NDK**: `/home/lun/Android/Sdk/ndk/28.2.13676358` for gomobile AAR builds.
- **Go**: Go toolchain plus `gomobile` on `PATH` for the Android AAR. Add mise shims when needed: `PATH="$HOME/.local/share/mise/shims:$PATH"`.
- **Rust**: stable Rust and Cargo for the planned GPUI desktop crate. GPUI 0.3.0 also needs a working Wayland or X11 and GPU/EGL/Vulkan runtime.
- **Supabase**: Set `SUPABASE_URL` and `SUPABASE_KEY` in the environment or in `.env` at the repo root. Empty values build an offline-only app.
- **Android release signing**: Configured via `androidApp/keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) or the same env vars (`STORE_FILE`, `STORE_PASSWORD` or `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`). Missing config fails the release build.

## Commands

```bash
# Go core
cd go-core && go test ./... && go vet ./...
cd go-core && go run ./cmd/tipot-core serve -addr 127.0.0.1:8787 -db tipot.db
cd go-core && go run ./cmd/tipot-core socket -db tipot.db
cd go-core && go run ./cmd/tipot-core status
cd go-core && go run ./cmd/tipot-core list
cd go-core && go run ./cmd/tipot-core create -type task "Buy milk"

# Native Android (embedded Go core)
scripts/build_go_core_android.sh
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :androidApp:assembleDebug
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :androidApp:assembleRelease
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew spotlessApply

# Rust GPUI desktop (not created yet; see docs/RUST_GPUI_PLAN.md)
# cd desktop && cargo fmt --check && cargo clippy && cargo check && cargo test

# Omarchy plugin check
omarchy plugin validate omarchy-plugin/lun.tipot
omarchy agent look plugin omarchy-plugin/lun.tipot
```

## Go core and native Android

`scripts/build_go_core_android.sh` builds `androidApp/libs/tipotcore.aar` with gomobile. The AAR must be rebuilt after Go core changes.

`androidApp` uses Android Jetpack Compose and calls the embedded Go core over `http://127.0.0.1:8787`. The legacy KMP modules were removed after the native Android port reached parity.

The Go core has a CLI and a desktop control socket. `tipot-core socket` writes `$XDG_STATE_HOME/tipot/tipot.sock` and `$XDG_STATE_HOME/tipot/sync-status.json` for the Omarchy bar widget. See `go-core/README.md` and `docs/RUST_GPUI_PLAN.md`.

## Outputs

- **Android debug**: `androidApp/build/outputs/apk/debug/*.apk`
- **Android release**: `androidApp/build/outputs/apk/release/*.apk` (`arm64-v8a`, `armeabi-v7a`, `x86_64`)
