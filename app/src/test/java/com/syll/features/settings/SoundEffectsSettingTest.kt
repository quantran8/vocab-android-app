package com.syll.features.settings

import com.syll.data.InMemoryKeyValueStore
import com.syll.platform.SettingsAwareSoundEffects
import com.syll.platform.SoundEffectsPlaying
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Port of iOS `SoundEffectsSettingTests`. */
class SoundEffectsSettingTest {
    private class RecordingSounds : SoundEffectsPlaying {
        val calls = mutableListOf<String>()

        override fun playCorrect() { calls += "correct" }
        override fun playWrong() { calls += "wrong" }
        override fun playClick() { calls += "click" }
        override fun prepareCues(names: List<String>) { calls += "prepare" }
        override fun playCue(name: String) { calls += "cue" }
        override fun stopCue(name: String) { calls += "stop" }
    }

    private val storage = InMemoryKeyValueStore()
    private val player = RecordingSounds()

    private fun settings() = AppSettingsStore(storage, sounds = SettingsAwareSoundEffects(player))

    private fun playEverything(sounds: SoundEffectsPlaying) {
        sounds.playCorrect()
        sounds.playWrong()
        sounds.playClick()
        sounds.prepareCues(listOf("a"))
        sounds.playCue("a")
    }

    @Test
    fun soundEffectsAreOnByDefault() {
        val settings = settings()
        assertTrue(settings.soundEffectsEnabled)
        playEverything(settings.sounds)
        assertEquals(listOf("correct", "wrong", "click", "prepare", "cue"), player.calls)
    }

    @Test
    fun turningThemOffSilencesEveryEffectAtOnceAndBackOnRestoresThem() {
        val settings = settings()
        settings.soundEffectsEnabled = false
        playEverything(settings.sounds)
        assertEquals(emptyList<String>(), player.calls)

        settings.soundEffectsEnabled = true
        settings.sounds.playClick()
        assertEquals(listOf("click"), player.calls)
    }

    @Test
    fun theChoiceSurvivesARelaunchAndLeavesHapticsAlone() {
        settings().soundEffectsEnabled = false

        val relaunched = settings()
        assertFalse(relaunched.soundEffectsEnabled)
        assertTrue(relaunched.hapticsEnabled)
        playEverything(relaunched.sounds)
        assertEquals(emptyList<String>(), player.calls)
    }
}
