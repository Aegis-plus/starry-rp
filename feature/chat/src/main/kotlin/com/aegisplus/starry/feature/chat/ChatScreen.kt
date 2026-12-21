package com.aegisplus.starry.feature.chat

import android.Manifest
import android.content.ClipData
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.KeyboardDoubleArrowDown
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aegisplus.starry.core.designsystem.component.EmptyState
import com.aegisplus.starry.core.designsystem.component.StarryAvatar
import com.aegisplus.starry.core.generation.GenerationError
import com.aegisplus.starry.core.generation.GenerationPhase
import com.aegisplus.starry.core.generation.GenerationState
import com.aegisplus.starry.core.model.ChatMessage
import com.aegisplus.starry.core.model.ChatPreview
import com.aegisplus.starry.core.model.GenerationType
import com.aegisplus.starry.core.model.MessageRole
import com.aegisplus.starry.feature.chat.ui.MessageActions
import com.aegisplus.starry.feature.chat.ui.MessageDisplay
import com.aegisplus.starry.feature.chat.ui.MessageItem
import kotlinx.coroutines.launch
import java.io.IOException

@Composable
internal fun ChatRoute(
    onBack: () -> Unit,
    onOpenConnections: () -> Unit,
    onOpenCharacter: (String) -> Unit,
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val generation by viewModel.generation.collectAsStateWithLifecycle()
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var askedNotifications by rememberSaveable { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = viewModel.buildExport() ?: return@launch
            val ok = try {
                context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } != null
            } catch (_: IOException) {
                false
            } catch (_: SecurityException) {
                false
            }
            viewModel.onExportResult(ok)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.snackbar.collect { snack ->
            snackbar.showSnackbar(
                resources.getString(
                    when (snack) {
                        ChatSnack.Copied -> R.string.feature_chat_copied
                        ChatSnack.ExportDone -> R.string.feature_chat_export_done
                        ChatSnack.ExportFailed -> R.string.feature_chat_export_failed
                    },
                ),
            )
        }
    }

    fun ensureNotificationPermission() {
        if (askedNotifications || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        askedNotifications = true
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    ChatScreen(
        state = state,
        messages = messages,
        generation = generation,
        chats = chats,
        currentChatId = viewModel.currentChatId.collectAsStateWithLifecycle().value,
        composer = viewModel.composer,
        snackbar = snackbar,
        callbacks = ChatCallbacks(
            onBack = onBack,
            onOpenConnections = onOpenConnections,
            onOpenCharacter = { state.character?.id?.let(onOpenCharacter) },
            onSend = {
                ensureNotificationPermission()
                viewModel.send()
            },
            onStop = viewModel::stop,
            onRegenerate = viewModel::regenerate,
            onContinue = viewModel::continueReply,
            onImpersonate = viewModel::impersonate,
            onDismissError = viewModel::dismissError,
            onSwipePrevious = viewModel::swipePrevious,
            onSwipeNext = viewModel::swipeNext,
            onEdit = viewModel::editMessage,
            onDelete = viewModel::deleteMessage,
            onDeleteFrom = viewModel::deleteMessagesFrom,
            onDeleteSwipe = viewModel::deleteSwipe,
            onSetHidden = viewModel::setHidden,
            onCopy = { text ->
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("message", text)))
                    viewModel.onCopied()
                }
            },
            onSelectChat = viewModel::selectChat,
            onNewChat = viewModel::newChat,
            onRenameChat = viewModel::renameChat,
            onDeleteChat = viewModel::deleteChat,
            onExport = { exportLauncher.launch(viewModel.exportFileName()) },
        ),
    )
}

