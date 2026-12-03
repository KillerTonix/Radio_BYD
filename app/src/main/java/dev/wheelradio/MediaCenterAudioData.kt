package dev.wheelradio

import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Parcel

/**
 * Listens to BYD Media Center's `com.byd.music.data.AudioDataService` for a short while and logs what it sends.
 *
 * The car test of 0.5.4 showed that the service binds without a permission, that its interface
 * `IAudioDataService` has `registerAudioDataListener(IAudioDataListener)` and `unregisterAudioDataListener(…)`,
 * and that the listener gets `onAudioDataChanged(byte[])`. Its name doesn't say whether the bytes are song data
 * (title, cover) or audio samples for a visualiser, so this registers a listener during Bluetooth diagnostics
 * and logs the size and the first bytes of the first few calls. It only logs; nothing acts on the data.
 */
object MediaCenterAudioData {
    const val SERVICE = "com.byd.mediacenter.api.IAudioDataService"
    const val LISTENER = "com.byd.mediacenter.api.IAudioDataListener"

    /** How long diagnostics stay registered. */
    const val LISTEN_MS = 30_000L

    /** Calls logged in full; later ones are only counted. */
    const val LOGGED_CALLS = 6

    /**
     * The transaction code AIDL gave [method] in [interfaceName]'s `Stub`, read from Media Center's own classes.
     * AIDL numbers methods in declaration order, which reflection doesn't give, so there is no safe guess.
     */
    fun transactionCode(loader: ClassLoader, interfaceName: String, method: String): Int? = runCatching {
        val field = loader.loadClass("$interfaceName\$Stub").getDeclaredField("TRANSACTION_$method")
        field.isAccessible = true
        field.getInt(null)
    }.getOrNull()

    /** A listener binder that answers [code] the way an AIDL `IAudioDataListener.Stub` would. */
    class Listener(private val code: Int, private val onData: (ByteArray?) -> Unit) : Binder() {
        init { attachInterface(null, LISTENER) }

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != this.code) return super.onTransact(code, data, reply, flags)
            data.enforceInterface(LISTENER)
            onData(data.createByteArray())
            reply?.writeNoException()
            return true
        }
    }

    /** Calls register / unregister ([code]) on the service with [listener]. Throws what the service throws. */
    fun call(service: IBinder, code: Int, listener: IBinder) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(SERVICE)
            data.writeStrongBinder(listener)
            service.transact(code, data, reply, 0)
            reply.readException()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    /** One log line for a call: size, the first bytes in hex, and the readable text in them, if any. */
    fun describe(bytes: ByteArray?): String {
        if (bytes == null) return "null"
        val head = bytes.take(32).joinToString(" ") { "%02x".format(it.toInt() and 0xff) }
        val text = String(bytes, Charsets.UTF_8).filter { it.isLetterOrDigit() || it in " .,:;-_()'\"/" }.trim().take(80)
        return "${bytes.size} bytes: $head${if (bytes.size > 32) " …" else ""}" +
            if (text.length >= 4) " | text: \"$text\"" else ""
    }

    /**
     * Registers a listener on [service], logs what arrives for [LISTEN_MS], then unregisters and calls [done]
     * (on [main]). Returns false, after logging why, when the codes can't be read or registering fails.
     */
    fun listen(service: IBinder, loader: ClassLoader, main: Handler, done: () -> Unit): Boolean {
        val register = transactionCode(loader, SERVICE, "registerAudioDataListener")
        val unregister = transactionCode(loader, SERVICE, "unregisterAudioDataListener")
        val onChanged = transactionCode(loader, LISTENER, "onAudioDataChanged")
        if (register == null || unregister == null || onChanged == null) {
            KeyLog.add("Diag", "  audio data: transaction codes not found (register $register, unregister $unregister, callback $onChanged)")
            return false
        }
        var calls = 0
        var bytes = 0L
        val listener = Listener(onChanged) { data ->
            // Binder thread: KeyLog and the counters belong to the main thread.
            main.post {
                calls++
                bytes += data?.size ?: 0
                if (calls <= LOGGED_CALLS) KeyLog.add("Diag", "  audio data #$calls: ${describe(data)}")
            }
        }
        val registered = runCatching { call(service, register, listener) }
            .onFailure { KeyLog.add("Diag", "  audio data: register failed: $it") }
            .isSuccess
        if (!registered) return false
        KeyLog.add("Diag", "  audio data: listening for ${LISTEN_MS / 1000} s (codes $register/$unregister/$onChanged)")
        main.postDelayed({
            runCatching { call(service, unregister, listener) }
                .onFailure { KeyLog.add("Diag", "  audio data: unregister failed: $it") }
            KeyLog.add("Diag", "  audio data: $calls calls, $bytes bytes in ${LISTEN_MS / 1000} s")
            done()
        }, LISTEN_MS)
        return true
    }
}
