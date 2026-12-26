package de.florianwip.ktdeck.terminals

import com.jediterm.core.compatibility.Point
import com.jediterm.core.input.MouseEvent
import com.jediterm.core.input.MouseWheelEvent
import com.jediterm.core.util.TermSize
import com.jediterm.terminal.CursorShape
import com.jediterm.terminal.ProcessTtyConnector
import com.jediterm.terminal.RequestOrigin
import com.jediterm.terminal.TerminalDisplay
import com.jediterm.terminal.TerminalOutputStream
import com.jediterm.terminal.TextStyle.Option
import com.jediterm.terminal.TtyBasedArrayDataStream
import com.jediterm.terminal.TtyConnector
import com.jediterm.terminal.emulator.ColorPaletteImpl
import com.jediterm.terminal.emulator.JediEmulator
import com.jediterm.terminal.emulator.mouse.MouseFormat
import com.jediterm.terminal.emulator.mouse.MouseMode
import com.jediterm.terminal.model.JediTerminal
import com.jediterm.terminal.model.SelectionUtil
import com.jediterm.terminal.model.StyleState
import com.jediterm.terminal.model.TerminalSelection
import com.jediterm.terminal.model.TerminalTextBuffer
import com.jediterm.terminal.util.CharUtils
import com.pty4j.PtyProcess
import com.pty4j.PtyProcessBuilder
import com.pty4j.WinSize
import de.florianwip.ktdeck.LocalizedIOException
import de.florianwip.ktdeck.connections.Profile
import de.florianwip.ktdeck.connections.ProfileStore
import de.florianwip.ktdeck.connections.SshConnection
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.message
import java.io.IOException
import java.io.InputStreamReader
import java.time.Duration
import java.util.EnumSet
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import org.apache.sshd.client.channel.ChannelShell
import org.apache.sshd.client.channel.ClientChannelEvent
import org.apache.sshd.common.channel.PtyChannelConfiguration

internal data class TerminalPoint(val column: Int, val row: Int)

internal data class TerminalRun(
    val column: Int,
    val length: Int,
    val text: String,
    val foreground: Int?,
    val background: Int?,
    val bold: Boolean,
    val italic: Boolean,
    val underlined: Boolean,
    val inverse: Boolean,
    val dim: Boolean,
)

internal data class TerminalFrame(
    val rows: List<List<TerminalRun>>,
    val columns: Int,
    val historyRows: Int,
    val scrollback: Int,
    val cursor: TerminalPoint?,
    val cursorShape: CursorShape,
    val reportMouse: Boolean,
)

/** A local or remote PTY with an independent xterm emulator and scrollback buffer. */
internal class TerminalSession private constructor(private val connector: TtyConnector) : AutoCloseable {
    private val open = AtomicBoolean(true)
    private val stopped = CompletableFuture<Void>()
    private val changes = AtomicLong()
    private val output = Executors.newSingleThreadExecutor(Thread.ofVirtual().name("ktDeck terminal input").factory())
    private val requestedSize = AtomicReference(TermSize(COLUMNS, ROWS))
    private val display = Display(changes)
    private val styles = StyleState()
    private val buffer = TerminalTextBuffer(COLUMNS, ROWS, styles, HISTORY_ROWS)
    private val terminal = JediTerminal(display, buffer, styles)

    init {
        buffer.addModelListener { changes.incrementAndGet() }
        terminal.setAltSendsEscape(true)
        terminal.setTerminalOutput(object : TerminalOutputStream {
            override fun sendBytes(bytes: ByteArray, userInput: Boolean) {
                enqueue { connector.write(bytes) }
            }

            override fun sendString(text: String, userInput: Boolean) {
                send(text)
            }
        })
    }

    fun isOpen(): Boolean = open.get()

    fun onClose(callback: Runnable) {
        stopped.whenComplete { _, _ -> callback.run() }
    }

    override fun close() {
        if (!open.compareAndSet(true, false)) return
        display.setCursorVisible(false)
        output.shutdownNow()
        Thread.startVirtualThread {
            try {
                connector.close()
            } catch (failure: RuntimeException) {
                logger.log(System.Logger.Level.DEBUG, "Could not close the terminal", failure)
            } finally {
                stopped.complete(null)
            }
        }
    }

    internal fun revision(): Long = changes.get()

