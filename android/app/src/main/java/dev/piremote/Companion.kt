package dev.piremote

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.decodeHex
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.Proxy
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit.SECONDS
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class CompanionHttpError(val status: Int) : IOException("The PC returned HTTP $status.")
internal class CompanionProtocolError(message: String) : IOException(message)
internal const val maxImageBytes = 8 * 1024 * 1024
private val imageId = Regex("[a-f0-9]{36}|[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}")

internal class PendingCommand private constructor(
    val id: String,
    val action: String? = null,
    private val bodyJson: String? = null
) {
    fun body() = JSONObject(checkNotNull(bodyJson))

    fun stored(): Any = if (action == null) id
        else JSONObject().put("id", id).put("action", action).put("body", body())

    companion object {
        fun record(id: String, action: String, body: JSONObject): PendingCommand {
            // Only keep inputs needed to reconcile local UI; approval requests and decisions are ID-only.
            val fields = when (action) {
                "prompt" -> listOf("id", "text", "images", "mode")
                "cancelPending" -> listOf("id", "pendingId", "recall")
                "fork", "branch" -> listOf("id", "entryId")
                "stop", "new", "open", "release" -> listOf("id")
                else -> return PendingCommand(id)
            }
            val recovery = JSONObject()
            for (field in fields) if (body.has(field)) recovery.put(field, body.get(field))
            return PendingCommand(id, action, recovery.toString())
        }

        fun restore(stored: Any): PendingCommand {
            if (stored is String) return PendingCommand(stored)
            val entry = stored as JSONObject
            val id = entry.getString("id")
            val body = entry.optJSONObject("body") ?: return PendingCommand(id)
            return record(id, entry.optString("action"), body)
        }
    }
}

internal class CompanionConnection private constructor(
    private val endpoint: Endpoint,
    val host: String,
    private val token: String?,
    private val client: OkHttpClient?
) {
    val ip get() = endpoint.ip
    val demo get() = endpoint.demo
    val revoked get() = token == null

    fun connect(listener: WebSocketListener): WebSocket = checkNotNull(client).newWebSocket(
        authorized("wss", "/ws").build(), listener
    )

    suspend fun upload(bytes: ByteArray, mime: String): String {
        val request = authorized("https", "/files").post(bytes.toRequestBody(mime.toMediaType())).build()
        return checkNotNull(client).newCall(request).readJson().nonBlankString("id").also {
            if (!imageId.matches(it)) throw CompanionProtocolError("Invalid image ID.")
        }
    }

    suspend fun download(id: String): ByteArray {
        if (!imageId.matches(id)) throw CompanionProtocolError("Invalid image ID.")
        val request = authorized("https", "/files/$id").build()
        return checkNotNull(client).newCall(request).readBody { body ->
            val size = body.contentLength()
            if (size !in 1L..maxImageBytes.toLong()) throw CompanionProtocolError("Invalid image size.")
            val source = body.source()
            val valid = when (body.contentType()?.toString()) {
                "image/jpeg" -> source.rangeEquals(0, "ffd8ff".decodeHex())
                "image/png" -> source.rangeEquals(0, "89504e470d0a1a0a".decodeHex())
                "image/webp" -> source.rangeEquals(0, "52494646".decodeHex()) && source.rangeEquals(8, "57454250".decodeHex())
                else -> false
            }
            if (!valid) throw CompanionProtocolError("Invalid image format.")
            source.readByteArray(size)
        }
    }

    private fun authorized(scheme: String, path: String): Request.Builder =
        endpoint.request(scheme, path).header("Authorization", "Bearer ${checkNotNull(token)}")

    fun withoutCredential() = CompanionConnection(endpoint, host, null, null)

    fun stored(pending: Collection<PendingCommand>, drafts: Map<String, Draft>): JSONObject = JSONObject()
        .put("v", 1).put("ip", ip).put("port", endpoint.port).put("ca", endpoint.ca)
        .put("host", host).put("demo", demo).put("token", token ?: JSONObject.NULL)
        .put("pending", JSONArray(pending.map { it.stored() }))
        .put("drafts", JSONObject().apply {
            for ((id, draft) in drafts) put(id, JSONObject().put("text", draft.text).put("images", JSONArray(draft.images)))
        })

    companion object {
        suspend fun pair(raw: String): CompanionConnection {
            val (endpoint, code) = try {
                val qr = JSONObject(raw.trim())
                qr.nonBlankString("host")
                Endpoint.read(qr) to secret(qr, "code")
            } catch (_: Exception) {
                throw CompanionProtocolError("Invalid pairing QR. Scan the QR shown on your PC.")
            }
            val client = withContext(Dispatchers.IO) { endpoint.pinnedClient() }
            val body = JSONObject().put("v", 1).put("code", code).toString()
                .toRequestBody("application/json".toMediaType())
            val reply = client.newCall(endpoint.request("https", "/pair").post(body).build()).readJson()
            try {
                require(reply.get("v") == 1 && reply.get("demo") == endpoint.demo)
                return CompanionConnection(endpoint, reply.nonBlankString("host"), secret(reply, "token"), client)
            } catch (_: Exception) {
                throw CompanionProtocolError("Invalid pairing response from the PC.")
            }
        }

        fun restore(stored: JSONObject): CompanionConnection {
            val endpoint = Endpoint.read(stored)
            val token = if (stored.get("token") === JSONObject.NULL) null else secret(stored, "token")
            return CompanionConnection(endpoint, stored.nonBlankString("host"), token, token?.let { endpoint.pinnedClient() })
        }
    }
}

