package com.aegisplus.starry.feature.characters.detail

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aegisplus.starry.core.designsystem.component.StarryAvatar
import com.aegisplus.starry.core.designsystem.theme.StarryTheme
import com.aegisplus.starry.core.model.CardExportFormat
import com.aegisplus.starry.core.model.Character
import com.aegisplus.starry.core.model.Role
import com.aegisplus.starry.feature.characters.DocumentFiles
import com.aegisplus.starry.feature.characters.R
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.Instant

@Composable
internal fun CharacterDetailRoute(
    onBack: () -> Unit,
    onStartChat: (String) -> Unit,
    viewModel: CharacterDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    fun exportTo(format: CardExportFormat, uri: android.net.Uri?) {
        if (uri == null) return
        scope.launch {
            val bytes = viewModel.export(format) ?: return@launch
            try {
                DocumentFiles.write(context, uri, bytes)
                viewModel.reportExport(true)
            } catch (e: IOException) {
                viewModel.reportExport(false, e.message)
            }
        }
    }
    val exportPng = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) {
        exportTo(CardExportFormat.Png, it)
    }
    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        exportTo(CardExportFormat.Json, it)
    }
    val pickAvatar = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { DocumentFiles.read(context, uri) }.onSuccess { viewModel.setAvatar(it.bytes) }
            }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                CharacterDetailEvent.Deleted, CharacterDetailEvent.NotFound, CharacterDetailEvent.Close -> onBack()
                is CharacterDetailEvent.StartChat -> onStartChat(event.characterId)
                is CharacterDetailEvent.Message -> {
                    val text = resources.getString(
                        when (event.kind) {
                            CharacterDetailEvent.Message.Kind.Saved -> R.string.feature_characters_saved
                            CharacterDetailEvent.Message.Kind.Exported -> R.string.feature_characters_exported
                            CharacterDetailEvent.Message.Kind.ExportFailed -> R.string.feature_characters_export_failed
                            CharacterDetailEvent.Message.Kind.AvatarFailed -> R.string.feature_characters_avatar_failed
                        },
                    )
                    snackbar.showSnackbar(event.detail?.let { "$text\n$it" } ?: text)
                }
            }
        }
    }

    val draft = state.draft
    if (draft == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    CharacterDetailScreen(
        character = draft,
        dirty = state.dirty,
        snackbar = snackbar,
        onEdit = viewModel::edit,
        onSave = { viewModel.save() },
        onDiscardAndBack = {
            viewModel.discard()
            onBack()
        },
        onBack = onBack,
        onStartChat = { viewModel.save(CharacterDetailViewModel.AfterSave.Chat) },
        onSaveAndBack = { viewModel.save(CharacterDetailViewModel.AfterSave.Close) },
        onChangeAvatar = {
            pickAvatar.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onExportPng = { exportPng.launch(DocumentFiles.safeFileName(draft.name, "png")) },
        onExportJson = { exportJson.launch(DocumentFiles.safeFileName(draft.name, "json")) },
        onDelete = viewModel::delete,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CharacterDetailScreen(
    character: Character,
    dirty: Boolean,
    onEdit: ((Character) -> Character) -> Unit,
    onSave: () -> Unit,
    onSaveAndBack: () -> Unit,
    onDiscardAndBack: () -> Unit,
    onBack: () -> Unit,
    onStartChat: () -> Unit,
    onChangeAvatar: () -> Unit,
    onExportPng: () -> Unit,
    onExportJson: () -> Unit,
    onDelete: () -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = dirty) { confirmLeave = true }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(character.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = { if (dirty) confirmLeave = true else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.feature_characters_back))
                    }
                },
                actions = {
                    if (dirty) TextButton(onClick = onSave) { Text(stringResource(R.string.feature_characters_save)) }
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Filled.MoreVert, stringResource(R.string.feature_characters_more))
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.feature_characters_export_png)) },
                                onClick = {
                                    menu = false
                                    onExportPng()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.feature_characters_export_json)) },
                                onClick = {
                                    menu = false
                                    onExportJson()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.feature_characters_delete)) },
                                onClick = {
                                    menu = false
                                    confirmDelete = true
                                },
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.clickable(onClick = onChangeAvatar)) {
                    StarryAvatar(
                        name = character.name,
                        size = 96.dp,
                        imagePath = character.avatarPath,
                        shape = RoundedCornerShape(24.dp),
                    )
                    Icon(
                        Icons.Outlined.Edit,
                        contentDescription = stringResource(R.string.feature_characters_change_avatar),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Button(onClick = onStartChat) {
                    Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.feature_characters_chat))
                }
            }

            Field(R.string.feature_characters_name, character.name, singleLine = true) { v -> onEdit { it.copy(name = v) } }
            Field(R.string.feature_characters_description, character.description, minLines = 4) { v ->
                onEdit { it.copy(description = v) }
            }
            Field(R.string.feature_characters_personality, character.personality, minLines = 2) { v ->
                onEdit { it.copy(personality = v) }
            }
            Field(R.string.feature_characters_scenario, character.scenario, minLines = 2) { v ->
                onEdit { it.copy(scenario = v) }
            }
            Field(R.string.feature_characters_first_message, character.firstMessage, minLines = 4) { v ->
                onEdit { it.copy(firstMessage = v) }
            }
            character.alternateGreetings.forEachIndexed { index, greeting ->
                OutlinedTextField(
                    value = greeting,
                    onValueChange = { v ->
                        onEdit { c -> c.copy(alternateGreetings = c.alternateGreetings.toMutableList().also { it[index] = v }) }
                    },
                    label = { Text(stringResource(R.string.feature_characters_alternate_greeting, index + 1)) },
                    trailingIcon = {
                        IconButton(onClick = {
                            onEdit { c -> c.copy(alternateGreetings = c.alternateGreetings.filterIndexed { i, _ -> i != index }) }
                        }) { Icon(Icons.Outlined.Close, stringResource(R.string.feature_characters_remove)) }
                    },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            TextButton(onClick = { onEdit { it.copy(alternateGreetings = it.alternateGreetings + "") } }) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.feature_characters_add_greeting))
            }
            Field(R.string.feature_characters_examples, character.messageExamples, minLines = 4) { v ->
                onEdit { it.copy(messageExamples = v) }
            }

            Section(R.string.feature_characters_advanced)
            Field(R.string.feature_characters_system_prompt, character.systemPrompt, minLines = 2) { v ->
                onEdit { it.copy(systemPrompt = v) }
            }
            Field(R.string.feature_characters_post_history, character.postHistoryInstructions, minLines = 2) { v ->
                onEdit { it.copy(postHistoryInstructions = v) }
            }
            Field(R.string.feature_characters_depth_prompt, character.depthPrompt.prompt, minLines = 2) { v ->
                onEdit { it.copy(depthPrompt = it.depthPrompt.copy(prompt = v)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                var depthText by remember { mutableStateOf(character.depthPrompt.depth.toString()) }
                OutlinedTextField(
                    value = depthText,
                    onValueChange = { v ->
                        depthText = v
                        v.toIntOrNull()?.takeIf { it >= 0 }?.let { d -> onEdit { it.copy(depthPrompt = it.depthPrompt.copy(depth = d)) } }
                    },
                    label = { Text(stringResource(R.string.feature_characters_depth)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                SingleChoiceSegmentedButtonRow(Modifier.weight(2f)) {
                    Role.entries.forEachIndexed { i, role ->
                        SegmentedButton(
                            selected = character.depthPrompt.role == role,
                            onClick = { onEdit { it.copy(depthPrompt = it.depthPrompt.copy(role = role)) } },
                            shape = SegmentedButtonDefaults.itemShape(i, Role.entries.size),
                            icon = {},
                        ) { Text(role.stName, maxLines = 1) }
                    }
                }
            }

            Section(R.string.feature_characters_metadata)
            Field(R.string.feature_characters_creator_notes, character.creatorNotes, minLines = 2) { v ->
                onEdit { it.copy(creatorNotes = v) }
            }
            var tagsText by remember { mutableStateOf(character.tags.joinToString(", ")) }
            OutlinedTextField(
                value = tagsText,
                onValueChange = { v ->
                    tagsText = v
                    onEdit { it.copy(tags = v.split(',').map(String::trim).filter(String::isNotEmpty)) }
                },
                label = { Text(stringResource(R.string.feature_characters_tags)) },
                supportingText = { Text(stringResource(R.string.feature_characters_tags_body)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field(R.string.feature_characters_creator, character.creator, Modifier.weight(1f), singleLine = true) { v ->
                    onEdit { it.copy(creator = v) }
                }
                Field(R.string.feature_characters_version, character.characterVersion, Modifier.weight(1f), singleLine = true) { v ->
                    onEdit { it.copy(characterVersion = v) }
                }
            }
            Spacer(Modifier.size(24.dp))
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.feature_characters_delete_title, character.name)) },
            text = { Text(stringResource(R.string.feature_characters_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text(stringResource(R.string.feature_characters_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.feature_characters_unsaved_title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    onSaveAndBack()
                }) { Text(stringResource(R.string.feature_characters_save)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    onDiscardAndBack()
                }) { Text(stringResource(R.string.feature_characters_discard)) }
            },
        )
    }
}

@Composable
private fun Field(
    label: Int,
    value: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    singleLine: Boolean = false,
    minLines: Int = 1,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        singleLine = singleLine,
        minLines = minLines,
        modifier = modifier,
    )
}

@Composable
private fun Section(title: Int) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 12.dp),
    )
}

@Preview
@Composable
private fun CharacterDetailPreview() {
    StarryTheme {
        CharacterDetailScreen(
            character = Character(
                id = "1",
                name = "Mira",
                description = "Keeper of the observatory.",
                alternateGreetings = listOf("Hello again."),
                createdAt = Instant.EPOCH,
                updatedAt = Instant.EPOCH,
            ),
            dirty = true,
            onEdit = {}, onSave = {}, onSaveAndBack = {}, onDiscardAndBack = {}, onBack = {}, onStartChat = {},
            onChangeAvatar = {}, onExportPng = {}, onExportJson = {}, onDelete = {},
        )
    }
}