internal class ChatCallbacks(
    val onBack: () -> Unit = {},
    val onOpenConnections: () -> Unit = {},
    val onOpenCharacter: () -> Unit = {},
    val onSend: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onRegenerate: () -> Unit = {},
    val onContinue: () -> Unit = {},
    val onImpersonate: () -> Unit = {},
    val onDismissError: () -> Unit = {},
    val onSwipePrevious: (ChatMessage) -> Unit = {},
    val onSwipeNext: (ChatMessage) -> Unit = {},
    val onEdit: (Long, String) -> Unit = { _, _ -> },
    val onDelete: (Long) -> Unit = {},
    val onDeleteFrom: (Long) -> Unit = {},
    val onDeleteSwipe: (ChatMessage) -> Unit = {},
    val onSetHidden: (Long, Boolean) -> Unit = { _, _ -> },
    val onCopy: (String) -> Unit = {},
    val onSelectChat: (String) -> Unit = {},
    val onNewChat: () -> Unit = {},
    val onRenameChat: (String, String) -> Unit = { _, _ -> },
    val onDeleteChat: (String) -> Unit = {},
    val onExport: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatScreen(
    state: ChatUiState,
    messages: List<ChatMessage>?,
    generation: GenerationState?,
    chats: List<ChatPreview>,
    currentChatId: String?,
    composer: TextFieldState,
    callbacks: ChatCallbacks,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    var menu by remember { mutableStateOf(false) }
    var showChats by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var deleteFrom by remember { mutableStateOf<Long?>(null) }
    val character = state.character

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (character != null) {
                        Row(
                            modifier = Modifier.clickable(onClick = callbacks.onOpenCharacter),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            StarryAvatar(character.name, size = 36.dp, imagePath = character.avatarPath)
                            Column {
                                Text(character.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                state.chat?.let {
                                    Text(
                                        it.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = callbacks.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.feature_chat_back))
                    }
                },
                actions = {
                    if (character != null) {
                        IconButton(onClick = { showChats = true }) {
                            Icon(Icons.Outlined.ViewList, stringResource(R.string.feature_chat_chats))
                        }
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(Icons.Filled.MoreVert, stringResource(R.string.feature_chat_more))
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.feature_chat_new_chat)) },
                                    onClick = {
                                        menu = false
                                        callbacks.onNewChat()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.feature_chat_export)) },
                                    onClick = {
                                        menu = false
                                        callbacks.onExport()
                                    },
                                )
                            }
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when {
            state.notFound -> EmptyState(
                title = stringResource(R.string.feature_chat_not_found_title),
                body = stringResource(R.string.feature_chat_not_found_body),
                icon = Icons.Outlined.ErrorOutline,
                modifier = Modifier.padding(padding),
            )
            state.loading || messages == null || character == null ->
                Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { CircularProgressIndicator() }
            else -> Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
                val display = remember(messages, generation, state.userName, character) {
                    buildDisplay(messages, generation, character.name, character.avatarPath, state.userName)
                }
                Box(Modifier.weight(1f)) {
                    if (display.isEmpty()) {
                        EmptyState(
                            title = stringResource(R.string.feature_chat_empty_title),
                            body = stringResource(R.string.feature_chat_empty_body, character.name),
                            icon = Icons.Outlined.ChatBubbleOutline,
                        )
                    } else {
                        MessageList(
                            display = display,
                            messages = messages,
                            state = state,
                            callbacks = callbacks,
                            onEdit = { id, text -> editing = id to text },
                            onDeleteFrom = { deleteFrom = it },
                        )
                    }
                }
                if (!state.hasConnection) NoConnectionCard(callbacks.onOpenConnections)
                generation?.takeIf { it.phase == GenerationPhase.Failed }?.let { failed ->
                    ErrorCard(failed.error, callbacks.onDismissError)
                }
                Composer(
                    composer = composer,
                    running = generation?.isRunning == true,
                    callbacks = callbacks,
                )
            }
        }
    }

    editing?.let { (id, initial) ->
        var text by remember(id) { mutableStateOf(initial) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(R.string.feature_chat_edit)) },
            text = {
                OutlinedTextField(value = text, onValueChange = { text = it }, minLines = 4, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                TextButton(onClick = {
                    callbacks.onEdit(id, text)
                    editing = null
                }) { Text(stringResource(R.string.feature_chat_save)) }
            },
            dismissButton = {
                TextButton(onClick = { editing = null }) { Text(stringResource(R.string.feature_chat_cancel)) }
            },
        )
    }
    deleteFrom?.let { id ->
        AlertDialog(
            onDismissRequest = { deleteFrom = null },
            title = { Text(stringResource(R.string.feature_chat_delete_from_here_title)) },
            confirmButton = {
                TextButton(onClick = {
                    callbacks.onDeleteFrom(id)
                    deleteFrom = null
                }) { Text(stringResource(R.string.feature_chat_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteFrom = null }) { Text(stringResource(R.string.feature_chat_cancel)) }
            },
        )
    }
    if (showChats) {
        ChatListSheet(
            chats = chats,
            currentChatId = currentChatId,
            onDismiss = { showChats = false },
            onSelect = {
                showChats = false
                callbacks.onSelectChat(it)
            },
            onNew = {
                showChats = false
                callbacks.onNewChat()
            },
            onRename = callbacks.onRenameChat,
            onDelete = callbacks.onDeleteChat,
        )
    }
}

