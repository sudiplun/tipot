# Tipot desktop

## Install

Download the package for your system. The links always give the latest release:

- Arch, Omarchy: [Tipot-desktop-x86_64.pkg.tar.zst](https://github.com/sudiplun/tipot/releases/latest/download/Tipot-desktop-x86_64.pkg.tar.zst)
- Debian, Ubuntu: [Tipot-desktop-x86_64.deb](https://github.com/sudiplun/tipot/releases/latest/download/Tipot-desktop-x86_64.deb)
- Fedora: [Tipot-desktop-x86_64.rpm](https://github.com/sudiplun/tipot/releases/latest/download/Tipot-desktop-x86_64.rpm)

Then install it from the download folder:

```bash
sudo pacman -U ./Tipot-desktop-x86_64.pkg.tar.zst   # Arch, Omarchy
sudo apt install ./Tipot-desktop-x86_64.deb         # Debian, Ubuntu
sudo dnf install ./Tipot-desktop-x86_64.rpm         # Fedora
```

The package includes the app and the core.

## Turn on sync

Put your server settings in `~/.config/tipot/.env`, then restart Tipot. Without them, notes stay on this device.

```
SUPABASE_URL=https://your-project.supabase.co
SUPABASE_KEY=your-publishable-key
```

Usage: [docs/DESKTOP.md](../docs/DESKTOP.md)
