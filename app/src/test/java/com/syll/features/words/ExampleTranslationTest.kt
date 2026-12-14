package com.syll.features.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Port of iOS `ExampleTranslationTests`. */
class ExampleTranslationTest {
    private val sentence = "Please contact us by email."

    @Test
    fun showsARealTranslation() {
        assertEquals("Hãy liên hệ với chúng tôi qua email.", shownTranslation("Hãy liên hệ với chúng tôi qua email.", sentence))
    }

    @Test
    fun hidesATranslationThatRepeatsTheSentence() {
        assertNull(shownTranslation(sentence, sentence))
        assertNull(shownTranslation(" please contact us by email.\n", sentence))
    }

    @Test
    fun hidesAMissingTranslation() {
        assertNull(shownTranslation(null, sentence))
        assertNull(shownTranslation("  ", sentence))
    }
}
