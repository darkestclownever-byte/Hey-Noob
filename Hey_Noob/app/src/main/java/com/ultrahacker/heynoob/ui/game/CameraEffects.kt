package com.ultrahacker.heynoob.ui.game

import android.animation.ValueAnimator
import android.view.View
import android.view.animation.OvershootInterpolator
import android.view.animation.DecelerateInterpolator

/**
 * Camera-style zoom effects for a View (e.g. the game surface). Same
 * UI-thread-safety note as ScreenShake: callers fire from GameEngine.onSound
 * on the GL thread, so every animation here is wrapped in [View.post].
 */
object CameraEffects {

    private var current: ValueAnimator? = null

    /** Quick zoom-in-then-settle pulse -- victory. */
    fun punch(target: View, peakScale: Float = 1.12f, durationMs: Long = 320L) {
        target.post {
            current?.cancel()
            val animator = ValueAnimator.ofFloat(1f, peakScale, 1f).apply {
                duration = durationMs
                interpolator = OvershootInterpolator(1.5f)
                addUpdateListener { anim ->
                    val s = anim.animatedValue as Float
                    target.scaleX = s
                    target.scaleY = s
                }
            }
            current = animator
            animator.start()
        }
    }

    /** Subtle zoom-out flinch, meant to run alongside ScreenShake -- death. */
    fun recoil(target: View, dipScale: Float = 0.96f, durationMs: Long = 180L) {
        target.post {
            current?.cancel()
            val animator = ValueAnimator.ofFloat(1f, dipScale, 1f).apply {
                duration = durationMs
                interpolator = DecelerateInterpolator()
                addUpdateListener { anim ->
                    val s = anim.animatedValue as Float
                    target.scaleX = s
                    target.scaleY = s
                }
            }
            current = animator
            animator.start()
        }
    }
}
