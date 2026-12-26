package de.florianwip.ktdeck.connections

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.florianwip.ktdeck.components.DeckAction
import de.florianwip.ktdeck.components.DeckButton
import de.florianwip.ktdeck.components.DeckButtonStyle
import de.florianwip.ktdeck.components.DeckIcon
import de.florianwip.ktdeck.components.DeckTheme
import de.florianwip.ktdeck.components.Glyph
import de.florianwip.ktdeck.i18n.LocalStrings
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.workspaces.WorkspaceState

@Composable
internal fun ProfilesPage(
    profiles: List<Profile>,
    onNew: () -> Unit,
    onEdit: (Profile) -> Unit,
    onDuplicate: (Profile) -> Unit,
    onRemove: (Profile) -> Unit,
    onConnect: (WorkspaceState.Mode, Profile) -> Unit
) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(strings(TextId.TARGETS), color = colors.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            DeckButton(strings(TextId.NEW_TARGET), Glyph.PLUS, style = DeckButtonStyle.PRIMARY, onClick = onNew)
        }
        if (profiles.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) {
                Text(strings(TextId.NO_TARGETS), color = colors.muted, fontSize = 14.sp)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(profiles, key = { it.id }) { profile ->
                    ProfileCard(
                        profile = profile,
                        onEdit = { onEdit(profile) },
                        onDuplicate = { onDuplicate(profile) },
                        onRemove = { onRemove(profile) },
                        onConnect = { onConnect(it, profile) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileCard(
    profile: Profile,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onRemove: () -> Unit,
    onConnect: (WorkspaceState.Mode) -> Unit
) {
    val strings = LocalStrings.current
    val colors = DeckTheme.colors
    Surface(color = colors.paper, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, colors.line)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(modifier = Modifier.size(34.dp), color = colors.tint, shape = RoundedCornerShape(8.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    DeckIcon(Glyph.SERVER, color = colors.onTint)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    profile.name,
                    color = colors.ink,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    profile.user + "@" + profile.endpoint(),
                    color = colors.muted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DeckButton(strings(TextId.SSH), Glyph.TERMINAL, style = DeckButtonStyle.OUTLINE) { onConnect(WorkspaceState.Mode.SSH) }
                DeckButton(strings(TextId.DOCKER), Glyph.ARCHIVE, style = DeckButtonStyle.OUTLINE) { onConnect(WorkspaceState.Mode.DOCKER) }
                DeckButton(strings(TextId.SFTP), Glyph.LINK, style = DeckButtonStyle.PRIMARY) { onConnect(WorkspaceState.Mode.SFTP) }
                DeckAction(Glyph.EDIT, strings(TextId.EDIT_TARGET), onClick = onEdit)
                DeckAction(Glyph.COPY, strings(TextId.DUPLICATE_TARGET), onClick = onDuplicate)
                DeckAction(Glyph.CLOSE, strings(TextId.REMOVE_TARGET), onClick = onRemove)
            }
        }
    }
}
