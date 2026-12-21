package com.aegisplus.starry.feature.chat.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.aegisplus.starry.core.designsystem.component.StarryAvatar
import com.aegisplus.starry.core.model.ChatStyle
import com.aegisplus.starry.core.model.MessageRole
import com.aegisplus.starry.feature.chat.R
import com.aegisplus.starry.feature.chat.markdown.ChatMarkdown
import com.aegisplus.starry.feature.chat.markdown.MarkdownColors

/** What one row of the chat shows (a saved message, possibly overlaid by a running generation). */
internal data class MessageDisplay(
    val key: String,
    val messageId: Long?,
    val role: MessageRole,
    val name: String,
    val avatarPath: String?,
    val text: String,
    val reasoning: String?,
    val reasoningDurationMs: Long?,
    val thinking: Boolean,
    val streaming: Boolean,
    val hidden: Boolean,
    /** "2/3"-style swipe position; null = no swipe controls. */
    val swipeIndex: Int?,
    val swipeCount: Int,
    val canDeleteSwipe: Boolean,
)

internal class MessageActions(
    val onCopy: (String) -> Unit,
    val onEdit: () -> Unit,
    val onDelete: () -> Unit,
    val onDeleteFromHere: () -> Unit,
    val onDeleteSwipe: () -> Unit,
    val onToggleHidden: () -> Unit,
    val onSwipePrevious: () -> Unit,
    val onSwipeNext: () -> Unit,
)

@Composable
internal fun markdownColors() = MarkdownColors(
    quote = MaterialTheme.colorScheme.tertiary,
    codeBackground = MaterialTheme.colorScheme.surfaceContainerHighest,
    link = MaterialTheme.colorScheme.primary,
    blockQuote = MaterialTheme.colorScheme.onSurfaceVariant,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MessageItem(
    message: MessageDisplay,
    style: ChatStyle,
    actions: MessageActions?,
    modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    val isUser = message.role == MessageRole.User
    val colors = markdownColors()
    val rendered: AnnotatedString = remember(message.text, colors) { ChatMarkdown.render(message.text, colors) }
    val bubble = style == ChatStyle.Bubble
    val showAvatar = style != ChatStyle.Document

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .alpha(if (message.hidden) 0.6f else 1f),
        horizontalArrangement = if (bubble && isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        if (showAvatar && !(bubble && isUser)) {
            StarryAvatar(message.name, size = 36.dp, imagePath = message.avatarPath)
            Box(Modifier.size(8.dp))
        }
        Column(
            modifier = Modifier.weight(1f, fill = !bubble),
            horizontalAlignment = if (bubble && isUser) Alignment.End else Alignment.Start,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    message.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (message.hidden) {
                    Icon(
                        Icons.Outlined.VisibilityOff,
                        contentDescription = stringResource(R.string.feature_chat_hidden),
                        modifier = Modifier.padding(start = 4.dp).size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Box {
                val content: @Composable () -> Unit = {
                    Column(Modifier.padding(if (bubble) 12.dp else 0.dp).animateContentSize()) {
                        if (message.reasoning != null || message.thinking) {
                            ReasoningBlock(message.reasoning.orEmpty(), message.thinking, message.reasoningDurationMs)
                        }
                        if (message.text.isNotEmpty()) {
                            Text(rendered, style = MaterialTheme.typography.bodyLarge)
                        } else if (message.streaming && !message.thinking) {
                            LinearProgressIndicator(Modifier.widthIn(min = 48.dp, max = 96.dp).padding(vertical = 8.dp))
                        }
                    }
                }
                val clickModifier = Modifier
                    .padding(top = 2.dp)
                    .combinedClickable(onClick = {}, onLongClick = { if (actions != null) menu = true })
                if (bubble) {
                    Surface(
                        modifier = clickModifier.widthIn(max = 560.dp),
                        shape = RoundedCornerShape(
                            topStart = if (isUser) 18.dp else 4.dp,
                            topEnd = if (isUser) 4.dp else 18.dp,
                            bottomStart = 18.dp,
                            bottomEnd = 18.dp,
                        ),
                        color = if (isUser) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                    ) { content() }
                } else {
                    Box(clickModifier.fillMaxWidth()) { content() }
                }
                if (actions != null) MessageMenu(menu, { menu = false }, message, actions)
            }
            if (message.swipeIndex != null && actions != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = actions.onSwipePrevious, enabled = message.swipeIndex > 0 && !message.streaming) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.feature_chat_swipe_previous))
                    }
                    Text(
                        stringResource(R.string.feature_chat_swipe_counter, message.swipeIndex + 1, message.swipeCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    IconButton(onClick = actions.onSwipeNext, enabled = !message.streaming) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.feature_chat_swipe_next))
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageMenu(expanded: Boolean, onDismiss: () -> Unit, message: MessageDisplay, actions: MessageActions) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        MenuItem(R.string.feature_chat_copy, onDismiss) { actions.onCopy(message.text) }
        if (!message.streaming) {
            MenuItem(R.string.feature_chat_edit, onDismiss, actions.onEdit)
            MenuItem(
                if (message.hidden) R.string.feature_chat_unhide else R.string.feature_chat_hide,
                onDismiss,
                actions.onToggleHidden,
            )
            if (message.canDeleteSwipe) MenuItem(R.string.feature_chat_delete_swipe, onDismiss, actions.onDeleteSwipe)
            MenuItem(R.string.feature_chat_delete, onDismiss, actions.onDelete)
            MenuItem(R.string.feature_chat_delete_from_here, onDismiss, actions.onDeleteFromHere)
        }
    }
}

@Composable
private fun MenuItem(label: Int, onDismiss: () -> Unit, action: () -> Unit) {
    DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = {
        onDismiss()
        action()
    })
}

@Composable
private fun ReasoningBlock(reasoning: String, thinking: Boolean, durationMs: Long?) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.padding(bottom = 8.dp)) {
        Row(
            modifier = Modifier.clickable { expanded = !expanded }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Outlined.Lightbulb, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.tertiary)
            Text(
                when {
                    thinking -> stringResource(R.string.feature_chat_thinking)
                    durationMs != null -> stringResource(R.string.feature_chat_thought_for, formatDuration(durationMs))
                    else -> stringResource(R.string.feature_chat_reasoning)
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, Modifier.size(16.dp))
        }
        if (expanded && reasoning.isNotEmpty()) {
            Text(
                reasoning,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun formatDuration(ms: Long): String {
    val seconds = (ms + 500) / 1000
    return if (seconds < 60) "${seconds}s" else "${seconds / 60}m ${seconds % 60}s"
}
