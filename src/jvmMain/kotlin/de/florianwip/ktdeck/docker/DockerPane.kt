package de.florianwip.ktdeck.docker

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.florianwip.ktdeck.components.ConnectionCard
import de.florianwip.ktdeck.components.DeckAction
import de.florianwip.ktdeck.components.DeckButton
import de.florianwip.ktdeck.components.DeckButtonStyle
import de.florianwip.ktdeck.components.DeckIcon
import de.florianwip.ktdeck.components.DeckTextButton
import de.florianwip.ktdeck.components.DeckTheme
import de.florianwip.ktdeck.components.DeckTooltip
import de.florianwip.ktdeck.components.Glyph
import de.florianwip.ktdeck.i18n.LocalStrings
import de.florianwip.ktdeck.i18n.TextId

@Composable
internal fun DockerPane(state: DockerPaneState, connect: () -> Unit) {
    ConnectionCard(Modifier.fillMaxSize().padding(start = 3.dp, top = 3.dp, end = 3.dp, bottom = 2.dp)) {
        if (state.connectedProfile == null) {
            DockerConnectionPrompt(state, connect)
        } else {
            DockerInventory(state)
        }
    }
}

@Composable
private fun DockerConnectionPrompt(state: DockerPaneState, connect: () -> Unit) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val showPrompt = maxWidth >= 220.dp && maxHeight >= 145.dp
        Column(
            Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (state.opening) {
                Text(strings(TextId.DOCKER_CONNECTING), color = colors.ink, fontSize = 13.sp,
                    textAlign = TextAlign.Center)
            } else {
                if (showPrompt) {
                    Box(
                        Modifier.size(42.dp).background(colors.tint, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        DeckIcon(Glyph.ARCHIVE, color = colors.blue, fontSize = 22.sp)
                    }
                    Text(strings(TextId.DOCKER_CONNECT_DETAIL), color = colors.muted, fontSize = 12.sp,
                        textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                state.error?.let { DockerNotice(strings(it), error = true) }
                DeckButton(strings(TextId.CONNECT), Glyph.LINK, DeckButtonStyle.PRIMARY, onClick = connect)
            }
        }
    }
}

@Composable
private fun DockerInventory(state: DockerPaneState) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    var view by remember { mutableStateOf(DockerView.CONTAINERS) }
    var onlyUnused by remember { mutableStateOf(false) }
    var selectedContainerIds by remember { mutableStateOf(emptySet<String>()) }
    var selectedImageKeys by remember { mutableStateOf(emptySet<Pair<String, String>>()) }
    var removal by remember { mutableStateOf<DockerImageRemoval?>(null) }
    var buildForm by remember { mutableStateOf<DockerBuildForm?>(null) }
    val snapshot = state.snapshot
    val images = snapshot?.images.orEmpty()
    val visibleImages = remember(images, onlyUnused) {
        if (onlyUnused) images.filter { it.containerCount == 0 } else images
    }
    val visibleContainers = remember(snapshot, view) {
        when (view) {
            DockerView.CONTAINERS -> snapshot?.containers.orEmpty()
            DockerView.PROJECTS -> snapshot?.projects.orEmpty().flatMap { it.containers }
            DockerView.IMAGES -> emptyList()
        }
    }
    val visibleContainerIds = remember(visibleContainers) { visibleContainers.map { it.id }.toSet() }
    val removableImages = remember(view, visibleImages) {
        if (view == DockerView.IMAGES) visibleImages.filter { it.containerCount == 0 } else emptyList()
    }
    val removableImageKeys = remember(removableImages) { removableImages.map { it.selectionKey }.toSet() }
    LaunchedEffect(visibleContainerIds, removableImageKeys) {
        selectedContainerIds = selectedContainerIds.intersect(visibleContainerIds)
        selectedImageKeys = selectedImageKeys.intersect(removableImageKeys)
    }
    val selectedContainers = remember(visibleContainers, selectedContainerIds) {
        visibleContainers.filter { it.id in selectedContainerIds }
    }
    val selectedImages = remember(removableImages, selectedImageKeys) {
        removableImages.filter { it.selectionKey in selectedImageKeys }
    }
    val containerScroll = rememberLazyListState()
    val projectScroll = rememberLazyListState()
    val imageScroll = rememberLazyListState()
    val scroll = when (view) {
        DockerView.CONTAINERS -> containerScroll
        DockerView.PROJECTS -> projectScroll
        DockerView.IMAGES -> imageScroll
    }
    val empty = when (view) {
        DockerView.CONTAINERS -> snapshot?.containers.isNullOrEmpty()
        DockerView.PROJECTS -> snapshot?.projects.isNullOrEmpty()
        DockerView.IMAGES -> visibleImages.isEmpty()
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxWidth < 420.dp
        val paneWidth = maxWidth
        val inlineBuild = paneWidth >= 570.dp
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    for (tab in DockerView.entries) {
                        DockerTab(strings(tab.label), tab.glyph, view == tab,
                            Modifier.weight(1f, fill = false), compact) {
                            if (view != tab) {
                                view = tab
                                selectedContainerIds = emptySet()
                                selectedImageKeys = emptySet()
                            }
                        }
                    }
                }
                if (inlineBuild) {
                    DockerBuildMenu(enabled = !state.busy) { kind -> buildForm = DockerBuildForm(kind) }
                }
                DeckAction(Glyph.REFRESH, strings(TextId.REFRESH), enabled = !state.busy, onClick = state::refresh)
            }
            if (!inlineBuild) {
                Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.End) {
                    DockerBuildMenu(enabled = !state.busy) { kind -> buildForm = DockerBuildForm(kind) }
                }
            }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.blue)
            else HorizontalDivider(color = colors.line)
            state.error?.let { DockerNotice(strings(it), error = true) }
            state.status?.let { DockerNotice(strings(it), error = false) }
            if (view == DockerView.IMAGES) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 32.dp).toggleable(onlyUnused, enabled = !state.busy, role = Role.Checkbox) {
                        onlyUnused = it
                        imageScroll.requestScrollToItem(0)
                    }.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Checkbox(checked = onlyUnused, onCheckedChange = null, enabled = !state.busy)
                    Text(strings(TextId.DOCKER_ONLY_UNUSED), color = colors.ink, fontSize = 12.sp)
                }
                HorizontalDivider(color = colors.line)
            }
            val selectableCount = visibleContainerIds.size + removableImageKeys.size
            val selectedCount = selectedContainers.size + selectedImages.size
            if (selectableCount > 0) {
                DockerSelectionToolbar(
                    selectedCount, selectableCount, paneWidth, enabled = !state.busy,
                    selectAll = {
                        selectedContainerIds = visibleContainerIds
                        selectedImageKeys = removableImageKeys
                    },
                    clear = {
                        selectedContainerIds = emptySet()
                        selectedImageKeys = emptySet()
                    },
                ) {
                    if (view == DockerView.IMAGES) {
                        val label = strings(TextId.DOCKER_REMOVE_SELECTED_IMAGES)
                        DockerOperation(Glyph.DELETE, label, label, !state.busy) {
                            removal = DockerImageRemoval(selectedImages, batch = true)
                        }
                    } else {
                        DockerLifecycleActions(strings(TextId.DOCKER_SELECTED_CONTAINERS), selectedContainers, state, paneWidth)
                    }
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (snapshot != null && !empty) {
                    LazyColumn(Modifier.fillMaxSize().padding(end = 11.dp), state = scroll) {
                        when (view) {
                            DockerView.CONTAINERS -> items(snapshot.containers, key = { it.id }) { container ->
                                DockerContainerRow(container, state, paneWidth, selected = container.id in selectedContainerIds) {
                                    selectedContainerIds = selectedContainerIds.toggled(container.id)
                                }
                            }
                            DockerView.PROJECTS -> for (project in snapshot.projects) {
                                item(key = "project:${project.name}") {
                                    val memberIds = project.containers.map { it.id }
                                    val selection = when (memberIds.count { it in selectedContainerIds }) {
                                        0 -> ToggleableState.Off
                                        memberIds.size -> ToggleableState.On
                                        else -> ToggleableState.Indeterminate
                                    }
                                    DockerProjectRow(project, state, paneWidth, selection,
                                        toggleSelection = {
                                            selectedContainerIds = if (selection == ToggleableState.On) {
                                                selectedContainerIds - memberIds.toSet()
                                            } else selectedContainerIds + memberIds
                                        },
                                        openBuild = { buildForm = DockerBuildForm(DockerBuildKind.COMPOSE, project) },
                                    )
                                }
                                items(project.containers, key = { "member:${it.id}" }) { container ->
                                    DockerContainerRow(container, state, paneWidth, member = true,
                                        selected = container.id in selectedContainerIds) {
                                        selectedContainerIds = selectedContainerIds.toggled(container.id)
                                    }
                                }
                            }
                            DockerView.IMAGES -> items(visibleImages, key = { it.selectionKey }) { image ->
                                DockerImageRow(image, state, paneWidth, selected = image.selectionKey in selectedImageKeys,
                                    toggleSelection = { selectedImageKeys = selectedImageKeys.toggled(image.selectionKey) },
                                    confirmRemove = { removal = DockerImageRemoval(listOf(image), batch = false) })
                            }
                        }
                    }
                    if (scroll.canScrollForward || scroll.canScrollBackward) {
                        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.matchParentSize().wrapContentWidth(Alignment.End))
                    }
                } else if (snapshot != null && !state.busy) {
                    val emptyMessage = if (view == DockerView.IMAGES && onlyUnused) TextId.DOCKER_NO_UNUSED_IMAGES else view.empty
                    Text(strings(emptyMessage), Modifier.align(Alignment.Center).padding(10.dp), color = colors.muted,
                        fontSize = 13.sp, textAlign = TextAlign.Center)
                }
            }
        }
    }

    removal?.let { request ->
        val eligible = if (request.batch) selectedImages else removableImages
        val canRemove = !state.busy && request.images.isNotEmpty() && eligible.containsAll(request.images)
        DockerRemovalDialog(request, canRemove, dismiss = { removal = null }) {
            removal = null
            if (request.batch) state.removeImages(request.images) else state.removeImage(request.images.single())
        }
    }
    buildForm?.let { DockerBuildDialog(it, state, dismiss = { buildForm = null }) }
}

