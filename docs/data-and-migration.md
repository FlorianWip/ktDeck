# Data locations and migration

ktDeck stores the color scheme, connection profiles, trusted host fingerprints, the last session and saved workspaces in a per-user configuration directory.

| Platform | Default location |
| --- | --- |
| macOS | `~/Library/Application Support/ktDeck` |
| Windows | `%APPDATA%\ktDeck`, or `%USERPROFILE%\AppData\Roaming\ktDeck` if `APPDATA` is unset |
| Linux | `$XDG_CONFIG_HOME/ktdeck`, or `~/.config/ktdeck` if `XDG_CONFIG_HOME` is unset |

Set the Java system property `ktdeck.dataDir` to use an explicit directory.

| File | Contents |
| --- | --- |
| `appearance.properties` | Interface, startup, updates, session, file browser, typography, and SFTP transfer preferences |
| `profiles.properties` | Profile IDs, names, hosts, ports, usernames, optional key paths and SFTP commands |
| `hosts.properties` | Previously accepted SHA-256 host fingerprints keyed by host and port |
| `workspace.properties` | Last session with tab IDs and names, selected tab, pane layout and modes, profile references, directory paths and local editor tabs |
| `workspaces.properties` | Saved copies of individual workspaces, updated by tab ID |
| `window.properties` | Local window position, normal window size and last placement, including fullscreen or maximized |
| `release.properties` | Latest version recorded for startup changelog notifications |

Passwords and passphrases are entered at sign-in. Private key files stay at their configured paths. Shell processes, active connections, transfer history and unsaved editor buffers are held in memory.

Use **Settings → Configuration** to export or import a ZIP backup of the current session, saved workspaces, preferences, connection profiles and trusted host fingerprints. When a backup includes a session, importing it after confirmation opens that session in ktDeck.

Window placement is stored locally for the monitor layout of that installation. The macOS development watcher keeps its own window state in `build/dev/data` across preview restarts.

## Migrate an existing workspace

ktDeck uses Java Properties for local data. Copy only the files for the data you want to migrate from an existing data directory or backup.

1. Save any open documents and close ktDeck.
2. Locate the source data directory or backup.
3. Back up any existing ktDeck data. Copy the desired `.properties` files into the ktDeck data directory. Copy `profiles.properties` with `workspace.properties` to retain saved pane-to-profile associations.
4. Either copy `hosts.properties` from a trusted source you control or confirm your servers' fingerprints anew at the next sign-in.
5. Start ktDeck. If the machine or operating system changed, update local paths and select the correct private key files.

The older single-file editor session field is still accepted. Older tab names in the default `Arbeitsbereich N` format are displayed in the current language. Remote editor documents can be opened again after reconnecting to their server.

## Development and test data

Start ktDeck with an isolated data directory. From the project root on macOS or Linux:

```sh
ktdeck_test_dir="$(mktemp -d)"
JAVA_TOOL_OPTIONS="-Dktdeck.dataDir=$ktdeck_test_dir" ./gradlew run
```

On Windows PowerShell:

```powershell
$ktDeckTestDir = (New-Item -ItemType Directory -Path (Join-Path ([System.IO.Path]::GetTempPath()) ([guid]::NewGuid().ToString()))).FullName
$previousJavaOptions = $env:JAVA_TOOL_OPTIONS
try {
    $env:JAVA_TOOL_OPTIONS = '-Dktdeck.dataDir="' + $ktDeckTestDir + '"'
    ./gradlew.bat run
} finally {
    $env:JAVA_TOOL_OPTIONS = $previousJavaOptions
}
```
