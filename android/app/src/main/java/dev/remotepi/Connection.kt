package dev.remotepi

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.File
import java.io.IOException
import java.net.Proxy
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

private const val ALIAS = "remote-pi-phone"

internal fun OkHttpClient.closeAfterForget() {
    dispatcher.executorService.execute {
        dispatcher.cancelAll()
        connectionPool.evictAll()
    }
}

internal class Connection(context: Context) {
    private val record = AtomicFile(File(context.noBackupFilesDir, "pc"))
    private val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private var client: OkHttpClient? = null

    fun paired() = record.baseFile.exists()

    private fun configure(pc: Pc): OkHttpClient {
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(
            Base64.getUrlDecoder().decode(pc.certificate).inputStream()
        ) as X509Certificate
        cert.checkValidity()
        val roots = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setCertificateEntry("pc", cert)
        }
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
            init(roots)
        }.trustManagers.filterIsInstance<X509TrustManager>().single()
        val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(keys, null)
        }
        val tls = SSLContext.getInstance("TLS").apply { init(managers.keyManagers, arrayOf(trust), null) }
        return OkHttpClient.Builder()
            .sslSocketFactory(tls.socketFactory, trust)
            .connectionSpecs(listOf(ConnectionSpec.RESTRICTED_TLS))
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .pingInterval(15, TimeUnit.SECONDS)
            .readTimeout(125, TimeUnit.SECONDS)
            .build()
    }

    suspend fun pair(invitation: String, showCode: (String) -> Unit) = withContext(Dispatchers.IO) {
        check(!paired())
        val (pc, token) = Pc.invitation(invitation)
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_NONE)
            .build()
        val key = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
            initialize(spec)
        }.generateKeyPair()
        val code = MessageDigest.getInstance("SHA-256").digest(key.public.encoded).take(8)
            .joinToString("") { "%02x".format(it) }
        val http = configure(pc)
        client = http
        val request = Request.Builder().url("https://${pc.address}/pair")
            .header("Remote-Pi-Invite", token).post(ByteArray(0).toRequestBody()).build()
        withContext(Dispatchers.Main) { showCode(code) }
        val out = record.startWrite()
        try {
            out.write(pc.encode().toByteArray())
            record.finishWrite(out)
        } catch (failure: Exception) {
            record.failWrite(out)
            throw failure
        }
        check(record.readFully().decodeToString() == pc.encode())
        val status = try {
            http.newCall(request).execute().use { it.code }
        } catch (_: IOException) {
            // The PC can approve before the response is lost. Check the same key on /session.
            return@withContext
        }
        if (status == 403) {
            forget()
            error("PC refused pairing.")
        }
    }

    suspend fun connect(listener: WebSocketListener) = withContext(Dispatchers.IO) {
        val pc = Pc.parse(record.readFully().decodeToString())
        check(keys.containsAlias(ALIAS))
        val http = client ?: configure(pc).also { client = it }
        http.newWebSocket(Request.Builder().url("wss://${pc.address}/session").build(), listener)
    }

    fun forget() {
        client?.closeAfterForget()
        client = null
        record.delete()
        if (keys.containsAlias(ALIAS)) keys.deleteEntry(ALIAS)
    }
}
