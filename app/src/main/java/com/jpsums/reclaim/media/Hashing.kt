package com.jpsums.reclaim.media

import android.content.Context
import android.net.Uri
import com.jpsums.reclaim.data.MediaItem
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

object Hashing {

    fun openSource(ctx: Context, item: MediaItem): InputStream? {
        val f = File(item.path)
        if (f.canRead()) return f.inputStream()
        val uri = item.contentUri ?: return null
        return ctx.contentResolver.openInputStream(Uri.parse(uri))
    }

    fun sha256(ctx: Context, item: MediaItem): String? = openSource(ctx, item)?.use { sha256(it) }

    fun sha256(input: InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(256 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            md.update(buf, 0, n)
        }
        return hex(md.digest())
    }

    fun hex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) sb.append(String.format("%02x", b.toInt() and 0xFF))
        return sb.toString()
    }
}