private class Endpoint(val ip: String, val port: Int, val ca: String, val demo: Boolean) {
    fun request(scheme: String, path: String) = Request.Builder().url("$scheme://$ip:$port$path")

    fun pinnedClient(): OkHttpClient {
        val certificate = try {
            val der = Base64.decode(ca, Base64.NO_WRAP)
            require(Base64.encodeToString(der, Base64.NO_WRAP) == ca)
            val cert = CertificateFactory.getInstance("X.509")
                .generateCertificate(der.inputStream()) as X509Certificate
            require(cert.encoded.contentEquals(der) && cert.basicConstraints >= 0)
            cert.checkValidity()
            cert
        } catch (_: Exception) {
            throw CompanionProtocolError("The PC certificate in the pairing QR is invalid or expired.")
        }
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null)
            setCertificateEntry("piremote", certificate)
        }
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
            init(store)
        }.trustManagers.filterIsInstance<X509TrustManager>().single()
        val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
        return OkHttpClient.Builder()
            .sslSocketFactory(tls.socketFactory, trust)
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(7, SECONDS)
            .readTimeout(15, SECONDS)
            .pingInterval(15, SECONDS)
            .build()
    }

    companion object {
        fun read(json: JSONObject): Endpoint {
            require(json.get("v") == 1)
            val ip = json.nonBlankString("ip")
            val port = json.get("port") as? Int ?: error("Invalid port")
            val demo = json.get("demo") as? Boolean ?: error("Invalid demo mode")
            val octets = ip.split('.').map { part ->
                part.toIntOrNull()?.takeIf { it in 0..255 && it.toString() == part }
            }
            val tailnet = octets.size == 4 && octets.all { it != null } &&
                octets[0] == 100 && checkNotNull(octets[1]) in 64..127
            require(port in 1..65535 && (tailnet || (BuildConfig.DEBUG && demo && ip == "127.0.0.1")))
            return Endpoint(ip, port, json.nonBlankString("ca"), demo)
        }
    }
}

private fun JSONObject.nonBlankString(name: String): String =
    (get(name) as? String)?.takeIf { it.isNotBlank() } ?: error("Invalid $name")

private fun secret(json: JSONObject, name: String): String {
    val encoded = json.nonBlankString(name)
    val flags = Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
    val decoded = Base64.decode(encoded, flags)
    require(decoded.size == 32 && Base64.encodeToString(decoded, flags) == encoded)
    return encoded
}

private suspend fun Call.readJson(): JSONObject = readBody { body ->
    val source = body.source()
    if (source.request(65537)) throw CompanionProtocolError("The PC response is too large.")
    val text = source.readUtf8()
    try {
        JSONObject(text)
    } catch (_: Exception) {
        throw CompanionProtocolError("The PC sent an invalid response.")
    }
}

private suspend fun <T> Call.readBody(read: (ResponseBody) -> T): T = suspendCancellableCoroutine { continuation ->
    timeout().timeout(30, SECONDS)
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

        override fun onResponse(call: Call, response: Response) {
            val result = try {
                response.use {
                    if (it.code != 200) throw CompanionHttpError(it.code)
                    read(it.body ?: throw CompanionProtocolError("The PC sent an empty response."))
                }
            } catch (e: Exception) {
                continuation.resumeWithException(e)
                return
            }
            continuation.resume(result)
        }
    })
}

internal class PairingStore(context: Context) {
    private val file = File(context.noBackupFilesDir, "pairing-v1").toPath()
    private val temporary = file.resolveSibling("pairing-v1.tmp")

    fun load(): JSONObject? {
        val encoded = try {
            Files.readAllBytes(file)
        } catch (_: NoSuchFileException) {
            return null
        }
        require(encoded.size > IV_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, checkNotNull(keys().getKey(KEY_ALIAS, null)),
            GCMParameterSpec(128, encoded, 0, IV_BYTES))
        return JSONObject(cipher.doFinal(encoded, IV_BYTES, encoded.size - IV_BYTES).decodeToString())
    }

    fun save(paired: CompanionConnection, pending: Collection<PendingCommand>, drafts: Map<String, Draft>) {
        val key = keys().getKey(KEY_ALIAS, null) as? SecretKey ?: KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build())
            }.generateKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == IV_BYTES)
        try {
            FileOutputStream(temporary.toFile()).use {
                it.write(cipher.iv)
                it.write(cipher.doFinal(paired.stored(pending, drafts).toString().encodeToByteArray()))
                it.fd.sync()
            }
            Files.move(temporary, file, ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    fun clear() {
        Files.deleteIfExists(file)
        Files.deleteIfExists(temporary)
        keys().deleteEntry(KEY_ALIAS)
    }

    private fun keys() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private companion object {
        const val KEY_ALIAS = "dev.piremote.pairing-v1"
        const val IV_BYTES = 12
    }
}
