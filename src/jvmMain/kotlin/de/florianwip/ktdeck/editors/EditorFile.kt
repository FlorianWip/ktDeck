package de.florianwip.ktdeck.editors

import de.florianwip.ktdeck.LocalizedIOException
import de.florianwip.ktdeck.connections.SftpConnection
import de.florianwip.ktdeck.files.FilesView
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.message
import java.nio.file.Path
import java.util.concurrent.Executor

internal sealed class EditorFile(
    val name: String,
    val location: String,
    val worker: Executor,
    val onSaved: () -> Unit,
) {
    abstract val path: Path?
    abstract fun read(): TextDocument
    abstract fun save(original: TextDocument, text: String): TextDocument

    private class Local(override val path: Path, onSaved: () -> Unit) :
        EditorFile(path.fileName?.toString() ?: path.toString(), path.toString(), localWorker, onSaved) {
        override fun read(): TextDocument = TextDocument.readLocal(path)

        override fun save(original: TextDocument, text: String): TextDocument =
            original.saveLocal(path, text)

        override fun equals(other: Any?): Boolean = other is Local && path == other.path

        override fun hashCode(): Int = path.hashCode()
    }

    private class Remote(
        private val connection: SftpConnection,
        private val directory: String,
        name: String,
        worker: Executor,
        endpoint: String,
        onSaved: () -> Unit,
    ) : EditorFile(name, "$endpoint · ${FilesView.remoteChild(directory, name)}", worker, onSaved) {
        override val path: Path? = null

        override fun read(): TextDocument {
            checkConnection()
            return connection.readText(FilesView.remoteChild(directory, name))
        }

        override fun save(original: TextDocument, text: String): TextDocument {
            checkConnection()
            return connection.saveText(directory, name, original, text)
        }

        private fun checkConnection() {
            if (!connection.isOpen()) throw LocalizedIOException(message(TextId.SFTP_DISCONNECTED))
        }

        override fun equals(other: Any?): Boolean =
            other is Remote && connection === other.connection && directory == other.directory && name == other.name

        override fun hashCode(): Int {
            return 31 * (31 * System.identityHashCode(connection) + directory.hashCode()) + name.hashCode()
        }
    }

    companion object {
        private val localWorker = Executor { Thread.startVirtualThread(it) }

        fun local(path: Path, onSaved: () -> Unit = {}): EditorFile =
            Local(path.toAbsolutePath().normalize(), onSaved)

        fun remote(
            connection: SftpConnection,
            directory: String,
            name: String,
            worker: Executor,
            endpoint: String,
            onSaved: () -> Unit = {},
        ): EditorFile = Remote(connection, directory, name, worker, endpoint, onSaved)
    }
}
