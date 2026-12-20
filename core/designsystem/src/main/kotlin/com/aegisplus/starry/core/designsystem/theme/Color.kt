package com.aegisplus.starry.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.materialkolor.dynamiccolor.MaterialDynamicColors
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.DynamicScheme
import com.materialkolor.scheme.SchemeTonalSpot

/** Night indigo: Starry's primary seed. */
const val STARRY_SEED_INDIGO: Int = 0xFF4F5BD5.toInt()

/** Star gold: used for the tertiary roles. */
const val STARRY_SEED_GOLD: Int = 0xFFF4C542.toInt()

/**
 * Builds a Material 3 color scheme from Starry's two seeds.
 * Primary/secondary/neutral come from the indigo seed (Tonal Spot);
 * tertiary roles are taken from a gold-seeded scheme so stars stay gold.
 */
fun starryColorScheme(
    dark: Boolean,
    amoled: Boolean = false,
    seed: Int = STARRY_SEED_INDIGO,
    accentSeed: Int = STARRY_SEED_GOLD,
): ColorScheme {
    val base = SchemeTonalSpot(Hct.fromInt(seed), dark, 0.0)
    val accent = SchemeTonalSpot(Hct.fromInt(accentSeed), dark, 0.0)
    val c = MaterialDynamicColors()
    fun DynamicScheme.get(role: (MaterialDynamicColors) -> com.materialkolor.dynamiccolor.DynamicColor) =
        Color(role(c).getArgb(this))

    val scheme = if (dark) darkColorScheme() else lightColorScheme()
    val result = scheme.copy(
        primary = base.get { it.primary() },
        onPrimary = base.get { it.onPrimary() },
        primaryContainer = base.get { it.primaryContainer() },
        onPrimaryContainer = base.get { it.onPrimaryContainer() },
        inversePrimary = base.get { it.inversePrimary() },
        secondary = base.get { it.secondary() },
        onSecondary = base.get { it.onSecondary() },
        secondaryContainer = base.get { it.secondaryContainer() },
        onSecondaryContainer = base.get { it.onSecondaryContainer() },
        tertiary = accent.get { it.primary() },
        onTertiary = accent.get { it.onPrimary() },
        tertiaryContainer = accent.get { it.primaryContainer() },
        onTertiaryContainer = accent.get { it.onPrimaryContainer() },
        background = base.get { it.background() },
        onBackground = base.get { it.onBackground() },
        surface = base.get { it.surface() },
        onSurface = base.get { it.onSurface() },
        surfaceVariant = base.get { it.surfaceVariant() },
        onSurfaceVariant = base.get { it.onSurfaceVariant() },
        surfaceTint = base.get { it.surfaceTint() },
        inverseSurface = base.get { it.inverseSurface() },
        inverseOnSurface = base.get { it.inverseOnSurface() },
        error = base.get { it.error() },
        onError = base.get { it.onError() },
        errorContainer = base.get { it.errorContainer() },
        onErrorContainer = base.get { it.onErrorContainer() },
        outline = base.get { it.outline() },
        outlineVariant = base.get { it.outlineVariant() },
        scrim = base.get { it.scrim() },
        surfaceBright = base.get { it.surfaceBright() },
        surfaceDim = base.get { it.surfaceDim() },
        surfaceContainer = base.get { it.surfaceContainer() },
        surfaceContainerHigh = base.get { it.surfaceContainerHigh() },
        surfaceContainerHighest = base.get { it.surfaceContainerHighest() },
        surfaceContainerLow = base.get { it.surfaceContainerLow() },
        surfaceContainerLowest = base.get { it.surfaceContainerLowest() },
    )
    return if (dark && amoled) result.toAmoled() else result
}

/** Pure black backgrounds for OLED screens; containers stay slightly lifted for contrast. */
fun ColorScheme.toAmoled(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0B0B10),
    surfaceContainer = Color(0xFF111118),
)
