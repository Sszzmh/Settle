package com.settle.focus.data

import androidx.compose.runtime.Immutable
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Immutable
@Entity(
    tableName = "focus_history",
    indices = [Index(value = ["endedAtWallMs"])]
)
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
    version = 2,
    exportSchema = false
)
abstract class SettleDatabase : RoomDatabase() {
    abstract fun focusHistoryDao(): FocusHistoryDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_focus_history_endedAtWallMs` " +
                        "ON `focus_history` (`endedAtWallMs`)"
                )
            }
        }
    }
}
