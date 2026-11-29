# Cubic Music Desktop: installation and everyday use

Cubic Music Desktop is available for 64-bit Linux and Windows. The latest release includes a JSON update feed; the app checks it when it starts and verifies downloaded updates with SHA-256 before opening the installer or replacing a portable copy.

## Download

Open the [latest desktop release](https://github.com/cybruGhost/DESKTOP-CUBIC-MUSIC/releases/latest) and choose one package for your system:

| System | Recommended package | Other package |
|---|---|---|
| Ubuntu, Debian, Linux Mint | `cubicmusic_VERSION_amd64.deb` | `CubicMusic-VERSION-linux-x64.tar.gz` portable copy |
| Fedora, openSUSE, other RPM Linux | `cubicmusic-VERSION-1.x86_64.rpm` | Portable `.tar.gz` |
| Windows 10/11, 64-bit | `CubicMusic-VERSION.exe` installer | `.msi` installer or portable `.zip` |

Replace `VERSION` with the version shown on the release page. The portable packages include a Java runtime. Linux packages still need the system graphics and audio libraries available on the distribution.

## Ubuntu and Debian

### Install the DEB

1. Download the `.deb` package from the release page.
2. Double-click it and choose **Install** in the software installer.
3. Open **Cubic Music** from the Applications menu.

If your desktop does not offer an installer when you double-click the file, open Terminal in the download folder and run:

```bash
sudo apt install ./cubicmusic_VERSION_amd64.deb
```

### Run the portable copy

1. Extract `CubicMusic-VERSION-linux-x64.tar.gz` to a folder you own, such as `~/Applications`.
2. Open the extracted `CubicMusic` folder, then open `bin`.
3. Double-click `CubicMusic`. If the file manager asks, allow it to run as a program.

Portable updates are downloaded, checksum-checked, and applied after Cubic Music closes. The app then reopens with the new version. A DEB installation opens the downloaded package in the system software installer so you can approve installation.

## Fedora and other RPM Linux

1. Download the `.rpm` package from the release page.
2. Open it with your software installer and confirm installation.
3. Find and launch **Cubic Music** from the Applications menu.

If your distribution does not provide a graphical RPM installer, use its package manager. For Fedora, run `sudo dnf install ./cubicmusic-VERSION-1.x86_64.rpm` from the download folder. The portable `.tar.gz` is available for other x86_64 Linux distributions.

## Windows 10 and 11

### Install with the EXE or MSI

1. Download `CubicMusic-VERSION.exe` or `CubicMusic-VERSION.msi` from the release page.
2. Double-click the installer and follow its prompts.
3. Start **Cubic Music** from the Start menu.

### Run the portable ZIP

1. Extract `CubicMusic-VERSION-windows-x64.zip` to a folder you can write to, such as `%LOCALAPPDATA%\Programs\CubicMusic`.
2. Open the extracted `CubicMusic` folder and double-click `CubicMusic.exe`.

The portable app downloads and verifies a replacement ZIP, closes, updates its app folder, and starts again. An EXE/MSI installation opens the matching installer so Windows can apply the update.

## Automatic updates

The desktop app checks the release `update.json` feed at startup. Open **Profile → Desktop updates** to see the installed/latest versions. Select **Check again** to refresh the feed, or **Update now** to download the matching Linux or Windows package. The updater verifies the package checksum before it starts the OS installer or replaces a writable portable installation. If the installer opens, follow its prompts and reopen Cubic Music when it finishes.

If automatic checking is unavailable, open the [latest release page](https://github.com/cybruGhost/DESKTOP-CUBIC-MUSIC/releases/latest), download the package for your operating system, and install it using the steps above. The downloaded installer remains in `~/.cache/CubicMusic/updates` on Linux or `%USERPROFILE%\.cache\CubicMusic\updates` on Windows.

## Library, downloads, and playback

- **Library** lists tracks saved on this computer. Use the download icon on a track to keep it offline.
- **Downloaded** lists media files in the Cubic Music downloads folder. Removing a file clears its downloaded indicator in the Library.
- **Remove from library** removes that track and its downloaded copy after confirmation.
- Download state refreshes while the app is open, including when files are changed in the file manager.
- Downloaded audio is played from its local file first; if that file cannot play and the network is available, Cubic Music tries the online stream.

The desktop download folder is `~/Music/Cubic Music/Downloads` on Linux and `%USERPROFILE%\Music\Cubic Music\Downloads` on Windows. Profile and library metadata are stored locally on the same computer.

## Window and mini-player controls

- Use your desktop's regular window controls to minimize, maximize, restore, or close the main window.
- Select the picture-in-picture button in the top bar to open the compact mini-player.
- Select the open-square button in the mini-player to restore the main window.
- Select the minus button to minimize the mini-player to the taskbar or dock.

The mini-player stays above other windows while it is open. Its play/pause, next, and seek controls continue to use the same playback session as the main window.

## Troubleshooting

- If a downloaded track was removed outside Cubic Music, wait briefly for the Library indicator to refresh or restart the app.
- If an update reports a checksum error, delete the partial update from the update cache and check again.
- Keep at least 1 GB of free disk space while installing desktop updates; release packages include the application runtime.
- Desktop packages are for 64-bit x86 systems. ARM Linux and ARM Windows are not currently included.
