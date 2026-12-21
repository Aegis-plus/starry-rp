package com.aegisplus.starry.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aegisplus.starry.core.designsystem.component.EmptyState
import com.aegisplus.starry.core.designsystem.component.StarryAvatar
import com.aegisplus.starry.core.designsystem.theme.StarryTheme
import com.aegisplus.starry.core.model.ChatPreview

@Composable
internal fun HomeRoute(
    onBrowseCharacters: () -> Unit,
    onOpenChat: (String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HomeScreen(state = state, onBrowseCharacters = onBrowseCharacters, onOpenChat = onOpenChat)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreen(
    state: HomeUiState,
    onBrowseCharacters: () -> Unit,
    onOpenChat: (String) -> Unit = {},
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.feature_home_title)) },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        when (state) {
            HomeUiState.Loading -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                CircularProgressIndicator()
            }
            is HomeUiState.Ready -> if (state.chats.isEmpty()) {
                EmptyState(
                    title = stringResource(R.string.feature_home_empty_title),
                    body = stringResource(R.string.feature_home_empty_body),
                    modifier = Modifier.padding(padding),
                    action = {
                        Button(onClick = onBrowseCharacters) {
                            Text(stringResource(R.string.feature_home_browse_characters))
                        }
                    },
                )
            } else {
                LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                    items(state.chats, key = { it.chat.id }) {
                        ChatRow(it, writing = it.chat.id in state.writing, onClick = { onOpenChat(it.chat.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatRow(preview: ChatPreview, writing: Boolean, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { StarryAvatar(preview.displayName, imagePath = preview.avatarPath) },
        supportingContent = {
            if (writing) {
                Text(stringResource(R.string.feature_home_writing), color = MaterialTheme.colorScheme.primary)
            } else {
                Text(
                    preview.lastMessage ?: preview.chat.title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    ) { Text(preview.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Preview
@Composable
private fun HomeEmptyPreview() {
    StarryTheme { HomeScreen(HomeUiState.Ready(emptyList()), onBrowseCharacters = {}) }
}

