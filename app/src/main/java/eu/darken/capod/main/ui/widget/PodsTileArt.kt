package eu.darken.capod.main.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.TypedValue
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.compose.ui.unit.DpSize
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws the tile's pages as single pictures. Glance views can't be placed inside a custom layout
 * that animates: they reuse the same view ids there, so sizes end up on the wrong views.
 */
internal class PodsTileArt(private val context: Context, size: DpSize) {

    val widthDp = size.width.value
    val heightDp = size.height.value

    private val density = context.resources.displayMetrics.density

    // Widget updates have a memory limit, large tiles are drawn smaller and scaled up.
    private val scale = min(density, MAX_PIXELS / maxOf(size.width.value, size.height.value, 1f))
    private val width = size.width.value * scale
    private val height = size.height.value * scale
    private val side = min(width, height)

    private fun dp(value: Float) = value * scale

    private inline fun picture(w: Float = width, h: Float = height, draw: (Canvas) -> Unit): Bitmap {
        val bitmap = Bitmap.createBitmap(
            w.roundToInt().coerceAtLeast(1),
            h.roundToInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888,
        )
        draw(Canvas(bitmap))
        return bitmap
    }

    private fun Canvas.icon(@DrawableRes res: Int, centerX: Float, top: Float, iconSide: Float, @ColorInt tint: Int?) {
        val drawable = ContextCompat.getDrawable(context, res)?.mutate() ?: return
        if (tint != null) drawable.setTint(tint)
        val left = centerX - iconSide / 2
        drawable.setBounds(
            left.roundToInt(),
            top.roundToInt(),
            (left + iconSide).roundToInt(),
            (top + iconSide).roundToInt(),
        )
        drawable.draw(this)
    }

    fun batteryPage(state: PodsTileRenderState.Live): Bitmap = picture { canvas ->
        val text = state.batteries.joinToString("   ")
        // Shrinks on narrow tiles, where the numbers would otherwise be cut off.
        // A single pod gets more room than a pair.
        val largestPitch = dp(if (state.isSinglePod) 2.2f else 1.8f)
        val pitch = min((width - dp(28f)) / DotMatrixText.columns(text).coerceAtLeast(1), largestPitch)
        val podsSide = side * if (state.isSinglePod) 0.64f else 0.56f
        val gap = min(height * 0.05f, dp(10f))
        val top = (height - podsSide - gap - pitch * DotMatrixText.ROWS) / 2
        canvas.icon(state.podsIcon, width / 2, top, podsSide, tint = null)
        DotMatrixText.draw(canvas, text, width / 2, top + podsSide + gap, pitch, state.fgColor)
    }

    fun noisePage(noise: PodsTileRenderState.Noise, @ColorInt fgColor: Int): Bitmap = picture { canvas ->
        val circle = dp(noiseButtonDp)
        val top = height / 2 - dp(NOISE_LABEL_SPACE / 2) - circle / 2
        val centerY = top + circle / 2
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorUtils.setAlphaComponent(fgColor, 24) }
        canvas.drawCircle(width / 2, centerY, circle / 2, fill)

        val tint = if (noise.next == null) ColorUtils.setAlphaComponent(fgColor, 110) else fgColor
        canvas.icon(noise.icon, width / 2, centerY - circle / 4, circle / 2, tint)

        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fgColor
            textAlign = Paint.Align.CENTER
            textSize = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP,
                13f,
                context.resources.displayMetrics,
            ) * scale / density
        }
        val available = width - dp(24f)
        val measured = label.measureText(noise.label)
        if (measured > available) label.textSize *= available / measured
        canvas.drawText(noise.label, width / 2, top + circle + dp(8f) - label.ascent(), label)
    }

    /** Side of the round button, also used for the tap area on top of it. */
    val noiseButtonDp: Float = min(min(size.width.value, size.height.value) * 0.37f, 72f)

    fun dotsTrack(@ColorInt color: Int): Bitmap = picture(dp(4f), dp(13f)) { canvas ->
        val dim = ColorUtils.setAlphaComponent(color, 90)
        canvas.dot(dp(2f), dim)
        canvas.dot(dp(11f), dim)
    }

    fun dotsActive(onSecondPage: Boolean, @ColorInt color: Int): Bitmap = picture(dp(4f), dp(13f)) { canvas ->
        canvas.dot(if (onSecondPage) dp(11f) else dp(2f), color)
    }

    fun dotSingle(@ColorInt color: Int): Bitmap = picture(dp(4f), dp(4f)) { canvas ->
        canvas.dot(dp(2f), color)
    }

    private fun Canvas.dot(centerY: Float, @ColorInt dotColor: Int) {
        drawCircle(dp(2f), centerY, dp(2f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotColor })
    }

    /** A number in the row below the case, on a square picture as large as the case frames. */
    fun caseNumber(text: String, position: Float, @ColorInt color: Int): Bitmap = picture(side, side) { canvas ->
        DotMatrixText.draw(canvas, text, side * position, side * NUMBER_ROW, dp(2f), color)
    }

    fun dimmedPods(@DrawableRes icon: Int): Bitmap = picture(side, side) { canvas ->
        val drawable = ContextCompat.getDrawable(context, icon)?.mutate() ?: return@picture
        drawable.alpha = 115
        val inset = (side * 0.1f).roundToInt()
        drawable.setBounds(inset, inset, (side * 0.9f).roundToInt(), (side * 0.9f).roundToInt())
        drawable.draw(canvas)
    }

    companion object {
        private const val MAX_PIXELS = 600f
        const val NOISE_LABEL_SPACE = 25f
        private const val NUMBER_ROW = 0.8f

        // Where the rendered frames put things, as a fraction of their width.
        const val CASE_CENTERED = 0.5f
        const val CASE_BESIDE = 0.149f
        const val BUD_BESIDE = 0.2788f
    }
}
