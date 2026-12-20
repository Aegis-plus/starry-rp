package com.aegisplus.starry.core.generation

import com.aegisplus.starry.core.model.GenerationType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs generations outside any screen so they survive navigation and backgrounding, one per chat.
 * [GenerationService] keeps the process in the foreground while any is running.
 *
 * State lifecycle per chat: [start] publishes a Running state at once; when the run ends the state
 * is removed (Done/Stopped), except Failed and Impersonate results, which stay until [dismiss] so
 * the UI can show the error or move the text into the composer.
 */
@Singleton
class GenerationManager internal constructor(
    private val generateReply: GenerateReply,
    private val host: GenerationHost,
    private val scope: CoroutineScope,
) {
    @Inject
    constructor(generateReply: GenerateReply, host: GenerationHost) :
        this(generateReply, host, CoroutineScope(SupervisorJob() + Dispatchers.Default))

    private val lock = Any()
    private val jobs = mutableMapOf<String, Job>()
    private val _states = MutableStateFlow<Map<String, GenerationState>>(emptyMap())
    private val _events = MutableSharedFlow<GenerationEvent>(extraBufferCapacity = 16)

    /** Generation state per chat id. */
    val states: StateFlow<Map<String, GenerationState>> = _states.asStateFlow()

    /** Finished / failed generations (not replayed). */
    val events: SharedFlow<GenerationEvent> = _events.asSharedFlow()

    fun observe(chatId: String): Flow<GenerationState?> = states.map { it[chatId] }.distinctUntilChanged()

    fun isRunning(chatId: String): Boolean = states.value[chatId]?.isRunning == true

    /**
     * Starts a generation in [chatId]. Returns false when one is already running there.
     * [userInput] is the composer text for [GenerationType.Normal] (may be empty).
     */
    fun start(chatId: String, type: GenerationType, userInput: String = ""): Boolean {
        val job: Job
        synchronized(lock) {
            if (jobs[chatId]?.isActive == true) return false
            _states.update { it + (chatId to GenerationState(chatId = chatId, type = type)) }
            job = scope.launch(start = CoroutineStart.LAZY) { run(chatId, type, userInput) }
            jobs[chatId] = job
        }
        host.onGenerationStarted()
        job.start()
        return true
    }

    private suspend fun run(chatId: String, type: GenerationType, userInput: String) {
        val self = currentCoroutineContext()[Job]
        try {
            val final = generateReply(chatId, type, userInput) { publish(it) }
            when (final.phase) {
                GenerationPhase.Failed -> {
                    publish(final)
                    emit(GenerationEvent.Failed(final))
                }
                GenerationPhase.Done -> {
                    if (type == GenerationType.Impersonate) publish(final) else remove(chatId)
                    emit(GenerationEvent.Finished(final))
                }
                else -> remove(chatId)
            }
        } catch (e: CancellationException) {
            remove(chatId)
            throw e
        } catch (e: Exception) {
            val failed = GenerationState(
                chatId = chatId,
                type = type,
                phase = GenerationPhase.Failed,
                error = GenerationError.Unexpected(e.message ?: e::class.java.simpleName),
            )
            publish(failed)
            emit(GenerationEvent.Failed(failed))
        } finally {
            synchronized(lock) {
                if (jobs[chatId] === self) jobs.remove(chatId)
            }
        }
    }

    /** Stop: cancels the request; what was received so far is kept. */
    fun stop(chatId: String) {
        val job = synchronized(lock) { jobs[chatId] }
        job?.cancel()
    }

    fun stopAll() {
        val all = synchronized(lock) { jobs.values.toList() }
        all.forEach { it.cancel() }
    }

    /** Clears a finished/failed state (after the UI showed the error or used the text). */
    fun dismiss(chatId: String) {
        _states.update { map ->
            val current = map[chatId]
            if (current == null || current.isRunning) map else map - chatId
        }
    }

    private fun publish(state: GenerationState) {
        _states.update { it + (state.chatId to state) }
    }

    private fun emit(event: GenerationEvent) {
        _events.tryEmit(event)
        host.onGenerationEnded(event)
    }

    private fun remove(chatId: String) {
        _states.update { it - chatId }
    }
}

/**
 * Android side of [GenerationManager] (foreground service, notifications); an interface so the
 * manager can be tested on the JVM.
 */
interface GenerationHost {
    /** A generation started: make sure [GenerationService] runs. */
    fun onGenerationStarted()

    /** A generation finished or failed (not called for Stop). */
    fun onGenerationEnded(event: GenerationEvent)
}
