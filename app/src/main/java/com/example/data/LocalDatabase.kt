package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/**
 * Single generic SQLite table managed by Room so every Seagull Finance record type
 * persists durably on device with reactive Flow updates and full UTF-8 Marathi/English support.
 */
@Entity(tableName = "local_records", primaryKeys = ["collection", "id"])
data class RecordEntity(
    val collection: String,
    val id: String,
    val payloadJson: String,
    val createdMillis: Long,
    val updatedMillis: Long
)

@Dao
interface RecordDao {
    @Query("SELECT * FROM local_records WHERE collection = :collection ORDER BY createdMillis DESC")
    fun observeCollection(collection: String): Flow<List<RecordEntity>>

    @Query("SELECT * FROM local_records WHERE collection = :collection AND id = :id LIMIT 1")
    fun observeDocument(collection: String, id: String): Flow<RecordEntity?>

    @Query("SELECT * FROM local_records WHERE collection = :collection ORDER BY createdMillis DESC")
    suspend fun listCollection(collection: String): List<RecordEntity>

    @Query("SELECT * FROM local_records WHERE collection = :collection AND id = :id LIMIT 1")
    suspend fun getDocument(collection: String, id: String): RecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: RecordEntity)

    @Query("DELETE FROM local_records WHERE collection = :collection AND id = :id")
    suspend fun delete(collection: String, id: String)
}

@Database(entities = [RecordEntity::class], version = 1, exportSchema = false)
abstract class SeagullLocalDatabase : RoomDatabase() {
    abstract fun recordDao(): RecordDao

    companion object {
        @Volatile
        private var INSTANCE: SeagullLocalDatabase? = null

        fun getInstance(context: Context): SeagullLocalDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SeagullLocalDatabase::class.java,
                    "seagull_finance_offline.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

object LocalSessionPrefs {
    private const val PREFS_NAME = "seagull_local_session"
    private const val KEY_ACTIVE_STAFF_ID = "active_staff_id"

    fun getActiveStaffId(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE_STAFF_ID, null)
            ?.takeIf { it.isNotBlank() }

    fun setActiveStaffId(context: Context, staffId: String?) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .apply {
                if (staffId.isNullOrBlank()) remove(KEY_ACTIVE_STAFF_ID)
                else putString(KEY_ACTIVE_STAFF_ID, staffId)
            }
            .apply()
    }
}