    internal fun frame(scrollback: Int): TerminalFrame {
        buffer.lock()
        try {
            val historyRows = if (buffer.isUsingAlternateBuffer) 0 else buffer.historyLinesCount
            val offset = scrollback.coerceIn(0, historyRows)
            val rows = List(buffer.height) { row ->
                val runs = mutableListOf<TerminalRun>()
                var column = 0
                buffer.getLine(row - offset).forEachEntry { entry ->
                    val count = minOf(entry.length, buffer.width - column)
                    if (count > 0) {
                        val style = entry.style
                        val text = if (entry.isNul || style.hasOption(Option.HIDDEN)) {
                            ""
                        } else {
                            entry.text.subSequence(0, count).toString().filter { it != CharUtils.DWC }
                        }
                        runs.add(
                            TerminalRun(
                                column, count, text,
                                style.foreground?.let { palette.getForeground(it).rgb },
                                style.background?.let { palette.getBackground(it).rgb },
                                style.hasOption(Option.BOLD), style.hasOption(Option.ITALIC),
                                style.hasOption(Option.UNDERLINED), style.hasOption(Option.INVERSE),
                                style.hasOption(Option.DIM),
                            ),
                        )
                        column += count
                    }
                }
                runs
            }
            return TerminalFrame(
                rows, buffer.width, historyRows, offset,
                display.cursor.takeIf { offset == 0 && display.cursorVisible }?.let {
                    TerminalPoint(it.column.coerceIn(0, buffer.width - 1), it.row.coerceIn(0, buffer.height - 1))
                },
                display.cursorShape, display.mouseMode != MouseMode.MOUSE_REPORTING_NONE,
            )
        } finally {
            buffer.unlock()
        }
    }

    internal fun selection(start: TerminalPoint, end: TerminalPoint): String {
        buffer.lock()
        try {
            val selection = TerminalSelection(Point(start.column, start.row), Point(end.column, end.row))
            return SelectionUtil.getSelectionText(selection, buffer)
        } finally {
            buffer.unlock()
        }
    }

    internal fun send(text: String) {
        enqueue { connector.write(text) }
    }

    internal fun sendKey(keyCode: Int, modifiers: Int): Boolean {
        val bytes = terminal.getCodeForKey(keyCode, modifiers) ?: return false
        enqueue { connector.write(bytes) }
        return true
    }

    internal fun paste(text: String) {
        val normalized = text.replace("\r\n", "\r").replace('\n', '\r')
        send(if (display.bracketedPaste) "\u001b[200~$normalized\u001b[201~" else normalized)
    }

    internal fun resize(columns: Int, rows: Int) {
        val size = JediTerminal.ensureTermMinimumSize(TermSize(columns, rows))
        if (requestedSize.getAndSet(size) == size) return
        enqueue {
            if (requestedSize.get() == size) {
                terminal.resize(size, RequestOrigin.User)
                changes.incrementAndGet()
                try {
                    connector.resize(size)
                } catch (failure: IOException) {
                    if (open.get()) logger.log(System.Logger.Level.DEBUG, "Could not send the terminal size", failure)
                }
            }
        }
    }

    internal fun mousePressed(at: TerminalPoint, event: MouseEvent) {
        terminal.mousePressed(at.column, at.row, event)
    }

    internal fun mouseReleased(at: TerminalPoint, event: MouseEvent) {
        terminal.mouseReleased(at.column, at.row, event)
    }

    internal fun mouseMoved(at: TerminalPoint, event: MouseEvent, pressed: Boolean) {
        if (pressed) terminal.mouseDragged(at.column, at.row, event)
        else terminal.mouseMoved(at.column, at.row, event)
    }

    internal fun mouseScrolled(at: TerminalPoint, event: MouseWheelEvent) {
        terminal.mouseWheelMoved(at.column, at.row, event)
    }

    private fun enqueue(action: () -> Unit) {
        if (!open.get()) return
        try {
            output.execute {
                try {
                    if (open.get()) action()
                } catch (failure: IOException) {
                    if (open.get()) logger.log(System.Logger.Level.DEBUG, "Terminal-E/A fehlgeschlagen", failure)
                    close()
                }
            }
        } catch (_: RejectedExecutionException) {
            // Die Sitzung wurde parallel geschlossen.
        }
    }

    private fun start(): TerminalSession {
        Thread.startVirtualThread {
            val emulator = JediEmulator(TtyBasedArrayDataStream(connector), terminal)
            try {
                while (open.get() && emulator.hasNext()) emulator.next()
            } catch (failure: IOException) {
                if (open.get()) logger.log(System.Logger.Level.DEBUG, "Terminal process ended", failure)
            } finally {
                close()
            }
        }
        return this
    }

