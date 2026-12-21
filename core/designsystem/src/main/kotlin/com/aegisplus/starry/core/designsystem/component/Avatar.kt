package com.aegisplus.starry.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.aegisplus.starry.core.designsystem.theme.StarryTheme
import java.io.File

/**
 * Avatar: the image at [imagePath] (a local file, loaded with Coil) or, when there is none or it
 * fails to load, the name's initial on a container color picked from the name.
 * Circular by default; pass [shape] for e.g. rounded rectangles on character cards.
 */
@Composable
fun StarryAvatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    imagePath: String? = null,
    shape: Shape = CircleShape,
) {
    val colors = MaterialTheme.colorScheme
    val palette = listOf(
        colors.primaryContainer to colors.onPrimaryContainer,
        colors.secondaryContainer to colors.onSecondaryContainer,
        colors.tertiaryContainer to colors.onTertiaryContainer,
    )
    val (bg, fg) = palette[(name.hashCode() and Int.MAX_VALUE) % palette.size]
    var failed by remember(imagePath) { mutableStateOf(false) }
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(bg)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        if (imagePath == null || failed) {
            Text(
                text = name.trim().firstOrNull()?.uppercase() ?: "?",
                color = fg,
                style = if (size >= 56.dp) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
            )
        } else {
            // A File model makes Coil add the file's last-modified time to the cache key,
            // so a replaced avatar at the same path shows up immediately.
            AsyncImage(
                model = File(imagePath),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = { failed = true },
            )
        }
    }
}

@Preview
@Composable
private fun StarryAvatarPreview() {
    StarryTheme { StarryAvatar(name = "Mira", size = 72.dp) }
}
