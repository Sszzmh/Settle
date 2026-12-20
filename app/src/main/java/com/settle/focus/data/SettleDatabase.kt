package com.settle.focus.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "focus_history")
data class FocusHistoryEntity(
    @PrimaryKey val sessionId: String,
    val startedAtWallMs: Long,
    val endedAtWallMs: Long,
    val plannedDurationMs: Long,
    val actualDurationMs: Long,
    val completedNormally: Boolean
)

@Dao
interface FocusHistoryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: FocusHistoryEntity)

    @Query("SELECT * FROM focus_history ORDER BY endedAtWallMs DESC LIMIT 50")
    fun observeRecent(): Flow<List<FocusHistoryEntity>>

    @Query("SELECT COALESCE(SUM(actualDurationMs), 0) FROM focus_history WHERE endedAtWallMs >= :sinceMs")
    fun observeTotalDurationSince(sinceMs: Long): Flow<Long>
}

@Database(
    entities = [FocusHistoryEntity::class],
    version = 1,
    exportSchema = false
)
abstract class SettleDatabase : RoomDatabase() {
    abstract fun focusHistoryDao(): FocusHistoryDao
}
