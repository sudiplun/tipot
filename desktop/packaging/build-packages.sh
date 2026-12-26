#!/bin/bash
set -eu
root=$(cd "$(dirname "$0")/../.." && pwd)
out=${1:-$root/build/packages}
stage=$root/build/package-stage
version=${VERSION_NAME:-$(sed -n 's/^version = "\(.*\)"/\1/p' "$root/desktop/Cargo.toml" | head -1)}
if [ -z "$version" ]; then
  echo "No version in desktop/Cargo.toml" >&2
  exit 1
fi

(cd "$root/go-core" && go build -o "$root/build/tipot-core" ./cmd/tipot-core)
(cd "$root/desktop" && cargo build --release)

rm -rf "$stage"
mkdir -p "$stage" "$out"
install -m 0755 "$root/desktop/target/release/tipot-desktop" "$stage/tipot-desktop"
install -m 0755 "$root/build/tipot-core" "$stage/tipot-core"
install -m 0755 "$root/desktop/packaging/tipot-service" "$stage/tipot-service"
install -m 0644 "$root/desktop/packaging/tipot.service" "$stage/tipot.service"
install -m 0644 "$root/desktop/packaging/tipot-desktop.desktop" "$stage/tipot-desktop.desktop"
install -m 0644 "$root/desktop/packaging/tipot-icon.svg" "$stage/tipot.svg"

cd "$root"
sed "s/^version: .*/version: \"$version\"/" desktop/packaging/nfpm.yaml > build/nfpm.yaml

for packager in deb rpm archlinux; do
  nfpm package --config build/nfpm.yaml --packager "$packager" --target "$out"
done

ls -l "$out"
