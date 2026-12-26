# Tipot desktop

## Install

Build the packages from the repository root. This needs Go, Rust, and [`nfpm`](https://nfpm.goreleaser.com):

```bash
rm -rf build/packages
bash desktop/packaging/build-packages.sh
```

Install the one for your system:

```bash
sudo pacman -U build/packages/tipot-desktop-*.pkg.tar.zst   # Arch, Omarchy
sudo apt install ./build/packages/tipot-desktop_*.deb       # Debian, Ubuntu
sudo dnf install ./build/packages/tipot-desktop-*.rpm       # Fedora
```

The package includes the app and the core.

## Turn on sync

Put your server settings in `~/.config/tipot/.env`, then restart Tipot. Without them, notes stay on this device.

```
SUPABASE_URL=https://your-project.supabase.co
SUPABASE_KEY=your-publishable-key
```

Usage: [docs/DESKTOP.md](../docs/DESKTOP.md)
