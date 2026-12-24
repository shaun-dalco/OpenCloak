package com.hotmail.shaundalco.opencloak

import android.app.Application
import de.blinkt.openvpn.OpenVpnApi
import de.blinkt.openvpn.R
import de.blinkt.openvpn.core.ConfigParser
import de.blinkt.openvpn.core.OpenVPNService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36])
class BundledServersTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    private fun bundledConfigs() = context.assets.list("")!!.filter { it.endsWith(".ovpn") }
        .associateWith { name -> context.assets.open(name).bufferedReader().use { it.readText() } }

    @Test
    fun everyBundledServerFileIsAccepted() {
        val configs = bundledConfigs()
        assertTrue(configs.isNotEmpty())
        configs.forEach { (name, text) ->
            val profile = ConfigParser().apply { parseConfig(text.reader()) }.convertProfile()
            val problem = profile.checkProfile(context)
            assertEquals("$name: ${context.getString(problem)}", R.string.no_error_found, problem)
        }
    }

    @Test
    fun startAndStopReachTheVpnService() {
        OpenVpnApi.startVpn(context, bundledConfigs().values.first(), "Test", "user", "password")
        val start = shadowOf(context).nextStartedService
        assertEquals(OpenVPNService::class.java.name, start.component!!.className)

        OpenVpnApi.stopVpn(context)
        assertEquals(OpenVPNService.DISCONNECT_VPN, shadowOf(context).nextStartedService.action)
    }
}
