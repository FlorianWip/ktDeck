package de.florianwip.ktdeck.i18n

import androidx.compose.runtime.staticCompositionLocalOf
import java.text.MessageFormat
import java.util.Locale
import java.util.ResourceBundle

internal enum class LanguageOption { SYSTEM, GERMAN, ENGLISH }

internal class DeckStrings private constructor(val locale: Locale) {
    private val catalog = ResourceBundle.getBundle(
        "de.florianwip.ktdeck.i18n.messages", locale,
        ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES)
    )

    operator fun invoke(id: TextId, vararg arguments: Any): String = invoke(message(id, *arguments))

    operator fun invoke(message: UiMessage): String {
        val template = catalog.getString(message.id.name)
        if (message.arguments.isEmpty()) return template
        val values = message.arguments.map { if (it is UiMessage) invoke(it) else it }.toTypedArray()
        return MessageFormat(template, locale).format(values)
    }

    companion object {
        val english = DeckStrings(Locale.ENGLISH)
        val german = DeckStrings(Locale.GERMAN)

        fun forLanguage(language: LanguageOption, systemLocale: Locale = Locale.getDefault()): DeckStrings = when (language) {
            LanguageOption.GERMAN -> german
            LanguageOption.ENGLISH -> english
            LanguageOption.SYSTEM -> if (systemLocale.language == Locale.GERMAN.language) german else english
        }
    }
}

internal val LocalStrings = staticCompositionLocalOf { DeckStrings.forLanguage(LanguageOption.SYSTEM) }
