set -euo pipefail

export JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-21}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export PATH="$JAVA_HOME/bin:$HOME/.cargo/bin:$PATH"

target="${1:?target is required}"
run_id="${2:?run id is required}"
export VERSION_NAME="${3:?version is required}"
artifact_root="build/remote-artifacts/$run_id"
mkdir -p "$artifact_root"

build_tipot_core() {
    local target os arch extension output
    for target in linux/amd64 linux/arm64 darwin/amd64 darwin/arm64 windows/amd64 windows/arm64; do
        os="${target%/*}"
        arch="${target#*/}"
        extension=""
        if [[ "$os" == windows ]]; then
            extension=".exe"
        fi
        output="$artifact_root/tipot-core-$os-$arch-v$VERSION_NAME$extension"
        (cd go-core && CGO_ENABLED=0 GOOS="$os" GOARCH="$arch" go build -trimpath -ldflags='-s -w' -o "../$output" ./cmd/tipot-core)
    done
}

build_desktop() {
    (cd desktop && cargo fmt --check && cargo clippy -- -D warnings && cargo test && cargo build --release)
    mkdir -p "$artifact_root/desktop"
    cp desktop/target/release/tipot-desktop "$artifact_root/desktop/Tipot-desktop-x86_64-v$VERSION_NAME"
}

build_desktop_package() {
    if ! command -v nfpm >/dev/null; then
        echo 'nfpm is not installed on the remote machine. Run ./dev provision first.' >&2
        exit 1
    fi
    build_desktop
    rm -rf build/packages
    bash desktop/packaging/build-packages.sh
    mkdir -p "$artifact_root/packages"
    for extension in deb rpm pkg.tar.zst; do
        cp build/packages/*."$extension" "$artifact_root/packages/Tipot-desktop-x86_64-v$VERSION_NAME.$extension"
    done
}

copy_apks() {
    local variant="$1" abi
    mkdir -p "$artifact_root/android-$variant"
    for abi in arm64-v8a armeabi-v7a x86_64; do
        cp "androidApp/build/outputs/apk/$variant/androidApp-$abi-$variant.apk" "$artifact_root/android-$variant/Tipot-mobile-$abi-$variant-v$VERSION_NAME.apk"
    done
}

build_android_debug() {
    scripts/build_go_core_android.sh
    ./gradlew :androidApp:assembleDebug
    copy_apks debug
}

build_android_release() {
    scripts/build_go_core_android.sh
    ./gradlew :androidApp:assembleRelease
    copy_apks release
}

case "$target" in
    android-debug)
        build_android_debug
        ;;
    android-release)
        build_android_release
        ;;
    android-all)
        build_android_debug
        build_android_release
        ;;
    tipot-core)
        build_tipot_core
        ;;
    desktop)
        build_desktop
        ;;
    desktop-package)
        build_desktop_package
        ;;
    all)
        (cd go-core && go test ./... && go vet ./...)
        ./gradlew spotlessCheck
        build_tipot_core
        build_desktop
        build_android_debug
        build_android_release
        ;;
    *)
        printf 'Unknown remote build target: %s\n' "$target" >&2
        exit 2
        ;;
esac
