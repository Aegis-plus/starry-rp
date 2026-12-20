package com.aegisplus.starry.core.generation

import android.Manifest
import android.app.ActivityManager
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** Notification channels and builders for [GenerationService]. */
class GenerationNotifications(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun ensureChannels() {
        manager.createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(CHANNEL_PROGRESS, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName(context.getString(R.string.core_generation_channel_progress))
                    .setDescription(context.getString(R.string.core_generation_channel_progress_description))
                    .setShowBadge(false)
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_DONE, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.core_generation_channel_done))
                    .setDescription(context.getString(R.string.core_generation_channel_done_description))
                    .build(),
            ),
        )
    }

    /** Ongoing notification with a Stop action; [running] may be empty while starting. */
    fun progress(running: List<GenerationState>): Notification {
        val title = when {
            running.isEmpty() -> context.getString(R.string.core_generation_starting)
            running.size == 1 -> context.getString(R.string.core_generation_writing, running[0].characterName.ifBlank { "…" })
            else -> context.getString(R.string.core_generation_writing_many, running.size)
        }
        val single = running.singleOrNull()
        val body = when {
            single == null -> null
            single.isThinking -> context.getString(R.string.core_generation_thinking)
            else -> single.text.takeLast(PREVIEW_CHARS).trim().ifEmpty { null }
        }
        val stop = PendingIntent.getService(
            context,
            REQUEST_STOP,
            Intent(context, GenerationService::class.java).setAction(GenerationService.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.core_generation_ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(body?.let { NotificationCompat.BigTextStyle().bigText(it) })
            .setProgress(0, 0, true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openChatIntent(single?.chatId))
            .addAction(0, context.getString(R.string.core_generation_stop), stop)
            .build()
    }

    /** "Reply ready" / "failed" notification, posted only while the app is not visible. */
    fun notifyEnded(event: GenerationEvent) {
        if (isAppVisible() || !canNotify()) return
        val state = event.state
        if (state.type == com.aegisplus.starry.core.model.GenerationType.Impersonate) return
        val title = when (event) {
            is GenerationEvent.Finished -> context.getString(R.string.core_generation_reply_ready, state.characterName)
            is GenerationEvent.Failed -> context.getString(R.string.core_generation_reply_failed)
        }
        val body = when (event) {
            is GenerationEvent.Finished -> state.text.take(PREVIEW_CHARS * 2)
            is GenerationEvent.Failed -> (state.error as? GenerationError.Llm)?.message
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_DONE)
            .setSmallIcon(R.drawable.core_generation_ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(body?.let { NotificationCompat.BigTextStyle().bigText(it) })
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(openChatIntent(state.chatId))
            .build()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            manager.notify(state.chatId, NOTIFICATION_DONE, notification)
        }
    }

    /** Removes the "reply ready" notification of a chat (when the user opens it). */
    fun cancelEnded(chatId: String) = manager.cancel(chatId, NOTIFICATION_DONE)

    private fun canNotify(): Boolean = manager.areNotificationsEnabled()

    /** Opens the app on the chat through the navigation deep link `starry://chat/{chatId}`. */
    private fun openChatIntent(chatId: String?): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        val intent = if (chatId == null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        } else {
            Intent(Intent.ACTION_VIEW, Uri.parse(chatDeepLink(chatId)))
                .setComponent(launch.component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        return PendingIntent.getActivity(
            context,
            chatId?.hashCode() ?: 0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun isAppVisible(): Boolean {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        return info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND ||
            info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
    }

    companion object {
        const val CHANNEL_PROGRESS = "generation"
        const val CHANNEL_DONE = "generation_done"
        const val NOTIFICATION_PROGRESS = 1001
        const val NOTIFICATION_DONE = 1002
        private const val REQUEST_STOP = 1
        private const val PREVIEW_CHARS = 120

        /** Base of the chat deep link; feature:chat registers `"$CHAT_DEEP_LINK_BASE/{chatId}"`. */
        const val CHAT_DEEP_LINK_BASE = "starry://chat"

        fun chatDeepLink(chatId: String) = "$CHAT_DEEP_LINK_BASE/${Uri.encode(chatId)}"
    }
}
