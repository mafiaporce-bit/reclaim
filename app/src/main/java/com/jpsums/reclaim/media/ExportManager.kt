package com.jpsums.reclaim.media

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.jpsums.reclaim.data.DateSource
import com.jpsums.reclaim.data.ExportRecord
import com.jpsums.reclaim.data.MediaItem
import com.jpsums.reclaim.data.MediaKind
import com.jpsums.reclaim.data.ReclaimDatabase
import com.jpsums.reclaim.scan.FileSignature
import com.jpsums.reclaim.scan.PathClassifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.security.DigestInputStream
import java.security.MessageDigest

sealed class Destination(val label: String) {
    /** Pictures/RECLAIM and Movies/RECLAIM — shows up in the Gallery. */
    data object ReclaimFolder : Destination("RECLAIM folder (Gallery)")
    /** Any folder the user picks — internal, SD card or USB drive. */
    data class Tree(val uri: Uri, val name: String) : Destination(name)
}

data class ExportProgress(val done: Int, val total: Int, val current: String)

data class ExportSummary(
    val succeeded: Int,
    val verified: Int,
    val skippedDuplicates: Int,
    val failed: Int,
    val messages: List<String>
)

/**
 * Copies media out byte-for-byte (so original metadata is preserved), never overwrites
 * anything, and verifies every copy with SHA-256 against the source.
 */
class ExportManager(private val ctx: Context, private val db: ReclaimDatabase) {

    suspend fun export(
        items: List<MediaItem>,
        dest: Destination,
        onProgress: (ExportProgress) -> Unit
    ): ExportSummary = withContext(Dispatchers.IO) {
        var ok = 0
        var verified = 0
        var dup = 0
        var failed = 0
        val messages = mutableListOf<String>()
        items.forEachIndexed { index, item ->
            coroutineContext.ensureActive()
            onProgress(ExportProgress(index, items.size, item.name))
            val r = exportOne(item, dest)
            db.exports().insert(r)
            when {
                r.success && r.message?.startsWith(DUP_PREFIX) == true -> dup++
                r.success -> { ok++; if (r.verified) verified++ }
                else -> { failed++; messages += "${item.name}: ${r.message}" }
            }
        }
        onProgress(ExportProgress(items.size, items.size, ""))
        ExportSummary(ok, verified, dup, failed, messages)
    }

    private fun outputName(item: MediaItem): String {
        val clean = PathClassifier.cleanName(item.name)
        if (!item.extensionMismatch) return clean
        val sig = FileSignature.byFormat(item.format) ?: return clean
        val ext = FileSignature.extensionOf(clean)
        val base = if (ext.isEmpty()) clean else clean.substring(0, clean.length - ext.length - 1)
        return base + "." + sig.extensions.first()
    }

    private fun exportOne(item: MediaItem, dest: Destination): ExportRecord {
        val base = ExportRecord(
            itemId = item.id, sourcePath = item.path, sourceName = item.name, destination = dest.label,
            destUri = null, destName = null, sizeBytes = item.sizeBytes, sourceHash = null, destHash = null,
            verified = false, success = false, message = null
        )
        // 1. Hash the source first (also proves it is still readable)
        val sourceHash = try {
            item.hash ?: Hashing.sha256(ctx, item) ?: return base.copy(message = "Source file is no longer accessible.")
        } catch (e: Exception) {
            return base.copy(message = "Source could not be read: ${e.javaClass.simpleName}")
        }
        // 2. Duplicate prevention
        db.exports().findVerifiedSync(sourceHash)?.let {
            return base.copy(success = true, verified = true, sourceHash = sourceHash, destHash = it.destHash,
                destUri = it.destUri, destName = it.destName,
                message = "$DUP_PREFIX an identical copy was already recovered and verified (${it.destName}).")
        }
        val name = outputName(item)
        val mime = FileSignature.byFormat(item.format)?.mime ?: item.mimeType
        // 3. Create the destination (never overwrites: providers pick a new name on collision)
        val created: Pair<Uri, Boolean> = try {
            when (dest) {
                is Destination.ReclaimFolder -> createInMediaStore(item, name, mime)
                is Destination.Tree -> createInTree(dest.uri, name, mime) to false
            }
        } catch (e: Exception) {
            return base.copy(sourceHash = sourceHash, message = "Could not create destination file: ${e.message ?: e.javaClass.simpleName}")
        }
        val (outUri, pending) = created
        // 4. Copy byte-for-byte while hashing
        val copyHash = try {
            val md = MessageDigest.getInstance("SHA-256")
            val input = Hashing.openSource(ctx, item) ?: throw IllegalStateException("source vanished")
            input.use { ins ->
                DigestInputStream(ins, md).use { din ->
                    ctx.contentResolver.openOutputStream(outUri, "w")!!.use { out -> din.copyTo(out, 256 * 1024) }
                }
            }
            Hashing.hex(md.digest())
        } catch (e: Exception) {
            discardFailed(outUri, dest)
            return base.copy(sourceHash = sourceHash, message = "Copy failed: ${e.message ?: e.javaClass.simpleName}")
        }
        if (pending) {
            try {
                ctx.contentResolver.update(outUri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
            }
        }
        // 5. Re-read the written file and verify
        val destHash = try {
            ctx.contentResolver.openInputStream(outUri)?.use { Hashing.sha256(it) }
        } catch (e: Exception) { null }
        val destName = displayName(outUri) ?: name
        val isVerified = destHash != null && destHash == sourceHash && copyHash == sourceHash
        return base.copy(
            success = true, verified = isVerified, sourceHash = sourceHash, destHash = destHash,
            destUri = outUri.toString(), destName = destName,
            message = if (isVerified) "Verified: SHA-256 matches the source."
            else "Copied, but verification did not match — keep the original and try again."
        )
    }

    private fun createInMediaStore(item: MediaItem, name: String, mime: String): Pair<Uri, Boolean> {
        val isVideo = item.kind == MediaKind.VIDEO
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, if (isVideo) "Movies/RECLAIM" else "Pictures/RECLAIM")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            if (item.dateMillis > 0 && item.dateSource != DateSource.UNKNOWN && item.dateSource != DateSource.FILE_MODIFIED) {
                put(MediaStore.MediaColumns.DATE_TAKEN, item.dateMillis)
            }
        }
        val collection = if (isVideo) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = try {
            ctx.contentResolver.insert(collection, values)
        } catch (e: IllegalArgumentException) {
            null
        }
        if (uri != null) return uri to true
        // Formats the Gallery collection refuses (some RAW types) go to Download/RECLAIM instead.
        val dl = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/RECLAIM")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val u = ctx.contentResolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), dl)
            ?: throw IllegalStateException("Android refused to create the file")
        return u to true
    }

    private fun createInTree(tree: Uri, name: String, mime: String): Uri {
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        return DocumentsContract.createDocument(ctx.contentResolver, parent, mime, name)
            ?: throw IllegalStateException("The selected folder refused the new file")
    }

    /** Only removes the incomplete copy RECLAIM itself just created — never a user file. */
    private fun discardFailed(uri: Uri, dest: Destination) {
        try {
            if (dest is Destination.Tree) DocumentsContract.deleteDocument(ctx.contentResolver, uri)
            else ctx.contentResolver.delete(uri, null, null)
        } catch (e: Exception) {
        }
    }

    private fun displayName(uri: Uri): String? = try {
        ctx.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (e: Exception) { null }

    companion object {
        const val DUP_PREFIX = "Skipped:"
    }
}
