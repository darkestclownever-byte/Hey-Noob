package com.ultrahacker.heynoob.ui.menu

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.ultrahacker.heynoob.save.SaveSystem

/**
 * Draws the Lucky Spin wheel as colored pie slices (no image assets --
 * everything is Canvas-drawn, consistent with the rest of the game's
 * shape-based art) and animates its rotation to land a chosen slice under
 * the fixed pointer at the top.
 */
class SpinWheelView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private val slices = SaveSystem.SPIN_REWARDS
    private val sliceAngle = 360f / slices.size

    private val colors = intArrayOf(
        0xFF6C4DFF.toInt(), 0xFFFF6EC7.toInt(), 0xFF22C55E.toInt(), 0xFFFFC107.toInt(),
        0xFF00E5FF.toInt(), 0xFFFF5252.toInt(), 0xFF7C4DFF.toInt(), 0xFFFFA726.toInt()
    )

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xFFF6D5.toInt() or 0xFF000000.toInt()
        strokeWidth = 4f
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = (minOf(width, height) / 2f) - 8f
        rect.set(cx - r, cy - r, cx + r, cy + r)
        textPaint.textSize = r * 0.14f

        slices.forEachIndexed { i, slice ->
            arcPaint.color = colors[i % colors.size]
            val start = i * sliceAngle - 90f
            canvas.drawArc(rect, start, sliceAngle, true, arcPaint)
            canvas.drawArc(rect, start, sliceAngle, true, strokePaint)

            canvas.save()
            val mid = start + sliceAngle / 2f
            canvas.rotate(mid + 90f, cx, cy)
            val label = if (slice.cosmeticType != null) slice.label else "🪙${slice.label}"
            canvas.drawText(label, cx, cy - r * 0.62f, textPaint)
            canvas.restore()
        }
    }

    /** Spins several full rotations then eases to a stop with [targetIndex]'s
     * slice centered under the top pointer, calling [onComplete] once
     * settled. The result was already selected by SaveSystem before this
     * animation starts; callers control when it is actually granted. */
    fun spinTo(targetIndex: Int, onComplete: () -> Unit) {
        val targetMid = targetIndex * sliceAngle + sliceAngle / 2f
        // Rotating the view by -targetMid brings that slice's middle to the
        // top (0 degrees, where the pointer is). Add extra full turns for
        // visual effect.
        val extraTurns = 5 * 360f
        val current = rotation % 360f
        val end = current + extraTurns + (360f - targetMid) - (current % 360f)

        ValueAnimator.ofFloat(current, end).apply {
            duration = 3200
            interpolator = DecelerateInterpolator(2.2f)
            addUpdateListener { rotation = it.animatedValue as Float }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    onComplete()
                }
            })
            start()
        }
    }
}
