package com.example.data.model_registry

import com.example.core.database.DownloadedModelDao
import com.example.core.database.DownloadedModelEntity
import kotlinx.coroutines.flow.Flow
import java.io.File

class LocalModelRepository(private val dao: DownloadedModelDao) {
    val models: Flow<List<DownloadedModelEntity>> = dao.observeAll()

    suspend fun register(model: DownloadedModelEntity) = dao.upsert(model)

    suspend fun setLoadedModel(id: String?) = dao.setLoadedModel(id)

    suspend fun getById(id: String): DownloadedModelEntity? = dao.getById(id)

    suspend fun delete(model: DownloadedModelEntity): Boolean {
        val fileDeleted = runCatching {
            val file = File(model.localPath)
            if (file.exists()) file.delete() else true
        }.getOrDefault(false)
        dao.deleteById(model.id)
        return fileDeleted
    }
}
