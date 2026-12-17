package rw.itunda.feature.talk.impl

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import rw.itunda.core.designsystem.components.ItundaArt
import rw.itunda.core.designsystem.components.ItundaArtSet
import rw.itunda.core.designsystem.components.pressScaleClickable
import rw.itunda.core.designsystem.theme.Ids
import rw.itunda.core.network.ConversationSummaryDto
import rw.itunda.core.network.NetworkClient
import rw.itunda.core.network.SetConversationArchivedRequest
import rw.itunda.core.network.SetConversationPinnedToTopRequest
import rw.itunda.core.network.SetConversationQuietRequest

/**
 * Prototype `cvSheet`: a full page (back arrow, 26sp name, 52dp bold rows) opened from a long-press on a chat row or
 * from the chat's "⋯". Every row calls the real conversation endpoint, then [onChanged] refreshes the list.
 */
@Composable
internal fun ConversationActionsPage(conversation: ConversationSummaryDto, pinned: Boolean, quiet: Boolean, onBack: () -> Unit, onChanged: (archived: Boolean) -> Unit) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    val id = conversation.conversationId
    fun act(archived: Boolean = false, call: suspend () -> Unit) {
        scope.launch {
            runCatching { call() }
            onChanged(archived)
        }
    }
    Column(Modifier.fillMaxSize().background(Ids.colors.background)) {
        Row(Modifier.fillMaxWidth().height(70.dp).padding(start = 6.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).pressScaleClickable(onClick = onBack), contentAlignment = Alignment.Center) {
                ItundaArt("back", ItundaArtSet.Line, 24.dp, tint = Ids.colors.textPrimary)
            }
        }
        Text(conversation.otherUserName, color = Ids.colors.textPrimary, fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 0.dp, bottom = 12.dp))
        Column(Modifier.padding(horizontal = 24.dp)) {
            ActionRow(if (pinned) "Unpin" else "Pin to top") { act { NetworkClient.apiService.setConversationPinnedToTop(id, SetConversationPinnedToTopRequest(!pinned)) } }
            ActionRow(if (quiet) "Unmute" else "Mute notifications") { act { NetworkClient.apiService.setConversationQuiet(id, SetConversationQuietRequest(!quiet)) } }
            ActionRow("Mark as read") { act { NetworkClient.apiService.getMessages(id) } }
            ActionRow("Archive") { act(archived = true) { NetworkClient.apiService.setConversationArchived(id, SetConversationArchivedRequest(true)) } }
        }
    }
}

@Composable
private fun ActionRow(label: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(52.dp).pressScaleClickable(onClick = onClick), contentAlignment = Alignment.CenterStart) {
        Text(label, color = Ids.colors.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}
