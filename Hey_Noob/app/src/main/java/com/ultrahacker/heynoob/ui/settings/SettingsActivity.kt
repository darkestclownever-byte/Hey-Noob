package com.ultrahacker.heynoob.ui.settings

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.ultrahacker.heynoob.HeyNoobApp
import com.ultrahacker.heynoob.databinding.ActivitySettingsBinding
import com.ultrahacker.heynoob.engine.GameEngine

/**
 * Settings screen: audio (music/sfx/mute), gameplay (haptics, difficulty),
 * graphics quality. Writes straight through to the encrypted [SaveSystem].
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val app = application as HeyNoobApp
        val saves = app.saves
        val settings = saves.settings()

        binding.btnBack.setOnClickListener { finish() }

        binding.musicSlider.value = settings.musicVolume
        binding.sfxSlider.value = settings.sfxVolume
        binding.muteSwitch.isChecked = settings.muted
        binding.hapticsSwitch.isChecked = settings.haptics

        binding.musicSlider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                saves.setMusic(value)
                app.audio.applyVolumes(saves.audio())
            }
        }
        binding.sfxSlider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                saves.setSfx(value)
                app.audio.applyVolumes(saves.audio())
                app.audio.playSfx("ui_tick")
            }
        }
        binding.muteSwitch.setOnCheckedChangeListener { _, checked ->
            saves.setMute(checked)
            app.audio.applyVolumes(saves.audio())
        }
        binding.hapticsSwitch.setOnCheckedChangeListener { _, checked ->
            saves.setHaptics(checked)
        }

        // Sensitivity
        binding.sensitivitySlider.value = settings.sensitivity.coerceIn(0.5f, 2.0f)
        binding.sensitivitySlider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                saves.setSensitivity(value)
                GameEngine.applySensitivity(value)
            }
        }

        // Difficulty selection
        when (settings.difficulty) {
            0 -> binding.difficultyGroup.check(binding.diffEasy.id)
            2 -> binding.difficultyGroup.check(binding.diffHard.id)
            else -> binding.difficultyGroup.check(binding.diffNormal.id)
        }
        binding.difficultyGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            saves.setDifficulty(when (checkedId) {
                binding.diffEasy.id -> 0
                binding.diffHard.id -> 2
                else -> 1
            })
        }
        // Quality selection
        when (settings.quality) {
            0 -> binding.qualityGroup.check(binding.qLow.id)
            2 -> binding.qualityGroup.check(binding.qHigh.id)
            else -> binding.qualityGroup.check(binding.qMed.id)
        }
        binding.qualityGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            saves.setQuality(when (checkedId) {
                binding.qLow.id -> 0
                binding.qHigh.id -> 2
                else -> 1
            })
        }

        binding.btnResetDefaults.setOnClickListener {
            val defaults = com.ultrahacker.heynoob.save.model.GameSettings()
            saves.setMusic(defaults.musicVolume)
            saves.setSfx(defaults.sfxVolume)
            saves.setMute(defaults.muted)
            saves.setHaptics(defaults.haptics)
            saves.setSensitivity(defaults.sensitivity)
            saves.setDifficulty(defaults.difficulty)
            saves.setQuality(defaults.quality)
            app.audio.applyVolumes(saves.audio())
            GameEngine.applySensitivity(defaults.sensitivity)

            binding.musicSlider.value = defaults.musicVolume
            binding.sfxSlider.value = defaults.sfxVolume
            binding.muteSwitch.isChecked = defaults.muted
            binding.hapticsSwitch.isChecked = defaults.haptics
            binding.sensitivitySlider.value = defaults.sensitivity.coerceIn(0.5f, 2.0f)
            binding.difficultyGroup.check(binding.diffNormal.id)
            binding.qualityGroup.check(binding.qMed.id)
        }
    }
}