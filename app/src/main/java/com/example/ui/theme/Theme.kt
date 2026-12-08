package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme =
  darkColorScheme(
    primary = IlmoraGold,
    onPrimary = IlmoraNavyDeep,
    secondary = IlmoraGoldWarm,
    onSecondary = IlmoraNavyDeep,
    tertiary = IlmoraNavyMid,
    background = IlmoraDarkBg,
    onBackground = IlmoraWhite,
    surface = IlmoraDarkSurface,
    onSurface = IlmoraWhite,
    surfaceVariant = IlmoraNavyMid,
    onSurfaceVariant = ColorTokens.DarkMutedText,
    error = IlmoraErrorRed,
  )

private val LightColorScheme =
  lightColorScheme(
    primary = IlmoraNavy,
    onPrimary = IlmoraWhite,
    secondary = IlmoraGold,
    onSecondary = IlmoraNavyDeep,
    tertiary = IlmoraNavyMid,
    background = IlmoraLightGrey,
    onBackground = IlmoraSlateText,
    surface = IlmoraWhite,
    onSurface = IlmoraSlateText,
    surfaceVariant = IlmoraLightGrey,
    onSurfaceVariant = IlmoraMutedText,
    error = IlmoraErrorRed,
  )

private object ColorTokens {
  val DarkMutedText = androidx.compose.ui.graphics.Color(0xFFCBD5E1)
}

@Composable
fun IlmoraTheme(
  darkTheme: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
}