private data class DockerImageRemoval(val images: List<DockerImage>, val batch: Boolean)

private val DockerImage.selectionKey get() = id to target

private fun <T> Set<T>.toggled(key: T): Set<T> = if (key in this) this - key else this + key

private enum class DockerView(val label: TextId, val empty: TextId, val glyph: Glyph) {
    CONTAINERS(TextId.DOCKER_CONTAINERS, TextId.DOCKER_NO_CONTAINERS, Glyph.ARCHIVE),
    PROJECTS(TextId.DOCKER_PROJECTS, TextId.DOCKER_NO_PROJECTS, Glyph.GRID),
    IMAGES(TextId.DOCKER_IMAGES, TextId.DOCKER_NO_IMAGES, Glyph.LAYERS)
}

@Composable
private fun DockerSelectionToolbar(
    selectedCount: Int,
    selectableCount: Int,
    paneWidth: Dp,
    enabled: Boolean,
    selectAll: () -> Unit,
    clear: () -> Unit,
    actions: @Composable () -> Unit,
) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val allLabel = strings(TextId.DOCKER_SELECT_VISIBLE)
    val clearLabel = strings(TextId.DOCKER_CLEAR_SELECTION)
    val canSelectAll = enabled && selectedCount < selectableCount
    Column(
        Modifier.fillMaxWidth().background(colors.field).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (selectedCount == 0) {
            DeckButton(allLabel, Glyph.CHECK, enabled = canSelectAll, onClick = selectAll)
        } else {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(strings(TextId.DOCKER_SELECTION_COUNT, selectedCount), Modifier.weight(1f),
                    color = colors.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                if (paneWidth < 420.dp) {
                    DeckAction(Glyph.CHECK, allLabel, enabled = canSelectAll, onClick = selectAll)
                    DeckAction(Glyph.CLOSE, clearLabel, enabled = enabled, onClick = clear)
                } else {
                    DeckButton(allLabel, Glyph.CHECK, enabled = canSelectAll, onClick = selectAll)
                    DeckButton(clearLabel, Glyph.CLOSE, enabled = enabled, onClick = clear)
                }
            }
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                actions()
            }
        }
    }
    HorizontalDivider(color = colors.line)
}

