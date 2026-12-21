package dev.piremote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

class Companion(val address: String, private val token: String) {
    init {
        require(Regex("""https://[a-z0-9-]+\.[a-z0-9-]+\.ts\.net""").matches(address) ||
            BuildConfig.DEBUG && address == "http://127.0.0.1:8787") { "Expected a Tailscale Serve address" }
    }

    suspend fun request(path: String, body: JSONObject? = null): JSONObject = withContext(Dispatchers.IO) {
        val http = URI(address + path).toURL().openConnection() as HttpURLConnection
        try {
            http.instanceFollowRedirects = false
            http.connectTimeout = 7000
            http.readTimeout = 22000
            if (token.isNotEmpty()) http.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                val bytes = body.toString().toByteArray()
                http.requestMethod = "POST"
                http.doOutput = true
                http.setFixedLengthStreamingMode(bytes.size)
                http.setRequestProperty("Content-Type", "application/json")
                http.outputStream.use { it.write(bytes) }
            }
            when (http.responseCode) {
                200 -> JSONObject(http.inputStream.bufferedReader().use { it.readText() })
                403 -> throw IOException("Pairing expired or revoked. Get a new QR from the PC.")
                409 -> throw IOException("Session busy or action expired. Check the latest messages.")
                else -> throw IOException("Companion returned ${http.responseCode}")
            }
        } finally {
            http.disconnect()
        }
    }

    companion object Pairing {
        fun load(file: File): Companion? {
            if (!file.exists()) return null
            return runCatching {
                val (address, token) = file.readLines()
                Companion(address, token)
            }.getOrNull()
        }

        suspend fun pair(file: File, qr: String): Companion {
            val address = qr.substringBefore('#')
            val code = qr.substringAfter('#', "")
            require(code.matches(Regex("[\\w-]{43}"))) { "Invalid pairing QR" }
            val result = Companion(address, "").request("/pair", JSONObject().put("code", code))
            val token = result.getString("token")
            file.writeText("$address\n$token")
            return Companion(address, token)
        }
    }
}
