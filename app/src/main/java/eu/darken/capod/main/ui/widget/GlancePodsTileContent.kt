package eu.darken.capod.main.ui.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import eu.darken.capod.R
import eu.darken.capod.main.ui.MainActivity

/** Two pages, pods with battery and noise control, with page dots that stay in place. */
@Composable
internal fun GlancePodsTileContent(
    state: PodsTileRenderState,
    size: DpSize,
    context: Context,
    appWidgetId: Int,
    pager: PodsTilePager.View = PodsTilePager.View(),
) {
    val openApp = GlanceModifier.clickable(
        actionStartActivity(
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        )
    )

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(tileColor(state.bgColor))
            .cornerRadius(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (state) {
            is PodsTileRenderState.Message -> Box(
                modifier = openApp.fillMaxSize().padding(12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = state.text, style = tileText(state.fgColor))
            }

            is PodsTileRenderState.Away -> Box(
                modifier = openApp.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                val side = min(size.width, size.height) * 0.8f
                Image(
                    provider = ImageProvider(dimmedPods(context, state.podsIcon, side)),
                    contentDescription = state.label,
                    modifier = GlanceModifier.size(side),
                )
            }

            is PodsTileRenderState.Case -> CasePage(state, size, context, openApp)

            is PodsTileRenderState.Live -> if (state.noise == null) {
                BatteryPage(state, size, context, openApp)
            } else {
                Pages(state, state.noise, size, context, appWidgetId, pager)
            }
        }
    }
}

@Composable
private fun Pages(
    state: PodsTileRenderState.Live,
    noise: PodsTileRenderState.Noise,
    size: DpSize,
    context: Context,
    appWidgetId: Int,
    pager: PodsTilePager.View,
) {
    val turning = pager.turn != 0
    val forward = pager.page == PodsTilePage.NOISE

    // The page that leaves is drawn first, so taps always reach the current one.
    if (turning) {
        val leaving = if (forward) PodsTilePage.BATTERY else PodsTilePage.NOISE
        val layoutRes = if (forward) R.layout.pods_tile_page_leave_up else R.layout.pods_tile_page_leave_down
        AndroidRemoteViews(RemoteViews(context.packageName, layoutRes), R.id.pods_tile_container) {
            Page(leaving, state, noise, size, context, appWidgetId)
        }
    }

    val enterRes = when {
        !turning -> R.layout.pods_tile_page_still
        forward -> R.layout.pods_tile_page_enter_from_below
        else -> R.layout.pods_tile_page_enter_from_above
    }
    AndroidRemoteViews(RemoteViews(context.packageName, enterRes), R.id.pods_tile_container) {
        Page(pager.page, state, noise, size, context, appWidgetId)
    }

    PageDots(forward, turning, state.fgColor, context)
}

@Composable
private fun Page(
    page: PodsTilePage,
    state: PodsTileRenderState.Live,
    noise: PodsTileRenderState.Noise,
    size: DpSize,
    context: Context,
    appWidgetId: Int,
) {
    val target = if (page == PodsTilePage.BATTERY) PodsTilePage.NOISE else PodsTilePage.BATTERY
    val turnPage = GlanceModifier.clickable(
        actionRunCallback<PodsTilePageCallback>(
            actionParametersOf(
                PodsTilePageCallback.PAGE_KEY to target.name,
                PodsTilePageCallback.WIDGET_ID_KEY to appWidgetId,
            )
        )
    )
    when (page) {
        PodsTilePage.BATTERY -> BatteryPage(state, size, context, turnPage)
        PodsTilePage.NOISE -> NoisePage(noise, state.fgColor, size, appWidgetId, turnPage)
    }
}

@Composable
private fun CasePage(
    state: PodsTileRenderState.Case,
    size: DpSize,
    context: Context,
    openApp: GlanceModifier,
) {
    val density = context.resources.displayMetrics.density
    val pitch = 2.dp
    val columns = DotMatrixText.columns(state.battery).coerceAtLeast(1)
    val artwork = RemoteViews(context.packageName, state.animation.layoutRes)

    Column(
        modifier = openApp.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = GlanceModifier.size(min(size.width, size.height) * 0.68f)) {
            AndroidRemoteViews(remoteViews = artwork)
        }
        Image(
            provider = ImageProvider(DotMatrixText.render(state.battery, pitch.value * density, state.fgColor)),
            contentDescription = "${state.label}: ${state.battery}",
            modifier = GlanceModifier.width(pitch * (columns + 1)).height(pitch * 8),
        )
    }
}

