# Build

Builds run on a remote machine through `./dev` by default, see [docs/BUILD_MUTAGEN.md](docs/BUILD_MUTAGEN.md). This page covers building on your own computer.

## Tools

- **Go** 1.27, with `gomobile` on `PATH` for Android.
- **JDK 21**, the Android SDK with `platforms;android-37.1`, and NDK `28.2.13676358`.
- **Rust** stable for the desktop app, plus the Wayland, X11, and font development libraries. `scripts/provision_remote.sh` lists the package names.
- **`nfpm`** for desktop packages.

## Commands

Run these from the repository root:

```bash
(cd go-core && go vet ./... && go test ./...)

scripts/build_go_core_android.sh
./gradlew :androidApp:assembleDebug
./gradlew :androidApp:assembleRelease
./gradlew spotlessApply

(cd desktop && cargo fmt --check && cargo clippy -- -D warnings && cargo test)
bash desktop/packaging/build-packages.sh

omarchy plugin validate omarchy-plugin/lun.tipot
```

Run `scripts/build_go_core_android.sh` again after every Go change. APKs are in `androidApp/build/outputs/apk/`, and desktop packages are in `build/packages/`. The desktop version comes from `desktop/Cargo.toml`.

To run the desktop app without installing it:

```bash
(cd go-core && go build -o tipot-core ./cmd/tipot-core)
(cd desktop && TIPOT_CORE_BIN=$PWD/../go-core/tipot-core cargo run)
```

## Server settings

`SUPABASE_URL` and `SUPABASE_KEY` come from the environment or a `.env` file. Without them the apps work offline only.

- **Android** reads them at build time from `.env` in the repository root and puts them in the APK. `GOOGLE_WEB_CLIENT_ID` turns on Google sign-in. It must be the ID of a **Web application** client, also listed in the Supabase Google provider. The same Google project needs an Android client with the package name and signing SHA-1.
- **Core and desktop** read them at every start, from the nearest `.env` or `~/.config/tipot/.env`.

## Android release signing

Create `androidApp/keystore.properties`:

```properties
storeFile=/path/to/keystore.jks
storePassword=...
keyAlias=...
keyPassword=...
```

The same values also work as the environment variables `STORE_FILE`, `STORE_PASSWORD` or `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD`. A release build without them fails.
