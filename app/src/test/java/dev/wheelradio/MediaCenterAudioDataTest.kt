package dev.wheelradio

import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/**
 * The Media Center audio-data listener against a stand-in service: the transaction codes come from a fake
 * `Stub` class, as they would from Media Center's own classes in the car.
 */
@RunWith(AndroidJUnit4::class)
class MediaCenterAudioDataTest {
    /** Stand-ins for Media Center's generated AIDL stubs, with codes that aren't the AIDL defaults. */
    class FakeService { class Stub { companion object {
        const val TRANSACTION_registerAudioDataListener = 7
        const val TRANSACTION_unregisterAudioDataListener = 8
    } } }
    class FakeListener { class Stub { companion object { const val TRANSACTION_onAudioDataChanged = 5 } } }

    /** Serves the fake stubs under Media Center's class names. */
    private val loader = object : ClassLoader(javaClass.classLoader) {
        override fun loadClass(name: String): Class<*> = when (name) {
            MediaCenterAudioData.SERVICE + "\$Stub" -> FakeService.Stub::class.java
            MediaCenterAudioData.LISTENER + "\$Stub" -> FakeListener.Stub::class.java
            else -> super.loadClass(name)
        }
    }

    /** Media Center's side: records registrations, and sends data to the registered listener. */
    private class StandInService : Binder() {
        val calls = ArrayList<Int>()
        var listener: IBinder? = null

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            data.enforceInterface(MediaCenterAudioData.SERVICE)
            calls += code
            val l = data.readStrongBinder()
            listener = if (code == FakeService.Stub.TRANSACTION_registerAudioDataListener) l else null
            reply?.writeNoException()
            return true
        }

        fun send(bytes: ByteArray) {
            val data = Parcel.obtain()
            try {
                data.writeInterfaceToken(MediaCenterAudioData.LISTENER)
                data.writeByteArray(bytes)
                listener!!.transact(FakeListener.Stub.TRANSACTION_onAudioDataChanged, data, null, IBinder.FLAG_ONEWAY)
            } finally {
                data.recycle()
            }
        }
    }

    private val marker = "test start ${System.nanoTime()}"

    /** KeyLog lines written by this test (the log is shared and newest first). */
    private fun log(): List<String> = KeyLog.entries.value.takeWhile { marker !in it }

    @Before fun markLog() { KeyLog.add("Test", marker) }

    @Test fun codes_come_from_the_stub_classes() {
        assertThat(MediaCenterAudioData.transactionCode(loader, MediaCenterAudioData.SERVICE, "registerAudioDataListener")).isEqualTo(7)
        assertThat(MediaCenterAudioData.transactionCode(loader, MediaCenterAudioData.LISTENER, "onAudioDataChanged")).isEqualTo(5)
        assertThat(MediaCenterAudioData.transactionCode(loader, MediaCenterAudioData.SERVICE, "noSuchMethod")).isNull()
    }

    @Test fun describe_shows_size_hex_and_readable_text() {
        assertThat(MediaCenterAudioData.describe(null)).isEqualTo("null")
        assertThat(MediaCenterAudioData.describe(byteArrayOf(1, 2, -1))).isEqualTo("3 bytes: 01 02 ff")
        val song = "Maneater".toByteArray()
        assertThat(MediaCenterAudioData.describe(song)).endsWith("| text: \"Maneater\"")
        assertThat(MediaCenterAudioData.describe(ByteArray(40))).contains(" …")
    }

    @Test fun listens_logs_the_first_calls_then_unregisters() {
        val service = StandInService()
        var done = false
        val main = Handler(Looper.getMainLooper())
        assertThat(MediaCenterAudioData.listen(service, loader, main) { done = true }).isTrue()
        assertThat(service.calls).containsExactly(7)

        repeat(MediaCenterAudioData.LOGGED_CALLS + 2) { service.send("Song $it".toByteArray()) }
        shadowOf(Looper.getMainLooper()).idle()
        val log = log()
        assertThat(log.count { "audio data #" in it }).isEqualTo(MediaCenterAudioData.LOGGED_CALLS)
        assertThat(log.any { "audio data #1: 6 bytes" in it && "text: \"Song 0\"" in it }).isTrue()

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(MediaCenterAudioData.LISTEN_MS + 1))
        assertThat(service.calls).containsExactly(7, 8).inOrder()
        assertThat(service.listener).isNull()
        assertThat(done).isTrue()
        assertThat(log().first()).contains("audio data: ${MediaCenterAudioData.LOGGED_CALLS + 2} calls")
    }

    @Test fun missing_codes_are_logged_and_nothing_registers() {
        val service = StandInService()
        val plain = object : ClassLoader(javaClass.classLoader) {}
        assertThat(MediaCenterAudioData.listen(service, plain, Handler(Looper.getMainLooper())) { }).isFalse()
        assertThat(service.calls).isEmpty()
        assertThat(log().first()).contains("transaction codes not found")
    }
}
