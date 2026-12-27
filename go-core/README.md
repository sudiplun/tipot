# Tipot core

The desktop package already includes the core, and releases do not offer it on its own. To use only the core, build it with Go 1.27 or later:

```bash
git clone https://github.com/sudiplun/tipot
cd tipot/go-core
go build -o ~/.local/bin/tipot-core ./cmd/tipot-core
tipot-core socket
```

To build it for another system, set `GOOS` (`linux`, `darwin` or `windows`) and `GOARCH` (`amd64` or `arm64`):

```bash
CGO_ENABLED=0 GOOS=darwin GOARCH=arm64 go build -o tipot-core ./cmd/tipot-core
```

For sync, set up `~/.config/tipot/.env` as in [desktop/README.md](../desktop/README.md#turn-on-sync).

Reference: [docs/GO_CORE.md](../docs/GO_CORE.md)