@Composable
private fun BatteryPage(
    state: PodsTileRenderState.Live,
    size: DpSize,
    context: Context,
    onTap: GlanceModifier,
) {
    val density = context.resources.displayMetrics.density
    val text = state.batteries.joinToString("  ")
    // Shrinks on narrow tiles, where "100%  100%  100%" would otherwise be cut off.
    val columns = DotMatrixText.columns(text).coerceAtLeast(1)
    val pitch = min((size.width - 28.dp) / (columns + 1), 1.6.dp).coerceAtLeast(0.6.dp)

    Box(modifier = onTap.width(size.width).height(size.height)) {
        Column(
            modifier = GlanceModifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                provider = ImageProvider(state.podsIcon),
                contentDescription = state.label,
                modifier = GlanceModifier.size(min(size.width, size.height) * 0.56f),
            )
            Spacer(modifier = GlanceModifier.height(min(size.height * 0.05f, 10.dp)))
            Image(
                provider = ImageProvider(DotMatrixText.render(text, pitch.value * density, state.fgColor)),
                contentDescription = state.batteries.joinToString(),
                modifier = GlanceModifier.width(pitch * (columns + 1)).height(pitch * 8),
            )
        }
    }
}

@Composable
private fun NoisePage(
    noise: PodsTileRenderState.Noise,
    fgColor: Int,
    size: DpSize,
    appWidgetId: Int,
    onTap: GlanceModifier,
) {
    val circle = min(min(size.width, size.height) * 0.37f, 72.dp)
    val tint = if (noise.next == null) ColorUtils.setAlphaComponent(fgColor, 110) else fgColor
    val click = noise.next?.let { next ->
        GlanceModifier.clickable(
            actionRunCallback<AncModeActionCallback>(
                actionParametersOf(
                    AncModeActionCallback.ANC_MODE_KEY to next.name,
                    AncModeActionCallback.WIDGET_ID_KEY to appWidgetId,
                )
            )
        )
    } ?: GlanceModifier

    Box(modifier = onTap.width(size.width).height(size.height)) {
        Column(
            modifier = GlanceModifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = click
                    .size(circle)
                    .background(tileColor(ColorUtils.setAlphaComponent(fgColor, 24)))
                    .cornerRadius(circle / 2),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(noise.icon),
                    contentDescription = noise.label,
                    modifier = GlanceModifier.size(circle * 0.5f),
                    colorFilter = ColorFilter.tint(tileColor(tint)),
                )
            }
            Spacer(modifier = GlanceModifier.height(8.dp))
            Text(text = noise.label, style = tileText(fgColor), maxLines = 1)
        }
    }
}

/** Sits on top of the pages and doesn't move with them, only the bright dot travels. */
@Composable
private fun PageDots(onSecondPage: Boolean, turning: Boolean, color: Int, context: Context) {
    Box(
        modifier = GlanceModifier.fillMaxSize().padding(end = 8.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Box(modifier = GlanceModifier.width(4.dp).height(13.dp)) {
            Column {
                Dot(ColorUtils.setAlphaComponent(color, 90))
                Spacer(modifier = GlanceModifier.height(5.dp))
                Dot(ColorUtils.setAlphaComponent(color, 90))
            }
            val layoutRes = when {
                !turning -> R.layout.pods_tile_page_still
                onSecondPage -> R.layout.pods_tile_dot_down
                else -> R.layout.pods_tile_dot_up
            }
            AndroidRemoteViews(RemoteViews(context.packageName, layoutRes), R.id.pods_tile_container) {
                Column(modifier = GlanceModifier.width(4.dp).height(13.dp)) {
                    if (onSecondPage) Spacer(modifier = GlanceModifier.height(9.dp))
                    Dot(color)
                }
            }
        }
    }
}

@Composable
private fun Dot(color: Int) {
    Spacer(modifier = GlanceModifier.size(4.dp).background(tileColor(color)).cornerRadius(2.dp))
}

private fun dimmedPods(context: Context, iconRes: Int, side: Dp): Bitmap {
    val px = (side.value * context.resources.displayMetrics.density).toInt().coerceIn(1, 512)
    val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    ContextCompat.getDrawable(context, iconRes)?.mutate()?.apply {
        alpha = 115
        setBounds(0, 0, px, px)
        draw(Canvas(bitmap))
    }
    return bitmap
}

private fun tileText(color: Int) = TextStyle(
    color = tileColor(color),
    fontSize = 13.sp,
    textAlign = TextAlign.Center,
)

private fun tileColor(argb: Int): ColorProvider = ColorProvider(Color(argb))
