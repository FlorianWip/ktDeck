# Datenschutz und lokale Daten

ktDeck läuft auf deinem Desktop und verbindet sich direkt mit den von dir ausgewählten Hosts. Die App hat keine Analysefunktion, keinen Dienst für Absturzberichte und keine Benutzerkonten. Links in ktDeck werden im Standardbrowser geöffnet. Der Browser und der jeweilige Dienst verarbeiten diese Aufrufe.

## Verbindungen

SSH und SFTP senden die für das Protokoll erforderlichen Verbindungs- und Anmeldedaten an den ausgewählten Host. Shell-Befehle und Dateiübertragungen gehen an diesen Host. Dessen Betreiber kann Verbindungen protokollieren und hochgeladene Dateien speichern. Die App hält Passwörter und Schlüssel-Passphrasen zur Anmeldung im Arbeitsspeicher. Private Schlüssel bleiben in ihren Dateien.

Die Docker-Ansicht liest den Bestand an Containern und Images per SSH vom ausgewählten Host. Befehle zum Starten, Stoppen und Neustarten sowie zum Bauen, Abrufen und Entfernen von Images gehen an diesen Host. Für Builds sendet ktDeck die ausgewählten Dateipfade und Optionen. Der Host ruft Images von der konfigurierten Registry ab.

## Updates

Die Update-Prüfung ruft die öffentliche Release-Seite von ktDeck auf GitHub per HTTPS ab. Die Prüfung beim Start kannst du in den Einstellungen ausschalten. Wenn du ein Update installierst, lädt ktDeck den Installer und dessen Prüfsumme von GitHub und legt den Installer vorübergehend auf deinem Gerät ab.

## Lokale Daten

Einstellungen, Verbindungsziele, vertrauenswürdige Host-Fingerabdrücke, gespeicherte Arbeitsbereiche, die letzte Sitzung und die Fensterposition liegen im Konfigurationsordner des Benutzers. Arbeitsbereiche können lokale und entfernte Pfade enthalten. Übertragene Dateien und gespeicherte Dokumente liegen an den von dir gewählten Orten. Um die Konfiguration zu löschen, beende ktDeck und lösche seinen Konfigurationsordner.

Konfigurationsexporte sind ZIP-Dateien ohne integrierte Verschlüsselung. Sie enthalten Einstellungen, Profile, Host-Fingerabdrücke und Arbeitsbereiche. Passwörter, private Schlüssel und die Fensterposition bleiben außerhalb des Exports. Behandle Exporte wie andere Sicherungen mit Hostnamen, Benutzernamen und Pfaden.

[Speicherorte und Migration](data-and-migration.md) listet die Ordner und Konfigurationsdateien auf. Für Aufrufe und Downloads aus dem Projekt-Repository gilt die [Datenschutzerklärung von GitHub](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement).
