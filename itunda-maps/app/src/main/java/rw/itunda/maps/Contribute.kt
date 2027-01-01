package rw.itunda.maps

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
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

    private fun field(context: Context, hint: String, value: String = "", type: Int = InputType.TYPE_CLASS_TEXT) = EditText(context).apply {
        this.hint = hint
        inputType = type
        setText(value)
    }

    private fun column(context: Context) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val side = (20 * resources.displayMetrics.density).toInt()
        setPadding(side, 0, side, 0)
    }

    private fun say(context: Context, words: String) = Toast.makeText(context, words, Toast.LENGTH_LONG).show()

    fun open(context: Context, place: Spot) {
        val correcting = place.kind != "pin" && place.kind != "plot"
        val form = column(context)
        form.addView(TextView(context).apply {
            text = t(
                "Shops and public places only, not homes. An itunda reviewer checks it before others see it.",
                "Amaduka n'ahantu hahurirwa gusa, si ingo. Umugenzuzi wa itunda arabanza akabisuzuma.",
            )
        })
        val name = field(context, t("Name", "Izina"), if (correcting) place.name else "")
        val kind = Spinner(context).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, CATEGORIES.map { t(it.second.first, it.second.second) })
            val now = if (place.kind == "convenience" || place.kind == "supermarket") "shop" else place.kind
            setSelection(CATEGORIES.indexOfFirst { it.first == now }.coerceAtLeast(0))
        }
        val phone = field(context, t("Phone", "Telefoni"), place.phone, InputType.TYPE_CLASS_PHONE)
        val hours = field(context, t("Hours, e.g. Mo-Sa 08:00-18:00", "Amasaha, urugero Mo-Sa 08:00-18:00"), place.hours)
        val website = field(context, t("Website", "Urubuga"), place.website, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val note = field(context, t("Note to the reviewer", "Ubutumwa ku mugenzuzi"))
        listOf(name, kind, phone, hours, website, note).forEach { form.addView(it) }
        val dialog = AlertDialog.Builder(context)
            .setTitle(if (correcting) t("Correct this place", "Kosora aha hantu") else t("Add a place here", "Ongeraho ahantu"))
            .setView(ScrollView(context).apply { addView(form) })
            .setPositiveButton(t("Send", "Ohereza"), null)
            .setNegativeButton(t("Cancel", "Reka"), null)
            .show()
        // Set after showing, so that the form stays open, with what was typed, until the server has taken it.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (name.text.toString().trim().length < 2) return@setOnClickListener run { name.error = t("Give its name", "Andika izina") }
            val body = JSONObject()
                .put("kind", if (correcting) "CORRECTION" else "NEW_PLACE")
                .put("category", CATEGORIES[kind.selectedItemPosition].first)
                .put("name", name.text.toString())
                .put("latitude", place.lat).put("longitude", place.lon)
                .put("phone", phone.text.toString()).put("openingHours", hours.text.toString())
                .put("website", website.text.toString()).put("note", note.text.toString())
            if (correcting) body.put("replacesName", place.name)
            send(context, body) { dialog.dismiss() }
        }
    }

    private fun send(context: Context, body: JSONObject, sent: () -> Unit) {
        if (Server.token == null) return signIn(context) { send(context, body, sent) }
        val main = android.os.Handler(context.mainLooper)
        thread {
            val result = runCatching { Server.call("api/v1/maps/contributions", body) }
            main.post {
                val failed = result.exceptionOrNull()
                when {
                    failed == null -> {
                        sent()
                        say(context, t("Sent. It will show once it has been checked.", "Byoherejwe. Bizagaragara bimaze gusuzumwa."))
                    }
                    failed is Server.Refused && failed.status == 401 -> {
                        Server.token = null
                        send(context, body, sent)
                    }
                    else -> say(context, why(failed))
                }
            }
        }
    }

    private fun why(failed: Throwable) = when {
        failed is Server.Refused && failed.status != 404 -> failed.message.orEmpty()
        else -> t("Could not send. The itunda server is not reachable for this yet.", "Ntibyoherejwe. Seriveri ya itunda ntiboneka.")
    }

    private fun signIn(context: Context, then: () -> Unit) {
        val form = column(context)
        val phone = field(context, t("itunda phone number", "Nimero ya telefoni ya itunda"), type = InputType.TYPE_CLASS_PHONE)
        val password = field(context, t("PIN or password", "PIN cyangwa ijambobanga"), type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        form.addView(phone)
        form.addView(password)
        val dialog = AlertDialog.Builder(context).setTitle(t("Sign in to itunda", "Injira muri itunda")).setView(form)
            .setPositiveButton(t("Sign in", "Injira"), null).setNegativeButton(t("Cancel", "Reka"), null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { button ->
            button.isEnabled = false
            val main = android.os.Handler(context.mainLooper)
            val number = phone.text.toString().trim()
            val secret = password.text.toString()
            thread {
                val result = runCatching { Server.signIn(number, secret) }
                main.post {
                    button.isEnabled = true
                    result.onSuccess { dialog.dismiss(); then() }.onFailure { say(context, why(it)) }
                }
            }
        }
    }
}
