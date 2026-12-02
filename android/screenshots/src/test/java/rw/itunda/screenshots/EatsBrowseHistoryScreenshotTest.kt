package rw.itunda.screenshots

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import rw.itunda.core.designsystem.theme.IdsTheme
import rw.itunda.core.network.NetworkClient
import rw.itunda.core.network.RecentlyViewedRestaurantDto
import rw.itunda.core.network.RecentlyViewedRestaurantsStore
import rw.itunda.feature.eats.impl.EatsContent
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
class EatsBrowseHistoryScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val recentlyViewedStore by lazy {
        RecentlyViewedRestaurantsStore(RuntimeEnvironment.getApplication())
    }

    @Before fun setUp() {
        NetworkClient.demoMode = true
        NetworkClient.demoEatsOrdersFixture = false
        recentlyViewedStore.clear()
    }

    @After fun tearDown() {
        recentlyViewedStore.clear()
        NetworkClient.demoEatsOrdersFixture = false
        NetworkClient.demoMode = false
    }

    private fun seedRecentlyViewed() {
        recentlyViewedStore.add(RecentlyViewedRestaurantDto("m3", "Mama Rice House", "Local"))
        recentlyViewedStore.add(RecentlyViewedRestaurantDto("m2", "Nyamirambo Grill", "Brochette"))
    }

    private fun show(dark: Boolean, orderAgain: Boolean = false, recentlyViewed: Boolean = false) {
        NetworkClient.demoMode = true
        NetworkClient.demoEatsOrdersFixture = orderAgain
        rule.activity.actionBar?.hide()
        rule.setContent {
            IdsTheme(darkTheme = dark) {
                EatsContent(deviceStepUpHost = { _, _, _ -> })
            }
        }
        rule.waitUntil(10_000) {
            rule.onAllNodesWithContentDescription("Search restaurants").fetchSemanticsNodes().isNotEmpty()
        }
        rule.runOnIdle {
            NetworkClient.demoMode = true
            NetworkClient.demoEatsOrdersFixture = orderAgain
        }
        val search = rule.onNodeWithContentDescription("Search restaurants")
        search.performTextInput(" ")
        search.performTextClearance()
        rule.waitUntil(60_000) {
            rule.onAllNodesWithTag("eats-browse-data-ready").fetchSemanticsNodes().isNotEmpty()
        }
        rule.waitUntil(20_000) {
            rule.onAllNodesWithText("Popular this week").fetchSemanticsNodes().isNotEmpty()
        }
        if (orderAgain) {
            rule.waitUntil(20_000) {
                rule.onAllNodesWithText("Order again").fetchSemanticsNodes().isNotEmpty()
            }
        }
        if (recentlyViewed) {
            rule.waitUntil(20_000) {
                rule.onAllNodesWithText("Recently viewed").fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    private fun capture(name: String) = rule.onRoot().captureRoboImage("build/screenshots/$name.png")

    private fun assertNear(expected: Float, actual: Float, label: String, tolerance: Float = 1.5f) {
        assertTrue("$label expected $expected dp, got $actual dp", abs(expected - actual) <= tolerance)
    }

    // Compose semantics bounds are physical pixels; prototype measurements are CSS px == dp.
    private fun pxToDp(value: Float): Float = value / rule.activity.resources.displayMetrics.density

    private fun assertOrderAgainGeometry() {
        val orderAgain = rule.onAllNodesWithText("Order again").get(0).fetchSemanticsNode().boundsInRoot
        val popular = rule.onAllNodesWithText("Popular this week").get(0).fetchSemanticsNode().boundsInRoot
        val card = rule.onNodeWithContentDescription("Order again: Kigali Bakery").fetchSemanticsNode().boundsInRoot
        assertNear(236.8f, pxToDp(popular.top - orderAgain.top), "Order again to Popular heading offset")
        assertNear(148f, pxToDp(card.width), "Order-again card width", 0.5f)
        assertNear(176.2f, pxToDp(card.height), "Order-again card height")
    }

    @Test fun orderAgainLight() {
        show(dark = false, orderAgain = true)
        assertTrue(rule.onAllNodesWithTag("eats-order-again-details-m1").fetchSemanticsNodes().isNotEmpty())
        assertOrderAgainGeometry()
        capture("eats-prototype-browse-order-again-light")
        rule.onNodeWithContentDescription("Order again: Kigali Bakery").performClick()
        rule.waitUntil(20_000) {
            rule.onAllNodesWithText("Menu").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun orderAgainDark() {
        show(dark = true, orderAgain = true)
        assertTrue(rule.onAllNodesWithTag("eats-order-again-details-m1").fetchSemanticsNodes().isNotEmpty())
        assertOrderAgainGeometry()
        capture("eats-prototype-browse-order-again-dark")
    }

    @Test fun recentlyViewedLight() {
        seedRecentlyViewed()
        show(dark = false, recentlyViewed = true)
        capture("eats-prototype-browse-recently-viewed-light")
        rule.onNodeWithContentDescription("Clear recently viewed").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("Recently viewed").fetchSemanticsNodes().isEmpty()
        }
        assertTrue(recentlyViewedStore.getAll().isEmpty())
    }

    @Test fun recentlyViewedDark() {
        seedRecentlyViewed()
        show(dark = true, recentlyViewed = true)
        capture("eats-prototype-browse-recently-viewed-dark")
    }

    @Test fun recentlyViewedCardOpensCurrentRestaurant() {
        seedRecentlyViewed()
        show(dark = false, recentlyViewed = true)
        rule.onNodeWithContentDescription("Recently viewed: Nyamirambo Grill").performScrollTo().performClick()
        rule.waitUntil(20_000) {
            rule.onAllNodesWithText("Menu").fetchSemanticsNodes().isNotEmpty()
        }
    }
}
