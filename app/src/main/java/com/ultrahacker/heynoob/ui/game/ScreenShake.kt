package com.ultrahacker.heynoob.ui.game

import android.animation.ValueAnimator
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.random.Random

/**
 * Camera-style screen shake for a View (e.g. the game surface). Animates a
 * decaying random translation -- strong at the start, settling back to
 * (0,0) by the end -- rather than a fixed left-right wobble, so repeated
 * shakes (e.g. rapid deaths) don't look mechanical.
 *
 * Purely a view-layer effect: never touches game state or the native
 * engine, so it can't desync anything it shakes.
 *
 * IMPORTANT: [shake] is called from GameEngine.onSound, which fires from
 * inside GameEngine.tick() on the GL thread (GLSurfaceView.GLThread) -- not
 * the UI thread. ValueAnimator requires a Looper thread to run on, and the
 * GL thread doesn't have one, so starting it directly here crashes with
 * "Animators may only be run on Looper threads" the first time a death
 * happens. [View.post] hops onto the view's UI-thread Looper before any
 * animator work happens, which fixes that.
 */
object ScreenShake {

    private var current: ValueAnimator? = null

    /**
     * @param magnitudePx peak offset in pixels at the start of the shake.
     * @param durationMs  total shake duration.
     */
    fun shake(target: View, magnitudePx: Float = 18f, durationMs: Long = 260L) {
        target.post {
            current?.cancel()
            val animator = ValueAnimator.ofFloat(1f, 0f).apply {
                duration = durationMs
                interpolator = DecelerateInterpolator()
                addUpdateListener { anim ->
                    val decay = anim.animatedValue as Float
                    val amp = magnitudePx * decay
                    target.translationX = Random.nextFloat().let { (it * 2f - 1f) * amp }
                    target.translationY = Random.nextFloat().let { (it * 2f - 1f) * amp }
                }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        target.translationX = 0f
                        target.translationY = 0f
                    }
                })
            }
            current = animator
            animator.start()
        }
    }
}
