package de.florianwip.ktdeck.window

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.geom.Area
import java.util.Properties
import kotlin.math.roundToInt

internal const val MIN_WINDOW_WIDTH = 690
internal const val MIN_WINDOW_HEIGHT = 430

internal data class WindowBounds(val x: Int, val y: Int, val width: Int, val height: Int) {
    val size get() = DpSize(width.dp, height.dp)
    val position get() = WindowPosition.Absolute(x.dp, y.dp)

    fun sameSize(other: WindowBounds): Boolean = width == other.width && height == other.height

    fun fit(screenAreas: List<Rectangle>): WindowBounds {
        val usable = screenAreas.filterNot { it.isEmpty }
        if (usable.isEmpty()) return this
        val window = Rectangle(x, y, width, height)
        val offScreen = Area(window)
        for (area in usable) offScreen.subtract(Area(area))
        if (offScreen.isEmpty) return this

        val overlap = usable.map { it to window.intersection(it) }
            .filterNot { (_, intersection) -> intersection.isEmpty }
            .maxByOrNull { (_, intersection) -> intersection.width.toLong() * intersection.height }
        val screen = overlap?.first ?: usable.first()
        val fittedWidth = width.coerceIn(minOf(MIN_WINDOW_WIDTH, screen.width), screen.width)
        val fittedHeight = height.coerceIn(minOf(MIN_WINDOW_HEIGHT, screen.height), screen.height)
        val left = if (overlap == null) screen.x + (screen.width - fittedWidth) / 2
        else x.coerceIn(screen.x, screen.x + screen.width - fittedWidth)
        val top = if (overlap == null) screen.y + (screen.height - fittedHeight) / 2
        else y.coerceIn(screen.y, screen.y + screen.height - fittedHeight)
        return WindowBounds(left, top, fittedWidth, fittedHeight)
    }
}

/** The saved bounds describe the normal window, including when its last placement was fullscreen. */
internal data class DesktopWindowState(val bounds: WindowBounds, val placement: WindowPlacement) {
    fun properties(): Properties = Properties().apply {
        setProperty("x", bounds.x.toString())
        setProperty("y", bounds.y.toString())
        setProperty("width", bounds.width.toString())
        setProperty("height", bounds.height.toString())
        setProperty("placement", placement.name)
    }

    companion object {
        fun parse(values: Properties): DesktopWindowState? {
            val x = values.getProperty("x")?.toIntOrNull() ?: return null
            val y = values.getProperty("y")?.toIntOrNull() ?: return null
            val width = values.getProperty("width")?.toIntOrNull()?.takeIf { it > 0 } ?: return null
            val height = values.getProperty("height")?.toIntOrNull()?.takeIf { it > 0 } ?: return null
            if (width > Int.MAX_VALUE - maxOf(x, 0) || height > Int.MAX_VALUE - maxOf(y, 0)) return null
            val placement = WindowPlacement.entries.firstOrNull { it.name == values.getProperty("placement") }
                ?: WindowPlacement.Floating
            return DesktopWindowState(WindowBounds(x, y, width, height), placement)
        }
    }
}

internal data class WindowObservation(
    val bounds: WindowBounds?,
    val placement: WindowPlacement,
    val minimized: Boolean
)

internal fun WindowState.observe(): WindowObservation {
    val location = position as? WindowPosition.Absolute
    val width = size.width.value
    val height = size.height.value
    val bounds = if (location != null && location.x.value.isFinite() && location.y.value.isFinite() &&
        width.isFinite() && height.isFinite() && width >= 1 && height >= 1
    ) {
        WindowBounds(location.x.value.roundToInt(), location.y.value.roundToInt(), width.roundToInt(), height.roundToInt())
    } else null
    return WindowObservation(bounds, placement, isMinimized)
}

internal fun desktopWorkAreas(): List<Rectangle> {
    val environment = GraphicsEnvironment.getLocalGraphicsEnvironment()
    val toolkit = Toolkit.getDefaultToolkit()
    val primary = environment.defaultScreenDevice
    return (listOf(primary) + environment.screenDevices.filter { it !== primary }).map { device ->
        val screen = device.defaultConfiguration
        val bounds = screen.bounds
        val insets = toolkit.getScreenInsets(screen)
        Rectangle(
            bounds.x + insets.left, bounds.y + insets.top,
            bounds.width - insets.left - insets.right, bounds.height - insets.top - insets.bottom
        )
    }
}
