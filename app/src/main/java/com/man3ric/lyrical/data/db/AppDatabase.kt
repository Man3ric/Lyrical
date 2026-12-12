package com.man3ric.lyrical.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "songs")
data class SongEntity(
    @PrimaryKey val id: Long,
    val contentUri: String,
    val fileBasename: String,
    val fileName: String,
    val folderPath: String,
    val metadataTitle: String?,
    val metadataArtist: String?,
    val metadataAlbum: String?,
    val durationMs: Long,
    @ColumnInfo(defaultValue = "0") val dateAddedSeconds: Long = 0L,
    @ColumnInfo(defaultValue = "0") val dateModifiedSeconds: Long = 0L,
    @ColumnInfo(defaultValue = "0") val fileSizeBytes: Long = 0L,
    val mimeType: String? = null,
    val isSelected: Boolean = true,
    val status: String,
    val confidence: Float?,
    val matchedUrl: String?,
    val matchedProvider: String?,
    val errorMessage: String?,
    val lastScannedAt: Long
)

@Dao
interface SongDao {
    @Query("SELECT * FROM songs ORDER BY fileBasename COLLATE NOCASE ASC")
    suspend fun getAll(): List<SongEntity>

    @Query("SELECT * FROM songs WHERE id = :id")
    suspend fun getById(id: Long): SongEntity?

    @Query("SELECT * FROM songs WHERE status IN (:statuses)")
    suspend fun getByStatuses(statuses: List<String>): List<SongEntity>

    @Query("SELECT * FROM songs WHERE isSelected = 1 AND status IN (:statuses)")
    suspend fun getSelectedByStatuses(statuses: List<String>): List<SongEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(songs: List<SongEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(song: SongEntity)

    @Update
    suspend fun update(song: SongEntity)

    @Query("UPDATE songs SET isSelected = :selected WHERE id = :songId")
    suspend fun setSelected(songId: Long, selected: Boolean)

    @Query("UPDATE songs SET isSelected = :selected")
    suspend fun setAllSelected(selected: Boolean)

    @Query("DELETE FROM songs")
    suspend fun deleteAll()
}

@Database(entities = [SongEntity::class], version = 3, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao

    companion object {
        /** Preserve the scanned-song cache while adding file-property columns. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE songs ADD COLUMN dateAddedSeconds INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE songs ADD COLUMN dateModifiedSeconds INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE songs ADD COLUMN fileSizeBytes INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL("ALTER TABLE songs ADD COLUMN mimeType TEXT")
            }
        }
    }
}
