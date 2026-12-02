package rw.itunda.feature.eats.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rw.itunda.core.designsystem.components.ItundaArt
import rw.itunda.core.designsystem.components.ItundaArtSet
import rw.itunda.core.designsystem.components.pressScaleClickable
import rw.itunda.core.network.RecentlyViewedRestaurantDto
import rw.itunda.core.network.ShoppingMerchantDto

/**
 * The v1038 "Recently viewed" rail. The local store supplies real visits; cards reopen the
 * current merchant rather than treating the cached name/category snapshot as a menu source.
 */
@Composable
internal fun RecentlyViewedRestaurantsRail(
    items: List<RecentlyViewedRestaurantDto>,
    onOpen: (ShoppingMerchantDto) -> Unit,
    onClear: () -> Unit,
) {
    if (items.isEmpty()) return
    val palette = eatsPrototypePalette()
    Column {
        Row(
            Modifier.fillMaxWidth().height(78.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Recently viewed",
                color = palette.primary,
                fontSize = 19.sp,
                lineHeight = 26.6.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.4).sp,
                modifier = Modifier.weight(1f).offset(y = 4.dp),
            )
            Box(
                Modifier.width(36.dp).height(44.dp).offset(y = 7.dp)
                    .semantics { contentDescription = "Clear recently viewed" }
                    .pressScaleClickable(onClick = onClear),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Clear",
                    color = palette.secondary,
                    fontSize = 13.sp,
                    lineHeight = 18.2.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            Row(
                Modifier.requiredWidth(maxWidth + 40.dp).horizontalScroll(rememberScrollState())
                    .padding(start = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items.forEach { viewed ->
                    val merchant = ShoppingMerchantDto(
                        merchantId = viewed.merchantId,
                        businessName = viewed.businessName,
                        category = viewed.category,
                        cashbackRate = "1%",
                    )
                    val restaurant = merchant.toEatsPrototypeRestaurant()
                    Column(
                        Modifier.width(132.dp)
                            .semantics { contentDescription = "Recently viewed: ${viewed.businessName}" }
                            .pressScaleClickable { onOpen(merchant) },
                    ) {
                        Box(
                            Modifier.fillMaxWidth().height(99.dp).clip(RoundedCornerShape(20.dp))
                                .background(restaurant.background),
                            contentAlignment = Alignment.Center,
                        ) {
                            ItundaArt(restaurant.art, ItundaArtSet.Color, 60.dp)
                        }
                        Text(
                            restaurant.name,
                            color = palette.primary,
                            fontSize = 15.sp,
                            lineHeight = 19.sp,
                            fontWeight = FontWeight.Bold,
                            minLines = 2,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }
    }
}
