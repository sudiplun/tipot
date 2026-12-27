#!/bin/bash
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
export VERSION_NAME=${VERSION_NAME:-$(sed -n 's/^version = "\(.*\)"/\1/p' "$root/desktop/Cargo.toml" | head -1)}
iscc="/c/Program Files (x86)/Inno Setup 6/ISCC.exe"
if [ ! -x "$iscc" ]; then
  echo "Inno Setup 6 is not installed" >&2
  exit 1
fi

(cd "$root/go-core" && CGO_ENABLED=0 go build -trimpath -ldflags "-s -w" -o "$root/build/tipot-core.exe" ./cmd/tipot-core)
(cd "$root/desktop" && cargo build --release --locked)

"$iscc" "$(cygpath -w "$root/desktop/packaging/windows/tipot.iss")"
ls -l "$root/build/packages"
