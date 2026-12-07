package dev.wheelradio

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

/** The home-screen widget: what it shows, and which wheel action each button sends. */
@RunWith(AndroidJUnit4::class)
class PlayerWidgetTest {
    private val radio = PlayerWidget.RadioNow("SomaFM Groove Salad", "Song by Artist", isPlaying = true)

    @Test fun shows_the_radio_while_bluetooth_is_not_the_source() {
        val c = PlayerWidget.content(radio, btActive = false, btTitle = "Wicked Game", btArtist = "Chris Isaak", btPlaying = true)
        assertThat(c).isEqualTo(PlayerWidget.Content("SomaFM Groove Salad", "Song by Artist", isPlaying = true, bluetooth = false))
    }

    @Test fun shows_the_phone_while_bluetooth_is_the_source() {
        val c = PlayerWidget.content(radio, btActive = true, btTitle = "Wicked Game", btArtist = "Chris Isaak", btPlaying = false)
        assertThat(c).isEqualTo(PlayerWidget.Content("Wicked Game", "Chris Isaak", isPlaying = false, bluetooth = true))
        assertThat(PlayerWidget.content(radio, true, "", "", false).subtitle).isEqualTo("Bluetooth")
    }

    @Test fun button_intents_carry_their_action() {
        WheelAction.values().forEach { a ->
            assertThat(PlayerWidget.actionOf(Intent().putExtra("action", a.name))).isEqualTo(a)
        }
        assertThat(PlayerWidget.actionOf(Intent().putExtra("action", "EJECT"))).isNull()
        assertThat(PlayerWidget.actionOf(Intent())).isNull()
    }
}
