package eu.darken.capod.main.ui.widget

import androidx.annotation.LayoutRes
import eu.darken.capod.R
import eu.darken.capod.monitor.core.PodDevice
import eu.darken.capod.pods.core.apple.PodModel
import eu.darken.capod.pods.core.apple.aap.protocol.AapSetting.EarDetection.PodPlacement
import eu.darken.capod.pods.core.apple.ble.devices.DualApplePods
import eu.darken.capod.pods.core.apple.ble.devices.DualApplePods.LidState
import java.util.concurrent.ConcurrentHashMap

/** What the charging case looks like, while the tile shows it instead of the pages. */
internal enum class PodsTileCase {
    LEFT_OUT,
    RIGHT_OUT,
    BOTH_IN,
    CLOSED,
    ;

    companion object {
        fun from(
            lid: LidState?,
            bothInCase: Boolean,
            leftCharging: Boolean,
            rightCharging: Boolean,
            leftInEar: Boolean = false,
            rightInEar: Boolean = false,
            podsOutside: Int = 0,
        ): PodsTileCase? {
            val allInside = bothInCase && podsOutside == 0 && !leftInEar && !rightInEar
            return when {
                podsOutside == 2 || (leftInEar && rightInEar) -> null
                // With one pod in use and the case shut, the pages are more useful.
                lid == LidState.CLOSED -> if (allInside) CLOSED else null
                lid != LidState.OPEN -> null
                leftInEar -> LEFT_OUT
                rightInEar -> RIGHT_OUT
                // A pod only charges inside the case.
                allInside || leftCharging == rightCharging -> BOTH_IN
                leftCharging -> RIGHT_OUT
                else -> LEFT_OUT
            }
        }
    }
}

internal enum class PodsTileCaseAnimation(@LayoutRes val layoutRes: Int) {
    LID_OPENS(R.layout.pods_tile_case_open_both),
    LID_OPENS_LEFT_OUT(R.layout.pods_tile_case_open_left_out),
    LID_OPENS_RIGHT_OUT(R.layout.pods_tile_case_open_right_out),
    LEFT_LIFTS_OUT(R.layout.pods_tile_case_lift_left),
    RIGHT_LIFTS_OUT(R.layout.pods_tile_case_lift_right),
    LEFT_DROPS_IN(R.layout.pods_tile_case_drop_left),
    RIGHT_DROPS_IN(R.layout.pods_tile_case_drop_right),
    LID_CLOSES(R.layout.pods_tile_case_close),
    ;

    companion object {
        fun between(previous: PodsTileCase?, current: PodsTileCase): PodsTileCaseAnimation = when (current) {
            PodsTileCase.CLOSED -> LID_CLOSES
            PodsTileCase.LEFT_OUT -> if (previous == PodsTileCase.BOTH_IN) LEFT_LIFTS_OUT else LID_OPENS_LEFT_OUT
            PodsTileCase.RIGHT_OUT -> if (previous == PodsTileCase.BOTH_IN) RIGHT_LIFTS_OUT else LID_OPENS_RIGHT_OUT
            PodsTileCase.BOTH_IN -> when (previous) {
                PodsTileCase.LEFT_OUT -> LEFT_DROPS_IN
                PodsTileCase.RIGHT_OUT -> RIGHT_DROPS_IN
                else -> LID_OPENS
            }
        }
    }
}

/**
 * Remembers what each widget showed last, to pick the animation that leads to the new state. The
 * same state keeps its animation, because a different layout would start playing again.
 */
internal class PodsTileCaseTracker {

    private data class Shown(val case: PodsTileCase, val animation: PodsTileCaseAnimation)

    private val shown = ConcurrentHashMap<Int, Shown>()

    fun update(appWidgetId: Int, case: PodsTileCase?): PodsTileCaseAnimation? {
        if (case == null) {
            shown.remove(appWidgetId)
            return null
        }
        return shown.compute(appWidgetId) { _, last ->
            if (last?.case == case) last else Shown(case, PodsTileCaseAnimation.between(last?.case, case))
        }!!.animation
    }
}

private val MODELS_WITH_ARTWORK = setOf(
    PodModel.AIRPODS_GEN4,
    PodModel.AIRPODS_GEN4_ANC,
    PodModel.AIRPODS_GEN5,
    PodModel.AIRPODS_GEN5_WIRELESS,
)

/** AirPods 4 and 5 share the same body. */
internal val PodDevice.hasPodsTileArtwork: Boolean
    get() = model in MODELS_WITH_ARTWORK

/**
 * Pods that say over the direct connection that they are out of the case. Advertisements can be up
 * to 20s old, so after taking the pods out they may still claim to be inside.
 */
private val PodDevice.podsOutsideCase: Int
    get() = aap?.aapEarDetection
        ?.let { listOf(it.primaryPod, it.secondaryPod) }
        ?.count { it == PodPlacement.IN_EAR || it == PodPlacement.NOT_IN_EAR }
        ?: 0

internal val PodDevice.podsTileCase: PodsTileCase?
    get() = if (hasPodsTileArtwork) {
        PodsTileCase.from(
            lid = caseLidState,
            bothInCase = (ble as? DualApplePods)?.areBothPodsInCase == true,
            leftCharging = isLeftPodCharging == true,
            rightCharging = isRightPodCharging == true,
            leftInEar = isLeftInEar == true,
            rightInEar = isRightInEar == true,
            podsOutside = podsOutsideCase,
        )
    } else {
        null
    }

internal enum class PodsTilePod {
    LEFT,
    RIGHT,
    ;

    companion object {
        /** The pod that is out while the other one is in the case, `null` if it isn't exactly one. */
        fun inUse(leftInEar: Boolean, rightInEar: Boolean, leftCharging: Boolean, rightCharging: Boolean): PodsTilePod? {
            // A pod only charges inside the case, but the reading can lag behind the ear detection.
            val leftInCase = leftCharging && !leftInEar
            val rightInCase = rightCharging && !rightInEar
            return when {
                leftInCase == rightInCase -> null
                leftInCase -> RIGHT
                else -> LEFT
            }
        }
    }
}

internal val PodDevice.podInUse: PodsTilePod?
    get() = if (hasPodsTileArtwork) {
        PodsTilePod.inUse(
            leftInEar = isLeftInEar == true,
            rightInEar = isRightInEar == true,
            leftCharging = isLeftPodCharging == true,
            rightCharging = isRightPodCharging == true,
        )
    } else {
        null
    }
