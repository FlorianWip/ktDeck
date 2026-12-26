package de.florianwip.ktdeck.terminals

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import com.jediterm.terminal.TtyConnector
import de.florianwip.ktdeck.components.DeckTheme
import java.awt.Component
import java.awt.EventQueue
import java.awt.event.KeyEvent as AwtKeyEvent
import java.lang.reflect.Proxy
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TerminalInputTest {
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test
    fun sendsWrappedDesktopKeyEventsToTheTerminal() {
        val writes = LinkedBlockingQueue<String>()
        val connector = Proxy.newProxyInstance(TtyConnector::class.java.classLoader, arrayOf(TtyConnector::class.java)) {
            _, method, arguments ->
            when (method.name) {
                "write" -> {
                    writes.add((arguments[0] as? ByteArray)?.decodeToString() ?: arguments[0] as String)
                    null
                }
                "isConnected" -> true
                else -> null
            }
        } as TtyConnector
        val constructor = TerminalSession::class.java.getDeclaredConstructor(TtyConnector::class.java)
        constructor.isAccessible = true

        constructor.newInstance(connector).use { session ->
            EventQueue.invokeAndWait {
                val scene = ImageComposeScene(480, 300)
                try {
                    scene.setContent { DeckTheme(false) { TerminalPane(session, focusOnOpen = true) } }
                    repeat(3) { scene.render(it * 20_000_000L).close() }

                    val source = object : Component() {}
                    val typed = AwtKeyEvent(source, AwtKeyEvent.KEY_TYPED, 0, 0, AwtKeyEvent.VK_UNDEFINED, 'ä')
                    assertTrue(scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown,
                        codePoint = 'ä'.code, nativeEvent = typed)))

                    val enter = AwtKeyEvent(source, AwtKeyEvent.KEY_PRESSED, 0, 0, AwtKeyEvent.VK_ENTER, '\r')
                    assertTrue(scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown, nativeEvent = enter)))
                } finally {
                    scene.close()
                }
            }

            assertEquals("ä", writes.poll(2, TimeUnit.SECONDS))
            assertEquals("\r", writes.poll(2, TimeUnit.SECONDS))
        }
    }
}
