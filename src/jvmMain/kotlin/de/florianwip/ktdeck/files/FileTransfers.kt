package de.florianwip.ktdeck.files

import de.florianwip.ktdeck.connections.SftpConnection
import java.awt.Toolkit
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.File
import java.net.URI
import java.nio.file.Path
import java.util.UUID

internal data class TransferFiles(
    val localFiles: List<Path>,
    val connection: SftpConnection?,
    val directory: String?,
    val entries: List<FilesView.Entry>
)

/** Keeps remote selections in this process and exchanges local files with the desktop clipboard. */
internal object FileClipboard {
    private var current: FileTransferable? = null

    fun copy(files: TransferFiles, clipboard: Clipboard = systemClipboard()) {
        val content = FileTransferable(files)
        clipboard.setContents(content, null)
        current = content
    }

    fun paste(clipboard: Clipboard = systemClipboard()): TransferFiles? {
        val content = clipboard.getContents(null) ?: return null
        if (content is FileTransferable && content === current) return content.files

        val desktopFiles = DesktopFileList.read(content)
        if (desktopFiles != null) return desktopFiles

        val selection = current
        if (selection != null && content.isDataFlavorSupported(DataFlavor.stringFlavor) &&
            content.getTransferData(DataFlavor.stringFlavor) == selection.token
        ) {
            return selection.files
        }
        return null
    }

    private fun systemClipboard(): Clipboard = Toolkit.getDefaultToolkit().systemClipboard
}

private class FileTransferable(val files: TransferFiles) : Transferable {
    val token = "ktDeck file selection ${UUID.randomUUID()}"

    override fun getTransferDataFlavors(): Array<DataFlavor> {
        return if (files.connection == null) arrayOf(DataFlavor.javaFileListFlavor, DataFlavor.stringFlavor)
        else arrayOf(DataFlavor.stringFlavor)
    }

    override fun isDataFlavorSupported(flavor: DataFlavor): Boolean = flavor in transferDataFlavors

    override fun getTransferData(flavor: DataFlavor): Any = when {
        flavor == DataFlavor.javaFileListFlavor && files.connection == null -> files.localFiles.map(Path::toFile)
        flavor == DataFlavor.stringFlavor -> token
        else -> throw UnsupportedFlavorException(flavor)
    }
}

internal object DesktopFileList {

    fun accepts(data: Transferable): Boolean {
        return data.isDataFlavorSupported(DataFlavor.javaFileListFlavor) || uriListFlavor(data) != null
    }

    fun read(data: Transferable): TransferFiles? {
        val paths = if (data.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
            val files = data.getTransferData(DataFlavor.javaFileListFlavor) as? List<*> ?: return null
            files.filterIsInstance<File>().map(File::toPath)
        } else {
            val flavor = uriListFlavor(data) ?: return null
            flavor.getReaderForText(data).buffered().useLines { lines ->
                lines.map(String::trim).filter { it.isNotEmpty() && !it.startsWith('#') }.mapNotNull { value ->
                    runCatching {
                        val uri = URI(value)
                        if (uri.scheme.equals("file", ignoreCase = true)) Path.of(uri) else null
                    }.getOrNull()
                }.toList()
            }
        }
        val files = paths.filter { it.isAbsolute && it.fileName != null }
        if (files.isEmpty()) return null
        val entries = files.map { FilesView.Entry(it.fileName.toString(), FilesView.Kind.FILE, 0, null) }
        return TransferFiles(files, null, null, entries)
    }

    private fun uriListFlavor(data: Transferable): DataFlavor? =
        data.transferDataFlavors.firstOrNull { it.isMimeTypeEqual("text/uri-list") && it.isFlavorTextType }
}
