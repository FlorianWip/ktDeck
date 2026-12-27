# ktDeck

<img src="src/jvmMain/resources/de/florianwip/ktdeck/icons/app.png" alt="ktDeck logo" width="96">

ktDeck is a desktop workspace for SFTP, SSH, remote Docker, local terminals and text editing on macOS, Windows and Linux.

- Arrange up to 64 panes per tab. Split, resize and merge panes, switch between light and dark themes, and choose a saved workspace, the last session or an empty workspace at startup.
- Save connection profiles and sign in with a password or private key. Use the standard SFTP subsystem or a configured server command.
- Browse local and remote directories side by side and copy files using transfer actions, the clipboard or drag and drop. Check progress and errors in the transfer list.
- Open local and remote files in a tabbed UTF-8 editor with syntax highlighting, automatic indentation and conflict detection on save.
- Work in interactive SSH shells and local terminals directly in the workspace.
- Manage Docker over SSH. Start, stop and restart containers, rebuild images from Compose files and Dockerfiles on the host, and identify unused images for cleanup.

## Screenshots

![Dark ktDeck workspace with side-by-side SFTP file browsers, a YAML editor and an SSH shell](docs/screenshots/workspace.png)

| Saved connection profiles | Parallel SFTP transfers |
| --- | --- |
| [![SFTP connection dialog with saved profiles and connection fields](docs/screenshots/connection-dialog.png)](docs/screenshots/connection-dialog.png) | [![SFTP transfer queue showing two active uploads and a completed transfer](docs/screenshots/sftp-transfers.png)](docs/screenshots/sftp-transfers.png) |

## Install

Choose a macOS DMG for Apple Silicon or Intel, a Windows x64 MSI, or a Linux x64 DEB from [GitHub Releases](https://github.com/FlorianWip/ktDeck/releases). The installers bundle Java 25 so ktDeck is ready to run after installation. Each release includes SHA-256 checksums and a platform-specific archive of library versions and licenses.

On macOS open the DMG and drag ktDeck to Applications. On Windows run the MSI. On a compatible Debian or Ubuntu system install the downloaded package with `sudo apt install ./ktDeck-<version>-linux-x64.deb`, substituting the actual file name.

Open **Settings → About ktDeck** to see the running version, Java version and license texts.

Use **Settings → Updates** to check for published versions or switch off the check on startup. When you choose to install an update, ktDeck downloads the installer for your platform, verifies its SHA-256 checksum and opens it. On macOS, drag the app from the mounted disk image to Applications to finish the update.

## Build from source

From the repository root, use a JDK 25 with `JAVA_HOME` pointing to it. The Gradle Wrapper downloads the build dependencies on the first run.

| Action | macOS and Linux | Windows PowerShell |
| --- | --- | --- |
| Start ktDeck | `./gradlew run` | `./gradlew.bat run` |
| Build and test | `./gradlew build` | `./gradlew.bat build` |
| Build a desktop app image | `./gradlew packageApp` | `./gradlew.bat packageApp` |
| Build the native installer | `./gradlew packageDistributionForCurrentOS` | `./gradlew.bat packageDistributionForCurrentOS` |

The app image under `build/compose/binaries/main/app` includes a Java runtime. Build it on the target operating system and architecture.

ktDeck uses Kotlin Multiplatform for shared application logic and a JVM desktop target. The desktop UI uses Compose Multiplatform and integrates Apache MINA SSHD, JediTerm and Pty4J.

## Documentation

- [German user guide](docs/bedienung.md)
- [Data locations and migration](docs/data-and-migration.md)
- [Architecture and manual verification](docs/development.md)
- [Packaging and releases](docs/release.md)
- [Privacy and local data](docs/privacy.md) · [Datenschutz](docs/datenschutz.md)
- [Changelog](CHANGELOG.md)
- [Contributing](CONTRIBUTING.md)

## License

ktDeck is available under the [Apache License 2.0](LICENSE). Bundled components retain their own licenses. [Project notice](NOTICE) · [Third-party notices](THIRD_PARTY_NOTICES.md)
