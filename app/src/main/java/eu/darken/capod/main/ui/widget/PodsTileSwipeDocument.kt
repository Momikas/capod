package eu.darken.capod.main.ui.widget

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/**
 * A small Remote Compose document: two pages that follow the finger and lock onto one of them.
 * Android 16+ plays it inside the launcher, so nothing here waits for the app.
 *
 * It's written by hand because it only needs a few operations, in the oldest format that every
 * platform player reads. Sizes are pixels, except for the page position which runs from 0 to 1.
 */
internal object PodsTileSwipeDocument {

    const val ACTION_BATTERY_PAGE = 0x7101
    const val ACTION_NOISE_BUTTON = 0x7102

    class Picture(val width: Int, val height: Int, val png: ByteArray)

    class Input(
        val width: Int,
        val height: Int,
        val density: Float,
        val batteryPage: Picture,
        val noisePage: Picture,
        val dotsTrack: Picture,
        val dot: Picture,
        val buttonSide: Float,
        val buttonLift: Float,
        val startOnNoise: Boolean,
        val batteryPageClickable: Boolean,
        val buttonClickable: Boolean,
    )

    fun encode(input: Input): ByteArray = Writer().apply { document(input) }.toByteArray()

    private fun Writer.document(input: Input) {
        op(HEADER)
        int(0); int(1); int(0)
        int(input.width); int(input.height); long(0)

        picture(BATTERY_PAGE, input.batteryPage)
        picture(NOISE_PAGE, input.noisePage)
        picture(DOTS_TRACK, input.dotsTrack)
        picture(DOT, input.dot)

        op(LAYOUT_ROOT); int(1)
        box(id = 2) {
            if (input.batteryPageClickable) {
                tapArea(6, BATTERY_AREA_SHIFT, input, ACTION_BATTERY_PAGE)
            }
            if (input.buttonClickable) {
                tapArea(20, NOISE_AREA_SHIFT, input, ACTION_NOISE_BUTTON, input.buttonSide, input.buttonLift)
            }

            // Has to come last: Android 17 only passes a touch to the topmost layer that takes it.
            op(LAYOUT_CANVAS); int(4); int(-1)
            fill()
            op(LAYOUT_CONTENT); int(12)
            op(LAYOUT_CANVAS_CONTENT); int(5)
            pagesAndDots(input)
            end()
            end()
            end()
        }
        end()
    }

    private fun Writer.pagesAndDots(input: Input) {
        // Page position. The finger moves it 1:1, letting go settles it on 0 or 1.
        op(TOUCH_EXPRESSION); int(POSITION)
        float(if (input.startOnNoise) 1f else 0f)
        float(0f)
        // Pulling past the last page is allowed a little, so that it doesn't count as a tap.
        float(1.08f)
        float(0f); int(0)
        floats(ref(TOUCH_Y), ref(WINDOW_HEIGHT), DIV, -1f, MUL)
        int((STOP_NOTCHES_ABSOLUTE shl 16) or 2); float(0f); float(1f)
        // How quickly it settles: longest time, acceleration and speed, in pages and seconds.
        int(4); float(0f); float(MAX_TIME); float(3f); float(1.1f)

        val h = ref(WINDOW_HEIGHT)
        val w = ref(WINDOW_WIDTH)
        val s = ref(POSITION)
        expression(BATTERY_TOP, s, h, MUL, -1f, MUL)
        expression(NOISE_TOP, 1f, s, SUB, h, MUL)
        expression(NOISE_BOTTOM, 2f, s, SUB, h, MUL)
        // Tap areas are only in reach while their page is at rest.
        val outOfReach = 2f * input.height
        expression(BATTERY_AREA_SHIFT, s, 0.04f, DIV, FLOOR, 1f, MIN, outOfReach, MUL)
        expression(NOISE_AREA_SHIFT, s, 1f, SUB, ABS, 0.04f, DIV, FLOOR, 1f, MIN, outOfReach, MUL)

        draw(BATTERY_PAGE, 0f, ref(BATTERY_TOP), w, ref(NOISE_TOP))
        draw(NOISE_PAGE, 0f, ref(NOISE_TOP), w, ref(NOISE_BOTTOM))

        val dp = input.density
        expression(DOTS_LEFT, w, 12f * dp, SUB)
        expression(DOTS_RIGHT, w, 8f * dp, SUB)
        expression(TRACK_TOP, h, 2f, DIV, 6.5f * dp, SUB)
        expression(TRACK_BOTTOM, h, 2f, DIV, 6.5f * dp, ADD)
        expression(DOT_TOP, ref(TRACK_TOP), s, 1f, MIN, 9f * dp, MUL, ADD)
        expression(DOT_BOTTOM, ref(DOT_TOP), 4f * dp, ADD)
        draw(DOTS_TRACK, ref(DOTS_LEFT), ref(TRACK_TOP), ref(DOTS_RIGHT), ref(TRACK_BOTTOM))
        draw(DOT, ref(DOTS_LEFT), ref(DOT_TOP), ref(DOTS_RIGHT), ref(DOT_BOTTOM))
    }

    private fun Writer.box(
        id: Int,
        width: Float? = null,
        height: Float? = null,
        vertical: Int = CENTER,
        modifiers: () -> Unit = {},
        content: () -> Unit,
    ) {
        op(LAYOUT_BOX); int(id); int(-1); int(CENTER); int(vertical)
        if (width == null || height == null) {
            fill()
        } else {
            op(MODIFIER_WIDTH); int(EXACT); float(width)
            op(MODIFIER_HEIGHT); int(EXACT); float(height)
        }
        modifiers()
        op(LAYOUT_CONTENT); int(id + 1)
        content()
        end()
        end()
    }

