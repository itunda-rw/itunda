package rw.itunda.jason

import android.Manifest
import android.app.NotificationManager
import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import java.time.LocalDateTime
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CallTest {
    @get:Rule
    val permissions: GrantPermissionRule =
        if (Build.VERSION.SDK_INT >= 33) GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
        else GrantPermissionRule.grant()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val notifications = context.getSystemService(NotificationManager::class.java)

    private fun waitFor(what: () -> Boolean): Boolean {
        for (i in 1..150) if (!what()) Thread.sleep(100)
        return what()
    }

    /** A real alarm a few seconds away rings; declining it leaves a message. */
    @Test fun ringsAndThenLeavesAMessage() {
        val calls = Calls(context)
        calls.cancelAll()
        ChatLog(context).clear()
        val call = calls.book(LocalDateTime.now().plusSeconds(3), "약 먹기", korean = true)
        assertTrue("never rang", waitFor { notifications.activeNotifications.any { it.id == call.id } })
        calls.missed(call.id)
        assertTrue("still booked", calls.all.isEmpty())
        assertTrue(ChatLog(context).all().toString().contains("약 먹기"))
        notifications.cancelAll()
        ChatLog(context).clear()
    }

    @Test fun aDailyCallComesBackTheNextDay() {
        val calls = Calls(context)
        calls.cancelAll()
        val at = LocalDateTime.now().plusHours(2).withSecond(0).withNano(0)
        val call = calls.book(at, "", korean = false, daily = true)
        calls.close(call.id)
        assertTrue(calls.all.toString(), calls.all.single().time == at.plusDays(1))
        calls.cancelAll()
        assertTrue(calls.all.isEmpty())
    }

    @Test fun voiceSpeaksKoreanAndEnglish() {
        val voice = loadVoice(context)
        for (sentence in listOf("좋은 아침! 일어날 시간이야.", "Good morning, time to get up.")) {
            val started = System.currentTimeMillis()
            val audio = voice.speakable(sentence, 1)
            Log.i("JasonSmoke", "voice: ${System.currentTimeMillis() - started} ms for ${audio.samples.size * 1000L / audio.sampleRate} ms")
            assertTrue("silent: $sentence", audio.samples.any { it > 0.05f })
        }
        voice.release()
    }
}
