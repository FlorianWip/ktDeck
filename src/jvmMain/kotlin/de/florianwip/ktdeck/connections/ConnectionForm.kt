package de.florianwip.ktdeck.connections

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import de.florianwip.ktdeck.components.DeckAction
import de.florianwip.ktdeck.components.DeckButton
import de.florianwip.ktdeck.components.DeckButtonStyle
import de.florianwip.ktdeck.components.DeckField
import de.florianwip.ktdeck.components.DeckIcon
import de.florianwip.ktdeck.components.DeckTextButton
import de.florianwip.ktdeck.components.DeckTheme
import de.florianwip.ktdeck.components.Glyph
import de.florianwip.ktdeck.i18n.LocalStrings
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.workspaces.WorkspaceState
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConnectionForm(
    initialProfile: Profile?,
    mode: WorkspaceState.Mode?,
    profiles: List<Profile>,
    heading: TextId?,
    onDismiss: () -> Unit,
    onSubmit: (profile: Profile, secret: CharArray, save: Boolean) -> Unit
) {
    var profile by remember(initialProfile, mode) { mutableStateOf(initialProfile) }
    var pendingConnection by remember(initialProfile, mode) { mutableStateOf<UUID?>(null) }
    val showProfiles = mode != null && profiles.isNotEmpty()
    var name by remember(profile, mode) { mutableStateOf(profile?.name.orEmpty()) }
    var hostname by remember(profile, mode) { mutableStateOf(profile?.host.orEmpty()) }
    var port by remember(profile, mode) { mutableStateOf(profile?.port?.toString() ?: "22") }
    var username by remember(profile, mode) { mutableStateOf(profile?.user.orEmpty()) }
    var useKey by remember(profile, mode) { mutableStateOf(profile?.usesKey() == true) }
    var keyPath by remember(profile, mode) { mutableStateOf(profile?.keyFile?.toString().orEmpty()) }
    var command by remember(profile, mode) { mutableStateOf(profile?.sftpCommand.orEmpty()) }
    var password by remember(profile, mode) { mutableStateOf("") }
    var save by remember(profile, mode) { mutableStateOf(true) }
    var error by remember(profile, mode) { mutableStateOf<String?>(null) }

    val nameFocus = remember { FocusRequester() }
    val hostFocus = remember { FocusRequester() }
    val portFocus = remember { FocusRequester() }
    val userFocus = remember { FocusRequester() }
    val keyFocus = remember { FocusRequester() }
    val secretFocus = remember { FocusRequester() }
    val strings = LocalStrings.current
    val colors = DeckTheme.colors

    fun selectProfile(selected: Profile?) {
        pendingConnection = null
        if (profile?.id != selected?.id) {
            password = ""
            profile = selected
        }
    }

    fun dismiss() {
        password = ""
        onDismiss()
    }

    fun submit() {
        val host = hostname.trim().removeSurrounding("[", "]")
        if (host.isEmpty() || '/' in host || '@' in host || host.any(Char::isWhitespace)) {
            error = strings(TextId.INVALID_HOST)
            hostFocus.requestFocus()
            return
        }

        val user = username.trim()
        if (user.isEmpty()) {
            error = strings(TextId.ENTER_USERNAME)
            userFocus.requestFocus()
            return
        }

        val number = port.trim().toIntOrNull()
        if (number == null || number !in 1..65535) {
            error = strings(TextId.INVALID_PORT)
            portFocus.requestFocus()
            return
        }

        var keyFile: Path? = null
        if (useKey) {
            if (keyPath.isBlank()) {
                error = strings(TextId.SELECT_PRIVATE_KEY)
                keyFocus.requestFocus()
                return
            }
            keyFile = try {
                Path.of(keyPath).toAbsolutePath().normalize()
            } catch (_: InvalidPathException) {
                error = strings(TextId.INVALID_KEY_PATH)
                keyFocus.requestFocus()
                return
            }
            if (mode != null && (!Files.isRegularFile(keyFile) || !Files.isReadable(keyFile))) {
                error = strings(TextId.UNREADABLE_KEY)
                keyFocus.requestFocus()
                return
            }
        }

        if (mode != null && !useKey && password.isEmpty()) {
            error = strings(TextId.ENTER_PASSWORD)
            secretFocus.requestFocus()
            return
        }

        val updated = Profile(
            id = profile?.id ?: UUID.randomUUID(),
            name = name.trim().ifEmpty { host },
            host = host,
            port = number,
            user = user,
            keyFile = keyFile,
            sftpCommand = command
        )
        val secret = if (mode == null) CharArray(0) else password.toCharArray()
        password = ""
        try {
            onSubmit(updated, secret, mode == null || save)
        } catch (failure: Exception) {
            secret.fill('\u0000')
            throw failure
        }
    }

    val title = heading?.let { strings(it) } ?: when (mode) {
        WorkspaceState.Mode.SSH -> strings(TextId.SSH_CONNECTION)
        WorkspaceState.Mode.SFTP -> strings(TextId.SFTP_CONNECTION)
        WorkspaceState.Mode.DOCKER -> strings(TextId.DOCKER_CONNECTION)
        else -> if (profile == null) strings(TextId.NEW_CONNECTION_TARGET) else strings(TextId.EDIT_CONNECTION_TARGET)
    }
    BasicAlertDialog(
        onDismissRequest = ::dismiss,
        modifier = Modifier.width(if (showProfiles) 704.dp else 460.dp).padding(10.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(Modifier.fillMaxWidth().semantics { paneTitle = title }, shape = RoundedCornerShape(12.dp),
            color = colors.paper, border = BorderStroke(1.dp, colors.line)) {
            Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(34.dp).background(colors.tint, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                        val icon = when (mode) {
                            WorkspaceState.Mode.SSH -> Glyph.TERMINAL
                            WorkspaceState.Mode.DOCKER -> Glyph.ARCHIVE
                            else -> Glyph.SERVER
                        }
                        DeckIcon(icon, color = colors.blue)
                    }
                    Text(title, color = colors.ink, fontSize = 18.sp)
                }
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    val sidebarWidth = if (maxWidth < 550.dp) 160.dp else 196.dp
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (showProfiles) {
                            ConnectionProfiles(
                                profiles, profile, Modifier.width(sidebarWidth),
                                onSelect = ::selectProfile,
                                onConnect = { selected ->
                                    selectProfile(selected)
                                    pendingConnection = selected.id
                                }
                            )
                        }
                        val scroll = rememberScrollState()
                        Box(Modifier.weight(1f).heightIn(max = 485.dp)) {
                            val scrollable = scroll.canScrollBackward || scroll.canScrollForward
                            Column(
                                Modifier.fillMaxWidth().padding(end = if (scrollable) 10.dp else 0.dp)
                                    .verticalScroll(scroll).onPreviewKeyEvent { event ->
                                        val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
                                        if (event.type != KeyEventType.KeyDown || !enter) return@onPreviewKeyEvent false
                                        submit()
                                        true
                                    },
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    DeckField(strings(TextId.PROFILE_NAME), name, { name = it }, Modifier.weight(1f).focusRequester(nameFocus))
                                    DeckField(strings(TextId.USERNAME), username, { username = it }, Modifier.weight(1f).focusRequester(userFocus))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    DeckField(strings(TextId.HOST), hostname, { hostname = it }, Modifier.weight(1f).focusRequester(hostFocus))
                                    DeckField(
                                        strings(TextId.PORT), port, { port = it }, Modifier.width(80.dp).focusRequester(portFocus),
                                        KeyboardOptions(keyboardType = KeyboardType.Number)
                                    )
                                }
                                Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    AuthenticationOption(strings(TextId.PASSWORD), !useKey) {
                                        if (useKey) password = ""
                                        useKey = false
                                    }
                                    AuthenticationOption(strings(TextId.SSH_KEY), useKey) {
                                        if (!useKey) password = ""
                                        useKey = true
                                    }
                                }
                                if (useKey) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        DeckField(strings(TextId.PRIVATE_KEY), keyPath, { keyPath = it },
                                            Modifier.weight(1f).focusRequester(keyFocus))
                                        DeckAction(Glyph.FOLDER, strings(TextId.CHOOSE_KEY)) { choosePrivateKey(strings(TextId.CHOOSE_PRIVATE_KEY)) { keyPath = it } }
                                    }
                                }
                                if (mode != null) {
                                    DeckField(
                                        label = if (useKey) strings(TextId.PASSPHRASE_OPTIONAL) else strings(TextId.PASSWORD),
                                        value = password,
                                        onValueChange = { password = it },
                                        modifier = Modifier.fillMaxWidth().focusRequester(secretFocus),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                        visualTransformation = PasswordVisualTransformation()
                                    )
                                }
                                if (mode == null || mode == WorkspaceState.Mode.SFTP) {
                                    DeckField(strings(TextId.SFTP_COMMAND_OPTIONAL), command, { command = it }, Modifier.fillMaxWidth())
                                }
                                LaunchedEffect(profile, mode) {
                                    if (pendingConnection != null) return@LaunchedEffect
                                    when {
                                        mode == null -> nameFocus.requestFocus()
                                        profile == null -> hostFocus.requestFocus()
                                        else -> secretFocus.requestFocus()
                                    }
                                }
                                LaunchedEffect(pendingConnection) {
                                    val target = pendingConnection ?: return@LaunchedEffect
                                    pendingConnection = null
                                    // The form fields and focus targets now belong to the requested profile.
                                    if (target == profile?.id) submit()
                                }
                            }
                            if (scrollable) {
                                VerticalScrollbar(rememberScrollbarAdapter(scroll),
                                    Modifier.matchParentSize().wrapContentWidth(Alignment.End).fillMaxHeight())
                            }
                        }
                    }
                }
                val formError = error
                if (formError != null) Text(formError, color = colors.red, fontSize = 12.sp)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (mode != null) {
                        Row(Modifier.toggleable(save, role = Role.Checkbox, onValueChange = { save = it }),
                            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = save, onCheckedChange = null)
                            Text(strings(TextId.SAVE_TARGET), color = colors.muted, fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    DeckTextButton(strings(TextId.CANCEL), color = colors.muted, onClick = ::dismiss)
                    if (mode == null) DeckButton(strings(TextId.SAVE), Glyph.SAVE, style = DeckButtonStyle.PRIMARY, onClick = ::submit)
                    else DeckButton(strings(TextId.CONNECT), Glyph.LINK, style = DeckButtonStyle.PRIMARY, onClick = ::submit)
                }
            }
        }
    }
}

