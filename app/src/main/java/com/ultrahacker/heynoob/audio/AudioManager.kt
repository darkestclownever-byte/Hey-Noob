package com.ultrahacker.heynoob.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager as AndroidAudioManager
import android.media.SoundPool
import android.media.MediaPlayer
import com.ultrahacker.heynoob.audio.cache.AudioCache
import com.ultrahacker.heynoob.audio.streaming.AudioStreamer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Audio facade: background music + sound effects with separate volumes,
 * streaming, and caching for downloaded asset packs.
 */
class AudioManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val sfxPool = SoundPool.Builder()
        .setMaxStreams(8)
        .setAudioAttributes(attrs)
        .build()

    private val music = MediaPlayer().apply {
        setAudioAttributes(attrs)
        isLooping = true
    }

    private val cache = AudioCache(context)
    private val streamer = AudioStreamer(context)
    private val sfxMap = ConcurrentHashMap<String, Int>()

    @Volatile var musicVolume: Float = 0.8f
    @Volatile var sfxVolume: Float = 0.9f
    @Volatile var muted: Boolean = false

    fun applyVolumes(s: AudioSettings) {
        musicVolume = s.musicVolume
        sfxVolume = s.sfxVolume
        muted = s.muted
        music.setVolume(effectiveMusicVolume(), effectiveMusicVolume())
    }

    fun effectiveMusicVolume(): Float = if (muted) 0f else musicVolume
    fun effectiveSfxVolume(): Float   = if (muted) 0f else sfxVolume

    fun loadSfx(id: String, assetPath: String) {
        if (sfxMap.containsKey(id)) return
        scope.launch {
            try {
                val afd = context.assets.openFd(assetPath)
                val sid = sfxPool.load(afd, 1)
                sfxMap[id] = sid
                afd.close()
            } catch (t: Throwable) {
                // Try streaming fallback.
                streamer.preload(id, assetPath)
            }
        }
    }

    fun playSfx(id: String, volume: Float = 1.0f, pitch: Float = 1.0f) {
        val sid = sfxMap[id] ?: return
        sfxPool.play(sid, effectiveSfxVolume() * volume, effectiveSfxVolume() * volume, 1, 0, pitch)
    }

    fun playMusic(assetPath: String, loop: Boolean = true) {
        scope.launch {
            try {
                if (music.isPlaying) music.stop()
                music.reset()
                context.assets.openFd(assetPath).use { afd ->
                    music.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    music.isLooping = loop
                    music.setVolume(effectiveMusicVolume(), effectiveMusicVolume())
                    music.prepare()
                    music.start()
                }
            } catch (t: Throwable) {
                // Network fallback for streaming music.
                streamer.streamMusic(assetPath)
            }
        }
    }

    fun stopMusic() {
        if (music.isPlaying) music.stop()
    }

    fun release() {
        sfxPool.release()
        music.release()
        streamer.shutdown()
        cache.evictAll()
    }
}

data class AudioSettings(
    val musicVolume: Float,
    val sfxVolume: Float,
    val muted: Boolean
)