package de.florianwip.ktdeck.terminals

import androidx.compose.foundation.layout.Row
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import com.jediterm.terminal.TtyConnector
import de.florianwip.ktdeck.components.DeckButton
import de.florianwip.ktdeck.components.DeckTheme
import de.florianwip.ktdeck.components.Glyph
import java.awt.Component
import java.awt.EventQueue
import java.awt.event.InputEvent
import java.awt.event.KeyEvent as AwtKeyEvent
import java.lang.reflect.Proxy
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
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
                    var otherPaneFocused = false
                    scene.setContent {
                        DeckTheme(false) {
                            Row {
                                TerminalPane(session, Modifier.weight(1f), focusOnOpen = true)
                                DeckButton("Other pane", Glyph.GRID,
                                    modifier = Modifier.onFocusChanged { otherPaneFocused = it.isFocused }) {}
                            }
                        }
                    }
                    repeat(3) { scene.render(it * 20_000_000L).close() }

                    val source = object : Component() {}
                    val typed = AwtKeyEvent(source, AwtKeyEvent.KEY_TYPED, 0, 0, AwtKeyEvent.VK_UNDEFINED, 'ä')
                    assertTrue(scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown,
                        codePoint = 'ä'.code, nativeEvent = typed)))

                    val enter = AwtKeyEvent(source, AwtKeyEvent.KEY_PRESSED, 0, 0, AwtKeyEvent.VK_ENTER, '\r')
                    assertTrue(scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown, nativeEvent = enter)))

                    val tab = AwtKeyEvent(source, AwtKeyEvent.KEY_PRESSED, 0, 0, AwtKeyEvent.VK_TAB, '\t')
                    assertTrue(scene.sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyDown, nativeEvent = tab)))
                    val typedTab = AwtKeyEvent(source, AwtKeyEvent.KEY_TYPED, 0, 0, AwtKeyEvent.VK_UNDEFINED, '\t')
                    scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, codePoint = '\t'.code, nativeEvent = typedTab))
                    assertFalse(otherPaneFocused)

                    val backTab = AwtKeyEvent(source, AwtKeyEvent.KEY_PRESSED, 0, InputEvent.SHIFT_DOWN_MASK, AwtKeyEvent.VK_TAB, '\t')
                    assertTrue(scene.sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyDown, isShiftPressed = true, nativeEvent = backTab)))
                    val next = AwtKeyEvent(source, AwtKeyEvent.KEY_TYPED, 0, 0, AwtKeyEvent.VK_UNDEFINED, 'x')
                    assertTrue(scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, codePoint = 'x'.code, nativeEvent = next)))
                } finally {
                    scene.close()
                }
            }

            assertEquals("ä", writes.poll(2, TimeUnit.SECONDS))
            assertEquals("\r", writes.poll(2, TimeUnit.SECONDS))
            assertEquals("\t", writes.poll(2, TimeUnit.SECONDS))
            assertEquals("\u001b[Z", writes.poll(2, TimeUnit.SECONDS))
            assertEquals("x", writes.poll(2, TimeUnit.SECONDS))
            assertNull(writes.poll(100, TimeUnit.MILLISECONDS))
        }
    }
}
