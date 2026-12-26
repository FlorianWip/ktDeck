package de.florianwip.ktdeck.connections

import de.florianwip.ktdeck.DeckPreferences
import de.florianwip.ktdeck.StartupOption
import de.florianwip.ktdeck.ThemeOption
import de.florianwip.ktdeck.i18n.LanguageOption
import java.nio.file.Files
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

class ProfileStorePreferencesTest {
    @Test
    fun readsLegacyThemeAndPersistsNewPreferences() {
        val folder = createTempDirectory("ktdeck-preferences-")
        try {
            val store = ProfileStore(folder)
            assertEquals(DeckPreferences(), store.preferences())
            Files.writeString(folder.resolve("appearance.properties"), "darkMode=true\neditorFontSize=999\n")
            assertEquals(DeckPreferences(theme = ThemeOption.DARK), store.preferences())
            val chosen = DeckPreferences(LanguageOption.ENGLISH, ThemeOption.SYSTEM, StartupOption.EMPTY,
                autosave = false, showHidden = true, editorFontSize = 18, terminalFontSize = 16,
                checkUpdatesOnStartup = false)
            store.savePreferences(chosen)
            assertEquals(chosen, ProfileStore(folder).preferences())
        } finally {
            folder.toFile().deleteRecursively()
        }
    }
}
