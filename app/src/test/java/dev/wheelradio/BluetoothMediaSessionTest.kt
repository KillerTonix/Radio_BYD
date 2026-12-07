package dev.wheelradio

import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The second media session that shows Bluetooth on the car's home-screen strip. Car test 0.5.6: the strip showed
 * the paused radio with ▶ while the phone played over Bluetooth.
 */
@RunWith(AndroidJUnit4::class) // BluetoothBridge holds a main-looper Handler
class BluetoothMediaSessionTest {
    @Test fun exists_only_while_bluetooth_is_the_source_and_connected() {
        val s = BluetoothMediaSession
        assertThat(s.wanted(active = true, status = BluetoothBridge.Status.CONNECTED)).isTrue()
        assertThat(s.wanted(active = false, status = BluetoothBridge.Status.CONNECTED)).isFalse() // the radio plays
        BluetoothBridge.Status.values().filter { it != BluetoothBridge.Status.CONNECTED }.forEach {
            assertThat(s.wanted(active = true, status = it)).isFalse()
        }
    }

    @Test fun media_keys_map_like_the_wheel() {
        val s = BluetoothMediaSession
        assertThat(s.keyAction(KeyEvent.KEYCODE_MEDIA_NEXT)).isEqualTo(WheelAction.NEXT)
        assertThat(s.keyAction(KeyEvent.KEYCODE_MEDIA_PREVIOUS)).isEqualTo(WheelAction.PREVIOUS)
        listOf(
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
        ).forEach { assertThat(s.keyAction(it)).isEqualTo(WheelAction.PLAY_PAUSE) }
        assertThat(s.keyAction(KeyEvent.KEYCODE_VOLUME_UP)).isNull() // the car handles volume
    }
}
