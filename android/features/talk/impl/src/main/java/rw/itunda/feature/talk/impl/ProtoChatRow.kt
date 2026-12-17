package rw.itunda.feature.talk.impl

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rw.itunda.core.designsystem.components.ItundaArt
import rw.itunda.core.designsystem.components.ItundaArtSet
import rw.itunda.core.designsystem.theme.Ids
import rw.itunda.core.network.ConversationSummaryDto

// Prototype avatars: an illustrated tile for service/group/shop chats, a friendly emoji on a pale-yellow
// tile for people. Picked from the name so each chat keeps the same avatar.
private val chatEmoji = listOf("😄", "🙂", "😎", "😊", "😁")

@Composable
internal fun ChatFace(name: String, size: Int, illustrated: Boolean = true) {
    val art = if (!illustrated) null else when {
        name.contains("support", true) || name.equals("itunda", true) -> "color/bell"
        name.contains("savers", true) || name.contains("group", true) -> "color/community"
        name.contains("bakery", true) -> "color/bread"
        else -> null
    }
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(if (art == null) Color(0xFFFFF3C4) else Ids.colors.surfaceSoft),
        contentAlignment = Alignment.Center,
    ) {
        if (art == null) Text(chatEmoji[Math.floorMod(name.hashCode(), chatEmoji.size)], fontSize = (size * 0.5f).sp)
        else ItundaArt(art.substringAfter('/'), ItundaArtSet.Color, (size * 0.6f).dp)
    }
}

/** "now", "8 min", "1 h", "Yesterday", or a short date -- the prototype's own row timestamps. */
internal fun chatTimeLabel(iso: String, now: java.time.Instant = java.time.Instant.now()): String = try {
    val t = java.time.Instant.parse(iso)
    val mins = java.time.Duration.between(t, now).toMinutes()
    when {
        mins < 1 -> "now"
        mins < 60 -> "$mins min"
        mins < 3 * 60 -> "${mins / 60} h"
        mins < 24 * 60 -> "Today"
        mins < 48 * 60 -> "Yesterday"
        else -> java.time.LocalDate.ofInstant(t, java.time.ZoneId.systemDefault()).let { "${it.dayOfMonth} ${it.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH)}" }
    }
} catch (_: Exception) { "" }

/**
 * Messages row as in the prototype: 48dp avatar, name with the time inline, one-line preview
 * (bold and dark when unread), purple count badge on the right. Long-press toggles pin-to-top.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ProtoChatRow(conversation: ConversationSummaryDto, online: Boolean, onClick: () -> Unit, onPinToggle: (() -> Unit)?) {
    val unread = conversation.unreadCount > 0
    Row(
        Modifier.fillMaxWidth().height(if (conversation.source != null) 77.8.dp else 80.dp).combinedClickable(onClick = onClick, onLongClick = onPinToggle),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.BottomEnd) {
            val sourceArt = when (conversation.source) { "market" -> "bike"; "jobs" -> "bag"; "homes" -> "house"; else -> null }
            if (sourceArt != null) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(Ids.colors.surfaceSoft), contentAlignment = Alignment.Center) { ItundaArt(sourceArt, ItundaArtSet.Color, 28.dp) }
                Box(Modifier.size(18.dp).clip(CircleShape).background(Ids.colors.background).padding(2.dp), contentAlignment = Alignment.Center) { ItundaArt("user", ItundaArtSet.Line, 12.dp, tint = Ids.colors.textTertiary) }
            } else ChatFace(conversation.otherUserName, 48)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(conversation.otherUserName, color = Ids.colors.textPrimary, fontSize = 17.sp, lineHeight = 23.8.sp, letterSpacing = (-0.3).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Text("  ${listOfNotNull(conversation.neighborhood, chatTimeLabel(conversation.lastMessageAt)).joinToString(" · ")}", color = Ids.colors.textTertiary, fontSize = 13.sp, maxLines = 1)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    conversation.lastMessagePreview ?: "No messages yet",
                    color = if (unread) Ids.colors.textPrimary else Ids.colors.textTertiary,
                    fontSize = 15.sp, lineHeight = 21.sp, letterSpacing = (-0.2).sp, fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                // The prototype keeps the badge's slot reserved on every row, so previews truncate at the same x.
                Box(Modifier.padding(start = 8.dp).size(21.2.dp), contentAlignment = Alignment.Center) {
                    if (unread) Box(Modifier.size(if (conversation.quiet) 14.dp else 21.2.dp).clip(CircleShape).background(Ids.colors.brand), contentAlignment = Alignment.Center) {
                        Text("${conversation.unreadCount}", color = Color(0xFF17171C), fontSize = if (conversation.quiet) 9.sp else 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
/** Filter chips under the Messages header: the selected one is solid ink, the rest soft grey. */
@Composable
internal fun <T> ProtoChips(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier, hasDot: (T) -> Boolean = { false }) {
    Row(modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(bottom = 4.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier.height(40.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                    .background(if (on) Ids.colors.textPrimary else Ids.colors.surfaceSoft)
                    .combinedClickable(onClick = { onSelect(value) }).padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, fontSize = 15.sp, lineHeight = 21.sp, letterSpacing = (-0.2).sp, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, color = if (on) Ids.colors.background else Ids.colors.textTertiary)
                    if (hasDot(value) && !on) Box(Modifier.padding(start = 6.dp).size(6.dp).clip(CircleShape).background(Ids.colors.brand))
                }
            }
        }
    }
}