@Composable
private fun ConnectionProfiles(
    profiles: List<Profile>,
    selected: Profile?,
    modifier: Modifier,
    onSelect: (Profile?) -> Unit,
    onConnect: (Profile) -> Unit
) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val shape = RoundedCornerShape(8.dp)
    Column(modifier.clip(shape).background(colors.field).border(1.dp, colors.line, shape).padding(6.dp)) {
        Text(strings(TextId.TARGETS), Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            color = colors.muted, fontSize = 12.sp)
        Column(Modifier.selectableGroup()) {
            ConnectionProfileRow(strings(TextId.NEW_CONNECTION), null, selected == null) { onSelect(null) }
            LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(profiles, key = { it.id }) { profile ->
                    ConnectionProfileRow(
                        profile.name, profile.endpoint(), profile.id == selected?.id,
                        onConnect = { onConnect(profile) },
                        onSelect = { onSelect(profile) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectionProfileRow(
    label: String,
    endpoint: String?,
    selected: Boolean,
    onConnect: (() -> Unit)? = null,
    onSelect: () -> Unit
) {
    val colors = DeckTheme.colors
    val shape = RoundedCornerShape(5.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(if (selected) colors.tint else colors.field)
            .semantics { this.selected = selected }
            .combinedClickable(role = Role.RadioButton, onDoubleClick = onConnect, onClick = onSelect)
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DeckIcon(if (endpoint == null) Glyph.PLUS else Glyph.SERVER, color = if (selected) colors.onTint else colors.blue)
        Column {
            Text(label, color = if (selected) colors.onTint else colors.ink, fontSize = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (endpoint != null) {
                Text(endpoint, color = if (selected) colors.onTint else colors.muted, fontSize = 11.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun AuthenticationOption(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, color = DeckTheme.colors.ink, fontSize = 13.sp)
    }
}

private fun choosePrivateKey(title: String, selected: (String) -> Unit) {
    EventQueue.invokeLater {
        val home = Path.of(System.getProperty("user.home"))
        val ssh = home.resolve(".ssh")
        val picker = FileDialog(null as Frame?, title, FileDialog.LOAD)
        try {
            picker.directory = (if (Files.isDirectory(ssh)) ssh else home).toString()
            picker.isVisible = true
            val file = picker.files.firstOrNull()
            if (file != null) selected(file.absolutePath)
        } finally {
            picker.dispose()
        }
    }
}
