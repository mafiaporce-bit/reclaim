package com.jpsums.reclaim.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.exifinterface.media.ExifInterface
import com.jpsums.reclaim.data.MediaItem
import com.jpsums.reclaim.data.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile

/** How trustworthy the preview is. Shown to the user — never hidden. */
enum class PreviewQuality(val label: String?) {
    FULL(null),
    PARTIAL("Partial preview — file is damaged"),
    EMBEDDED("Embedded thumbnail only"),
    NONE("No visual data could be decoded")
}

data class Thumb(val bitmap: Bitmap?, val quality: PreviewQuality)

/**
 * Decodes real thumbnails from the file's own data. If decoding fails it tries partial decoding,
 * then embedded thumbnails, then intact JPEG streams inside the file. It never invents an image.
 */
object ThumbnailLoader {
    private val maxKb = (Runtime.getRuntime().maxMemory() / 1024 / 6).toInt()
    private val cache = object : LruCache<String, Thumb>(maxKb) {
        override fun sizeOf(key: String, value: Thumb): Int =
            (value.bitmap?.allocationByteCount ?: 0) / 1024 + 1
    }
    private val decodeSlots = Semaphore(4)

    private fun key(item: MediaItem, px: Int) = "${item.id}:${item.modifiedMillis}:${item.sizeBytes}:$px"

    fun cached(item: MediaItem, px: Int): Thumb? = cache.get(key(item, px))

    suspend fun thumbnail(ctx: Context, item: MediaItem, px: Int): Thumb {
        cache.get(key(item, px))?.let { return it }
        val t = decodeSlots.withPermit {
            withContext(Dispatchers.IO) {
                try {
                    if (item.kind == MediaKind.PHOTO) loadImage(ctx, item, px) else loadVideoFrame(ctx, item, px)
                } catch (e: Throwable) {
                    Thumb(null, PreviewQuality.NONE)
                }
            }
        }
        cache.put(key(item, px), t)
        return t
    }

    /** Larger image for the full-screen viewer (not cached in the grid cache). */
    suspend fun fullImage(ctx: Context, item: MediaItem, maxPx: Int = 2560): Thumb =
        withContext(Dispatchers.IO) {
            try { loadImage(ctx, item, maxPx) } catch (e: Throwable) { Thumb(null, PreviewQuality.NONE) }
        }

    private fun uriOf(item: MediaItem): Uri? = item.contentUri?.let { Uri.parse(it) }
    private fun readable(item: MediaItem) = File(item.path).canRead()

    // ------------------------------------------------------------------ images

    private fun loadImage(ctx: Context, item: MediaItem, target: Int): Thumb {
        val file = File(item.path)
        // 1. Normal decode (handles HEIC, AVIF, WEBP, GIF, DNG and EXIF rotation), with partial-image support
        try {
            var partial = false
            val src = if (readable(item)) ImageDecoder.createSource(file)
            else ImageDecoder.createSource(ctx.contentResolver, uriOf(item) ?: throw IllegalStateException("no uri"))
            val bmp = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                var sample = 1
                while (maxOf(w, h) / (sample * 2) >= target) sample *= 2
                decoder.setTargetSampleSize(sample)
                decoder.setOnPartialImageListener { _ ->
                    partial = true
                    true
                }
            }
            return Thumb(bmp, if (partial || item.damaged) PreviewQuality.PARTIAL else PreviewQuality.FULL)
        } catch (e: Throwable) {
            // fall through
        }
        if (!readable(item)) return Thumb(null, PreviewQuality.NONE)

