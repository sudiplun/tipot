#!/usr/bin/env bash
set -euo pipefail

JDK_VERSION=21
GO_VERSION=1.27.5
GO_SHA256=174b28eaedab04ef98bf14ee72d24122d14f66fcde618c76028b61d9f88fff91
GOMOBILE_VERSION=v0.0.0-20261210021432-8278c22f72ca
NFPM_VERSION=v2.49.2
RUSTUP_VERSION=1.29.4
RUSTUP_SHA256=dd881cd289f588cae10e098b675fe77e2dc66cba7246a2ef2381f33a0f363c13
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
DNF_PACKAGES=(
    gcc gcc-c++ git make pkgconf-pkg-config tar unzip
    fontconfig-devel freetype-devel wayland-devel libxcb-devel
    libxkbcommon-devel libxkbcommon-x11-devel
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
    local installed="$2"
    local free_gb
    if ! as_root true 2>/dev/null; then
        printf 'User %s needs passwordless sudo on this machine.\n' "$(id -un)" >&2
        exit 1
    fi
    if command -v cloud-init >/dev/null; then
        echo 'Waiting for the machine to finish starting'
        as_root timeout 600 cloud-init status --wait >/dev/null 2>&1 || true
    fi
    free_gb="$(df -BG --output=avail "$HOME" | tail -n 1 | tr -dc 0-9)"
    if [[ ! -e "$installed" && "$free_gb" -lt "$needed_gb" ]]; then
        printf 'This needs %s GB of free disk, but only %s GB is free. Use a bigger disk.\n' "$needed_gb" "$free_gb" >&2
        exit 1
    fi
}

