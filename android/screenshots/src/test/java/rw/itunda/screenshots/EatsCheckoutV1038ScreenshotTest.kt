package rw.itunda.screenshots

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalTime
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import rw.itunda.core.designsystem.theme.IdsTheme
import rw.itunda.core.network.MerchantProductDto
import rw.itunda.core.network.ShoppingMerchantDto
import rw.itunda.feature.eats.impl.EatsCartLine
import rw.itunda.feature.eats.impl.EatsCheckoutGroupMember
import rw.itunda.feature.eats.impl.EatsCheckoutGroupSummary
import rw.itunda.feature.eats.impl.EatsCheckoutMode
import rw.itunda.feature.eats.impl.EatsCheckoutView
import rw.itunda.feature.eats.impl.EatsPaymentMethod

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h900dp-xxhdpi")
class EatsCheckoutV1038ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val screenshotNow = LocalTime.of(14, 0)

    private val restaurant = ShoppingMerchantDto(
        merchantId = "m1",
        businessName = "Kigali Bakery",
        category = "Bakery",
        cashbackRate = "2%",
        minOrderAmount = 2000.0,
    )
    private val menu = listOf(
        MerchantProductDto("p1", "m1", "Croissant", 1200.0, true, "2026-11-01"),
        MerchantProductDto("p2", "m1", "Mandazi, 6 pieces", 1000.0, true, "2026-11-01"),
        MerchantProductDto("p4", "m1", "Fruit juice", 1800.0, true, "2026-11-01"),
        MerchantProductDto("p5", "m1", "Hot milk tea", 1000.0, true, "2026-11-01"),
    )
    private val groupSummary = EatsCheckoutGroupSummary(
        peopleCount = 3,
        yourAmount = 1200.0,
        members = listOf(
            EatsCheckoutGroupMember("Amina K.", "1 item", 1000.0),
            EatsCheckoutGroupMember("Eric M.", "1 item", 1200.0),
        ),
        friendsTotal = 2200.0,
        splitBill = true,
    )

    private fun render(
        dark: Boolean,
        mode: EatsCheckoutMode = EatsCheckoutMode.DELIVERY,
        coupon: String? = null,
        tip: Int = 0,
        scheduled: String? = null,
        payBalance: Double = 120500.0,
        paymentMethod: EatsPaymentMethod = EatsPaymentMethod.ITUNDA_PAY,
        quantity: Int = 2,
        emptyCart: Boolean = false,
        includeMandazi: Boolean = false,
        initialDeliveryNotes: String = "",
        group: EatsCheckoutGroupSummary? = null,
    ) {
        rule.setContent {
            IdsTheme(darkTheme = dark) {
                Box(Modifier.fillMaxSize()) {
                    val cart = mutableStateMapOf<String, EatsCartLine>().apply {
                        if (!emptyCart) {
                            put("p1", EatsCartLine("p1", quantity))
                            if (includeMandazi) put("p2", EatsCartLine("p2", 1))
                        }
                    }
                    EatsCheckoutView(
                        restaurant = restaurant,
                        cart = cart,
                        menu = menu,
                        initialMode = mode,
                        initialAddress = "Kimironko, KG 11 Ave",
                        initialDeliveryNotes = initialDeliveryNotes,
                        savedCoupon = coupon,
                        initialPayBalance = payBalance,
                        initialBankBalance = 842300.0,
                        initialTipAmount = tip,
                        initialScheduledTime = scheduled,
                        initialPaymentMethod = paymentMethod,
                        initialGroupSummary = group,
                        now = screenshotNow,
                        onBack = {},
                        onOrderPlaced = {},
                        onDineInOrderPlaced = {},
                        deviceStepUpHost = { _, _, _ -> },
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun scrollByCssPx(delta: Int) {
        val density = rule.activity.resources.displayMetrics.density
        rule.onNodeWithTag("eats-checkout-scroll").performSemanticsAction(SemanticsActions.ScrollBy) {
            it.invoke(0f, delta * density)
        }
        rule.waitForIdle()
    }

    private fun captureState(
        state: String,
        dark: Boolean,
        mode: EatsCheckoutMode = EatsCheckoutMode.DELIVERY,
        coupon: String? = null,
        tip: Int = 0,
        scheduled: String? = null,
        payBalance: Double = 120500.0,
        paymentMethod: EatsPaymentMethod = EatsPaymentMethod.ITUNDA_PAY,
        quantity: Int = 2,
        emptyCart: Boolean = false,
        includeMandazi: Boolean = false,
        initialDeliveryNotes: String = "",
        group: EatsCheckoutGroupSummary? = null,
        action: String? = null,
        scrollOffsets: List<Int> = emptyList(),
    ) {
        render(
            dark = dark,
            mode = mode,
            coupon = coupon,
            tip = tip,
            scheduled = scheduled,
            payBalance = payBalance,
            paymentMethod = paymentMethod,
            quantity = quantity,
            emptyCart = emptyCart,
            includeMandazi = includeMandazi,
            initialDeliveryNotes = initialDeliveryNotes,
            group = group,
        )
        when (action) {
            "payment" -> rule.onNodeWithContentDescription("Open payment method").performScrollTo().performClick()
            "address" -> rule.onNodeWithText("Change").performClick()
            "confirm" -> rule.onNodeWithText("Pay 2,400 RWF").performClick()
        }
        rule.waitForIdle()
        when (state) {
            "empty" -> rule.onNodeWithText("Your cart is empty").assertExists()
            "delivery-below-minimum" -> rule.onNodeWithText("Add 800 RWF more to reach the minimum order.").assertExists()
            "payment-method-sheet" -> rule.onNodeWithText("Pay with").assertExists()
            "address-sheet" -> rule.onNodeWithText("Delivery address").assertExists()
            "payment-confirm-sheet" -> rule.onNodeWithText("Confirm it’s you").assertExists()
        }
        val theme = if (dark) "dark" else "light"
        rule.onRoot().captureRoboImage("build/screenshots/eats-prototype-checkout-$state-$theme.png")
        var previous = 0
        scrollOffsets.forEach { offset ->
            scrollByCssPx(offset - previous)
            rule.onRoot().captureRoboImage("build/screenshots/eats-prototype-checkout-$state-$theme-scroll-$offset.png")
            previous = offset
        }
    }

    @Test fun emptyLight() = captureState("empty", false, emptyCart = true)
    @Test fun emptyDark() = captureState("empty", true, emptyCart = true)

    @Test fun deliveryBelowMinimumLight() = captureState("delivery-below-minimum", false, quantity = 1, scrollOffsets = listOf(193, 386))
    @Test fun deliveryBelowMinimumDark() = captureState("delivery-below-minimum", true, quantity = 1, scrollOffsets = listOf(193, 386))

    @Test fun deliveryFilledLight() = captureState("delivery-filled", false, scrollOffsets = listOf(178, 356))
    @Test fun deliveryFilledDark() = captureState("delivery-filled", true, scrollOffsets = listOf(178, 356))

    @Test fun deliveryTip1000Light() = captureState("delivery-tip-1000", false, tip = 1000, scrollOffsets = listOf(195, 390))
    @Test fun deliveryTip1000Dark() = captureState("delivery-tip-1000", true, tip = 1000, scrollOffsets = listOf(195, 390))

    @Test fun deliveryNoteFilledLight() = captureState("delivery-note-filled", false, initialDeliveryNotes = "Please call when you arrive.", scrollOffsets = listOf(178, 356))
    @Test fun deliveryNoteFilledDark() = captureState("delivery-note-filled", true, initialDeliveryNotes = "Please call when you arrive.", scrollOffsets = listOf(178, 356))

    @Test fun deliveryEats20Light() = captureState("delivery-eats20", false, coupon = "EATS20", scrollOffsets = listOf(233, 466))
    @Test fun deliveryEats20Dark() = captureState("delivery-eats20", true, coupon = "EATS20", scrollOffsets = listOf(233, 466))

    @Test fun deliveryFreeDelLight() = captureState("delivery-freedel", false, coupon = "FREEDEL", scrollOffsets = listOf(216, 432))
    @Test fun deliveryFreeDelDark() = captureState("delivery-freedel", true, coupon = "FREEDEL", scrollOffsets = listOf(216, 432))

    @Test fun pickupFilledLight() = captureState("pickup-filled", false, mode = EatsCheckoutMode.PICKUP)
    @Test fun pickupFilledDark() = captureState("pickup-filled", true, mode = EatsCheckoutMode.PICKUP)

    @Test fun pickupEats20Light() = captureState("pickup-eats20", false, mode = EatsCheckoutMode.PICKUP, coupon = "EATS20", scrollOffsets = listOf(19, 37))
    @Test fun pickupEats20Dark() = captureState("pickup-eats20", true, mode = EatsCheckoutMode.PICKUP, coupon = "EATS20", scrollOffsets = listOf(19, 37))

    @Test fun scheduledLight() = captureState("scheduled", false, scheduled = "18:30", scrollOffsets = listOf(178, 356))
    @Test fun scheduledDark() = captureState("scheduled", true, scheduled = "18:30", scrollOffsets = listOf(178, 356))

    @Test fun paymentBankLight() = captureState("payment-bank", false, paymentMethod = EatsPaymentMethod.ITUNDA_BANK, scrollOffsets = listOf(178, 356))
    @Test fun paymentBankDark() = captureState("payment-bank", true, paymentMethod = EatsPaymentMethod.ITUNDA_BANK, scrollOffsets = listOf(178, 356))

    @Test fun paymentCashLight() = captureState("payment-cash", false, paymentMethod = EatsPaymentMethod.CASH, scrollOffsets = listOf(178, 356))
    @Test fun paymentCashDark() = captureState("payment-cash", true, paymentMethod = EatsPaymentMethod.CASH, scrollOffsets = listOf(178, 356))

    @Test fun insufficientBalanceLight() = captureState("insufficient-balance", false, payBalance = 1000.0, scrollOffsets = listOf(193, 386))
    @Test fun insufficientBalanceDark() = captureState("insufficient-balance", true, payBalance = 1000.0, scrollOffsets = listOf(193, 386))

    @Test fun paymentMethodSheetLight() = captureState("payment-method-sheet", false, action = "payment")
    @Test fun paymentMethodSheetDark() = captureState("payment-method-sheet", true, action = "payment")

    @Test fun addressSheetLight() = captureState("address-sheet", false, action = "address")
    @Test fun addressSheetDark() = captureState("address-sheet", true, action = "address")

    @Test fun paymentConfirmSheetLight() = captureState("payment-confirm-sheet", false, action = "confirm")
    @Test fun paymentConfirmSheetDark() = captureState("payment-confirm-sheet", true, action = "confirm")

    @Test fun groupSplitLight() = captureState("group-split", false, includeMandazi = true, group = groupSummary, scrollOffsets = listOf(373, 746))
    @Test fun groupSplitDark() = captureState("group-split", true, includeMandazi = true, group = groupSummary, scrollOffsets = listOf(373, 746))
}
