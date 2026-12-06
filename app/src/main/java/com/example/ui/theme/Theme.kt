package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme =
  darkColorScheme(
    primary = IlmoraOrange,
    onPrimary = IlmoraSlateText,
    secondary = IlmoraRoyalBlue,
    onSecondary = IlmoraWhite,
    background = IlmoraRoyalBlueDark,
    onBackground = IlmoraWhite,
    surface = IlmoraRoyalBlueDark,
    onSurface = IlmoraWhite,
    error = IlmoraErrorRed,
  )

private val LightColorScheme =
  lightColorScheme(
    primary = IlmoraRoyalBlue,
    onPrimary = IlmoraWhite,
    secondary = IlmoraOrange,
    onSecondary = IlmoraWhite,
    background = IlmoraLightGrey,
    onBackground = IlmoraSlateText,
    surface = IlmoraWhite,
    onSurface = IlmoraSlateText,
    surfaceVariant = IlmoraLightGrey,
    onSurfaceVariant = IlmoraMutedText,
    error = IlmoraErrorRed,
  )

@Composable
fun IlmoraTheme(
  darkTheme: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
}
