package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme =
  darkColorScheme(
    primary = IlmoraGoldWarm,
    onPrimary = IlmoraEmeraldDeep,
    secondary = IlmoraEmeraldMid,
    onSecondary = IlmoraWhite,
    tertiary = IlmoraEmerald,
    background = IlmoraDarkBg,
    onBackground = IlmoraWhite,
    surface = IlmoraDarkSurface,
    onSurface = IlmoraWhite,
    surfaceVariant = IlmoraEmeraldDeep,
    onSurfaceVariant = ColorTokens.DarkMutedText,
    outline = IlmoraEmeraldMid,
    error = IlmoraErrorRed,
  )

private val LightColorScheme =
  lightColorScheme(
    primary = IlmoraEmerald,
    onPrimary = IlmoraWhite,
    secondary = IlmoraAmber,
    onSecondary = IlmoraWhite,
    tertiary = IlmoraEmeraldMid,
    background = IlmoraIvoryBg,
    onBackground = IlmoraSlateText,
    surface = IlmoraWhite,
    onSurface = IlmoraSlateText,
    surfaceVariant = IlmoraIvoryBg,
    onSurfaceVariant = IlmoraMutedText,
    outline = IlmoraBorderSoft,
    error = IlmoraErrorRed,
  )

private object ColorTokens {
  val DarkMutedText = androidx.compose.ui.graphics.Color(0xFFD1DBD4)
}

@Composable
fun IlmoraTheme(
  darkTheme: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
}
