package rw.itunda.feature.eats.impl

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import java.util.Locale
import rw.itunda.core.designsystem.components.pressScaleClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import rw.itunda.core.designsystem.components.EmptyState
import rw.itunda.core.designsystem.components.StatusBadge
import rw.itunda.core.designsystem.components.IdsTextField
import rw.itunda.core.designsystem.components.QtyButton
import rw.itunda.core.designsystem.components.SkeletonBlock
import rw.itunda.core.designsystem.theme.Ids
import rw.itunda.core.network.AddressSuggestionDto
import rw.itunda.core.network.MapBookmarkDto
import rw.itunda.core.network.MerchantProductDto
import rw.itunda.core.network.NetworkClient
import rw.itunda.core.network.ShoppingMerchantDto




@Composable
@OptIn(ExperimentalFoundationApi::class)
fun RestaurantMenuView(
    restaurant: ShoppingMerchantDto,
    menu: List<MerchantProductDto>?,
    cart: SnapshotStateMap<String, EatsCartLine>,
    onBack: () -> Unit,
    onCheckout: () -> Unit,
    isPickup: Boolean = false,
    onModeChange: (EatsCheckoutMode) -> Unit = {},
    onGroupOrder: () -> Unit = {},
    onItemPreferences: (String) -> Unit = {},
    isFavorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
) {
    BackHandler(onBack = onBack)
    var selectedTab by remember { mutableStateOf("Menu") }
    var selectedItemForDetails by remember { mutableStateOf<MerchantProductDto?>(null) }
    var menuSearch by remember { mutableStateOf("") }
    var selectedMenuCategory by remember { mutableStateOf("Popular") }
    val menuScrollState = rememberScrollState()
    val menuScope = rememberCoroutineScope()
    val sectionRequesters = remember { EATS_MENU_CATEGORIES.associateWith { androidx.compose.foundation.relocation.BringIntoViewRequester() } }
    val cartCount = cart.values.sumOf { it.quantity }
    val cartSubtotal = cart.values.filter { it.quantity > 0 }.sumOf { line ->
        val item = menu?.find { it.id == line.productId }
        if (item != null) eatsLineUnitPrice(item, line.choiceIds) * line.quantity else 0.0
    }
    val cartOriginalSubtotal = cart.values.filter { it.quantity > 0 }.sumOf { line ->
        val item = menu?.find { it.id == line.productId }
        if (item != null) (item.originalPrice ?: item.price) * line.quantity else 0.0
    }

    fun setSimpleQty(productId: String, qty: Int) {
        val productLines = cart.entries.filter { it.value.productId == productId }
        val currentQuantity = productLines.sumOf { it.value.quantity }
        val difference = maxOf(0, qty) - currentQuantity
        if (difference > 0) {
            val key = eatsCartKey(productId, emptyList())
            cart[key] = EatsCartLine(productId, (cart[key]?.quantity ?: 0) + difference)
        } else if (difference < 0) {
            var remaining = -difference
            productLines.asReversed().forEach { entry ->
                if (remaining > 0) {
                    val removed = minOf(entry.value.quantity, remaining)
                    val nextQuantity = entry.value.quantity - removed
                    if (nextQuantity == 0) cart.remove(entry.key)
                    else cart[entry.key] = entry.value.copy(quantity = nextQuantity)
                    remaining -= removed
                }
            }
        }
    }

    val p = eatsPrototypePalette()
    val menuProducts = menu.orEmpty()
    val visibleSections = if (menuSearch.isBlank()) {
        eatsMenuSections(menuProducts)
    } else {
        val results = menuProducts.filter {
            it.name.contains(menuSearch, ignoreCase = true) || it.description.orEmpty().contains(menuSearch, ignoreCase = true)
        }
        if (results.isEmpty()) emptyList() else listOf("Results" to results)
    }

    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(p.background)) {
        Column(Modifier.fillMaxSize().padding(bottom = Ids.layout.screenVertical)) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(menuScrollState),
            ) {
                EatsRestaurantHero(
                    name = restaurant.businessName,
                    onBack = onBack,
                    category = restaurant.category,
                    photoUrl = restaurant.photoUrl,
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite,
                )
                EatsRestaurantSummaryDetails(restaurant, isPickup)
                Row(
                    Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EatsModeSwitch(
                        isPickup,
                        { pickup -> onModeChange(if (pickup) EatsCheckoutMode.PICKUP else EatsCheckoutMode.DELIVERY) },
                        Modifier.weight(1f),
                    )
                }
                Row(
                    Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Group order",
                        color = p.primary,
                        fontSize = 16.sp,
                        lineHeight = 22.4.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f).pressScaleClickable(onClick = onGroupOrder),
                    )
                    Text("›", color = p.secondary, fontSize = 22.sp, modifier = Modifier.pressScaleClickable(onClick = onGroupOrder))
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth().height(48.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(26.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf("Menu", "Info", "Reviews").forEach { tab ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.height(48.dp).pressScaleClickable { selectedTab = tab },
                            verticalArrangement = Arrangement.Bottom,
                        ) {
                            Text(
                                tab,
                                color = if (selectedTab == tab) p.primary else p.secondary,
                                fontSize = 16.sp,
                                lineHeight = 22.4.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                            Box(
                                Modifier.width(30.dp).height(2.dp)
                                    .background(if (selectedTab == tab) p.primary else Color.Transparent, RoundedCornerShape(1.dp)),
                            )
                        }
                    }
                }
                when (selectedTab) {
                    "Info" -> {
                        val prototype = restaurant.toEatsPrototypeRestaurant()
                        val details = listOfNotNull(
                            "Category" to (restaurant.category ?: "Restaurant"),
                            restaurant.openingHours?.let { "Opening hours" to it },
                            restaurant.phoneNumber?.let { "Phone" to it },
                            "Distance" to String.format(Locale.US, "%.1f km", restaurant.distanceKm ?: prototype.distanceKm),
                            "Minimum order" to String.format(Locale.US, "%,d RWF", restaurant.minOrderAmount?.toInt() ?: prototype.minOrderRwf),
                        )
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Text("About this restaurant", color = p.primary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text(prototype.subtitle, color = p.secondary, fontSize = 14.sp, lineHeight = 19.6.sp)
                            details.forEach { (label, value) ->
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(label, color = p.secondary, fontSize = 12.sp, lineHeight = 16.8.sp)
                                    Text(value, color = p.primary, fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                    "Reviews" -> {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)) {
                            RestaurantRatingBadge(restaurant.merchantId, initiallyExpanded = true)
                        }
                    }
                    else -> {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 14.dp)) {
                            EatsMenuSearchField(menuSearch) { menuSearch = it }
                        }
                        if (menu != null && menu.isNotEmpty() && menuSearch.isBlank()) {
                            EatsMenuCategoryRail(selectedMenuCategory) { category ->
                                selectedMenuCategory = category
                                menuScope.launch { sectionRequesters[category]?.bringIntoView() }
                            }
                        }
                        when {
                            menu == null -> SkeletonBlock(height = 72.dp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
                            menu.isEmpty() -> EmptyState("This restaurant hasn't added menu items yet — check back soon.", icon = Icons.Outlined.RestaurantMenu)
                            visibleSections.isEmpty() -> EmptyState("No menu items match your search.", icon = Icons.Outlined.RestaurantMenu)
                            else -> visibleSections.forEach { (category, products) ->
                                val requester = sectionRequesters[category]
                                Column(
                                    Modifier.fillMaxWidth().then(
                                        if (requester != null) Modifier.bringIntoViewRequester(requester) else Modifier,
                                    ),
                                ) {
                                    Box(
                                        Modifier.fillMaxWidth().height(52.7.dp).padding(start = 24.dp),
                                        contentAlignment = Alignment.CenterStart,
                                    ) {
                                        Text(category, color = p.primary, fontSize = 19.sp, lineHeight = 24.7.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp)
                                    }
                                    products.forEach { product ->
                                        val itemQuantity = cart.values.filter { it.productId == product.id }.sumOf { it.quantity }
                                        EatsMenuItemRow(
                                            name = product.name,
                                            description = product.description,
                                            price = String.format(Locale.US, "%,.0f RWF", product.price),
                                            originalPrice = product.originalPrice?.takeIf { it > product.price }?.let { String.format(Locale.US, "%,.0f RWF", it) },
                                            imageUrl = product.imageUrl,
                                            qty = itemQuantity,
                                            optionsHint = null,
                                            onOpenDetails = { selectedItemForDetails = product },
                                            art = eatsMenuItemArt(product.name),
                                            onAdd = { setSimpleQty(product.id, itemQuantity + 1) },
                                            onMinus = { if (itemQuantity > 0) setSimpleQty(product.id, itemQuantity - 1) },
                                        )
                                    }
                                }
                            }
                        }
                        cart.values.filter { it.quantity > 0 }.lastOrNull()?.let { lastLine ->
                            EatsFrequentlyOrderedWith(productId = lastLine.productId) { item ->
                                val currentQuantity = cart.values.filter { it.productId == item.id }.sumOf { it.quantity }
                                setSimpleQty(item.id, currentQuantity + 1)
                            }
                        }
                    }
                }
            }
            if (cartCount > 0) {
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)
                        .clip(RoundedCornerShape(16.dp)).background(p.brandFill)
                        .pressScaleClickable(onClick = onCheckout).padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.ShoppingCart, contentDescription = null, tint = p.brandOn, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Checkout ($cartCount item${if (cartCount == 1) "" else "s"})", color = p.brandOn, fontWeight = FontWeight.Bold)
                        }
                        Row(verticalAlignment = Alignment.Bottom) {
                            if (cartOriginalSubtotal > cartSubtotal) {
                                Text(
                                    String.format(Locale.US, "%,.0f RWF", cartOriginalSubtotal),
                                    color = p.brandOn.copy(alpha = 0.7f),
                                    fontSize = 12.sp,
                                    textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough,
                                    modifier = Modifier.padding(end = 6.dp),
                                )
                            }
                            Text(String.format(Locale.US, "%,.0f RWF", cartSubtotal), color = p.brandOn, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
        selectedItemForDetails?.let { item ->
            EatsMenuItemSheet(
                name = item.name,
                description = item.description,
                price = item.price,
                optionGroups = item.eatsOptionGroups(),
                art = eatsMenuItemArt(item.name),
                onDismiss = { selectedItemForDetails = null },
                onAdd = { quantity, choiceIds, preferences ->
                    val normalizedChoiceIds = choiceIds.sorted()
                    val key = eatsCartKey(item.id, normalizedChoiceIds)
                    cart[key] = EatsCartLine(item.id, (cart[key]?.quantity ?: 0) + quantity, normalizedChoiceIds)
                    if (preferences.isNotEmpty()) {
                        onItemPreferences(item.name + ": " + preferences.joinToString(", "))
                    }
                    selectedItemForDetails = null
                },
            )
        }
    }
}

