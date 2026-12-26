package de.florianwip.ktdeck.files

import de.florianwip.ktdeck.LocalizedIOException
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.message
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes

internal class TransferIO(
    val checkActive: () -> Unit = {},
    val upload: TransferRate? = null,
    val download: TransferRate? = null
)

internal object FileCopies {
    fun openLocal(source: Path): InputStream {
        if (!Files.readAttributes(source, BasicFileAttributes::class.java, NOFOLLOW_LINKS).isRegularFile) {
            throw LocalizedIOException(message(TextId.INVALID_SOURCE))
        }
        return Files.newInputStream(source, NOFOLLOW_LINKS)
    }

    /** Copies a file while preserving any file already present at the destination. */
    fun toLocal(input: InputStream, destination: Path, progress: (Long) -> Unit, transfer: TransferIO = TransferIO()) {
        if (Files.exists(destination, NOFOLLOW_LINKS)) {
            throw FileAlreadyExistsException(destination.toString())
        }
        val temporary = Files.createTempFile(destination.parent, ".ktdeck-", ".part")
        try {
            Files.newOutputStream(temporary).use { copy(input, it, progress, transfer) }
            transfer.checkActive()
            try {
                Files.createLink(destination, temporary)
            } catch (_: UnsupportedOperationException) {
                Files.copy(temporary, destination)
            } catch (error: FileSystemException) {
                if (error is FileAlreadyExistsException) throw error
                Files.copy(temporary, destination)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    fun copy(input: InputStream, output: OutputStream, progress: (Long) -> Unit, transfer: TransferIO = TransferIO()) {
        val buffer = ByteArray(128 * 1024)
        var transferred = 0L
        var lastUpdate = 0L
        while (true) {
            transfer.checkActive()
            val count = input.read(buffer)
            if (count < 0) break
            var written = 0
            while (written < count) {
                transfer.checkActive()
                val rate = transfer.upload
                val chunk = if (rate?.limited == true) minOf(count - written, rate.chunkSize) else count - written
                rate?.await(chunk, transfer.checkActive)
                output.write(buffer, written, chunk)
                written += chunk
                transferred += chunk
                val now = System.nanoTime()
                if (now - lastUpdate >= 100_000_000L) {
                    progress(transferred)
                    lastUpdate = now
                }
            }
        }
        progress(transferred)
    }
}
