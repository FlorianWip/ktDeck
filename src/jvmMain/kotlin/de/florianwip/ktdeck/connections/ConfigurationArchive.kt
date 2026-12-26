package de.florianwip.ktdeck.connections

import de.florianwip.ktdeck.DeckPreferences
import de.florianwip.ktdeck.LocalizedIOException
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.message
import de.florianwip.ktdeck.workspaces.WorkspaceState
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.file.Path
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

internal enum class ConfigurationFile(val stem: String) {
    APPEARANCE("appearance"), PROFILES("profiles"), HOSTS("hosts"), SESSION("workspace"), WORKSPACES("workspaces");

    val entryName: String get() = "$stem.properties"
}

internal class ConfigurationImport(
    internal val files: Map<ConfigurationFile, Properties>,
    val preferences: DeckPreferences?,
    val session: WorkspaceState?
)

internal object ConfigurationArchive {
    private const val MAX_ENTRY_BYTES = 16 * 1024 * 1024
    private val knownFiles = ConfigurationFile.entries.associateBy { it.entryName }

    fun read(source: Path): Map<ConfigurationFile, Properties> = ZipFile(source.toFile()).use { archive ->
        val files = linkedMapOf<ConfigurationFile, Properties>()
        for (entry in archive.entries()) {
            val file = knownFiles[entry.name] ?: throw invalidArchive()
            if (entry.isDirectory || file in files || entry.size > MAX_ENTRY_BYTES) throw invalidArchive()
            val bytes = archive.getInputStream(entry).use { it.readNBytes(MAX_ENTRY_BYTES + 1) }
            if (bytes.size > MAX_ENTRY_BYTES) throw invalidArchive()
            files[file] = Properties().apply { bytes.inputStream().use(::load) }
        }
        if (files.isEmpty()) throw invalidArchive()
        files
    }

    fun write(output: OutputStream, files: Map<ConfigurationFile, Properties>) {
        ZipOutputStream(output).use { archive ->
            for ((file, values) in files) {
                val bytes = ByteArrayOutputStream().also { values.store(it, "ktDeck") }
                if (bytes.size() > MAX_ENTRY_BYTES) throw invalidArchive()
                archive.putNextEntry(ZipEntry(file.entryName))
                bytes.writeTo(archive)
                archive.closeEntry()
            }
        }
    }

    fun invalidArchive(): LocalizedIOException = LocalizedIOException(message(TextId.INVALID_CONFIGURATION_ARCHIVE))
}
