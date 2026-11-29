package com.jpsums.reclaim.scan

import android.content.ContentUris
import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.jpsums.reclaim.data.DateSource
import com.jpsums.reclaim.data.MediaItem
import com.jpsums.reclaim.data.MediaKind
import com.jpsums.reclaim.data.ReclaimDatabase
import com.jpsums.reclaim.data.RecoveryStatus
import com.jpsums.reclaim.data.ScanSession
import com.jpsums.reclaim.data.ScanType
import com.jpsums.reclaim.data.SourceCategory
import com.jpsums.reclaim.media.Hashing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The real scanning engine. It reads Android's media index and the filesystem directly,
 * identifies media by file signature and validates structure before classifying anything.
 */
class ScanEngine(
    private val ctx: Context,
    private val db: ReclaimDatabase,
    private val manager: ScanManager
) {
    private val dao = db.media()
    private var scanId = 0L
    private var examined = 0L
    private val galleryIndex = HashSet<String>()
    private val nomediaDirs = HashSet<String>()
    private val visitedDirs = HashSet<String>()
    private val pending = ArrayList<MediaItem>()
    private var lastThrottleCheck = 0L
    private var lastUiUpdate = 0L

    private val root: File = Environment.getExternalStorageDirectory()
    private val allFiles: Boolean get() = Environment.isExternalStorageManager()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val analysisDispatcher = Dispatchers.IO.limitedParallelism(3)

    suspend fun run(type: ScanType) {
        val started = System.currentTimeMillis()
        scanId = db.scans().insert(ScanSession(type = type, startedAt = started))
        var finalState = "COMPLETE"
        try {
            if (!allFiles) {
                manager.warn(
                    if (type == ScanType.DEEP) "All files access is not granted — Deep Scan is limited to media Android shares with RECLAIM. Hidden, .nomedia and mislabeled files cannot be examined."
                    else "All files access is not granted — only media visible to Android's media index can be examined."
                )
            }
            manager.warn("Android/data and Android/obb are blocked by Android for every app (app sandboxing). RECLAIM does not bypass this.")

            stage("Reading Android media index", "Gallery & Recycle Bin")
            scanMediaStore()
            flush()

            stage("Examining storage folders", "")
            if (type == ScanType.QUICK) {
                for ((label, dir) in quickRoots()) {
                    stage("Examining storage folders", label)
                    walk(dir, deep = false)
                }
            } else {
                for ((label, dir) in deepRoots()) {
                    stage("Deep scanning storage", label)
                    walk(dir, deep = true)
                }
            }
            flush()

            enrich()
            findDuplicates()
            cleanup()
            refreshCounts()
        } catch (e: Throwable) {
            finalState = if (e is kotlinx.coroutines.CancellationException) "CANCELLED" else "FAILED"
            throw e
        } finally {
            withContext(NonCancellable) {
                try { flush() } catch (ignored: Exception) {}
                val s = manager.state.value
                db.scans().update(
                    ScanSession(
                        id = scanId, type = type, startedAt = started, endedAt = System.currentTimeMillis(),
                        state = finalState, filesExamined = examined, photos = s.photos, videos = s.videos
                    )
                )
            }
        }
    }

    private fun stage(stage: String, source: String, progress: Float? = null) =
        manager.update { it.copy(stage = stage, currentSource = source, progress = progress) }

    // ---------------------------------------------------------------- roots

    private fun quickRoots(): List<Pair<String, File>> {
        val names = listOf(
            "DCIM" to "DCIM / Camera / Screen recordings",
            "Pictures" to "Pictures & Screenshots",
            "Movies" to "Movies",
            "Download" to "Downloads",
            "Bluetooth" to "Bluetooth transfers",
            "Android/media" to "App media (WhatsApp, Telegram…)",
            "Android/.Trash" to "Recycle Bin folders",
            "WhatsApp" to "WhatsApp (legacy folder)",
            "Telegram" to "Telegram",
            "Snapchat" to "Snapchat",
            "Documents" to "Documents"
        )
        return names.map { (rel, label) -> label to File(root, rel) }.filter { it.second.exists() }
    }

    private fun deepRoots(): List<Pair<String, File>> {
        val roots = mutableListOf("Internal storage" to root)
        try {
            val sm = ctx.getSystemService(StorageManager::class.java)
            for (v in sm.storageVolumes) {
                val dir = v.directory ?: continue
                if (dir.absolutePath != root.absolutePath && dir.canRead()) {
                    roots += (v.getDescription(ctx) ?: "External storage") to dir
                }
            }
        } catch (e: Exception) {
            manager.warn("External volumes could not be listed: ${e.javaClass.simpleName}")
        }
        return roots
    }

    // ---------------------------------------------------------------- MediaStore

    private suspend fun scanMediaStore() {
        val collections = listOf(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI to MediaKind.PHOTO,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI to MediaKind.VIDEO
        )
        for ((uri, kind) in collections) {
            val cols = mutableListOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DATA,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_TAKEN,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.IS_TRASHED,
                MediaStore.MediaColumns.MIME_TYPE
            )
            val args = Bundle().apply {
                putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
                putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
            }
            val cursor = try {
                ctx.contentResolver.query(uri, cols.toTypedArray(), args, null)
            } catch (e: SecurityException) {
                manager.warn("Permission to read ${if (kind == MediaKind.PHOTO) "photos" else "videos"} was denied.")
                null
            } catch (e: Exception) {
                manager.warn("Android media index could not be read: ${e.javaClass.simpleName}")
                null
            } ?: continue

            cursor.use { c ->
                val iId = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val iData = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
                val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val iTaken = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
                val iMod = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                val iTrash = c.getColumnIndexOrThrow(MediaStore.MediaColumns.IS_TRASHED)
                val iMime = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                while (c.moveToNext()) {
                    manager.checkpoint()
                    throttle()
                    val path = c.getString(iData) ?: continue
                    val id = c.getLong(iId)
                    val trashed = c.getInt(iTrash) == 1
                    val file = File(path)
                    val name = c.getString(iName) ?: file.name
                    val size = c.getLong(iSize).takeIf { it > 0 } ?: file.length()
                    val modified = c.getLong(iMod) * 1000L
                    val taken = c.getLong(iTaken)
                    val contentUri = ContentUris.withAppendedId(uri, id).toString()
                    examined++

                    val header = FileSignature.readHeader(file)
                    val ext = FileSignature.extensionOf(PathClassifier.cleanName(name))
                    val sig = header?.let { FileSignature.detect(it, ext, size) }
                        ?: FileSignature.byMime(c.getString(iMime))
                        ?: continue
                    if (!trashed) galleryIndex += path
                    val info = PathClassifier.classify(path, nomediaDirs, trashed)

                    val (date, dateSrc) = when {
                        taken > 0 -> taken to DateSource.MEDIASTORE
                        else -> initialDate(name, modified)
                    }
                    queue(
                        MediaItem(
                            path = path, contentUri = contentUri, name = name, sizeBytes = size,
                            kind = sig.kind, format = sig.format, mimeType = sig.mime,
                            extensionMismatch = header != null && FileSignature.isMismatch(sig, ext),
                            source = info.source, trashed = info.trash, inGalleryIndex = !trashed,
                            hiddenLocation = info.hidden || info.nomedia,
                            status = if (info.trash) RecoveryStatus.RECYCLE_BIN else RecoveryStatus.UNVERIFIED,
                            dateMillis = date, dateSource = dateSrc, modifiedMillis = modified
                        )
                    )
                    tickUi()
                }
            }
        }
    }

    private fun initialDate(name: String, modified: Long): Pair<Long, DateSource> {
        DateResolver.fromFilename(name)?.let { return it to DateSource.FILENAME }
        return if (modified > 0) modified to DateSource.FILE_MODIFIED else 0L to DateSource.UNKNOWN
    }

    // ---------------------------------------------------------------- filesystem

    private fun isBlocked(dir: File): Boolean {
        val p = dir.absolutePath.lowercase()
        return p.endsWith("/android/data") || p.endsWith("/android/obb") ||
            p.contains("/android/data/") || p.contains("/android/obb/")
    }

    private suspend fun walk(start: File, deep: Boolean) {
        val stack = ArrayDeque<File>()
        stack.addLast(start)
        var inaccessible = 0
        while (stack.isNotEmpty()) {
            manager.checkpoint()
            throttle()
            val dir = stack.removeLast()
            if (isBlocked(dir)) continue
            val canonical = try { dir.canonicalPath } catch (e: Exception) { dir.absolutePath }
            if (!visitedDirs.add(canonical)) continue
            val children = try { dir.listFiles() } catch (e: SecurityException) { null }
            if (children == null) {
                inaccessible++
                continue
            }
            if (children.any { it.name == ".nomedia" }) nomediaDirs += dir.absolutePath
            for (f in children) {
                if (f.isDirectory) {
                    stack.addLast(f)
                } else {
                    manager.checkpoint()
                    examineFile(f, deep)
                }
            }
            if (pending.size >= 300) flush()
        }
        if (inaccessible > 0) manager.warn("$inaccessible folder(s) could not be opened and were skipped.")
    }

    private suspend fun examineFile(f: File, deep: Boolean) {
        examined++
        tickUi()
        val name = f.name
        if (name == ".nomedia") return
        val len = f.length()
        if (len < 512) return
        val ext = FileSignature.extensionOf(PathClassifier.cleanName(name))
        // Quick Scan looks at media extensions and extension-less files; Deep Scan sniffs every file.
        if (!deep && ext.isNotEmpty() && ext !in FileSignature.MEDIA_EXTENSIONS) return
        val header = FileSignature.readHeader(f) ?: return
        val sig = FileSignature.detect(header, ext, len) ?: return
        val path = f.absolutePath
        val info = PathClassifier.classify(path, nomediaDirs)
        val modified = f.lastModified()
        val (date, dateSrc) = initialDate(name, modified)
        val indexed = path in galleryIndex
        queue(
            MediaItem(
                path = path, name = name, sizeBytes = len, kind = sig.kind, format = sig.format,
                mimeType = sig.mime, extensionMismatch = FileSignature.isMismatch(sig, ext),
                source = info.source, trashed = info.trash, inGalleryIndex = indexed,
                hiddenLocation = info.hidden || info.nomedia,
                status = if (info.trash) RecoveryStatus.RECYCLE_BIN else RecoveryStatus.UNVERIFIED,
                dateMillis = date, dateSource = dateSrc, modifiedMillis = modified
            )
        )
    }

    private suspend fun queue(item: MediaItem) {
        pending += item
        if (pending.size >= 300) flush()
    }

    /** Insert new items, refresh ones seen before (keeping their analysis if the file is unchanged). */
    private suspend fun flush() {
        if (pending.isEmpty()) return
        val batch = pending.distinctBy { it.path }
        pending.clear()
        for (chunk in batch.chunked(400)) {
            val existing = dao.findByPaths(chunk.map { it.path }).associateBy { it.path }
            val inserts = ArrayList<MediaItem>()
            val updates = ArrayList<MediaItem>()
            for (n in chunk) {
                val e = existing[n.path]
                when {
                    e == null -> inserts += n.copy(lastSeenScan = scanId)
                    e.sizeBytes == n.sizeBytes && e.modifiedMillis == n.modifiedMillis && e.trashed == n.trashed -> {
                        // Keep a better (MediaStore) date and content URI if this pass lacks them.
                        val keepDate = e.enriched || (e.dateSource == DateSource.MEDIASTORE && n.dateSource != DateSource.MEDIASTORE)
                        updates += e.copy(
                            lastSeenScan = scanId,
                            contentUri = n.contentUri ?: e.contentUri,
                            inGalleryIndex = n.inGalleryIndex,
                            hiddenLocation = n.hiddenLocation,
                            dateMillis = if (keepDate) e.dateMillis else n.dateMillis,
                            dateSource = if (keepDate) e.dateSource else n.dateSource
                        )
                    }
                    else -> updates += n.copy(id = e.id, contentUri = n.contentUri ?: e.contentUri, lastSeenScan = scanId)
                }
            }
            if (inserts.isNotEmpty()) dao.insertAll(inserts)
            if (updates.isNotEmpty()) dao.updateAll(updates)
        }
        refreshCounts()
    }

    private suspend fun refreshCounts() {
        val kinds = dao.kindCounts(scanId).associate { it.kind to it.n }
        val statuses = dao.statusCounts(scanId).associate { it.status to it.n }
        val hidden = dao.hiddenCount(scanId)
        manager.update {
            it.copy(
                filesExamined = examined,
                photos = kinds[MediaKind.PHOTO] ?: 0,
                videos = kinds[MediaKind.VIDEO] ?: 0,
                thumbnails = statuses[RecoveryStatus.THUMBNAIL_ONLY] ?: 0,
                damaged = statuses[RecoveryStatus.PARTIALLY_DAMAGED] ?: 0,
                backups = statuses[RecoveryStatus.BACKUP_AVAILABLE] ?: 0,
                trashed = statuses[RecoveryStatus.RECYCLE_BIN] ?: 0,
                hidden = hidden
            )
        }
    }

    private fun tickUi() {
        val now = System.currentTimeMillis()
        if (now - lastUiUpdate > 250) {
            lastUiUpdate = now
            manager.update { it.copy(filesExamined = examined) }
        }
    }

    // ---------------------------------------------------------------- battery & thermal

    private suspend fun throttle() {
        val now = System.currentTimeMillis()
        if (now - lastThrottleCheck < 2000) return
        lastThrottleCheck = now
        var msg: String? = null
        var pause = 0L
        try {
            val pm = ctx.getSystemService(PowerManager::class.java)
            if (pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) {
                msg = "Phone is hot — scanning slowed down to cool off."
                pause = 3000
            } else if (pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE) {
                msg = "Phone is warm — scanning a little slower."
                pause = 500
            }
            val bm = ctx.getSystemService(BatteryManager::class.java)
            val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            if (level in 0..15 && !bm.isCharging) {
                msg = (msg?.plus(" ") ?: "") + "Battery is low ($level%) — scanning slowly. Plug in to go faster."
                pause = maxOf(pause, 800)
            }
        } catch (e: Exception) {
        }
        manager.update { it.copy(throttle = msg) }
        if (pause > 0) delay(pause)
    }

    // ---------------------------------------------------------------- analysis

    private suspend fun enrich() {
        val total = dao.pendingEnrichmentCount()
        if (total == 0) return
        var done = 0
        stage("Validating files & reading metadata", "", 0f)
        while (true) {
            manager.checkpoint()
            throttle()
            val batch = dao.pendingEnrichment(60)
            if (batch.isEmpty()) break
            val results = coroutineScope {
                batch.map { item -> async(analysisDispatcher) { analyzeSafely(item) } }.awaitAll()
            }
            val deletes = results.filter { it.second }.map { it.first.id }
            val updates = results.filter { !it.second }.map { it.first }
            if (updates.isNotEmpty()) dao.updateAll(updates)
            if (deletes.isNotEmpty()) dao.deleteIds(deletes)
            done += batch.size
            refreshCounts()
            stage("Validating files & reading metadata", batch.last().name, (done.toFloat() / total).coerceAtMost(1f))
        }
    }

    /** Returns the analysed item and whether it should be removed (not actually a photo/video). */
    private fun analyzeSafely(item: MediaItem): Pair<MediaItem, Boolean> = try {
        analyze(item)
    } catch (e: Throwable) {
        item.copy(enriched = true, note = "Analysis failed: ${e.javaClass.simpleName}",
            status = classify(item, damaged = item.damaged, thumbOnly = false)) to false
    }

    private fun analyze(item: MediaItem): Pair<MediaItem, Boolean> {
        val file = File(item.path)
        val readable = file.canRead()
        if (!file.exists() && item.contentUri == null) {
            return item.copy(enriched = true, note = "File is no longer present at its original location.") to false
        }
        val sig = FileSignature.byFormat(item.format) ?: FileSignature.JPEG
        val integrity = if (readable) FileSignature.checkIntegrity(file, sig)
        else Integrity(false, "Structure check skipped — no direct file access.")
        val notes = mutableListOf<String>()
        integrity.note?.let { notes += it }
        var damaged = integrity.damaged
        var width = 0
        var height = 0
        var duration = 0L
        var date = item.dateMillis
        var dateSrc = item.dateSource

        if (item.kind == MediaKind.PHOTO) {
            if (readable) {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(item.path, o)
                width = o.outWidth; height = o.outHeight
            }
            try {
                val exif = if (readable) ExifInterface(file) else
                    ctx.contentResolver.openInputStream(Uri.parse(item.contentUri))?.use { ExifInterface(it) }
                if (exif != null) {
                    if (width <= 0) {
                        width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
                        height = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
                    }
                    val rot = exif.rotationDegrees
                    if (rot == 90 || rot == 270) { val t = width; width = height; height = t }
                    val exifDate = DateResolver.parseExif(exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
                        ?: DateResolver.parseExif(exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED))
                    if (exifDate != null) { date = exifDate; dateSrc = DateSource.EXIF }
                }
            } catch (e: Exception) {
                // no EXIF is normal for PNG / GIF / screenshots
            }
            if (width <= 0 && sig.format !in setOf("RAW", "DNG", "TIFF", "AVIF", "HEIF")) {
                damaged = true
                notes += "Image header could not be decoded."
            }
        } else {
            val r = MediaMetadataRetriever()
            try {
                if (readable) r.setDataSource(item.path) else r.setDataSource(ctx, Uri.parse(item.contentUri))
                val hasVideo = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
                val hasAudio = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                if (hasVideo != "yes" && hasAudio == "yes") {
                    return item to true // audio-only container, not a video
                }
                width = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                height = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                if (rot == 90 || rot == 270) { val t = width; width = height; height = t }
                duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
                DateResolver.parseVideoDate(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE))?.let {
                    date = it; dateSrc = DateSource.VIDEO_METADATA
                }
                if (duration <= 0 && !damaged) {
                    damaged = true
                    notes += "Video duration could not be read."
                }
            } catch (e: Exception) {
                damaged = true
                notes += "Video container could not be opened by Android's media framework."
            } finally {
                try { r.release() } catch (ignored: Exception) {}
            }
        }

        if (dateSrc == DateSource.UNKNOWN || dateSrc == DateSource.FILE_MODIFIED) {
            DateResolver.fromFilename(item.name)?.let { date = it; dateSrc = DateSource.FILENAME }
        }

        val maxDim = maxOf(width, height)
        val thumbOnly = item.kind == MediaKind.PHOTO && maxDim in 1..640 &&
            (item.source == SourceCategory.CACHE || item.name.contains("thumb", ignoreCase = true) ||
                item.path.contains("/.thumbnails/", ignoreCase = true))
        if (thumbOnly) notes += "Reduced-resolution preview (${width}×${height})."
        if (item.extensionMismatch) {
            val ext = FileSignature.extensionOf(item.name)
            notes += if (ext.isEmpty()) "File has no extension; its bytes are ${sig.format}."
            else "Named .$ext but its bytes are ${sig.format}."
        }

        val updated = item.copy(
            width = width.coerceAtLeast(0), height = height.coerceAtLeast(0), durationMs = duration,
            dateMillis = date, dateSource = dateSrc, damaged = damaged,
            note = notes.joinToString(" ").ifBlank { null }, enriched = true
        )
        return updated.copy(status = classify(updated, damaged, thumbOnly)) to false
    }

    private fun classify(item: MediaItem, damaged: Boolean, thumbOnly: Boolean): RecoveryStatus = when {
        item.trashed -> RecoveryStatus.RECYCLE_BIN
        damaged -> RecoveryStatus.PARTIALLY_DAMAGED
        thumbOnly -> RecoveryStatus.THUMBNAIL_ONLY
        item.source == SourceCategory.BACKUP -> RecoveryStatus.BACKUP_AVAILABLE
        item.inGalleryIndex -> RecoveryStatus.EXISTING
        else -> RecoveryStatus.ORIGINAL_AVAILABLE
    }

    // ---------------------------------------------------------------- duplicates

    private suspend fun findDuplicates() {
        val sizes = dao.duplicateSizes()
        if (sizes.isEmpty()) return
        sizes.forEachIndexed { i, size ->
            manager.checkpoint()
            throttle()
            stage("Checking for duplicate files", "", i.toFloat() / sizes.size)
            val group = dao.bySize(size)
            val hashed = group.map { item ->
                if (item.hash != null) item else {
                    val h = try { Hashing.sha256(ctx, item) } catch (e: Exception) { null }
                    item.copy(hash = h)
                }
            }
            val counts = hashed.filter { it.hash != null }.groupingBy { it.hash!! }.eachCount()
            dao.updateAll(hashed.map { it.copy(duplicateCount = ((it.hash?.let { h -> counts[h] } ?: 1) - 1).coerceAtLeast(0)) })
        }
    }

    // ---------------------------------------------------------------- cleanup

    /** Removes result rows (never files) whose source no longer exists on the device. */
    private suspend fun cleanup() {
        stage("Tidying results", "")
        val stale = dao.notSeenSince(scanId).filter { !File(it.path).exists() }.map { it.id }
        stale.chunked(500).forEach { dao.deleteIds(it) }
    }
}
