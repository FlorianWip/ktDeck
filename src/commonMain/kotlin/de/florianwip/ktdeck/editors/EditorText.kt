package de.florianwip.ktdeck.editors

import de.florianwip.ktdeck.i18n.TextId
/** Byte-exact baseline and normalized text for a document opened by the editor. */
internal class EditorText private constructor(
    private val original: ByteArray,
    val text: String,
    private val lineEnding: String,
    private val hasBom: Boolean,
) {
    val size: Int get() = original.size

    fun bytes(): ByteArray = original.copyOf()

    fun matches(bytes: ByteArray): Boolean = original.contentEquals(bytes)

    fun withText(edited: String): EditorText {
        if (edited == text) return this

        val normalized = normalizeLineEndings(edited)
        if (normalized.any(::isUnsupportedControl)) {
            throw InvalidEditorText(TextId.INVALID_TEXT_CONTROL)
        }
        val encoded = try {
            normalized.replace("\n", lineEnding).encodeToByteArray(throwOnInvalidSequence = true)
        } catch (invalid: CharacterCodingException) {
            throw InvalidEditorText(TextId.INVALID_TEXT_CHARACTER, invalid)
        }
        checkSize(encoded.size + if (hasBom) bom.size else 0)
        return EditorText(if (hasBom) bom + encoded else encoded, normalized, lineEnding, hasBom)
    }

    companion object {
        const val MAX_BYTES = 2 * 1024 * 1024
        private val bom = byteArrayOf(0xef.toByte(), 0xbb.toByte(), 0xbf.toByte())

        fun decode(bytes: ByteArray): EditorText {
            checkSize(bytes.size)
            val hasBom = bytes.size >= bom.size && bom.indices.all { bytes[it] == bom[it] }
            val raw = try {
                bytes.decodeToString(startIndex = if (hasBom) bom.size else 0, throwOnInvalidSequence = true)
            } catch (invalid: CharacterCodingException) {
                throw InvalidEditorText(TextId.INVALID_TEXT_UTF8, invalid)
            }
            if (raw.any(::isUnsupportedControl)) {
                throw InvalidEditorText(TextId.INVALID_TEXT_BINARY)
            }
            val first = raw.indexOfFirst { it == '\r' || it == '\n' }
            val ending = when {
                first < 0 || raw[first] == '\n' -> "\n"
                raw.getOrNull(first + 1) == '\n' -> "\r\n"
                else -> "\r"
            }
            return EditorText(bytes.copyOf(), normalizeLineEndings(raw), ending, hasBom)
        }

        private fun checkSize(size: Int) {
            if (size > MAX_BYTES) {
                throw InvalidEditorText(TextId.INVALID_TEXT_SIZE)
            }
        }

        private fun normalizeLineEndings(text: String): String = text.replace("\r\n", "\n").replace('\r', '\n')

        private fun isUnsupportedControl(char: Char): Boolean =
            (char in '\u0000'..'\u001f' || char in '\u007f'..'\u009f') && char !in "\r\n\t"
    }
}

internal class InvalidEditorText(val reason: TextId, cause: Throwable? = null) : IllegalArgumentException(reason.name, cause)
