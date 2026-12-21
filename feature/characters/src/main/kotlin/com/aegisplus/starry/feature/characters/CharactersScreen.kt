package com.aegisplus.starry.feature.characters

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aegisplus.starry.core.designsystem.component.EmptyState
import com.aegisplus.starry.core.designsystem.component.StarryAvatar
import com.aegisplus.starry.core.designsystem.theme.StarryTheme
import com.aegisplus.starry.core.model.Character
import java.time.Instant
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import kotlinx.coroutines.launch
import java.io.IOException

@Composable
internal fun CharactersRoute(
    onOpenCharacter: (String) -> Unit,
    onStartChat: (String) -> Unit,
    viewModel: CharactersViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val importing by viewModel.importing.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { uri ->
            scope.launch {
                try {
                    val doc = DocumentFiles.read(context, uri)
                    viewModel.import(doc.bytes, doc.name)
                } catch (e: IOException) {
                    viewModel.importReadFailed(uri.lastPathSegment, e.message)
                } catch (e: SecurityException) {
                    viewModel.importReadFailed(uri.lastPathSegment, e.message)
                }
            }
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is CharactersEvent.Imported -> {
                    val result = snackbar.showSnackbar(
                        message = resources.getString(R.string.feature_characters_imported, event.character.name),
                        actionLabel = resources.getString(R.string.feature_characters_chat),
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) onStartChat(event.character.id)
                }
                is CharactersEvent.ImportFailed -> snackbar.showSnackbar(
                    resources.getString(R.string.feature_characters_import_failed, event.fileName ?: "?") +
                        (event.reason?.let { "\n$it" } ?: ""),
                    duration = SnackbarDuration.Long,
                )
                is CharactersEvent.Created -> onOpenCharacter(event.character.id)
            }
        }
    }
    CharactersScreen(
        state = state,
        importing = importing,
        snackbar = snackbar,
        onCreate = viewModel::create,
        onImport = { importLauncher.launch(DocumentFiles.CARD_MIME_TYPES) },
        onOpen = { onOpenCharacter(it.id) },
        onToggleFavorite = viewModel::toggleFavorite,
        onDelete = viewModel::delete,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CharactersScreen(
    state: CharactersUiState,
    onCreate: (String) -> Unit,
    onImport: () -> Unit,
    onOpen: (Character) -> Unit,
    importing: Boolean = false,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    onToggleFavorite: (Character) -> Unit,
    onDelete: (Character) -> Unit,
) {
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var pendingDelete by rememberSaveable { mutableStateOf<String?>(null) }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.feature_characters_title)) },
                actions = {
                    if (importing) {
                        CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
                    } else {
                        IconButton(onClick = onImport) {
                            Icon(Icons.Outlined.FileDownload, stringResource(R.string.feature_characters_import))
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreate = true },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.feature_characters_new)) },
            )
        },
    ) { padding ->
        when (state) {
            CharactersUiState.Loading -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                CircularProgressIndicator()
            }
            is CharactersUiState.Ready -> if (state.characters.isEmpty()) {
                EmptyState(
                    title = stringResource(R.string.feature_characters_empty_title),
                    body = stringResource(R.string.feature_characters_empty_body),
                    icon = Icons.Outlined.PersonOutline,
                    modifier = Modifier.padding(padding),
                    action = {
                        TextButton(onClick = onImport) { Text(stringResource(R.string.feature_characters_import)) }
                    },
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 152.dp),
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.characters, key = { it.id }) { character ->
                        CharacterCard(
                            character = character,
                            onClick = { onOpen(character) },
                            onToggleFavorite = { onToggleFavorite(character) },
                            onLongPress = { pendingDelete = character.id },
                        )
                    }
                }
            }
        }
    }

    if (showCreate) {
        CreateCharacterDialog(
            onDismiss = { showCreate = false },
            onCreate = { name ->
                onCreate(name)
                showCreate = false
            },
        )
    }

    val toDelete = (state as? CharactersUiState.Ready)?.characters?.firstOrNull { it.id == pendingDelete }
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.feature_characters_delete_title, toDelete.name)) },
            text = { Text(stringResource(R.string.feature_characters_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(toDelete)
                    pendingDelete = null
                }) { Text(stringResource(R.string.feature_characters_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CharacterCard(
    character: Character,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onLongPress: () -> Unit,
) {
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongPress),
    ) {
        Box {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StarryAvatar(character.name, size = 72.dp, imagePath = character.avatarPath)
                Text(
                    character.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
            IconButton(onClick = onToggleFavorite, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(
                    imageVector = if (character.favorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = stringResource(
                        if (character.favorite) R.string.feature_characters_unfavorite else R.string.feature_characters_favorite,
                    ),
                    tint = if (character.favorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CreateCharacterDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.feature_characters_new_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.feature_characters_name)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.feature_characters_create))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Preview
@Composable
private fun CharactersPreview() {
    val now = Instant.EPOCH
    StarryTheme {
        CharactersScreen(
            state = CharactersUiState.Ready(
                listOf(
                    Character(id = "1", name = "Seraphina", favorite = true, createdAt = now, updatedAt = now),
                    Character(id = "2", name = "Eldoria", createdAt = now, updatedAt = now),
                ),
            ),
            onCreate = {}, onImport = {}, onOpen = {}, onToggleFavorite = {}, onDelete = {},
        )
    }
}
