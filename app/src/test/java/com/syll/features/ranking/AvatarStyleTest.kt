package com.syll.features.ranking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AvatarStyleTest {
    @Test
    fun everyKeyHasItsOwnPattern() {
        assertEquals(24, AvatarStyle.byKey.size)
        assertEquals(24, AvatarStyle.byKey.values.map { it.drawable }.toSet().size)
        assertNull(AvatarStyle.byKey["from_a_newer_server"])
    }
}
