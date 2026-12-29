package com.chandradev.interval

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

internal enum class Appearance { System, Light, Dark }

internal data class ColorChoices(
    val dark: Color = Color(0xffffed00), val light: Color = dark,
    val separate: Boolean = false, val movie: Color = Color(0xff0699ff), val show: Color = Color(0xffff3566)
) {
    fun theme(night: Boolean) = if (night || !separate) dark else light

    fun changeTheme(night: Boolean, color: Color): ColorChoices = when {
        !separate -> copy(light = color, dark = color)
        night -> copy(dark = color)
        else -> copy(light = color)
    }

    fun split(enabled: Boolean, night: Boolean): ColorChoices {
        val current = theme(night)
        return if (enabled) copy(separate = true) else copy(separate = false, dark = current, light = current)
    }
}

internal val LocalLiquidGlass = compositionLocalOf { false }
internal val LocalCoverBorders = compositionLocalOf { false }
internal val LocalMediaColors = compositionLocalOf { ColorChoices() }
internal val LocalAccent = compositionLocalOf { Color(0xffffed00) }
internal val LocalNight = staticCompositionLocalOf { true }
internal val pageColor: Color @Composable get() = if (LocalNight.current) Color.Black else Color(0xfff3f3f8)
internal val pageText: Color @Composable get() = if (LocalNight.current) Color.White else Color(0xff17171a)
internal val pageMuted: Color @Composable get() = if (LocalNight.current) Color(0xff99999f) else Color(0xff676770)
internal val cardColor: Color @Composable get() = if (LocalNight.current) Color(0xff1d1d1f) else Color.White
internal val accentText: Color @Composable get() = if (LocalNight.current) sun else MaterialTheme.colorScheme.primary

@Composable
internal fun IntervalTheme(library: Library, content: @Composable () -> Unit) {
    val night = when (library.appearance) {
        Appearance.System -> isSystemInDarkTheme()
        Appearance.Light -> false
        Appearance.Dark -> true
    }
    val selection = library.colorChoices
    val accent = selection.theme(night)
    val bright = if (accent.luminance() < .16f) lerp(accent, Color.White, .51f) else accent
    val deep = if (accent.luminance() > .24f) lerp(accent, Color.Black, .58f) else accent
    val colors = if (night) darkColorScheme(primary = bright, background = ink, surface = ink, onSurface = Color.White)
        else lightColorScheme(primary = deep, background = Color(0xfff3f3f8), surface = Color.White)
    CompositionLocalProvider(LocalLiquidGlass provides library.misc.liquid,
        LocalPosterStyle provides library.posters, LocalCoverBorders provides library.misc.coverBorders, LocalNight provides night, LocalAccent provides bright, LocalMediaColors provides selection) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}
