package com.jpsums.reclaim.ui

import android.app.Application
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jpsums.reclaim.ReclaimApp
import com.jpsums.reclaim.data.DateSource
import com.jpsums.reclaim.data.ExportRecord
import com.jpsums.reclaim.data.MediaItem
import com.jpsums.reclaim.data.MediaKind
import com.jpsums.reclaim.data.RecoveryStatus
import com.jpsums.reclaim.data.ScanType
import com.jpsums.reclaim.data.SourceCategory
import com.jpsums.reclaim.media.Destination
import com.jpsums.reclaim.media.DuplicateCleaner
import com.jpsums.reclaim.media.DuplicateCounts
import com.jpsums.reclaim.media.ExportManager
import com.jpsums.reclaim.media.ExportProgress
import com.jpsums.reclaim.media.ExportSummary
import com.jpsums.reclaim.scan.PathClassifier
import com.jpsums.reclaim.scan.ScanManager
import com.jpsums.reclaim.scan.ScanState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

sealed interface Screen {
    data object Home : Screen
    data object Scan : Screen
    data class Gallery(val preset: GalleryPreset) : Screen
    data object Viewer : Screen
    data object History : Screen
    data object Info : Screen
    data class Placeholder(val title: String, val body: String) : Screen
}

enum class GalleryPreset(val title: String) {
    ALL("All results"),
    PHOTOS("Photo Recovery"),
    VIDEOS("Video Recovery"),
    HIDDEN("Hidden Media"),
    HISTORICAL("Historical Recovery"),
    TRASH("Recycle Bin"),
    DUPLICATES("Duplicates")
}

enum class DateRange(val label: String) {
    ALL("All time"), LAST_24H("Last 24 hours"), LAST_7D("Last 7 days"), LAST_30D("Last 30 days"),
    LAST_6M("Last 6 months"), LAST_YEAR("Last year"), Y1_2("1–2 years ago"), Y2_3("2–3 years ago"),
    Y3_5("3–5 years ago"), OVER_5("More than 5 years ago"), UNKNOWN("Unknown date")
}

enum class SizeFilter(val label: String) { ANY("Any size"), SMALL("< 100 KB"), MB1("> 1 MB"), MB10("> 10 MB"), MB100("> 100 MB") }
enum class ResFilter(val label: String) { ANY("Any resolution"), LOW("< 640 px"), HD("≥ 1280 px"), FHD("≥ 1920 px"), UHD("≥ 3840 px") }
enum class SortOrder(val label: String) { NEWEST("Newest first"), OLDEST("Oldest first"), LARGEST("Largest first"), SMALLEST("Smallest first") }

data class GalleryFilter(
    val query: String = "",
    val kind: MediaKind? = null,
    val statuses: Set<RecoveryStatus> = emptySet(),
    val sources: Set<SourceCategory> = emptySet(),
    val dateRange: DateRange = DateRange.ALL,
    val year: Int? = null,
    val month: Int? = null,
    val size: SizeFilter = SizeFilter.ANY,
    val resolution: ResFilter = ResFilter.ANY,
    val sort: SortOrder = SortOrder.NEWEST,
    val hiddenOnly: Boolean = false,
    val duplicatesOnly: Boolean = false
) {
    val activeCount: Int get() = listOf(
        statuses.isNotEmpty(), sources.isNotEmpty(), dateRange != DateRange.ALL, year != null,
        size != SizeFilter.ANY, resolution != ResFilter.ANY, hiddenOnly, duplicatesOnly
    ).count { it }
}

sealed interface GridEntry {
    data class Header(val key: String, val label: String, val count: Int) : GridEntry
    data class Cell(val item: MediaItem, val index: Int) : GridEntry
}

data class GalleryData(
    val entries: List<GridEntry> = emptyList(),
    val flat: List<MediaItem> = emptyList(),
    val years: List<Int> = emptyList(),
    val total: Int = 0
)

data class PermState(val allFiles: Boolean = false, val media: Boolean = false)