@Composable
private fun MessageList(
    display: List<MessageDisplay>,
    messages: List<ChatMessage>,
    state: ChatUiState,
    callbacks: ChatCallbacks,
    onEdit: (Long, String) -> Unit,
    onDeleteFrom: (Long) -> Unit,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val showJump by remember { derivedStateOf { listState.firstVisibleItemIndex > 2 } }
    val byId = remember(messages) { messages.associateBy { it.id } }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            reverseLayout = true,
            contentPadding = PaddingValues(vertical = 8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(display.asReversed(), key = { it.key }) { item ->
                val message = item.messageId?.let(byId::get)
                MessageItem(
                    message = item,
                    style = state.settings.chatStyle,
                    actions = message?.let { m ->
                        MessageActions(
                            onCopy = callbacks.onCopy,
                            onEdit = { onEdit(m.id, m.text) },
                            onDelete = { callbacks.onDelete(m.id) },
                            onDeleteFromHere = { onDeleteFrom(m.id) },
                            onDeleteSwipe = { callbacks.onDeleteSwipe(m) },
                            onToggleHidden = { callbacks.onSetHidden(m.id, !m.hidden) },
                            onSwipePrevious = { callbacks.onSwipePrevious(m) },
                            onSwipeNext = { callbacks.onSwipeNext(m) },
                        )
                    },
                    modifier = Modifier.animateItem(),
                )
            }
        }
        if (showJump) {
            SmallFloatingActionButton(
                onClick = { scope.launch { listState.animateScrollToItem(0) } },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            ) { Icon(Icons.Outlined.KeyboardDoubleArrowDown, stringResource(R.string.feature_chat_jump_to_latest)) }
        }
    }
}

/** Rows to draw: saved messages with the running generation overlaid, plus a pending reply. */
internal fun buildDisplay(
    messages: List<ChatMessage>,
    generation: GenerationState?,
    charName: String,
    charAvatar: String?,
    userName: String,
): List<MessageDisplay> {
    val live = generation?.takeIf { it.isRunning && it.type != GenerationType.Impersonate }
    val lastId = messages.lastOrNull()?.id
    val rows = messages.map { m ->
        val overlay = live != null && live.messageId == m.id
        val swipe = m.swipes.getOrNull(m.activeSwipe)
        val liveSwipe = if (overlay) live.swipeIndex?.takeIf { it < m.swipes.size } ?: m.swipes.size else m.activeSwipe
        val isLastCharacter = m.id == lastId && m.role == MessageRole.Character
        MessageDisplay(
            key = "m${m.id}",
            messageId = m.id,
            role = m.role,
            name = m.senderName,
            avatarPath = if (m.role == MessageRole.Character) charAvatar else null,
            text = DisplayMacros.substitute(if (overlay) live.text else m.text, charName, userName),
            reasoning = if (overlay) live.reasoning else swipe?.reasoning,
            reasoningDurationMs = if (overlay) live.reasoningDurationMs else swipe?.reasoningDurationMs,
            thinking = overlay && live.isThinking,
            streaming = overlay,
            hidden = m.hidden,
            swipeIndex = if (isLastCharacter) liveSwipe else null,
            swipeCount = maxOf(m.swipes.size, liveSwipe + 1),
            canDeleteSwipe = m.swipes.size > 1,
        )
    }
    if (live == null || live.messageId != null) return rows
    return rows + MessageDisplay(
        key = "pending",
        messageId = null,
        role = MessageRole.Character,
        name = live.characterName.ifEmpty { charName },
        avatarPath = charAvatar,
        text = DisplayMacros.substitute(live.text, charName, userName),
        reasoning = live.reasoning,
        reasoningDurationMs = live.reasoningDurationMs,
        thinking = live.isThinking,
        streaming = true,
        hidden = false,
        swipeIndex = null,
        swipeCount = 1,
        canDeleteSwipe = false,
    )
}

