package rw.itunda.maps

import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.Toast
import org.json.JSONObject
import kotlin.concurrent.thread

/** The form for adding a place at a pin, or correcting the place whose card is open. */
internal object Contribute {
    private val CATEGORIES = listOf(
        "shop" to ("Shop" to "Iduka"), "restaurant" to ("Restaurant" to "Resitora"), "cafe" to ("Café" to "Kafe"),
        "market" to ("Market" to "Isoko"), "pharmacy" to ("Pharmacy" to "Farumasi"), "clinic" to ("Clinic" to "Ivuriro"),
        "hospital" to ("Hospital" to "Ibitaro"), "bank" to ("Bank / ATM" to "Banki / ATM"),
        "money_transfer" to ("Money agent" to "Umu ajenti w'amafaranga"), "fuel" to ("Fuel station" to "Sitasiyo ya lisansi"),
        "hotel" to ("Hotel" to "Hoteli"), "school" to ("School" to "Ishuri"), "place_of_worship" to ("Place of worship" to "Urusengero"),
        "bus_stop" to ("Bus stop" to "Icyapa cya bisi"), "motorcycle_taxi" to ("Moto stand" to "Aho abamotari bahagarara"),
        "other" to ("Other" to "Ibindi"),
    )

    private fun say(context: Context, words: String) = Toast.makeText(context, words, Toast.LENGTH_LONG).show()

    fun open(context: Context, place: Spot) {
        val correcting = place.kind != "pin" && place.kind != "plot"
        val screen = FormScreen(
            context,
            if (correcting) t("Correct this place", "Kosora aha hantu") else t("Add a place", "Ongeraho ahantu"),
            t("Shops and public places, not homes. We check it before others see it.", "Amaduka n'ahantu hahurirwa, si ingo. Turabanza tukabisuzuma."),
            t("Send for review", "Ohereza bisuzumwe"),
        )
        val looks = screen.looks
        val name = screen.field(t("Name", "Izina"), t("e.g. Mama Aline Shop", "urugero Iduka rya Mama Aline"), if (correcting) place.name else "")

        screen.content.addView(screen.words(t("What kind of place?", "Ni ahantu bwoko ki?"), 13f, looks.faint), screen.space(18))
        val now = if (place.kind == "convenience" || place.kind == "supermarket") "shop" else place.kind
        var category = CATEGORIES.indexOfFirst { it.first == now }.coerceAtLeast(0)
        val choices = Wrap(context, looks.dp(8))
        val chips = CATEGORIES.map { (_, words) -> looks.pill(t(words.first, words.second), 14f) }
        fun paint() = chips.forEachIndexed { i, chip ->
            val on = i == category
            chip.background = looks.rounded(if (on) looks.accent else looks.soft, 20)
            chip.setTextColor(if (on) looks.onAccent else looks.text)
            chip.isSelected = on
        }
        chips.forEachIndexed { i, chip ->
            chip.elevation = 0f
            chip.minHeight = looks.dp(40)
            chip.gravity = Gravity.CENTER
            chip.setOnClickListener { category = i; paint() }
            choices.addView(chip)
        }
        paint()
        screen.content.addView(choices, screen.space(8))

        // The rest is welcome and not needed: it opens when asked for, or when there is something in it already.
        val more = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val phone = screen.field(t("Phone", "Telefoni"), "07…", place.phone, InputType.TYPE_CLASS_PHONE, more)
        val hours = screen.field(t("Opening hours", "Amasaha yo gufungura"), "Mo-Sa 08:00-18:00", place.hours, into = more)
        val website = screen.field(t("Website", "Urubuga"), "https://…", place.website, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, more)
        val note = screen.field(t("Note to the reviewer", "Ubutumwa ku mugenzuzi"), t("Anything that helps us check", "Icyadufasha kubisuzuma"), into = more)
        if (place.phone + place.hours + place.website == "") {
            val open = screen.words(t("+ Add phone, hours, website", "+ Ongeraho telefoni, amasaha, urubuga"), 15f, looks.accent)
            open.minHeight = looks.dp(48)
            open.gravity = Gravity.CENTER_VERTICAL
            open.setOnClickListener { open.visibility = android.view.View.GONE; more.visibility = android.view.View.VISIBLE }
            more.visibility = android.view.View.GONE
            screen.content.addView(open, screen.space(12))
        }
        screen.content.addView(more)

        screen.need(name) { it.trim().length >= 2 }
        screen.onAction {
            val body = JSONObject()
                .put("kind", if (correcting) "CORRECTION" else "NEW_PLACE")
                .put("category", CATEGORIES[category].first)
                .put("name", name.text.toString())
                .put("latitude", place.lat).put("longitude", place.lon)
                .put("phone", phone.text.toString()).put("openingHours", hours.text.toString())
                .put("website", website.text.toString()).put("note", note.text.toString())
            if (correcting) body.put("replacesName", place.name)
            send(context, screen, body)
        }
        screen.show()
    }

    private fun send(context: Context, form: FormScreen, body: JSONObject) {
        if (Server.token == null) return signIn(context) { send(context, form, body) }
        val main = android.os.Handler(context.mainLooper)
        form.ready(false)
        thread {
            val result = runCatching { Server.call("api/v1/maps/contributions", body) }
            main.post {
                form.ready(true)
                val failed = result.exceptionOrNull()
                when {
                    failed == null -> {
                        form.close()
                        say(context, t("Sent. It will show once it has been checked.", "Byoherejwe. Bizagaragara bimaze gusuzumwa."))
                    }
                    failed is Server.Refused && failed.status == 401 -> {
                        Server.token = null
                        send(context, form, body)
                    }
                    else -> form.problem(why(failed))
                }
            }
        }
    }

    private fun why(failed: Throwable) = when {
        failed is Server.Refused && failed.status != 404 -> failed.message.orEmpty()
        else -> t("Could not send. The itunda server is not reachable for this yet.", "Ntibyoherejwe. Seriveri ya itunda ntiboneka.")
    }

    fun signIn(
        context: Context,
        title: String = t("Sign in to send it", "Injira kugira ngo wohereze"),
        action: String = t("Sign in and send", "Injira wohereze"),
        then: () -> Unit,
    ) {
        val screen = FormScreen(
            context,
            title,
            t("Use your itunda account. Your PIN is not saved on this phone.", "Koresha konti yawe ya itunda. PIN yawe ntibikwa kuri telefoni."),
            action,
        )
        val phone = screen.field(t("Phone number", "Nimero ya telefoni"), "+2507…", type = InputType.TYPE_CLASS_PHONE)
        val password = screen.field(t("PIN or password", "PIN cyangwa ijambobanga"), "••••••", type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        fun enough() = phone.text.toString().trim().length >= 9 && password.text.isNotEmpty()
        screen.need(phone) { enough() }
        screen.need(password) { enough() }
        screen.onAction {
            screen.ready(false)
            val main = android.os.Handler(context.mainLooper)
            val number = phone.text.toString().trim()
            val secret = password.text.toString()
            thread {
                val result = runCatching { Server.signIn(number, secret) }
                main.post {
                    screen.ready(true)
                    result.onSuccess { screen.close(); then() }.onFailure { screen.problem(why(it)) }
                }
            }
        }
        screen.show()
    }
}
