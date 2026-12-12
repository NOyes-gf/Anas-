package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.data.local.ThemeMode

@Immutable
data class NearChatExtendedColors(
    val chatCanvas: Color,
    val outgoingBubble: Color,
    val incomingBubble: Color,
    val wallpaperMotif: Color,
    val readTick: Color,
    val onlineDot: Color,
    val connectingDot: Color
)

val LocalNearChatColors = staticCompositionLocalOf {
    NearChatExtendedColors(
        chatCanvas = ChatCanvasLight,
        outgoingBubble = OutgoingBubbleLight,
        incomingBubble = IncomingBubbleLight,
        wallpaperMotif = WallpaperMotifLight,
        readTick = ReadTickColor,
        onlineDot = OnlineGreen,
        connectingDot = ConnectingAmber
    )
}

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimaryLight,
    onPrimary = EmeraldOnPrimaryLight,
    primaryContainer = EmeraldContainerLight,
    onPrimaryContainer = EmeraldOnContainerLight,
    secondary = MintSecondaryLight,
    onSecondary = Color.White,
    secondaryContainer = MintContainerLight,
    onSecondaryContainer = EmeraldOnContainerLight,
    tertiary = SlateTertiaryLight,
    background = BackgroundLight,
    onBackground = Color(0xFF111B21),
    surface = SurfaceLight,
    onSurface = Color(0xFF111B21),
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = Color(0xFF54656F),
    outline = OutlineLight
)

private val DarkColorScheme = darkColorScheme(
    primary = EmeraldPrimaryDark,
    onPrimary = EmeraldOnPrimaryDark,
    primaryContainer = EmeraldContainerDark,
    onPrimaryContainer = EmeraldOnContainerDark,
    secondary = MintSecondaryDark,
    onSecondary = EmeraldOnPrimaryDark,
    secondaryContainer = MintContainerDark,
    onSecondaryContainer = EmeraldOnContainerDark,
    tertiary = SlateTertiaryDark,
    background = BackgroundDark,
    onBackground = Color(0xFFE9EDEF),
    surface = SurfaceDark,
    onSurface = Color(0xFFE9EDEF),
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = Color(0xFF8696A0),
    outline = OutlineDark
)

@Composable
fun NearChatTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extended = if (darkTheme) {
        NearChatExtendedColors(
            chatCanvas = ChatCanvasDark,
            outgoingBubble = OutgoingBubbleDark,
            incomingBubble = IncomingBubbleDark,
            wallpaperMotif = WallpaperMotifDark,
            readTick = ReadTickColor,
            onlineDot = OnlineGreen,
            connectingDot = ConnectingAmber
        )
    } else {
        NearChatExtendedColors(
            chatCanvas = ChatCanvasLight,
            outgoingBubble = OutgoingBubbleLight,
            incomingBubble = IncomingBubbleLight,
            wallpaperMotif = WallpaperMotifLight,
            readTick = ReadTickColor,
            onlineDot = OnlineGreen,
            connectingDot = ConnectingAmber
        )
    }

    CompositionLocalProvider(LocalNearChatColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = NearChatTypography,
            content = content
        )
    }
}
