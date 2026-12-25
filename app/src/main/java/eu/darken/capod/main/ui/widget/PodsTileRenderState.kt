package eu.darken.capod.main.ui.widget

import android.content.Context
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import eu.darken.capod.R
import eu.darken.capod.monitor.core.PodDevice
import eu.darken.capod.monitor.core.visibleAncModes
import eu.darken.capod.pods.core.apple.aap.protocol.AapSetting
import eu.darken.capod.pods.core.apple.ble.isKnownBattery
import kotlin.math.roundToInt

internal sealed class PodsTileRenderState {
    @get:ColorInt abstract val bgColor: Int
    @get:ColorInt abstract val fgColor: Int

    /** Out of range: large, dimmed pods and nothing else. */
    data class Away(
        override val bgColor: Int,
        override val fgColor: Int,
        @DrawableRes val podsIcon: Int,
        val label: String,
    ) : PodsTileRenderState()

    data class Live(
        override val bgColor: Int,
        override val fgColor: Int,
        @DrawableRes val podsIcon: Int,
        val label: String,
        /** Left and right, or a single entry for headphones and when only one pod is in use. */
        val batteries: List<String>,
        val isSinglePod: Boolean,
        /** `null` if the device has no noise control, which also removes the second page. */
        val noise: Noise?,
    ) : PodsTileRenderState()

    /** Pods are in the case and it was just opened or closed. */
    data class Case(
        override val bgColor: Int,
        override val fgColor: Int,
        val label: String,
        val animation: PodsTileCaseAnimation,
        val battery: String,
        /** The pod that is out of the case, shown next to it. */
        val looseBud: LooseBud?,
    ) : PodsTileRenderState()

    data class Message(
        override val bgColor: Int,
        override val fgColor: Int,
        val text: String,
    ) : PodsTileRenderState()

    data class LooseBud(val onRight: Boolean, val battery: String)

    data class Noise(
        @DrawableRes val icon: Int,
        val label: String,
        /** Mode a tap switches to, `null` while switching isn't possible. */
        val next: AapSetting.AncMode.Value?,
    )
}

internal object PodsTileStateMapper {

    @ColorInt private val DEFAULT_BG = 0xFF1A1A1A.toInt()
    @ColorInt private val DEFAULT_FG = 0xFFF5F5F5.toInt()

    fun message(context: Context, theme: WidgetTheme, @StringRes textRes: Int) = PodsTileRenderState.Message(
        bgColor = bgColor(theme),
        fgColor = fgColor(theme),
        text = context.getString(textRes),
    )

    fun map(
        context: Context,
        device: PodDevice?,
        theme: WidgetTheme,
        isPro: Boolean,
        hasConfiguredProfile: Boolean,
        profileLabel: String?,
        caseAnimation: PodsTileCaseAnimation?,
    ): PodsTileRenderState = when {
        !isPro -> message(context, theme, R.string.upgrade_capod_label)
        !hasConfiguredProfile -> message(context, theme, R.string.overview_nomaindevice_label)
        device == null -> message(context, theme, R.string.widget_no_data_label)
        !device.isLive -> PodsTileRenderState.Away(
            bgColor = bgColor(theme),
            fgColor = fgColor(theme),
            podsIcon = podsIcon(device),
            label = profileLabel ?: device.getLabel(context),
        )
        caseAnimation != null -> PodsTileRenderState.Case(
            bgColor = bgColor(theme),
            fgColor = fgColor(theme),
            label = profileLabel ?: device.getLabel(context),
            animation = caseAnimation,
            battery = formatPercent(device.batteryCase),
            looseBud = when (device.podsTileCase) {
                PodsTileCase.LEFT_OUT ->
                    PodsTileRenderState.LooseBud(onRight = false, battery = formatPercent(device.batteryLeft))
                PodsTileCase.RIGHT_OUT ->
                    PodsTileRenderState.LooseBud(onRight = true, battery = formatPercent(device.batteryRight))
                else -> null
            },
        )
        else -> PodsTileRenderState.Live(
            bgColor = bgColor(theme),
            fgColor = fgColor(theme),
            podsIcon = when (device.podInUse) {
                PodsTilePod.LEFT -> R.drawable.pods_tile_bud_left
                PodsTilePod.RIGHT -> R.drawable.pods_tile_bud_right
                null -> podsIcon(device)
            },
            label = profileLabel ?: device.getLabel(context),
            // Without the case: it only reports while it's open, anything else is an old value.
            batteries = when {
                !device.hasDualPods -> listOf(device.batteryHeadset)
                device.podInUse == PodsTilePod.LEFT -> listOf(device.batteryLeft)
                device.podInUse == PodsTilePod.RIGHT -> listOf(device.batteryRight)
                else -> listOf(device.batteryLeft, device.batteryRight)
            }.map(::formatPercent),
            isSinglePod = device.podInUse != null,
            // Nothing to control until the pods are connected.
            noise = if (device.hasAncControl && device.isAapConnected) noise(context, device) else null,
        )
    }

    @DrawableRes
    private fun podsIcon(device: PodDevice): Int =
        if (device.hasPodsTileArtwork) R.drawable.pods_tile_buds else device.iconRes

    private fun noise(context: Context, device: PodDevice): PodsTileRenderState.Noise {
        val current = device.pendingAncMode ?: device.ancMode?.current
        if (!device.isAapReady || current == null) {
            return PodsTileRenderState.Noise(
                icon = R.drawable.ic_pods_tile_off,
                label = context.getString(R.string.anc_widget_aap_connecting_label),
                next = null,
            )
        }
        return PodsTileRenderState.Noise(
            icon = current.tileIcon(),
            label = context.getString(current.tileLabel()),
            next = nextMode(current, device.visibleAncModes),
        )
    }

    fun nextMode(
        current: AapSetting.AncMode.Value,
        available: List<AapSetting.AncMode.Value>,
    ): AapSetting.AncMode.Value? {
        if (available.isEmpty()) return null
        // indexOf is -1 if the current mode is hidden, which correctly starts at the first one.
        return available[(available.indexOf(current) + 1) % available.size].takeIf { it != current }
    }

    fun formatPercent(percent: Float): String =
        if (isKnownBattery(percent)) "${(percent * 100).roundToInt()}%" else "--"

    @ColorInt
    private fun bgColor(theme: WidgetTheme): Int =
        WidgetTheme.applyAlpha(theme.backgroundColor ?: DEFAULT_BG, theme.backgroundAlpha)

    @ColorInt
    private fun fgColor(theme: WidgetTheme): Int = theme.foregroundColor ?: DEFAULT_FG

    @DrawableRes
    private fun AapSetting.AncMode.Value.tileIcon(): Int = when (this) {
        AapSetting.AncMode.Value.OFF -> R.drawable.ic_pods_tile_off
        AapSetting.AncMode.Value.ON -> R.drawable.ic_pods_tile_on
        AapSetting.AncMode.Value.TRANSPARENCY -> R.drawable.ic_pods_tile_transparency
        AapSetting.AncMode.Value.ADAPTIVE -> R.drawable.ic_pods_tile_adaptive
    }

    @StringRes
    private fun AapSetting.AncMode.Value.tileLabel(): Int = when (this) {
        AapSetting.AncMode.Value.OFF -> R.string.anc_mode_off
        AapSetting.AncMode.Value.ON -> R.string.pods_tile_noise_cancellation_label
        AapSetting.AncMode.Value.TRANSPARENCY -> R.string.anc_mode_transparency
        AapSetting.AncMode.Value.ADAPTIVE -> R.string.anc_mode_adaptive
    }
}
