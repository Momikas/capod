package eu.darken.capod.main.ui.widget

import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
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

/**
 * The moving parts are [RemoteViews] layouts filled with pictures from [PodsTileArt]. Glance only
 * adds the background and, on top, invisible tap areas.
 */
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
    val side = min(size.width, size.height)

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(Color(state.bgColor)))
            .cornerRadius(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (state) {
            is PodsTileRenderState.Message -> Box(
                modifier = openApp.fillMaxSize().padding(12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = state.text,
                    style = TextStyle(
                        color = ColorProvider(Color(state.fgColor)),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    ),
                )
            }

            is PodsTileRenderState.Away -> Box(
                modifier = openApp.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(PodsTileArt(context, size).dimmedPods(state.podsIcon)),
                    contentDescription = state.label,
                    modifier = GlanceModifier.size(side),
                )
            }

            is PodsTileRenderState.Case -> {
                Box(modifier = GlanceModifier.size(side)) {
                    AndroidRemoteViews(remoteViews = caseViews(context, state, PodsTileArt(context, size)))
                }
                Box(modifier = openApp.fillMaxSize()) {}
            }

            is PodsTileRenderState.Live -> {
                val art = PodsTileArt(context, size)
                val swipePages = PodsTileSwipePages.create(context, state, art, appWidgetId)
                Box(modifier = GlanceModifier.width(size.width).height(size.height)) {
                    AndroidRemoteViews(remoteViews = swipePages ?: pageViews(context, state, pager, art))
                }
                when {
                    // Anything on top would keep the swipes from reaching the pages.
                    swipePages != null -> Unit
                    state.noise == null -> Box(modifier = openApp.fillMaxSize()) {}
                    else -> PageTapAreas(pager.page, state.noise, art.noiseButtonDp, appWidgetId)
                }
            }
        }
    }
}

@Composable
private fun PageTapAreas(
    page: PodsTilePage,
    noise: PodsTileRenderState.Noise,
    buttonDp: Float,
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
    Box(modifier = turnPage.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (page == PodsTilePage.NOISE && noise.next != null) {
            Column {
                Box(
                    modifier = GlanceModifier
                        .size(buttonDp.dp)
                        .cornerRadius((buttonDp / 2).dp)
                        .clickable(
                            actionRunCallback<AncModeActionCallback>(
                                actionParametersOf(
                                    AncModeActionCallback.ANC_MODE_KEY to noise.next.name,
                                    AncModeActionCallback.WIDGET_ID_KEY to appWidgetId,
                                )
                            )
                        ),
                ) {}
                Spacer(modifier = GlanceModifier.height(PodsTileArt.NOISE_LABEL_SPACE.dp))
            }
        }
    }
}

private fun pageViews(
    context: Context,
    state: PodsTileRenderState.Live,
    pager: PodsTilePager.View,
    art: PodsTileArt,
): RemoteViews {
    val noise = state.noise
    val onNoise = noise != null && pager.page == PodsTilePage.NOISE
    val turning = noise != null && pager.turn != 0
    val layoutRes = when {
        !turning -> R.layout.pods_tile_pages_still
        onNoise -> R.layout.pods_tile_pages_forward
        else -> R.layout.pods_tile_pages_back
    }
    fun picture(noisePage: Boolean) =
        if (noisePage && noise != null) art.noisePage(noise, state.fgColor) else art.batteryPage(state)

    return RemoteViews(context.packageName, layoutRes).apply {
        setImageViewBitmap(R.id.pods_tile_page_current, picture(onNoise))
        setContentDescription(
            R.id.pods_tile_page_current,
            if (onNoise) noise?.label else "${state.label}: ${state.batteries.joinToString()}",
        )
        if (turning) setImageViewBitmap(R.id.pods_tile_page_leaving, picture(!onNoise))

        setViewVisibility(R.id.pods_tile_dots, if (noise == null) View.GONE else View.VISIBLE)
        setImageViewBitmap(R.id.pods_tile_dots_track, art.dotsTrack(state.fgColor))
        setImageViewBitmap(R.id.pods_tile_dots_active, art.dotsActive(onNoise, state.fgColor))
    }
}

private fun caseViews(context: Context, state: PodsTileRenderState.Case, art: PodsTileArt): RemoteViews =
    RemoteViews(context.packageName, state.animation.layoutRes).apply {
        val loose = state.looseBud
        // The case makes room on the side where the loose pod stands.
        val side = when {
            loose == null -> 0
            loose.onRight -> 1
            else -> -1
        }
        val casePosition = PodsTileArt.CASE_CENTERED - side * PodsTileArt.CASE_BESIDE
        setImageViewBitmap(R.id.pods_tile_case_number, art.caseNumber(state.battery, casePosition, state.fgColor))
        setContentDescription(R.id.pods_tile_case_number, "${state.label}: ${state.battery}")
        if (loose != null) {
            val budPosition = PodsTileArt.CASE_CENTERED + side * PodsTileArt.BUD_BESIDE
            setImageViewBitmap(R.id.pods_tile_bud_number, art.caseNumber(loose.battery, budPosition, state.fgColor))
        }
    }
