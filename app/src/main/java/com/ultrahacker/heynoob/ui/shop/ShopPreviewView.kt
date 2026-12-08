package com.ultrahacker.heynoob.ui.shop

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

class ShopPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class Type {
        SKIN, HAT, THEME, TRAIL
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var type = Type.SKIN
    private var itemId = "default"

    fun setSkin(id: String) {
        type = Type.SKIN
        itemId = id
        invalidate()
    }

    fun setHat(id: String) {
        type = Type.HAT
        itemId = id
        invalidate()
    }

    fun setTheme(id: String) {
        type = Type.THEME
        itemId = id
        invalidate()
    }

    fun setTrail(id: String) {
        type = Type.TRAIL
        itemId = id
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        when (type) {
            Type.SKIN -> drawSkin(canvas, itemId)
            Type.HAT -> drawHatPreview(canvas, itemId)
            Type.THEME -> drawTheme(canvas, itemId)
            Type.TRAIL -> drawTrail(canvas, itemId)
        }
    }

    private fun drawSkin(canvas: Canvas, id: String) {
        val colors = when (id) {
            "cardboard_box" -> Color.rgb(194, 154, 108) to Color.rgb(139, 101, 63)
            "traffic_cone" -> Color.rgb(255, 127, 14) to Color.WHITE
            "rubber_duck" -> Color.rgb(255, 214, 10) to Color.rgb(255, 167, 38)
            "ghost" -> Color.rgb(225, 230, 240) to Color.rgb(200, 210, 225)
            "golden_noob" -> Color.rgb(255, 215, 0) to Color.rgb(218, 165, 32)
            "glitch" -> Color.rgb(0, 229, 255) to Color.rgb(255, 0, 229)
            "troll_face" -> Color.rgb(180, 210, 60) to Color.rgb(60, 80, 30)
            "noob_prime" -> Color.rgb(110, 160, 230) to Color.rgb(210, 214, 220)
            "architect" -> Color.rgb(180, 60, 60) to Color.rgb(35, 32, 40)
            else -> Color.rgb(255, 204, 77) to Color.rgb(124, 77, 255)
        }

        drawPlayer(canvas, colors.first, colors.second)
    }

    private fun drawPlayer(
        canvas: Canvas,
        bodyColor: Int,
        capColor: Int
    ) {
        val size = min(width, height).toFloat()

        val left = (width - size * 0.62f) / 2f
        val top = height * 0.12f
        val right = left + size * 0.62f
        val bottom = height * 0.90f

        val body = RectF(left, top, right, bottom)

        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(31, 27, 46)
        canvas.drawRoundRect(body, size * 0.18f, size * 0.18f, paint)

        val inset = size * 0.035f
        val inner = RectF(
            body.left + inset,
            body.top + inset,
            body.right - inset,
            body.bottom - inset
        )

        paint.color = bodyColor
        canvas.drawRoundRect(inner, size * 0.16f, size * 0.16f, paint)

        paint.color = capColor
        canvas.drawRoundRect(
            RectF(
                inner.left,
                inner.top,
                inner.right,
                inner.top + inner.height() * 0.25f
            ),
            size * 0.12f,
            size * 0.12f,
            paint
        )

        val eyeY = inner.top + inner.height() * 0.52f
        val eyeRadius = size * 0.075f

        paint.color = Color.WHITE
        canvas.drawCircle(
            inner.centerX() - size * 0.12f,
            eyeY,
            eyeRadius,
            paint
        )
        canvas.drawCircle(
            inner.centerX() + size * 0.12f,
            eyeY,
            eyeRadius,
            paint
        )

        paint.color = Color.rgb(31, 27, 46)
        canvas.drawCircle(
            inner.centerX() - size * 0.10f,
            eyeY,
            eyeRadius * 0.45f,
            paint
        )
        canvas.drawCircle(
            inner.centerX() + size * 0.14f,
            eyeY,
            eyeRadius * 0.45f,
            paint
        )

        paint.strokeWidth = size * 0.035f
        paint.strokeCap = Paint.Cap.ROUND

        val mouthY = inner.top + inner.height() * 0.76f

        canvas.drawLine(
            inner.centerX() - size * 0.10f,
            mouthY,
            inner.centerX() + size * 0.10f,
            mouthY,
            paint
        )
    }

