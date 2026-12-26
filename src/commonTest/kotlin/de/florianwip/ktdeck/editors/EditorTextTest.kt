package de.florianwip.ktdeck.editors

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class EditorTextTest {
    @Test
    fun retainsBomAndFirstLineEndingWhenSavingChangedText() {
        val bytes = "\uFEFFerste\r\nzweite\ndritte".encodeToByteArray()
        val document = EditorText.decode(bytes)

        assertEquals("erste\nzweite\ndritte", document.text)
        assertSame(document, document.withText(document.text))
        assertContentEquals(bytes, document.bytes())
        assertContentEquals("\uFEFFgeändert\r\nZeile".encodeToByteArray(), document.withText("geändert\nZeile").bytes())
    }

    @Test
    fun rejectsInvalidUtf8BinaryDataAndOversizedDocuments() {
        assertFailsWith<InvalidEditorText> { EditorText.decode(byteArrayOf(0xc3.toByte(), 0x28)) }
        assertFailsWith<InvalidEditorText> { EditorText.decode(byteArrayOf(0)) }
        assertFailsWith<InvalidEditorText> { EditorText.decode(ByteArray(EditorText.MAX_BYTES + 1)) }
        assertFailsWith<InvalidEditorText> { EditorText.decode(byteArrayOf()).withText("\uD800") }
    }
}
