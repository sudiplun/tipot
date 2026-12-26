# Tipot core

The desktop package already includes the core. To install only the core, run this from `go-core/`:

```bash
go build -o ~/.local/bin/tipot-core ./cmd/tipot-core
tipot-core socket
```

For sync, set up `~/.config/tipot/.env` as in [desktop/README.md](../desktop/README.md#turn-on-sync).

Reference: [docs/GO_CORE.md](../docs/GO_CORE.md)
