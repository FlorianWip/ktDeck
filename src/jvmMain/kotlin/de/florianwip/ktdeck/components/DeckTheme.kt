package de.florianwip.ktdeck.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class DeckColors(
    val canvas: Color,
    val paper: Color,
    val field: Color,
    val line: Color,
    val controlLine: Color,
    val ink: Color,
    val muted: Color,
    val blue: Color,
    val primary: Color,
    val primaryHover: Color,
    val tint: Color,
    val artDetail: Color,
    val onTint: Color,
    val console: Color,
    val consoleText: Color,
    val green: Color,
    val red: Color
) {
    val onPrimary = Color.White
}

private val LightColors = DeckColors(
    canvas = Color(0xFFF3F6FB),
    paper = Color(0xFFFFFFFF),
    field = Color(0xFFF6F8FC),
    line = Color(0xFFE2E8F2),
    controlLine = Color(0xFF7486A0),
    ink = Color(0xFF142440),
    muted = Color(0xFF576985),
    blue = Color(0xFF245AD9),
    primary = Color(0xFF245AD9),
    primaryHover = Color(0xFF1B49B7),
    tint = Color(0xFFEAF1FF),
    artDetail = Color(0xFFC8D8F7),
    onTint = Color(0xFF17459F),
    console = Color(0xFF16243A),
    consoleText = Color(0xFFE6EFFC),
    green = Color(0xFF137458),
    red = Color(0xFFA32E42)
)

private val DarkColors = DeckColors(
    canvas = Color(0xFF101827),
    paper = Color(0xFF182337),
    field = Color(0xFF111B2C),
    line = Color(0xFF304058),
    controlLine = Color(0xFF627694),
    ink = Color(0xFFEDF3FD),
    muted = Color(0xFFABBAD2),
    blue = Color(0xFF8CB4FF),
    primary = Color(0xFF3067D7),
    primaryHover = Color(0xFF2757BA),
    tint = Color(0xFF253C5D),
    artDetail = Color(0xFF465F86),
    onTint = Color(0xFFDFEAFF),
    console = Color(0xFF101827),
    consoleText = Color(0xFFDEE9F8),
    green = Color(0xFF88DFBC),
    red = Color(0xFFFFA8B5)
)

private val LocalDeckColors = staticCompositionLocalOf { LightColors }

internal object DeckTheme {

    val colors: DeckColors
        @Composable get() = LocalDeckColors.current

    @Composable
    operator fun invoke(dark: Boolean, content: @Composable () -> Unit) {
        val palette = if (dark) DarkColors else LightColors
        val scheme = if (dark) darkColorScheme() else lightColorScheme()
        CompositionLocalProvider(LocalDeckColors provides palette) {
            MaterialTheme(
                colorScheme = scheme.copy(
                    primary = palette.primary,
                    onPrimary = palette.onPrimary,
                    primaryContainer = palette.tint,
                    onPrimaryContainer = palette.onTint,
                    secondary = palette.primary,
                    onSecondary = palette.onPrimary,
                    secondaryContainer = palette.tint,
                    onSecondaryContainer = palette.onTint,
                    surface = palette.paper,
                    surfaceDim = palette.canvas,
                    surfaceBright = palette.paper,
                    surfaceContainerLowest = palette.field,
                    surfaceContainerLow = palette.field,
                    surfaceContainer = palette.paper,
                    surfaceContainerHigh = palette.paper,
                    surfaceContainerHighest = palette.field,
                    onSurface = palette.ink,
                    onSurfaceVariant = palette.muted,
                    background = palette.canvas,
                    onBackground = palette.ink,
                    outline = palette.controlLine,
                    outlineVariant = palette.line,
                    error = palette.red
                )
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides palette.ink,
                    LocalTextSelectionColors provides TextSelectionColors(palette.blue, palette.blue.copy(alpha = 0.22f)),
                    content = content
                )
            }
        }
    }
}

internal enum class Glyph(val character: Char) {
    FOLDER('\ue2c7'),
    FOLDER_ADD('\ue2cc'),
    FILE('\ue24d'),
    DOCUMENT('\ue873'),
    NOTES('\ue8d2'),
    PDF('\ue415'),
    IMAGE('\ue3f4'),
    AUDIO('\ue3a1'),
    VIDEO('\ue02c'),
    ARCHIVE('\ueb2c'),
    CODE('\ue86f'),
    TABLE('\ue265'),
    SLIDES('\ue41b'),
    DATABASE('\ue1db'),
    FONT('\ue167'),
    LINK('\ue157'),
    DEVICES('\ue30c'),
    SERVER('\ue875'),
    TRANSFERS('\ue8d5'),
    PLUS('\ue145'),
    UPLOAD('\uf09b'),
    DOWNLOAD('\uf090'),
    UP('\ue5d8'),
    REFRESH('\ue5d5'),
    RESTART('\uf053'),
    BUILD('\ue869'),
    PLAY('\ue037'),
    STOP('\ue047'),
    DELETE('\ue872'),
    LAYERS('\ue53b'),
    EXPAND('\ue5c5'),
    MORE('\ueae1'),
    LOCK('\ue897'),
    UNLINK('\ue16f'),
    CLOSE('\ue5cd'),
    EDIT('\ue3c9'),
    GRID('\ue9b0'),
    SPLIT_BELOW('\ue947'),
    SPLIT_RIGHT('\ue949'),
    SETTINGS('\ue8b8'),
    INFO('\ue88e'),
    TERMINAL('\ueb8e'),
    COPY('\ue14d'),
    CHECK('\ue5ca'),
    SAVE('\ue161')
}

