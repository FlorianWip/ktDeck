package de.florianwip.ktdeck.files

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import de.florianwip.ktdeck.connections.ProfileStore
import de.florianwip.ktdeck.workspaces.WorkspaceState
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield

class FileTransferTest {

    private val file = Path.of(System.getProperty("user.home"), "ktdeck test.yml").toAbsolutePath()
    private val files = TransferFiles(
        listOf(file), null, null, listOf(FilesView.Entry(file.fileName.toString(), FilesView.Kind.FILE, 12, null))
    )

    @Test
    fun copyExposesNativeFileListAndPasteRespectsClipboardReplacement() {
        val clipboard = Clipboard("ktDeck test")

        FileClipboard.copy(files, clipboard)

        assertEquals(listOf(file.toFile()), clipboard.getData(DataFlavor.javaFileListFlavor))
        assertEquals(files, FileClipboard.paste(clipboard))

        clipboard.setContents(StringSelection("Other clipboard text"), null)
        assertNull(FileClipboard.paste(clipboard))
    }

    @Test
    fun desktopUriDropKeepsOnlyLocalFiles() {
        val flavor = DataFlavor("text/uri-list;class=java.lang.String")
        val transferable = object : Transferable {
            override fun getTransferDataFlavors() = arrayOf(flavor)
            override fun isDataFlavorSupported(requested: DataFlavor) = requested == flavor
            override fun getTransferData(requested: DataFlavor): String {
                if (requested != flavor) throw UnsupportedFlavorException(requested)
                return "# File manager\r\n${file.toUri()}\r\nhttps://example.invalid/ignore\r\n"
            }
        }

        assertTrue(DesktopFileList.accepts(transferable))
        assertEquals(listOf(file), DesktopFileList.read(transferable)?.localFiles)
    }

    @Test
    fun fileDragTargetsTheFolderUnderThePointerAndCancelsCleanly() {
        val destinations = mutableListOf<String>()
        val drag = FileDragState()
        val browser = FileDropZone(false, { true }) {
            destinations.add("directory")
        }
        browser.bounds = Rect(0f, 0f, 200f, 100f)

        val folder = FileDropZone(true, { true }) {
            destinations.add("subfolder")
        }
        folder.bounds = Rect(10f, 10f, 100f, 30f)
        drag.register(folder)
        drag.register(browser)

        drag.start(files, Offset(150f, 50f))
        drag.move(Offset(20f, 20f))

        assertTrue(drag.isHovered(folder))
        assertTrue(drag.finish())
        assertEquals(listOf("subfolder"), destinations)
        assertFalse(drag.isHovered(folder))

        drag.start(files, Offset(150f, 50f))
        drag.cancel()
        assertFalse(drag.finish())
        assertEquals(listOf("subfolder"), destinations)
    }

    @Test
    fun immediateCancellationReleasesTheTransferPane() = runBlocking {
        val directory = createTempDirectory("ktdeck-cancel-transfer-")
        try {
            val sourceDirectory = Files.createDirectory(directory.resolve("source"))
            val source = Files.writeString(sourceDirectory.resolve("transfer.txt"), "test")
            val target = Files.createDirectory(directory.resolve("target"))
            val selection = TransferFiles(
                listOf(source), null, null, listOf(FilesView.Entry("transfer.txt", FilesView.Kind.FILE, 4, null))
            )
            val saved = WorkspaceState.initial().tabs.single().panes.single()
                .contents(WorkspaceState.Mode.SFTP, null, target.toString(), null, null)

            withTimeout(3_000) {
                SftpPaneState(saved, ProfileStore(directory), this).use { pane ->
                    while (pane.local.loading) yield()
                    assertTrue(pane.copy(selection, pane.local))
                    pane.cancelTransfer()
                    while (pane.busy || pane.local.loading) yield()
                    assertFalse(pane.canCancelTransfer)
                    assertTrue(pane.canCopy(selection, pane.local))
                }
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}
