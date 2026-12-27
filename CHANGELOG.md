# Changelog

## 26.1.1

### Added

- Rebuild images from Compose files and Dockerfiles on the connected Docker host. Use known Compose project paths, build without cache, or refresh base images.
- Show release notes on the first launch after an update. Open the full changelog from **Settings → Updates**.

### Fixed

- Send Tab to local and SSH terminals so shell completion works.
- Close ktDeck after the update installer opens successfully so the installed app can be replaced.

## 26.1.0

### Added

- Connect to Docker hosts over SSH from a workspace pane or a saved connection profile. See running and stopped containers, including the image and status of each Compose project member.
- Start, stop and restart individual containers, a selection of containers or the eligible containers in a Compose project. Re-pull their configured images on demand.
- Browse and re-pull Docker images by their installed version tags. See how many containers use each image, including stopped containers.
- Filter for unused images and remove selected entries with one confirmation. ktDeck rechecks usage before removing each entry.

## 26.0.1

### Added

- Check GitHub for new ktDeck releases at startup or manually under **Settings → Updates**. You can turn off the startup check. When you choose to update, ktDeck downloads the installer for supported platforms, verifies its SHA-256 checksum and opens it for installation.
- Double-click a saved SSH or SFTP target to start connecting. If a password is required, the dialog focuses the password field.

### Fixed

- Restored typing in local terminals and SSH shells. New sessions in the active pane receive keyboard focus when they open.

## 26.0.0

- Desktop workspace with resizable SSH, SFTP, local terminal and editor panes.
- Saved connection targets, workspace presets, last-session recovery and window placement restoration.
- Parallel SFTP transfers, adjustable upload and download limits, progress, keyboard shortcuts and drag and drop.
- Tabbed text editor for local and remote files, with syntax highlighting and save conflict detection.
- English and German interface, light and dark themes, and ZIP import and export for configuration data.
- About dialog with the app and Java runtime versions, runtime library inventory and offline license texts.
