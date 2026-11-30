package rw.itunda.feature.eats.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rw.itunda.core.designsystem.components.pressScaleClickable
import rw.itunda.core.network.MerchantProductDto
import rw.itunda.core.network.ShoppingMerchantDto
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val EATS_MENU_CATEGORIES = listOf("Popular", "Pastries", "Cakes", "Bread", "Drinks")

internal fun eatsMenuCategory(product: MerchantProductDto): String = when (product.name.lowercase()) {
    "croissant", "mandazi, 6 pieces", "samosa, 4 pieces" -> "Pastries"
    "vanilla cake slice", "chocolate cake slice" -> "Cakes"
    "fresh bread loaf", "whole wheat loaf" -> "Bread"
    "fruit juice", "hot milk tea" -> "Drinks"
    else -> "Other"
}

/** The prototype repeats its two popular dishes at the start of the Pastries section. */
internal fun eatsMenuSections(menu: List<MerchantProductDto>): List<Pair<String, List<MerchantProductDto>>> = buildList {
    val popular = menu.filter { it.name == "Croissant" || it.name == "Mandazi, 6 pieces" }.take(2)
    if (popular.isNotEmpty()) add("Popular" to popular)
    EATS_MENU_CATEGORIES.drop(1).forEach { category ->
        val products = menu.filter { eatsMenuCategory(it) == category }
        if (products.isNotEmpty()) add(category to products)
    }
    val other = menu.filter { eatsMenuCategory(it) == "Other" }
    if (other.isNotEmpty()) add("Other" to other)
}

@Composable
internal fun EatsRestaurantSummaryDetails(restaurant: ShoppingMerchantDto, isPickup: Boolean) {
    val p = eatsPrototypePalette()
    val prototype = restaurant.toEatsPrototypeRestaurant()
    val rating = restaurant.rating ?: prototype.rating
    val reviews = restaurant.reviewCount.takeIf { it > 0 }?.toInt() ?: prototype.reviews
    val distance = restaurant.distanceKm ?: prototype.distanceKm
    val minOrder = restaurant.minOrderAmount?.toInt() ?: prototype.minOrderRwf
    val lower = if (isPickup) maxOf(10, prototype.deliveryMinutes - 10) else prototype.etaRange.substringBefore("-").toIntOrNull() ?: prototype.deliveryMinutes
    val upper = if (isPickup) lower + 10 else prototype.etaRange.substringAfter("-", (lower + 10).toString()).toIntOrNull() ?: (lower + 10)
    val now = LocalTime.now()
    val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    val arrival = "\${now.plusMinutes(lower.toLong()).format(timeFormat)}–\${now.plusMinutes(upper.toLong()).format(timeFormat)}"
    val feeLabel = when {
        isPickup -> "Pickup · No delivery fee"
        prototype.deliveryFeeRwf == 0 -> "Fee Free"
        else -> "Fee \${String.format(Locale.US, "%,d", prototype.deliveryFeeRwf)}"
    }
    val range = if (isPickup) "$lower-$upper" else prototype.etaRange
    Column(
        Modifier.fillMaxWidth().offset(y = (-6).dp).padding(horizontal = 24.dp),
    ) {
        Text(restaurant.businessName, color = p.primary, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp)
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("★", color = androidx.compose.ui.graphics.Color(0xFFFFB800), fontSize = 14.sp, lineHeight = 19.6.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.size(4.dp))
            Text(String.format(Locale.US, "%.1f", rating), color = p.primary, fontSize = 14.sp, lineHeight = 19.6.sp, fontWeight = FontWeight.ExtraBold)
            Text("  ($reviews reviews) · \${String.format(Locale.US, "%.1f km", distance)}", color = p.secondary, fontSize = 14.sp, lineHeight = 19.6.sp)
        }
        Text(prototype.subtitle, color = p.secondary, fontSize = 14.sp, lineHeight = 19.6.sp, modifier = Modifier.padding(top = 2.dp))
        Text("$range min · $feeLabel · Min \${String.format(Locale.US, "%,d", minOrder)}", color = p.secondary, fontSize = 14.sp, lineHeight = 19.6.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 2.dp))
        Text("\${if (isPickup) "Ready by" else "Arrives by"} $arrival", color = p.accent, fontSize = 14.sp, lineHeight = 19.6.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
internal fun EatsMenuSearchField(value: String, onValueChange: (String) -> Unit) {
    val p = eatsPrototypePalette()
    Row(
        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(14.dp)).background(p.surfaceSoft)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = p.secondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.size(10.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isBlank()) Text("Search the menu", color = p.secondary, fontSize = 15.sp, lineHeight = 21.sp)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = p.primary, fontSize = 15.sp, lineHeight = 21.sp, letterSpacing = (-0.176).sp),
                cursorBrush = SolidColor(p.accent),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Search the menu" },
            )
        }
        if (value.isNotBlank()) {
            Text("×", color = p.secondary, fontSize = 20.sp, modifier = Modifier.pressScaleClickable { onValueChange("") }.padding(start = 8.dp))
        }
    }
}

@Composable
internal fun EatsMenuCategoryRail(selected: String, onSelect: (String) -> Unit) {
    val p = eatsPrototypePalette()
    Row(
        Modifier.fillMaxWidth().height(57.dp).horizontalScroll(rememberScrollState()).padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EATS_MENU_CATEGORIES.forEach { category ->
            val active = selected == category
            Box(
                Modifier.height(36.dp).clip(RoundedCornerShape(18.dp))
                    .background(if (active) p.selected else p.surfaceSoft)
                    .pressScaleClickable { onSelect(category) }
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(category, color = if (active) p.selectedText else p.primary, fontSize = 14.sp, lineHeight = 19.6.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