    companion object {
        private const val TERM = "xterm-256color"
        private const val HISTORY_ROWS = 5_000
        private const val COLUMNS = 80
        private const val ROWS = 24
        private val logger = System.getLogger(TerminalSession::class.java.name)
        private val palette = ColorPaletteImpl.XTERM_PALETTE

        /** Starts the platform shell with a native PTY. Execute off the UI thread. */
        fun openLocal(): TerminalSession {
            val windows = System.getProperty("os.name").lowercase(Locale.ROOT).startsWith("windows")
            val defaultShell = if (windows) "cmd.exe" else "/bin/sh"
            val executable = System.getenv(if (windows) "ComSpec" else "SHELL")
                ?.takeUnless { it.isBlank() } ?: defaultShell
            val environment = System.getenv().toMutableMap()
            environment["TERM"] = TERM
            var process: PtyProcess? = null
            try {
                process = PtyProcessBuilder(arrayOf(executable))
                    .setDirectory(System.getProperty("user.home"))
                    .setEnvironment(environment)
                    .setInitialColumns(COLUMNS)
                    .setInitialRows(ROWS)
                    .setRedirectErrorStream(true)
                    .setUseWinConPty(windows)
                    .start()
                return TerminalSession(LocalConnector(process)).start()
            } catch (failure: Throwable) {
                process?.destroy()
                if (failure is LinkageError) {
                    throw LocalizedIOException(message(TextId.TERMINAL_LIBRARY_FAILED), failure)
                }
                throw failure
            }
        }

        /** Authenticates and opens an SSH shell with a PTY. Execute off the UI thread. */
        fun openRemote(
            profile: Profile,
            secret: CharArray,
            store: ProfileStore,
            confirmHost: (String, String) -> Boolean,
        ): TerminalSession {
            val ssh = SshConnection.connect(profile, secret, store, confirmHost)
            try {
                val pty = PtyChannelConfiguration().apply {
                    ptyType = TERM
                    ptyColumns = COLUMNS
                    ptyLines = ROWS
                }
                val channel = ssh.session().createShellChannel(pty, emptyMap<String, String>())
                channel.setRedirectErrorStream(true)
                channel.open().verify(Duration.ofSeconds(12))
                return TerminalSession(RemoteConnector(ssh, channel, profile.endpoint())).start()
            } catch (failure: Throwable) {
                ssh.close()
                throw failure
            }
        }
    }

    private class Display(private val changes: AtomicLong) : TerminalDisplay {
        @Volatile var cursor = TerminalPoint(0, 0)
            private set
        @Volatile var cursorVisible = true
            private set
        @Volatile var cursorShape = CursorShape.STEADY_BLOCK
            private set
        @Volatile var mouseMode = MouseMode.MOUSE_REPORTING_NONE
            private set
        @Volatile var bracketedPaste = false
            private set
        @Volatile private var title = ""

        override fun setCursor(x: Int, y: Int) {
            cursor = TerminalPoint(x, y - 1)
            changes.incrementAndGet()
        }

        override fun setCursorShape(shape: CursorShape?) {
            cursorShape = shape ?: CursorShape.STEADY_BLOCK
            changes.incrementAndGet()
        }

        override fun setCursorVisible(visible: Boolean) {
            cursorVisible = visible
            changes.incrementAndGet()
        }

        override fun setBracketedPasteMode(enabled: Boolean) {
            bracketedPaste = enabled
        }

        override fun terminalMouseModeSet(mode: MouseMode) {
            mouseMode = mode
            changes.incrementAndGet()
        }

        override fun getWindowForeground() = com.jediterm.core.Color(0xE6EFFC)
        override fun getWindowBackground() = com.jediterm.core.Color(0x16243A)
        override fun beep() = Unit
        override fun scrollArea(top: Int, size: Int, dy: Int) = Unit
        override fun useAlternateScreenBuffer(enabled: Boolean) = Unit
        override fun getWindowTitle(): String = title
        override fun setWindowTitle(value: String) { title = value }
        override fun getSelection(): TerminalSelection? = null
        override fun setMouseFormat(format: MouseFormat) = Unit
        override fun ambiguousCharsAreDoubleWidth(): Boolean = false
    }

    private class LocalConnector(private val process: PtyProcess) : ProcessTtyConnector(process, Charsets.UTF_8) {
        override fun getName(): String = "Terminal"

        override fun resize(size: TermSize) {
            if (isConnected) process.winSize = WinSize(size.columns, size.rows)
        }
    }

    private class RemoteConnector(
        private val ssh: SshConnection,
        private val channel: ChannelShell,
        private val label: String,
    ) : TtyConnector {
        private val reader = InputStreamReader(channel.invertedOut, Charsets.UTF_8)

        override fun read(buffer: CharArray, offset: Int, length: Int): Int = reader.read(buffer, offset, length)

        override fun write(bytes: ByteArray) {
            channel.invertedIn.write(bytes)
            channel.invertedIn.flush()
        }

        override fun write(text: String) = write(text.toByteArray())

        override fun resize(size: TermSize) {
            if (isConnected) channel.sendWindowChange(size.columns, size.rows)
        }

        override fun waitFor(): Int {
            channel.waitFor(EnumSet.of(ClientChannelEvent.CLOSED), Duration.ZERO)
            return channel.exitStatus ?: 0
        }

        override fun isConnected(): Boolean = channel.isOpen
        override fun ready(): Boolean = reader.ready()
        override fun getName(): String = label

        override fun close() {
            try {
                channel.close(true)
            } finally {
                ssh.close()
            }
        }
    }
}
