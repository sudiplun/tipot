# Tipot for the Omarchy bar

Install the [desktop app](../../desktop/README.md) first. Then run this from the repository root:

```bash
mkdir -p ~/.config/omarchy/plugins/lun.tipot
cp -r omarchy-plugin/lun.tipot/. ~/.config/omarchy/plugins/lun.tipot/
omarchy restart shell
omarchy bar put lun.tipot --section right
```

Run the first three commands again to update.

The widget needs the core. Open Tipot, or start the core at every login:

```bash
tipot-service enable --now
```

Usage: [docs/OMARCHY_PLUGIN.md](../../docs/OMARCHY_PLUGIN.md)
