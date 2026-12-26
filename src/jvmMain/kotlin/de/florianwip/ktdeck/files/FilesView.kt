package de.florianwip.ktdeck.files

import de.florianwip.ktdeck.LocalizedIOException
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.message
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.time.Instant
import java.util.Collections

/** A canonical directory and the entries shown by the file browser. */
@JvmRecord
internal data class FilesView(val path: String, val parent: String?, val entries: List<Entry>) {
    enum class Kind { FOLDER, FILE, LINK, OTHER }

    @JvmRecord
    data class Entry(val name: String, val kind: Kind, val size: Long, val modified: Instant?) {
        fun isFolder(): Boolean = kind == Kind.FOLDER
    }

    companion object {
        @JvmField
        val DEFAULT_ORDER: Comparator<Entry> = compareByDescending<Entry> { it.isFolder() }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            .thenBy { it.name }

        fun local(rawPath: String, showHidden: Boolean): FilesView {
            val folder = Path.of(rawPath).toRealPath()
            val entries = mutableListOf<Entry>()
            Files.newDirectoryStream(folder).use { paths ->
                for (child in paths) {
                    try {
                        if (!showHidden && Files.isHidden(child)) continue
                        val attributes = Files.readAttributes(child, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
                        val kind = when {
                            attributes.isDirectory -> Kind.FOLDER
                            attributes.isRegularFile -> Kind.FILE
                            attributes.isSymbolicLink -> Kind.LINK
                            else -> Kind.OTHER
                        }
                        entries.add(Entry(
                            child.fileName.toString(), kind, attributes.size(), attributes.lastModifiedTime().toInstant(),
                        ))
                    } catch (_: NoSuchFileException) {
                        // Ein Eintrag kann zwischen Verzeichnisabfrage und Metadatenabfrage verschwinden.
                    }
                }
            }
            entries.sortWith(DEFAULT_ORDER)
            return FilesView(folder.toString(), folder.parent?.toString(), Collections.unmodifiableList(entries))
        }

        fun remoteChild(directory: String, name: String): String =
            if (directory.endsWith('/')) directory + name else "$directory/$name"

        fun validRemoteName(name: String): Boolean =
            name.isNotEmpty() && name != "." && name != ".." && '/' !in name && '\u0000' !in name

        fun localChild(directory: String, name: String): Path {
            if (!validRemoteName(name)) throw LocalizedIOException(message(TextId.INVALID_FILE_NAME, name))
            try {
                val folder = Path.of(directory)
                val relative = folder.fileSystem.getPath(name)
                if (relative.root != null || relative.nameCount != 1 || relative.fileName.toString() != name) {
                    throw LocalizedIOException(message(TextId.INVALID_LOCAL_FILE_NAME, name))
                }
                return folder.resolve(relative)
            } catch (error: InvalidPathException) {
                throw LocalizedIOException(message(TextId.INVALID_LOCAL_FILE_NAME, name), error)
            }
        }
    }
}
