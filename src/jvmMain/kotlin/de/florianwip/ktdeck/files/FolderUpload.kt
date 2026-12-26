package de.florianwip.ktdeck.files

import de.florianwip.ktdeck.LocalizedIOException
import de.florianwip.ktdeck.displayMessage
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.UiMessage
import de.florianwip.ktdeck.i18n.message
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlinx.coroutines.CancellationException

internal data class UploadEntry(
    val source: Path,
    val parts: List<String>,
    val folder: Boolean,
    val size: Long = 0,
    val problem: UiMessage? = null
) {
    fun checkSource() {
        var parent = source
        repeat(parts.size - 1) {
            parent = parent.parent
            if (!Files.isDirectory(parent, NOFOLLOW_LINKS)) {
                throw LocalizedIOException(message(TextId.UPLOAD_SOURCE_CHANGED))
            }
        }
    }
}

/** Traverses explicit local selections without following symbolic links. */
internal fun planUploads(sources: List<Path>, includeHidden: Boolean, checkActive: () -> Unit): List<UploadEntry> = buildList {
    for (root in sources.distinct()) {
        val name = root.fileName?.toString() ?: continue

        fun parts(path: Path): List<String> =
            if (path == root) listOf(name) else listOf(name) + root.relativize(path).map { it.toString() }

        try {
            Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(path: Path, attributes: BasicFileAttributes): FileVisitResult {
                    checkActive()
                    if (!includeHidden && path != root && Files.isHidden(path)) return FileVisitResult.SKIP_SUBTREE
                    add(UploadEntry(path, parts(path), folder = true))
                    return FileVisitResult.CONTINUE
                }

                override fun visitFile(path: Path, attributes: BasicFileAttributes): FileVisitResult {
                    checkActive()
                    if (!includeHidden && path != root && Files.isHidden(path)) return FileVisitResult.CONTINUE
                    when {
                        attributes.isRegularFile -> add(UploadEntry(path, parts(path), folder = false, size = attributes.size()))
                        attributes.isSymbolicLink && path != root -> Unit
                        else -> add(UploadEntry(path, parts(path), folder = false, problem = message(TextId.INVALID_SOURCE)))
                    }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(path: Path, error: java.io.IOException): FileVisitResult {
                    checkActive()
                    add(UploadEntry(path, parts(path), folder = false, problem = error.displayMessage()))
                    return FileVisitResult.CONTINUE
                }
            })
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            add(UploadEntry(root, listOf(name), folder = false, problem = failure.displayMessage()))
        }
    }
}
