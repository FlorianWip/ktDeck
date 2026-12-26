package de.florianwip.ktdeck.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.florianwip.ktdeck.i18n.LocalStrings
import de.florianwip.ktdeck.i18n.TextId

internal enum class ConnectionKind(val glyph: Glyph, val title: TextId, val explanation: TextId, val shortTitle: TextId) {
    SFTP(
        Glyph.SERVER,
        TextId.SFTP_PROMPT_TITLE,
        TextId.SFTP_PROMPT_DESCRIPTION,
        TextId.CONNECT_SERVER
    ),
    SSH(
        Glyph.TERMINAL,
        TextId.SSH_PROMPT_TITLE,
        TextId.SSH_PROMPT_DESCRIPTION,
        TextId.CONNECT_SSH
    )
}

@Composable
internal fun ConnectionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val colors = DeckTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.clip(shape).background(colors.paper).border(1.dp, colors.line, shape).padding(1.dp)
    ) {
        content()
    }
}

@Composable
internal fun ConnectionPrompt(kind: ConnectionKind, opening: Boolean, connect: () -> Unit) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val heading = TextStyle(color = colors.ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)
    val description = TextStyle(color = colors.muted, fontSize = 12.sp)
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (opening) {
            Text(strings(TextId.CONNECTION_STARTING), Modifier.padding(horizontal = 6.dp),
                color = colors.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        } else {
            val textMeasurer = rememberTextMeasurer()
            val density = LocalDensity.current
            val explanationWidth = with(density) { textMeasurer.measure(strings(kind.explanation), description).size.width.toDp() }
            val compactTitleWidth = with(density) { textMeasurer.measure(strings(kind.shortTitle), heading).size.width.toDp() }
            val full = maxHeight >= 250.dp && maxWidth >= maxOf(350.dp, explanationWidth + 24.dp)
            val compactTitle = maxHeight >= 72.dp && maxWidth >= compactTitleWidth + 12.dp
            Column(Modifier.padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (full) {
                    ConnectionIllustration(kind.glyph)
                    Spacer(Modifier.height(10.dp))
                    Text(strings(kind.title), style = heading, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(7.dp))
                    Text(strings(kind.explanation), style = description, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(19.dp))
                } else if (compactTitle) {
                    Text(strings(kind.shortTitle), style = heading, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(7.dp))
                }
                ConnectButton(if (full) strings(TextId.CONNECT_SERVER) else strings(TextId.CONNECT), connect)
            }
        }
    }
}

@Composable
private fun ConnectButton(label: String, connect: () -> Unit) {
    val colors = DeckTheme.colors
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    val focused by interactions.collectIsFocusedAsState()
    val shape = RoundedCornerShape(5.5.dp)
    val focusRing = if (focused) Modifier.border(1.dp, colors.blue, shape) else Modifier
    Button(
        connect,
        Modifier.height(36.dp).then(focusRing),
        shape = shape,
        contentPadding = PaddingValues(horizontal = 14.dp),
        interactionSource = interactions,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (hovered || pressed || focused) colors.primaryHover else colors.primary,
            contentColor = colors.onPrimary
        )
    ) {
        DeckIcon(Glyph.LINK, modifier = Modifier.size(17.dp, 19.dp), color = colors.onPrimary)
        Text(label, Modifier.padding(start = 8.dp), color = colors.onPrimary, fontSize = 13.sp,
            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ConnectionIllustration(glyph: Glyph) {
    val colors = DeckTheme.colors
    val density = LocalDensity.current
    Box(Modifier.size(180.dp, 122.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val unit = 1.dp.toPx()
            fun point(x: Int, y: Int) = Offset(x * unit, y * unit)
            val center = point(90, 60)
            drawCircle(colors.tint, 48 * unit, center)
            drawCircle(colors.line, 57 * unit, center, style = Stroke(unit))
            for (x in listOf(15, 25, 155, 165)) {
                for (y in 42..82 step 10) drawCircle(colors.artDetail, unit, point(x, y))
            }
            val tile = point(55, 25)
            val tileSize = Size(70 * unit, 70 * unit)
            val corner = CornerRadius(10.5f * unit)
            drawRoundRect(
                Brush.linearGradient(listOf(colors.paper, colors.tint), point(58, 25), point(122, 94)),
                tile, tileSize, corner
            )
            drawRoundRect(colors.artDetail, tile, tileSize, corner, style = Stroke(unit))
            drawCircle(colors.paper, 13 * unit, point(122, 90))
            drawCircle(colors.tint, 11 * unit, point(122, 90))
        }
        Box(Modifier.offset(73.dp, 43.dp).size(34.dp), contentAlignment = Alignment.Center) {
            DeckIcon(glyph, color = colors.blue, fontSize = with(density) { 34.dp.toSp() })
        }
        Box(Modifier.offset(115.dp, 83.dp).size(13.dp), contentAlignment = Alignment.Center) {
            DeckIcon(Glyph.LOCK, color = colors.blue, fontSize = with(density) { 13.dp.toSp() })
        }
    }
}
