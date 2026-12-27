package de.florianwip.ktdeck.terminals

import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jediterm.core.input.InputEvent
import com.jediterm.core.input.MouseEvent
import com.jediterm.core.input.MouseWheelEvent
import com.jediterm.terminal.CursorShape
import com.jediterm.terminal.emulator.mouse.MouseButtonCodes
import com.jediterm.terminal.emulator.mouse.MouseButtonModifierFlags
import de.florianwip.ktdeck.LocalPreferences
import de.florianwip.ktdeck.components.DeckTheme
import de.florianwip.ktdeck.i18n.LocalStrings
import de.florianwip.ktdeck.i18n.TextId
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.event.KeyEvent
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.delay

@Composable
internal fun TerminalPane(
    session: TerminalSession,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 5.dp, vertical = 4.dp),
    focusOnOpen: Boolean = false
) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val focus = remember { FocusRequester() }
    val measurer = rememberTextMeasurer(cacheSize = 128)
    val fontSize = LocalPreferences.current.terminalFontSize
    val style = remember(fontSize) { TextStyle(fontFamily = FontFamily.Monospace, fontSize = fontSize.sp) }
    val metrics = measurer.measure("M".repeat(16), style, maxLines = 1).size
    val columnWidth = (metrics.width / 16f).coerceAtLeast(1f)
    val rowHeight = metrics.height.toFloat().coerceAtLeast(1f)
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var frame by remember(session) { mutableStateOf(session.frame(0)) }
    var scrollback by remember(session) { mutableIntStateOf(0) }
    var selectionStart by remember(session) { mutableStateOf<TerminalPoint?>(null) }
    var selectionEnd by remember(session) { mutableStateOf<TerminalPoint?>(null) }
    var focused by remember { mutableStateOf(false) }
    var cursorBlinkOn by remember { mutableStateOf(true) }
    val keyboard = remember(session) { TerminalKeyboard(session) }

    LaunchedEffect(session) {
        if (focusOnOpen) focus.requestFocus()
    }

    LaunchedEffect(session, viewport, columnWidth, rowHeight) {
        if (viewport.width > 0 && viewport.height > 0) {
            session.resize((viewport.width / columnWidth).toInt().coerceAtLeast(1),
                (viewport.height / rowHeight).toInt().coerceAtLeast(1))
        }
    }

    LaunchedEffect(session, scrollback) {
        var revision = -1L
        var lastOffset = -1
        while (true) {
            val updated = session.revision()
            val offset = scrollback
            if (updated != revision || offset != lastOffset) {
                frame = session.frame(offset)
                scrollback = frame.scrollback
                revision = updated
                lastOffset = frame.scrollback
            }
            if (!session.isOpen()) break
            delay(29)
        }
    }

    LaunchedEffect(focused, frame.cursorShape, frame.cursor != null) {
        cursorBlinkOn = true
        if (focused && frame.cursor != null && frame.cursorShape.isBlinking) {
            while (true) {
                delay(550)
                cursorBlinkOn = !cursorBlinkOn
            }
        }
    }

    Canvas(
        modifier
            .fillMaxSize()
            .background(colors.console)
            .padding(contentPadding)
            .clipToBounds()
            .semantics { contentDescription = strings(TextId.TERMINAL) }
            .onSizeChanged { viewport = it }
            .focusRequester(focus)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                val native = event.awtEventOrNull ?: return@onPreviewKeyEvent false
                keyboard.handle(
                    native,
                    copy = {
                        val start = selectionStart
                        val end = selectionEnd
                        if (start != null && end != null && start != end) session.selection(start, end) else null
                    },
                    onInput = {
                        selectionStart = null
                        selectionEnd = null
                        scrollback = 0
                    },
                )
            }
            .focusable()
            .pointerInput(session, columnWidth, rowHeight) {
                awaitPointerEventScope {
                    var selecting = false
                    var reportedButton = MouseButtonCodes.NONE
                    var wheel = 0f
                    var lastMove: TerminalPoint? = null
                    while (true) {
                        val event = awaitPointerEvent()
                        val pointer = event.changes.firstOrNull() ?: continue
                        val current = frame
                        val point = TerminalPoint(
                            (pointer.position.x / columnWidth).toInt().coerceIn(0, current.columns - 1),
                            (pointer.position.y / rowHeight).toInt().coerceIn(0, current.rows.lastIndex),
                        )
                        val historyPoint = point.copy(row = point.row - current.scrollback)
                        val reportMouse = current.reportMouse && current.scrollback == 0 &&
                            !event.keyboardModifiers.isShiftPressed && !selecting
                        var modifiers = 0
                        if (event.keyboardModifiers.isShiftPressed) modifiers = modifiers or MouseButtonModifierFlags.MOUSE_BUTTON_SHIFT_FLAG
                        if (event.keyboardModifiers.isAltPressed) modifiers = modifiers or MouseButtonModifierFlags.MOUSE_BUTTON_META_FLAG
                        if (event.keyboardModifiers.isCtrlPressed) modifiers = modifiers or MouseButtonModifierFlags.MOUSE_BUTTON_CTRL_FLAG
                        when (event.type) {
                            PointerEventType.Press -> {
                                focus.requestFocus()
                                if (reportMouse) {
                                    reportedButton = when {
                                        event.buttons.isPrimaryPressed -> MouseButtonCodes.LEFT
                                        event.buttons.isSecondaryPressed -> MouseButtonCodes.RIGHT
                                        event.buttons.isTertiaryPressed -> MouseButtonCodes.MIDDLE
                                        else -> MouseButtonCodes.NONE
                                    }
                                    session.mousePressed(point, MouseEvent(reportedButton, modifiers))
                                } else if (event.buttons.isPrimaryPressed) {
                                    selecting = true
                                    selectionStart = historyPoint
                                    selectionEnd = historyPoint
                                }
                                pointer.consume()
                            }
                            PointerEventType.Move -> {
                                if (selecting) {
                                    selectionEnd = historyPoint
                                } else if (reportMouse && point != lastMove) {
                                    session.mouseMoved(point, MouseEvent(reportedButton, modifiers), pointer.pressed)
                                }
                                lastMove = point
                            }
                            PointerEventType.Release -> {
                                if (selecting) {
                                    selectionEnd = historyPoint
                                    selecting = false
                                }
                                if (reportedButton != MouseButtonCodes.NONE) {
                                    session.mouseReleased(point, MouseEvent(reportedButton, modifiers))
                                    reportedButton = MouseButtonCodes.NONE
                                }
                                pointer.consume()
                            }
                            PointerEventType.Scroll -> {
                                wheel += pointer.scrollDelta.y
                                val steps = wheel.toInt()
                                wheel -= steps
                                if (steps != 0 && reportMouse) {
                                    val button = if (steps < 0) MouseButtonCodes.SCROLLUP else MouseButtonCodes.SCROLLDOWN
                                    repeat(abs(steps).coerceAtMost(16)) {
                                        session.mouseScrolled(point, MouseWheelEvent(button, modifiers))
                                    }
                                } else if (steps != 0) {
                                    scrollback = (scrollback - steps * 3).coerceIn(0, current.historyRows)
                                }
                                pointer.consume()
                            }
                        }
                    }
                }
            },
    ) {
        frame.rows.forEachIndexed { index, row ->
            val y = index * rowHeight
            for (run in row) {
                var foreground = run.foreground?.let { Color(it) } ?: colors.consoleText
                var background = run.background?.let { Color(it) } ?: colors.console
                if (run.inverse) {
                    val original = foreground
                    foreground = background
                    background = original
                }
                val position = Offset(run.column * columnWidth, y)
                if (background != colors.console) {
                    drawRect(background, position, Size(run.length * columnWidth, rowHeight))
                }
                if (run.text.isNotEmpty()) {
                    drawText(
                        measurer, run.text,
                        style = style.copy(
                            color = foreground.copy(alpha = if (run.dim) .65f else 1f),
                            fontWeight = if (run.bold) FontWeight.Bold else FontWeight.Normal,
                            fontStyle = if (run.italic) FontStyle.Italic else FontStyle.Normal,
                            textDecoration = if (run.underlined) TextDecoration.Underline else TextDecoration.None,
                        ),
                        topLeft = position, softWrap = false, maxLines = 1,
                    )
                }
            }
        }

        val start = selectionStart
        val end = selectionEnd
        if (start != null && end != null && start != end) {
            val first = minOf(start, end, terminalPointOrder)
            val last = maxOf(start, end, terminalPointOrder)
            for (index in frame.rows.indices) {
                val row = index - frame.scrollback
                if (row !in first.row..last.row) continue
                val left = if (row == first.row) first.column else 0
                val right = if (row == last.row) last.column + 1 else frame.columns
                drawRect(
                    colors.blue.copy(alpha = .30f),
                    Offset(left * columnWidth, index * rowHeight),
                    Size((right - left) * columnWidth, rowHeight),
                )
            }
        }

        val cursor = frame.cursor
        if (cursor != null && cursorBlinkOn) {
            val position = Offset(cursor.column * columnWidth, cursor.row * rowHeight)
            val color = colors.consoleText.copy(alpha = if (focused) .72f else .32f)
            when (frame.cursorShape) {
                CursorShape.STEADY_UNDERLINE, CursorShape.BLINK_UNDERLINE ->
                    drawRect(color, position + Offset(0f, rowHeight - 2.dp.toPx()), Size(columnWidth, 2.dp.toPx()))
                CursorShape.STEADY_VERTICAL_BAR, CursorShape.BLINK_VERTICAL_BAR ->
                    drawRect(color, position, Size(2.dp.toPx(), rowHeight))
                else -> drawRect(color.copy(alpha = color.alpha * .45f), position, Size(columnWidth, rowHeight))
            }
        }

        if (frame.historyRows > 0) {
            val height = (size.height * frame.rows.size / (frame.rows.size + frame.historyRows))
                .coerceIn(minOf(16.dp.toPx(), size.height), size.height)
            val y = (size.height - height) * (1f - frame.scrollback.toFloat() / frame.historyRows)
            val width = 3.dp.toPx()
            drawRect(colors.consoleText.copy(alpha = .3f), Offset(size.width - width, y), Size(width, height))
        }
    }
}

