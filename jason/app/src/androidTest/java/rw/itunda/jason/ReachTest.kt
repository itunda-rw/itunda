package rw.itunda.jason

import android.Manifest
import android.app.NotificationManager
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReachTest {
    @get:Rule
    val permissions: GrantPermissionRule =
        if (Build.VERSION.SDK_INT >= 33) GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
        else GrantPermissionRule.grant()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun shown(id: Int): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        for (i in 1..50) if (manager.activeNotifications.none { it.id == id }) Thread.sleep(100)
        return manager.activeNotifications.any { it.id == id }
    }

    @Test fun messagesAndCalls() {
        Reach.message(context, "저번에 말한 면접, 어땠어요?")
        assertTrue("no message", shown(Reach.MESSAGE_ID))
        Reach.call(context, "Time to get ready.")
        assertTrue("no call", shown(Reach.CALL_ID))
        Reach.hush(context)
        assertTrue(ChatLog(context).all().toString().contains("Time to get ready."))
        context.getSystemService(NotificationManager::class.java).cancelAll()
        ChatLog(context).clear()
    }
}
