package com.ultrahacker.heynoob.save.model

data class GameSettings(
    val musicVolume: Float = 0.8f,
    val sfxVolume: Float = 0.9f,
    val muted: Boolean = false,
    val haptics: Boolean = true,
    val difficulty: Int = 1,
    val quality: Int = 1,
    val sensitivity: Float = 1.0f,
    val tiltEnabled: Boolean = false,
    val colorblindSafe: Boolean = false,
    val language: String = "en"
)