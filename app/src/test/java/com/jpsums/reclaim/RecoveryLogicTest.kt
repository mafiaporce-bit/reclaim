package com.jpsums.reclaim

import com.jpsums.reclaim.data.MediaKind
import com.jpsums.reclaim.data.SourceCategory
import com.jpsums.reclaim.scan.DateResolver
import com.jpsums.reclaim.scan.FileSignature
import com.jpsums.reclaim.scan.PathClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Calendar

/**
 * Controlled sample files: built byte-by-byte so each test knows exactly what is inside.
 */
class RecoveryLogicTest {

    private fun tmp(name: String, bytes: ByteArray): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "reclaim-test").apply { mkdirs() }
        return File(dir, name).apply { writeBytes(bytes) }
    }

    private fun jpeg(complete: Boolean = true): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 16))
        o.write("JFIF".toByteArray()); o.write(ByteArray(2000) { 0x11 })
        if (complete) o.write(byteArrayOf(0xFF.toByte(), 0xD9.toByte()))
        return o.toByteArray()
    }

    private fun box(type: String, payload: ByteArray): ByteArray {
        val size = payload.size + 8
        val o = ByteArrayOutputStream()
        o.write(byteArrayOf((size ushr 24).toByte(), (size ushr 16).toByte(), (size ushr 8).toByte(), size.toByte()))
        o.write(type.toByteArray(Charsets.US_ASCII)); o.write(payload)
        return o.toByteArray()
    }

    private fun ftyp(major: String, vararg compat: String): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(major.toByteArray()); o.write(byteArrayOf(0, 0, 0, 0))
        compat.forEach { o.write(it.toByteArray()) }
        return box("ftyp", o.toByteArray())
    }

    private fun mp4(withMoov: Boolean = true, truncateBy: Int = 0): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(ftyp("isom", "isom", "mp42"))
        if (withMoov) o.write(box("moov", ByteArray(200)))
        o.write(box("mdat", ByteArray(4000) { 7 }))
        val all = o.toByteArray()
        return all.copyOf(all.size - truncateBy)
    }

    private fun header(f: File) = FileSignature.readHeader(f)!!

    @Test fun jpegDetectedDespiteWrongExtension() {
        val f = tmp("holiday.dat", jpeg())
        val sig = FileSignature.detect(header(f), "dat", f.length())
        assertEquals("JPEG", sig?.format)
        assertTrue(FileSignature.isMismatch(sig!!, "dat"))
        assertFalse(FileSignature.isMismatch(sig, "jpg"))
    }

    @Test fun fileWithoutExtensionDetected() {
        val f = tmp("IMG0001", jpeg())
        val sig = FileSignature.detect(header(f), "", f.length())
        assertEquals(MediaKind.PHOTO, sig?.kind)
        assertTrue(FileSignature.isMismatch(sig!!, ""))
    }

    @Test fun intactJpegPassesTruncatedFails() {
        val ok = tmp("ok.jpg", jpeg(true))
        val bad = tmp("bad.jpg", jpeg(false))
        assertFalse(FileSignature.checkIntegrity(ok, FileSignature.JPEG).damaged)
        val r = FileSignature.checkIntegrity(bad, FileSignature.JPEG)
        assertTrue(r.damaged)
        assertNotNull(r.note)
    }

    @Test fun pngGifWebpDetected() {
        val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(600) + "IEND".toByteArray() + ByteArray(4)
        assertEquals("PNG", FileSignature.detect(png, "png", png.size.toLong())?.format)
        val gif = "GIF89a".toByteArray() + ByteArray(600) + byteArrayOf(0x3B)
        assertEquals("GIF", FileSignature.detect(gif, "gif", gif.size.toLong())?.format)
        val webp = "RIFF".toByteArray() + byteArrayOf(100, 0, 0, 0) + "WEBPVP8 ".toByteArray() + ByteArray(100)
        assertEquals("WEBP", FileSignature.detect(webp, "", webp.size.toLong())?.format)
    }

    @Test fun isoFamilyBrands() {
        assertEquals("HEIF", FileSignature.detect(ftyp("heic", "mif1", "heic") + ByteArray(64), "heic", 200)?.format)
        assertEquals("AVIF", FileSignature.detect(ftyp("avif", "mif1") + ByteArray(64), "", 200)?.format)
        assertEquals("MOV", FileSignature.detect(ftyp("qt  ", "qt  ") + ByteArray(64), "mov", 200)?.format)
        assertEquals("3GP", FileSignature.detect(ftyp("3gp4", "isom") + ByteArray(64), "3gp", 200)?.format)
        assertEquals("MP4", FileSignature.detect(ftyp("mp42", "isom") + ByteArray(64), "bin", 200)?.format)
        assertNull("audio-only m4a is not a video", FileSignature.detect(ftyp("M4A ", "isom") + ByteArray(64), "m4a", 200))
    }

    @Test fun mp4StructureChecks() {
        val good = tmp("good.mp4", mp4())
        assertFalse(FileSignature.checkIntegrity(good, FileSignature.MP4).damaged)
        val noIndex = tmp("noindex.mp4", mp4(withMoov = false))
        val r1 = FileSignature.checkIntegrity(noIndex, FileSignature.MP4)
        assertTrue(r1.damaged); assertTrue(r1.note!!.contains("moov"))
        val cut = tmp("cut.mp4", mp4(truncateBy = 1500))
        val r2 = FileSignature.checkIntegrity(cut, FileSignature.MP4)
        assertTrue(r2.damaged); assertTrue(r2.note!!.contains("truncated"))
    }

    @Test fun mkvWebmTsDetected() {
        val ebml = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())
        assertEquals("MKV", FileSignature.detect(ebml + "matroska".toByteArray() + ByteArray(40), "", 100)?.format)
        assertEquals("WEBM", FileSignature.detect(ebml + "webm".toByteArray() + ByteArray(40), "", 100)?.format)
        val ts = ByteArray(600).also { it[0] = 0x47; it[188] = 0x47; it[376] = 0x47 }
        assertEquals("TS", FileSignature.detect(ts, "ts", 600)?.format)
    }

    @Test fun randomBytesAreNotMedia() {
        val junk = ByteArray(512) { (it * 31 % 251).toByte() }
        assertNull(FileSignature.detect(junk, "bin", 512))
        val text = "Hello, this is a text file and not a photo at all.".repeat(10).toByteArray()
        assertNull(FileSignature.detect(text, "", text.size.toLong()))
    }

    @Test fun datesFromFilenames() {
        val now = System.currentTimeMillis()
        val t = DateResolver.fromFilename("IMG_20190312_143022.jpg", now)!!
        val c = Calendar.getInstance().apply { timeInMillis = t }
        assertEquals(2019, c.get(Calendar.YEAR)); assertEquals(Calendar.MARCH, c.get(Calendar.MONTH)); assertEquals(12, c.get(Calendar.DAY_OF_MONTH))
        assertEquals(14, c.get(Calendar.HOUR_OF_DAY))
        assertNotNull(DateResolver.fromFilename("IMG-20170105-WA0003.jpg", now))
        assertNotNull(DateResolver.fromFilename("Screenshot_2021-05-01-12-00-00.png", now))
        assertNull("future dates are rejected", DateResolver.fromFilename("VID_20991231_000000.mp4", now))
        assertNull("invalid calendar date", DateResolver.fromFilename("IMG_20210231.jpg", now))
        assertNull(DateResolver.fromFilename("holiday.jpg", now))
    }

    @Test fun exifAndVideoDates() {
        assertNotNull(DateResolver.parseExif("2018:07:21 09:15:00"))
        assertNull(DateResolver.parseExif("0000:00:00 00:00:00"))
        assertNotNull(DateResolver.parseVideoDate("20200115T103045.000Z"))
        assertNull("QuickTime 'unset' date is ignored", DateResolver.parseVideoDate("19040101T000000.000Z"))
    }

    @Test fun pathClassification() {
        val nomedia = setOf("/storage/emulated/0/Secret")
        val wa = PathClassifier.classify("/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/IMG-1.jpg", emptySet())
        assertEquals(SourceCategory.WHATSAPP, wa.source)
        val hid = PathClassifier.classify("/storage/emulated/0/Secret/sub/a.jpg", nomedia)
        assertTrue(hid.nomedia); assertEquals(SourceCategory.HIDDEN, hid.source)
        val dot = PathClassifier.classify("/storage/emulated/0/.vault/a.jpg", emptySet())
        assertTrue(dot.hidden)
        val trash = PathClassifier.classify("/storage/emulated/0/DCIM/Camera/.trashed-1700000000-IMG_1.jpg", emptySet())
        assertTrue(trash.trash); assertEquals(SourceCategory.TRASH, trash.source); assertFalse(trash.hidden)
        assertEquals("IMG_1.jpg", PathClassifier.cleanName(".trashed-1700000000-IMG_1.jpg"))
        assertEquals(SourceCategory.CAMERA, PathClassifier.classify("/storage/emulated/0/DCIM/Camera/x.jpg", emptySet()).source)
        assertEquals(SourceCategory.BACKUP, PathClassifier.classify("/storage/emulated/0/SmartSwitch/backup/Photo/x.jpg", emptySet()).source)
    }
}