@Composable
private fun DockerRemovalDialog(request: DockerImageRemoval, canRemove: Boolean, dismiss: () -> Unit, remove: () -> Unit) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val label = strings(if (request.batch) TextId.DOCKER_REMOVE_SELECTED_IMAGES else TextId.DOCKER_REMOVE_IMAGE)
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(label) },
        text = {
            if (request.batch) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings(TextId.DOCKER_REMOVE_SELECTED_PROMPT, request.images.size))
                    val scroll = rememberLazyListState()
                    SelectionContainer {
                        Box(Modifier.fillMaxWidth()) {
                            LazyColumn(
                                Modifier.fillMaxWidth().heightIn(max = 160.dp).padding(end = 11.dp),
                                state = scroll,
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                items(request.images, key = { it.selectionKey }) { image ->
                                    Text(image.target, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = colors.ink)
                                }
                            }
                            if (scroll.canScrollForward || scroll.canScrollBackward) {
                                VerticalScrollbar(rememberScrollbarAdapter(scroll),
                                    Modifier.matchParentSize().wrapContentWidth(Alignment.End))
                            }
                        }
                    }
                }
            } else {
                Text(strings(TextId.DOCKER_REMOVE_IMAGE_PROMPT, request.images.single().target))
            }
        },
        dismissButton = { DeckTextButton(strings(TextId.CANCEL), color = colors.muted, onClick = dismiss) },
        confirmButton = {
            DeckTextButton(label, enabled = canRemove, color = colors.red) {
                if (canRemove) remove()
            }
        },
    )
}

