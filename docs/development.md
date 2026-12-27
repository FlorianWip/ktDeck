# Development

## Source layout

| Directory | Responsibility |
| --- | --- |
| `src/commonMain/kotlin` | Platform-independent application logic |
| `src/commonTest/kotlin` | Tests for code shared between Kotlin targets |
| `src/jvmMain/kotlin` | Compose desktop UI, platform file and connection integration, and workspace persistence |
| `src/jvmMain/resources` | Application logo, icon font and their accompanying notices |
| `packaging` | Native app icons for macOS and Windows |

Compose renders the desktop interface. The desktop target performs network and file I/O in background workers. Each SFTP pane serializes operations on its main SFTP session, including remote editor reads and writes. File transfers can open additional authenticated sessions and share application-wide concurrency and payload rate limits. Editor documents retain their originating session when moved between panes.

Connection profiles and layout snapshots use Java Properties. Workspace layout tracks pane IDs and normalized rectangle boundaries separately from the visible Compose panes. The app persists local editor paths and the last-used connection profile so it can restore a workspace and reconnect on request.

The desktop interface loads its German and English catalogs from `src/jvmMain/resources/de/florianwip/ktdeck/i18n/`. Add each visible label or app-defined message to both catalogs and reference it by `TextId`. Use numbered placeholders such as `{0}` for values that stay editable or come from a file, connection profile or server. The JVM catalog tests check that both languages cover the same keys and placeholders.

## Build and package

Use JDK 25 and the Gradle 9.2.1 Wrapper. These commands apply to macOS and Linux. On Windows, replace `./gradlew` with `./gradlew.bat`.

```sh
./gradlew build
./gradlew jvmTest
./gradlew run
./gradlew packageApp
```

The `packageApp` task runs Compose Desktop’s `createDistributable` task. It uses `jpackage` to build an app image under `build/compose/binaries/main/app` for the host OS and architecture. Use a graphical session on each platform to check the packaged application.

Run `./gradlew jsNodeTest` to exercise shared code on the JavaScript target. Kotlin Multiplatform manages the Node.js runtime for this task. GitHub Actions runs the desktop tests and archives an app image on macOS, Windows and Linux. A separate job runs the JavaScript tests. [Build workflow](../.github/workflows/build.yml)

The [release guide](release.md) covers native installers, license inventories, sources, signatures and release drafts.

## Live preview on macOS

Run `./scripts/dev-macos.command` from the repository root. The script starts **ktDeck Dev** with session data in `build/dev/data` and rebuilds when source files change. A successful build restarts the preview. If a build fails, the last preview stays open. Press `Ctrl+C` in the terminal to stop watching and close the preview.

ktDeck Dev shows the current release notes on every launch. The watcher rebuilds the preview when you edit `CHANGELOG.md`.

## Desktop checklist

Use an [isolated data directory](data-and-migration.md#development-and-test-data), an SSH server you control and sample files. A YAML document with comments, nested keys and a Unicode character is enough for the editor and transfer checks.

| Area | Check |
| --- | --- |
| Launch and appearance | Start the app image, check its logo and switch between light and dark modes. Resize the SFTP browser and check that both side-by-side and single-side navigation remain usable. |
| Layout and session | Create and rename tabs, split panes in both directions, resize and merge compatible neighbors. Save one workspace in Settings, open a local document, quit and restart with the same data directory. Try opening the saved workspace, continuing the last session and starting empty. Check the restored tabs, pane sizes, theme and local files. |
| Authentication | Connect to the test server with password and private-key profiles where enabled. Verify first-use confirmation using the server's fingerprint, and verify that changing the server key is reported on reconnect. Exercise the standard SFTP subsystem and any authorized custom SFTP command separately. |
| Transfers | Upload and download files via the toolbar, clipboard and drag and drop. Verify a drop on a folder goes to that folder and a duplicate target produces an error without changing the existing file. Check the transfer list. |
| Terminals | Open both a local terminal and a remote SSH shell. Check input, output, resize and disconnect. Restart the app and confirm that the local terminal starts and SSH waits for a new sign-in. |
| Editor | Open local and remote documents. Move a modified document to another pane and check undo, indentation and highlighting. Save, then modify a second document externally while it is open and verify the editor reports a conflict. |
| Migration | Copy saved settings, profiles and workspace files into an isolated ktDeck data directory and restart. Verify profile associations, restored editor tabs and that remote panes can connect to their expected hosts. |
