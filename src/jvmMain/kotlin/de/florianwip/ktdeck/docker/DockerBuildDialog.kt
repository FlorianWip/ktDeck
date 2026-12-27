package de.florianwip.ktdeck.docker

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import de.florianwip.ktdeck.LocalizedIOException
import de.florianwip.ktdeck.components.DeckButton
import de.florianwip.ktdeck.components.DeckButtonStyle
import de.florianwip.ktdeck.components.DeckField
import de.florianwip.ktdeck.components.DeckTheme
import de.florianwip.ktdeck.components.Glyph
import de.florianwip.ktdeck.i18n.LocalStrings
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.UiMessage

internal enum class DockerBuildKind(val label: TextId) {
    COMPOSE(TextId.DOCKER_BUILD_COMPOSE), DOCKERFILE(TextId.DOCKER_BUILD_DOCKERFILE)
}

internal data class DockerBuildForm(val kind: DockerBuildKind, val project: DockerComposeProject? = null)

@Composable
internal fun DockerBuildMenu(enabled: Boolean, choose: (DockerBuildKind) -> Unit) {
    val strings = LocalStrings.current
    var expanded by remember(enabled) { mutableStateOf(false) }
    Box {
        DeckButton(strings(TextId.DOCKER_BUILD), Glyph.BUILD, DeckButtonStyle.OUTLINE, enabled) { expanded = true }
        DropdownMenu(expanded && enabled, { expanded = false }) {
            for (kind in DockerBuildKind.entries) {
                DropdownMenuItem(text = { Text(strings(kind.label)) }, onClick = {
                    expanded = false
                    choose(kind)
                })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DockerBuildDialog(form: DockerBuildForm, state: DockerPaneState, dismiss: () -> Unit) {
    val profile = state.connectedProfile ?: return
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val title = strings(form.kind.label)
    val source = form.project?.buildSource
    var composeFiles by remember(form) { mutableStateOf(source?.files.orEmpty().joinToString("\n")) }
    var directory by remember(form) { mutableStateOf(source?.projectDirectory.orEmpty()) }
    var projectName by remember(form) { mutableStateOf(form.project?.name.orEmpty()) }
    var dockerfile by remember(form) { mutableStateOf("") }
    var tag by remember(form) { mutableStateOf("") }
    var context by remember(form) { mutableStateOf("") }
    var noCache by remember(form) { mutableStateOf(false) }
    var pull by remember(form) { mutableStateOf(false) }
    var error by remember(form) { mutableStateOf<UiMessage?>(null) }
    LaunchedEffect(composeFiles, directory, projectName, dockerfile, tag, context) { error = null }
    val paths = composeFiles.lineSequence().filterNot(String::isBlank).toList()
    val contextPath = context.takeUnless(String::isBlank)
    val directoryPath = directory.takeUnless(String::isBlank)
    val compose = form.kind == DockerBuildKind.COMPOSE
    val hasRequiredFields = if (compose) paths.isNotEmpty() else dockerfile.isNotBlank() && tag.isNotBlank()
    val canBuild = !state.busy && hasRequiredFields

    BasicAlertDialog(
        onDismissRequest = dismiss,
        modifier = Modifier.width(490.dp).padding(10.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxWidth().semantics { paneTitle = title }, shape = RoundedCornerShape(12.dp),
            color = colors.paper, border = BorderStroke(1.dp, colors.line)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, color = colors.ink, fontSize = 18.sp)
                error?.let { Text(strings(it), color = colors.red, fontSize = 12.sp) }
                val scroll = rememberScrollState()
                Box(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 480.dp)) {
                    val scrollable = scroll.canScrollBackward || scroll.canScrollForward
                    Column(
                        Modifier.fillMaxWidth().padding(end = if (scrollable) 10.dp else 0.dp).verticalScroll(scroll),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Text(strings(TextId.DOCKER_BUILD_HOST_PATHS, profile.endpoint()), color = colors.ink, fontSize = 12.sp)
                        Text(strings(TextId.DOCKER_BUILD_CONTAINER_NOTE), color = colors.muted, fontSize = 12.sp)
                        if (compose) {
                            DockerComposeFiles(composeFiles, { composeFiles = it })
                            DeckField(strings(TextId.DOCKER_BUILD_PROJECT_DIRECTORY), directory, { directory = it }, Modifier.fillMaxWidth())
                            DeckField(strings(TextId.DOCKER_BUILD_PROJECT_NAME), projectName, { projectName = it }, Modifier.fillMaxWidth())
                        } else {
                            DeckField(strings(TextId.DOCKER_BUILD_DOCKERFILE_PATH), dockerfile, { dockerfile = it }, Modifier.fillMaxWidth())
                            DeckField(strings(TextId.DOCKER_BUILD_TAG), tag, { tag = it }, Modifier.fillMaxWidth())
                            DeckField(strings(TextId.DOCKER_BUILD_CONTEXT), context, { context = it }, Modifier.fillMaxWidth())
                            Text(strings(TextId.DOCKER_BUILD_CONTEXT_DEFAULT), color = colors.muted, fontSize = 12.sp)
                        }
                        DockerBuildOption(strings(TextId.DOCKER_BUILD_NO_CACHE), noCache) { noCache = it }
                        DockerBuildOption(strings(TextId.DOCKER_BUILD_PULL), pull) { pull = it }
                    }
                    if (scrollable) {
                        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.matchParentSize().wrapContentWidth(Alignment.End))
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()) {
                    DeckButton(strings(TextId.CANCEL), Glyph.CLOSE, onClick = dismiss)
                    DeckButton(strings(TextId.DOCKER_BUILD), Glyph.BUILD, DeckButtonStyle.PRIMARY, enabled = canBuild) {
                        if (!canBuild) return@DeckButton
                        try {
                            if (compose) {
                                val request = DockerComposeBuild(paths, directoryPath, projectName.trim().ifEmpty { null }, noCache, pull)
                                DockerCommands.buildCompose(request)
                                dismiss()
                                state.buildCompose(request)
                            } else {
                                val request = DockerfileBuild(dockerfile, tag.trim(), contextPath, noCache, pull)
                                DockerCommands.buildDockerfile(request)
                                dismiss()
                                state.buildDockerfile(request)
                            }
                        } catch (failure: LocalizedIOException) {
                            error = failure.text
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockerComposeFiles(value: String, onChange: (String) -> Unit) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(strings(TextId.DOCKER_BUILD_COMPOSE_FILES)) },
        minLines = 3,
        maxLines = 5,
        textStyle = MaterialTheme.typography.bodyMedium,
        shape = RoundedCornerShape(7.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = colors.blue,
            unfocusedBorderColor = colors.controlLine,
            focusedLabelColor = colors.blue,
            unfocusedLabelColor = colors.muted,
            cursorColor = colors.blue,
        ),
    )
}

@Composable
private fun DockerBuildOption(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 30.dp).toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Checkbox(checked, onCheckedChange = null)
        Text(label, color = DeckTheme.colors.ink, fontSize = 12.sp)
    }
}