        // 2. BitmapFactory (more tolerant with some truncated files) + manual EXIF rotation
        try {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(item.path, o)
            if (o.outWidth > 0) {
                var sample = 1
                while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= target) sample *= 2
                val bmp = BitmapFactory.decodeFile(item.path, BitmapFactory.Options().apply { inSampleSize = sample })
                if (bmp != null) return Thumb(rotate(bmp, exifRotation(file)), if (item.damaged) PreviewQuality.PARTIAL else PreviewQuality.FULL)
            }
        } catch (e: Throwable) {
        }

        // 3. Embedded EXIF thumbnail
        try {
            val exif = ExifInterface(file)
            val tb = exif.thumbnailBitmap
            if (tb != null) return Thumb(rotate(tb, exif.rotationDegrees), PreviewQuality.EMBEDDED)
        } catch (e: Throwable) {
        }

        // 4. Intact JPEG stream inside the file (RAW previews, damaged containers)
        extractEmbeddedJpeg(file, target)?.let { return Thumb(it, PreviewQuality.EMBEDDED) }

        return Thumb(null, PreviewQuality.NONE)
    }

    private fun exifRotation(file: File): Int = try { ExifInterface(file).rotationDegrees } catch (e: Throwable) { 0 }

    private fun rotate(b: Bitmap, deg: Int): Bitmap {
        if (deg == 0) return b
        val m = Matrix().apply { postRotate(deg.toFloat()) }
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
    }

    /** Searches the first 8 MB for a JPEG start marker and decodes the largest valid one found. */
    private fun extractEmbeddedJpeg(file: File, target: Int): Bitmap? {
        try {
            RandomAccessFile(file, "r").use { raf ->
                val n = minOf(raf.length(), 8L * 1024 * 1024).toInt()
                if (n < 1024) return null
                val buf = ByteArray(n)
                raf.readFully(buf)
                var best: Bitmap? = null
                var i = 1
                var tries = 0
                while (i < n - 3 && tries < 12) {
                    if (buf[i] == 0xFF.toByte() && buf[i + 1] == 0xD8.toByte() && buf[i + 2] == 0xFF.toByte()) {
                        tries++
                        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(buf, i, n - i, o)
                        if (o.outWidth > 0 && (best == null || o.outWidth > best.width)) {
                            var sample = 1
                            while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= target) sample *= 2
                            val bmp = BitmapFactory.decodeByteArray(buf, i, n - i, BitmapFactory.Options().apply { inSampleSize = sample })
                            if (bmp != null) best = bmp
                        }
                    }
                    i++
                }
                return best
            }
        } catch (e: Throwable) {
            return null
        }
    }

    // ------------------------------------------------------------------ video

    private fun openRetriever(ctx: Context, item: MediaItem): MediaMetadataRetriever {
        val r = MediaMetadataRetriever()
        if (readable(item)) r.setDataSource(item.path) else r.setDataSource(ctx, uriOf(item))
        return r
    }

    private fun loadVideoFrame(ctx: Context, item: MediaItem, target: Int): Thumb {
        val r = try { openRetriever(ctx, item) } catch (e: Throwable) { return Thumb(null, PreviewQuality.NONE) }
        try {
            val durMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: item.durationMs
            val positionsMs = if (durMs > 0) listOf(minOf(1000L, durMs / 10), durMs / 4, durMs / 2, durMs * 3 / 4)
            else listOf(0L)
            var fallback: Bitmap? = null
            for (ms in positionsMs.distinct()) {
                val f = try {
                    r.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, target, target)
                } catch (e: Throwable) { null } ?: continue
                if (!isMostlyBlack(f)) return Thumb(f, if (item.damaged) PreviewQuality.PARTIAL else PreviewQuality.FULL)
                if (fallback == null) fallback = f
            }
            if (fallback != null) return Thumb(fallback, if (item.damaged) PreviewQuality.PARTIAL else PreviewQuality.FULL)
            r.embeddedPicture?.let { bytes ->
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { return Thumb(it, PreviewQuality.EMBEDDED) }
            }
            return Thumb(null, PreviewQuality.NONE)
        } finally {
            try { r.release() } catch (e: Throwable) {}
        }
    }

    /** Frames for the filmstrip, evenly spread through the video. */
    suspend fun filmstrip(ctx: Context, item: MediaItem, count: Int = 8, px: Int = 220): List<Pair<Long, Bitmap>> =
        withContext(Dispatchers.IO) {
            val out = mutableListOf<Pair<Long, Bitmap>>()
            val r = try { openRetriever(ctx, item) } catch (e: Throwable) { return@withContext out }
            try {
                val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
                if (dur <= 0) return@withContext out
                for (i in 0 until count) {
                    val ms = dur * (2 * i + 1) / (2 * count)
                    val f = try {
                        r.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, px, px)
                    } catch (e: Throwable) { null }
                    if (f != null) out += ms to f
                }
            } finally {
                try { r.release() } catch (e: Throwable) {}
            }
            out
        }

    private fun isMostlyBlack(b: Bitmap): Boolean {
        if (b.config == Bitmap.Config.HARDWARE) return false
        var sum = 0L
        var max = 0
        var n = 0
        val stepX = maxOf(1, b.width / 16)
        val stepY = maxOf(1, b.height / 16)
        var y = 0
        while (y < b.height) {
            var x = 0
            while (x < b.width) {
                val c = b.getPixel(x, y)
                val l = (((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
                sum += l; if (l > max) max = l; n++
                x += stepX
            }
            y += stepY
        }
        return n > 0 && sum / n < 16 && max < 48
    }
}
