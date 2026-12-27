package de.florianwip.ktdeck.connections

import de.florianwip.ktdeck.DeckPreferences
import de.florianwip.ktdeck.LocalizedIOException
import de.florianwip.ktdeck.StartupOption
import de.florianwip.ktdeck.ThemeOption
import de.florianwip.ktdeck.files.SftpTransferSettings
import de.florianwip.ktdeck.i18n.LanguageOption
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.message
import de.florianwip.ktdeck.updates.releaseVersionNumber
import de.florianwip.ktdeck.window.DesktopWindowState
import de.florianwip.ktdeck.workspaces.WorkspaceState
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.util.Locale
import java.util.Properties
import java.util.UUID

/** The local connection profiles, host trust, appearance and workspace snapshot. */
internal class ProfileStore(private val folder: Path) {
    fun preferences(): DeckPreferences = readPreferences(load("appearance"))

    fun lastSeenRelease(): String? = load("release").getProperty("seenVersion")

    fun hasPreviousInstallation(): Boolean = Files.isRegularFile(filePath("window")) ||
        ConfigurationFile.entries.any { Files.isRegularFile(filePath(it.stem)) }

    fun markReleaseSeen(version: String) {
        val current = requireNotNull(releaseVersionNumber(version))
        update("release") { values ->
            val previous = values.getProperty("seenVersion")?.let(::releaseVersionNumber)
            if (previous == null || current > previous) values.setProperty("seenVersion", version)
        }
    }

    private fun readPreferences(values: Properties): DeckPreferences {
        val defaults = DeckPreferences()
        val legacyTheme = when (values.getProperty("darkMode")?.toBooleanStrictOrNull()) {
            true -> ThemeOption.DARK
            false -> ThemeOption.LIGHT
            null -> defaults.theme
        }
        return DeckPreferences(
            language = LanguageOption.entries.firstOrNull { it.name == values.getProperty("language") } ?: defaults.language,
            theme = ThemeOption.entries.firstOrNull { it.name == values.getProperty("theme") } ?: legacyTheme,
            startup = StartupOption.entries.firstOrNull { it.name == values.getProperty("startup") } ?: defaults.startup,
            autosave = values.getProperty("autosave")?.toBooleanStrictOrNull() ?: defaults.autosave,
            showHidden = values.getProperty("showHidden")?.toBooleanStrictOrNull() ?: defaults.showHidden,
            editorFontSize = values.getProperty("editorFontSize")?.toIntOrNull()
                ?.takeIf { it in DeckPreferences.fontSizes } ?: defaults.editorFontSize,
            terminalFontSize = values.getProperty("terminalFontSize")?.toIntOrNull()
                ?.takeIf { it in DeckPreferences.fontSizes } ?: defaults.terminalFontSize,
            sftpTransfers = SftpTransferSettings(
                parallel = values.getProperty("sftpParallel")?.toIntOrNull()
                    ?.takeIf { it in SftpTransferSettings.parallelRange } ?: defaults.sftpTransfers.parallel,
                uploadKiB = values.getProperty("sftpUploadKiB")?.toIntOrNull()
                    ?.takeIf { it in 0..SftpTransferSettings.MAX_RATE_KIB } ?: defaults.sftpTransfers.uploadKiB,
                downloadKiB = values.getProperty("sftpDownloadKiB")?.toIntOrNull()
                    ?.takeIf { it in 0..SftpTransferSettings.MAX_RATE_KIB } ?: defaults.sftpTransfers.downloadKiB,
                includeHidden = values.getProperty("sftpUploadHidden")?.toBooleanStrictOrNull() ?: defaults.sftpTransfers.includeHidden,
                showProgress = values.getProperty("sftpShowProgress")?.toBooleanStrictOrNull() ?: defaults.sftpTransfers.showProgress
            ),
            checkUpdatesOnStartup = values.getProperty("checkUpdatesOnStartup")?.toBooleanStrictOrNull()
                ?: defaults.checkUpdatesOnStartup
        )
    }

    fun savePreferences(preferences: DeckPreferences) {
        update("appearance") { storePreferences(it, preferences) }
    }

