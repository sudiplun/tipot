# Build Guide (Agents)

## Environment

- **JDK**: `JAVA_HOME=/usr/lib/jvm/java-21` (must include `jmods/` for Linux `createDistributable` / `packageDeb`).
- **Supabase**: Set `SUPABASE_URL` and `SUPABASE_KEY` in the environment or in `.env` at the repo root. Empty values build an offline-only app.
- **Android release signing**: Configured via `androidApp/keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) or the same env vars. Missing config produces unsigned APKs.

## Commands

```bash
# Tests
./gradlew testAll

# Android
./gradlew :androidApp:assembleDebug
./gradlew :androidApp:assembleRelease

# Linux Desktop
./gradlew :composeApp:run
./gradlew :composeApp:jvmJar
./gradlew :composeApp:createDistributable
./gradlew :composeApp:packageLinuxAppImage
./gradlew :composeApp:packageDeb

# Clean
./gradlew clean
```

## Go core and Android native

```bash
cd go-core
go test ./...
go run ./cmd/tipot-core -addr 127.0.0.1:8787 -db tipot.db

cd ..
scripts/build_go_core_android.sh
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :androidApp:assembleDebug
```

`androidApp` now uses Android Jetpack Compose and calls the embedded Go core over `http://127.0.0.1:8787`. Rebuild the AAR after Go core changes.

## Outputs

- **Android debug**: `androidApp/build/outputs/apk/debug/*.apk`
- **Android release**: `androidApp/build/outputs/apk/release/*.apk` (`arm64-v8a`, `armeabi-v7a`, `x86_64`)
- **Linux app image**: `composeApp/build/compose/binaries/main/app/tipot/`
- **Linux AppImage** (requires `appimagetool`): `composeApp/build/compose/binaries/main/appimage/tipot-1.0.0-x86_64.AppImage`
