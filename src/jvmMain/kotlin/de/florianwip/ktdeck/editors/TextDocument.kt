package de.florianwip.ktdeck.editors

import de.florianwip.ktdeck.LocalizedIOException
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.message
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.AclFileAttributeView
import java.nio.file.attribute.PosixFileAttributeView

internal class TextDocument private constructor(private val document: EditorText) {
    fun text(): String = document.text

    fun bytes(): ByteArray = document.bytes()

    fun withText(edited: String): TextDocument {
        val next = try {
            document.withText(edited)
        } catch (invalid: InvalidEditorText) {
            throw LocalizedIOException(message(invalid.reason), invalid.cause)
        }
        return if (next === document) this else TextDocument(next)
    }

    fun checkUnchanged(input: InputStream) {
        if (!document.matches(input.readNBytes(document.size + 1))) {
            throw LocalizedIOException(message(TextId.FILE_CHANGED))
        }
    }

    fun saveLocal(file: Path, edited: String): TextDocument {
        val next = withText(edited)
        val target = file.toAbsolutePath().normalize()
        if (!Files.isWritable(target)) throw LocalizedIOException(message(TextId.FILE_READ_ONLY))
        val temporary = Files.createTempFile(target.parent, ".ktdeck-", ".part")
        try {
            Files.write(temporary, next.bytes())
            // Editor panes can hold the same baseline. Check and replace together.
            synchronized(saveLock) {
                copyPermissions(target, temporary)
                openLocal(target).use(::checkUnchanged)
                try {
                    Files.move(temporary, target, ATOMIC_MOVE, REPLACE_EXISTING)
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(temporary, target, REPLACE_EXISTING)
                }
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
        return next
    }

    companion object {
        private val saveLock = Any()

        fun read(input: InputStream): TextDocument {
            val bytes = input.readNBytes(EditorText.MAX_BYTES + 1)
            val document = try {
                EditorText.decode(bytes)
            } catch (invalid: InvalidEditorText) {
                throw LocalizedIOException(message(invalid.reason), invalid.cause)
            }
            return TextDocument(document)
        }

        fun readLocal(file: Path): TextDocument = openLocal(file).use(::read)

        private fun openLocal(file: Path): InputStream {
            if (!Files.isRegularFile(file, NOFOLLOW_LINKS)) {
                throw LocalizedIOException(message(TextId.NOT_REGULAR_FILE))
            }
            return Files.newInputStream(file, NOFOLLOW_LINKS)
        }

        private fun copyPermissions(file: Path, temporary: Path) {
            val posix = Files.getFileAttributeView(file, PosixFileAttributeView::class.java, NOFOLLOW_LINKS)
            if (posix != null) {
                val source = posix.readAttributes()
                val target = Files.getFileAttributeView(temporary, PosixFileAttributeView::class.java, NOFOLLOW_LINKS)
                if (source.owner() != target.owner) target.owner = source.owner()
                if (source.group() != target.readAttributes().group()) target.setGroup(source.group())
                target.setPermissions(source.permissions())
            }
            val acl = Files.getFileAttributeView(file, AclFileAttributeView::class.java, NOFOLLOW_LINKS)
            if (acl != null) {
                val target = Files.getFileAttributeView(temporary, AclFileAttributeView::class.java, NOFOLLOW_LINKS)
                target.acl = acl.acl
                if (acl.owner != target.owner) target.owner = acl.owner
            }
        }
    }
}