private val terminalPointOrder = compareBy<TerminalPoint> { it.row }.thenBy { it.column }

private class TerminalKeyboard(private val terminal: TerminalSession) {
    private val mac = "mac" in System.getProperty("os.name").lowercase(Locale.ROOT)
    private var highSurrogate: Char? = null

    fun handle(event: KeyEvent, copy: () -> String?, onInput: () -> Unit): Boolean {
        if (event.id == KeyEvent.KEY_TYPED) {
            val character = event.keyChar
            if (character == KeyEvent.CHAR_UNDEFINED || Character.isISOControl(character) || event.isMetaDown) return false
            if (character.isHighSurrogate()) {
                highSurrogate = character
                return true
            }
            val leading = highSurrogate
            highSurrogate = null
            val text = if (leading != null && character.isLowSurrogate()) "$leading$character" else character.toString()
            val useEscape = !mac && event.isAltDown && !event.isAltGraphDown
            terminal.send(if (useEscape) "\u001b$text" else text)
            onInput()
            return true
        }
        if (event.id != KeyEvent.KEY_PRESSED) return false

        val clipboardShortcut = if (mac) event.isMetaDown else event.isControlDown && event.isShiftDown
        if (clipboardShortcut && event.keyCode == KeyEvent.VK_C) {
            val text = copy()
            if (text != null) runCatching {
                Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
            }
            return true
        }
        if (clipboardShortcut && event.keyCode == KeyEvent.VK_V) {
            val text = runCatching {
                Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String
            }.getOrNull()
            if (text != null) {
                terminal.paste(text)
                onInput()
            }
            return true
        }
        if (event.isMetaDown) return false
        if (event.isControlDown && !event.isAltGraphDown) {
            val key = event.keyCode
            val control = when (key) {
                in KeyEvent.VK_A..KeyEvent.VK_Z -> key - KeyEvent.VK_A + 1
                KeyEvent.VK_SPACE -> 0
                KeyEvent.VK_OPEN_BRACKET -> 27
                KeyEvent.VK_BACK_SLASH -> 28
                KeyEvent.VK_CLOSE_BRACKET -> 29
                else -> null
            }
            if (control != null) {
                terminal.send(control.toChar().toString())
                onInput()
                return true
            }
        }
        var modifiers = 0
        if (event.isShiftDown) modifiers = modifiers or InputEvent.SHIFT_MASK
        if (event.isControlDown) modifiers = modifiers or InputEvent.CTRL_MASK
        if (event.isAltDown) modifiers = modifiers or InputEvent.ALT_MASK
        // The terminal encoder leaves plain Tab to the host UI.
        if (event.keyCode == KeyEvent.VK_TAB && modifiers == 0 && !event.isAltGraphDown && terminal.isOpen()) {
            terminal.send("\t")
            onInput()
            return true
        }
        return terminal.sendKey(event.keyCode, modifiers).also { handled -> if (handled) onInput() }
    }
}