    private fun storePreferences(values: Properties, preferences: DeckPreferences) {
        values.setProperty("language", preferences.language.name)
        values.setProperty("theme", preferences.theme.name)
        values.setProperty("startup", preferences.startup.name)
        values.setProperty("checkUpdatesOnStartup", preferences.checkUpdatesOnStartup.toString())
        values.setProperty("autosave", preferences.autosave.toString())
        values.setProperty("showHidden", preferences.showHidden.toString())
        values.setProperty("editorFontSize", preferences.editorFontSize.toString())
        values.setProperty("terminalFontSize", preferences.terminalFontSize.toString())
        val sftp = preferences.sftpTransfers
        values.setProperty("sftpParallel", sftp.parallel.toString())
        values.setProperty("sftpUploadKiB", sftp.uploadKiB.toString())
        values.setProperty("sftpDownloadKiB", sftp.downloadKiB.toString())
        values.setProperty("sftpUploadHidden", sftp.includeHidden.toString())
        values.setProperty("sftpShowProgress", sftp.showProgress.toString())
    }

    fun lastWorkspace(): WorkspaceState? = readWorkspace(load("workspace"))

    fun windowState(): DesktopWindowState? = DesktopWindowState.parse(load("window"))

    fun saveWindowState(state: DesktopWindowState) {
        update("window") { values ->
            values.clear()
            values.putAll(state.properties())
        }
    }

    fun saveWorkspace(session: WorkspaceState) {
        val snapshot = session.properties()
        update("workspace") {
            it.clear()
            it.putAll(snapshot)
        }
    }

    fun savedWorkspaces(): List<WorkspaceState.Tab> =
        readWorkspace(load("workspaces"))?.tabs.orEmpty().sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

    fun saveWorkspaceTab(tab: WorkspaceState.Tab) {
        update("workspaces") { values ->
            val saved = readWorkspace(values)?.tabs.orEmpty()
            val snapshot = WorkspaceState(0, saved.filterNot { it.id == tab.id } + tab).properties()
            values.clear()
            values.putAll(snapshot)
        }
    }

    private fun readWorkspace(values: Properties): WorkspaceState? =
        values.takeIf { it.containsKey("tabs") }?.let(WorkspaceState::parse)

    fun profiles(): List<Profile> = readProfiles(load("profiles"))

