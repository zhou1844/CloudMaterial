package com.cloudmusic.md3.core.designsystem.theme

import android.graphics.Bitmap
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.palette.graphics.Palette

/**
 * Extracted color signature of the active album cover, driving both MD3 Dynamic Color
 * and the iOS 26 Liquid Glass ambient glow.
 */
data class AlbumPalette(
    val seed: Color = DefaultCloudRed,
    val primaryGlow: Color = Color(0xFFE53935),
    val secondaryGlow: Color = Color(0xFF5E35B1),
    val deepBackdrop: Color = Color(0xFF101116)
) {
    companion object {
        val DefaultCloudRed = Color(0xFFE63946)
        val Default = AlbumPalette()

        val PRESET_SEEDS: List<Pair<String, Long>> = listOf(
            "云音乐红" to 0xFFE63946L,
            "樱花粉" to 0xFFEC407AL,
            "极光紫" to 0xFF7E57C2L,
            "星辰靛" to 0xFF5C6BC0L,
            "晴空蓝" to 0xFF29B6F6L,
            "薄荷青" to 0xFF26A69AL,
            "森野绿" to 0xFF66BB6AL,
            "琥珀金" to 0xFFFFA726L,
            "落日橙" to 0xFFFF7043L,
            "雾霭灰" to 0xFF78909CL
        )

        fun fromSeed(seed: Color): AlbumPalette = AlbumPalette(
            seed = seed,
            primaryGlow = seed,
            secondaryGlow = lerp(seed, Color(0xFF3949AB), 0.38f),
            deepBackdrop = lerp(seed, Color(0xFF0A0B0F), 0.88f)
        )
    }
}

object DynamicColorEngine {

    /**
     * Extracts an [AlbumPalette] from a decoded cover [Bitmap] off the main thread.
     */
    fun extractFromBitmap(bitmap: Bitmap): AlbumPalette {
        val palette = Palette.from(bitmap).maximumColorCount(16).generate()
        val vibrant = palette.vibrantSwatch?.rgb?.let(::Color)
        val lightVibrant = palette.lightVibrantSwatch?.rgb?.let(::Color)
        val dominant = palette.dominantSwatch?.rgb?.let(::Color)
        val darkMuted = palette.darkMutedSwatch?.rgb?.let(::Color)
        val darkVibrant = palette.darkVibrantSwatch?.rgb?.let(::Color)

        val seed = vibrant ?: lightVibrant ?: dominant ?: AlbumPalette.DefaultCloudRed
        val secondary = darkVibrant ?: palette.mutedSwatch?.rgb?.let(::Color) ?: lerp(seed, Color(0xFF3F51B5), 0.45f)
        val backdrop = darkMuted?.let { lerp(it, Color(0xFF0B0C10), 0.55f) }
            ?: lerp(seed, Color(0xFF0A0B0F), 0.86f)

        return AlbumPalette(
            seed = seed,
            primaryGlow = vibrant ?: seed,
            secondaryGlow = secondary,
            deepBackdrop = backdrop
        )
    }

    fun buildDarkMd3Scheme(palette: AlbumPalette): ColorScheme {
        val primary = lerp(palette.seed, Color.White, 0.34f)
        val onPrimary = lerp(palette.seed, Color.Black, 0.72f)
        val primaryContainer = lerp(palette.seed, Color(0xFF1A1618), 0.58f)
        val onPrimaryContainer = lerp(palette.seed, Color.White, 0.84f)
        val secondary = lerp(palette.seed, Color(0xFFD8C2C6), 0.55f)
        val secondaryContainer = lerp(palette.seed, Color(0xFF282124), 0.62f)
        val onSecondaryContainer = lerp(palette.seed, Color.White, 0.88f)

        // Authentic Google Material Design 3 Tonal Surface Ladder (clear contrast, zero borders needed)
        val surface = lerp(palette.seed, Color(0xFF100E10), 0.93f)
        val surfaceContainerLowest = lerp(surface, Color.Black, 0.30f)
        val surfaceContainerLow = lerp(surface, lerp(palette.seed, Color.White, 0.45f), 0.08f)
        val surfaceContainer = lerp(surface, lerp(palette.seed, Color.White, 0.48f), 0.13f)
        val surfaceContainerHigh = lerp(surface, lerp(palette.seed, Color.White, 0.52f), 0.19f)
        val surfaceContainerHighest = lerp(surface, lerp(palette.seed, Color.White, 0.55f), 0.25f)

        return darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = Color(0xFF1A1517),
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = lerp(palette.primaryGlow, Color(0xFFFFC168), 0.45f),
            background = surface,
            onBackground = Color(0xFFF2ECEE),
            surface = surface,
            onSurface = Color(0xFFF2ECEE),
            surfaceVariant = surfaceContainerHigh,
            onSurfaceVariant = Color(0xFFC8BFC2),
            surfaceContainerLowest = surfaceContainerLowest,
            surfaceContainerLow = surfaceContainerLow,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = surfaceContainerHighest,
            outline = Color(0xFF6B6265),
            outlineVariant = Color(0xFF3E3639)
        )
    }

    fun buildLightMd3Scheme(palette: AlbumPalette): ColorScheme {
        val primary = lerp(palette.seed, Color(0xFF201014), 0.15f)
        val primaryContainer = lerp(palette.seed, Color.White, 0.80f)
        val secondary = lerp(palette.secondaryGlow, Color(0xFF1B1B24), 0.15f)
        val surface = lerp(palette.seed, Color(0xFFFCF8F9), 0.97f)
        val surfaceContainerLow = lerp(surface, palette.seed, 0.04f)
        val surfaceContainer = lerp(surface, palette.seed, 0.07f)
        val surfaceContainerHigh = lerp(surface, palette.seed, 0.11f)
        val surfaceContainerHighest = lerp(surface, palette.seed, 0.15f)

        return lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = primaryContainer,
            onPrimaryContainer = lerp(palette.seed, Color.Black, 0.60f),
            secondary = secondary,
            onSecondary = Color.White,
            secondaryContainer = lerp(palette.seed, Color.White, 0.84f),
            onSecondaryContainer = Color(0xFF1B1C24),
            background = surface,
            onBackground = Color(0xFF1C181A),
            surface = surface,
            onSurface = Color(0xFF1C181A),
            surfaceVariant = surfaceContainerHigh,
            onSurfaceVariant = Color(0xFF544B4E),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = surfaceContainerLow,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = surfaceContainerHighest,
            outline = Color(0xFF847A7D),
            outlineVariant = Color(0xFFD6CCCF)
        )
    }
}
