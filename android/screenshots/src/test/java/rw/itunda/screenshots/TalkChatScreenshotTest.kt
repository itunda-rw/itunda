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

    private fun capture(dark: Boolean, name: String) {
        NetworkClient.init(org.robolectric.RuntimeEnvironment.getApplication(), "http://localhost/")
        NetworkClient.demoMode = true
        rule.setContent { IdsTheme(darkTheme = dark) { Box(Modifier.fillMaxSize().background(Ids.colors.background)) { TalkEntryPoint(null, {}, { _, _, _ -> }) } } }
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Amina K.").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("Amina K.")[0].performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Message").fetchSemanticsNodes().isNotEmpty() }
        rule.mainClock.advanceTimeBy(600)
        rule.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    @Test fun chatLight() = capture(false, "talk-chat-light")
    @Test fun chatDark() = capture(true, "talk-chat-dark")
}
