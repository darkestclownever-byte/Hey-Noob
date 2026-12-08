package com.ultrahacker.heynoob.save.cloud

import com.ultrahacker.heynoob.save.model.PlayerProgress

/**
 * Cloud save contract. The default [NoOpCloudSave] keeps everything local; a
 * real provider (Play Games Saved Games, your own backend) implements push/pull
 * and conflict resolution.
 */
interface CloudSaveProvider {
    suspend fun isAvailable(): Boolean
    suspend fun push(progress: PlayerProgress): Boolean
    suspend fun pull(): PlayerProgress?

    /** Merge strategy when local and cloud diverge. Default: keep furthest. */
    fun resolve(local: PlayerProgress, cloud: PlayerProgress): PlayerProgress =
        if (cloud.furthestLevel >= local.furthestLevel) cloud else local

    companion object {
        fun default(): CloudSaveProvider = NoOpCloudSave()
    }
}

class NoOpCloudSave : CloudSaveProvider {
    override suspend fun isAvailable() = false
    override suspend fun push(progress: PlayerProgress) = false
    override suspend fun pull(): PlayerProgress? = null
}