data class ExportUi(val progress: ExportProgress? = null, val summary: ExportSummary? = null)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val db = (app as ReclaimApp).db
    private val prefs = app.getSharedPreferences("reclaim", Context.MODE_PRIVATE)

    val scan: StateFlow<ScanState> = ScanManager.state

    private val _stack = MutableStateFlow<List<Screen>>(listOf(Screen.Home))
    val stack = _stack.asStateFlow()

    private val _perm = MutableStateFlow(PermState())
    val perm = _perm.asStateFlow()

    private val _showLimits = MutableStateFlow(!prefs.getBoolean("seen_limits", false))
    val showLimits = _showLimits.asStateFlow()

    val allItems: StateFlow<List<MediaItem>> = db.media().observeAll()
        .conflate()
        .transform { emit(it); delay(400) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _filter = MutableStateFlow(GalleryFilter())
    val filter = _filter.asStateFlow()

    val gallery: StateFlow<GalleryData> = combine(allItems, _filter) { items, f -> buildGallery(items, f) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, GalleryData())

    private val _selection = MutableStateFlow<Set<Long>>(emptySet())
    val selection = _selection.asStateFlow()

    private val _columns = MutableStateFlow(3)
    val columns = _columns.asStateFlow()

    private val _fit = MutableStateFlow(false)
    val fit = _fit.asStateFlow()

    private val _export = MutableStateFlow<ExportUi?>(null)
    val export = _export.asStateFlow()

    val history: StateFlow<List<ExportRecord>> = db.exports().observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Snapshot shown in the full-screen viewer (stable even while a scan keeps adding items). */
    var viewerItems: List<MediaItem> = emptyList()
        private set
    var viewerStart: Int = 0
        private set

    private val _toast = MutableStateFlow<String?>(null)
    val toast = _toast.asStateFlow()
    fun consumeToast() { _toast.value = null }

    // -------------------------------------------------------------- navigation

    fun go(s: Screen) = _stack.update { it + s }
    fun back(): Boolean {
        if (_stack.value.size <= 1) return false
        if (_stack.value.last() is Screen.Gallery) _selection.value = emptySet()
        _stack.update { it.dropLast(1) }
        return true
    }
    fun home() { _selection.value = emptySet(); _stack.value = listOf(Screen.Home) }

    fun openGallery(preset: GalleryPreset) {
        _filter.value = when (preset) {
            GalleryPreset.ALL, GalleryPreset.HISTORICAL -> GalleryFilter()
            GalleryPreset.PHOTOS -> GalleryFilter(kind = MediaKind.PHOTO)
            GalleryPreset.VIDEOS -> GalleryFilter(kind = MediaKind.VIDEO)
            GalleryPreset.HIDDEN -> GalleryFilter(hiddenOnly = true)
            GalleryPreset.TRASH -> GalleryFilter(statuses = setOf(RecoveryStatus.RECYCLE_BIN))
            GalleryPreset.DUPLICATES -> GalleryFilter(duplicatesOnly = true, sort = SortOrder.LARGEST)
        }
        _selection.value = emptySet()
        go(Screen.Gallery(preset))
    }

    fun openViewer(index: Int) {
        viewerItems = gallery.value.flat
        viewerStart = index.coerceIn(0, (viewerItems.size - 1).coerceAtLeast(0))
        if (viewerItems.isNotEmpty()) go(Screen.Viewer)
    }

    // -------------------------------------------------------------- permissions

    fun refreshPermissions() {
        val ctx = getApplication<Application>()
        val media = ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        _perm.value = PermState(allFiles = Environment.isExternalStorageManager(), media = media)
    }

    fun dismissLimits() {
        prefs.edit().putBoolean("seen_limits", true).apply()
        _showLimits.value = false
    }

    // -------------------------------------------------------------- scanning

    fun startScan(type: ScanType) {
        val started = ScanManager.start(getApplication(), type)
        if (!started) _toast.value = "A scan is already running."
        if (_stack.value.lastOrNull() != Screen.Scan) go(Screen.Scan)
    }

    fun pauseScan() = ScanManager.pause()
    fun resumeScan() = ScanManager.resume()
    fun cancelScan() = ScanManager.cancel()

    fun clearResults() {
        if (ScanManager.isRunning()) { _toast.value = "Stop the scan before clearing results."; return }
        viewModelScope.launch(Dispatchers.IO) { db.media().clear() }
        _toast.value = "Results cleared (your files were not touched)."
    }

    // -------------------------------------------------------------- gallery

    fun setFilter(f: GalleryFilter) { _filter.value = f }
    fun updateFilter(block: (GalleryFilter) -> GalleryFilter) = _filter.update(block)
    fun cycleColumns() = _columns.update { if (it >= 4) 2 else it + 1 }
    fun toggleFit() = _fit.update { !it }

    fun toggleSelect(id: Long) = _selection.update { if (id in it) it - id else it + id }
    fun selectAll() { _selection.value = gallery.value.flat.map { it.id }.toSet() }
    fun clearSelection() { _selection.value = emptySet() }

    fun exportSelected(dest: Destination) {
        val ids = _selection.value
        val items = gallery.value.flat.filter { it.id in ids }
        exportItems(items, dest)
    }

    fun exportItems(items: List<MediaItem>, dest: Destination) {
        if (items.isEmpty()) return
        _export.value = ExportUi(ExportProgress(0, items.size, items.first().name))
        viewModelScope.launch {
            val summary = ExportManager(getApplication(), db).export(items, dest) { p ->
                _export.value = ExportUi(progress = p)
            }
            _export.value = ExportUi(summary = summary)
            _selection.value = emptySet()
        }
    }

    fun dismissExport() { _export.value = null }

    // -------------------------------------------------------------- trash restore

    fun restoreRequest(item: MediaItem): IntentSender? {
        val uri = item.contentUri ?: return null
        return try {
            MediaStore.createTrashRequest(getApplication<Application>().contentResolver, listOf(Uri.parse(uri)), false).intentSender
        } catch (e: Exception) {
            _toast.value = "Android would not allow restoring this item: ${e.message}"
            null
        }
    }

    fun onRestored(item: MediaItem) {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val uri = Uri.parse(item.contentUri ?: return@launch)
            var newPath = item.path
            try {
                ctx.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { c ->
                    if (c.moveToFirst()) newPath = c.getString(0) ?: newPath
                }
            } catch (e: Exception) {
            }
            val name = newPath.substringAfterLast('/')
            val info = PathClassifier.classify(newPath, emptySet())
            try {
                db.media().update(
                    item.copy(
                        path = newPath, name = name, trashed = false, source = info.source,
                        inGalleryIndex = true, status = if (item.damaged) RecoveryStatus.PARTIALLY_DAMAGED else RecoveryStatus.EXISTING
                    )
                )
            } catch (e: Exception) {
                db.media().deleteIds(listOf(item.id))
            }
            withContext(Dispatchers.Main) { _toast.value = "Restored to your Gallery." }
        }
    }

    // -------------------------------------------------------------- duplicate clean-up / removal

    val dupPlan: StateFlow<DuplicateCleaner.Plan> = allItems
        .map { DuplicateCleaner.plan(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, DuplicateCleaner.Plan())

    /** Set when Android's "Move to Recycle Bin?" approval dialog must be shown. */
    private val _trashRequest = MutableStateFlow<IntentSender?>(null)
    val trashRequest = _trashRequest.asStateFlow()

    private val _removing = MutableStateFlow(false)
    val removing = _removing.asStateFlow()

    private val trashQueue = ArrayDeque<List<MediaItem>>()
    private var currentChunk: List<MediaItem> = emptyList()
    private var movedCount = 0
    private var deletedCount = 0
    private var failedCount = 0

    data class RemovalPreview(val trashable: List<MediaItem>, val untracked: List<MediaItem>, val skippedInBin: Int, val bytes: Long)

    fun previewFor(items: List<MediaItem>): RemovalPreview {
        val live = items.filter { !it.trashed }
        return RemovalPreview(
            trashable = live.filter { it.contentUri != null },
            untracked = live.filter { it.contentUri == null },
            skippedInBin = items.size - live.size,
            bytes = live.sumOf { it.sizeBytes }
        )
    }

    fun selectedItems(): List<MediaItem> {
        val ids = _selection.value
        return gallery.value.flat.filter { it.id in ids }
    }

    /**
     * Moves [toTrash] to Android's Recycle Bin (Android asks the user to approve) and, only if the
     * user explicitly agreed, permanently deletes [toDeletePermanently] (files Android does not track).
     */
    fun startRemoval(toTrash: List<MediaItem>, toDeletePermanently: List<MediaItem>) {
        if (ScanManager.isRunning()) { _toast.value = "Wait for the scan to finish first."; return }
        if (_removing.value) return
        _removing.value = true
        movedCount = 0; deletedCount = 0; failedCount = 0
        trashQueue.clear()
        toTrash.chunked(400).forEach { trashQueue.addLast(it) }
        viewModelScope.launch {
            if (toDeletePermanently.isNotEmpty()) deletePermanently(toDeletePermanently)
            nextTrashChunk()
        }
    }

    private suspend fun deletePermanently(items: List<MediaItem>) = withContext(Dispatchers.IO) {
        val removed = ArrayList<MediaItem>()
        for (item in items) {
            val f = File(item.path)
            if (f.exists() && f.delete()) { deletedCount++; removed += item } else failedCount++
        }
        if (removed.isNotEmpty()) {
            db.media().deleteIds(removed.map { it.id })
            recountDuplicates(removed.mapNotNull { it.hash })
        }
    }

    private fun nextTrashChunk() {
        val next = trashQueue.removeFirstOrNull()
        if (next == null) { finishRemoval(); return }
        currentChunk = next
        val ctx = getApplication<Application>()
        try {
            val uris = next.mapNotNull { it.contentUri?.let { u -> Uri.parse(u) } }
            _trashRequest.value = MediaStore.createTrashRequest(ctx.contentResolver, uris, true).intentSender
        } catch (e: Exception) {
            failedCount += next.size
            nextTrashChunk()
        }
    }

    fun consumeTrashRequest() { _trashRequest.value = null }

    fun onTrashResult(approved: Boolean) {
        val chunk = currentChunk
        currentChunk = emptyList()
        if (!approved) {
            trashQueue.clear()
            finishRemoval(cancelled = true)
            return
        }
        viewModelScope.launch {
            markTrashed(chunk)
            movedCount += chunk.size
            nextTrashChunk()
        }
    }

    private suspend fun markTrashed(items: List<MediaItem>) = withContext(Dispatchers.IO) {
        val ctx = getApplication<Application>()
        val args = android.os.Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) }
        val updates = ArrayList<MediaItem>()
        val gone = ArrayList<Long>()
        for (item in items) {
            var newPath: String? = null
            try {
                ctx.contentResolver.query(Uri.parse(item.contentUri), arrayOf(MediaStore.MediaColumns.DATA), args, null)?.use { c ->
                    if (c.moveToFirst()) newPath = c.getString(0)
                }
            } catch (e: Exception) {
            }
            val p = newPath
            if (p == null) { gone += item.id; continue }
            updates += item.copy(
                path = p, trashed = true, status = RecoveryStatus.RECYCLE_BIN,
                source = SourceCategory.TRASH, inGalleryIndex = false, duplicateCount = 0
            )
        }
        for (u in updates) {
            try { db.media().update(u) } catch (e: Exception) { gone += u.id }
        }
        if (gone.isNotEmpty()) db.media().deleteIds(gone)
        recountDuplicates(items.mapNotNull { it.hash })
    }

    private suspend fun recountDuplicates(hashes: List<String>) {
        val distinct = hashes.distinct()
        for (chunk in distinct.chunked(400)) {
            val rows = db.media().byHashes(chunk)
            db.media().updateAll(DuplicateCounts.recount(rows))
        }
    }

    private fun finishRemoval(cancelled: Boolean = false) {
        _removing.value = false
        _trashRequest.value = null
        _selection.value = emptySet()
        val parts = mutableListOf<String>()
        if (movedCount > 0) parts += "$movedCount moved to Recycle Bin (restorable for 30 days)"
        if (deletedCount > 0) parts += "$deletedCount permanently deleted"
        if (failedCount > 0) parts += "$failedCount could not be removed"
        if (cancelled) parts += "you cancelled the rest"
        _toast.value = if (parts.isEmpty()) "Nothing was removed." else parts.joinToString(" · ")
    }

    // -------------------------------------------------------------- filtering

    private fun ageMatches(r: DateRange, item: MediaItem, now: Long): Boolean {
        val known = item.dateMillis > 0 && item.dateSource != DateSource.UNKNOWN
        if (r == DateRange.ALL) return true
        if (r == DateRange.UNKNOWN) return !known
        if (!known) return false
        val day = 24L * 3600 * 1000
        val year = 365L * day
        val age = now - item.dateMillis
        return when (r) {
            DateRange.LAST_24H -> age <= day
            DateRange.LAST_7D -> age <= 7 * day
            DateRange.LAST_30D -> age <= 30 * day
            DateRange.LAST_6M -> age <= 182 * day
            DateRange.LAST_YEAR -> age <= year
            DateRange.Y1_2 -> age in year..2 * year
            DateRange.Y2_3 -> age in 2 * year..3 * year
            DateRange.Y3_5 -> age in 3 * year..5 * year
            DateRange.OVER_5 -> age > 5 * year
            else -> true
        }
    }

    private fun matches(it: MediaItem, f: GalleryFilter, now: Long, q: String, cal: Calendar): Boolean {
        if (f.kind != null && it.kind != f.kind) return false
        if (f.statuses.isNotEmpty() && it.status !in f.statuses) return false
        if (f.sources.isNotEmpty() && it.source !in f.sources) return false
        if (f.hiddenOnly && !it.hiddenLocation && !it.extensionMismatch) return false
        if (f.duplicatesOnly && it.duplicateCount == 0) return false
        if (!ageMatches(f.dateRange, it, now)) return false
        if (f.year != null) {
            if (it.dateMillis <= 0) return false
            cal.timeInMillis = it.dateMillis
            if (cal.get(Calendar.YEAR) != f.year) return false
            if (f.month != null && cal.get(Calendar.MONTH) != f.month) return false
        }
        when (f.size) {
            SizeFilter.ANY -> {}
            SizeFilter.SMALL -> if (it.sizeBytes >= 100 * 1024) return false
            SizeFilter.MB1 -> if (it.sizeBytes <= 1L shl 20) return false
            SizeFilter.MB10 -> if (it.sizeBytes <= 10L shl 20) return false
            SizeFilter.MB100 -> if (it.sizeBytes <= 100L shl 20) return false
        }
        val dim = maxOf(it.width, it.height)
        when (f.resolution) {
            ResFilter.ANY -> {}
            ResFilter.LOW -> if (dim <= 0 || dim >= 640) return false
            ResFilter.HD -> if (dim < 1280) return false
            ResFilter.FHD -> if (dim < 1920) return false
            ResFilter.UHD -> if (dim < 3840) return false
        }
        if (q.isNotEmpty() && !it.name.lowercase().contains(q) && !it.path.lowercase().contains(q)) return false
        return true
    }

    private fun buildGallery(items: List<MediaItem>, f: GalleryFilter): GalleryData {
        val now = System.currentTimeMillis()
        val q = f.query.trim().lowercase()
        val cal = Calendar.getInstance()
        val years = items.asSequence().filter { it.dateMillis > 0 }.map { cal.timeInMillis = it.dateMillis; cal.get(Calendar.YEAR) }
            .distinct().sortedDescending().toList()
        val list = items.filter { matches(it, f, now, q, cal) }
        val sorted = when (f.sort) {
            SortOrder.NEWEST -> list.sortedWith(compareBy<MediaItem> { it.dateMillis <= 0 }.thenByDescending { it.dateMillis })
            SortOrder.OLDEST -> list.sortedWith(compareBy<MediaItem> { it.dateMillis <= 0 }.thenBy { it.dateMillis })
            SortOrder.LARGEST -> list.sortedByDescending { it.sizeBytes }
            SortOrder.SMALLEST -> list.sortedBy { it.sizeBytes }
        }
        val entries = ArrayList<GridEntry>(sorted.size + 64)
        val grouped = f.sort == SortOrder.NEWEST || f.sort == SortOrder.OLDEST
        if (grouped) {
            val months = arrayOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
            var lastKey = ""
            var headerIndex = -1
            var count = 0
            sorted.forEachIndexed { i, item ->
                val key: String
                val label: String
                if (item.dateMillis <= 0) { key = "unknown"; label = "Unknown date" } else {
                    cal.timeInMillis = item.dateMillis
                    val y = cal.get(Calendar.YEAR); val m = cal.get(Calendar.MONTH)
                    key = "$y-$m"; label = "${months[m]} $y"
                }
                if (key != lastKey) {
                    if (headerIndex >= 0) entries[headerIndex] = (entries[headerIndex] as GridEntry.Header).copy(count = count)
                    entries += GridEntry.Header(key, label, 0)
                    headerIndex = entries.size - 1
                    lastKey = key
                    count = 0
                }
                entries += GridEntry.Cell(item, i)
                count++
            }
            if (headerIndex >= 0) entries[headerIndex] = (entries[headerIndex] as GridEntry.Header).copy(count = count)
        } else {
            sorted.forEachIndexed { i, item -> entries += GridEntry.Cell(item, i) }
        }
        return GalleryData(entries, sorted, years, items.size)
    }
}
