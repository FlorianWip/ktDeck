# Privacy and local data

ktDeck runs on your desktop and connects directly to the hosts you select. The app has no analytics, crash-reporting service or account backend. Links in ktDeck open in your default browser. The browser and the destination service handle those visits.

## Connections

SSH and SFTP send connection and authentication data to the selected host as required by the protocol. Shell commands and file transfers go to that host. Its operator may log connection activity and store files you upload. The app keeps connection passwords and key passphrases in memory for authentication. Private keys remain in their files.

The Docker pane sends inventory requests, container lifecycle commands and image build, pull or removal requests over SSH to the selected host. For builds, ktDeck sends the selected file paths and options. The host pulls images from the configured registry.

## Updates

The update check contacts the public ktDeck Releases page on GitHub over HTTPS. You can turn the startup check off in Settings. When you choose to install an update, ktDeck downloads the installer and checksum from GitHub and temporarily stores the installer on your device.

## Local data

Settings, connection targets, trusted host fingerprints, saved workspaces, the last session and window placement live in the per-user configuration directory. Workspaces can include local and remote paths. Transferred files and editor saves go to the locations you choose. To remove the configuration, close ktDeck and delete its configuration directory.

Configuration exports are ZIP files without built-in encryption. They contain preferences, profiles, trusted host fingerprints and workspace data. Passwords, private keys and window placement stay outside the export. Handle exported files as you would other backups containing hostnames, usernames and paths.

See [Data locations and migration](data-and-migration.md) for directory paths and the list of configuration files. GitHub handles visits and downloads from the project repository under its own [privacy statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement).
