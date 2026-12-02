package rw.itunda.feature.eats.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import rw.itunda.core.designsystem.components.ItundaArt
import rw.itunda.core.designsystem.components.ItundaArtSet
import rw.itunda.core.designsystem.components.pressScaleClickable
import rw.itunda.core.network.ShoppingMerchantDto

/** Completed-order shortcuts, kept ahead of Popular in the v1038 Browse landing state. */
@Composable
internal fun EatsOrderAgainRail(
    restaurants: List<ShoppingMerchantDto>,
    favoriteIds: Set<String>,
    onOpen: (ShoppingMerchantDto) -> Unit,
    onToggleFavorite: (String) -> Unit,
) {
    if (restaurants.isEmpty()) return
    val palette = eatsPrototypePalette()
    Column {
        EatsSectionHeader("Order again", null)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            Row(
                Modifier.requiredWidth(maxWidth + 40.dp).horizontalScroll(rememberScrollState())
                    .padding(start = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                restaurants.forEach { merchant ->
                    val restaurant = merchant.toEatsPrototypeRestaurant()
                    Column(
                        Modifier.width(148.dp)
                            .testTag("eats-order-again-details-${merchant.merchantId}")
                            .semantics { contentDescription = "Order again: ${restaurant.name}" }
                            .pressScaleClickable { onOpen(merchant) },
                    ) {
                        Box(
                            Modifier.fillMaxWidth().height(111.dp).clip(RoundedCornerShape(20.dp))
                                .background(restaurant.background),
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                ItundaArt(restaurant.art, ItundaArtSet.Color, 84.dp)
                            }
                            Box(
                                Modifier.align(Alignment.BottomEnd).padding(8.dp).size(36.dp).clip(CircleShape)
                                    .background(Color.White)
                                    .semantics {
                                        contentDescription = if (merchant.merchantId in favoriteIds) {
                                            "Remove from favorites"
                                        } else {
                                            "Save"
                                        }
                                    }
                                    .pressScaleClickable { onToggleFavorite(merchant.merchantId) },
                                contentAlignment = Alignment.Center,
                            ) {
                                ItundaArt("heartred", ItundaArtSet.Proto, 20.dp)
                            }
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
                        Row(
                            Modifier.width(148.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "★",
                                color = Color(0xFFFFB321),
                                fontSize = 13.sp,
                                lineHeight = 18.2.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                String.format(Locale.US, "%.1f", restaurant.rating),
                                color = palette.primary,
                                fontSize = 13.sp,
                                lineHeight = 18.2.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                " · ${restaurant.deliveryMinutes} min",
                                color = palette.secondary,
                                fontSize = 13.sp,
                                lineHeight = 18.2.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Spacer(Modifier.height(1.dp))
                    }
                }
            }
        }
    }
}
