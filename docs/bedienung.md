# ktDeck bedienen

## Version und Lizenzen

Unter **Einstellungen → Über ktDeck** findest du die Version von ktDeck und der Java-Laufzeit. **Bibliotheken und Lizenzen** zeigt die mitgelieferten Bibliotheken mit Versionsnummer und Lizenz. Öffne einen Eintrag, um die Lizenztexte zu lesen. Der Dialog enthält auch die [Datenschutzhinweise](datenschutz.md).

## Start und gespeicherte Arbeitsbereiche

Beim Start kannst du die **letzte Sitzung fortsetzen**, einen **gespeicherten Arbeitsbereich öffnen** oder mit einem **leeren Arbeitsbereich** beginnen. Die Startauswahl zeigt vorhandene Sitzungen und gespeicherte Arbeitsbereiche an.

ktDeck merkt sich Position, Größe und Vollbild- oder Maximiert-Zustand des Hauptfensters. Wenn ein verwendeter Monitor fehlt, öffnet sich das Fenster in einem sichtbaren Bereich.

Über das Diskettensymbol neben dem Stift oder **Einstellungen → Aktuellen Arbeitsbereich speichern** legst du den aktiven Tab mit seinem Fensterlayout für die Startauswahl ab. Der Namensdialog übernimmt den aktuellen Tabnamen als Vorschlag. Erneutes Speichern aktualisiert den gespeicherten Stand dieses Tabs. **Sitzung jetzt speichern** speichert alle offenen Tabs und ihre Anordnung für die Rückkehr zur letzten Sitzung.

Das Ordnersymbol neben der Diskette und **Einstellungen → Gespeicherten Arbeitsbereich öffnen** öffnen eine gespeicherte Anordnung in einem weiteren Tab der laufenden Sitzung.

## Arbeitsbereiche und Fenster

Wähle in einem leeren Arbeitsfenster **SFTP**, **SSH**, **Docker**, **Terminal** oder **Texteditor**. Das Plus in der Navigation legt einen weiteren Arbeitsbereich an. Mit dem Stift benennst du den aktuellen Tab um. Die Tab-Leiste erscheint ab zwei Arbeitsbereichen.

Teile ein Fenster mit **Nach rechts teilen** oder **Nach unten teilen**. Ziehe zwischen zwei Fenstern, um ihre Größe zu ändern. Unter **⋯ → Zusammenführen** kannst du angrenzende Fenster zu einer rechteckigen Fläche verbinden. Das Fenster, aus dessen Menü du die Aktion startest, behält seinen Inhalt. Das **×** schließt ein Rasterfenster.

ktDeck speichert die Tab-Namen, Rasteranordnung, Fenstermodi, zugehörigen Ziele, zuletzt verwendeten Ordner und lokalen Editor-Dateien. Beim Wiederherstellen öffnen sich lokale Terminals und Editor-Dateien. SSH, SFTP und Docker warten auf deine Anmeldung. Unter **Einstellungen** kannst du das Farbschema wechseln.

## Einstellungen

- **Darstellung** stellt die Oberfläche auf Deutsch oder Englisch und das Farbschema auf Hell oder Dunkel. Für beides kannst du die Systemeinstellung verwenden. ktDeck verwendet Englisch, wenn die Systemsprache weder Deutsch noch Englisch ist.
- **Updates** prüft beim Start, ob auf GitHub eine neuere Version veröffentlicht ist. Du kannst die Startprüfung ausschalten und jederzeit manuell suchen. **Installer öffnen und ktDeck beenden** lädt den Installer herunter und prüft dessen SHA-256-Prüfsumme. ktDeck fragt bei offenen Sitzungen oder ungespeicherten Änderungen vor dem Öffnen nach und beendet sich, sobald der Installer geöffnet wurde. Auf macOS ziehst du ktDeck aus dem geöffneten Disk-Image in den Programme-Ordner.
- Beim ersten Start nach einem Update zeigt ktDeck die Änderungen der installierten Version. Unter **Einstellungen → Updates → Änderungsverlauf** kannst du den vollständigen Verlauf jederzeit öffnen.
- **Start und Sitzung** steuert die Startauswahl. Du kannst direkt die letzte Sitzung fortsetzen oder leer starten. Schalte das automatische Speichern aus, wenn du den Sitzungsstand nur über **Sitzung jetzt speichern** aktualisieren möchtest.
- **Dateien und Text** bietet eine Vorgabe für versteckte Dateien in SFTP und getrennte Schriftgrößen für den Texteditor und die Terminals. Im Menü der SFTP-Dateiliste kannst du versteckte Dateien pro Fenster ein- und ausblenden.
- **SFTP-Übertragungen** steuert die Anzahl gleichzeitiger Dateiübertragungen und die separaten Gesamtlimits für Uploads und Downloads. Der Standard sind zehn parallele Übertragungen. `0 KiB/s` bedeutet unbegrenzt. Hier stellst du auch ein, ob Ordner-Uploads versteckte Einträge einschließen und ob das Übertragungsfenster automatisch aufgehen soll.
- **Konfiguration** exportiert eine ZIP-Sicherung und importiert sie nach Bestätigung. Sie enthält Einstellungen, Verbindungsziele, vertrauenswürdige Server-Fingerabdrücke, gespeicherte Arbeitsbereiche und die aktuelle Sitzung. Pfade zu privaten Schlüsseln bleiben Teil des Profils. Die Schlüsseldateien und Anmeldegeheimnisse gehören nicht zur Sicherung.

