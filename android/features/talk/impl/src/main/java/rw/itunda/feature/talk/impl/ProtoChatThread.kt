package rw.itunda.feature.talk.impl

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import rw.itunda.core.designsystem.components.ItundaArt
import rw.itunda.core.designsystem.components.ItundaArtSet
import rw.itunda.core.designsystem.components.pressScaleClickable
import rw.itunda.core.designsystem.theme.Ids
import rw.itunda.core.network.ConversationSummaryDto
import rw.itunda.core.network.GiftDto
import rw.itunda.core.network.MessageDto
import rw.itunda.core.network.NetworkClient
import rw.itunda.core.network.SendGiftInConversationRequest
import rw.itunda.core.network.SendMessageRequest
import rw.itunda.core.network.SetConversationArchivedRequest
import rw.itunda.core.network.SetConversationPinnedToTopRequest
import rw.itunda.core.network.SetConversationQuietRequest
import rw.itunda.core.network.ToggleReactionRequest
import rw.itunda.core.network.TokenStore

private class ChatContext(val safety: String?, val quick: List<Pair<String, String>>)

/** Neighbourhood chats (prototype c24): one safety note per kind and one-tap questions that send a real message. */
private val CHAT_CONTEXTS = mapOf(
    "market" to ChatContext("Meet in a public place and pay with itunda Pay. Never send money to someone you have not met.", listOf("Still available?" to "Hi, is this still available?", "Can you go lower?" to "Could you go a little lower on the price?")),
    "jobs" to ChatContext("Never pay to get a job. Your pay comes through itunda after the shift.", listOf("Send my profile" to "Hi, I would like to apply. Here is my itunda profile.", "Ask about the shift" to "What are the hours, and where do I check in?", "Same-day pay?" to "Is the pay the same day?")),
    "homes" to ChatContext("See the home before you pay any deposit, and pay only through itunda.", listOf("Still available?" to "Hi, is this still available?", "Request a viewing" to "Could I view it on Saturday morning?", "Ask about deposit" to "How much is the deposit?", "Extra costs?" to "Are water and power included in the rent?")),
    "neighbours" to ChatContext(null, listOf("Hello" to "Hello!", "Where exactly?" to "Where exactly is it?", "Thank you" to "Thank you!")),
)
private val dismissedSafety = androidx.compose.runtime.mutableStateListOf<String>()

private val ON_BRAND = Color(0xFF17171C)
private val PROTO_CHAT_REACTIONS = listOf("❤️" to "heartred", "🎉" to "celebrate", "✅" to "verify", "🎁" to "gift")

private fun msgTime(iso: String): String = try {
    DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH).format(Instant.parse(iso).atZone(ZoneId.systemDefault()))
} catch (_: Exception) { "" }

private fun msgDay(iso: String): String = try {
    val d = Instant.parse(iso).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    when (d) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH).format(d)
    }
} catch (_: Exception) { "" }

/**
 * Prototype `chat`: 70dp bar with a "⋯" options button, a grey sub line, day labels, avatar + bubble rows with the
 * time beside each bubble, the last sent message marked Seen/Delivered, and a "+ / Message / send" input row. Messages
 * still come from and go to the real conversation endpoints; reactions, reply, copy and delete use the real calls too.
 */
