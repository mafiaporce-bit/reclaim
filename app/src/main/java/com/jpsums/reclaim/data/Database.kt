package com.jpsums.reclaim.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaDao {
    @Query("SELECT * FROM media_items")
    fun observeAll(): Flow<List<MediaItem>>

    @Query("SELECT * FROM media_items WHERE path IN (:paths)")
    suspend fun findByPaths(paths: List<String>): List<MediaItem>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(items: List<MediaItem>)

    @Update
    suspend fun updateAll(items: List<MediaItem>)

    @Update
    suspend fun update(item: MediaItem)

    @Query("SELECT * FROM media_items WHERE id = :id")
    suspend fun get(id: Long): MediaItem?

    @Query("SELECT * FROM media_items WHERE enriched = 0 ORDER BY id LIMIT :limit")
    suspend fun pendingEnrichment(limit: Int): List<MediaItem>

    @Query("SELECT COUNT(*) FROM media_items WHERE enriched = 0")
    suspend fun pendingEnrichmentCount(): Int

    @Query("SELECT sizeBytes FROM media_items WHERE sizeBytes > 0 GROUP BY sizeBytes HAVING COUNT(*) > 1")
    suspend fun duplicateSizes(): List<Long>

    @Query("SELECT * FROM media_items WHERE sizeBytes = :size")
    suspend fun bySize(size: Long): List<MediaItem>

    @Query("SELECT * FROM media_items WHERE hash IN (:hashes)")
    suspend fun byHashes(hashes: List<String>): List<MediaItem>

    @Query("SELECT * FROM media_items WHERE lastSeenScan < :scanId")
    suspend fun notSeenSince(scanId: Long): List<MediaItem>

    @Query("DELETE FROM media_items WHERE id IN (:ids)")
    suspend fun deleteIds(ids: List<Long>)

    @Query("DELETE FROM media_items")
    suspend fun clear()

    @Query("SELECT status, COUNT(*) AS n FROM media_items WHERE lastSeenScan = :scanId GROUP BY status")
    suspend fun statusCounts(scanId: Long): List<StatusCount>

    @Query("SELECT kind, COUNT(*) AS n FROM media_items WHERE lastSeenScan = :scanId GROUP BY kind")
    suspend fun kindCounts(scanId: Long): List<KindCount>

    @Query("SELECT COUNT(*) FROM media_items WHERE lastSeenScan = :scanId AND hiddenLocation = 1")
    suspend fun hiddenCount(scanId: Long): Int
}

@Dao
interface ScanDao {
    @Insert
    suspend fun insert(session: ScanSession): Long

    @Update
    suspend fun update(session: ScanSession)

    @Query("SELECT * FROM scan_sessions WHERE id = :id")
    suspend fun get(id: Long): ScanSession?
}

@Dao
interface ExportDao {
    @Insert
    suspend fun insert(record: ExportRecord): Long

    @Query("SELECT * FROM export_records ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<ExportRecord>>

    @Query("SELECT * FROM export_records WHERE sourceHash = :hash AND verified = 1 LIMIT 1")
    suspend fun findVerified(hash: String): ExportRecord?

    /** Blocking variant — only call from a background thread. */
    @Query("SELECT * FROM export_records WHERE sourceHash = :hash AND verified = 1 LIMIT 1")
    fun findVerifiedSync(hash: String): ExportRecord?
}

@Database(
    entities = [MediaItem::class, ScanSession::class, ExportRecord::class],
    version = 1,
    exportSchema = false
)
abstract class ReclaimDatabase : RoomDatabase() {
    abstract fun media(): MediaDao
    abstract fun scans(): ScanDao
    abstract fun exports(): ExportDao

    companion object {
        fun build(context: Context): ReclaimDatabase =
            Room.databaseBuilder(context, ReclaimDatabase::class.java, "reclaim.db")
                .fallbackToDestructiveMigration()
                .build()
    }
}
