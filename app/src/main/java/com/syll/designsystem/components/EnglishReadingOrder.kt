package com.syll.designsystem.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * iOS `englishReadingOrder()`: lays English out left to right in every app language. Needed wherever an English word or
 * sentence is built from separate views (letters, tiles, keys, words): in Arabic the rows mirror, and "qualify" would
 * read "yfilauq". A single `Text` needs nothing. Interface text inside goes back to the app's direction.
 */
@Composable
fun EnglishReadingOrder(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
}