@Composable
internal fun ProtoChatThreadView(
    conversation: ConversationSummaryDto,
    onBack: () -> Unit,
    deviceStepUpHost: @Composable (Boolean, () -> Unit, suspend () -> Unit) -> Unit,
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val me = remember { runCatching { NetworkClient.currentTokenStore().let(TokenStore::getUserId) }.getOrNull() }
    var messages by remember { mutableStateOf<List<MessageDto>?>(null) }
    var gifts by remember { mutableStateOf<Map<String, GiftDto>>(emptyMap()) }
    var draft by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<MessageDto?>(null) }
    var actionFor by remember { mutableStateOf<MessageDto?>(null) }
    var convSheet by remember { mutableStateOf(false) }
    var quiet by remember { mutableStateOf(conversation.quiet) }
    var pinned by remember { mutableStateOf(conversation.pinnedToTop) }
    val hidden = remember { mutableStateListOf<String>() }
    var sendMenu by remember { mutableStateOf(false) }
    var payMode by remember { mutableStateOf<String?>(null) }
    var showSplit by remember { mutableStateOf(false) }
    var paying by remember { mutableStateOf(false) }
    var needsVerify by remember { mutableStateOf(false) }
    var pendingRetry by remember { mutableStateOf<(suspend () -> Unit)?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(conversation.conversationId) {
        while (true) {
            try {
                val res = NetworkClient.apiService.getMessages(conversation.conversationId)
                if (res.success) messages = res.messages.sortedBy { it.sentAt }
            } catch (_: Exception) { /* keep the last-known thread on a transient failure */ }
            loadTalkThreadGifts(conversation.conversationId) { gifts = it }
            delay(4000)
        }
    }
    val shown = (messages ?: emptyList()).filter { it.id !in hidden && it.deletedAt == null }
    LaunchedEffect(shown.size) { if (shown.isNotEmpty()) listState.scrollToItem(shown.size) }

    fun send() {
        val body = draft.trim()
        if (body.isEmpty()) return
        val reply = replyTo
        draft = ""
        replyTo = null
        scope.launch {
            try {
                val res = NetworkClient.apiService.sendMessage(conversation.conversationId, SendMessageRequest(body.take(500), reply?.id))
                if (res.success) messages = (messages ?: emptyList()) + res.message
            } catch (_: Exception) {
                draft = body
                Toast.makeText(context, "Couldn't send. Try again.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    if (showSplit) {
        DirectSplitBillsView(otherUserId = conversation.otherUserId, otherUserName = conversation.otherUserName, currentUserId = me, onBack = { showSplit = false })
        return
    }
    Column(Modifier.fillMaxSize().background(Ids.colors.background).navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().height(70.dp).padding(start = 6.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).pressScaleClickable(onClick = onBack), contentAlignment = Alignment.Center) {
                ItundaArt("back", ItundaArtSet.Line, 24.dp, tint = Ids.colors.textPrimary)
            }
            Row(Modifier.padding(start = 4.dp).weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(conversation.otherUserName, color = Ids.colors.textPrimary, fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                conversation.context?.temperature?.let { Text(String.format(Locale.US, "%.1f°C", it), color = Color(0xFFF08A24), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(start = 8.dp)) }
            }
            Box(Modifier.size(48.dp).pressScaleClickable { convSheet = true }, contentAlignment = Alignment.Center) {
                Text("⋯", color = Ids.colors.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        val ctx = CHAT_CONTEXTS[conversation.source]
        val sub = if (conversation.source == "orders") "Your order" else if (conversation.source == "help") "Help" else (if (ctx != null && conversation.neighborhood != null) "${conversation.neighborhood} · Usually replies within 10 min" else conversation.neighborhood?.let { "itunda · $it" } ?: "itunda") + if (quiet) " · Muted" else ""
        Text(sub, color = Ids.colors.textSecondary, fontSize = 14.sp, lineHeight = 22.sp, modifier = Modifier.padding(start = 68.dp, end = 24.dp, top = 1.dp))
        if (ctx != null) {
            conversation.context?.let { c ->
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(Ids.colors.chip), contentAlignment = Alignment.Center) {
                        c.art?.let { ItundaArt(it, ItundaArtSet.Color, 30.dp) }
                    }
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(buildAnnotatedString { c.label?.let { withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold)) { append("$it ") } }; append(c.title) }, color = Ids.colors.textPrimary, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        c.price?.let { Text(it, color = Ids.colors.textPrimary, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.ExtraBold) }
                    }
                }
            }
            if (conversation.source == "market") {
                Row(
                    Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 14.dp).height(48.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFFEEEDFF)).pressScaleClickable { payMode = "money" }.padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Pay safely with itunda Pay", color = Ids.colors.textBrand, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    ItundaArt("chev", ItundaArtSet.Line, 14.dp, tint = Ids.colors.textBrand)
                }
            }
            if (ctx.safety != null && conversation.source !in dismissedSafety) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 14.dp).clip(RoundedCornerShape(14.dp)).background(Ids.colors.chip).padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(ctx.safety, color = Ids.colors.textSecondary, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f))
                    Box(Modifier.height(44.dp).pressScaleClickable { conversation.source?.let { dismissedSafety.add(it) } }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                        Text("Got it", color = Ids.colors.textBrand, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 24.dp, end = 24.dp, top = 8.dp)) {
            if (messages != null && shown.isEmpty()) {
                item { Text("No messages yet. Say hello.", color = Ids.colors.textSecondary, fontSize = 16.sp, modifier = Modifier.fillMaxWidth().padding(top = 30.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
            }
            val lastMine = shown.indexOfLast { it.senderId == me }
            val seen = lastMine >= 0 && shown.drop(lastMine + 1).any { it.senderId != me }
            var day = ""
            val rows = shown.mapIndexed { i, m ->
                val d = msgDay(m.sentAt)
                val label = if (d != day) d else null
                day = d
                Triple(m, label, i == lastMine)
            }
            items(rows, key = { it.first.id }) { (m, label, isLast) ->
                if (label != null) {
                    Text(label, color = Ids.colors.textSecondary, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                ChatBubbleRow(conversation.otherUserName, m, m.senderId == me, gifts[m.id], if (isLast) (if (seen) "Seen" else "Delivered") else null, shown.find { it.id == m.replyToMessageId }) { actionFor = m }
            }
        }

        Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 14.dp)) {
            ctx?.let { c ->
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    c.quick.forEach { (label, text) ->
                        Box(Modifier.height(36.dp).clip(RoundedCornerShape(12.dp)).background(Ids.colors.chip).pressScaleClickable { draft = text; send() }.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                            Text(label, color = Ids.colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }
            replyTo?.let { r ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(14.dp)).background(Ids.colors.chip).padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Replying to ${if (r.senderId == me) "yourself" else conversation.otherUserName} · ${r.body.take(60)}",
                        color = Ids.colors.textSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    Box(Modifier.size(36.dp).pressScaleClickable { replyTo = null }, contentAlignment = Alignment.Center) {
                        Text("✕", color = Ids.colors.textSecondary, fontSize = 15.sp)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(Ids.colors.chip).pressScaleClickable {
                    sendMenu = true
                }, contentAlignment = Alignment.Center) {
                    ItundaArt("plus", ItundaArtSet.Line, 22.dp, tint = Ids.colors.textPrimary)
                }
                Box(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(22.dp)).background(Ids.colors.chip).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
                    if (draft.isEmpty()) Text("Message", color = Ids.colors.textSecondary, fontSize = 15.sp)
                    BasicTextField(
                        value = draft, onValueChange = { draft = it }, singleLine = true,
                        textStyle = TextStyle(color = Ids.colors.textPrimary, fontSize = 15.sp),
                        cursorBrush = SolidColor(Ids.colors.textPrimary), modifier = Modifier.fillMaxWidth(),
                    )
                }
                val ready = draft.isNotBlank()
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(if (ready) Ids.colors.brand else Ids.colors.chip).pressScaleClickable { send() }, contentAlignment = Alignment.Center) {
                    ItundaArt("send-solid", ItundaArtSet.Solid, 20.dp, tint = if (ready) ON_BRAND else Ids.colors.textSecondary)
                }
            }
        }
    }

    actionFor?.let { m ->
        val mine = m.senderId == me
        val myReactions = m.reactions.orEmpty().filter { me != null && me in it.userIds }.map { it.emoji }
        ChatSheet(onDismiss = { actionFor = null }) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                PROTO_CHAT_REACTIONS.forEach { (e, art) ->
                    val on = e in myReactions
                    Box(
                        Modifier.size(52.dp)
                            .clip(RoundedCornerShape(if (on) 12.dp else 26.dp)).background(Ids.colors.chip)
                            .border(if (on) 2.dp else 1.dp, if (on) Ids.colors.brand else Ids.colors.surfaceSoft, RoundedCornerShape(if (on) 12.dp else 26.dp))
                            .pressScaleClickable {
                                actionFor = null
                                scope.launch {
                                    try {
                                        val res = NetworkClient.apiService.toggleReaction(m.id, ToggleReactionRequest(e))
                                        if (res.success) messages = messages?.map { if (it.id == m.id) it.copy(reactions = res.reactions) else it }
                                    } catch (_: Exception) { Toast.makeText(context, "Couldn't react. Try again.", Toast.LENGTH_SHORT).show() }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) { ItundaArt(art, ItundaArtSet.Proto, 24.dp, fit = true) }
                }
            }
            Spacer(Modifier.height(14.dp))
            if (m.body.isNotEmpty()) {
                SheetAction("Reply") { replyTo = m; actionFor = null }
                SheetAction("Copy") { clipboard.setText(AnnotatedString(m.body)); actionFor = null; Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show() }
            }
            if (mine) {
                SheetAction("Delete for me", Ids.colors.danger) {
                    actionFor = null
                    scope.launch {
                        try {
                            NetworkClient.apiService.deleteMessage(conversation.conversationId, m.id)
                            hidden.add(m.id)
                        } catch (_: Exception) { Toast.makeText(context, "Couldn't delete. Try again.", Toast.LENGTH_SHORT).show() }
                    }
                }
            }
        }
    }

    if (sendMenu) {
        ChatSendMenu(onDismiss = { sendMenu = false }, onSendMoney = { sendMenu = false; payMode = "money" }, onGift = { sendMenu = false; payMode = "gift" }, onSplit = { sendMenu = false; showSplit = true })
    }
    payMode?.let { mode ->
        ChatPaySheet(conversation.otherUserName, gift = mode == "gift", sending = paying, onDismiss = { if (!paying) payMode = null }) { amount, note ->
            paying = true
            val send: suspend () -> Unit = {
                NetworkClient.apiService.sendGiftInConversation(conversation.conversationId, java.util.UUID.randomUUID().toString(), SendGiftInConversationRequest(amount.toDouble(), note, null))
                payMode = null
                val res = NetworkClient.apiService.getMessages(conversation.conversationId)
                if (res.success) messages = res.messages.sortedBy { it.sentAt }
                loadTalkThreadGifts(conversation.conversationId) { gifts = it }
            }
            scope.launch {
                try { send() } catch (e: retrofit2.HttpException) {
                    if (rw.itunda.core.network.isDeviceNotVerifiedError(e)) { pendingRetry = send; needsVerify = true }
                    else Toast.makeText(context, rw.itunda.core.network.superAppErrorMessage(e), Toast.LENGTH_SHORT).show()
                } catch (_: java.io.IOException) {
                    Toast.makeText(context, "Couldn't reach itunda. Check your connection and try again.", Toast.LENGTH_SHORT).show()
                } finally { paying = false }
            }
        }
    }
    deviceStepUpHost(needsVerify, { needsVerify = false; pendingRetry = null }, { needsVerify = false; pendingRetry?.invoke(); pendingRetry = null })

    if (convSheet) {
        ChatSheet(onDismiss = { convSheet = false }) {
            Text(conversation.otherUserName, color = Ids.colors.textPrimary, fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            SheetAction(if (pinned) "Unpin" else "Pin to top") {
                convSheet = false
                val next = !pinned
                scope.launch { runCatching { NetworkClient.apiService.setConversationPinnedToTop(conversation.conversationId, SetConversationPinnedToTopRequest(next)) }.onSuccess { pinned = next } }
            }
            SheetAction(if (quiet) "Unmute" else "Mute notifications") {
                convSheet = false
                val next = !quiet
                scope.launch { runCatching { NetworkClient.apiService.setConversationQuiet(conversation.conversationId, SetConversationQuietRequest(next)) }.onSuccess { quiet = next } }
            }
            SheetAction("Archive") {
                convSheet = false
                scope.launch { runCatching { NetworkClient.apiService.setConversationArchived(conversation.conversationId, SetConversationArchivedRequest(true)) }.onSuccess { onBack() } }
            }
        }
    }
}

@Composable
private fun ReactionOrText(emoji: String, size: Int) {
    if (emoji == "❤️" || emoji == "👍" || emoji == "😂" || emoji == "😮" || emoji == "😢") ReactionGlyph(emoji, size.dp) else Text(emoji, fontSize = (size - 4).sp)
}

/** One message: avatar + bubble + time for the other person, time + bubble for me; gifts render as the money card. */
@Composable
private fun ChatBubbleRow(otherName: String, m: MessageDto, mine: Boolean, gift: GiftDto?, status: String?, quoted: MessageDto?, onClick: () -> Unit) {
    val time = msgTime(m.sentAt) + (status?.let { " · $it" } ?: "")
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!mine) ChatFace(otherName, 36, illustrated = false)
            if (mine) TimeLabel(time)
            val shape = if (mine) RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp) else RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp)
            if (gift != null) {
                Row(
                    Modifier.width(230.dp).clip(RoundedCornerShape(20.dp)).background(Ids.colors.chip).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ItundaArt("send", ItundaArtSet.Proto, 38.dp, fit = true)
                    Column {
                        Text(String.format(Locale.US, "%,d", gift.amount.toLong()) + " RWF", color = Ids.colors.textPrimary, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.ExtraBold)
                        Text(if (mine) "Sent" else "Received", color = Ids.colors.textSecondary, fontSize = 14.sp, lineHeight = 20.sp)
                    }
                }
            } else {
                Column(
                    Modifier.widthIn(max = 232.dp).clip(shape).background(if (mine) Ids.colors.brand else Ids.colors.chip).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    if (quoted != null) {
                        Text(quoted.body.take(60), color = if (mine) ON_BRAND else Ids.colors.textPrimary, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(bottom = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(m.body.ifEmpty { "Photo" }, color = if (mine) ON_BRAND else Ids.colors.textPrimary, fontSize = 15.sp, lineHeight = 21.sp)
                }
            }
            if (!mine) TimeLabel(time)
        }
        if (m.reactions.orEmpty().isNotEmpty()) {
            Row(
                Modifier.padding(horizontal = 10.dp).offset(y = (-8).dp).clip(RoundedCornerShape(12.dp)).background(Ids.colors.chip).padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
            ) { m.reactions.orEmpty().forEach { g -> PROTO_CHAT_REACTIONS.firstOrNull { it.first == g.emoji }?.let { ItundaArt(it.second, ItundaArtSet.Proto, 16.dp, fit = true) } ?: ReactionOrText(g.emoji, 16) } }
        }
    }
}

@Composable
private fun TimeLabel(text: String) {
    Text(text, color = Ids.colors.textTertiary, fontSize = 12.sp, lineHeight = 16.sp, softWrap = false, modifier = Modifier.padding(bottom = 2.dp))
}

@Composable
private fun SheetAction(label: String, color: Color = Ids.colors.textPrimary, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(52.dp).pressScaleClickable(onClick = onClick), contentAlignment = Alignment.CenterStart) {
        Text(label, color = color, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

/** Bottom sheet with a dimmed scrim, 24dp padding and 28dp top corners. */
@Composable
internal fun ChatSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(Ids.colors.background)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .navigationBarsPadding().padding(start = 24.dp, end = 24.dp, top = 10.dp, bottom = 24.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 20.dp).width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Ids.colors.surfaceSoft))
                content()
            }
        }
    }
}
