package de.florianwip.ktdeck

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.florianwip.ktdeck.about.AboutDialog
import de.florianwip.ktdeck.about.ChangelogDialog
import de.florianwip.ktdeck.about.ReleaseInformation
import de.florianwip.ktdeck.components.DeckButton
import de.florianwip.ktdeck.components.DeckButtonStyle
import de.florianwip.ktdeck.components.DeckField
import de.florianwip.ktdeck.components.DeckTextButton
import de.florianwip.ktdeck.components.DeckTheme
import de.florianwip.ktdeck.components.Glyph
import de.florianwip.ktdeck.files.SftpTransferSettings
import de.florianwip.ktdeck.i18n.DeckStrings
import de.florianwip.ktdeck.i18n.LanguageOption
import de.florianwip.ktdeck.i18n.LocalStrings
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.updates.UpdateState
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.nio.file.Path
import kotlinx.coroutines.launch

@Composable
internal fun SettingsPage(app: DeckState, saveWorkspace: () -> Unit, installUpdate: () -> Unit) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val preferences = app.preferences
    val scroll = rememberScrollState()
    var showAbout by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.align(Alignment.TopCenter).padding(horizontal = 22.dp).widthIn(max = 730.dp)
                .fillMaxSize().verticalScroll(scroll).padding(top = 18.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(strings(TextId.SETTINGS), fontSize = 23.sp, fontWeight = FontWeight.Bold)
            SettingsSection(strings(TextId.UPDATES)) {
                PreferenceSwitch(
                    strings(TextId.UPDATE_CHECK_ON_STARTUP), strings(TextId.UPDATE_CHECK_ON_STARTUP_DETAIL),
                    preferences.checkUpdatesOnStartup
                ) { app.updatePreferences(app.preferences.copy(checkUpdatesOnStartup = it)) }
                HorizontalDivider(color = colors.line)
                UpdateControls(app.updates, installUpdate = installUpdate)
            }

            SettingsSection(strings(TextId.APPEARANCE)) {
                PreferenceChoice(
                    strings(TextId.LANGUAGE), preferences.language,
                    listOf(LanguageOption.SYSTEM to strings(TextId.SYSTEM), LanguageOption.GERMAN to strings(TextId.GERMAN),
                        LanguageOption.ENGLISH to strings(TextId.ENGLISH))
                ) { app.updatePreferences(app.preferences.copy(language = it)) }
                HorizontalDivider(color = colors.line)
                PreferenceChoice(
                    strings(TextId.THEME), preferences.theme,
                    listOf(ThemeOption.SYSTEM to strings(TextId.SYSTEM), ThemeOption.LIGHT to strings(TextId.LIGHT),
                        ThemeOption.DARK to strings(TextId.DARK))
                ) { app.updatePreferences(app.preferences.copy(theme = it)) }
            }

            SettingsSection(strings(TextId.STARTUP_SECTION)) {
                PreferenceChoice(
                    strings(TextId.STARTUP_BEHAVIOR), preferences.startup,
                    listOf(StartupOption.ASK to strings(TextId.ASK), StartupOption.RESUME to strings(TextId.RESUME),
                        StartupOption.EMPTY to strings(TextId.START_EMPTY))
                ) { app.updatePreferences(app.preferences.copy(startup = it)) }
                HorizontalDivider(color = colors.line)
                PreferenceSwitch(strings(TextId.AUTO_SAVE), strings(TextId.AUTO_SAVE_DETAIL), preferences.autosave) {
                    app.updatePreferences(app.preferences.copy(autosave = it))
                }
                HorizontalDivider(color = colors.line)
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DeckButton(strings(TextId.SAVE_SESSION), Glyph.SAVE, style = DeckButtonStyle.OUTLINE) {
                        app.scope.launch { app.saveWorkspace(report = true) }
                    }
                    app.saveStatus?.let { Text(strings(it), color = colors.muted, fontSize = 12.sp) }
                }
                Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DeckButton(strings(TextId.SAVE_WORKSPACE), Glyph.SAVE,
                        style = DeckButtonStyle.OUTLINE, enabled = !app.savingWorkspace, onClick = saveWorkspace)
                    Text(app.workspaceSaveStatus?.let(strings::invoke) ?: app.workspace.tab.displayName(strings),
                        color = colors.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp)) {
                    DeckButton(strings(TextId.OPEN_SAVED_WORKSPACE), Glyph.FOLDER, style = DeckButtonStyle.OUTLINE,
                        onClick = app::showSavedWorkspaces)
                }
            }

            SettingsSection(strings(TextId.FILE_EDITOR_SECTION)) {
                PreferenceSwitch(strings(TextId.HIDDEN_FILES), strings(TextId.HIDDEN_FILES_DETAIL), preferences.showHidden) {
                    app.updatePreferences(app.preferences.copy(showHidden = it))
                }
                HorizontalDivider(color = colors.line)
                FontSizeChoice(strings, TextId.EDITOR_FONT, preferences.editorFontSize) {
                    app.updatePreferences(app.preferences.copy(editorFontSize = it))
                }
                HorizontalDivider(color = colors.line)
                FontSizeChoice(strings, TextId.TERMINAL_FONT, preferences.terminalFontSize) {
                    app.updatePreferences(app.preferences.copy(terminalFontSize = it))
                }
            }

            SettingsSection(strings(TextId.SFTP_TRANSFER_SETTINGS)) {
                val transfers = preferences.sftpTransfers
                PreferenceChoice(strings(TextId.SFTP_PARALLEL), transfers.parallel,
                    SftpTransferSettings.parallelRange.map { it to it.toString() }) { value ->
                    app.updatePreferences(app.preferences.copy(sftpTransfers = app.preferences.sftpTransfers.copy(parallel = value)))
                }
                HorizontalDivider(color = colors.line)
                BandwidthChoice(strings(TextId.SFTP_UPLOAD_LIMIT), transfers.uploadKiB) { value ->
                    app.updatePreferences(app.preferences.copy(sftpTransfers = app.preferences.sftpTransfers.copy(uploadKiB = value)))
                }
                HorizontalDivider(color = colors.line)
                BandwidthChoice(strings(TextId.SFTP_DOWNLOAD_LIMIT), transfers.downloadKiB) { value ->
                    app.updatePreferences(app.preferences.copy(sftpTransfers = app.preferences.sftpTransfers.copy(downloadKiB = value)))
                }
                HorizontalDivider(color = colors.line)
                PreferenceSwitch(strings(TextId.SFTP_UPLOAD_HIDDEN), strings(TextId.SFTP_UPLOAD_HIDDEN_DETAIL), transfers.includeHidden) { value ->
                    app.updatePreferences(app.preferences.copy(sftpTransfers = app.preferences.sftpTransfers.copy(includeHidden = value)))
                }
                HorizontalDivider(color = colors.line)
                PreferenceSwitch(strings(TextId.SFTP_SHOW_PROGRESS), strings(TextId.SFTP_SHOW_PROGRESS_DETAIL), transfers.showProgress) { value ->
                    app.updatePreferences(app.preferences.copy(sftpTransfers = app.preferences.sftpTransfers.copy(showProgress = value)))
                }
            }

            SettingsSection(strings(TextId.CONFIGURATION_SETTINGS)) {
                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings(TextId.CONFIGURATION_DETAIL), color = colors.muted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DeckButton(strings(TextId.IMPORT_CONFIGURATION), Glyph.FOLDER, style = DeckButtonStyle.OUTLINE,
                            enabled = !app.configurationBusy) {
                            configurationFileDialog(strings(TextId.IMPORT_CONFIGURATION), FileDialog.LOAD) { source ->
                                app.scope.launch { app.prepareConfigurationImport(source) }
                            }
                        }
                        DeckButton(strings(TextId.EXPORT_CONFIGURATION), Glyph.SAVE, style = DeckButtonStyle.OUTLINE,
                            enabled = !app.configurationBusy) {
                            configurationFileDialog(strings(TextId.EXPORT_CONFIGURATION), FileDialog.SAVE) { destination ->
                                app.scope.launch { app.exportConfiguration(destination) }
                            }
                        }
                    }
                    app.configurationStatus?.let { Text(strings(it), color = colors.muted, fontSize = 12.sp) }
                }
            }
            Box(Modifier.padding(start = 2.dp)) {
                DeckButton(strings(TextId.ABOUT_APP), Glyph.INFO, style = DeckButtonStyle.OUTLINE) {
                    showAbout = true
                }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
    if (showAbout) AboutDialog { showAbout = false }
}

