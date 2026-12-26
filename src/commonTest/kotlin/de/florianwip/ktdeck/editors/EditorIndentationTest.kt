package de.florianwip.ktdeck.editors

import kotlin.test.Test
import kotlin.test.assertEquals

class EditorIndentationTest {
    @Test
    fun leavesTheCursorOnTheIndentedLineBetweenDelimiters() {
        assertEquals(
            EditorIndentation.Newline("\n    \n  ", 5, 1),
            EditorIndentation.newline("settings.JSON", "  ", "  {", " }"),
        )
    }

    @Test
    fun handlesYamlListMappingCommentsAndMarkupVoidTags() {
        assertEquals("\n    ", EditorIndentation.newline("settings.yml", "  ", "- name: # item", "").text)
        assertEquals("\n\t\n", EditorIndentation.newline("page.html", "\t", "<div><BR>", "</div>").text)
    }

    @Test
    fun detectsExistingIndentAndHandlesLongMarkupAttributes() {
        assertEquals("    ", EditorIndentation.indentUnit("first\n    second\n        third"))
        assertEquals("\t", EditorIndentation.indentUnit("first\n\tsecond"))
        val tag = "<tag attr=\"${"><".repeat(9000)}\">"
        assertEquals("\n  \n", EditorIndentation.newline("example.xml", "  ", tag, "</tag>").text)
    }
}
