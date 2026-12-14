package com.storystream.v2.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

private val Default = Typography()

/** Serif headings over sans-serif body text, for an editorial feel without bundling fonts. */
private fun TextStyle.editorial() = copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold)

internal val StoryStreamTypography = Typography(
    displayLarge = Default.displayLarge.editorial(),
    displayMedium = Default.displayMedium.editorial(),
    displaySmall = Default.displaySmall.editorial(),
    headlineLarge = Default.headlineLarge.editorial(),
    headlineMedium = Default.headlineMedium.editorial(),
    headlineSmall = Default.headlineSmall.editorial(),
    titleLarge = Default.titleLarge.editorial(),
)
