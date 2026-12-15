package dev.wheelradio

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opening the Bluetooth tab. Car test 0.5.7: a station was picked, and the tab opened while the phone still read
 * "playing" (the pause sent to it hadn't landed). The tab only marked Bluetooth as the source, the station went on
 * starting and took the source back ("home-screen media: back to the player"), and the tab had to be opened again.
 */
@RunWith(AndroidJUnit4::class) // BluetoothBridge holds a main-looper Handler
class BluetoothTabTest {
    @After fun reset() {
        BluetoothBridge.isPlaying = false
        BluetoothBridge.active = false
    }

    @Test fun opening_the_tab_while_the_phone_still_reads_playing_stops_the_radio() {
        BluetoothBridge.active = false // a station was just picked
        BluetoothBridge.isPlaying = true // the phone hasn't paused yet
        var radioPaused = false

        BluetoothBridge.onTabOpened { radioPaused = true }

        assertThat(radioPaused).isTrue()
        assertThat(BluetoothBridge.active).isTrue()
    }
}