fetch() {
    curl -fsSL --retry 3 -o "$2" "$1"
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

install_temurin() {
    local work="$1"
    local codename
    codename="$(sed -n 's/^VERSION_CODENAME=//p' /etc/os-release)"
    fetch https://packages.adoptium.net/artifactory/api/gpg/key/public "$work/adoptium.asc"
    as_root install -m 644 -D "$work/adoptium.asc" /etc/apt/keyrings/adoptium.asc
    printf 'deb [signed-by=/etc/apt/keyrings/adoptium.asc] https://packages.adoptium.net/artifactory/deb %s main\n' "$codename" >"$work/adoptium.list"
    as_root install -m 644 "$work/adoptium.list" /etc/apt/sources.list.d/adoptium.list
    apt_get update -qq
    apt_get install -y -qq "temurin-$JDK_VERSION-jdk" >/dev/null
}

install_system_packages() {
    local work="$1"
    local missing=()
    local package
    if command -v apt-get >/dev/null; then
        for package in "${APT_PACKAGES[@]}"; do
            dpkg -s "$package" >/dev/null 2>&1 || missing+=("$package")
        done
        if [[ "${#missing[@]}" -gt 0 || -z "$(find_jdk)" ]]; then
            apt_get update -qq
        fi
        if [[ "${#missing[@]}" -gt 0 ]]; then
            printf 'Installing %s\n' "${missing[*]}"
            apt_get install -y -qq "${missing[@]}" >/dev/null
        fi
        if [[ -z "$(find_jdk)" ]]; then
            printf 'Installing JDK %s\n' "$JDK_VERSION"
            if apt-cache show "openjdk-$JDK_VERSION-jdk-headless" >/dev/null 2>&1; then
                apt_get install -y -qq "openjdk-$JDK_VERSION-jdk-headless" >/dev/null
            else
                install_temurin "$work"
            fi
        fi
    elif command -v dnf >/dev/null; then
        for package in "${DNF_PACKAGES[@]}"; do
            rpm -q --whatprovides "$package" >/dev/null 2>&1 || missing+=("$package")
        done
        command -v curl >/dev/null || missing+=(curl)
        if [[ -z "$(find_jdk)" ]]; then
            if grep -q '^ID="\?amzn' /etc/os-release; then
                missing+=("java-$JDK_VERSION-amazon-corretto-devel")
            else
                missing+=("java-$JDK_VERSION-openjdk-devel")
            fi
        fi
        if [[ "${#missing[@]}" -gt 0 ]]; then
            printf 'Installing %s\n' "${missing[*]}"
            as_root dnf install -y -q "${missing[@]}" >/dev/null
        fi
    else
        printf 'Only machines with apt or dnf are supported.\n' >&2
        exit 1
    fi
    if [[ -z "$(find_jdk)" ]]; then
        printf 'JDK %s was not found after installation.\n' "$JDK_VERSION" >&2
        exit 1
    fi
    if [[ ! -e "/usr/lib/jvm/java-$JDK_VERSION" ]]; then
        as_root mkdir -p /usr/lib/jvm
        as_root ln -s "$(find_jdk)" "/usr/lib/jvm/java-$JDK_VERSION"
    fi
}

ensure_swap() {
    local memory_kb
    memory_kb="$(sed -nE 's/^MemTotal: +([0-9]+).*/\1/p' /proc/meminfo)"
    if [[ "$memory_kb" -ge 12000000 || "$(wc -l </proc/swaps)" -gt 1 || -e /swapfile ]]; then
        return
    fi
    echo 'Adding 4 GB of swap'
    as_root dd if=/dev/zero of=/swapfile bs=1M count=4096 status=none
    as_root chmod 600 /swapfile
    as_root mkswap /swapfile >/dev/null
    if ! as_root swapon /swapfile; then
        as_root rm -f /swapfile
        echo 'This machine does not allow swap; large builds may run out of memory.' >&2
        return
    fi
    as_root sed -i '$a /swapfile none swap sw 0 0' /etc/fstab
}

install_android_sdk() {
    local work="$1"
    local sdk="$2"
    local sdkmanager="$sdk/cmdline-tools/latest/bin/sdkmanager"
    local missing=()
    local package
    for package in "${ANDROID_PACKAGES[@]}"; do
        [[ -d "$sdk/${package//;//}" ]] || missing+=("$package")
    done
    if [[ "${#missing[@]}" -eq 0 && -f "$sdk/licenses/android-sdk-license" ]]; then
        return
    fi
    if [[ ! -x "$sdkmanager" ]]; then
        echo 'Installing Android command-line tools'
        mkdir -p "$sdk/cmdline-tools"
        fetch "https://dl.google.com/android/repository/commandlinetools-linux-${ANDROID_TOOLS_BUILD}_latest.zip" "$work/tools.zip"
        echo "$ANDROID_TOOLS_SHA1  $work/tools.zip" | sha1sum -c --quiet -
        unzip -q "$work/tools.zip" -d "$work"
        mv -T "$work/cmdline-tools" "$sdk/cmdline-tools/latest"
    fi
    printf 'Accepting Android SDK licences and installing %s\n' "${missing[*]}"
    { yes 2>/dev/null || true; } | "$sdkmanager" --sdk_root="$sdk" --licenses >/dev/null
    if [[ "${#missing[@]}" -gt 0 ]]; then
        "$sdkmanager" --sdk_root="$sdk" "${missing[@]}" </dev/null >/dev/null
    fi
}

install_go() {
    local work="$1"
    local go_dir="$HOME/go-$GO_VERSION"
    local bin tool
    if ! command -v go >/dev/null; then
        printf 'Installing Go %s\n' "$GO_VERSION"
        if [[ ! -x "$go_dir/bin/go" ]]; then
            fetch "https://go.dev/dl/go$GO_VERSION.linux-amd64.tar.gz" "$work/go.tar.gz"
            echo "$GO_SHA256  $work/go.tar.gz" | sha256sum -c --quiet -
            tar -xzf "$work/go.tar.gz" -C "$work"
            mv -T "$work/go" "$go_dir"
        fi
        as_root ln -sfn "$go_dir/bin/go" /usr/local/bin/go
        as_root ln -sfn "$go_dir/bin/gofmt" /usr/local/bin/gofmt
    fi
    if ! command -v gomobile >/dev/null || ! command -v gobind >/dev/null; then
        echo 'Installing gomobile'
        go install "golang.org/x/mobile/cmd/gomobile@$GOMOBILE_VERSION" "golang.org/x/mobile/cmd/gobind@$GOMOBILE_VERSION" </dev/null
        bin="$(go env GOBIN)"
        bin="${bin:-$(go env GOPATH)/bin}"
        for tool in gomobile gobind; do
            command -v "$tool" >/dev/null || as_root ln -sfn "$bin/$tool" "/usr/local/bin/$tool"
        done
    fi
}

install_nfpm() {
    local bin
    if command -v nfpm >/dev/null; then
        return
    fi
    printf 'Installing nfpm %s\n' "$NFPM_VERSION"
    go install "github.com/goreleaser/nfpm/v2/cmd/nfpm@$NFPM_VERSION" </dev/null
    bin="$(go env GOBIN)"
    bin="${bin:-$(go env GOPATH)/bin}"
    command -v nfpm >/dev/null || as_root ln -sfn "$bin/nfpm" /usr/local/bin/nfpm
}

install_rust() {
    local work="$1"
    export PATH="$HOME/.cargo/bin:$PATH"
    if cargo fmt --version >/dev/null 2>&1 && cargo clippy --version >/dev/null 2>&1; then
        return
    fi
    if command -v rustup >/dev/null; then
        rustup component add rustfmt clippy </dev/null
        return
    fi
    echo 'Installing Rust stable'
    fetch "https://static.rust-lang.org/rustup/archive/$RUSTUP_VERSION/x86_64-unknown-linux-gnu/rustup-init" "$work/rustup-init"
    echo "$RUSTUP_SHA256  $work/rustup-init" | sha256sum -c --quiet -
    chmod +x "$work/rustup-init"
    "$work/rustup-init" -y -q --no-modify-path --profile minimal -c rustfmt -c clippy </dev/null >/dev/null
}

report() {
    local project_root="$1"
    local sdk="$2"
    local free_gb
    printf 'JDK: %s\nAndroid SDK: %s\n' "$(find_jdk)" "$sdk"
    go version
    cargo --version
    if [[ ! -f "$project_root/.env" ]]; then
        printf 'Not set up yet: %s (the app has no server settings without it)\n' "$project_root/.env"
    fi
    if [[ ! -f "$project_root/androidApp/keystore.properties" ]]; then
        printf 'Needed for release APKs and ./dev all: %s and its keystore\n' "$project_root/androidApp/keystore.properties"
    fi
    free_gb="$(df -BG --output=avail "$HOME" | tail -n 1 | tr -dc '0-9')"
    if [[ "$free_gb" -lt 15 ]]; then
        printf 'Low disk space: %s GB free. Desktop builds can use 10 GB.\n' "$free_gb"
    fi
    echo 'Provisioning finished.'
}

main() {
    local project_root="${1:?project path is required}"
    local sdk="${ANDROID_HOME:-$HOME/Android/Sdk}"
    if [[ "$(uname -m)" != x86_64 ]]; then
        printf 'Android build tools need an x86_64 machine, this one is %s.\n' "$(uname -m)" >&2
        exit 1
    fi
    work="$(mktemp -d "$HOME/.provision.XXXXXX")"
    trap 'rm -rf "$work"' EXIT
    prepare_machine 20 "$HOME/go-$GO_VERSION"
    install_system_packages "$work"
    ensure_swap
    JAVA_HOME="$(find_jdk)"
    export JAVA_HOME
    export PATH="$JAVA_HOME/bin:$PATH"
    install_android_sdk "$work" "$sdk"
    install_go "$work"
    install_nfpm
    install_rust "$work"
    report "$project_root" "$sdk"
}

main "$@"
