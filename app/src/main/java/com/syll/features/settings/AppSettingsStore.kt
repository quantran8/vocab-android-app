package com.syll.features.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.os.LocaleListCompat
import com.syll.data.KeyValueStore
import com.syll.domain.AppLanguage
import com.syll.platform.NoOpFeedback
import com.syll.platform.SettingsAwareFeedback
import com.syll.platform.SettingsAwareSoundEffects
import com.syll.platform.SilentSoundEffects

/**
 * iOS `AppSettingsStore` (language, reduce motion, haptics, sound effects). Main-thread only, like the iOS
 * `@MainActor` stores; Compose reads its snapshot state directly.
 *
 * The display language is Android's per-app language: AppCompat stores it and recreates the activity, which
 * also flips the layout direction for Arabic. Until one is picked it follows the device (iOS `AppLanguage.device`).
 */
class AppSettingsStore(
    private val storage: KeyValueStore,
    /** Every haptic goes through this, so the Settings switch silences them all (iOS `settings.feedback`). */
    val feedback: SettingsAwareFeedback = SettingsAwareFeedback(NoOpFeedback),
    /** Every sound effect goes through this (iOS `settings.sounds`). */
    val sounds: SettingsAwareSoundEffects = SettingsAwareSoundEffects(SilentSoundEffects),
) {
    private var reduceMotionState by mutableStateOf(storage.getBoolean(KEY_REDUCE_MOTION))
    private var hapticsEnabledState by mutableStateOf(storage.getBoolean(KEY_HAPTICS, default = true))
    private var soundEffectsEnabledState by mutableStateOf(storage.getBoolean(KEY_SOUND_EFFECTS, default = true))

    /** Saved as soon as it changes, like the iOS `didSet`. */
    var reduceMotion: Boolean
        get() = reduceMotionState
        set(value) {
            reduceMotionState = value
            storage.putBoolean(KEY_REDUCE_MOTION, value)
        }

    var hapticsEnabled: Boolean
        get() = hapticsEnabledState
        set(value) {
            hapticsEnabledState = value
            storage.putBoolean(KEY_HAPTICS, value)
            feedback.isEnabled = value
        }

    var soundEffectsEnabled: Boolean
        get() = soundEffectsEnabledState
        set(value) {
            soundEffectsEnabledState = value
            storage.putBoolean(KEY_SOUND_EFFECTS, value)
            sounds.isEnabled = value
        }

    init {
        feedback.isEnabled = hapticsEnabledState
        sounds.isEnabled = soundEffectsEnabledState
    }

    val language: AppLanguage
        get() {
            val chosen = AppCompatDelegate.getApplicationLocales()
            val tags = if (chosen.isEmpty) LocaleListCompat.getDefault().toTags() else chosen.toTags()
            return AppLanguage.fromPreferred(tags)
        }

    fun setLanguage(language: AppLanguage) {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language.tag))
    }

    private fun LocaleListCompat.toTags(): List<String> = (0 until size()).mapNotNull { get(it)?.toLanguageTag() }

    private companion object {
        const val KEY_REDUCE_MOTION = "reduceMotion"
        const val KEY_HAPTICS = "hapticsEnabled"
        const val KEY_SOUND_EFFECTS = "soundEffectsEnabled"
    }
}
