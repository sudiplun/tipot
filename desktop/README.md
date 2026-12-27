# Tipot desktop

## Install

Download the package for your system from the [latest release](https://github.com/sudiplun/tipot/releases/latest). The file name ends with the version. The package includes the app and the core.

### Linux

Install it from the download folder:

```bash
sudo pacman -U ./Tipot-desktop-x86_64*.pkg.tar.zst   # Arch, Omarchy
sudo apt install ./Tipot-desktop-x86_64*.deb         # Debian, Ubuntu
sudo dnf install ./Tipot-desktop-x86_64*.rpm         # Fedora
```

### macOS

Needs macOS 12 or later, on Apple or Intel processors. Open `Tipot-desktop-macos-universal` and drag Tipot to Applications.

The app is not signed by Apple yet, so macOS blocks the first start. Open System Settings, Privacy & Security, and choose **Open Anyway**.

### Windows

Needs 64-bit Windows 10 or later. Run `Tipot-desktop-windows-x86_64`. It installs for your user and does not need an administrator.

The installer is not signed yet, so Windows may show "Windows protected your PC". Choose **More info**, then **Run anyway**.

## Turn on sync

Put your server settings in this file, then restart Tipot. Without them, notes stay on this device.

| System | File |
|---|---|
| Linux | `~/.config/tipot/.env` |
| macOS | `~/Library/Application Support/tipot/.env` |
| Windows | `%AppData%\tipot\.env` |

```
SUPABASE_URL=https://your-project.supabase.co
SUPABASE_KEY=your-publishable-key
```

Usage: [docs/DESKTOP.md](../docs/DESKTOP.md)
