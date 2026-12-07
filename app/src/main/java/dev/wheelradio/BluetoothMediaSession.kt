package dev.wheelradio

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.view.KeyEvent

/**
 * While Bluetooth is the source, a second media session of Wheel Radio carries the phone's song, cover and play
 * state, so the car's home-screen media strip follows Bluetooth instead of the paused radio. Car test 0.5.6: with
 * the phone playing over Bluetooth, the strip showed the radio's last song ("…кинофильма «Цирк»") with ▶.
 *
 * Its buttons, and media keys that Android hands to it, go where the wheel keys go ([BluetoothBridge.handle]).
 * When the radio or a local song plays again, Bluetooth stops being the source and this session is released, so
 * the strip shows the player's own session again.
 */
object BluetoothMediaSession {
    private var session: MediaSessionCompat? = null
    private var shown: Shown? = null

    /** What the session last published; [Bitmap] compares by identity, so a new cover counts as a change. */
    internal data class Shown(val title: String, val artist: String, val playing: Boolean, val art: Bitmap?, val durationMs: Long)

    /** Bluetooth is the source and there is a Bluetooth player to show. */
    internal fun wanted(active: Boolean, status: BluetoothBridge.Status) = active && status == BluetoothBridge.Status.CONNECTED

    /** Called on the main thread whenever Bluetooth's song, cover, play state or source changes. */
    fun update(context: Context) {
        val bt = BluetoothBridge
        if (!wanted(bt.active, bt.status)) {
            release()
            return
        }
        val ctx = context.applicationContext
        val s = session ?: create(ctx)
        val now = Shown(bt.title, bt.artist, bt.isPlaying, bt.art, bt.durationMs)
        if (now == shown && s.isActive) return
        shown = now
        s.setMetadata(
            MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, now.title)
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, now.title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, now.artist)
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, now.artist)
                .apply {
                    if (now.durationMs > 0) putLong(MediaMetadataCompat.METADATA_KEY_DURATION, now.durationMs)
                    // Same Android 10 SystemUI guard as the player's own artwork (see SystemUiSafeBitmapLoader).
                    now.art?.let {
                        putBitmap(
                            MediaMetadataCompat.METADATA_KEY_ALBUM_ART,
                            SystemUiSafeBitmapLoader.safeForSystemUi(it, SystemUiSafeBitmapLoader.systemUiArtworkSize(ctx)),
                        )
                    }
                }
                .build()
        )
        s.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(ACTIONS)
                .setState(
                    if (now.playing) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED,
                    bt.positionMs(), if (now.playing) 1f else 0f,
                )
                .build()
        )
        if (!s.isActive) {
            s.isActive = true
            KeyLog.add("BT", "home-screen media: showing Bluetooth")
        }
    }

    private fun create(ctx: Context): MediaSessionCompat =
        MediaSessionCompat(ctx, "WheelRadioBluetooth").also { s ->
            s.setSessionActivity(
                PendingIntent.getActivity(
                    ctx, 1, Intent(ctx, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            )
            s.setCallback(callback)
            session = s
        }

    private fun release() {
        val s = session ?: return
        session = null
        shown = null
        s.isActive = false
        s.release()
        KeyLog.add("BT", "home-screen media: back to the player")
    }

    private val callback = object : MediaSessionCompat.Callback() {
        override fun onPlay() = run("play") { BluetoothBridge.play() }
        override fun onPause() = run("pause") { BluetoothBridge.pause() }
        override fun onSkipToNext() = run("next") { BluetoothBridge.handle(WheelAction.NEXT) }
        override fun onSkipToPrevious() = run("previous") { BluetoothBridge.handle(WheelAction.PREVIOUS) }

        /**
         * Media keys, handled like RadioService's session: one press is one action (auto-repeats of a held key
         * are dropped), and a double PLAY_PAUSE never becomes "next" as the platform's default would make it.
         */
        override fun onMediaButtonEvent(mediaButtonEvent: Intent): Boolean {
            @Suppress("DEPRECATION")
            val event = mediaButtonEvent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return false
            val action = keyAction(event.keyCode) ?: return false
            if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return true
            KeyLog.add("BT session", KeyEvent.keyCodeToString(event.keyCode))
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY -> BluetoothBridge.play()
                KeyEvent.KEYCODE_MEDIA_PAUSE -> BluetoothBridge.pause()
                else -> BluetoothBridge.handle(action)
            }
            return true
        }

        private fun run(name: String, block: () -> Unit) {
            KeyLog.add("BT session", name)
            block()
        }
    }

    /** The wheel action for a media key; PLAY and PAUSE map to PLAY_PAUSE but are handled on their own. */
    internal fun keyAction(keyCode: Int): WheelAction? = when (keyCode) {
        KeyEvent.KEYCODE_MEDIA_NEXT -> WheelAction.NEXT
        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> WheelAction.PREVIOUS
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK,
        KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> WheelAction.PLAY_PAUSE
        else -> null
    }

    private const val ACTIONS = PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or
        PlaybackStateCompat.ACTION_PLAY_PAUSE or PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
        PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
}
