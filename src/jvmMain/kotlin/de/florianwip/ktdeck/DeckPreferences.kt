package de.florianwip.ktdeck

import androidx.compose.runtime.staticCompositionLocalOf
import de.florianwip.ktdeck.files.SftpTransferSettings
import de.florianwip.ktdeck.i18n.LanguageOption

internal enum class ThemeOption { SYSTEM, LIGHT, DARK }
internal enum class StartupOption { ASK, RESUME, EMPTY }

internal data class DeckPreferences(
    val language: LanguageOption = LanguageOption.SYSTEM,
    val theme: ThemeOption = ThemeOption.SYSTEM,
    val startup: StartupOption = StartupOption.ASK,
    val autosave: Boolean = true,
    val showHidden: Boolean = false,
    val editorFontSize: Int = 14,
    val terminalFontSize: Int = 13,
    val sftpTransfers: SftpTransferSettings = SftpTransferSettings(),
    val checkUpdatesOnStartup: Boolean = true
) {
    companion object {
        val fontSizes = 11..22
    }
}

internal val LocalPreferences = staticCompositionLocalOf { DeckPreferences() }