@Composable
private fun Composer(composer: TextFieldState, running: Boolean, callbacks: ChatCallbacks) {
    var menu by remember { mutableStateOf(false) }
    Surface(tonalElevation = 2.dp) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box {
                IconButton(onClick = { menu = true }, enabled = !running) {
                    Icon(Icons.Outlined.AddCircleOutline, stringResource(R.string.feature_chat_actions))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    listOf(
                        R.string.feature_chat_regenerate to callbacks.onRegenerate,
                        R.string.feature_chat_continue to callbacks.onContinue,
                        R.string.feature_chat_impersonate to callbacks.onImpersonate,
                    ).forEach { (label, action) ->
                        DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = {
                            menu = false
                            action()
                        })
                    }
                }
            }
            OutlinedTextField(
                state = composer,
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.feature_chat_composer_hint)) },
                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 6),
                shape = MaterialTheme.shapes.extraLarge,
            )
            if (running) {
                FilledIconButton(onClick = callbacks.onStop) {
                    Icon(Icons.Outlined.Stop, stringResource(R.string.feature_chat_stop))
                }
            } else {
                FilledIconButton(onClick = callbacks.onSend) {
                    Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.feature_chat_send))
                }
            }
        }
    }
}

@Composable
private fun NoConnectionCard(onSetup: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.feature_chat_no_connection_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.feature_chat_no_connection_body), style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onSetup) { Text(stringResource(R.string.feature_chat_setup_connection)) }
        }
    }
}

@Composable
private fun ErrorCard(error: GenerationError?, onDismiss: () -> Unit) {
    val text = when (error) {
        GenerationError.NoConnection -> stringResource(R.string.feature_chat_error_no_connection)
        GenerationError.ChatNotFound -> stringResource(R.string.feature_chat_error_chat_not_found)
        GenerationError.NothingToContinue -> stringResource(R.string.feature_chat_error_nothing_to_continue)
        GenerationError.EmptyReply -> stringResource(R.string.feature_chat_error_empty_reply)
        is GenerationError.Llm -> stringResource(R.string.feature_chat_error_generic, error.message)
        is GenerationError.Unexpected -> stringResource(R.string.feature_chat_error_generic, error.message)
        null -> stringResource(R.string.feature_chat_error_generic, "?")
    }
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.feature_chat_dismiss)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatListSheet(
    chats: List<ChatPreview>,
    currentChatId: String?,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    onNew: () -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var renaming by remember { mutableStateOf<ChatPreview?>(null) }
    var deleting by remember { mutableStateOf<ChatPreview?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.feature_chat_chats), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = onNew) { Text(stringResource(R.string.feature_chat_new_chat)) }
        }
        HorizontalDivider()
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(chats, key = { it.chat.id }) { preview ->
                var menu by remember { mutableStateOf(false) }
                ListItem(
                    modifier = Modifier.clickable { onSelect(preview.chat.id) },
                    supportingContent = {
                        Column {
                            preview.lastMessage?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                            Text(
                                pluralStringResource(
                                    R.plurals.feature_chat_message_count,
                                    preview.chat.messageCount,
                                    preview.chat.messageCount,
                                ) + if (preview.chat.id == currentChatId) " · " + stringResource(R.string.feature_chat_current) else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                    trailingContent = {
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(Icons.Filled.MoreVert, stringResource(R.string.feature_chat_more))
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.feature_chat_rename)) }, onClick = {
                                    menu = false
                                    renaming = preview
                                })
                                DropdownMenuItem(text = { Text(stringResource(R.string.feature_chat_delete)) }, onClick = {
                                    menu = false
                                    deleting = preview
                                })
                            }
                        }
                    },
                ) { Text(preview.chat.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
    renaming?.let { preview ->
        var title by remember(preview.chat.id) { mutableStateOf(preview.chat.title) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.feature_chat_rename_title)) },
            text = { OutlinedTextField(value = title, onValueChange = { title = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    onRename(preview.chat.id, title)
                    renaming = null
                }, enabled = title.isNotBlank()) { Text(stringResource(R.string.feature_chat_save)) }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.feature_chat_cancel)) } },
        )
    }
    deleting?.let { preview ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.feature_chat_delete_chat_title)) },
            text = { Text(stringResource(R.string.feature_chat_delete_chat_body, preview.chat.title)) },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(preview.chat.id)
                    deleting = null
                }) { Text(stringResource(R.string.feature_chat_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.feature_chat_cancel)) } },
        )
    }
}
