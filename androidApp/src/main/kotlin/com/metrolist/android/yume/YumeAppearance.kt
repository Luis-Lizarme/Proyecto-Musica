package com.metrolist.android.yume

import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

internal val YumeBackground = Color(0xFF0B0D19)
internal val YumePanel = Color(0xFF121625)
internal val YumePanelRaised = Color(0xFF1A1A30)
internal val YumeText = Color(0xFFF7F4FF)
internal val YumeMuted = Color(0xFFA7A6BC)
internal val YumePink = Color(0xFFFF65CE)
internal val YumePurple = Color(0xFFA77AFF)
internal val YumeMiniPlayerGradient = listOf(Color(0xFF30243E), Color(0xFF1C1C30))
internal val LocalYumePalette = staticCompositionLocalOf { false }

internal val YumeDarkColors =
    darkColorScheme(
        primary = YumePink,
        onPrimary = Color(0xFF35102B),
        primaryContainer = Color(0xFF56314E),
        onPrimaryContainer = YumeText,
        secondary = YumePurple,
        onSecondary = Color(0xFF24163E),
        secondaryContainer = Color(0xFF30243E),
        onSecondaryContainer = YumeText,
        tertiary = Color(0xFFFF9CDD),
        background = YumeBackground,
        surface = YumeBackground,
        onBackground = YumeText,
        onSurface = YumeText,
        surfaceVariant = YumePanelRaised,
        onSurfaceVariant = YumeMuted,
        surfaceContainerLowest = Color(0xFF0A0C15),
        surfaceContainerLow = YumePanel,
        surfaceContainer = YumePanelRaised,
        surfaceContainerHigh = Color(0xFF24263C),
        surfaceContainerHighest = Color(0xFF30243E),
        outline = YumeMuted,
        outlineVariant = Color(0xFF39354E),
    )
