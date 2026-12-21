package com.aegisplus.starry.feature.library

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.aegisplus.starry.core.designsystem.theme.StarryTheme

private data class LibrarySection(
    val icon: ImageVector,
    @param:StringRes val title: Int,
    @param:StringRes val body: Int,
    /** Phase it arrives in; null = available now. */
    val phase: String?,
    val target: LibraryTarget? = null,
)

private enum class LibraryTarget { Personas, Connections }

private val sections = listOf(
    LibrarySection(Icons.Outlined.AutoStories, R.string.feature_library_world_info, R.string.feature_library_world_info_body, "F2"),
    LibrarySection(Icons.Outlined.Face, R.string.feature_library_personas, R.string.feature_library_personas_body, null, LibraryTarget.Personas),
    LibrarySection(Icons.Outlined.Tune, R.string.feature_library_presets, R.string.feature_library_presets_body, null, LibraryTarget.Connections),
    LibrarySection(Icons.Outlined.FindReplace, R.string.feature_library_regex, R.string.feature_library_regex_body, "F3"),
    LibrarySection(Icons.Outlined.Bolt, R.string.feature_library_quick_replies, R.string.feature_library_quick_replies_body, "F3"),
)

/** Library hub. Sections open their own screens as each phase lands. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryScreen(onOpenPersonas: () -> Unit, onOpenConnections: () -> Unit) {
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = { TopAppBar(title = { Text(stringResource(R.string.feature_library_title)) }) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            items(sections, key = { it.title }) { section ->
                val onClick = when (section.target) {
                    LibraryTarget.Personas -> onOpenPersonas
                    LibraryTarget.Connections -> onOpenConnections
                    null -> null
                }
                ListItem(
                    modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
                    leadingContent = { Icon(section.icon, contentDescription = null) },
                    supportingContent = {
                        Text(stringResource(section.body))
                    },
                    trailingContent = section.phase?.let { phase ->
                        {
                            Text(
                                stringResource(R.string.feature_library_coming, phase),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    },
                ) { Text(stringResource(section.title)) }
            }
        }
    }
}

@Preview
@Composable
private fun LibraryPreview() {
    StarryTheme { LibraryScreen({}, {}) }
}
