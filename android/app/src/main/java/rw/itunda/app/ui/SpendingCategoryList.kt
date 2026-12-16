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
import rw.itunda.core.designsystem.theme.Ids
import rw.itunda.core.network.SpendingCategoryDto

/** Prototype v1038 Spending look: category palette (purple, orange, green, amber, grey), cycled by rank. */
private val CATEGORY_COLORS = listOf(Color(0xFF6960F9), Color(0xFFE8590C), Color(0xFF0A8F5B), Color(0xFFC28A00), Color(0xFF8B95A1))

private fun categoryArt(name: String): String = when (name) {
    "Bills" -> "bill"
    "Airtime" -> "airtime"
    "Investing" -> "investments"
    "Transfers" -> "send"
    else -> "wallet"
}

/** Big total, as the prototype's 36sp "312,000 RWF" with a 14sp caption above. */
@Composable
internal fun SpendingHero(total: BigDecimal) {
    Column(Modifier.padding(top = 12.dp)) {
        Text("Spent so far", color = Ids.colors.textTertiary, fontSize = 14.sp, lineHeight = 20.sp)
        Spacer(Modifier.height(4.dp))
        Text("${formatMoney(total)} RWF", color = Ids.colors.textPrimary, fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp)
    }
}

/** One segment per category, widths proportional to spend, 4dp gaps. */
@Composable
internal fun SpendingShareBar(categories: List<SpendingCategoryDto>) {
    val total = categories.sumOf { it.amount.toDouble() }.takeIf { it > 0 } ?: return
    Row(Modifier.fillMaxWidth().padding(top = 16.dp).height(16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        categories.forEachIndexed { i, c ->
            val w = (c.amount.toDouble() / total).toFloat().coerceAtLeast(0.02f)
            Box(Modifier.weight(w).height(16.dp).clip(RoundedCornerShape(4.dp)).background(CATEGORY_COLORS[i % CATEGORY_COLORS.size]))
        }
    }
}

/** 68dp category row: 44dp ringed tile, name + "N% of spending", bold amount, chevron. */
@Composable
internal fun SpendingCategoryRow(rank: Int, category: SpendingCategoryDto, share: Int) {
    val color = CATEGORY_COLORS[rank % CATEGORY_COLORS.size]
    Row(Modifier.fillMaxWidth().height(68.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).border(2.dp, color, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            ItundaArt(categoryArt(category.name), ItundaArtSet.Proto, 28.dp, fit = true)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(category.name, color = Ids.colors.textPrimary, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
            Text("$share% of spending", color = Ids.colors.textTertiary, fontSize = 14.sp, lineHeight = 20.sp)
        }
        Text("${formatMoney(category.amount)} RWF", color = Ids.colors.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}