    private fun readProfiles(values: Properties): List<Profile> {
        val profiles = values.stringPropertyNames()
            .filter { it.endsWith(".name") }
            .map { key ->
                val id = key.removeSuffix(".name")
                val keyFile = values.getProperty("$id.key", "").takeIf { it.isNotEmpty() }?.let { Path.of(it) }
                Profile(
                    UUID.fromString(id),
                    values.getProperty(key),
                    values.getProperty("$id.host"),
                    values.getProperty("$id.port").toInt(),
                    values.getProperty("$id.user"),
                    keyFile,
                    values.getProperty("$id.sftpCommand", ""),
                )
            }
        return profiles.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    fun save(profile: Profile) {
        update("profiles") { storeProfile(it, profile) }
    }

    private fun storeProfile(values: Properties, profile: Profile) {
        val id = profile.id
        values.setProperty("$id.name", profile.name)
        values.setProperty("$id.host", profile.host)
        values.setProperty("$id.port", profile.port.toString())
        values.setProperty("$id.user", profile.user)
        values.setProperty("$id.key", profile.keyFile?.toString().orEmpty())
        values.setProperty("$id.sftpCommand", profile.sftpCommand)
    }

    fun remove(profile: Profile) {
        val prefix = "${profile.id}."
        update("profiles") { it.keys.removeIf { key -> key.toString().startsWith(prefix) } }
    }

    fun trustedKey(profile: Profile): String? =
        load("hosts").getProperty(hostId(profile))

    fun trust(profile: Profile, fingerprint: String) {
        update("hosts") {
            val existing = it.putIfAbsent(hostId(profile), fingerprint)
            if (existing != null && existing != fingerprint) {
                throw LocalizedIOException(message(TextId.HOST_TRUST_CHANGED))
            }
        }
    }

    private fun hostId(profile: Profile): String =
        profile.endpoint().lowercase(Locale.ROOT)

    private fun load(file: String): Properties {
        val values = Properties()
        try {
            Files.newInputStream(folder.resolve("$file.properties")).use { values.load(it) }
        } catch (_: NoSuchFileException) {
            // Beim ersten Start ist das Profilverzeichnis noch leer.
        }
        return values
    }

    fun readConfiguration(source: Path): ConfigurationImport {
        val files = ConfigurationArchive.read(source)
        files[ConfigurationFile.PROFILES]?.let { values ->
            val profiles = readProfiles(values)
            val properties = setOf("name", "host", "port", "user", "key", "sftpCommand")
            val allowedKeys = profiles.flatMap { profile -> properties.map { "${profile.id}.$it" } }.toSet()
            if (!allowedKeys.containsAll(values.stringPropertyNames()) ||
                profiles.any { it.name.isBlank() || it.host.isBlank() || it.user.isBlank() || it.port !in 1..65535 }
            ) throw ConfigurationArchive.invalidArchive()
        }
        files[ConfigurationFile.HOSTS]?.let { values ->
            val fingerprint = Regex("SHA256:[A-Za-z0-9+/]{43}=?")
            if (values.stringPropertyNames().any { it.isBlank() || !fingerprint.matches(values.getProperty(it)) }) {
                throw ConfigurationArchive.invalidArchive()
            }
        }
        files[ConfigurationFile.WORKSPACES]?.let(::readWorkspace)
        val session = files[ConfigurationFile.SESSION]?.let { readWorkspace(it) ?: throw ConfigurationArchive.invalidArchive() }
        return ConfigurationImport(files, files[ConfigurationFile.APPEARANCE]?.let(::readPreferences), session)
    }

    @Synchronized
    fun exportConfiguration(destination: Path, preferences: DeckPreferences, session: WorkspaceState) {
        if (!destination.fileName.toString().endsWith(".zip", ignoreCase = true)) {
            throw LocalizedIOException(message(TextId.CONFIGURATION_ZIP_EXTENSION))
        }
        val files = withFileLocks(ConfigurationFile.entries.map { it.stem }) {
            ConfigurationFile.entries.associateWith { file ->
                when (file) {
                    ConfigurationFile.SESSION -> session.properties()
                    ConfigurationFile.APPEARANCE -> Properties().also { storePreferences(it, preferences) }
                    ConfigurationFile.PROFILES -> Properties().also { values ->
                        profiles().forEach { storeProfile(values, it) }
                    }
                    else -> load(file.stem)
                }
            }
        }
        writeAtomically(destination.toAbsolutePath()) { output -> ConfigurationArchive.write(output, files) }
    }

    @Synchronized
    fun importConfiguration(configuration: ConfigurationImport) {
        val names = configuration.files.keys.map { it.stem }
        withFileLocks(names) {
            val previous = names.associateWith { name ->
                try {
                    Files.readAllBytes(filePath(name))
                } catch (_: NoSuchFileException) {
                    null
                }
            }
            val installed = mutableListOf<String>()
            try {
                for ((file, values) in configuration.files) {
                    writeAtomically(filePath(file.stem)) { values.store(it, "ktDeck") }
                    installed.add(file.stem)
                }
            } catch (failure: Exception) {
                for (name in installed.asReversed()) {
                    runCatching {
                        val bytes = previous.getValue(name)
                        if (bytes == null) Files.deleteIfExists(filePath(name))
                        else writeAtomically(filePath(name)) { it.write(bytes) }
                    }.onFailure(failure::addSuppressed)
                }
                throw failure
            }
        }
    }

    private fun filePath(name: String): Path = folder.resolve("$name.properties")

    @Synchronized
    private fun update(file: String, change: (Properties) -> Unit) {
        withFileLocks(listOf(file)) {
            val values = load(file)
            change(values)
            writeAtomically(filePath(file)) { values.store(it, "ktDeck") }
        }
    }

    private fun <T> withFileLocks(files: List<String>, work: () -> T): T {
        Files.createDirectories(folder)
        val sorted = files.sorted()
        fun lock(index: Int): T {
            if (index == sorted.size) return work()
            FileChannel.open(folder.resolve("${sorted[index]}.lock"), CREATE, WRITE).use { channel ->
                channel.lock().use { return lock(index + 1) }
            }
        }
        return lock(0)
    }

    private fun writeAtomically(target: Path, write: (OutputStream) -> Unit) {
        val temporary = Files.createTempFile(target.toAbsolutePath().parent, ".ktdeck-", ".tmp")
        try {
            Files.newOutputStream(temporary).use(write)
            try {
                Files.move(temporary, target, ATOMIC_MOVE, REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, target, REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    companion object {
        fun open(): ProfileStore {
            System.getProperty("ktdeck.dataDir")?.let { return ProfileStore(Path.of(it)) }
            val home = Path.of(System.getProperty("user.home"))
            val system = System.getProperty("os.name").lowercase(Locale.ROOT)
            val folder = when {
                "mac" in system -> home.resolve("Library/Application Support/ktDeck")
                system.startsWith("windows") -> envPath("APPDATA", home.resolve("AppData/Roaming")).resolve("ktDeck")
                else -> envPath("XDG_CONFIG_HOME", home.resolve(".config")).resolve("ktdeck")
            }
            return ProfileStore(folder)
        }

        private fun envPath(variable: String, fallback: Path): Path =
            System.getenv(variable)?.takeUnless { it.isBlank() }?.let { Path.of(it) } ?: fallback
    }
}
