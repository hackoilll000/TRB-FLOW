package io.github.hackoilll000.trbflow.data.history

import io.github.hackoilll000.trbflow.core.database.TaskDao
import io.github.hackoilll000.trbflow.core.database.TaskEntity
import io.github.hackoilll000.trbflow.core.security.SecretRedactor
import kotlinx.coroutines.flow.Flow

class TaskRepository(private val taskDao: TaskDao) {
    val tasks: Flow<List<TaskEntity>> = taskDao.observeAll()

    suspend fun recordTask(
        goal: String,
        mode: String,
        providerId: String,
        status: String,
        summary: String,
        createdAtMs: Long,
        finishedAtMs: Long,
        stepCount: Int,
    ) {
        taskDao.insert(
            TaskEntity(
                goal = SecretRedactor.redact(goal),
                mode = mode,
                providerId = providerId,
                status = status,
                summary = SecretRedactor.redact(summary),
                createdAtMs = createdAtMs,
                finishedAtMs = finishedAtMs,
                stepCount = stepCount,
            )
        )
    }

    suspend fun deleteTask(id: Long) = taskDao.deleteById(id)
    suspend fun clearAll() = taskDao.clearAll()
}