@Composable
private fun UpdateControls(updates: UpdateState, installUpdate: () -> Unit) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val uriHandler = LocalUriHandler.current
    val available = updates.available
    val changelog = ReleaseInformation.changelog
    var releaseLinkFailed by remember(available) { mutableStateOf(false) }
    var showChangelog by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            DeckButton(strings(TextId.UPDATE_CHECK), Glyph.REFRESH, style = DeckButtonStyle.OUTLINE, enabled = !updates.busy) {
                releaseLinkFailed = false
                updates.check()
            }
            if (changelog != null) {
                DeckButton(strings(TextId.CHANGELOG), Glyph.DOCUMENT, style = DeckButtonStyle.OUTLINE) {
                    showChangelog = true
                }
            }
        }

        if (available != null) {
            Text(strings(TextId.UPDATE_AVAILABLE, available.version), color = colors.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            if (available.installerName == null) {
                Text(strings(TextId.UPDATE_MANUAL_INSTALL), color = colors.muted, fontSize = 12.sp)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (available.installerName != null) {
                    DeckButton(strings(TextId.UPDATE_INSTALL), Glyph.DOWNLOAD, style = DeckButtonStyle.PRIMARY,
                        enabled = !updates.busy, onClick = installUpdate)
                }
                DeckTextButton(strings(TextId.UPDATE_VIEW_RELEASE)) {
                    releaseLinkFailed = runCatching { uriHandler.openUri(available.releaseUrl) }.isFailure
                }
            }
        }

        if (updates.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        updates.status?.let { Text(strings(it), color = colors.muted, fontSize = 12.sp) }
        if (releaseLinkFailed) Text(strings(TextId.UPDATE_OPEN_RELEASE_FAILED), color = colors.red, fontSize = 12.sp)
    }

    if (showChangelog && changelog != null) {
        ChangelogDialog(version = null, markdown = changelog) { showChangelog = false }
    }
}

