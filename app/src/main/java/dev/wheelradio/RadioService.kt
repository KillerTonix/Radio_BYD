package dev.wheelradio

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * Plays the current list (a country's stations, favorites, or local files) in a loop inside a MediaSession.
 * Wheel keys reach it three ways (see README): MediaSession media buttons, the focused activity,
 * and BYD's APP_REV_DATA broadcast. Volume is handled by the car itself.
 */
class RadioService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var bydReceiver: BydWheelKeyReceiver
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var network: NetworkMonitor
    private lateinit var recovery: StreamRecovery
    private lateinit var repo: StationRepository
    private var exoPlayer: ExoPlayer? = null

    @OptIn(UnstableApi::class) // setBitmapLoader, CacheBitmapLoader, DataSourceBitmapLoader
    override fun onCreate() {
        super.onCreate()
        repo = StationRepository(this)
        val queue = repo.queue

        val exo = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        exoPlayer = exo
        exo.repeatMode = Player.REPEAT_MODE_ALL
        // Shuffle is only for local / USB songs, never for radio.
        exo.shuffleModeEnabled = repo.shuffle && queue.all { it.local }
        val startIndex = repo.lastIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0))
        // A local / USB song carries on where it was; a station always starts live.
        val resumeAt = repo.resumePosition(queue.getOrNull(startIndex))
        if (resumeAt != null) KeyLog.add("Player", "resuming \"${queue[startIndex].name}\" at ${formatPosition(resumeAt)}")
        exo.setMediaItems(queue.map { it.toMediaItem() }, startIndex, resumeAt ?: C.TIME_UNSET)
        // Retries, skips, the no-audio watchdog and the offline wait (see StreamRecovery). Its status line
        // travels to the UI in the session extras.
        recovery = StreamRecovery(
            exo, handler,
            isOnline = { network.isOnline() },
            resources = { AppSettings.localizedResources(this) },
            firstAudioTimeoutMs = { AppSettings.firstAudioTimeoutMs(this) },
        ) { status ->
            session?.setSessionExtras(Bundle().apply { putString(StreamRecovery.EXTRA_STATUS, status) })
        }
        network = NetworkMonitor(this, handler) { recovery.onNetworkBack() }
        network.start()
        exo.addListener(recovery.listener)

        exo.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                repo.lastIndex = exo.currentMediaItemIndex
                savePosition()
            }
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                repo.shuffle = shuffleModeEnabled
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) BluetoothBridge.active = false // our player is the source again
                savePosition()
                handler.removeCallbacks(positionSaver)
                if (isPlaying) handler.postDelayed(positionSaver, POSITION_SAVE_MS)
            }
        })
        // Resume the last station when the app starts, like a car radio, unless the user turned that off. Without
        // auto-play the player stays idle (no network use); Play, Next and Previous prepare it on demand.
        // When the driver last listened to the phone over Bluetooth, starting the radio would take the car's audio
        // focus and pause the phone (seen in the car), so Bluetooth stays the source instead.
        if (BluetoothBridge.wasActive(this)) {
            KeyLog.add("Player", "Bluetooth was the last source: not starting the radio")
            BluetoothBridge.start(this)
        } else if (AppSettings.autoplay(this)) {
            exo.prepare()
            exo.playWhenReady = true
        }

        // Play on an idle player and Next / Previous (from the UI, the session or the wheel) come through here.
        val player = StationSwitchingPlayer(exo, onUserRetry = recovery::onUserRetry)
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, player)
            // Media3's default loader, plus the Android 10 SystemUI artwork guard.
            .setBitmapLoader(
                CacheBitmapLoader(
                    SystemUiSafeBitmapLoader(DataSourceBitmapLoader(this), SystemUiSafeBitmapLoader.systemUiArtworkSize(this))
                )
            )
            .setSessionActivity(openApp)
            .setCallback(object : MediaSession.Callback {
                // Items sent from the UI arrive without their URI; restore it from requestMetadata.
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(
                    mediaItems.map { item ->
                        val uri = item.requestMetadata.mediaUri ?: item.localConfiguration?.uri
                        if (uri == null) item else item.buildUpon().setUri(uri).build()
                    }.toMutableList()
                )

                /**
                 * Media keys routed to the session (app in the background, or keys the activity doesn't consume).
                 * Media3 only calls this for ACTION_DOWN; returning true stops its default handling.
                 */
                @OptIn(UnstableApi::class)
                override fun onMediaButtonEvent(
                    mediaSession: MediaSession,
                    controllerInfo: MediaSession.ControllerInfo,
                    intent: Intent,
                ): Boolean {
                    @Suppress("DEPRECATION")
                    val event = intent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return false
                    val name = KeyEvent.keyCodeToString(event.keyCode)
                    if (event.repeatCount > 0) {
                        // A held wheel key auto-repeats every ~50 ms; one press must move one station, as in the activity.
                        if (event.repeatCount == 1) KeyLog.add("Session", "$name held, repeats ignored")
                        return true
                    }
                    KeyLog.add("Session", name)
                    // While Bluetooth is the source, the wheel controls the phone, never the radio.
                    val btAction = when (event.keyCode) {
                        KeyEvent.KEYCODE_MEDIA_NEXT -> WheelAction.NEXT
                        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> WheelAction.PREVIOUS
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> WheelAction.PLAY_PAUSE
                        else -> null
                    }
                    if (btAction != null && BluetoothBridge.handle(btAction)) return true
                    return when (event.keyCode) {
                        // Media3 maps a PLAY_PAUSE / HEADSETHOOK double-tap to "next". On a steering wheel a quick
                        // double press, a bouncing switch or one press delivered twice must never change the station.
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> {
                            Util.handlePlayPauseButtonAction(player)
                            true
                        }
                        else -> false // next / previous / play / pause: Media3's default, through StationSwitchingPlayer
                    }
                }
            })
            .build()

        val wheelAction: (WheelAction) -> Unit = { if (!BluetoothBridge.handle(it)) player.perform(it) }
        bydReceiver = BydWheelKeyReceiver(wheelAction)
        bydReceiver.register(this)
        wheel = wheelAction

        // The home-screen widget shows the station / song and whether it plays.
        exo.addListener(object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                if (events.containsAny(
                        Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_MEDIA_METADATA_CHANGED,
                        Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    )
                ) updateWidget(p)
            }
        })
        updateWidget(exo)
    }

    /** The car may cut the power at any moment, so a playing local song's position is saved every few seconds. */
    private val positionSaver = object : Runnable {
        override fun run() {
            savePosition()
            if (exoPlayer?.isPlaying == true) handler.postDelayed(this, POSITION_SAVE_MS)
        }
    }

    private fun savePosition() {
        val p = exoPlayer ?: return
        val station = p.currentMediaItem?.let { Station.fromMediaItem(it) }
        repo.savePosition(station, if (station?.local == true) p.currentPosition else 0)
    }

    private fun updateWidget(p: Player) {
        val station = p.currentMediaItem?.let { Station.fromMediaItem(it) }
        val title = station?.name.orEmpty()
        val song = p.mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() && it != title }
            ?: station?.subtitle?.takeIf { station.local }.orEmpty()
        // Play shows as Pause from the press on, while the station is still connecting.
        PlayerWidget.radio = PlayerWidget.RadioNow(title, song, p.playWhenReady && p.playbackState != Player.STATE_IDLE)
        PlayerWidget.refresh(this)
    }

    companion object {
        private const val POSITION_SAVE_MS = 5_000L

        /** "1:23" or "1:02:03", for the key log. */
        internal fun formatPosition(ms: Long): String {
            val total = ms / 1000
            val h = total / 3600
            val m = total % 3600 / 60
            val sec = total % 60
            return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
        }

        /** The wheel-key route (Bluetooth first, else the player), for the widget's buttons. Null while stopped. */
        @Volatile var wheel: ((WheelAction) -> Unit)? = null
            private set
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    // Keep playing when the app is swiped away; the car's media source owns the lifecycle.
    override fun onTaskRemoved(rootIntent: Intent?) = Unit

    override fun onDestroy() {
        savePosition()
        exoPlayer = null
        wheel = null
        PlayerWidget.radio = PlayerWidget.RadioNow()
        PlayerWidget.refresh(this)
        handler.removeCallbacksAndMessages(null)
        recovery.release()
        network.stop()
        bydReceiver.unregister(this)
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}
