package com.aegisplus.starry.core.designsystem.theme

import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Starry's theme.
 *
 * @param darkTheme dark or light.
 * @param amoled pure black surfaces in dark mode.
 * @param dynamicColor use the wallpaper colors (Android 12+) instead of Starry's palette.
 */
@Composable
fun StarryTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    amoled: Boolean = false,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val useDynamic = dynamicColor && supportsDynamicColor()
    val colorScheme = when {
        useDynamic && darkTheme -> dynamicDarkColorScheme(context).let { if (amoled) it.toAmoled() else it }
        useDynamic -> dynamicLightColorScheme(context)
        else -> remember(darkTheme, amoled) { starryColorScheme(dark = darkTheme, amoled = amoled) }
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = StarryTypography,
        content = content,
    )
}

@ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
fun supportsDynamicColor(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
