package com.ultrahacker.heynoob.engine

import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * GLES2 renderer. The native C side produces an RGBA framebuffer; we copy it
 * into an Android [Bitmap] and upload via [GLUtils.texImage2D] (the most
 * driver-robust path — avoids manual glTexImage2D format/type pitfalls that
 * crash some Adreno drivers), then draw a full-screen textured quad.
 */
class RendererDelegate : GLSurfaceView.Renderer {

    private var program = 0
    private var texture = 0
    private var aPos = 0
    private var aUv = 0
    private var uTex = 0

    private var bitmap: Bitmap? = null
    private var pixelBuf: ByteBuffer? = null
    private var pixels: ByteArray = ByteArray(0)
    private var bmpW = 0
    private var bmpH = 0

    // Full-screen quad: pos.xy, uv.xy (uv flipped vertically for top-left origin)
    private val quad = floatArrayOf(
        -1f, -1f, 0f, 1f,
        1f, -1f, 1f, 1f,
        -1f, 1f, 0f, 0f,
        1f, 1f, 1f, 0f
    )
    private lateinit var quadBuf: java.nio.FloatBuffer

    private val vertexSrc = """
        attribute vec2 a_pos;
        attribute vec2 a_uv;
        varying vec2 v_uv;
        void main() {
            gl_Position = vec4(a_pos, 0.0, 1.0);
            v_uv = a_uv;
        }
    """.trimIndent()

    private val fragmentSrc = """
        precision mediump float;
        varying vec2 v_uv;
        uniform sampler2D u_tex;
        void main() { gl_FragColor = texture2D(u_tex, v_uv); }
    """.trimIndent()

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.05f, 0.03f, 0.10f, 1.0f)
        program = buildProgram(vertexSrc, fragmentSrc)
        aPos = GLES20.glGetAttribLocation(program, "a_pos")
        aUv = GLES20.glGetAttribLocation(program, "a_uv")
        uTex = GLES20.glGetUniformLocation(program, "u_tex")

        val tex = IntArray(1)
        GLES20.glGenTextures(1, tex, 0)
        texture = tex[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        quadBuf = ByteBuffer.allocateDirect(quad.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        quadBuf.put(quad).position(0)

        // Reset per-context state.
        bitmap?.recycle(); bitmap = null; bmpW = 0; bmpH = 0
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        GLES20.glViewport(0, 0, w, h)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        val fmt = GameEngine.nativeRenderFormat()
        val bpp = if (fmt[0] > 0) fmt[0] else 4
        val w = fmt[1]
        val h = fmt[2]
        if (w in 1..4096 && h in 1..4096) {
            val needed = w * h * bpp
            if (pixels.size != needed) pixels = ByteArray(needed)
            val copied = GameEngine.nativeCopyRender(pixels)
            if (copied > 0) {
                var bmp = bitmap
                if (bmp == null || bmpW != w || bmpH != h) {
                    bmp?.recycle()
                    bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bitmap = bmp
                    bmpW = w; bmpH = h
                    pixelBuf = ByteBuffer.allocateDirect(needed).order(ByteOrder.nativeOrder())
                }
                val pb = pixelBuf!!
                pb.clear()
                pb.put(pixels, 0, minOf(copied, needed))
                pb.position(0)
                bmp!!.copyPixelsFromBuffer(pb)

                GLES20.glUseProgram(program)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
                GLES20.glUniform1i(uTex, 0)

                quadBuf.position(0)
                GLES20.glEnableVertexAttribArray(aPos)
                GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 16, quadBuf)
                quadBuf.position(2)
                GLES20.glEnableVertexAttribArray(aUv)
                GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 16, quadBuf)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GLES20.glDisableVertexAttribArray(aPos)
                GLES20.glDisableVertexAttribArray(aUv)
            }
        }

        // Advance the simulation after presenting the frame.
        GameEngine.tick()
    }

    private fun buildProgram(vs: String, fs: String): Int {
        val v = compile(GLES20.GL_VERTEX_SHADER, vs)
        val f = compile(GLES20.GL_FRAGMENT_SHADER, fs)
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, v)
        GLES20.glAttachShader(p, f)
        GLES20.glLinkProgram(p)
        val status = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(p)
            GLES20.glDeleteProgram(p)
            throw IllegalStateException("Program link failed: $log")
        }
        return p
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        val status = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(s)
            GLES20.glDeleteShader(s)
            throw IllegalStateException("Shader compile failed: $log")
        }
        return s
    }
}
