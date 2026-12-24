# Remote build workflow with Mutagen

Use this workflow when the laptop should remain the source of truth for code and the remote machine should handle checks and builds. Mutagen syncs local changes over SSH; Git is not pushed and GitHub Actions is not involved. The repository-root [BUILD.md](../BUILD.md) has the project build reference, and [BUILD_LOCAL.md](BUILD_LOCAL.md) describes direct laptop builds.

## Setup

Install Mutagen and OpenSSH on the laptop. Add an SSH alias for the remote machine to the local SSH config.

Create the ignored local Mutagen config and set its `beta` endpoint to that SSH alias and the remote project directory:

```bash
cp mutagen.yml.example mutagen.yml
```

Start the sync session once and check its status:

```bash
./dev setup
./dev status
```

## Build commands

Run these from the repository root:

```bash
./dev android
./dev android release
./dev android all
./dev desktop
./dev tipot-core
./dev all
```

`./dev android` builds debug APKs. `./dev android release` builds signed release APKs. `./dev android all` builds both variants. `./dev desktop` runs `cargo fmt --check`, Clippy with warnings as errors, and `cargo test`, then builds the Rust desktop app in release mode. `./dev tipot-core` builds the CLI for Linux, macOS, and Windows on amd64 and arm64. `./dev all` runs Go tests, Go vet, `spotlessCheck`, then builds the CLI, the desktop app, and both APK variants.

Every command flushes source changes to the remote machine before building and copies generated artifacts back to `build/remote-artifacts/<run-id>/`. If a later build in `./dev all` fails, artifacts from earlier successful builds are still downloaded.

## Remote machine setup

The remote machine needs JDK 21, Go, the Android SDK with `platforms;android-37.1`, and the Android NDK for gomobile. Desktop builds also need the Rust toolchain (`cargo`) installed. Android release builds also need signing configured remotely through `androidApp/keystore.properties` or the signing environment variables supported by the Android build.

Keep remote-only `.env` and signing files in the remote project directory. Mutagen excludes `.git`, build directories, `.env`, local SDK configuration, signing properties, the generated AAR, and the local Mutagen config. Gradle and Go caches stay on the remote machine.

## Local APK testing

Install a downloaded debug APK on a connected Android device with:

```bash
adb install -r <path-to-debug-apk>
```

Choose an APK under the artifacts directory printed by `./dev android`.
