package com.example.data.history

import com.example.core.database.TaskDao
import com.example.core.database.TaskEntity
import com.example.core.model.TaskStatus
import com.example.core.model.TaskStepLog
import com.example.core.security.SecretRedactor
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

class TaskRepository(private val dao: TaskDao) {
    val allTasks: Flow<List<TaskEntity>> = dao.observeAll()

    fun searchTasks(query: String): Flow<List<TaskEntity>> =
        if (query.isBlank()) dao.observeAll() else dao.search(query.trim())

    suspend fun saveTask(
        id: String,
        prompt: String,
        createdAtMs: Long,
        status: TaskStatus,
        executionMode: String,
        providerId: String,
        modelId: String,
        currentStep: String,
        steps: List<TaskStepLog>,
        confirmationRequiredCount: Int,
        errorSummary: String?,
        completionSummary: String?,
    ) {
        val arr = JSONArray()
        steps.forEach { step ->
            arr.put(
                JSONObject().apply {
                    put("index", step.index)
                    put("rawCommand", SecretRedactor.redact(step.rawCommand))
                    put("verb", step.verb)
                    put("riskLevel", step.riskLevel.name)
                    put("status", step.status)
                    put("detail", SecretRedactor.redact(step.detail))
                    put("timestampMs", step.timestampMs)
                }
            )
        }
        val completed = steps.count { it.status == "Executed" || it.status == "Dry-run" || it.status == "Done" }
        val failed = steps.count { it.status == "Failed" || it.status == "Blocked" || it.status == "Rejected" }
        dao.upsert(
            TaskEntity(
                id = id,
                prompt = SecretRedactor.redact(prompt),
                createdAtMs = createdAtMs,
                updatedAtMs = System.currentTimeMillis(),
                status = status.name,
                executionMode = executionMode,
                providerId = providerId,
                modelId = modelId,
                currentStep = SecretRedactor.redact(currentStep),
                plannedCount = steps.size,
                completedCount = completed,
                failedCount = failed,
                confirmationRequiredCount = confirmationRequiredCount,
                errorSummary = errorSummary?.let { SecretRedactor.redact(it) },
                completionSummary = completionSummary?.let { SecretRedactor.redact(it) },
                sanitizedStepsJson = arr.toString(),
            )
        )
    }

    suspend fun deleteTask(id: String) = dao.deleteById(id)
    suspend fun clearAll() = dao.deleteAll()

    fun exportSanitizedLog(tasks: List<TaskEntity>): String = buildString {
        appendLine("Freefall Android — Sanitized Task History Export")
        appendLine("Total records: ${tasks.size}")
        appendLine("---")
        tasks.forEach { t ->
            appendLine("[${t.status}] ${t.executionMode} | ${t.providerId}:${t.modelId}")
            appendLine("Prompt: ${SecretRedactor.redact(t.prompt)}")
            appendLine("Steps: ${t.completedCount}/${t.plannedCount} completed, ${t.failedCount} failed/blocked")
            t.errorSummary?.let { appendLine("Error: ${SecretRedactor.redact(it)}") }
            t.completionSummary?.let { appendLine("Summary: ${SecretRedactor.redact(it)}") }
            appendLine()
        }
    }
}
