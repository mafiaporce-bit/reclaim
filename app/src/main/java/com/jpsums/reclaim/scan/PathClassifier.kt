package com.jpsums.reclaim.scan

import com.jpsums.reclaim.data.SourceCategory

object PathClassifier {

    data class Info(
        val source: SourceCategory,
        val hidden: Boolean,
        val nomedia: Boolean,
        val backup: Boolean,
        val thumbnailCache: Boolean,
        val trash: Boolean
    )

    private val TRASHED_PREFIX = Regex("^\\.trashed-\\d+-")

    fun isTrashName(name: String) = TRASHED_PREFIX.containsMatchIn(name)

    /** Removes Android's ".trashed-<time>-" prefix and a leading dot so the recovered copy is visible. */
    fun cleanName(name: String): String {
        var n = TRASHED_PREFIX.replace(name, "")
        while (n.startsWith(".") && n.length > 1) n = n.substring(1)
        return n.ifBlank { "recovered" }
    }

    fun isInNomedia(path: String, nomediaDirs: Set<String>): Boolean {
        if (nomediaDirs.isEmpty()) return false
        var p = path.substringBeforeLast('/', "")
        while (p.isNotEmpty()) {
            if (p in nomediaDirs) return true
            p = p.substringBeforeLast('/', "")
        }
        return false
    }

    fun classify(path: String, nomediaDirs: Set<String>, trashedFlag: Boolean = false): Info {
        val lower = path.lowercase()
        val segments = path.split('/')
        val name = segments.lastOrNull().orEmpty()
        val dirSegments = segments.dropLast(1)
        val trash = trashedFlag || isTrashName(name) || lower.contains("/.trash/") || lower.contains("/.recyclebin/") || lower.contains("/recycle bin/")
        val hidden = !trash && (dirSegments.any { it.length > 1 && it.startsWith(".") } || (name.startsWith(".") && name.length > 1))
        val nomedia = isInNomedia(path, nomediaDirs)
        val backup = lower.contains("backup") || lower.contains("smartswitch") || lower.contains("smart switch") || lower.contains("/.bak/")
        val thumb = lower.contains("/.thumbnails/") || lower.contains("/thumbnails/") || lower.contains("/cache/") ||
            lower.contains("/.cache/") || lower.contains("/.thumbs/") || lower.contains("/thumbs/")

        val source = when {
            trash -> SourceCategory.TRASH
            lower.contains("com.whatsapp.w4b") || lower.contains("whatsapp business") -> SourceCategory.WHATSAPP_BUSINESS
            lower.contains("com.whatsapp") || lower.contains("/whatsapp/") -> SourceCategory.WHATSAPP
            lower.contains("telegram") -> SourceCategory.TELEGRAM
            lower.contains("com.facebook.orca") || lower.contains("/messenger") -> SourceCategory.MESSENGER
            lower.contains("instagram") -> SourceCategory.INSTAGRAM
            lower.contains("snapchat") -> SourceCategory.SNAPCHAT
            lower.contains("tiktok") || lower.contains("musically") || lower.contains("com.ss.android.ugc") ||
                lower.contains("com.zhiliaoapp") -> SourceCategory.TIKTOK
            lower.contains("/screen recordings") || lower.contains("screenrecord") -> SourceCategory.SCREEN_RECORDINGS
            lower.contains("screenshot") -> SourceCategory.SCREENSHOTS
            lower.contains("/dcim/camera") -> SourceCategory.CAMERA
            lower.contains("bluetooth") -> SourceCategory.BLUETOOTH
            backup -> SourceCategory.BACKUP
            thumb -> SourceCategory.CACHE
            lower.contains("/android/media/") -> SourceCategory.APP_MEDIA
            lower.contains("/download") -> SourceCategory.DOWNLOADS
            hidden || nomedia -> SourceCategory.HIDDEN
            lower.contains("/dcim/") || lower.contains("/pictures/") || lower.contains("/movies/") -> SourceCategory.GALLERY
            else -> SourceCategory.OTHER
        }
        return Info(source, hidden, nomedia, backup, thumb, trash)
    }
}
