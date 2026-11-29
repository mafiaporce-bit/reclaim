package com.jpsums.reclaim.scan

import com.jpsums.reclaim.data.MediaKind
import java.io.File
import java.io.RandomAccessFile

data class Signature(
    val format: String,
    val kind: MediaKind,
    val mime: String,
    val extensions: Set<String>
)

data class Integrity(val damaged: Boolean, val note: String?)

/**
 * Identifies photos and videos from their actual bytes (magic numbers and container
 * structures), not from the file extension.
 */
object FileSignature {
    const val HEADER_BYTES = 512

    val JPEG = Signature("JPEG", MediaKind.PHOTO, "image/jpeg", setOf("jpg", "jpeg", "jpe", "jfif"))
    val PNG = Signature("PNG", MediaKind.PHOTO, "image/png", setOf("png"))
    val GIF = Signature("GIF", MediaKind.PHOTO, "image/gif", setOf("gif"))
    val WEBP = Signature("WEBP", MediaKind.PHOTO, "image/webp", setOf("webp"))
    val HEIF = Signature("HEIF", MediaKind.PHOTO, "image/heif", setOf("heic", "heif", "hif"))
    val AVIF = Signature("AVIF", MediaKind.PHOTO, "image/avif", setOf("avif"))
    val BMP = Signature("BMP", MediaKind.PHOTO, "image/bmp", setOf("bmp", "dib"))
    val TIFF = Signature("TIFF", MediaKind.PHOTO, "image/tiff", setOf("tif", "tiff"))
    val DNG = Signature("DNG", MediaKind.PHOTO, "image/x-adobe-dng", setOf("dng"))
    val RAW = Signature("RAW", MediaKind.PHOTO, "image/x-raw",
        setOf("cr2", "cr3", "nef", "nrw", "arw", "srf", "sr2", "orf", "rw2", "raf", "pef", "srw", "dng"))

    val MP4 = Signature("MP4", MediaKind.VIDEO, "video/mp4", setOf("mp4"))
    val MOV = Signature("MOV", MediaKind.VIDEO, "video/quicktime", setOf("mov", "qt"))
    val M4V = Signature("M4V", MediaKind.VIDEO, "video/x-m4v", setOf("m4v"))
    val GP3 = Signature("3GP", MediaKind.VIDEO, "video/3gpp", setOf("3gp", "3g2", "3gpp"))
    val MKV = Signature("MKV", MediaKind.VIDEO, "video/x-matroska", setOf("mkv"))
    val WEBM = Signature("WEBM", MediaKind.VIDEO, "video/webm", setOf("webm"))
    val AVI = Signature("AVI", MediaKind.VIDEO, "video/x-msvideo", setOf("avi"))
    val MPEG = Signature("MPEG", MediaKind.VIDEO, "video/mpeg", setOf("mpg", "mpeg", "mpe", "vob", "m2v"))
    val TS = Signature("TS", MediaKind.VIDEO, "video/mp2t", setOf("ts", "mts", "m2ts"))

    val ALL = listOf(JPEG, PNG, GIF, WEBP, HEIF, AVIF, BMP, TIFF, DNG, RAW, MP4, MOV, M4V, GP3, MKV, WEBM, AVI, MPEG, TS)

    /** Extensions of the ISO-BMFF video family; a mismatch inside this family is harmless. */
    private val ISO_VIDEO_EXT = setOf("mp4", "mov", "qt", "m4v", "3gp", "3g2", "3gpp")

    val MEDIA_EXTENSIONS: Set<String> = ALL.flatMap { it.extensions }.toSet()

    fun byFormat(format: String): Signature? = ALL.firstOrNull { it.format == format }

    fun byMime(mime: String?): Signature? {
        if (mime == null) return null
        return ALL.firstOrNull { it.mime == mime } ?: when {
            mime == "image/heic" -> HEIF
            mime.startsWith("video/") -> MP4
            mime.startsWith("image/") -> JPEG
            else -> null
        }
    }

    fun readHeader(file: File, count: Int = HEADER_BYTES): ByteArray? = try {
        file.inputStream().use { s ->
            val buf = ByteArray(count)
            var n = 0
            while (n < buf.size) {
                val r = s.read(buf, n, buf.size - n)
                if (r < 0) break
                n += r
            }
            if (n == 0) null else buf.copyOf(n)
        }
    } catch (e: Exception) {
        null
    }

