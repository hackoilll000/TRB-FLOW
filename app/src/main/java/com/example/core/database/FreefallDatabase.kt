package com.example.core.database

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
    @PrimaryKey val id: String,
    val prompt: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val status: String,
    val executionMode: String,
    val providerId: String,
    val modelId: String,
    val currentStep: String,
    val plannedCount: Int,
    val completedCount: Int,
    val failedCount: Int,
    val confirmationRequiredCount: Int,
    val errorSummary: String?,
    val completionSummary: String?,
    val sanitizedStepsJson: String,
)

@Entity(tableName = "downloaded_models")
data class DownloadedModelEntity(
    @PrimaryKey val id: String,
    val repoId: String,
    val fileName: String,
    val localPath: String,
    val sizeBytes: Long,
    val sha256Expected: String?,
    val sha256Actual: String?,
    val format: String,
    val architecture: String,
    val quantization: String,
    val capability: String,
    val license: String,
    val contextLength: Int,
    val ggufVersion: Int?,
    val tensorCount: Long?,
    val isVerified: Boolean,
    val estimatedRamMb: Long,
    val installedAtMs: Long,
    val isLoaded: Boolean,
    val compatibilityNote: String,
)

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE prompt LIKE '%' || :query || '%' OR completionSummary LIKE '%' || :query || '%' ORDER BY createdAtMs DESC")
    fun search(query: String): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM tasks")
    suspend fun deleteAll()
}

@Dao
interface DownloadedModelDao {
    @Query("SELECT * FROM downloaded_models ORDER BY installedAtMs DESC")
    fun observeAll(): Flow<List<DownloadedModelEntity>>

    @Query("SELECT * FROM downloaded_models WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DownloadedModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DownloadedModelEntity)

    @Query("UPDATE downloaded_models SET isLoaded = CASE WHEN id = :loadedId THEN 1 ELSE 0 END")
    suspend fun setLoadedModel(loadedId: String?)

    @Query("DELETE FROM downloaded_models WHERE id = :id")
    suspend fun deleteById(id: String)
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
        private var instance: FreefallDatabase? = null

        fun getInstance(context: Context): FreefallDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    FreefallDatabase::class.java,
                    "freefall_local.db",
                ).fallbackToDestructiveMigration(dropAllTables = true).build().also { instance = it }
            }
    }
}
