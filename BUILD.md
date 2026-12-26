# Build Guide (Agents)

## Environment

- **JDK**: `JAVA_HOME=/usr/lib/jvm/java-21-openjdk` (or a full JDK 21 install with `jmods/` for Linux `createDistributable` / `packageDeb`).
- **Android SDK**: `/home/lun/Android/Sdk`, with `compileSdk 37.1` and `minSdk 31`.
- **Android NDK**: `/home/lun/Android/Sdk/ndk/28.2.13676358` for gomobile AAR builds.
- **Go**: Go toolchain plus `gomobile` on `PATH` for the Android AAR. Add mise shims when needed: `PATH="$HOME/.local/share/mise/shims:$PATH"`.
- **Rust**: stable Rust and Cargo for the GPUI desktop app. GPUI 0.3.0 also needs a working Wayland or X11 and GPU/EGL/Vulkan runtime. Keep the `gpui_platform` `wayland` and `x11` features in `desktop/Cargo.toml`; without them the app starts headless and opens no window.
- **Supabase**: Set `SUPABASE_URL` and `SUPABASE_KEY` in the environment or in `.env` at the repo root. Empty values build an offline-only app. An installed desktop core also reads them from `~/.config/tipot/.env`.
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

# Rust GPUI desktop
cd desktop && cargo fmt --check && cargo clippy -- -D warnings && cargo test
cd go-core && go build -o tipot-core ./cmd/tipot-core
cd desktop && TIPOT_CORE_BIN=$PWD/../go-core/tipot-core cargo run

# Omarchy plugin check
omarchy plugin validate omarchy-plugin/lun.tipot
omarchy agent look plugin omarchy-plugin/lun.tipot
```

## Go core and native Android

`scripts/build_go_core_android.sh` builds `androidApp/libs/tipotcore.aar` with gomobile. The AAR must be rebuilt after Go core changes.

`androidApp` uses Android Jetpack Compose and calls the embedded Go core over `http://127.0.0.1:8787`. The legacy KMP modules were removed after the native Android port reached parity.

The Go core has a CLI and a desktop control socket. `tipot-core socket` writes `$XDG_RUNTIME_DIR/tipot/tipot.sock` (fallback `$XDG_STATE_HOME/tipot/tipot.sock`) and `$XDG_STATE_HOME/tipot/sync-status.json` for the Omarchy bar widget. See `go-core/README.md` and `docs/RUST_GPUI_PLAN.md`.

## Rust GPUI desktop

The desktop crate is `desktop/` and targets GPUI `0.3.0`. It needs a working Wayland or X11 session and a GPU, EGL, or Vulkan runtime.

The app checks `http://127.0.0.1:8787/health`. If the core is not running, it starts `tipot-core socket` with XDG paths under `$XDG_DATA_HOME/tipot`, `$XDG_STATE_HOME/tipot`, and `$XDG_RUNTIME_DIR/tipot`.

- `TIPOT_CORE_BIN` sets the core binary path. The default is `tipot-core` on `PATH`.
- `TIPOT_CORE_URL` sets the core base URL. The default is `http://127.0.0.1:8787`.

Build the core first so the app can start it:

```bash
cd go-core && go build -o tipot-core ./cmd/tipot-core
cd desktop && TIPOT_CORE_BIN=$PWD/../go-core/tipot-core cargo run

# Packages (.deb, .rpm, pacman) into build/packages/
bash desktop/packaging/build-packages.sh
```

The first window takes about 10 seconds in a debug build. The window class is `tipot-desktop`. It uses a compact layout below 1120 px of width: 200 px sidebar and 250 px editor. The single-instance lock is `$XDG_RUNTIME_DIR/tipot/desktop.lock`.

Packages: `desktop/packaging/build-packages.sh` builds `tipot-desktop` and `tipot-core` and writes `.deb`, `.rpm`, and `.pkg.tar.zst` files to `build/packages/`. It needs `nfpm` on `PATH`. `./dev desktop package` runs it on the remote machine. The version comes from `desktop/Cargo.toml`.

## Docs

- `desktop/README.md` describes the views, the settings, the install steps, and the paths.
- `docs/RUST_GPUI_PLAN.md` describes the phases and the known gaps.

## Outputs

- **Android debug**: `androidApp/build/outputs/apk/debug/*.apk`
- **Android release**: `androidApp/build/outputs/apk/release/*.apk` (`arm64-v8a`, `armeabi-v7a`, `x86_64`)