## Ziele und Anmeldung

Lege unter **Verbindungsziele → Neues Ziel** ein Profil mit Host, Port und Benutzername an. Die Schaltflächen **SSH** und **SFTP** öffnen den Verbindungsdialog. Im getrennten Arbeitsfenster startest du ihn mit **Server verbinden** oder dem Kettensymbol. Wähle in der Seitenleiste ein gespeichertes Ziel, um das Formular daneben zu befüllen, oder **Neue Verbindung** für freie Eingaben. Ein Doppelklick auf ein gespeichertes Ziel startet die Anmeldung. Falls noch ein Passwort nötig ist, springt der Fokus in das Passwortfeld. Ohne gespeicherte Ziele ist nur das Formular sichtbar. Du kannst dich mit einem Passwort oder mit einem privaten SSH-Schlüssel anmelden. Die Schlüsselauswahl beginnt in `~/.ssh`, falls der Ordner existiert.

Klicke in der Profilübersicht auf **Verbindungsziel duplizieren**, um ein bestehendes Profil als Vorlage zu verwenden. Die Kopie übernimmt Host, Port, Benutzername und gegebenenfalls Schlüsselpfad und SFTP-Befehl. Passe die Angaben im Formular an und speichere die Kopie als eigenes Ziel.

Vergleiche bei der ersten Verbindung den angezeigten SHA-256-Fingerabdruck mit dem Fingerabdruck deines Servers. ktDeck prüft den hinterlegten Fingerabdruck bei jeder späteren Verbindung. Passwörter und Passphrasen gibst du für die jeweilige Anmeldung ein. Das Profil speichert die Verbindungsdaten und gegebenenfalls den Dateipfad des Schlüssels.

Ein leeres Feld **SFTP-Befehl (optional)** verwendet das Standard-SFTP-Subsystem. Du kannst einen für deinen SSH-Login freigegebenen Serverbefehl angeben. Der Prozess muss SFTP über Standardein- und Standardausgabe sprechen und darf keine interaktive Eingabe verlangen.

## Docker über SSH

Öffne **Docker** in einem Arbeitsfenster oder über **Verbindungsziele**. Im Verbindungsdialog verwendest du dieselben gespeicherten SSH-Ziele und Anmeldeverfahren wie bei einer SSH-Shell. Der gewählte SSH-Benutzer braucht Zugriff auf die Docker-CLI und die Docker Engine des Servers.

