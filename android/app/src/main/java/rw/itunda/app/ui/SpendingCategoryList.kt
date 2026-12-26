package rw.itunda.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.math.BigDecimal
import rw.itunda.core.designsystem.components.ItundaArt
import rw.itunda.core.designsystem.components.ItundaArtSet
import rw.itunda.core.designsystem.components.formatMoney
import rw.itunda.core.designsystem.components.pressScaleClickable
import rw.itunda.core.designsystem.theme.Ids

/** Prototype v1038 Spending look: category palette (purple, orange, green, amber, grey), cycled by rank. */
private val CATEGORY_COLORS = listOf(Color(0xFF6960F9), Color(0xFFE8590C), Color(0xFF0A8F5B), Color(0xFFC28A00), Color(0xFF8B95A1))

private fun categoryArt(name: String): String = when (name) {
    "Bills" -> "bill"
    "Airtime" -> "airtime"
    "Investing" -> "investments"
    "Transfers" -> "send"
    else -> "wallet"
}

/** One displayed category: amount in the chosen month and its change against the other month (null = hide). */
internal data class SpendingRowData(val name: String, val amount: BigDecimal, val delta: BigDecimal?)

/** Prototype "This month / Last month" pill. */
@Composable
internal fun SpendingMonthToggle(thisMonth: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Ids.colors.surfaceSoft).padding(4.dp)) {
        listOf(true to "This month", false to "Last month").forEach { (isThis, label) ->
            val on = isThis == thisMonth
            Box(
                Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp)).background(if (on) Ids.colors.surface else Color.Transparent)
                    .pressScaleClickable { onChange(isThis) },
                contentAlignment = Alignment.Center,
            ) { Text(label, color = if (on) Ids.colors.textPrimary else Ids.colors.textTertiary, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

/** Caption, 36sp total, optional change line and per-day average, as the prototype. */
@Composable
internal fun SpendingHero(caption: String, total: BigDecimal, changeLine: String?, changeUp: Boolean, perDay: BigDecimal?) {
    Column(Modifier.padding(top = 16.dp)) {
        Text(caption, color = Ids.colors.textTertiary, fontSize = 14.sp, lineHeight = 20.sp)
        Spacer(Modifier.height(4.dp))
        Text("${formatMoney(total)} RWF", color = Ids.colors.textPrimary, fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp)
        if (changeLine != null) {
            Spacer(Modifier.height(6.dp))
            Text(changeLine, color = if (changeUp) Ids.colors.danger else Ids.colors.success, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
        }
        if (perDay != null) {
            Spacer(Modifier.height(2.dp))
            Text("About ${formatMoney(perDay)} RWF a day", color = Ids.colors.textTertiary, fontSize = 14.sp, lineHeight = 20.sp)
        }
    }
}

/** One segment per category, widths proportional to spend, 4dp gaps. */
@Composable
internal fun SpendingShareBar(rows: List<SpendingRowData>) {
    val total = rows.sumOf { it.amount.toDouble() }.takeIf { it > 0 } ?: return
    Row(Modifier.fillMaxWidth().padding(top = 16.dp).height(16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        rows.forEachIndexed { i, c ->
            val w = (c.amount.toDouble() / total).toFloat().coerceAtLeast(0.02f)
            Box(Modifier.weight(w).height(16.dp).clip(RoundedCornerShape(4.dp)).background(CATEGORY_COLORS[i % CATEGORY_COLORS.size]))
        }
    }
}

/** 68dp category row: 44dp ringed tile, name + "N% of spending", bold amount with change under it. */
@Composable
internal fun SpendingCategoryRow(rank: Int, row: SpendingRowData, share: Int) {
    val color = CATEGORY_COLORS[rank % CATEGORY_COLORS.size]
    Row(Modifier.fillMaxWidth().height(68.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).border(2.dp, color, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            ItundaArt(categoryArt(row.name), ItundaArtSet.Proto, 28.dp, fit = true)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(row.name, color = Ids.colors.textPrimary, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
            Text("$share% of spending", color = Ids.colors.textTertiary, fontSize = 14.sp, lineHeight = 20.sp)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${formatMoney(row.amount)} RWF", color = Ids.colors.textPrimary, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
            row.delta?.takeIf { it.signum() != 0 }?.let { d ->
                val up = d.signum() > 0
                Text("${if (up) "▲" else "▼"} ${formatMoney(d.abs())}", color = if (up) Ids.colors.danger else Ids.colors.success, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
