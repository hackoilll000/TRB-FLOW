package io.github.hackoilll000.trbflow.data.model_registry

import io.github.hackoilll000.trbflow.core.database.DownloadedModelDao
import io.github.hackoilll000.trbflow.core.database.DownloadedModelEntity
import kotlinx.coroutines.flow.Flow

class LocalModelRepository(private val dao: DownloadedModelDao) {
    val models: Flow<List<DownloadedModelEntity>> = dao.observeAll()

    suspend fun upsert(entity: DownloadedModelEntity) = dao.upsert(entity)
    suspend fun setLoadedModel(modelId: String) = dao.setLoadedModel(modelId)
    suspend fun clearLoaded() = dao.clearLoaded()
    suspend fun deleteById(modelId: String) = dao.deleteById(modelId)
}