- **Container** zeigt laufende und gestoppte Container mit ihrem Image und einem farbigen Status. **Compose-Projekte** zeigt diese Angaben für jeden Container eines Projekts.
- **Starten**, **Stoppen** und **Neu starten** wirken auf den ausgewählten Container oder die vorhandenen Container des ausgewählten Compose-Projekts. **Neu laden** aktualisiert die Liste.
- Markiere in **Container** oder **Compose-Projekte** mehrere Einträge über ihre Kontrollkästchen. In der Auswahlleiste kannst du sie gemeinsam starten, stoppen, neu starten oder ihre Images erneut herunterladen. Die Aktionen berücksichtigen den Status jedes Containers.
- **Erneut herunterladen** fragt die Registry bei jedem Pull nach den konfigurierten Referenzen. Docker verwendet bereits vorhandene, unveränderte Layer weiter. Damit ein Container ein aktualisiertes Image verwendet, muss Docker ihn neu erstellen. [Docker Pull](https://docs.docker.com/reference/cli/docker/image/pull/), [Docker Compose Up](https://docs.docker.com/reference/cli/docker/compose/up/)
- **Images** zeigt die auf dem Host vorhandenen Images, Versionstags und die Anzahl der Container, die das Image verwenden. Gestoppte Container zählen mit. Mit **Nur ungenutzte** filterst du die Liste für das Aufräumen.
- Markiere ungenutzte Einträge und wähle **Ausgewählte entfernen**. Die Bestätigung zeigt die betroffenen Referenzen. ktDeck prüft vor dem Entfernen erneut, ob ein Container das jeweilige Image verwendet. Bei mehreren Tags entfernt die Aktion den ausgewählten Tag. [Docker Image Remove](https://docs.docker.com/reference/cli/docker/image/rm/)

Öffne **Neu bauen** in der Docker-Kopfleiste. Gib für **Compose-Datei** die absoluten Pfade der Dateien auf dem SSH-Host ein. Ein vorhandenes Compose-Projekt kann seine bekannten Pfade und seinen Projektnamen vorschlagen. Der Host benötigt dafür das Docker-Compose-Plugin. [Docker Compose Build](https://docs.docker.com/reference/cli/docker/compose/build/)

Für **Dockerfile** gibst du den absoluten Dateipfad und den gewünschten Image-Namen ein, etwa `mein-image:test`. Der Ordner des Dockerfiles ist der Standard-Build-Kontext. Beide Build-Arten können ohne Cache oder mit erneuter Prüfung der Basis-Images ausgeführt werden. Nach dem Build lädt ktDeck die Übersicht neu. Container verwenden neu gebaute Images nach dem Neuerstellen. [Docker Build](https://docs.docker.com/reference/cli/docker/buildx/build/)

## Dateien übertragen

In breiten Fenstern stehen lokale Dateien links und Serverdateien rechts. In schmalen Fenstern wechselst du über das Rechner- oder Serversymbol. Die Serverkarte zeigt vor der Verbindung den Anmeldeeinstieg zwischen der Pfadleiste und dem Kartenfuß. Nach dem Verbinden zeigt der Kartenfuß den Ladestatus oder die Anzahl der Einträge im aktuellen Ordner. Öffne Ordner per Doppelklick oder gib einen Pfad in der Kopfleiste ein. **⋯** zeigt zusätzliche Aktionen bei wenig Platz.

Bekannte Dateitypen wie PDF, Bilder, Audio, Video, Archive, Quellcode, Konfigurationen und Tabellen haben in beiden Dateilisten eigene Symbole.

Markiere Dateien und klicke auf das Symbol zum Hoch- oder Herunterladen. Du kannst sie auch zwischen den Ansichten oder aus dem Dateimanager ziehen. Beim Ablegen auf einem Ordner kopiert ktDeck die Dateien in diesen Ordner. Alternativ kopierst du die Auswahl mit `⌘C` oder `Strg+C`, wechselst zum Zielordner und fügst sie mit `⌘V` oder `Strg+V` ein. Vorhandene Zieldateien bleiben erhalten. Fortschritt und Fehler stehen unter **Übertragungen**.

Markiere zum Hochladen auch ganze lokale Ordner. ktDeck legt ihre Unterordner einschließlich leerer Ordner auf dem Server an und überträgt die enthaltenen Dateien parallel. Symbolische Links innerhalb eines Ordners werden übersprungen. Zusätzliche Verbindungen werden bei Bedarf geöffnet und am Ende der Übertragung geschlossen. Wenn ein Server zusätzliche Verbindungen ablehnt, arbeitet ktDeck mit den verfügbaren Verbindungen weiter. **Übertragung abbrechen** stoppt die noch laufenden und wartenden Dateien. Bereits übertragene Dateien bleiben am Ziel.

Klicke in die Dateiliste, um ihre Tastenkürzel zu verwenden. `⌘A` oder `Strg+A` markiert die Einträge. `⌘⇧N` oder `Strg+Umschalt+N` legt einen Ordner an. `⌘Z` oder `Strg+Z` macht die letzte Ordnererstellung in der aktuellen Ansicht rückgängig, solange der Ordner leer und unverändert ist. `⌘R`, `Strg+R` oder `F5` lädt die Ansicht neu. Mit `⌘L` oder `Strg+L` wechselst du zur Pfadeingabe.

## Text bearbeiten

Öffne eine Datei in der SFTP-Dateiansicht per Doppelklick oder über **Im Texteditor öffnen**. Das Ordnersymbol in der Datei-Tab-Leiste öffnet lokale Dateien. Das Diskettensymbol speichert den aktiven Tab. Beide Symbole zeigen ihren Namen beim Darüberfahren an. Ziehe einen Datei-Tab in ein anderes Editorfenster oder eine leere Rasterzelle, um ihn mitsamt seinen Änderungen zu verschieben. Ein Serverdokument verwendet beim Speichern die SFTP-Verbindung, über die du es geöffnet hast.

Der Editor unterstützt UTF-8-Dateien bis 2 MiB. Er hebt HTML, XML, JSON, YAML und gängige Konfigurationsdateien dezent hervor. Beim Zeilenumbruch übernimmt er die Einrückung und rückt nach einem neuen Block in YAML, HTML, XML und JSON weiter ein.

Speichere mit `⌘S` oder `Strg+S`. Falls sich der Originalinhalt seit dem Öffnen verändert hat, meldet der Editor einen Konflikt. Beim Speichern einer Serverdatei muss der Server atomaren Dateiersatz unterstützen.
