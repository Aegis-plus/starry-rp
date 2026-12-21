package com.aegisplus.starry

import android.app.Application
import android.util.Log
import com.aegisplus.starry.core.data.sample.SampleCharacterSeeder
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class StarryApplication : Application() {
    @Inject lateinit var sampleCharacterSeeder: SampleCharacterSeeder

    private val startupScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // First run: add Starry's built-in sample character
        startupScope.launch {
            runCatching { sampleCharacterSeeder.seedIfNeeded() }
                .onFailure { Log.w("Starry", "Could not add the sample character", it) }
        }
    }
}
