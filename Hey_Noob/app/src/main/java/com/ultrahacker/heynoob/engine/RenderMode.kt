package com.ultrahacker.heynoob.engine

/**
 * Rendering backend for [GameSurfaceView].
 *  - HARDWARE_GL: GLES3 renderer (default).
 *  - SOFTWARE: Canvas fallback for ultra-low-end devices.
 */
enum class RenderMode { SOFTWARE, HARDWARE_GL }