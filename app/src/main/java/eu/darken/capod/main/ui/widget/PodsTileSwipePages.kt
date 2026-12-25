package eu.darken.capod.main.ui.widget

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.GlanceAppWidgetManager
import eu.darken.capod.R
import eu.darken.capod.common.debug.logging.Logging.Priority.ERROR
import eu.darken.capod.common.debug.logging.asLog
import eu.darken.capod.common.debug.logging.log
import eu.darken.capod.common.debug.logging.logTag
import eu.darken.capod.main.ui.MainActivity
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The two pages as something you can swipe, on Android 16 and newer. */
internal object PodsTileSwipePages {

    private val TAG = logTag("Widget", "PodsTile", "Swipe")

    // The launcher starts over with every update, so a mode change has to return to its own page.
    private const val STAY_ON_NOISE_MILLIS = 20_000L
    private val noiseTaps = ConcurrentHashMap<Int, Long>()

    fun rememberNoiseTap(appWidgetId: Int) {
        noiseTaps[appWidgetId] = SystemClock.elapsedRealtime()
    }

    /** `null` if this device can't show it, the tile then uses pages that turn when tapped. */
    fun create(
        context: Context,
        state: PodsTileRenderState.Live,
        art: PodsTileArt,
        appWidgetId: Int,
    ): RemoteViews? {
        val noise = state.noise ?: return null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return null
        return try {
            build(context, state, noise, art, appWidgetId)
        } catch (e: Exception) {
            log(TAG, ERROR) { "Swipe pages failed: ${e.asLog()}" }
            null
        }
    }

    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    private fun build(
        context: Context,
        state: PodsTileRenderState.Live,
        noise: PodsTileRenderState.Noise,
        art: PodsTileArt,
        appWidgetId: Int,
    ): RemoteViews {
        val density = context.resources.displayMetrics.density
        val lastTap = noiseTaps[appWidgetId]
        val document = PodsTileSwipeDocument.encode(
            PodsTileSwipeDocument.Input(
                width = (art.widthDp * density).toInt(),
                height = (art.heightDp * density).toInt(),
                density = density,
                batteryPage = art.batteryPage(state).toPicture(),
                noisePage = art.noisePage(noise, state.fgColor).toPicture(),
                dotsTrack = art.dotsTrack(state.fgColor).toPicture(),
                dot = art.dotSingle(state.fgColor).toPicture(),
                buttonSide = art.noiseButtonDp * density,
                buttonLift = PodsTileArt.NOISE_LABEL_SPACE * density,
                startOnNoise = lastTap != null &&
                    SystemClock.elapsedRealtime() - lastTap < STAY_ON_NOISE_MILLIS,
                batteryPageClickable = true,
                buttonClickable = noise.next != null,
            )
        )
        val pages = RemoteViews(RemoteViews.DrawInstructions.Builder(listOf(document)).build())
        pages.setOnClickPendingIntent(PodsTileSwipeDocument.ACTION_BATTERY_PAGE, openApp(context))
        if (noise.next != null) {
            pages.setOnClickPendingIntent(
                PodsTileSwipeDocument.ACTION_NOISE_BUTTON,
                PodsTileModeReceiver.intent(context, appWidgetId, noise.next.name),
            )
        }
        return RemoteViews(context.packageName, R.layout.pods_tile_swipe).apply {
            removeAllViews(R.id.pods_tile_swipe_pages)
            addView(R.id.pods_tile_swipe_pages, pages)
            setContentDescription(
                R.id.pods_tile_swipe_pages,
                "${state.label}: ${state.batteries.joinToString()}, ${noise.label}",
            )
        }
    }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun Bitmap.toPicture(): PodsTileSwipeDocument.Picture {
        val png = ByteArrayOutputStream()
        compress(Bitmap.CompressFormat.PNG, 100, png)
        return PodsTileSwipeDocument.Picture(width, height, png.toByteArray())
    }
}

/** Switches the noise control mode straight from the launcher, without waiting for a Glance session. */
class PodsTileModeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val mode = intent.getStringExtra(EXTRA_MODE) ?: return
        val widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, -1).takeIf { it != -1 } ?: return
        PodsTileSwipePages.rememberNoiseTap(widgetId)

        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                AncModeActionCallback().onAction(
                    context,
                    GlanceAppWidgetManager(context).getGlanceIdBy(widgetId),
                    actionParametersOf(
                        AncModeActionCallback.ANC_MODE_KEY to mode,
                        AncModeActionCallback.WIDGET_ID_KEY to widgetId,
                    ),
                )
            } catch (e: Exception) {
                log(TAG, ERROR) { "Switching to $mode failed: ${e.asLog()}" }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private val TAG = logTag("Widget", "PodsTile", "Mode")
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_WIDGET_ID = "widget_id"

        fun intent(context: Context, appWidgetId: Int, mode: String): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, PodsTileModeReceiver::class.java).apply {
                // Makes the intents of different widgets distinct, extras alone don't.
                data = Uri.parse("podstile://mode/$appWidgetId")
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                putExtra(EXTRA_MODE, mode)
                putExtra(EXTRA_WIDGET_ID, appWidgetId)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
