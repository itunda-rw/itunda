package rw.itunda.feature.talk.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt
import rw.itunda.core.designsystem.components.ItundaArt
import rw.itunda.core.designsystem.components.ItundaArtSet
import rw.itunda.core.designsystem.components.pressScaleClickable
import rw.itunda.core.designsystem.theme.Ids

private val SLIDE_FILL = Color(0xFF8B85FF)
private val ON_SLIDE = Color(0xFF17171C)
private val SEND_CHIPS = listOf(1_000L, 5_000L, 10_000L, 20_000L)

private fun rwf(v: Long) = String.format(Locale.US, "%,d", v) + " RWF"

/** Prototype `chatMenu`: "Send in this chat" with a grouped card of Send money / Gift / Split a bill. */
@Composable
internal fun ChatSendMenu(onDismiss: () -> Unit, onSendMoney: () -> Unit, onGift: () -> Unit, onSplit: () -> Unit) {
    ChatSheet(onDismiss = onDismiss) {
        Text("Send in this chat", color = Ids.colors.textBrand, fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 12.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Ids.colors.chip).padding(horizontal = 20.dp, vertical = 6.dp)) {
            SendMenuRow("send", ItundaArtSet.Proto, "Send money", "Send money from itunda Pay", onSendMoney)
            SendMenuRow("gift", ItundaArtSet.Proto, "Gift", "Send a gift voucher with a message", onGift)
            SendMenuRow("bill", ItundaArtSet.Color, "Split a bill", "Share a bill with this chat", onSplit)
        }
    }
}

@Composable
private fun SendMenuRow(art: String, set: ItundaArtSet, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(86.dp).pressScaleClickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { ItundaArt(art, set, 30.dp, fit = true) }
        Column(Modifier.weight(1f).padding(start = 22.dp)) {
            Text(title, color = Ids.colors.textPrimary, fontSize = 17.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
            Text(sub, color = Ids.colors.textSecondary, fontSize = 15.sp, lineHeight = 21.sp)
        }
        ItundaArt("chev", ItundaArtSet.Line, 20.dp, tint = Ids.colors.textSecondary)
    }
}

/**
 * Prototype `chatPay`: amount with a -/+ stepper, quick chips, who gets it, and a slide-to-pay track. The send goes
 * through the real in-conversation gift endpoint; [note] adds the message box used by the Gift variant.
 */
@Composable
internal fun ChatPaySheet(name: String, gift: Boolean, sending: Boolean, onDismiss: () -> Unit, onPay: (amount: Long, note: String?) -> Unit) {
    var amount by remember { mutableLongStateOf(5_000L) }
    var note by remember { mutableStateOf("") }
    ChatSheet(onDismiss = onDismiss) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(rwf(amount), color = Ids.colors.textBrand, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, modifier = Modifier.weight(1f).padding(start = 4.dp))
            Row(Modifier.width(80.dp).height(48.dp).clip(RoundedCornerShape(16.dp)).background(Ids.colors.chip)) {
                listOf("−" to -1_000L, "+" to 1_000L).forEach { (label, delta) ->
                    Box(Modifier.weight(1f).height(48.dp).pressScaleClickable { amount = (amount + delta).coerceIn(1_000L, 5_000_000L) }, contentAlignment = Alignment.Center) {
                        Text(label, color = Ids.colors.textSecondary, fontSize = 22.sp)
                    }
                }
            }
        }
        Text("To $name · Free to send", color = Ids.colors.textSecondary, fontSize = 15.sp, lineHeight = 19.sp, modifier = Modifier.padding(start = 4.dp, top = 10.dp, bottom = 0.dp))
        Row(Modifier.fillMaxWidth().padding(top = 0.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SEND_CHIPS.forEach { v ->
                val on = amount == v
                Box(
                    Modifier.height(44.dp).weight(if (v >= 10_000L) 1.13f else 1f).clip(RoundedCornerShape(22.dp))
                        .background(if (on) Ids.colors.textPrimary else Ids.colors.chip)
                        .border(1.dp, if (on) Ids.colors.textPrimary else Ids.colors.surfaceSoft, RoundedCornerShape(22.dp))
                        .pressScaleClickable { amount = v },
                    contentAlignment = Alignment.Center,
                ) { Text(String.format(Locale.US, "%,d", v), color = if (on) Ids.colors.background else Ids.colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            }
        }
        Spacer(Modifier.height(14.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Ids.colors.chip).padding(horizontal = 20.dp, vertical = 6.dp)) {
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Send to", color = Ids.colors.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("  $name", color = Ids.colors.textSecondary, fontSize = 17.sp)
            }
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("From", color = Ids.colors.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("  itunda Pay", color = Ids.colors.textSecondary, fontSize = 17.sp)
            }
        }
        if (gift) {
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(16.dp)).background(Ids.colors.chip).padding(horizontal = 20.dp), contentAlignment = Alignment.CenterStart) {
                androidx.compose.foundation.text.BasicTextField(
                    value = note, onValueChange = { note = it.take(120) }, singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = Ids.colors.textPrimary, fontSize = 16.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Ids.colors.textPrimary), modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner -> if (note.isEmpty()) Text("Add a message", color = Ids.colors.textSecondary, fontSize = 16.sp); inner() },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        SlideToPay(if (sending) "Sending…" else "Slide to pay", enabled = !sending) { onPay(amount, note.trim().ifBlank { null }) }
    }
}

/** 60dp brand track with a 48dp white knob; dragging past ~80% of the track confirms. */
@Composable
private fun SlideToPay(label: String, enabled: Boolean, onDone: () -> Unit) {
    val density = LocalDensity.current
    var drag by remember { mutableFloatStateOf(0f) }
    var trackPx by remember { mutableFloatStateOf(1f) }
    val knobPx = with(density) { 48.dp.toPx() }
    Box(
        Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(30.dp)).background(SLIDE_FILL)
            .pointerInput(enabled) {
                trackPx = size.width.toFloat()
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragEnd = { if (drag >= (trackPx - knobPx - 12f) * 0.8f) onDone(); drag = 0f },
                    onDragCancel = { drag = 0f },
                ) { _, dx -> drag = (drag + dx).coerceIn(0f, trackPx - knobPx - 12f) }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = ON_SLIDE, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        Box(Modifier.align(Alignment.CenterStart).padding(start = 6.dp).offset { IntOffset(drag.roundToInt(), 0) }.size(48.dp).clip(RoundedCornerShape(24.dp)).background(Color.White), contentAlignment = Alignment.Center) {
            ItundaArt("chev", ItundaArtSet.Line, 20.dp, tint = ON_SLIDE)
        }
    }
}
