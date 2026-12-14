package com.storystream.v2.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import com.storystream.v2.R

/** The scrolling `previous | current | next` strip. Redraws every frame while audio is playing. */
class SubtitleTickerView(context: Context) : View(context) {

    /** How far into the current sentence playback is, in 0f..1f. Read on every frame. */
    var progressProvider: () -> Float = { 0f }

    /** A locked overlay has no background, only the shadowed text. */
    var isLocked: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private var subtitle: SubtitleContext? = null
    private var previous: List<Run> = emptyList()
    private var current: Run? = null
    private var next: List<Run> = emptyList()

    private val gap = dp(28f)
    private val cornerRadius = dp(18f)
    private val pill = RectF()
    private val pillPath = Path()

    private val currentPaint = textPaint(Color.WHITE, Typeface.DEFAULT_BOLD)
    private val mutedPaint = textPaint(MUTED_TEXT, Typeface.DEFAULT)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PILL_FILL }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PILL_BORDER
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }

    private val tick = object : Runnable {
        override fun run() {
            invalidate()
            if (shouldAnimate()) postOnAnimation(this)
        }
    }

    fun setSubtitle(value: SubtitleContext?) {
        if (value == subtitle) return
        subtitle = value
        previous = value?.previous.orEmpty().map { run(it, mutedPaint) }
        current = value?.let { run(it.current, currentPaint) }
        next = value?.next.orEmpty().map { run(it, mutedPaint) }
        contentDescription = value?.current
        restartTicker()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        restartTicker()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        pill.set(dp(8f), dp(4f), w - dp(8f), h - dp(4f))
        pillPath.reset()
        pillPath.addRoundRect(pill, cornerRadius, cornerRadius, Path.Direction.CW)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!isLocked) {
            canvas.drawRoundRect(pill, cornerRadius, cornerRadius, fillPaint)
            canvas.drawRoundRect(pill, cornerRadius, cornerRadius, borderPaint)
            canvas.clipPath(pillPath)
        }
        val spoken = current
        if (spoken == null) {
            if (!isLocked) drawIdleHint(canvas)
            return
        }

        var x = SubtitleStripMath.computeTranslationX(
            viewWidth = width.toFloat(),
            leadingWidth = previous.fold(0f) { total, run -> total + run.width + gap },
            currentWidth = spoken.width,
            gap = gap,
            hasNext = next.isNotEmpty(),
            progress = progressProvider(),
        )
        val baseline = baseline(currentPaint)
        for (run in previous) {
            draw(canvas, run, x, baseline, mutedPaint)
            x += run.width + gap
        }
        draw(canvas, spoken, x, baseline, currentPaint)
        x += spoken.width + gap
        for (run in next) {
            draw(canvas, run, x, baseline, mutedPaint)
            x += run.width + gap
        }
    }

    private fun draw(canvas: Canvas, run: Run, x: Float, baseline: Float, paint: Paint) {
        if (x + run.width < 0f || x > width) return
        canvas.drawText(run.text, x, baseline, paint)
    }

    private fun drawIdleHint(canvas: Canvas) {
        val hint = context.getString(R.string.subtitle_idle)
        val x = (width - mutedPaint.measureText(hint)) / 2f
        canvas.drawText(hint, x, baseline(mutedPaint), mutedPaint)
    }

    private fun baseline(paint: Paint): Float = height / 2f - (paint.ascent() + paint.descent()) / 2f

    private fun shouldAnimate(): Boolean = subtitle?.isPlaying == true && isAttachedToWindow

    private fun restartTicker() {
        removeCallbacks(tick)
        invalidate()
        if (shouldAnimate()) postOnAnimation(tick)
    }

    private fun run(sentence: String, paint: Paint): Run {
        val text = sentence.replace(WHITESPACE, " ").trim()
        return Run(text, paint.measureText(text))
    }

    private fun textPaint(textColor: Int, face: Typeface) =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = textColor
            typeface = face
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 18f, resources.displayMetrics)
            setShadowLayer(dp(4f), 0f, dp(1f), Color.BLACK)
        }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    private class Run(val text: String, val width: Float)

    private companion object {
        val WHITESPACE = Regex("\\s+")
        val MUTED_TEXT = Color.argb(0xA6, 0xFF, 0xFF, 0xFF)
        val PILL_FILL = Color.argb(0xD9, 0x14, 0x18, 0x20)
        val PILL_BORDER = Color.argb(0x66, 0xE0, 0xA4, 0x58)
    }
}
