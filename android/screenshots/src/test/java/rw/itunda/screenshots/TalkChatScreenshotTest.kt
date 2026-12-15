package rw.itunda.screenshots

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import rw.itunda.core.designsystem.theme.Ids
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import rw.itunda.core.designsystem.theme.IdsTheme
import rw.itunda.core.network.NetworkClient
import rw.itunda.feature.my.impl.MyEntryPoint
import rw.itunda.feature.talk.impl.TalkEntryPoint

/** Opens the Amina K. conversation from the Messages list (prototype `chat`). */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
class TalkChatScreenshotTest {
    @get:Rule val rule = createComposeRule()


    /** Robolectric has no AndroidKeyStore, so build a TokenStore without its encrypted constructor. */
    private fun installPlainTokenStore() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val uf = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val unsafe = uf.get(null)
        val store = unsafeClass
            .getMethod("allocateInstance", Class::class.java)
            .invoke(unsafe, rw.itunda.core.network.TokenStore::class.java)
            as rw.itunda.core.network.TokenStore
        store.javaClass.getDeclaredField("prefs").apply { isAccessible = true }.set(store, app.getSharedPreferences("test_session", 0).also { it.edit().putString("user_id", "demo-user").commit() })
        NetworkClient::class.java.getDeclaredField("tokenStore").apply { isAccessible = true }.set(NetworkClient, store)
    }

    private fun capture(dark: Boolean, name: String, who: String = "Amina K.", waitFor: String = "See you on Friday", row: Int = 0) {
        installPlainTokenStore()
        NetworkClient.demoMode = true
        rule.setContent { IdsTheme(darkTheme = dark) { Box(Modifier.fillMaxSize().background(Ids.colors.background)) { TalkEntryPoint(null, {}, { _, _, _ -> }) } } }
        rule.waitUntil(10_000) { rule.onAllNodesWithText(who).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText(who)[row].performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText(waitFor).fetchSemanticsNodes().size > 0 && rule.onAllNodesWithText("Message").fetchSemanticsNodes().isNotEmpty() }
        rule.mainClock.advanceTimeBy(600)
        rule.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    @Test fun chatLight() = capture(false, "talk-chat-light")
    @Test fun chatDark() = capture(true, "talk-chat-dark")

    @Test fun marketLight() = capture(false, "talk-chat-market-light", "Patrick H.", "Yes, still available. Can you come on Saturday?")
    @Test fun jobsLight() = capture(false, "talk-chat-jobs-light", "Kigali Bakery", "Thanks for applying. Can you start tomorrow at 08:00?")
    @Test fun homesLight() = capture(false, "talk-chat-homes-light", "Agent Diane", "Yes. You can view it on Saturday morning.")
    @Test fun groupLight() = capture(false, "talk-chat-group-light", "Umurenge Savers", "Next turn is Eric M. on the 1st")
    @Test fun orderLight() = capture(false, "talk-chat-order-light", "Kigali Bakery", "Your order is on the way", row = 1)
    @Test fun supportLight() = capture(false, "talk-chat-support-light", "itunda support", "Your report was reviewed. Thank you.")
}
