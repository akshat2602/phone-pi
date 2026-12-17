package dev.remotepi

import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ConnectionTest {
    @Test fun onlyNoContentStartsAccessVerificationWithoutAnError() {
        for (code in listOf(null, 200, 302, 500)) {
            val pending = pairingResult(code, true)
            assertTrue(!pending.paired && pending.verifyAccess && pending.error != null)
            assertTrue(pending.disconnected().verifyAccess)
        }
        val rejected = pairingResult(403, false)
        assertTrue(!rejected.paired && !rejected.verifyAccess && rejected.error != null)
        val accepted = pairingResult(204, true)
        assertTrue(!accepted.paired && accepted.verifyAccess && accepted.error == null)
    }

    @Test fun forgetClosesTheOldClientOffTheCallerThread() {
        val caller = Thread.currentThread()
        val canceled = CountDownLatch(1)
        var cleanup: Thread? = null
        lateinit var client: OkHttpClient
        client = OkHttpClient.Builder()
            .eventListener(object : EventListener() {
                override fun canceled(call: Call) {
                    cleanup = Thread.currentThread()
                    canceled.countDown()
                }
            })
            .addInterceptor {
                client.closeAfterForget()
                assertTrue(canceled.await(5, TimeUnit.SECONDS))
                assertNotSame(caller, cleanup)
                throw IOException("Test call canceled")
            }.build()
        val call = client.newCall(Request.Builder().url("https://example.invalid/").build())
        assertThrows(IOException::class.java) { call.execute() }
        assertTrue(call.isCanceled())
    }
}