private fun configurationFileDialog(title: String, mode: Int, select: (Path) -> Unit) {
    EventQueue.invokeLater {
        val dialog = FileDialog(null as Frame?, title, mode)
        try {
            if (mode == FileDialog.SAVE) dialog.file = "ktDeck-configuration.zip"
            dialog.isVisible = true
            dialog.files.firstOrNull()?.toPath()?.let(select)
        } finally {
            dialog.dispose()
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    val colors = DeckTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, Modifier.padding(start = 2.dp), color = colors.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Column(Modifier.fillMaxWidth().background(colors.paper, shape).border(1.dp, colors.line, shape)) {
            content()
        }
    }
}

@Composable
private fun BandwidthChoice(label: String, value: Int, select: (Int) -> Unit) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    var input by remember(value) { mutableStateOf(value.toString()) }
    val rate = input.toIntOrNull()?.takeIf { it in 0..SftpTransferSettings.MAX_RATE_KIB }
    val apply = { if (rate != null && rate != value) select(rate) }
    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, fontSize = 13.sp)
            Text(strings(TextId.SFTP_RATE_DETAIL), color = colors.muted, fontSize = 12.sp)
        }
        DeckField(strings(TextId.SFTP_RATE_UNIT), input,
            { if (it.isEmpty() || it.all { digit -> digit in '0'..'9' } && it.length <= 7) input = it },
            Modifier.width(110.dp).semantics { contentDescription = label }.onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || (event.key != Key.Enter && event.key != Key.NumPadEnter)) {
                    return@onPreviewKeyEvent false
                }
                apply()
                true
            },
            KeyboardOptions(keyboardType = KeyboardType.Number))
        DeckTextButton(strings(TextId.APPLY), enabled = rate != null && rate != value, onClick = apply)
    }
}

@Composable
private fun <T> PreferenceChoice(label: String, value: T, options: List<Pair<T, String>>, select: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val current = options.first { it.first == value }.second
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 13.sp)
        Box {
            DeckButton(current, Glyph.EXPAND, style = DeckButtonStyle.OUTLINE,
                modifier = Modifier.widthIn(max = 290.dp).semantics { contentDescription = label }) { expanded = true }
            DropdownMenu(expanded, { expanded = false }) {
                for ((option, choice) in options) {
                    DropdownMenuItem(text = { Text(choice) }, onClick = {
                        expanded = false
                        select(option)
                    })
                }
            }
        }
    }
}

@Composable
private fun FontSizeChoice(strings: DeckStrings, label: TextId, value: Int, select: (Int) -> Unit) {
    PreferenceChoice(strings(label), value, DeckPreferences.fontSizes.map { it to strings(TextId.FONT_SIZE, it) }, select)
}

@Composable
private fun PreferenceSwitch(label: String, detail: String, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch, onValueChange = change).padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, fontSize = 13.sp)
            Text(detail, color = DeckTheme.colors.muted, fontSize = 12.sp)
        }
        Switch(checked = enabled, onCheckedChange = null)
    }
}