    private fun drawHatPreview(canvas: Canvas, id: String) {
        drawPlayer(
            canvas,
            Color.rgb(255, 204, 77),
            Color.rgb(124, 77, 255)
        )

        val cx = width / 2f
        val baseY = height * 0.25f
        val s = min(width, height).toFloat()

        paint.style = Paint.Style.FILL

        when (id) {
            "party_hat" -> {
                paint.color = Color.rgb(255, 64, 160)
                val path = android.graphics.Path()
                path.moveTo(cx, height * 0.01f)
                path.lineTo(cx - s * 0.20f, baseY)
                path.lineTo(cx + s * 0.20f, baseY)
                path.close()
                canvas.drawPath(path, paint)

                paint.color = Color.rgb(255, 214, 10)
                canvas.drawCircle(cx, height * 0.02f, s * 0.06f, paint)
            }

            "crown" -> {
                paint.color = Color.rgb(255, 215, 0)
                canvas.drawRect(
                    cx - s * 0.24f,
                    baseY - s * 0.10f,
                    cx + s * 0.24f,
                    baseY,
                    paint
                )

                val path = android.graphics.Path()
                path.moveTo(cx - s * 0.24f, baseY - s * 0.10f)
                path.lineTo(cx - s * 0.18f, baseY - s * 0.30f)
                path.lineTo(cx, baseY - s * 0.13f)
                path.lineTo(cx + s * 0.18f, baseY - s * 0.30f)
                path.lineTo(cx + s * 0.24f, baseY - s * 0.10f)
                path.close()
                canvas.drawPath(path, paint)
            }

            "wizard_hat" -> {
                paint.color = Color.rgb(120, 60, 200)

                val path = android.graphics.Path()
                path.moveTo(cx, height * 0.01f)
                path.lineTo(cx - s * 0.25f, baseY)
                path.lineTo(cx + s * 0.25f, baseY)
                path.close()
                canvas.drawPath(path, paint)

                paint.color = Color.rgb(80, 34, 150)
                canvas.drawRect(
                    cx - s * 0.30f,
                    baseY - s * 0.04f,
                    cx + s * 0.30f,
                    baseY + s * 0.04f,
                    paint
                )
            }

            "halo" -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = s * 0.055f
                paint.color = Color.rgb(255, 245, 180)
                canvas.drawOval(
                    RectF(
                        cx - s * 0.23f,
                        height * 0.04f,
                        cx + s * 0.23f,
                        height * 0.15f
                    ),
                    paint
                )
                paint.style = Paint.Style.FILL
            }

            "headphones" -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = s * 0.07f
                paint.color = Color.rgb(60, 60, 72)
                canvas.drawArc(
                    RectF(
                        cx - s * 0.28f,
                        height * 0.05f,
                        cx + s * 0.28f,
                        height * 0.45f
                    ),
                    180f,
                    180f,
                    false,
                    paint
                )
                paint.style = Paint.Style.FILL
                paint.color = Color.rgb(255, 90, 140)
                canvas.drawCircle(cx - s * 0.27f, baseY, s * 0.08f, paint)
                canvas.drawCircle(cx + s * 0.27f, baseY, s * 0.08f, paint)
            }

            "bandana" -> {
                paint.color = Color.rgb(230, 60, 60)
                canvas.drawRect(
                    cx - s * 0.25f,
                    baseY - s * 0.05f,
                    cx + s * 0.25f,
                    baseY + s * 0.05f,
                    paint
                )
            }

            "top_hat" -> {
                paint.color = Color.rgb(60, 60, 72)
                canvas.drawRect(
                    cx - s * 0.18f,
                    height * 0.02f,
                    cx + s * 0.18f,
                    baseY,
                    paint
                )
                canvas.drawRect(
                    cx - s * 0.28f,
                    baseY - s * 0.04f,
                    cx + s * 0.28f,
                    baseY + s * 0.04f,
                    paint
                )
            }

