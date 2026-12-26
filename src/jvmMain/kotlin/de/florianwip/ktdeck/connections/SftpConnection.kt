package de.florianwip.ktdeck.connections

import de.florianwip.ktdeck.LocalizedIOException
import de.florianwip.ktdeck.editors.TextDocument
import de.florianwip.ktdeck.files.FileCopies
import de.florianwip.ktdeck.files.FilesView
import de.florianwip.ktdeck.files.TransferIO
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.message
import java.io.IOException
import java.io.InputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Path
import java.util.Collections
import java.util.UUID
import org.apache.sshd.sftp.client.SftpClient
import org.apache.sshd.sftp.client.SftpClient.Attribute
import org.apache.sshd.sftp.client.SftpClient.Attributes
import org.apache.sshd.sftp.client.SftpClient.CopyMode
import org.apache.sshd.sftp.client.SftpClient.OpenMode
import org.apache.sshd.sftp.client.SftpClientFactory
import org.apache.sshd.sftp.client.extensions.openssh.OpenSSHPosixRenameExtension
import org.apache.sshd.sftp.common.SftpConstants
import org.apache.sshd.sftp.common.SftpException

/** The SFTP channel and its SSH connection. Callers serialize operations on each instance. */
internal class SftpConnection private constructor(
    private val ssh: SshConnection,
    private val sftp: SftpClient,
) : AutoCloseable {
    fun isOpen(): Boolean = ssh.session().isOpen && sftp.isOpen

    fun onClose(callback: Runnable) {
        ssh.session().addCloseFutureListener { callback.run() }
    }

    fun list(requested: String, showHidden: Boolean): FilesView {
        val directory = sftp.canonicalPath(requested)
        val entries = mutableListOf<FilesView.Entry>()
        for (entry in sftp.readDir(directory)) {
            val name = entry.filename
            if (!FilesView.validRemoteName(name) || !showHidden && name.startsWith('.')) continue
            val attributes = entry.attributes
            val kind = when {
                attributes.isDirectory -> FilesView.Kind.FOLDER
                attributes.isRegularFile -> FilesView.Kind.FILE
                attributes.isSymbolicLink -> FilesView.Kind.LINK
                else -> FilesView.Kind.OTHER
            }
            entries.add(FilesView.Entry(name, kind, attributes.size, attributes.modifyTime?.toInstant()))
        }
        entries.sortWith(FilesView.DEFAULT_ORDER)
        val parent = when {
            directory == "/" -> null
            directory.lastIndexOf('/') <= 0 -> "/"
            else -> directory.substringBeforeLast('/')
        }
        return FilesView(directory, parent, Collections.unmodifiableList(entries))
    }

    fun makeDirectory(directory: String, name: String): (() -> Unit)? {
        val folder = FilesView.remoteChild(directory, name)
        sftp.mkdir(folder)
        val created = try {
            sftp.lstat(folder)
        } catch (_: IOException) {
            return null
        }
        if (!created.isDirectory || created.modifyTime == null) return null

        return {
            val current = sftp.lstat(folder)
            if (!current.isDirectory || current.isSymbolicLink || current.modifyTime != created.modifyTime ||
                current.createTime != created.createTime || current.permissions != created.permissions ||
                current.owner != created.owner || current.group != created.group
            ) {
                throw LocalizedIOException(message(TextId.FOLDER_CHANGED))
            }
            sftp.rmdir(folder)
        }
    }

    fun readText(file: String): TextDocument {
        requireRegularFile(file)
        return sftp.read(file).use { TextDocument.read(it) }
    }

    fun saveText(directory: String, name: String, original: TextDocument, text: String): TextDocument {
        val posixRename = sftp.getExtension(OpenSSHPosixRenameExtension::class.java)
            ?.takeIf { it.isSupported }
        if (posixRename == null && sftp.version < SftpConstants.SFTP_V5) {
            throw LocalizedIOException(message(TextId.ATOMIC_REPLACE_UNSUPPORTED))
        }
        val next = original.withText(text)
        val bytes = next.bytes()
        val file = FilesView.remoteChild(directory, name)
        val source = requireRegularFile(file)
        // Check write access without truncating the original.
        sftp.open(file, OpenMode.Write).use {
            if (!sftp.stat(it).isRegularFile) throw LocalizedIOException(message(TextId.NOT_REGULAR_FILE))
        }

        val temporary = temporaryPath(directory)
        var created = false
        try {
            sftp.open(temporary, OpenMode.Write, OpenMode.Create, OpenMode.Exclusive).use { handle ->
                created = true
                if (Attribute.Perms in source.flags) {
                    sftp.setStat(handle, Attributes().perms(0x180)) // Owner read and write.
                }
                var offset = 0
                while (offset < bytes.size) {
                    val count = minOf(16 * 1024, bytes.size - offset)
                    sftp.write(handle, offset.toLong(), bytes, offset, count)
                    offset += count
                }
            }
            copyEditorPermissions(requireRegularFile(file), temporary)
            sftp.read(file).use { original.checkUnchanged(it) }
            if (posixRename != null) {
                posixRename.posixRename(temporary, file)
            } else {
                sftp.rename(temporary, file, CopyMode.Atomic, CopyMode.Overwrite)
            }
        } catch (error: Exception) {
            if (created) discardTemporary(temporary, error, TextId.SAVE_FAILED)
            throw error
        }
        return next
    }

    fun ensureUploadDirectory(path: String) {
        try {
            sftp.mkdir(path)
        } catch (failure: SftpException) {
            val existing = try {
                sftp.lstat(path)
            } catch (_: IOException) {
                throw failure
            }
            if (!existing.isDirectory || existing.isSymbolicLink) throw FileAlreadyExistsException(path)
        }
    }

    fun upload(source: Path, directory: String, name: String, progress: (Long) -> Unit, transfer: TransferIO) {
        FileCopies.openLocal(source).use { writeNewFile(it, directory, name, progress, transfer) }
    }

    fun download(directory: String, name: String, destination: Path, progress: (Long) -> Unit, transfer: TransferIO) {
        val source = FilesView.remoteChild(directory, name)
        downloadStream(source, transfer).use { FileCopies.toLocal(it, destination, progress, transfer) }
    }

    fun copyFile(sourceDirectory: String, destinationDirectory: String, name: String, progress: (Long) -> Unit, transfer: TransferIO) {
        val source = FilesView.remoteChild(sourceDirectory, name)
        downloadStream(source, transfer).use { writeNewFile(it, destinationDirectory, name, progress, transfer) }
    }

    private fun downloadStream(source: String, transfer: TransferIO): InputStream {
        val size = requireRegularFile(source).size
        val rate = transfer.download
        if (rate?.limited != true) return sftp.read(source)
        // Avoid the SFTP client's read-ahead when the user has capped download traffic.
        val handle = sftp.open(source, OpenMode.Read)
        return object : InputStream() {
            private var offset = 0L

            override fun read(): Int {
                val byte = ByteArray(1)
                return if (read(byte, 0, 1) == -1) -1 else byte[0].toInt() and 0xff
            }

            override fun read(bytes: ByteArray, start: Int, length: Int): Int {
                java.util.Objects.checkFromIndexSize(start, length, bytes.size)
                if (length == 0) return 0
                val remaining = if (offset > size) Int.MAX_VALUE else (size - offset).coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
                val chunk = minOf(length, rate.chunkSize, remaining)
                rate.await(chunk, transfer.checkActive)
                val count = sftp.read(handle, offset, bytes, start, chunk)
                if (count > 0) offset += count
                return count
            }

            override fun close() = handle.close()
        }
    }

    override fun close() {
        try {
            sftp.close()
        } catch (_: IOException) {
            // Der SSH-Client wird auch bei geschlossener SFTP-Verbindung beendet.
        } finally {
            ssh.close()
        }
    }

    private fun requireRegularFile(file: String): Attributes {
        val attributes = sftp.lstat(file)
        if (!attributes.isRegularFile) throw LocalizedIOException(message(TextId.NOT_REGULAR_FILE))
        return attributes
    }

    private fun copyEditorPermissions(source: Attributes, temporary: String) {
        val target = sftp.lstat(temporary)
        val update = Attributes()
        val flags = source.flags
        if (Attribute.UidGid in flags &&
            (source.userId != target.userId || source.groupId != target.groupId)
        ) {
            update.owner(source.userId, source.groupId)
        } else if (Attribute.OwnerGroup in flags && (source.owner != target.owner || source.group != target.group)) {
            update.owner(source.owner).group(source.group)
        }
        if (Attribute.Perms in flags) update.perms(source.permissions and 0xFFF)
        if (Attribute.Acl in flags) update.acl(source.acl)
        if (update.flags.isNotEmpty()) sftp.setStat(temporary, update)
    }

    private fun writeNewFile(input: InputStream, directory: String, name: String, progress: (Long) -> Unit, transfer: TransferIO) {
        val destination = FilesView.remoteChild(directory, name)
        try {
            sftp.lstat(destination)
            throw FileAlreadyExistsException(destination)
        } catch (error: SftpException) {
            if (error.status != SftpConstants.SSH_FX_NO_SUCH_FILE) throw error
        }
        val temporary = temporaryPath(directory)
        var created = false
        try {
            sftp.write(temporary, OpenMode.Write, OpenMode.Create, OpenMode.Exclusive).use { output ->
                created = true
                FileCopies.copy(input, output, progress, transfer)
            }
            transfer.checkActive()
            sftp.rename(temporary, destination)
        } catch (error: Exception) {
            if (created) discardTemporary(temporary, error, TextId.COPY_FAILED)
            throw error
        }
    }

    private fun discardTemporary(path: String, error: Exception, operation: TextId) {
        try {
            sftp.remove(path)
        } catch (cleanup: Exception) {
            error.addSuppressed(cleanup)
            throw LocalizedIOException(message(TextId.TEMP_FILE_REMAINS, message(operation), path), error)
        }
    }

    private fun temporaryPath(directory: String): String =
        FilesView.remoteChild(directory, ".ktdeck-${UUID.randomUUID()}.part")

    companion object {
        fun connect(
            profile: Profile,
            secret: CharArray,
            store: ProfileStore,
            confirmHost: (String, String) -> Boolean,
        ): SftpConnection {
            val ssh = SshConnection.connect(profile, secret, store, confirmHost)
            var connected = false
            try {
                val sftp = if (profile.sftpCommand.isBlank()) {
                    SftpClientFactory.instance().createSftpClient(ssh.session())
                } else {
                    CommandSftpClient.open(ssh.session(), profile.sftpCommand)
                }
                connected = true
                return SftpConnection(ssh, sftp)
            } finally {
                if (!connected) ssh.close()
            }
        }
    }
}