    // The 1 is a fraction. Android 16 ignores it, from Android 17 on a 0 means no size at all.
    private fun Writer.fill() {
        op(MODIFIER_WIDTH); int(FILL); float(1f)
        op(MODIFIER_HEIGHT); int(FILL); float(1f)
    }

    /**
     * An invisible button inside a box that is scrolled by [shift]. Lifting the finger always counts
     * as a tap where it went down, so without the shift every swipe would press something. Toggling
     * the visibility doesn't work, the Android 16 player can lose the change. The content is three
     * tiles high with the button in the first one, since Android 17 only scrolls as far as it goes.
     */
    private fun Writer.tapArea(
        id: Int,
        shift: Int,
        input: Input,
        action: Int,
        side: Float? = null,
        lift: Float = 0f,
    ) {
        val width = side ?: input.width.toFloat()
        val height = side ?: input.height.toFloat()
        box(id, vertical = TOP, modifiers = {
            op(MODIFIER_SCROLL); int(0); float(ref(shift)); float(ref(id + 200)); float(ref(id + 201))
            // The player only scrolls if there is a touch expression, this one has no effect.
            op(TOUCH_EXPRESSION); int(id + 202); float(0f); float(0f); float(0f); float(0f); int(0)
            floats(0f)
            int(STOP_INSTANTLY shl 16); int(0)
            end()
        }) {
            box(id + 2, input.width.toFloat(), input.height * 3f, modifiers = {
                op(MODIFIER_PADDING); float(0f); float(0f); float(0f); float(input.height * 2f + lift)
            }) {
                box(id + 4, width, height, modifiers = {
                    if (side != null) {
                        op(MODIFIER_ROUNDED_CLIP); repeat(4) { float(side / 2) }
                    }
                    click(action)
                }) {}
            }
        }
    }

    private fun Writer.click(action: Int) {
        op(MODIFIER_CLICK)
        op(HOST_ACTION); int(action)
        end()
    }

    private fun Writer.picture(id: Int, picture: Picture) {
        op(DATA_BITMAP); int(id); int(picture.width); int(picture.height)
        int(picture.png.size); bytes(picture.png)
    }

    private fun Writer.draw(id: Int, left: Float, top: Float, right: Float, bottom: Float) {
        op(DRAW_BITMAP); int(id); float(left); float(top); float(right); float(bottom); int(0)
    }

    private fun Writer.expression(id: Int, vararg rpn: Float) {
        op(FLOAT_EXPRESSION); int(id); floats(*rpn)
    }

    private fun Writer.end() = op(CONTAINER_END)

    private class Writer {
        private val buffer = ByteArrayOutputStream()
        private val out = DataOutputStream(buffer)

        fun op(code: Int) = out.writeByte(code)
        fun int(value: Int) = out.writeInt(value)
        fun long(value: Long) = out.writeLong(value)

        // Raw bits, because references and operators are encoded in NaN values.
        fun float(value: Float) = out.writeInt(java.lang.Float.floatToRawIntBits(value))
        fun bytes(value: ByteArray) = out.write(value)
        fun floats(vararg values: Float) {
            int(values.size)
            values.forEach(::float)
        }

        fun toByteArray(): ByteArray = buffer.toByteArray()
    }

    private fun ref(id: Int): Float = java.lang.Float.intBitsToFloat(id or -0x800000)

    private const val HEADER = 0
    private const val MODIFIER_WIDTH = 16
    private const val DRAW_BITMAP = 44
    private const val MODIFIER_ROUNDED_CLIP = 54
    private const val MODIFIER_PADDING = 58
    private const val MODIFIER_CLICK = 59
    private const val MODIFIER_HEIGHT = 67
    private const val FLOAT_EXPRESSION = 81
    private const val DATA_BITMAP = 101
    private const val TOUCH_EXPRESSION = 157
    private const val LAYOUT_ROOT = 200
    private const val LAYOUT_CONTENT = 201
    private const val LAYOUT_BOX = 202
    private const val LAYOUT_CANVAS = 205
    private const val LAYOUT_CANVAS_CONTENT = 207
    private const val HOST_ACTION = 209
    private const val CONTAINER_END = 214
    private const val MODIFIER_SCROLL = 226

    private const val EXACT = 0
    private const val FILL = 1
    private const val CENTER = 2
    private const val TOP = 4
    private const val STOP_INSTANTLY = 1
    private const val STOP_NOTCHES_ABSOLUTE = 5
    private const val MAX_TIME = 1f

    private const val WINDOW_WIDTH = 5
    private const val WINDOW_HEIGHT = 6
    private const val TOUCH_Y = 14

    private const val OPERATORS = 0x310_000
    private val ADD = ref(OPERATORS + 1)
    private val SUB = ref(OPERATORS + 2)
    private val MUL = ref(OPERATORS + 3)
    private val DIV = ref(OPERATORS + 4)
    private val MIN = ref(OPERATORS + 6)
    private val ABS = ref(OPERATORS + 10)
    private val FLOOR = ref(OPERATORS + 14)

    private const val BATTERY_PAGE = 50
    private const val NOISE_PAGE = 51
    private const val DOTS_TRACK = 52
    private const val DOT = 53
    private const val POSITION = 60
    private const val BATTERY_TOP = 61
    private const val NOISE_TOP = 62
    private const val NOISE_BOTTOM = 63
    private const val BATTERY_AREA_SHIFT = 64
    private const val NOISE_AREA_SHIFT = 65
    private const val DOTS_LEFT = 66
    private const val DOTS_RIGHT = 67
    private const val TRACK_TOP = 68
    private const val TRACK_BOTTOM = 69
    private const val DOT_TOP = 70
    private const val DOT_BOTTOM = 71
}
