package dev.wheelradio

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken

/**
 * Home-screen widget: what plays (a station and its song, a local song, or Bluetooth) with Previous, Play / Pause
 * and Next. The buttons go the same way as the wheel keys, so they follow Bluetooth while it is the source.
 * BYD's own launcher cards can't be changed by another app; this widget is for launchers that host widgets.
 */
class PlayerWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, views(context, current()))
    }

    /** What the widget shows. */
    internal data class Content(val title: String, val subtitle: String, val isPlaying: Boolean, val bluetooth: Boolean)

    /** The radio / local player's state, kept up to date by [RadioService]. */
    internal data class RadioNow(val title: String = "", val song: String = "", val isPlaying: Boolean = false)

    companion object {
        private const val ACTION = "dev.wheelradio.WIDGET_ACTION"
        private const val EXTRA_ACTION = "action"
        private val main = Handler(Looper.getMainLooper())

        @Volatile internal var radio = RadioNow()

        /** Bluetooth while it is the source, else the radio. Blank titles fall back to the app name in [views]. */
        internal fun content(
            radio: RadioNow, btActive: Boolean, btTitle: String, btArtist: String, btPlaying: Boolean,
        ): Content =
            if (btActive) Content(btTitle, btArtist.ifBlank { "Bluetooth" }, btPlaying, bluetooth = true)
            else Content(radio.title, radio.song, radio.isPlaying, bluetooth = false)

        private fun current(): Content {
            val bt = BluetoothBridge
            return content(radio, bt.active, bt.title, bt.artist, bt.isPlaying)
        }

        /** What the widgets show now, so updates that change nothing are skipped. Main thread only. */
        private var shown: Content? = null

        /** Called by the player and by [BluetoothBridge] when anything the widget shows may have changed. */
        fun refresh(context: Context) {
            val ctx = context.applicationContext
            main.post {
                val c = current()
                if (c == shown) return@post
                runCatching {
                    val manager = AppWidgetManager.getInstance(ctx) ?: return@runCatching
                    val ids = manager.getAppWidgetIds(ComponentName(ctx, PlayerWidget::class.java))
                    if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(ctx, c))
                    shown = c
                }
            }
        }

        private fun views(ctx: Context, c: Content): RemoteViews {
            val res = AppSettings.localizedResources(ctx)
            return RemoteViews(ctx.packageName, R.layout.widget_player).apply {
                setTextViewText(R.id.widget_title, c.title.ifBlank { res.getString(R.string.app_name) })
                setTextViewText(R.id.widget_subtitle, c.subtitle.ifBlank { if (c.title.isBlank()) res.getString(R.string.nothing_playing) else "" })
                setImageViewResource(
                    R.id.widget_play,
                    if (c.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                )
                setContentDescription(R.id.widget_play, res.getString(if (c.isPlaying) R.string.pause else R.string.play))
                setContentDescription(R.id.widget_previous, res.getString(R.string.previous))
                setContentDescription(R.id.widget_next, res.getString(R.string.next))
                setOnClickPendingIntent(R.id.widget_previous, actionIntent(ctx, WheelAction.PREVIOUS))
                setOnClickPendingIntent(R.id.widget_play, actionIntent(ctx, WheelAction.PLAY_PAUSE))
                setOnClickPendingIntent(R.id.widget_next, actionIntent(ctx, WheelAction.NEXT))
                setOnClickPendingIntent(
                    R.id.widget_open,
                    PendingIntent.getActivity(
                        ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
            }
        }

        private fun actionIntent(ctx: Context, action: WheelAction): PendingIntent =
            PendingIntent.getBroadcast(
                ctx, action.ordinal + 1,
                Intent(ctx, WidgetActionReceiver::class.java).setAction(ACTION).putExtra(EXTRA_ACTION, action.name),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        internal fun actionOf(intent: Intent): WheelAction? =
            intent.getStringExtra(EXTRA_ACTION)?.let { name -> WheelAction.values().firstOrNull { it.name == name } }
    }
}

/**
 * The widget's buttons. With the player running they act at once, like a wheel key. Otherwise they connect to
 * the player first, which starts it (and, with auto-play on, the last station: Play then doesn't pause it again).
 */
class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = PlayerWidget.actionOf(intent) ?: return
        KeyLog.add("Widget", action.name)
        RadioService.wheel?.let {
            it(action)
            return
        }
        val ctx = context.applicationContext
        val pending = goAsync()
        val future = MediaController.Builder(ctx, SessionToken(ctx, ComponentName(ctx, RadioService::class.java))).buildAsync()
        future.addListener({
            try {
                val controller = future.get()
                val alreadyPlaying = controller.playWhenReady || BluetoothBridge.isPlaying
                if (action != WheelAction.PLAY_PAUSE || !alreadyPlaying) RadioService.wheel?.invoke(action)
            } catch (e: Exception) {
                KeyLog.add("Widget", "couldn't reach the player: ${e.message}")
            } finally {
                pending.finish()
                // Long enough for playback to start and the service to keep itself running.
                Handler(Looper.getMainLooper()).postDelayed({ MediaController.releaseFuture(future) }, 10_000)
            }
        }, ContextCompat.getMainExecutor(ctx))
    }
}
