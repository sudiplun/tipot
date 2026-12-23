# Local build workflow

Use these commands to build directly on the laptop. For the remote workflow that keeps build caches off the laptop, see [BUILD_MUTAGEN.md](BUILD_MUTAGEN.md). The repository-root [BUILD.md](../BUILD.md) has the toolchain details.

## Go core checks

```bash
cd go-core
go test ./...
go vet ./...
```

## Android

Run from the repository root. Rebuild the Go AAR after Go core changes, then run the Gradle task:

```bash
scripts/build_go_core_android.sh
./gradlew :androidApp:assembleDebug
./gradlew :androidApp:assembleRelease
./gradlew spotlessCheck
```

Debug APKs are written under `androidApp/build/outputs/apk/debug/`. Release APKs are written under `androidApp/build/outputs/apk/release/` and split by ABI.
