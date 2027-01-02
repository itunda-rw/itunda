package rw.itunda.maps

import android.Manifest
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.net.ServerSocket
import java.util.Collections
import kotlin.concurrent.thread

/** Added places, against a stand-in for itunda's server that answers on the phone itself. */
@RunWith(AndroidJUnit4::class)
class MapCommunityDeviceTest {
    // Without it Android's own question about location covers the form.
    @get:Rule
    val permissions: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val server = ServerSocket(0)
    private val asked = Collections.synchronizedList(mutableListOf<String>())
    private val real = Server.base

    private val published = """{"success":true,"hasMore":false,"places":[{"id":"mpc_1","kind":"NEW_PLACE","category":"shop",
        "name":"Duka Testwa","replacesName":null,"latitude":-1.95,"longitude":30.06,"phone":"+250788000000","openingHours":null,"website":null}]}"""

    @Before fun start() {
        downloaded(context)
        thread(isDaemon = true) {
            while (true) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                socket.use {
                    val input = it.getInputStream().buffered()
                    fun line() = generateSequence { input.read().takeIf { c -> c >= 0 && c != '\n'.code } }.map { c -> c.toChar() }.joinToString("").trim()
                    val first = line()
                    var length = 0
                    var signed = false
                    while (true) {
                        val header = line()
                        if (header.isEmpty()) break
                        if (header.startsWith("Content-Length:", true)) length = header.substringAfter(':').trim().toInt()
                        if (header.startsWith("Authorization: Bearer t1", true)) signed = true
                    }
                    val body = ByteArray(length).also { bytes -> var at = 0; while (at < length) at += input.read(bytes, at, length - at) }.decodeToString()
                    asked.add("$first $signed $body")
                    val answer = when {
                        "community-places" in first -> published
                        "auth/login" in first -> """{"success":true,"accessToken":"t1"}"""
                        first.startsWith("GET /api/v1/system/maps/contributions") -> """{"success":true,"contributions":[{"id":"mpc_2",
                            "kind":"NEW_PLACE","category":"shop","name":"Duka Rishya","replacesName":null,"latitude":-1.95,"longitude":30.06,
                            "phone":"+250788000001","openingHours":null,"website":null,"note":"Beside the church"}]}"""
                        else -> """{"success":true}"""
                    }.toByteArray()
                    it.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${answer.size}\r\nConnection: close\r\n\r\n".toByteArray() + answer)
                }
            }
        }
        Server.base = "http://127.0.0.1:${server.localPort}/"
        Server.token = null
    }

    @After fun stop() {
        Server.base = real
        Server.token = null
        server.close()
    }

    @Test fun findsAnAddedPlace() {
        Community.sync(context)
        val found = PlaceSearch.find(context, "duka testwa").first()
        assertEquals("Duka Testwa", found.name)
        assertEquals("+250788000000", found.phone)
    }

    @Test fun aReviewerApprovesAWaitingPlace() {
        ActivityScenario.launch(MapActivity::class.java).use { scenario ->
            scenario.onActivity { ReviewScreen(it) {}.open() }
            Thread.sleep(1_000)
            typeAndPress("+2507…", "+250788123456", null)
            typeAndPress("••••••", "123456", "Sign in")
            touch("Approve")
            shot("review")
            touch("Approve?")
            repeat(20) { if (asked.none { "mpc_2/approve" in it }) Thread.sleep(500) }
            val approved = asked.first { "mpc_2/approve" in it }
            assertTrue("approved without signing in: $approved", approved.startsWith("POST ") && " true " in approved)
        }
    }

    /** Presses the button that says exactly this, in whatever window is on top. */
    private fun touch(words: String) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun find(node: android.view.accessibility.AccessibilityNodeInfo?): android.view.accessibility.AccessibilityNodeInfo? {
            node ?: return null
            if (node.text?.toString() == words && node.isClickable) return node
            for (i in 0 until node.childCount) find(node.getChild(i))?.let { return it }
            return null
        }
        repeat(20) {
            val found = find(automation.rootInActiveWindow)
            if (found != null) {
                assertTrue(found.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
                return
            }
            Thread.sleep(500)
        }
        throw AssertionError("no button saying '$words'")
    }

    @Test fun signsInAndSendsAPlace() {
        ActivityScenario.launch(MapActivity::class.java).use { scenario ->
            scenario.onActivity { Contribute.open(it, Spot("A pin", "", "pin", -1.95, 30.06)) }
            Thread.sleep(1_000)
            shot("add-place")
            typeAndPress("e.g. Mama Aline Shop", "Mama Aline Shop", null)
            Thread.sleep(1_000)
            shot("add-place-named")
            typeAndPress("Mama Aline Shop", "Mama Aline Shop", "Send for review")
            Thread.sleep(1_000)
            shot("sign-in")
            typeAndPress("+2507…", "+250788123456", null)
            typeAndPress("••••••", "123456", "Sign in and send")
            repeat(20) { if (asked.none { it.startsWith("POST /api/v1/maps/contributions") }) Thread.sleep(500) }
            val sent = asked.first { it.startsWith("POST /api/v1/maps/contributions") }
            assertTrue("sent without signing in: $sent", " true " in sent)
            val body = JSONObject(sent.substring(sent.indexOf('{')))
            assertEquals("NEW_PLACE", body.getString("kind"))
            assertEquals("Mama Aline Shop", body.getString("name"))
        }
    }

    /** Dialogs are windows of their own: what is in them is reached as a screen reader would. */
    private fun typeAndPress(hint: String, words: String, button: String?) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun find(node: android.view.accessibility.AccessibilityNodeInfo?, match: (android.view.accessibility.AccessibilityNodeInfo) -> Boolean): android.view.accessibility.AccessibilityNodeInfo? {
            node ?: return null
            if (match(node)) return node
            for (i in 0 until node.childCount) find(node.getChild(i), match)?.let { return it }
            return null
        }
        fun wait(match: (android.view.accessibility.AccessibilityNodeInfo) -> Boolean): android.view.accessibility.AccessibilityNodeInfo {
            repeat(20) {
                find(automation.rootInActiveWindow, match)?.let { return it }
                Thread.sleep(500)
            }
            throw AssertionError("not on screen: $hint / $button")
        }
        val box = wait { it.isEditable && (it.hintText?.toString() == hint || it.text?.toString() == hint) }
        val typed = android.os.Bundle().apply {
            putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, words)
        }
        assertTrue(box.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT, typed))
        if (button != null) {
            Thread.sleep(300)
            wait { it.isClickable && it.text?.toString().equals(button, ignoreCase = true) }
                .performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
        }
    }
}
