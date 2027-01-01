package rw.itunda.maps

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** itunda's own server, for the places people add. Calls block, so never on the main thread. */
internal object Server {
    private const val ITUNDA = "https://itunda-api-hptgu43hsa-du.a.run.app/"

    /** Changed only by tests, which stand in their own server. */
    var base = ITUNDA

    /**
     * Kept while the app is open and no longer: nothing that signs a person in is written to the phone, and the
     * password is not kept at all.
     */
    var token: String? = null

    class Refused(val status: Int, message: String) : Exception(message)

    fun call(path: String, body: JSONObject? = null): JSONObject {
        val link = URL(base + path).openConnection() as HttpURLConnection
        try {
            link.connectTimeout = 15_000
            link.readTimeout = 15_000
            // A redirect could carry the password or the token somewhere else.
            link.instanceFollowRedirects = false
            token?.let { link.setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                link.doOutput = true
                link.setRequestProperty("Content-Type", "application/json")
                link.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val status = link.responseCode
            val answer = (if (status < 400) link.inputStream else link.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
            if (status !in 200..299) {
                throw Refused(status, runCatching { JSONObject(answer).getString("message") }.getOrDefault("HTTP $status"))
            }
            return JSONObject(answer)
        } finally {
            link.disconnect()
        }
    }

    fun signIn(phone: String, password: String) {
        token = null
        token = call("api/v1/auth/login", JSONObject().put("phoneNumber", phone).put("password", password)).getString("accessToken")
    }
}
