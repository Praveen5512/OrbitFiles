package com.orbitfiles.app.server

import android.os.Build
import android.provider.Settings
import com.orbitfiles.app.data.server.TvNetworkType
import com.orbitfiles.app.data.server.TvWifiHelper
import com.orbitfiles.app.data.server.TvWifiStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvWifiHelperTest {

    @Test
    fun cleanSsidStripsQuotesAndFiltersPlaceholders() {
        assertEquals("Home_5G", TvWifiHelper.cleanSsid("\"Home_5G\""))
        assertEquals("StudioWiFi", TvWifiHelper.cleanSsid("  StudioWiFi  "))
        assertEquals("Cafe \"Guest\"", TvWifiHelper.cleanSsid("\"Cafe \"Guest\"\""))
        assertNull(TvWifiHelper.cleanSsid(null))
        assertNull(TvWifiHelper.cleanSsid(""))
        assertNull(TvWifiHelper.cleanSsid("   "))
        assertNull(TvWifiHelper.cleanSsid("\"\""))
        assertNull(TvWifiHelper.cleanSsid("\"<unknown ssid>\""))
        assertNull(TvWifiHelper.cleanSsid("<unknown ssid>"))
        assertNull(TvWifiHelper.cleanSsid("0x"))
    }

    @Test
    fun frequencyToBandLabelMapsStandardWifiBands() {
        assertEquals("2.4 GHz", TvWifiHelper.frequencyToBandLabel(2412))
        assertEquals("2.4 GHz", TvWifiHelper.frequencyToBandLabel(2462))
        assertEquals("5 GHz", TvWifiHelper.frequencyToBandLabel(5180))
        assertEquals("5 GHz", TvWifiHelper.frequencyToBandLabel(5745))
        assertEquals("6 GHz", TvWifiHelper.frequencyToBandLabel(6115))
        assertNull(TvWifiHelper.frequencyToBandLabel(-1))
        assertNull(TvWifiHelper.frequencyToBandLabel(0))
        assertNull(TvWifiHelper.frequencyToBandLabel(900))
    }

    @Test
    fun rssiToSignalBarsMapsValidRangeAndRejectsInvalidValues() {
        assertEquals(4, TvWifiHelper.rssiToSignalBars(-45))
        assertEquals(4, TvWifiHelper.rssiToSignalBars(-55))
        assertEquals(3, TvWifiHelper.rssiToSignalBars(-60))
        assertEquals(3, TvWifiHelper.rssiToSignalBars(-67))
        assertEquals(2, TvWifiHelper.rssiToSignalBars(-70))
        assertEquals(2, TvWifiHelper.rssiToSignalBars(-78))
        assertEquals(1, TvWifiHelper.rssiToSignalBars(-82))
        assertEquals(1, TvWifiHelper.rssiToSignalBars(-88))
        assertEquals(0, TvWifiHelper.rssiToSignalBars(-95))
        assertNull(TvWifiHelper.rssiToSignalBars(-127))
        assertNull(TvWifiHelper.rssiToSignalBars(0))
    }

    @Test
    fun formatHelpersProduceCleanTvNetworkLabels() {
        val wifiNamed = TvWifiStatus(
            type = TvNetworkType.WIFI,
            ssid = "LivingRoom5G",
            ipAddress = "192.168.1.45",
            bandLabel = "5 GHz",
            signalBars = 4
        )
        assertTrue(wifiNamed.isConnected)
        assertTrue(wifiNamed.isWifi)
        assertEquals("Wi-Fi • LivingRoom5G", TvWifiHelper.formatTvNetworkTitle(wifiNamed))
        assertEquals("192.168.1.45 • 5 GHz", TvWifiHelper.formatTvNetworkSubtitle(wifiNamed))
        assertEquals("Wi-Fi • LivingRoom5G (192.168.1.45)", TvWifiHelper.formatTvNetworkSummary(wifiNamed))

        val wifiUnnamed = TvWifiStatus(
            type = TvNetworkType.WIFI,
            ssid = null,
            ipAddress = "192.168.1.45"
        )
        assertEquals("Wi-Fi Connected", TvWifiHelper.formatTvNetworkTitle(wifiUnnamed))
        assertEquals("192.168.1.45", TvWifiHelper.formatTvNetworkSubtitle(wifiUnnamed))
        assertEquals("Wi-Fi Connected (192.168.1.45)", TvWifiHelper.formatTvNetworkSummary(wifiUnnamed))

        val ethernet = TvWifiStatus(
            type = TvNetworkType.ETHERNET,
            ipAddress = "10.0.0.12"
        )
        assertTrue(ethernet.isConnected)
        assertFalse(ethernet.isWifi)
        assertEquals("Ethernet Connected", TvWifiHelper.formatTvNetworkTitle(ethernet))
        assertEquals("10.0.0.12", TvWifiHelper.formatTvNetworkSubtitle(ethernet))
        assertEquals("Ethernet Connected (10.0.0.12)", TvWifiHelper.formatTvNetworkSummary(ethernet))

        val disconnected = TvWifiStatus()
        assertFalse(disconnected.isConnected)
        assertFalse(disconnected.isWifi)
        assertEquals("No Wi-Fi Connected", TvWifiHelper.formatTvNetworkTitle(disconnected))
        assertEquals(
            "Open Android TV Wi-Fi settings to connect to a network or hotspot",
            TvWifiHelper.formatTvNetworkSubtitle(disconnected)
        )
        assertEquals("No Wi-Fi Connected", TvWifiHelper.formatTvNetworkSummary(disconnected))
    }

    @Test
    fun wifiSettingsIntentActionsIncludePanelFallbacksOnApi29Plus() {
        val api28 = TvWifiHelper.wifiSettingsIntentActions(Build.VERSION_CODES.P)
        assertEquals(
            listOf(
                Settings.ACTION_WIFI_SETTINGS,
                Settings.ACTION_WIRELESS_SETTINGS,
                Settings.ACTION_SETTINGS
            ),
            api28
        )

        val api34 = TvWifiHelper.wifiSettingsIntentActions(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        assertEquals(
            listOf(
                Settings.ACTION_WIFI_SETTINGS,
                Settings.Panel.ACTION_WIFI,
                Settings.Panel.ACTION_INTERNET_CONNECTIVITY,
                Settings.ACTION_WIRELESS_SETTINGS,
                Settings.ACTION_SETTINGS
            ),
            api34
        )
    }
}
