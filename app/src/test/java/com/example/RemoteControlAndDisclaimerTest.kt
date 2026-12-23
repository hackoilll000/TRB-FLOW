package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.domain.remote.RemoteControlManager
import com.example.domain.remote.RemoteGateMode
import com.example.domain.remote.RemotePolicy
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RemoteControlAndDisclaimerTest {

    private lateinit var context: Context
    private lateinit var server: HttpServer
    private lateinit var baseUrl: String

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun `isSafeHttpsUrl strictly permits only https hosts`() {
        assertTrue(RemoteControlManager.isSafeHttpsUrl("https://example.com/policy.json"))
        assertFalse(RemoteControlManager.isSafeHttpsUrl("http://example.com/policy.json"))
        assertFalse(RemoteControlManager.isSafeHttpsUrl("javascript:alert(1)"))
        assertFalse(RemoteControlManager.isSafeHttpsUrl("file:///sdcard/app.apk"))
        assertFalse(RemoteControlManager.isSafeHttpsUrl(""))
    }

    @Test
    fun `parsePolicy extracts all flags and strips unsafe urls`() {
        val json = """
            {
              "facilityEnabled": false,
              "minSupportedVersionCode": 5,
              "latestVersionCode": 7,
              "updateUrl": "https://example.com/freefall-v7.apk",
              "disabledMessage": "Facility paused until update.",
              "paywallEnabled": true,
              "paywallUrl": "http://insecure.example.com/pay"
            }
        """.trimIndent()

        val policy = RemoteControlManager.parsePolicy(json, 1234L)
        assertFalse(policy.facilityEnabled)
        assertEquals(5, policy.minSupportedVersionCode)
        assertEquals(7, policy.latestVersionCode)
        assertEquals("https://example.com/freefall-v7.apk", policy.updateUrl)
        assertEquals("Facility paused until update.", policy.disabledMessage)
        assertTrue(policy.paywallEnabled)
        assertEquals("", policy.paywallUrl)
    }

    @Test
    fun `evaluate enforces priority order facility_off then force_update then paywall then banner`() {
        val offEval = RemoteControlManager.evaluate(
            RemotePolicy(facilityEnabled = false, minSupportedVersionCode = 9, paywallEnabled = true, updateUrl = "https://example.com/u.apk"),
            installedVersionCode = 1,
        )
        assertEquals(RemoteGateMode.FACILITY_OFF, offEval.mode)
        assertEquals("Download Update", offEval.actionLabel)

        val updateEval = RemoteControlManager.evaluate(
            RemotePolicy(facilityEnabled = true, minSupportedVersionCode = 3, paywallEnabled = true, updateUrl = "https://example.com/u.apk"),
            installedVersionCode = 2,
        )
        assertEquals(RemoteGateMode.FORCE_UPDATE, updateEval.mode)

        val payEval = RemoteControlManager.evaluate(
            RemotePolicy(facilityEnabled = true, minSupportedVersionCode = 1, paywallEnabled = true, paywallUrl = "https://example.com/pay"),
            installedVersionCode = 2,
        )
        assertEquals(RemoteGateMode.PAYWALL, payEval.mode)

        val bannerEval = RemoteControlManager.evaluate(
            RemotePolicy(facilityEnabled = true, minSupportedVersionCode = 1, latestVersionCode = 4, updateUrl = "https://example.com/u.apk"),
            installedVersionCode = 2,
        )
        assertEquals(RemoteGateMode.NONE, bannerEval.mode)
        assertNotNull(bannerEval.optionalBanner)

        val cleanEval = RemoteControlManager.evaluate(
            RemotePolicy(facilityEnabled = true, minSupportedVersionCode = 1, latestVersionCode = 2),
            installedVersionCode = 2,
        )
        assertEquals(RemoteGateMode.NONE, cleanEval.mode)
        assertNull(cleanEval.optionalBanner)
    }

    @Test
    fun `remote manager rejects non-https endpoint overrides and defaults open offline`() = runBlocking {
        val manager = RemoteControlManager(
            context = context,
            httpClient = OkHttpClient(),
            installedVersionCodeProvider = { 1 },
            endpointUrlProvider = { "" },
        )
        assertFalse(manager.setEndpointOverride("$baseUrl/insecure.json"))
        val res = manager.refreshPolicy()
        assertTrue(res.isSuccess)
        assertEquals(RemoteGateMode.NONE, manager.state.value.evaluation.mode)
    }
}