private val Icons = FontFamily(Font("de/florianwip/ktdeck/icons/MaterialIconsOutlined-Regular.otf"))

@Composable
internal fun DeckIcon(
    glyph: Glyph,
    description: String? = null,
    modifier: Modifier = Modifier,
    color: Color = DeckTheme.colors.ink,
    fontSize: TextUnit = 17.sp
) {
    Text(
        glyph.character.toString(),
        modifier.clearAndSetSemantics { if (description != null) contentDescription = description },
        color = color,
        fontFamily = Icons,
        fontSize = fontSize,
        lineHeight = fontSize * (19f / 17f),
        maxLines = 1
    )
}

@Composable
internal fun DeckAction(
    glyph: Glyph,
    label: String,
    enabled: Boolean = true,
    color: Color = DeckTheme.colors.muted,
    onClick: () -> Unit
) {
    DeckTooltip(label) {
        IconButton(onClick, Modifier.size(30.dp), enabled = enabled) {
            DeckIcon(glyph, label, color = if (enabled) color else color.copy(alpha = 0.5f))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DeckTooltip(label: String, content: @Composable () -> Unit) {
    val colors = DeckTheme.colors
    val shape = RoundedCornerShape(6.dp)
    TooltipArea(
        tooltip = {
            Text(
                label,
                Modifier.background(colors.paper, shape).border(1.dp, colors.line, shape)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                color = colors.ink,
                fontSize = 12.sp
            )
        },
        content = content
    )
}

internal enum class DeckButtonStyle { QUIET, OUTLINE, SELECTED, PRIMARY }

@Composable
internal fun DeckButton(
    label: String,
    glyph: Glyph,
    style: DeckButtonStyle = DeckButtonStyle.QUIET,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    iconOnly: Boolean = false,
    onClick: () -> Unit
) {
    val colors = DeckTheme.colors
    val background = when (style) {
        DeckButtonStyle.PRIMARY -> colors.primary
        DeckButtonStyle.SELECTED -> colors.tint
        DeckButtonStyle.QUIET, DeckButtonStyle.OUTLINE -> Color.Transparent
    }
    val foreground = when {
        !enabled -> colors.muted
        style == DeckButtonStyle.PRIMARY -> colors.onPrimary
        style == DeckButtonStyle.SELECTED -> colors.onTint
        else -> colors.ink
    }
    val iconColor = if (enabled && style == DeckButtonStyle.OUTLINE) colors.blue else foreground
    val selection = if (style == DeckButtonStyle.SELECTED) Modifier.semantics { selected = true } else Modifier
    val size = if (iconOnly) Modifier.size(34.dp) else Modifier.height(34.dp)
    Button(
        onClick,
        modifier = modifier.then(size).then(selection),
        enabled = enabled,
        shape = RoundedCornerShape(7.dp),
        border = if (style == DeckButtonStyle.OUTLINE) BorderStroke(1.dp, colors.line) else null,
        contentPadding = PaddingValues(horizontal = if (iconOnly) 0.dp else 10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = background,
            contentColor = foreground,
            disabledContainerColor = if (style == DeckButtonStyle.PRIMARY) colors.field else Color.Transparent,
            disabledContentColor = colors.muted
        )
    ) {
        DeckIcon(glyph, description = if (iconOnly) label else null, color = iconColor)
        if (!iconOnly) {
            Text(label, Modifier.padding(start = 6.dp), color = foreground, fontSize = 13.sp,
                fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun DeckTextButton(
    label: String,
    enabled: Boolean = true,
    color: Color = DeckTheme.colors.blue,
    onClick: () -> Unit
) {
    TextButton(onClick, enabled = enabled, colors = ButtonDefaults.textButtonColors(contentColor = color)) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun DeckField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    floatingLabel: Boolean = true
) {
    val colors = DeckTheme.colors
    val fieldHint: @Composable () -> Unit = { Text(label) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = fieldHint.takeIf { floatingLabel },
        placeholder = fieldHint.takeUnless { floatingLabel },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium,
        shape = RoundedCornerShape(7.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = colors.blue,
            unfocusedBorderColor = colors.controlLine,
            focusedLabelColor = colors.blue,
            unfocusedLabelColor = colors.muted,
            cursorColor = colors.blue
        ),
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation
    )
}
