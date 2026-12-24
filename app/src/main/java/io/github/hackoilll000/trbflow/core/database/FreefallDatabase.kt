package io.github.hackoilll000.trbflow.core.database

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val goal: String,
    val mode: String,
    val providerId: String,
    val status: String,
    val summary: String,
    val createdAtMs: Long,
    val finishedAtMs: Long,
    val stepCount: Int,
)

@Entity(tableName = "downloaded_models")
data class DownloadedModelEntity(
    @PrimaryKey val id: String,
    val repoId: String,
    val fileName: String,
    val localPath: String,
    val quantization: String,
    val sizeBytes: Long,
    val expectedSha256: String,
    val actualSha256: String,
    val isVerified: Boolean,
    val isLoaded: Boolean,
    val downloadedAtMs: Long,
)

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(task: TaskEntity): Long

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM tasks")
    suspend fun clearAll()
}

@Dao
interface DownloadedModelDao {
    @Query("SELECT * FROM downloaded_models ORDER BY downloadedAtMs DESC")
    fun observeAll(): Flow<List<DownloadedModelEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DownloadedModelEntity)

    @Query("UPDATE downloaded_models SET isLoaded = (id = :modelId)")
    suspend fun setLoadedModel(modelId: String)

    @Query("UPDATE downloaded_models SET isLoaded = 0")
    suspend fun clearLoaded()

    @Query("DELETE FROM downloaded_models WHERE id = :modelId")
    suspend fun deleteById(modelId: String)
}

@Database(
    entities = [TaskEntity::class, DownloadedModelEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class FreefallDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao
    abstract fun downloadedModelDao(): DownloadedModelDao

    companion object {
        @Volatile
        private var INSTANCE: FreefallDatabase? = null

        fun getInstance(context: Context): FreefallDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FreefallDatabase::class.java,
                    "freefall_db",
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
