package dev.wheelradio

import com.google.common.truth.Truth.assertThat
import dev.wheelradio.KeyLog.Filter
import org.junit.Test

/** The log screen's filters, on lines as the car test 0.5.6 log had them. */
class KeyLogTest {
    private val activity = "20:50:34.964  [Activity] KEYCODE_MEDIA_NEXT DOWN scan=270 src=0x101"
    private val btWheel = "20:50:34.965  [BT] wheel NEXT -> Bluetooth"
    private val song = "20:50:35.258  [BT] song \"School - Remastered 2025\" from com.android.bluetooth, cover: none, looking online"
    private val cover = "20:50:35.883  [BT] cover for \"School - Remastered 2025\" found online (iTunes)"
    private val noCover = "20:51:44.093  [BT] no cover online for \"Babe I'm Gonna Leave You - 1990 Remaster\" by Led Zeppelin"
    private val diag = "20:51:18.073  [Diag] chosen: com.android.bluetooth (Bluetooth (AVRCP))"
    private val player = "20:50:01.879  [Player] Bluetooth was the last source: not starting the radio"
    private val switch = "20:52:00.100  [Player] seekToNext"
    private val session = "20:52:00.090  [BT session] next"
    private val all = listOf(activity, btWheel, song, cover, noCover, diag, player, switch, session)

    private fun shown(filter: Filter, covers: Boolean = false) = all.filter { KeyLog.shows(it, filter, covers) }

    @Test fun covers_are_hidden_unless_asked_for() {
        assertThat(shown(Filter.ALL)).containsExactly(activity, btWheel, song, diag, player, switch, session).inOrder()
        assertThat(shown(Filter.ALL, covers = true)).isEqualTo(all)
    }

    @Test fun keys_shows_each_press_and_what_it_did() {
        assertThat(shown(Filter.KEYS)).containsExactly(activity, btWheel, switch, session).inOrder()
    }

    @Test fun bluetooth_shows_bluetooth_and_diagnostics() {
        assertThat(shown(Filter.BLUETOOTH)).containsExactly(btWheel, song, diag, session).inOrder()
        assertThat(shown(Filter.BLUETOOTH, covers = true)).containsExactly(btWheel, song, cover, noCover, diag, session).inOrder()
    }

    @Test fun tags_are_read_from_the_line() {
        assertThat(KeyLog.tagOf(session)).isEqualTo("BT session")
        assertThat(KeyLog.tagOf(activity)).isEqualTo("Activity")
        assertThat(KeyLog.tagOf("no tag here")).isNull()
    }

    @Test fun positions_read_like_a_player() {
        assertThat(RadioService.formatPosition(83_000)).isEqualTo("1:23")
        assertThat(RadioService.formatPosition(3_723_000)).isEqualTo("1:02:03")
    }
}
