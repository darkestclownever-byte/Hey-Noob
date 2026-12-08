package com.ultrahacker.heynoob.ui.common

import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import com.ultrahacker.heynoob.HeyNoobApp

private const val PRESS_SCALE = 0.94f
private const val PRESS_DURATION_MS = 90L

/**
 * Adds a subtle press-down / release-up scale to any View, on top of
 * whatever OnClickListener it already has. Never consumes the touch event
 * (always returns false), so the existing click listener and ripple/
 * highlight state both keep working exactly as before -- this only adds a
 * bit of physical "give" to the tap.
 *
 * Also plays the UI tap sound (loaded once, globally, in HeyNoobApp.onCreate)
 * on press-down -- this one change gives every screen that already calls
 * addPressFeedback() a consistent tap sound without editing each of them
 * individually. Silently does nothing if audio isn't ready yet (e.g. called
 * before Application.onCreate finishes) or muted.
 */
fun View.addPressFeedback() {
    setOnTouchListener { v, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                v.animate().scaleX(PRESS_SCALE).scaleY(PRESS_SCALE)
                    .setDuration(PRESS_DURATION_MS).start()
                (v.context.applicationContext as? HeyNoobApp)?.audio?.playSfx("ui_tick")
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                v.animate().scaleX(1f).scaleY(1f)
                    .setInterpolator(OvershootInterpolator(2f))
                    .setDuration(PRESS_DURATION_MS).start()
        }
        false
    }
}

/**
 * Staggered fade + rise entrance, meant to be called once per item the
 * first time a RecyclerView row appears (e.g. from onBindViewHolder, guarded
 * by the adapter so it doesn't replay on every scroll-triggered rebind).
 *
 * @param index position in the list, used to offset the start so items
 *   cascade in left-to-right/top-to-bottom instead of all popping at once.
 */
fun View.playEntrance(index: Int, baseDelayMs: Long = 22L, maxDelayMs: Long = 260L) {
    alpha = 0f
    translationY = 24f
    animate()
        .alpha(1f).translationY(0f)
        .setStartDelay((index * baseDelayMs).coerceAtMost(maxDelayMs))
        .setDuration(220L)
        .start()
}
