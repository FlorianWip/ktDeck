package de.florianwip.ktdeck

import de.florianwip.ktdeck.i18n.DeckStrings
import de.florianwip.ktdeck.i18n.LocalizedInputException
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.UiMessage
import de.florianwip.ktdeck.i18n.message
import java.io.IOException
import java.nio.file.FileAlreadyExistsException

internal class LocalizedIOException(val text: UiMessage, cause: Throwable? = null) :
    IOException(DeckStrings.english(text), cause)

internal fun Throwable.displayMessage(): UiMessage = when (this) {
    is LocalizedIOException -> text
    is LocalizedInputException -> text
    is FileAlreadyExistsException -> message(TextId.ALREADY_EXISTS, file.orEmpty())
    else -> message(TextId.DETAIL, localizedMessage?.takeIf { it.isNotBlank() } ?: javaClass.simpleName)
}
