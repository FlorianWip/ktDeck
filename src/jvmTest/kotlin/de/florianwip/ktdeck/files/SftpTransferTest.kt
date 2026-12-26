package de.florianwip.ktdeck.files

import java.nio.file.Files
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield

class SftpTransferTest {
    @Test
    fun limitsConcurrentTransfersAndHonorsChanges() = runBlocking {
        withTimeout(3_000) {
            val limits = SftpTransferLimits()
            val started = Channel<Unit>(Channel.UNLIMITED)
            val release = Channel<Unit>(Channel.UNLIMITED)
            val jobs = List(12) {
                launch {
                    limits.withSlot {
                        started.send(Unit)
                        release.receive()
                    }
                }
            }

            repeat(10) { started.receive() }
            yield()
            assertTrue(started.tryReceive().isFailure)
            limits.update(SftpTransferSettings(parallel = 2))
            repeat(8) { release.send(Unit) }
            yield()
            assertTrue(started.tryReceive().isFailure)
            release.send(Unit)
            started.receive()
            yield()
            assertTrue(started.tryReceive().isFailure)
            repeat(3) { release.send(Unit) }
            jobs.forEach { it.join() }
        }
    }

    @Test
    fun bandwidthBudgetAccountsForEveryChunk() {
        var time = 0L
        val rate = TransferRate(2, now = { time }, waitNanos = { time += it })
        rate.await(1024) {}
        rate.await(3072) {}
        assertEquals(2_000_000_000L, time)
        rate.update(0)
        rate.await(4096) {}
        assertEquals(2_000_000_000L, time)
    }

    @Test
    fun plansNestedAndEmptyFoldersAndOptionallyExcludesHiddenEntries() {
        val temp = createTempDirectory("ktdeck-upload-plan-")
        try {
            val root = Files.createDirectory(temp.resolve("upload"))
            val nested = Files.createDirectory(root.resolve("nested"))
            Files.createDirectory(nested.resolve("empty"))
            Files.writeString(nested.resolve("document.txt"), "test")
            val hidden = Files.writeString(nested.resolve(".hidden"), "private")
            if (!Files.isHidden(hidden)) {
                Files.setAttribute(hidden, "dos:hidden", true)
            }
            val visible = planUploads(listOf(root), includeHidden = false) {}
            assertEquals(setOf("upload", "upload/nested", "upload/nested/empty", "upload/nested/document.txt"),
                visible.map { it.parts.joinToString("/") }.toSet())
            assertTrue(visible.first { it.parts.last() == "empty" }.folder)
            assertFalse(visible.first { it.parts.last() == "document.txt" }.folder)
            assertTrue(planUploads(listOf(root), includeHidden = true) {}.any { it.parts.last() == ".hidden" })
        } finally {
            temp.toFile().deleteRecursively()
        }
    }
}
