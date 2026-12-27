# Remote build workflow with Mutagen

Use this workflow when the laptop should remain the source of truth for code and the remote machine should handle checks and builds. Mutagen syncs local changes over SSH; Git is not pushed and GitHub Actions is not involved. [BUILD.md](../BUILD.md) describes direct laptop builds.

## Setup

Install Mutagen and OpenSSH on the laptop. Add an SSH alias for the remote machine to the local SSH config.

Create the ignored local Mutagen config for that alias:

```bash
./dev host your-ssh-alias
```

A new cloud machine needs 50 GB of disk, 8 GB of RAM, SSH key access and passwordless `sudo`. Install the build tools on it:

```bash
./dev provision
```

Copy the app settings, which are never synced:

```bash
ssh your-ssh-alias mkdir -p tipot-dev
scp .env your-ssh-alias:tipot-dev/.env
```

Start the sync session once and check its status:

```bash
./dev setup
./dev status
```

To move to another machine, run `./dev host <new-alias>`, then `./dev provision` and `./dev setup`. `./dev host` stops the sync and keeps the files on the old machine.

## Build commands

Run these from the repository root:

```bash
./dev android
./dev android release
./dev android all
./dev desktop
./dev desktop package
./dev tipot-core
./dev all
```

`./dev android` builds debug APKs. `./dev android release` builds signed release APKs. `./dev android all` builds both variants. `./dev desktop` runs `cargo fmt --check`, Clippy with warnings as errors, and `cargo test`, then builds the Rust desktop app in release mode. `./dev desktop package` does the same, then runs `desktop/packaging/build-packages.sh` and downloads the `.deb`, `.rpm`, and pacman packages under `packages/`. `./dev tipot-core` builds the CLI for Linux, macOS, and Windows on amd64 and arm64. `./dev all` runs Go tests, Go vet, `spotlessCheck`, then builds the CLI, the desktop app, and both APK variants.

Every command flushes source changes to the remote machine before building and copies generated artifacts back to `build/remote-artifacts/<run-id>/`. If a later build in `./dev all` fails, artifacts from earlier successful builds are still downloaded.

File names end with the version, for example `Tipot-mobile-arm64-v8a-release-v1.3.0.apk`. The version is the newest git tag. Set `VERSION_NAME` to use another one: `VERSION_NAME=1.3.0 ./dev android release`.

## Remote machine setup

The remote machine needs JDK 21, Go, the Android SDK with `platforms;android-37.1`, and the Android NDK for gomobile. Desktop builds also need the Rust toolchain (`cargo`) and the Wayland, X11, and font development libraries. `./dev desktop package` also needs `nfpm`.

`./dev provision` installs whatever is missing and is safe to run again. It accepts the Android SDK licences, adds 4 GB of swap when the machine has under 12 GB of RAM and no swap, and keeps an existing Go or Rust. It supports x86_64 machines with `apt` or `dnf` and needs root or passwordless `sudo`. It copies no secrets.

Android release builds also need signing configured remotely through `androidApp/keystore.properties` or the signing environment variables supported by the Android build.

Keep remote-only `.env` and signing files in the remote project directory. Mutagen excludes `.git`, build directories, `.env`, local SDK configuration, signing properties, the generated AAR, and the local Mutagen config. Gradle and Go caches stay on the remote machine.

## Local APK testing

Install a downloaded debug APK on a connected Android device with:

```bash
adb install -r <path-to-debug-apk>
```

Choose an APK under the artifacts directory printed by `./dev android`.
