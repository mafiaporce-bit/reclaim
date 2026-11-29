package com.jpsums.reclaim.media

import com.jpsums.reclaim.data.DateSource
import com.jpsums.reclaim.data.MediaItem
import com.jpsums.reclaim.data.SourceCategory

/**
 * Decides which copy of each identical group (same SHA-256) to keep. Nothing here deletes anything:
 * it only builds a plan the user confirms, and removal goes through Android's Recycle Bin.
 */
object DuplicateCleaner {

    data class Plan(
        val keepers: Set<Long> = emptySet(),
        /** Extras Android tracks — can go to the Recycle Bin (restorable). */
        val trashable: List<MediaItem> = emptyList(),
        /** Extras Android does not track (hidden / .nomedia) — only permanent delete is possible. */
        val untracked: List<MediaItem> = emptyList(),
        val bytes: Long = 0,
        val groups: Int = 0
    ) {
        val extraCount: Int get() = trashable.size + untracked.size
    }

    /** Lower is better. */
    fun keeperScore(i: MediaItem): Int {
        var s = 0
        if (i.trashed) s += 1000
        if (i.damaged) s += 500
        if (!i.inGalleryIndex) s += 100
        if (i.hiddenLocation) s += 50
        if (i.source == SourceCategory.CACHE || i.source == SourceCategory.TRASH) s += 40
        if (i.source == SourceCategory.CAMERA) s -= 20
        if (i.dateSource == DateSource.EXIF || i.dateSource == DateSource.VIDEO_METADATA) s -= 5
        return s
    }

    fun plan(items: List<MediaItem>): Plan {
        val groups = items.asSequence()
            .filter { it.hash != null && !it.trashed }
            .groupBy { it.hash!! }
            .filterValues { it.size > 1 }
        if (groups.isEmpty()) return Plan()
        val keepers = HashSet<Long>()
        val trashable = ArrayList<MediaItem>()
        val untracked = ArrayList<MediaItem>()
        var bytes = 0L
        for (group in groups.values) {
            val sorted = group.sortedWith(compareBy<MediaItem>({ keeperScore(it) }, { it.path.length }, { it.id }))
            keepers += sorted.first().id
            for (extra in sorted.drop(1)) {
                bytes += extra.sizeBytes
                if (extra.contentUri != null) trashable += extra else untracked += extra
            }
        }
        return Plan(keepers, trashable, untracked, bytes, groups.size)
    }
}

/** duplicateCount = number of OTHER identical copies that are not in the Recycle Bin. */
object DuplicateCounts {
    fun recount(group: List<MediaItem>): List<MediaItem> {
        val live = group.filter { it.hash != null && !it.trashed }.groupingBy { it.hash!! }.eachCount()
        return group.map { item ->
            val n = if (item.trashed || item.hash == null) 0 else ((live[item.hash] ?: 1) - 1).coerceAtLeast(0)
            item.copy(duplicateCount = n)
        }
    }
}
