package com.aegisplus.starry.feature.connections

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aegisplus.starry.core.designsystem.component.EmptyState
import com.aegisplus.starry.core.designsystem.theme.StarryTheme
import com.aegisplus.starry.core.model.ApiProvider
import com.aegisplus.starry.core.model.ConnectionProfile

@Composable
internal fun ConnectionsRoute(
    onOpenEditor: (String?) -> Unit,
    onBack: () -> Unit,
    viewModel: ConnectionsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ConnectionsScreen(
        state = state ?: ConnectionsUiState(emptyList(), null),
        onOpenEditor = onOpenEditor,
        onSetActive = viewModel::setActive,
        onBack = onBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConnectionsScreen(
    state: ConnectionsUiState,
    onOpenEditor: (String?) -> Unit,
    onSetActive: (String) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.feature_connections_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.feature_connections_back))
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onOpenEditor(null) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.feature_connections_add)) },
            )
        },
    ) { padding ->
        if (state.profiles.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.feature_connections_empty_title),
                body = stringResource(R.string.feature_connections_empty_body),
                icon = Icons.Outlined.Hub,
                modifier = Modifier.padding(padding),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(bottom = 88.dp),
            ) {
                items(state.profiles, key = { it.id }) { profile ->
                    ListItem(
                        modifier = Modifier.clickable { onOpenEditor(profile.id) },
                        leadingContent = {
                            RadioButton(selected = profile.id == state.activeId, onClick = { onSetActive(profile.id) })
                        },
                        supportingContent = {
                            Text(listOf(profile.provider.label(), profile.model).filter { it.isNotBlank() }.joinToString(" · "))
                        },
                    ) { Text(profile.name.ifBlank { profile.provider.label() }) }
                }
            }
        }
    }
}

/** Display name of a provider (brand names are not translated). */
internal fun ApiProvider.label(): String = when (this) {
    ApiProvider.OpenAI -> "OpenAI"
    ApiProvider.OpenRouter -> "OpenRouter"
    ApiProvider.DeepSeek -> "DeepSeek"
    ApiProvider.Groq -> "Groq"
    ApiProvider.XAi -> "xAI"
    ApiProvider.Mistral -> "Mistral AI"
    ApiProvider.CustomOpenAI -> "Custom (OpenAI-compatible)"
    ApiProvider.Claude -> "Claude"
    ApiProvider.Gemini -> "Google AI Studio"
    ApiProvider.KoboldCpp -> "KoboldCpp"
    ApiProvider.LlamaCpp -> "llama.cpp"
    ApiProvider.Ollama -> "Ollama"
    ApiProvider.Ooba -> "Text Generation WebUI"
    ApiProvider.Tabby -> "TabbyAPI"
}

@Preview
@Composable
private fun ConnectionsScreenPreview() {
    StarryTheme {
        ConnectionsScreen(
            state = ConnectionsUiState(
                profiles = listOf(
                    ConnectionProfile("1", "OpenRouter", ApiProvider.OpenRouter, model = "some/model"),
                    ConnectionProfile("2", "Home PC", ApiProvider.KoboldCpp),
                ),
                activeId = "1",
            ),
            onOpenEditor = {},
            onSetActive = {},
            onBack = {},
        )
    }
}
