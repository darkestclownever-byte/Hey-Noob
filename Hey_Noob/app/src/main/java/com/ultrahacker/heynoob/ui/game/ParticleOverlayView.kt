package com.ultrahacker.heynoob.ui.game

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.random.Random

/**
 * A transparent overlay that draws small animated particle bursts (coin
 * sparkle, death dust, victory confetti) on top of the game surface.
 *
 * Deliberately screen-space only: the native engine doesn't expose the
 * player's world/screen position to Kotlin, so bursts are anchored at known
 * Kotlin-side view positions (the HUD coin counter, the center of the
 * surface) rather than at the exact spot a coin or death happened. Getting
 * pixel-accurate placement would need a native JNI export for the player's
 * screen coordinates -- a bigger, separate change.
 *
 * Add this view directly above the GameSurfaceView (and below the HUD) in
 * gameRoot; it never consumes touch, so controls underneath/above still work.
 */
class ParticleOverlayView(context: Context) : View(context) {

    private data class Particle(
        var x: Float, var y: Float,
        var vx: Float, var vy: Float,
        var life: Float,      // 1f -> 0f
        val decay: Float,
        val size: Float,
        val color: Int
    )

    private val particles = mutableListOf<Particle>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var driver: ValueAnimator? = null

    init {
        isClickable = false
        isFocusable = false
    }

    /** Small sparkle burst -- coin pickups. */
    fun coinBurst(cx: Float, cy: Float) = burst(
        cx, cy, count = 8, speed = 5f..10f, size = 5f..9f, decay = 0.045f..0.07f,
        colors = intArrayOf(Color.parseColor("#FFD54A"), Color.parseColor("#FFF3B0"))
    )

    /** Dark dust puff -- death. */
    fun deathBurst(cx: Float, cy: Float) = burst(
        cx, cy, count = 14, speed = 4f..14f, size = 6f..12f, decay = 0.03f..0.05f,
        colors = intArrayOf(Color.parseColor("#8A1E1E"), Color.parseColor("#3A0E0E"))
    )

    /** Wide, colorful confetti burst -- victory. */
    fun victoryBurst(cx: Float, cy: Float) = burst(
        cx, cy, count = 28, speed = 6f..20f, size = 6f..11f, decay = 0.018f..0.03f,
        colors = intArrayOf(
            Color.parseColor("#FFD54A"), Color.parseColor("#4AC6FF"),
            Color.parseColor("#5CE68A"), Color.parseColor("#FF6FA8")
        ),
        gravity = 0.35f
    )

    private fun burst(
        cx: Float, cy: Float,
        count: Int,
        speed: ClosedFloatingPointRange<Float>,
        size: ClosedFloatingPointRange<Float>,
        decay: ClosedFloatingPointRange<Float>,
        colors: IntArray,
        gravity: Float = 0.15f
    ) {
        // Callers (GameEngine.onSound) fire from the GL thread, not the UI
        // thread -- same class of bug that crashed ScreenShake earlier.
        // ValueAnimator/invalidate() need the UI thread's Looper, so hop
        // onto it before touching the particle list or starting the driver.
        post {
            repeat(count) {
                val angle = Random.nextFloat() * (Math.PI * 2).toFloat()
                val spd = Random.nextFloat() * (speed.endInclusive - speed.start) + speed.start
                particles += Particle(
                    x = cx, y = cy,
                    vx = kotlin.math.cos(angle) * spd,
                    vy = kotlin.math.sin(angle) * spd - gravity * 4f,
                    life = 1f,
                    decay = Random.nextFloat() * (decay.endInclusive - decay.start) + decay.start,
                    size = Random.nextFloat() * (size.endInclusive - size.start) + size.start,
                    color = colors[Random.nextInt(colors.size)]
                )
            }
            ensureDriverRunning(gravity)
        }
    }

    private fun ensureDriverRunning(gravity: Float) {
        if (driver?.isRunning == true) return
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = Long.MAX_VALUE / 2 // effectively indefinite; stopped manually below
            interpolator = LinearInterpolator()
            addUpdateListener {
                val it2 = particles.iterator()
                while (it2.hasNext()) {
                    val p = it2.next()
                    p.x += p.vx
                    p.y += p.vy
                    p.vy += gravity
                    p.life -= p.decay
                    if (p.life <= 0f) it2.remove()
                }
                invalidate()
                if (particles.isEmpty()) {
                    (driver)?.cancel()
                }
            }
        }
        driver = animator
        animator.start()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (p in particles) {
            paint.color = p.color
            paint.alpha = (p.life.coerceIn(0f, 1f) * 255).toInt()
            canvas.drawCircle(p.x, p.y, p.size * p.life.coerceIn(0.2f, 1f), paint)
        }
    }
}
