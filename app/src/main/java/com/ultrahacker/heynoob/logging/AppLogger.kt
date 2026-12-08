package com.ultrahacker.heynoob.logging

import android.util.Log
import com.ultrahacker.heynoob.BuildConfig

object AppLogger {
    private const val TAG = "HeyNoob"

    fun d(message: String, throwable: Throwable? = null) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, message, throwable)
        }
    }

    fun i(message: String, throwable: Throwable? = null) {
        Log.i(TAG, message, throwable)
    }

    fun w(message: String, throwable: Throwable? = null) {
        Log.w(TAG, message, throwable)
    }

    fun e(message: String, throwable: Throwable? = null) {
        Log.e(TAG, message, throwable)
    }

    fun event(scope: String, message: String, throwable: Throwable? = null) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "[$scope] $message", throwable)
        } else {
            Log.i(TAG, "[$scope] $message", throwable)
        }
    }
}
