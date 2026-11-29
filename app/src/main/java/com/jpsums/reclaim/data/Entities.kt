package com.jpsums.reclaim.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class MediaKind { PHOTO, VIDEO }

/** The honest recovery classification shown on every item. */
enum class RecoveryStatus(val label: String, val description: String) {
    RECYCLE_BIN("Recycle Bin", "Still exists in an accessible trash location."),
    ORIGINAL_AVAILABLE("Original available", "An intact file exists outside the normal Gallery."),
    BACKUP_AVAILABLE("Backup available", "A surviving backup copy exists."),
    THUMBNAIL_ONLY("Thumbnail only", "Only a reduced-resolution preview survives."),
    PARTIALLY_DAMAGED("Partially damaged", "Some media data exists but may require repair."),
    EXISTING("Existing media", "Already available on the device in the Gallery."),
    UNVERIFIED("Unverified", "The file has not yet been validated.")
}

enum class SourceCategory(val label: String) {
    TRASH("Recycle Bin"),
    CAMERA("Camera"),
    SCREENSHOTS("Screenshots"),
    SCREEN_RECORDINGS("Screen recordings"),
    DOWNLOADS("Downloads"),
    BLUETOOTH("Bluetooth"),
    WHATSAPP("WhatsApp"),
    WHATSAPP_BUSINESS("WhatsApp Business"),
    TELEGRAM("Telegram"),
    MESSENGER("Messenger"),
    INSTAGRAM("Instagram"),
    SNAPCHAT("Snapchat"),
    TIKTOK("TikTok"),
    APP_MEDIA("Other app media"),
    BACKUP("Backup folders"),
    CACHE("Cache / thumbnails"),
    HIDDEN("Hidden folders"),
    GALLERY("Pictures & Movies"),
    OTHER("Other storage")
}

/** Where the displayed date came from. Never mixes creation / modification / deletion. */
enum class DateSource(val label: String, val uncertain: Boolean) {
    EXIF("EXIF capture date", false),
    VIDEO_METADATA("Video creation timestamp", false),
    MEDIASTORE("Android media index (date taken)", false),
    FILENAME("Date in filename (estimated)", true),
    FILE_MODIFIED("File modified date — may not be the capture date", true),
    UNKNOWN("Unknown date", true)
}

enum class ScanType(val label: String) { QUICK("Quick Scan"), DEEP("Deep Scan") }

@Entity(
    tableName = "media_items",
    indices = [
        Index(value = ["path"], unique = true),
        Index("sizeBytes"),
        Index("lastSeenScan"),
        Index("enriched")
    ]
)
data class MediaItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val path: String,
    val contentUri: String? = null,
    val name: String,
    val sizeBytes: Long,
    val kind: MediaKind,
    /** Container detected from the file's own bytes, e.g. JPEG, MP4. */
    val format: String,
    val mimeType: String,
    val extensionMismatch: Boolean = false,
    val source: SourceCategory,
    val status: RecoveryStatus = RecoveryStatus.UNVERIFIED,
    val trashed: Boolean = false,
    val inGalleryIndex: Boolean = false,
    val hiddenLocation: Boolean = false,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0,
    val dateMillis: Long = 0,
    val dateSource: DateSource = DateSource.UNKNOWN,
    val modifiedMillis: Long = 0,
    val damaged: Boolean = false,
    val note: String? = null,
    val hash: String? = null,
    val duplicateCount: Int = 0,
    val enriched: Boolean = false,
    val lastSeenScan: Long = 0,
    val discoveredAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "scan_sessions")
data class ScanSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: ScanType,
    val startedAt: Long,
    val endedAt: Long = 0,
    val state: String = "RUNNING",
    val filesExamined: Long = 0,
    val photos: Int = 0,
    val videos: Int = 0
)

@Entity(tableName = "export_records", indices = [Index("sourceHash")])
data class ExportRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemId: Long,
    val sourcePath: String,
    val sourceName: String,
    val destination: String,
    val destUri: String?,
    val destName: String?,
    val sizeBytes: Long,
    val sourceHash: String?,
    val destHash: String?,
    val verified: Boolean,
    val success: Boolean,
    val message: String?,
    val timestamp: Long = System.currentTimeMillis()
)

data class StatusCount(val status: RecoveryStatus, val n: Int)
data class KindCount(val kind: MediaKind, val n: Int)
