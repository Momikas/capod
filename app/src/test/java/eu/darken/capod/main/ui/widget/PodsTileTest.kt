package eu.darken.capod.main.ui.widget

import eu.darken.capod.pods.core.apple.aap.protocol.AapSetting.AncMode.Value.ADAPTIVE
import eu.darken.capod.pods.core.apple.aap.protocol.AapSetting.AncMode.Value.OFF
import eu.darken.capod.pods.core.apple.aap.protocol.AapSetting.AncMode.Value.ON
import eu.darken.capod.pods.core.apple.aap.protocol.AapSetting.AncMode.Value.TRANSPARENCY
import eu.darken.capod.pods.core.apple.ble.devices.DualApplePods.LidState
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import testhelpers.BaseTest

class PodsTileTest : BaseTest() {

    @Test fun `tapping walks through the modes and wraps around`() {
        val modes = listOf(OFF, ON, TRANSPARENCY, ADAPTIVE)
        PodsTileStateMapper.nextMode(OFF, modes) shouldBe ON
        PodsTileStateMapper.nextMode(ADAPTIVE, modes) shouldBe OFF
    }

    @Test fun `a hidden current mode continues with the first available one`() {
        PodsTileStateMapper.nextMode(OFF, listOf(ON, TRANSPARENCY)) shouldBe ON
    }

    @Test fun `no other mode means nothing to switch to`() {
        PodsTileStateMapper.nextMode(ON, emptyList()) shouldBe null
        PodsTileStateMapper.nextMode(ON, listOf(ON)) shouldBe null
    }

    private fun case(
        lid: LidState?,
        both: Boolean = false,
        left: Boolean = false,
        right: Boolean = false,
        leftEar: Boolean = false,
        rightEar: Boolean = false,
        outside: Int = 0,
    ) = PodsTileCase.from(lid, both, left, right, leftEar, rightEar, outside)

    @Test fun `open case shows which pod is out`() {
        case(LidState.OPEN, left = true) shouldBe PodsTileCase.RIGHT_OUT
        case(LidState.OPEN, right = true) shouldBe PodsTileCase.LEFT_OUT
        case(LidState.OPEN, both = true, left = true) shouldBe PodsTileCase.BOTH_IN
        case(LidState.OPEN, left = true, rightEar = true) shouldBe PodsTileCase.RIGHT_OUT
        case(LidState.OPEN, both = true, leftEar = true) shouldBe PodsTileCase.LEFT_OUT
    }

    @Test fun `closed case only shows with both pods inside`() {
        case(LidState.CLOSED, both = true) shouldBe PodsTileCase.CLOSED
        case(LidState.CLOSED, left = true) shouldBe null
        case(LidState.CLOSED, both = true, leftEar = true) shouldBe null
        case(LidState.NOT_IN_CASE) shouldBe null
        case(null) shouldBe null
    }

    @Test fun `old advertisements don't show the case once the pods are out`() {
        case(LidState.CLOSED, both = true, outside = 2) shouldBe null
        case(LidState.OPEN, both = true, outside = 2) shouldBe null
        case(LidState.OPEN, leftEar = true, rightEar = true) shouldBe null
        case(LidState.CLOSED, both = true, outside = 1) shouldBe null
        case(LidState.OPEN, both = true, left = true, outside = 1) shouldBe PodsTileCase.RIGHT_OUT
    }

    @Test fun `pages turn once and settle`() {
        val pager = PodsTilePager()
        pager.turnTo(1, PodsTilePage.BATTERY) shouldBe null
        val first = pager.turnTo(1, PodsTilePage.NOISE)!!
        pager.views.value[1] shouldBe PodsTilePager.View(PodsTilePage.NOISE, first)
        val second = pager.turnTo(1, PodsTilePage.BATTERY)!!
        // A late settle from the first turn must not cut off the second one.
        pager.settle(1, first)
        pager.views.value[1] shouldBe PodsTilePager.View(PodsTilePage.BATTERY, second)
        pager.settle(1, second)
        pager.views.value[1] shouldBe PodsTilePager.View(PodsTilePage.BATTERY, 0)
    }

    @Test fun `moving a pod animates it, updates keep the animation`() {
        val tracker = PodsTileCaseTracker()
        tracker.update(1, PodsTileCase.RIGHT_OUT) shouldBe PodsTileCaseAnimation.LID_OPENS_RIGHT_OUT
        tracker.update(1, PodsTileCase.BOTH_IN) shouldBe PodsTileCaseAnimation.RIGHT_DROPS_IN
        tracker.update(1, PodsTileCase.BOTH_IN) shouldBe PodsTileCaseAnimation.RIGHT_DROPS_IN
        tracker.update(1, PodsTileCase.LEFT_OUT) shouldBe PodsTileCaseAnimation.LEFT_LIFTS_OUT
        tracker.update(1, PodsTileCase.BOTH_IN) shouldBe PodsTileCaseAnimation.LEFT_DROPS_IN
        tracker.update(1, PodsTileCase.CLOSED) shouldBe PodsTileCaseAnimation.LID_CLOSES
        tracker.update(1, PodsTileCase.BOTH_IN) shouldBe PodsTileCaseAnimation.LID_OPENS
        tracker.update(1, null) shouldBe null
        tracker.update(2, PodsTileCase.BOTH_IN) shouldBe PodsTileCaseAnimation.LID_OPENS
    }

    @Test fun `a single pod is in use while the other one is in the case`() {
        fun inUse(le: Boolean = false, re: Boolean = false, lc: Boolean = false, rc: Boolean = false) =
            PodsTilePod.inUse(leftInEar = le, rightInEar = re, leftCharging = lc, rightCharging = rc)
        inUse(rc = true) shouldBe PodsTilePod.LEFT
        inUse(re = true, lc = true) shouldBe PodsTilePod.RIGHT
        inUse() shouldBe null
        inUse(lc = true, rc = true) shouldBe null
        inUse(le = true, re = true, lc = true) shouldBe null
    }

    @Test fun `battery text`() {
        PodsTileStateMapper.formatPercent(0.8f) shouldBe "80%"
        PodsTileStateMapper.formatPercent(1f) shouldBe "100%"
        PodsTileStateMapper.formatPercent(-1f) shouldBe "--"
    }

    @Test fun `dot columns include the gaps between glyphs`() {
        DotMatrixText.columns("80%") shouldBe 17
        DotMatrixText.columns("") shouldBe 0
    }
}