// Real self-hosted address-search autocomplete (2026-07-18) -- itunda's own Nominatim
// geocoder, not a third-party Maps API. Mirrors bank-mfe's AddressAutocomplete component:
// debounced real search-as-you-type, a real suggestion dropdown, and on selection the
// real resolved coordinates are handed back so the caller can submit them explicitly
// (taking priority over EatsOrderService's own automatic single-best-match fallback).
// Typing without selecting still places a real order via that fallback.
@Composable
internal fun AddressAutocompleteField(
    address: String,
    onAddressChange: (String) -> Unit,
    onSuggestionSelected: (AddressSuggestionDto) -> Unit,
) {
    var suggestions by remember { mutableStateOf<List<AddressSuggestionDto>>(emptyList()) }
    var justSelected by remember { mutableStateOf(false) }
    // Real Uber/Kakao T-style saved-places quick-select (2026-08-23) -- same real gap
    // already closed for ride booking (RideScreen.kt): itunda's own "map bookmarks"
    // feature (the Maps tab's star/save) was never surfaced here either, despite a
    // delivery address being an even more universal need than a ride destination
    // (every single delivery order needs one). No new backend work -- same existing
    // GET /api/v1/maps/bookmarks this field's own search suggestions already sit
    // alongside.
    var bookmarks by remember { mutableStateOf<List<MapBookmarkDto>>(emptyList()) }
    LaunchedEffect(Unit) {
        try {
            bookmarks = NetworkClient.apiService.getMyMapBookmarks().bookmarks
        } catch (_: Exception) {
            // Real, non-critical -- the quick-select list just won't render if this fails.
        }
    }

    LaunchedEffect(address) {
        if (justSelected) {
            justSelected = false
            return@LaunchedEffect
        }
        if (address.trim().length < 3) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(400)
        suggestions = try {
            val res = NetworkClient.apiService.searchDeliveryAddress(address.trim())
            if (res.success) res.suggestions else emptyList()
        } catch (e: Exception) {
            // Real, non-critical -- a failed suggestion fetch shouldn't block typing a
            // plain address; the order still places, just without a confirmed pin.
            emptyList()
        }
    }

    Column {
        IdsTextField(
            value = address,
            onValueChange = onAddressChange,
            label = "Delivery address",
            modifier = Modifier.fillMaxWidth(),
        )
        if (suggestions.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(Ids.layout.cardCornerRadius),
                colors = CardDefaults.cardColors(containerColor = Ids.colors.surface),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            ) {
                Column {
                    suggestions.forEach { s ->
                        Text(
                            s.displayName,
                            color = Ids.colors.textPrimary,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .pressScaleClickable {
                                    justSelected = true
                                    suggestions = emptyList()
                                    onSuggestionSelected(s)
                                }
                                .padding(12.dp),
                        )
                    }
                }
            }
        } else if (address.isBlank() && bookmarks.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(Ids.layout.cardCornerRadius),
                colors = CardDefaults.cardColors(containerColor = Ids.colors.surface),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            ) {
                Column {
                    Text(
                        "Saved places", color = Ids.colors.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                    bookmarks.forEach { b ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .pressScaleClickable {
                                    justSelected = true
                                    onSuggestionSelected(AddressSuggestionDto(b.displayName, b.latitude, b.longitude))
                                }
                                .padding(12.dp),
                        ) {
                            Box(
                                modifier = Modifier.size(8.dp).clip(RoundedCornerShape(4.dp))
                                    .background(runCatching { Color(android.graphics.Color.parseColor(b.color)) }.getOrDefault(Ids.colors.brand)),
                            )
                            Text(b.displayName, color = Ids.colors.textPrimary, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