    fun extensionOf(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot <= 0 || dot == name.length - 1) "" else name.substring(dot + 1).lowercase()
    }

    fun isMismatch(sig: Signature, ext: String): Boolean {
        if (ext.isEmpty()) return true
        if (ext in sig.extensions) return false
        if (sig.kind == MediaKind.VIDEO && ext in ISO_VIDEO_EXT &&
            sig.format in setOf("MP4", "MOV", "M4V", "3GP")) return false
        if (sig.format == "TIFF" && ext in RAW.extensions) return false
        return true
    }

    private fun u8(h: ByteArray, i: Int): Int = if (i < h.size) h[i].toInt() and 0xFF else -1

    private fun ascii(h: ByteArray, off: Int, len: Int): String {
        if (off + len > h.size) return ""
        val sb = StringBuilder(len)
        for (i in off until off + len) sb.append((h[i].toInt() and 0xFF).toChar())
        return sb.toString()
    }

    private fun u32be(h: ByteArray, off: Int): Long {
        if (off + 4 > h.size) return -1
        return ((u8(h, off).toLong() shl 24) or (u8(h, off + 1).toLong() shl 16) or
            (u8(h, off + 2).toLong() shl 8) or u8(h, off + 3).toLong())
    }

    private fun u32le(h: ByteArray, off: Int): Long {
        if (off + 4 > h.size) return -1
        return ((u8(h, off + 3).toLong() shl 24) or (u8(h, off + 2).toLong() shl 16) or
            (u8(h, off + 1).toLong() shl 8) or u8(h, off).toLong())
    }

    private fun containsAscii(h: ByteArray, needle: String): Boolean {
        val n = needle.toByteArray(Charsets.US_ASCII)
        outer@ for (i in 0..h.size - n.size) {
            for (j in n.indices) if (h[i + j] != n[j]) continue@outer
            return true
        }
        return false
    }

    /** Returns the detected media signature or null if the bytes are not a supported photo/video. */
    fun detect(h: ByteArray, ext: String, fileLength: Long): Signature? {
        if (h.size < 12) return null
        // JPEG
        if (u8(h, 0) == 0xFF && u8(h, 1) == 0xD8 && u8(h, 2) == 0xFF) return JPEG
        // PNG
        if (u8(h, 0) == 0x89 && ascii(h, 1, 3) == "PNG" && u8(h, 4) == 0x0D && u8(h, 5) == 0x0A) return PNG
        // GIF
        val g = ascii(h, 0, 6)
        if (g == "GIF87a" || g == "GIF89a") return GIF
        // RIFF containers
        if (ascii(h, 0, 4) == "RIFF") {
            when (ascii(h, 8, 4)) {
                "WEBP" -> return WEBP
                "AVI " -> return AVI
            }
            return null
        }
        // ISO base media (MP4 / MOV / HEIF / AVIF / 3GP)
        if (ascii(h, 4, 4) == "ftyp") return detectIsoBmff(h)
        // Old QuickTime files without ftyp
        val box = ascii(h, 4, 4)
        if (box == "moov" || box == "wide" || box == "pnot" || box == "mdat") {
            val size = u32be(h, 0)
            if (size in 8..fileLength || size == 1L) return MOV
        }
        // Matroska / WebM (EBML)
        if (u8(h, 0) == 0x1A && u8(h, 1) == 0x45 && u8(h, 2) == 0xDF && u8(h, 3) == 0xA3) {
            return if (containsAscii(h, "webm")) WEBM else MKV
        }
        // MPEG program stream / elementary video
        if (u8(h, 0) == 0 && u8(h, 1) == 0 && u8(h, 2) == 1 && (u8(h, 3) == 0xBA || u8(h, 3) == 0xB3)) return MPEG
        // MPEG transport stream (sync byte every 188 bytes)
        if (h.size >= 377 && u8(h, 0) == 0x47 && u8(h, 188) == 0x47 && u8(h, 376) == 0x47) return TS
        // TIFF family (TIFF, DNG, many RAW formats)
        val t = ascii(h, 0, 4)
        if (t == "II*\u0000" || t == "MM\u0000*") {
            if (ascii(h, 8, 2) == "CR") return RAW
            if (ext == "dng") return DNG
            if (ext in RAW.extensions) return RAW
            return TIFF
        }
        if (t == "IIRO" || t == "IIU\u0000" || ascii(h, 0, 8) == "FUJIFILM") return RAW
        // BMP — "BM" is short, so also check the size field and DIB header size
        if (ascii(h, 0, 2) == "BM") {
            val declared = u32le(h, 2)
            val dib = u32le(h, 14)
            if ((declared == fileLength || ext == "bmp") && dib in setOf(12L, 40L, 52L, 56L, 64L, 108L, 124L)) return BMP
        }
        return null
    }

    private fun detectIsoBmff(h: ByteArray): Signature? {
        val boxSize = u32be(h, 0).toInt().coerceIn(8, h.size)
        val major = ascii(h, 8, 4)
        val brands = mutableSetOf(major)
        var off = 16
        while (off + 4 <= boxSize) {
            brands += ascii(h, off, 4); off += 4
        }
        val audioOnly = setOf("M4A ", "M4B ", "M4P ", "F4A ", "F4B ")
        if (major in audioOnly) return null
        val avif = setOf("avif", "avis")
        val heif = setOf("heic", "heix", "heim", "heis", "hevc", "hevx", "mif1", "msf1")
        return when {
            major in avif -> AVIF
            major == "mif1" && brands.any { it in avif } -> AVIF
            major in heif -> HEIF
            major == "crx " -> RAW
            major == "qt  " -> MOV
            major.startsWith("3gp") || major.startsWith("3g2") -> GP3
            major.startsWith("M4V") -> M4V
            else -> MP4
        }
    }

    // ------------------------------------------------------------------ integrity

    fun checkIntegrity(file: File, sig: Signature): Integrity = try {
        RandomAccessFile(file, "r").use { raf ->
            when (sig.format) {
                "JPEG" -> checkJpeg(raf)
                "PNG" -> if (tailContains(raf, "IEND".toByteArray(), 64)) ok()
                    else bad("PNG end chunk (IEND) is missing — the file appears truncated.")
                "GIF" -> {
                    val len = raf.length()
                    raf.seek(len - 1)
                    if (raf.read() == 0x3B || tailContains(raf, byteArrayOf(0x3B), 64)) ok()
                    else bad("GIF trailer is missing — the animation may be cut short.")
                }
                "MP4", "MOV", "M4V", "3GP", "HEIF", "AVIF" -> checkIsoBmff(raf, sig)
                "WEBP", "AVI" -> {
                    val len = raf.length()
                    val head = ByteArray(8)
                    raf.seek(0); raf.readFully(head)
                    val declared = u32le(head, 4) + 8
                    if (declared > len) bad("File is truncated: header declares ${declared} bytes but only $len exist.")
                    else ok()
                }
                else -> Integrity(false, null)
            }
        }
    } catch (e: Exception) {
        Integrity(false, "Structure check skipped: ${e.javaClass.simpleName}")
    }

    private fun ok() = Integrity(false, null)
    private fun bad(note: String) = Integrity(true, note)

    private fun tailContains(raf: RandomAccessFile, needle: ByteArray, window: Int): Boolean {
        val len = raf.length()
        val n = minOf(len, window.toLong()).toInt()
        if (n <= 0) return false
        val buf = ByteArray(n)
        raf.seek(len - n); raf.readFully(buf)
        return indexOf(buf, needle) >= 0
    }

    private fun indexOf(buf: ByteArray, needle: ByteArray): Int {
        outer@ for (i in 0..buf.size - needle.size) {
            for (j in needle.indices) if (buf[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }

    private fun checkJpeg(raf: RandomAccessFile): Integrity {
        val len = raf.length()
        if (len < 4) return bad("File is too small to be a complete JPEG.")
        val eoi = byteArrayOf(0xFF.toByte(), 0xD9.toByte())
        if (tailContains(raf, eoi, 65536)) return ok()
        // Samsung motion photos / SEF trailer
        if (tailContains(raf, "SEFT".toByteArray(), 16)) return ok()
        // Google motion photos carry an MP4 after the JPEG and say so in the XMP header
        val headLen = minOf(len, 131072L).toInt()
        val head = ByteArray(headLen)
        raf.seek(0); raf.readFully(head)
        if (indexOf(head, "MotionPhoto".toByteArray()) >= 0 || indexOf(head, "MicroVideo".toByteArray()) >= 0) return ok()
        return bad("JPEG end-of-image marker is missing — the file appears truncated. The lower part of the photo may be grey or missing.")
    }

    private fun checkIsoBmff(raf: RandomAccessFile, sig: Signature): Integrity {
        val len = raf.length()
        var pos = 0L
        val types = mutableSetOf<String>()
        val hdr = ByteArray(16)
        var boxes = 0
        while (pos + 8 <= len && boxes < 100_000) {
            raf.seek(pos)
            raf.readFully(hdr, 0, 8)
            var size = u32be(hdr, 0)
            val type = ascii(hdr, 4, 4)
            if (size == 1L) {
                if (pos + 16 > len) return bad("File is truncated inside the '$type' box header.")
                raf.readFully(hdr, 8, 8)
                size = 0
                for (i in 8 until 16) size = (size shl 8) or (hdr[i].toLong() and 0xFF)
            } else if (size == 0L) {
                types += type
                pos = len
                break
            }
            if (size < 8) {
                // trailing zero padding is common and harmless
                if (u32be(hdr, 0) == 0L && type == "\u0000\u0000\u0000\u0000") break
                return finishIso(types, sig, "Invalid box size at byte $pos — data after this point is unreadable.")
            }
            types += type
            if (pos + size > len) {
                val missing = pos + size - len
                return finishIso(types, sig, "File is truncated inside the '${type.trim()}' box (${missing} bytes missing).")
            }
            pos += size
            boxes++
        }
        return finishIso(types, sig, null)
    }

    private fun finishIso(types: Set<String>, sig: Signature, truncation: String?): Integrity {
        val notes = mutableListOf<String>()
        if (truncation != null) notes += truncation
        if (sig.kind == MediaKind.VIDEO) {
            if ("moov" !in types) notes += "Video index (moov) is missing — the recording may not have been finalised. Repair needs a reference video."
            if ("mdat" !in types) notes += "No media data (mdat) found."
        } else {
            if ("meta" !in types) notes += "Image metadata box (meta) is missing."
        }
        return if (notes.isEmpty()) ok() else bad(notes.joinToString(" "))
    }
}
