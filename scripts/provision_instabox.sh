#!/usr/bin/env bash
set -euo pipefail

# Provision an instabox agent-browser VM for tipot builds.
# The template already has: JDK 21, Go, Rust, C toolchain, Python, Node.js.
# We add: Android SDK, gomobile, nfpm, desktop dev libraries.

JDK_VERSION=21
GO_VERSION=1.27.5
GOMOBILE_VERSION=v0.0.0-20261210021432-8278c22f72ca
NFPM_VERSION=v2.49.2
ANDROID_TOOLS_BUILD=17093898
ANDROID_TOOLS_SHA1=004febf4fc1c08a429c3a8bb9811ce5b48c69652
ANDROID_PACKAGES=(
    'platform-tools'
    'platforms;android-37.1'
    'build-tools;37.0.0'
    'ndk;28.2.13676358'
)
APT_PACKAGES=(
    build-essential ca-certificates curl git pkg-config unzip
    libfontconfig1-dev libfreetype-dev libwayland-dev libxcb1-dev
    libxcb-xkb-dev libxkbcommon-dev libxkbcommon-x11-dev
)

as_root() {
    if [[ "$(id -u)" -eq 0 ]]; then
        "$@" </dev/null
    else
        sudo -n "$@" </dev/null
    fi
}

apt_get() {
    as_root env DEBIAN_FRONTEND=noninteractive NEEDRESTART_MODE=a \
        apt-get -o DPkg::Lock::Timeout=300 -o Acquire::Retries=3 "$@"
}

prepare_machine() {
    local needed_gb="$1"
    local free_gb
    if ! as_root true 2>/dev/null; then
        printf 'User %s needs passwordless sudo on this machine.\n' "$(id -un)" >&2
        exit 1
    fi
    free_gb="$(df -BG --output=avail "$HOME" | tail -n 1 | tr -dc 0-9)"
    if [[ "$free_gb" -lt "$needed_gb" ]]; then
        printf 'This needs %s GB of free disk, but only %s GB is free.\n' "$needed_gb" "$free_gb" >&2
        exit 1
    fi
}

fetch() {
    curl -fsSL --retry 3 -o "$2" "$1"
}

install_system_packages() {
    local missing=()
    local package
    for package in "${APT_PACKAGES[@]}"; do
        dpkg -s "$package" >/dev/null 2>&1 || missing+=("$package")
    done
    if [[ "${#missing[@]}" -gt 0 ]]; then
        apt_get update -qq
        printf 'Installing %s\n' "${missing[*]}"
        apt_get install -y -qq "${missing[@]}" >/dev/null
    fi
    if ! command -v java >/dev/null || ! java -version 2>&1 | grep -q "$JDK_VERSION"; then
        printf 'Installing JDK %s\n' "$JDK_VERSION"
        apt_get install -y -qq "openjdk-$JDK_VERSION-jdk-headless" >/dev/null
    fi
    if [[ ! -e "/usr/lib/jvm/java-$JDK_VERSION" ]]; then
        local home
        home="$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")"
        as_root mkdir -p /usr/lib/jvm
        as_root ln -sfn "$home" "/usr/lib/jvm/java-$JDK_VERSION"
    fi
    export JAVA_HOME="/usr/lib/jvm/java-$JDK_VERSION"
    export PATH="$JAVA_HOME/bin:$PATH"
}

