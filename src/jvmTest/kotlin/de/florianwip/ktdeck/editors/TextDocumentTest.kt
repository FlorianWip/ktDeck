package de.florianwip.ktdeck.editors

import de.florianwip.ktdeck.LocalizedIOException
import de.florianwip.ktdeck.i18n.TextId
import java.nio.file.Files
import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit.SECONDS
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class TextDocumentTest {

    @Test
    fun concurrentSavesWithTheSameBaselineReportAConflict() {
        val directory = createTempDirectory("ktdeck-concurrent-saves-")
        try {
            val file = directory.resolve("document.txt")
            Executors.newFixedThreadPool(2).use { executor ->
                repeat(32) {
                    Files.writeString(file, "original")
                    val baseline = TextDocument.readLocal(file)
                    val start = CyclicBarrier(2)
                    val saves = listOf("first edit", "second edit").map { edit ->
                        executor.submit(Callable {
                            start.await(5, SECONDS)
                            runCatching { baseline.saveLocal(file, edit) }
                        })
                    }

                    val results = saves.map { it.get(5, SECONDS) }
                    val saved = results.mapNotNull { it.getOrNull() }.single()
                    val failure = results.mapNotNull { it.exceptionOrNull() }.single()
                    assertEquals(TextId.FILE_CHANGED, assertIs<LocalizedIOException>(failure).text.id)
                    assertEquals(saved.text(), Files.readString(file))
                }
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}