@Composable
private fun DockerTab(
    label: String,
    glyph: Glyph,
    selected: Boolean,
    modifier: Modifier,
    compact: Boolean,
    select: () -> Unit,
) {
    Box(modifier) {
        DeckTooltip(label) {
            DeckButton(label, glyph, if (selected) DeckButtonStyle.SELECTED else DeckButtonStyle.QUIET,
                iconOnly = compact, onClick = select)
        }
    }
}

@Composable
private fun DockerContainerRow(
    container: DockerContainer,
    state: DockerPaneState,
    paneWidth: Dp,
    member: Boolean = false,
    selected: Boolean,
    toggleSelection: () -> Unit,
) {
    val colors = DeckTheme.colors
    val strings = LocalStrings.current
    val statusText = when (container.state) {
        DockerContainerState.CREATED -> TextId.DOCKER_STATE_CREATED
        DockerContainerState.RESTARTING -> TextId.DOCKER_STATE_RESTARTING
        DockerContainerState.RUNNING -> TextId.DOCKER_STATE_RUNNING
        DockerContainerState.REMOVING -> TextId.DOCKER_STATE_REMOVING
        DockerContainerState.PAUSED -> TextId.DOCKER_STATE_PAUSED
        DockerContainerState.EXITED -> TextId.DOCKER_STATE_EXITED
        DockerContainerState.DEAD -> TextId.DOCKER_STATE_DEAD
        DockerContainerState.UNKNOWN -> TextId.DOCKER_STATE_UNKNOWN
    }
    val statusColor = when (container.state) {
        DockerContainerState.RUNNING -> colors.green
        DockerContainerState.CREATED, DockerContainerState.EXITED, DockerContainerState.DEAD -> colors.red
        else -> colors.muted
    }
    DockerEntry(
        detailIndent = if (member) 12.dp else 0.dp,
        glyph = Glyph.ARCHIVE.takeIf { paneWidth >= 260.dp && !member },
        inlineActions = paneWidth >= 720.dp,
        selection = { DockerSelectionCheckbox(container.name, ToggleableState(selected), !state.busy, toggleSelection) },
        details = {
            DockerEntryTitle(container.name)
            DockerEntryDetail(container.image)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(strings(statusText), color = statusColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                if (container.status.isNotBlank()) {
                    Text(container.status, color = colors.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
    ) {
        DockerLifecycleActions(container.name, listOf(container), state, paneWidth)
    }
}

@Composable
private fun DockerProjectRow(
    project: DockerComposeProject,
    state: DockerPaneState,
    paneWidth: Dp,
    selection: ToggleableState,
    toggleSelection: () -> Unit,
    openBuild: () -> Unit,
) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val running = project.containers.count { it.state == DockerContainerState.RUNNING }
    DockerEntry(
        modifier = Modifier.background(colors.field),
        glyph = Glyph.GRID.takeIf { paneWidth >= 260.dp },
        inlineActions = paneWidth >= 825.dp,
        selection = { DockerSelectionCheckbox(project.name, selection, !state.busy, toggleSelection) },
        details = {
            DockerEntryTitle(project.name)
            DockerEntryDetail(strings(TextId.DOCKER_PROJECT_RUNNING_COUNT, running, project.containers.size))
        },
    ) {
        DockerOperation(Glyph.BUILD, strings(TextId.DOCKER_BUILD), strings(TextId.DOCKER_BUILD_PROJECT_NAMED, project.name),
            !state.busy, iconOnly = paneWidth < 525.dp, run = openBuild)
        DockerLifecycleActions(project.name, project.containers, state, paneWidth)
    }
}

@Composable
private fun DockerImageRow(
    image: DockerImage,
    state: DockerPaneState,
    paneWidth: Dp,
    selected: Boolean,
    toggleSelection: () -> Unit,
    confirmRemove: () -> Unit,
) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    val reference = image.reference
    val count = image.containerCount
    DockerEntry(
        glyph = Glyph.LAYERS.takeIf { paneWidth >= 260.dp },
        inlineActions = paneWidth >= 490.dp,
        selection = {
            DockerSelectionCheckbox(image.target, ToggleableState(selected && count == 0), !state.busy && count == 0, toggleSelection)
        },
        details = {
            DockerEntryTitle(image.repository ?: strings(TextId.DOCKER_UNTAGGED_IMAGE))
            (image.tag ?: image.digest)?.let { DockerEntryDetail(it) }
            val id = image.id.removePrefix("sha256:").take(12)
            DockerEntryDetail(listOf(id, image.size).filter(String::isNotBlank).joinToString(" · "))
            val usage = when (count) {
                null -> strings(TextId.DOCKER_IMAGE_USAGE_UNKNOWN)
                0 -> strings(TextId.DOCKER_IMAGE_UNUSED)
                else -> strings(TextId.DOCKER_IMAGE_USED, count)
            }
            val usageColor = when (count) {
                null -> colors.muted
                0 -> colors.green
                else -> colors.blue
            }
            Text(usage, color = usageColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        },
    ) {
        DockerOperation(Glyph.DOWNLOAD, strings(dockerPullLabel(paneWidth)), strings(TextId.DOCKER_REPULL_IMAGE_NAMED, image.target),
            !state.busy && reference != null, tooltip = strings(TextId.DOCKER_PULL_HELP)) {
            state.repullImage(image)
        }
        DockerOperation(Glyph.DELETE, strings(TextId.DOCKER_REMOVE_IMAGE), strings(TextId.DOCKER_REMOVE_IMAGE_NAMED, image.target),
            !state.busy && count == 0, iconOnly = paneWidth < 405.dp, run = confirmRemove)
    }
}

@Composable
private fun DockerEntry(
    modifier: Modifier = Modifier,
    detailIndent: Dp = 0.dp,
    glyph: Glyph?,
    inlineActions: Boolean,
    selection: @Composable () -> Unit,
    details: @Composable ColumnScope.() -> Unit,
    actions: @Composable () -> Unit,
) {
    val colors = DeckTheme.colors
    val row = modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp)
    if (inlineActions) {
        Row(
            row,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DockerEntryDetails(Modifier.weight(1f).padding(start = detailIndent), glyph, selection, details)
            actions()
        }
    } else {
        Column(row, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            DockerEntryDetails(Modifier.fillMaxWidth().padding(start = detailIndent), glyph, selection, details)
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                actions()
            }
        }
    }
    HorizontalDivider(color = colors.line)
}

@Composable
private fun DockerEntryDetails(
    modifier: Modifier,
    glyph: Glyph?,
    selection: @Composable () -> Unit,
    details: @Composable ColumnScope.() -> Unit,
) {
    val colors = DeckTheme.colors
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        selection()
        if (glyph != null) {
            Box(Modifier.size(31.dp).background(colors.tint, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                DeckIcon(glyph, color = colors.onTint)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp), content = details)
    }
}

@Composable
private fun DockerSelectionCheckbox(target: String, selection: ToggleableState, enabled: Boolean, toggle: () -> Unit) {
    val label = LocalStrings.current(TextId.DOCKER_SELECT_ENTRY, target)
    DeckTooltip(label) {
        Box(
            Modifier.size(26.dp).triStateToggleable(selection, enabled = enabled, role = Role.Checkbox, onClick = toggle)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            TriStateCheckbox(state = selection, onClick = null, enabled = enabled)
        }
    }
}

@Composable
private fun DockerEntryTitle(text: String) {
    Text(text, color = DeckTheme.colors.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun DockerEntryDetail(text: String) {
    Text(text, color = DeckTheme.colors.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun DockerLifecycleActions(name: String, containers: List<DockerContainer>, state: DockerPaneState, paneWidth: Dp) {
    val strings = LocalStrings.current
    val iconsOnly = paneWidth < 565.dp
    DockerOperation(Glyph.PLAY, strings(TextId.DOCKER_START), strings(TextId.DOCKER_START_NAMED, name),
        !state.busy && containers.any { it.state.canStart }, iconOnly = iconsOnly) {
        state.start(containers)
    }
    DockerOperation(Glyph.STOP, strings(TextId.DOCKER_STOP), strings(TextId.DOCKER_STOP_NAMED, name),
        !state.busy && containers.any { it.state.canStop }, iconOnly = iconsOnly) {
        state.stop(containers)
    }
    DockerOperation(Glyph.RESTART, strings(TextId.DOCKER_RESTART), strings(TextId.DOCKER_RESTART_NAMED, name),
        !state.busy && containers.any { it.state.canRestart }, iconOnly = iconsOnly) {
        state.restart(containers)
    }
    DockerOperation(Glyph.DOWNLOAD, strings(dockerPullLabel(paneWidth)), strings(TextId.DOCKER_PULL_NAMED, name),
        !state.busy, tooltip = strings(TextId.DOCKER_PULL_HELP)) {
        state.pullImages(containers)
    }
}

private fun dockerPullLabel(paneWidth: Dp): TextId = if (paneWidth < 270.dp) TextId.DOCKER_PULL_SHORT else TextId.DOCKER_PULL

@Composable
private fun DockerOperation(
    glyph: Glyph,
    label: String,
    description: String,
    enabled: Boolean,
    iconOnly: Boolean = false,
    tooltip: String = description,
    run: () -> Unit,
) {
    DeckTooltip(tooltip) {
        DeckButton(label, glyph, DeckButtonStyle.OUTLINE, enabled,
            modifier = Modifier.semantics { contentDescription = description }, iconOnly = iconOnly, onClick = run)
    }
}

@Composable
private fun DockerNotice(text: String, error: Boolean) {
    val colors = DeckTheme.colors
    SelectionContainer(Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
        Text(text, color = if (error) colors.red else colors.muted, fontSize = 12.sp,
            maxLines = if (error) 3 else 2, overflow = TextOverflow.Ellipsis)
    }
}
