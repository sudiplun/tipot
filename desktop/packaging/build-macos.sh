#!/bin/bash
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
version=${VERSION_NAME:-$(sed -n 's/^version = "\(.*\)"/\1/p' "$root/desktop/Cargo.toml" | head -1)}
out=$root/build/packages
stage=$root/build/macos-stage
app=$stage/Tipot.app
iconset=$root/build/tipot.iconset
export MACOSX_DEPLOYMENT_TARGET=12.0

rm -rf "$stage" "$iconset"
mkdir -p "$app/Contents/MacOS" "$app/Contents/Resources" "$iconset" "$out"

(cd "$root/desktop" && cargo build --release --locked --target aarch64-apple-darwin --target x86_64-apple-darwin)
for arch in arm64 amd64; do
  (cd "$root/go-core" && CGO_ENABLED=0 GOOS=darwin GOARCH=$arch go build -trimpath -ldflags "-s -w" -o "$root/build/tipot-core-$arch" ./cmd/tipot-core)
done
lipo -create -output "$app/Contents/MacOS/tipot-desktop" \
  "$root/desktop/target/aarch64-apple-darwin/release/tipot-desktop" \
  "$root/desktop/target/x86_64-apple-darwin/release/tipot-desktop"
lipo -create -output "$app/Contents/MacOS/tipot-core" "$root/build/tipot-core-arm64" "$root/build/tipot-core-amd64"

for size in 16 32 128 256 512; do
  sips -s format png -z "$size" "$size" "$root/app_icon.png" --out "$iconset/icon_${size}x${size}.png" > /dev/null
  sips -s format png -z "$((size * 2))" "$((size * 2))" "$root/app_icon.png" --out "$iconset/icon_${size}x${size}@2x.png" > /dev/null
done
iconutil --convert icns --output "$app/Contents/Resources/tipot.icns" "$iconset"
sed "s/VERSION/$version/" "$root/desktop/packaging/macos/Info.plist" > "$app/Contents/Info.plist"
plutil -lint "$app/Contents/Info.plist"

codesign --force --sign - "$app/Contents/MacOS/tipot-core"
codesign --force --sign - "$app"
codesign --verify --deep --strict "$app"

ln -s /Applications "$stage/Applications"
hdiutil create -volname Tipot -srcfolder "$stage" -format UDZO -ov "$out/Tipot-desktop-macos-universal-v$version.dmg"
ls -l "$out"
