package de.florianwip.ktdeck.i18n

import de.florianwip.ktdeck.workspaces.WorkspaceState
import java.text.MessageFormat
import java.util.Locale
import java.util.ResourceBundle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class DeckStringsTest {
    @Test
    fun bothCatalogsHaveTheSameKeysAndArguments() {
        val expected = TextId.entries.mapTo(mutableSetOf()) { it.name }
        val catalog = "de.florianwip.ktdeck.i18n.messages"
        val german = ResourceBundle.getBundle(catalog, Locale.GERMAN)
        val english = ResourceBundle.getBundle(catalog, Locale.ENGLISH)
        assertEquals(expected, german.keySet())
        assertEquals(expected, english.keySet())

        for (key in expected) {
            val de = german.getString(key)
            val en = english.getString(key)
            assertFalse(de.isBlank(), key)
            assertFalse(en.isBlank(), key)
            val deFormat = MessageFormat(de, Locale.GERMAN)
            val enFormat = MessageFormat(en, Locale.ENGLISH)
            assertEquals(deFormat.formatsByArgumentIndex.size, enFormat.formatsByArgumentIndex.size, key)
        }
    }

    @Test
    fun localeSelectionAndNestedMessages() {
        val text = message(TextId.WORKSPACE_SAVED, message(TextId.WORKSPACE_NUMBER, 2))
        assertEquals("„Arbeitsbereich 2“ gespeichert", DeckStrings.forLanguage(LanguageOption.SYSTEM, Locale.GERMANY)(text))
        assertEquals("Saved “Workspace 2”", DeckStrings.forLanguage(LanguageOption.SYSTEM, Locale.FRANCE)(text))
        assertEquals("Saved “Workspace 2”", DeckStrings.forLanguage(LanguageOption.ENGLISH, Locale.GERMANY)(text))
    }

    @Test
    fun translatesOldDefaultTabNamesButPreservesExplicitNames() {
        val tab = WorkspaceState.Tab.empty("Arbeitsbereich 2")
        val values = WorkspaceState(0, listOf(tab)).properties()
        assertEquals("Arbeitsbereich 2", WorkspaceState.parse(values).tabs.single().displayName(DeckStrings.english))
        values.remove("tab.0.defaultNameNumber")
        assertEquals("Workspace 2", WorkspaceState.parse(values).tabs.single().displayName(DeckStrings.english))
    }
}
