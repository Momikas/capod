package eu.darken.capod.main.ui.widget

import android.content.Context
import androidx.annotation.Keep
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import eu.darken.capod.common.debug.logging.Logging.Priority.VERBOSE
import eu.darken.capod.common.debug.logging.log
import eu.darken.capod.common.debug.logging.logTag
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

internal enum class PodsTilePage { BATTERY, NOISE }

/** Which page each widget shows. Widgets can't report scrolling, so pages are switched by tapping. */
internal class PodsTilePager {

    /** [turn] is 0 at rest. While a page turn is playing it is that turn's number. */
    data class View(val page: PodsTilePage = PodsTilePage.BATTERY, val turn: Int = 0)

    private var turns = 0
    private val _views = MutableStateFlow<Map<Int, View>>(emptyMap())
    val views: StateFlow<Map<Int, View>> = _views

    /** Returns the number to pass to [settle], or `null` if [page] is already showing. */
    @Synchronized
    fun turnTo(appWidgetId: Int, page: PodsTilePage): Int? {
        val current = _views.value[appWidgetId] ?: View()
        if (current.page == page) return null
        turns++
        _views.update { it + (appWidgetId to View(page, turns)) }
        return turns
    }

    /** Ends the animation, so that later battery updates don't play it again. */
    @Synchronized
    fun settle(appWidgetId: Int, turn: Int) {
        val current = _views.value[appWidgetId] ?: return
        if (current.turn == turn) _views.update { it + (appWidgetId to current.copy(turn = 0)) }
    }

    companion object {
        val SHARED = PodsTilePager()
    }
}

@Keep
class PodsTilePageCallback : ActionCallback {

    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val widgetId = parameters[WIDGET_ID_KEY] ?: return
        val page = PodsTilePage.entries.firstOrNull { it.name == parameters[PAGE_KEY] } ?: return
        log(TAG, VERBOSE) { "onAction(page=$page, widgetId=$widgetId)" }

        val turn = PodsTilePager.SHARED.turnTo(widgetId, page) ?: return
        PodsTileGlanceWidget().update(context, glanceId)
        delay(SETTLE_MILLIS)
        PodsTilePager.SHARED.settle(widgetId, turn)
        PodsTileGlanceWidget().update(context, glanceId)
    }

    companion object {
        val PAGE_KEY = ActionParameters.Key<String>("pods_tile_page")
        val WIDGET_ID_KEY = ActionParameters.Key<Int>("pods_tile_widget_id")

        // Longer than the animation, to leave time for the launcher to receive the update.
        private const val SETTLE_MILLIS = 1500L
        private val TAG = logTag("Widget", "PodsTile", "Page")
    }
}
