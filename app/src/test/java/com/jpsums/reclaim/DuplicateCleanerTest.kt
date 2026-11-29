package com.jpsums.reclaim

import com.jpsums.reclaim.data.MediaItem
import com.jpsums.reclaim.data.MediaKind
import com.jpsums.reclaim.data.SourceCategory
import com.jpsums.reclaim.media.DuplicateCleaner
import com.jpsums.reclaim.media.DuplicateCounts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateCleanerTest {
    private fun item(
        id: Long, path: String, hash: String?, gallery: Boolean = true, hidden: Boolean = false,
        uri: String? = "content://media/external/video/media/$id", trashed: Boolean = false,
        source: SourceCategory = SourceCategory.GALLERY, size: Long = 1000
    ) = MediaItem(
        id = id, path = path, contentUri = uri, name = path.substringAfterLast('/'), sizeBytes = size,
        kind = MediaKind.VIDEO, format = "MP4", mimeType = "video/mp4", source = source,
        inGalleryIndex = gallery, hiddenLocation = hidden, trashed = trashed, hash = hash
    )

    @Test fun keepsGalleryCopyAndSplitsTrashableFromUntracked() {
        val items = listOf(
            item(1, "/s/Download/a.mp4", "h1", gallery = false, uri = null, source = SourceCategory.DOWNLOADS),
            item(2, "/s/DCIM/Camera/a.mp4", "h1", source = SourceCategory.CAMERA),
            item(3, "/s/.hidden/a.mp4", "h1", gallery = false, hidden = true, uri = null),
            item(4, "/s/Movies/b.mp4", "h2"),
            item(5, "/s/Movies/Copy/b.mp4", "h2"),
            item(6, "/s/Movies/unique.mp4", "h3")
        )
        val plan = DuplicateCleaner.plan(items)
        assertEquals(setOf(2L, 4L), plan.keepers)
        assertEquals(listOf(5L), plan.trashable.map { it.id })
        assertEquals(setOf(1L, 3L), plan.untracked.map { it.id }.toSet())
        assertEquals(2, plan.groups)
        assertEquals(3000L, plan.bytes)
        assertTrue("keeper is never removed", plan.trashable.none { it.id in plan.keepers } && plan.untracked.none { it.id in plan.keepers })
    }

    @Test fun trashedCopiesDoNotCountAsDuplicates() {
        val rows = listOf(item(1, "/a", "h"), item(2, "/b", "h", trashed = true))
        val counted = DuplicateCounts.recount(rows)
        assertEquals(0, counted[0].duplicateCount)
        assertEquals(0, counted[1].duplicateCount)
        assertEquals(0, DuplicateCleaner.plan(rows).extraCount)
    }
}