            "flower_crown" -> {
                paint.color = Color.rgb(110, 190, 85)
                canvas.drawRect(
                    cx - s * 0.25f,
                    baseY - s * 0.03f,
                    cx + s * 0.25f,
                    baseY + s * 0.03f,
                    paint
                )

                val flowerColors = intArrayOf(
                    Color.rgb(255, 140, 200),
                    Color.rgb(255, 214, 10),
                    Color.rgb(255, 140, 200)
                )

                for (i in -1..1) {
                    paint.color = flowerColors[i + 1]
                    canvas.drawCircle(
                        cx + i * s * 0.17f,
                        baseY - s * 0.03f,
                        s * 0.075f,
                        paint
                    )
                }
            }

            "devil_horns" -> {
                paint.color = Color.rgb(220, 30, 30)

                val left = android.graphics.Path()
                left.moveTo(cx - s * 0.20f, baseY)
                left.lineTo(cx - s * 0.20f, height * 0.02f)
                left.lineTo(cx - s * 0.05f, baseY)
                left.close()
                canvas.drawPath(left, paint)

                val right = android.graphics.Path()
                right.moveTo(cx + s * 0.05f, baseY)
                right.lineTo(cx + s * 0.20f, height * 0.02f)
                right.lineTo(cx + s * 0.20f, baseY)
                right.close()
                canvas.drawPath(right, paint)
            }
        }
    }

    private fun drawTheme(canvas: Canvas, id: String) {
        val colors = when (id) {
            "neon_dusk" -> Color.rgb(42, 20, 54) to Color.rgb(18, 10, 28)
            "frostbite" -> Color.rgb(18, 30, 48) to Color.rgb(8, 16, 26)
            "toxic_waste" -> Color.rgb(22, 34, 16) to Color.rgb(12, 18, 10)
            "blood_moon" -> Color.rgb(48, 14, 16) to Color.rgb(20, 8, 10)
            "golden_hour" -> Color.rgb(54, 36, 14) to Color.rgb(26, 16, 10)
            "deep_space" -> Color.rgb(8, 8, 22) to Color.rgb(2, 2, 10)
            "retro_wave" -> Color.rgb(44, 14, 44) to Color.rgb(14, 8, 32)
            "volcanic" -> Color.rgb(50, 18, 10) to Color.rgb(22, 8, 6)
            "void" -> Color.rgb(4, 4, 6) to Color.BLACK
            else -> Color.rgb(26, 23, 38) to Color.rgb(14, 11, 22)
        }

        paint.shader = android.graphics.LinearGradient(
            0f,
            0f,
            0f,
            height.toFloat(),
            colors.first,
            colors.second,
            android.graphics.Shader.TileMode.CLAMP
        )

        canvas.drawRoundRect(
            RectF(2f, 2f, width - 2f, height - 2f),
            width * 0.18f,
            width * 0.18f,
            paint
        )

        paint.shader = null
    }

    private fun drawTrail(canvas: Canvas, id: String) {
        if (id == "none") return

        val colors = if (id == "rainbow") {
            intArrayOf(
                Color.rgb(255, 59, 48),
                Color.rgb(255, 149, 0),
                Color.rgb(255, 204, 0),
                Color.rgb(52, 199, 89),
                Color.rgb(0, 122, 255),
                Color.rgb(175, 82, 222)
            )
        } else {
            intArrayOf(
                when (id) {
                    "dust" -> Color.rgb(180, 150, 110)
                    "sparkle" -> Color.rgb(255, 240, 180)
                    "bubbles" -> Color.rgb(140, 200, 255)
                    "flame" -> Color.rgb(255, 120, 40)
                    "frost" -> Color.rgb(150, 220, 255)
                    "static" -> Color.rgb(0, 255, 180)
                    "void" -> Color.rgb(120, 0, 180)
                    "architect_ink" -> Color.rgb(60, 40, 80)
                    else -> Color.WHITE
                }
            )
        }

        val count = 6

        for (i in 0 until count) {
            paint.color = colors[i % colors.size]

            val progress = i.toFloat() / (count - 1)
            val x = width * (0.15f + progress * 0.70f)
            val y = height * (0.72f - progress * 0.40f)
            val radius = width * (0.04f + progress * 0.055f)

            canvas.drawCircle(x, y, radius, paint)
        }
    }
}