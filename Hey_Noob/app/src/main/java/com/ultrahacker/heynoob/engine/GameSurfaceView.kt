package com.ultrahacker.heynoob.engine

import android.content.Context
import android.opengl.GLSurfaceView
import android.util.AttributeSet
import android.view.MotionEvent

/**
 * GLSurfaceView wired to the native engine. The frame loop lives in
 * [RendererDelegate.onDrawFrame], which drives [GameEngine.tick] after each
 * framebuffer upload.
 *
 * Touch handling converts pointer positions to on-screen control zones which
 * are mapped to button bits via [currentButtonBits] and sent to the engine.
 */
class GameSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : GLSurfaceView(context, attrs) {

    /**
     * Render backend. The GLES context + renderer are installed exactly once in
     * [init]; changing [mode] only adjusts the draw cadence. (GLSurfaceView
     * throws if setRenderer / setEGLContextClientVersion is called twice.)
     */
    var mode: RenderMode = RenderMode.HARDWARE_GL
        set(value) {
            field = value
            renderMode = when (value) {
                RenderMode.HARDWARE_GL -> RENDERMODE_CONTINUOUSLY
                RenderMode.SOFTWARE -> RENDERMODE_WHEN_DIRTY
            }
        }

    // Active pointers by id → (x, y). Supports multi-touch (move + jump).
    private val pointers = HashMap<Int, FloatArray>()
    private var lastTouchX = 0f
    private var lastTouchY = 0f

    @Volatile private var viewW = 0
    @Volatile private var viewH = 0

    init {
        keepScreenOn = true
        // RGBA8888, no depth/stencil — matches our 2D texture blit and avoids
        // EGL config / swap-behavior mismatches seen on some Adreno drivers.
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        setRenderer(RendererDelegate())
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        viewW = w; viewH = h
    }

    fun onTouch(event: MotionEvent?): Boolean {
        event ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = event.actionIndex
                pointers[event.getPointerId(idx)] = floatArrayOf(event.getX(idx), event.getY(idx))
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    pointers[event.getPointerId(i)] = floatArrayOf(event.getX(i), event.getY(i))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> pointers.clear()
            MotionEvent.ACTION_POINTER_UP -> pointers.remove(event.getPointerId(event.actionIndex))
        }
        if (event.pointerCount > 0) {
            lastTouchX = event.getX(0); lastTouchY = event.getY(0)
        }
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = onTouch(event)

    fun pointerX(): Float = lastTouchX
    fun pointerY(): Float = lastTouchY

    /**
     * Compute the held-button bitmask from all active pointers against the
     * on-screen control layout:
     *   bottom-left quarter  → LEFT
     *   next quarter         → RIGHT
     *   bottom-right quarter → JUMP
     *   quarter left of it   → DASH
     * Tapping the top area does nothing (reserved for HUD).
     */
    fun currentButtonBits(): Int {
        val w = viewW; val h = viewH
        if (w == 0 || h == 0) return 0
        var bits = 0
        val controlsTop = h * 0.62f
        for (p in pointers.values) {
            val x = p[0]; val y = p[1]
            if (y < controlsTop) continue
            bits = bits or when {
                x < w * 0.20f -> Buttons.LEFT
                x < w * 0.40f -> Buttons.RIGHT
                x > w * 0.80f -> Buttons.JUMP
                x > w * 0.60f -> Buttons.DASH
                else -> 0
            }
        }
        return bits
    }

    /** Button bit constants mirror hn_input.h's hn_button enum. */
    object Buttons {
        const val LEFT = 1 shl 0
        const val RIGHT = 1 shl 1
        const val UP = 1 shl 2
        const val DOWN = 1 shl 3
        const val JUMP = 1 shl 4
        const val DASH = 1 shl 5
        const val PAUSE = 1 shl 6
        const val RESTART = 1 shl 7
        const val INTERACT = 1 shl 8
    }
}