install_android_sdk() {
    local sdk="${ANDROID_HOME:-$HOME/Android/Sdk}"
    local sdkmanager="$sdk/cmdline-tools/latest/bin/sdkmanager"
    local missing=()
    local package
    for package in "${ANDROID_PACKAGES[@]}"; do
        [[ -d "$sdk/${package//;//}" ]] || missing+=("$package")
    done
    if [[ "${#missing[@]}" -eq 0 && -f "$sdk/licenses/android-sdk-license" ]]; then
        export ANDROID_HOME="$sdk"
        export PATH="$sdk/cmdline-tools/latest/bin:$PATH"
        return
    fi
    if [[ ! -x "$sdkmanager" ]]; then
        echo 'Installing Android command-line tools'
        mkdir -p "$sdk/cmdline-tools"
        local work
        work="$(mktemp -d)"
        fetch "https://dl.google.com/android/repository/commandlinetools-linux-${ANDROID_TOOLS_BUILD}_latest.zip" "$work/tools.zip"
        echo "$ANDROID_TOOLS_SHA1  $work/tools.zip" | sha1sum -c --quiet -
        unzip -q "$work/tools.zip" -d "$work"
        mv -T "$work/cmdline-tools" "$sdk/cmdline-tools/latest"
        rm -rf "$work"
    fi
    printf 'Accepting Android SDK licences and installing %s\n' "${missing[*]}"
    { yes 2>/dev/null || true; } | "$sdkmanager" --sdk_root="$sdk" --licenses >/dev/null
    if [[ "${#missing[@]}" -gt 0 ]]; then
        "$sdkmanager" --sdk_root="$sdk" "${missing[@]}" </dev/null >/dev/null
    fi
    export ANDROID_HOME="$sdk"
    export PATH="$sdk/cmdline-tools/latest/bin:$PATH"
    export ANDROID_SDK_ROOT="$sdk"
}

install_go() {
    local go_dir="$HOME/go-$GO_VERSION"
    if ! command -v go >/dev/null || ! go version | grep -q "$GO_VERSION"; then
        printf 'Installing Go %s\n' "$GO_VERSION"
        if [[ ! -x "$go_dir/bin/go" ]]; then
            local work
            work="$(mktemp -d)"
            fetch "https://go.dev/dl/go$GO_VERSION.linux-amd64.tar.gz" "$work/go.tar.gz"
            tar -xzf "$work/go.tar.gz" -C "$work"
            mv -T "$work/go" "$go_dir"
            rm -rf "$work"
        fi
        as_root ln -sfn "$go_dir/bin/go" /usr/local/bin/go
        as_root ln -sfn "$go_dir/bin/gofmt" /usr/local/bin/gofmt
    fi
    export PATH="$HOME/go-$GO_VERSION/bin:$PATH"
    if ! command -v gomobile >/dev/null || ! command -v gobind >/dev/null; then
        echo 'Installing gomobile'
        go install "golang.org/x/mobile/cmd/gomobile@$GOMOBILE_VERSION" "golang.org/x/mobile/cmd/gobind@$GOMOBILE_VERSION" </dev/null
    fi
}

install_nfpm() {
    if command -v nfpm >/dev/null; then
        return
    fi
    printf 'Installing nfpm %s\n' "$NFPM_VERSION"
    go install "github.com/goreleaser/nfpm/v2/cmd/nfpm@$NFPM_VERSION" </dev/null
}

main() {
    if [[ "$(uname -m)" != x86_64 ]]; then
        printf 'Android build tools need an x86_64 machine, this one is %s.\n' "$(uname -m)" >&2
        exit 1
    fi
    prepare_machine 8
    install_system_packages
    JAVA_HOME="$(find_jdk 2>/dev/null || echo /usr/lib/jvm/java-$JDK_VERSION)"
    export JAVA_HOME
    export PATH="$JAVA_HOME/bin:$PATH"
    install_android_sdk
    install_go
    install_nfpm
    echo 'Provisioning finished.'
    java -version 2>&1 | head -1
    go version
    which nfpm gomobile
}

find_jdk() {
    local home
    for home in "${JAVA_HOME:-}" "/usr/lib/jvm/java-$JDK_VERSION" /usr/lib/jvm/*; do
        if [[ -n "$home" && -x "$home/bin/javac" && "$("$home/bin/javac" -version 2>&1)" == "javac $JDK_VERSION"* ]]; then
            printf '%s\n' "$home"
            return
        fi
    done
}

main "$@"
