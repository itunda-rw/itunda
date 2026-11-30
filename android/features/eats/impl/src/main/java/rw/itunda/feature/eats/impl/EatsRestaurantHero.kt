package rw.itunda.feature.eats.impl

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import androidx.compose.ui.layout.ContentScale
import rw.itunda.core.designsystem.components.ItundaArt
import rw.itunda.core.designsystem.components.ItundaArtSet
import rw.itunda.core.designsystem.components.pressScaleClickable
import rw.itunda.core.designsystem.theme.Ids

/** 220dp v1038 restaurant hero with the category art and working share/save actions. */
@Composable
fun EatsRestaurantHero(
    name: String,
    onBack: () -> Unit,
    category: String? = null,
    photoUrl: String? = null,
    isFavorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
) {
    val context = LocalContext.current
    val heroTint = when (category?.lowercase()) {
        "bakery" -> Color(0xFFFFE8C7)
        "cafe", "coffee" -> Color(0xFFDDF3E4)
        "local" -> Color(0xFFFFDDD4)
        "dessert" -> Color(0xFFFFF0B8)
        "fries", "fast food" -> Color(0xFFE6DDF7)
        else -> Color(0xFFE6DDF7)
    }
    val shareRestaurant = {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Check out $name on itunda Eats.")
        }
        context.startActivity(Intent.createChooser(send, "Share restaurant"))
    }
    Box(Modifier.fillMaxWidth().height(220.dp).background(heroTint)) {
        if (!photoUrl.isNullOrBlank()) {
            SubcomposeAsyncImage(
                model = photoUrl,
                contentDescription = "$name restaurant",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            ) {
                when (painter.state) {
                    is coil.compose.AsyncImagePainter.State.Success -> SubcomposeAsyncImageContent()
                    else -> Box(Modifier.fillMaxSize().background(heroTint), contentAlignment = Alignment.Center) {
                        ItundaArt(eatsCategoryArt(category), ItundaArtSet.Color, 120.dp)
                    }
                }
            }
        } else {
            Box(
                Modifier.align(Alignment.BottomEnd).offset(x = 110.dp, y = 110.dp).size(220.dp)
                    .clip(CircleShape).background(Color.White.copy(alpha = 0.35f)),
            )
            Box(Modifier.align(Alignment.CenterStart).offset(x = 18.dp, y = 28.dp).size(76.dp), contentAlignment = Alignment.Center) {
                ItundaArt("chips", ItundaArtSet.Color, 76.dp)
            }
            Box(Modifier.align(Alignment.Center).size(120.dp), contentAlignment = Alignment.Center) {
                ItundaArt(eatsCategoryArt(category), ItundaArtSet.Color, 120.dp)
            }
            Box(Modifier.align(Alignment.CenterEnd).offset(x = (-20).dp, y = 24.dp).size(88.dp), contentAlignment = Alignment.Center) {
                ItundaArt("juice", ItundaArtSet.Color, 88.dp)
            }
        }
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(28.dp)
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Ids.colors.background),
        )
        EatsHeroActionButton("Back", onBack, Modifier.padding(start = 10.dp, top = 12.dp)) {
            ItundaArt("back", ItundaArtSet.Line, 22.dp, tint = Ids.colors.textPrimary)
        }
        Row(Modifier.align(Alignment.TopEnd).padding(end = 10.dp, top = 12.dp)) {
            EatsHeroActionButton("Share restaurant", shareRestaurant) {
                Icon(Icons.Outlined.Share, contentDescription = null, tint = Ids.colors.textPrimary, modifier = Modifier.size(20.dp))
            }
            EatsHeroActionButton(
                if (isFavorite) "Remove from saved" else "Save restaurant",
                onToggleFavorite,
                Modifier.padding(start = 8.dp),
            ) {
                Icon(
                    if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = null,
                    tint = if (isFavorite) Color(0xFFFF5364) else Ids.colors.textPrimary,
                    modifier = Modifier.size(21.dp),
                )
            }
        }
    }
}

@Composable
private fun EatsHeroActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier.size(40.dp).clip(CircleShape).background(Color.White)
            .semantics { contentDescription = label }
            .pressScaleClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
