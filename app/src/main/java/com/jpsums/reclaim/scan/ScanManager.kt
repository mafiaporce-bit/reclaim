package com.jpsums.reclaim.scan

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.jpsums.reclaim.ReclaimApp
import com.jpsums.reclaim.data.ScanType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext

/** Live, genuine scan information. Every number here is counted, never estimated. */
data class ScanState(
    val running: Boolean = false,
    val paused: Boolean = false,
    val type: ScanType? = null,
    val stage: String = "",
    val currentSource: String = "",
    val filesExamined: Long = 0,
    val photos: Int = 0,
    val videos: Int = 0,
    val thumbnails: Int = 0,
    val damaged: Int = 0,
    val backups: Int = 0,
    val trashed: Int = 0,
    val hidden: Int = 0,
    val startedAt: Long = 0,
    val endedAt: Long = 0,
    /** Null when progress cannot be measured honestly (e.g. while walking folders). */
    val progress: Float? = null,
    val finished: Boolean = false,
    val cancelled: Boolean = false,
    val error: String? = null,
    val warnings: List<String> = emptyList(),
    val throttle: String? = null
)

object ScanManager {
    private val _state = MutableStateFlow(ScanState())
    val state: StateFlow<ScanState> = _state.asStateFlow()

    private val paused = MutableStateFlow(false)
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun isRunning(): Boolean = job?.isActive == true

    /** Returns false if a scan is already running (duplicate scan prevention). */
    fun start(context: Context, type: ScanType): Boolean {
        if (isRunning()) return false
        val app = context.applicationContext as ReclaimApp
        paused.value = false
        _state.value = ScanState(running = true, type = type, stage = "Starting", startedAt = System.currentTimeMillis())
        try {
            ContextCompat.startForegroundService(app, Intent(app, ScanService::class.java))
        } catch (e: Exception) {
            warn("Background notification could not start (${e.javaClass.simpleName}). Keep RECLAIM open during the scan.")
        }
        job = scope.launch {
            val engine = ScanEngine(app, app.db, this@ScanManager)
            try {
                engine.run(type)
                _state.update { it.copy(running = false, paused = false, finished = true, endedAt = System.currentTimeMillis(), stage = "Scan complete", progress = 1f, currentSource = "") }
            } catch (e: CancellationException) {
                _state.update { it.copy(running = false, paused = false, cancelled = true, endedAt = System.currentTimeMillis(), stage = "Scan cancelled", currentSource = "") }
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(running = false, paused = false, endedAt = System.currentTimeMillis(), stage = "Scan stopped", error = "${e.javaClass.simpleName}: ${e.message}") }
            }
        }
        return true
    }

    fun pause() {
        if (!isRunning()) return
        paused.value = true
        _state.update { it.copy(paused = true) }
    }

    fun resume() {
        paused.value = false
        _state.update { it.copy(paused = false) }
    }

    fun cancel() {
        paused.value = false
        job?.cancel()
    }

    internal fun update(block: (ScanState) -> ScanState) = _state.update(block)

    internal fun warn(message: String) = _state.update {
        if (message in it.warnings) it else it.copy(warnings = it.warnings + message)
    }

    /** Called often by the engine: honours pause and cancel. */
    internal suspend fun checkpoint() {
        coroutineContext.ensureActive()
        while (paused.value) {
            delay(250)
            coroutineContext.ensureActive()
        }
    }
}
