package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

data class VesperColors(
    val outgoingBubble: Color,
    val outgoingBubbleText: Color,
    val incomingBubble: Color,
    val incomingBubbleText: Color,
    val callAccept: Color,
    val callEnd: Color,
    val onlineDot: Color,
    val amberBadge: Color,
    val readTick: Color,
    val isDark: Boolean,
)

val LocalVesperColors = staticCompositionLocalOf {
    VesperColors(
        outgoingBubble = OutgoingBubbleLight,
        outgoingBubbleText = OutgoingBubbleTextLight,
        incomingBubble = IncomingBubbleLight,
        incomingBubbleText = IncomingBubbleTextLight,
        callAccept = CallAcceptGreen,
        callEnd = CallEndCoral,
        onlineDot = OnlineEmerald,
        amberBadge = AmberHighlight,
        readTick = ReadTickBlue,
        isDark = false,
    )
}

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimaryLight,
    onPrimary = EmeraldOnPrimaryLight,
    primaryContainer = EmeraldContainerLight,
    onPrimaryContainer = EmeraldOnContainerLight,
    secondary = EmeraldSecondaryLight,
    onSecondary = EmeraldOnSecondaryLight,
    secondaryContainer = EmeraldSecondaryContainerLight,
    onSecondaryContainer = EmeraldOnSecondaryContainerLight,
    background = AlabasterBgLight,
    onBackground = InkDarkLight,
    surface = SurfaceWhiteLight,
    onSurface = InkDarkLight,
    surfaceVariant = SurfaceElevatedLight,
    onSurfaceVariant = InkMutedLight,
    outline = OutlineLight,
    outlineVariant = Color(0xFFEDF0F5),
    error = CallEndCoral,
    onError = Color.White,
)

private val DarkColorScheme = darkColorScheme(
    primary = EmeraldPrimaryDark,
    onPrimary = EmeraldOnPrimaryDark,
    primaryContainer = EmeraldContainerDark,
    onPrimaryContainer = EmeraldOnContainerDark,
    secondary = EmeraldSecondaryDark,
    onSecondary = EmeraldOnSecondaryDark,
    secondaryContainer = EmeraldSecondaryContainerDark,
    onSecondaryContainer = EmeraldOnSecondaryContainerDark,
    background = ObsidianBgDark,
    onBackground = InkLightDark,
    surface = SurfaceObsidianDark,
    onSurface = InkLightDark,
    surfaceVariant = SurfaceElevatedDark,
    onSurfaceVariant = InkMutedDark,
    outline = OutlineDark,
    outlineVariant = Color(0xFF202A36),
    error = CallEndCoral,
    onError = Color.White,
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun VesperTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val vesperColors = if (darkTheme) {
        VesperColors(
            outgoingBubble = OutgoingBubbleDark,
            outgoingBubbleText = OutgoingBubbleTextDark,
            incomingBubble = IncomingBubbleDark,
            incomingBubbleText = IncomingBubbleTextDark,
            callAccept = CallAcceptGreen,
            callEnd = CallEndCoral,
            onlineDot = OnlineEmerald,
            amberBadge = AmberHighlight,
            readTick = ReadTickBlue,
            isDark = true,
        )
    } else {
        VesperColors(
            outgoingBubble = OutgoingBubbleLight,
            outgoingBubbleText = OutgoingBubbleTextLight,
            incomingBubble = IncomingBubbleLight,
            incomingBubbleText = IncomingBubbleTextLight,
            callAccept = CallAcceptGreen,
            callEnd = CallEndCoral,
            onlineDot = OnlineEmerald,
            amberBadge = AmberHighlight,
            readTick = ReadTickBlue,
            isDark = false,
        )
    }

    CompositionLocalProvider(LocalVesperColors provides vesperColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
