package com.aegisplus.starry.core.generation

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Starts [GenerationService] and posts "reply ready" notifications. */
@Singleton
internal class AndroidGenerationHost @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : GenerationHost {
    private val notifications by lazy { GenerationNotifications(context).also { it.ensureChannels() } }

    override fun onGenerationStarted() {
        try {
            ContextCompat.startForegroundService(context, Intent(context, GenerationService::class.java))
        } catch (e: IllegalStateException) {
            // Starting a foreground service from the background is not allowed (Android 12+).
            // Generations are started from the UI, so this is rare; the reply still streams
            // while the process lives.
            Log.w(TAG, "Could not start GenerationService", e)
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not start GenerationService", e)
        }
    }

    override fun onGenerationEnded(event: GenerationEvent) {
        notifications.notifyEnded(event)
    }

    private companion object {
        const val TAG = "GenerationHost"
    }
}
