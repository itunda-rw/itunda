package rw.itunda.jason

import android.Manifest
import android.app.NotificationManager
import android.content.ContentValues
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import java.time.LocalDateTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Real calendar and real notifications on the emulator. */
@RunWith(AndroidJUnit4::class)
class ManagerTest {
    @get:Rule
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.READ_CALENDAR,
        Manifest.permission.WRITE_CALENDAR,
        Manifest.permission.POST_NOTIFICATIONS,
    )

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** A just-booted emulator can lose the first insert, so it is made again until it can be seen. */
    private fun createCalendar() {
        repeat(10) {
            val seen = context.contentResolver.query(
                Calendars.CONTENT_URI, arrayOf(Calendars._ID),
                "${Calendars.CALENDAR_ACCESS_LEVEL} >= ${Calendars.CAL_ACCESS_CONTRIBUTOR} AND ${Calendars.VISIBLE} = 1", null, null,
            )?.use { it.count > 0 } ?: false
            if (seen) return
            insertCalendar()
            Thread.sleep(1000)
        }
        throw AssertionError("the emulator would not keep a test calendar")
    }

    private fun insertCalendar() {
        val account = "jason-test"
        val uri = Calendars.CONTENT_URI.buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(Calendars.ACCOUNT_NAME, account)
            .appendQueryParameter(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            .build()
        context.contentResolver.insert(
            uri,
            ContentValues().apply {
                put(Calendars.ACCOUNT_NAME, account)
                put(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
                put(Calendars.NAME, account)
                put(Calendars.CALENDAR_DISPLAY_NAME, account)
                put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER)
                put(Calendars.OWNER_ACCOUNT, account)
                put(Calendars.VISIBLE, 1)
                put(Calendars.SYNC_EVENTS, 1)
            },
        )
    }

    @Test fun eventAddedByJasonGetsAReminder() {
        createCalendar()
        val start = LocalDateTime.now().plusMinutes(30).withSecond(0).withNano(0)
        val result = DeviceTools(context).perform(Action.Event("Fitting", start, 30))
        assertTrue(result, result.startsWith("Done"))

        val manager = Manager(context)
        manager.enabled = true
        Thread.sleep(2000)
        val titles = context.getSystemService(NotificationManager::class.java).activeNotifications
            .map { it.notification.extras.getString("android.title") }
        assertTrue(titles.toString(), "Up next: Fitting" in titles)
        manager.enabled = false
    }

    @Test fun movesAndCancelsAnEvent() {
        createCalendar()
        val tools = DeviceTools(context)
        val start = LocalDateTime.now().plusDays(5).withHour(15).withMinute(0).withSecond(0).withNano(0)
        val added = tools.perform(Action.Event("Dentist check", start, 60))
        Thread.sleep(1000)
        fun around() = readEvents(context, start.toLocalDate().minusDays(1).atStartOfDay(), start.toLocalDate().plusDays(2).atStartOfDay())
        fun found() = findEvents(
            readEvents(context, start.toLocalDate().atStartOfDay(), start.toLocalDate().plusDays(1).atStartOfDay()),
            "dentist check", start.toLocalDate(), LocalDateTime.now(),
        )
        assertTrue("$added; wanted $start; calendar has ${around()}", found().isNotEmpty())
        tools.perform(Action.Move(found().first(), start.plusHours(1)))
        Thread.sleep(1000)
        assertTrue(found().toString(), found().first().start == start.plusHours(1))
        found().forEach { tools.perform(Action.Cancel(it)) }
        Thread.sleep(1000)
        assertTrue(found().toString(), found().isEmpty())
    }

    @Test fun screenShowsWhatJasonSays() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            Thread.sleep(5000)
            val latch = CountDownLatch(1)
            var bubble = ""
            scenario.onActivity { activity ->
                activity.web.evaluateJavascript("document.getElementById('log').textContent") {
                    bubble = it
                    latch.countDown()
                }
            }
            assertTrue(latch.await(10, TimeUnit.SECONDS))
            // Whichever sentence he has reached by now.
            assertTrue(bubble, bubble.trim('"').isNotBlank())
        }
    }
}
