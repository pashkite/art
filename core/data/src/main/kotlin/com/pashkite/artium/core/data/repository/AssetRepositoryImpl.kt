package com.pashkite.artium.core.data.repository

import com.pashkite.artium.core.data.local.dao.AssetDao
import com.pashkite.artium.core.data.local.entity.CollectionAssetCrossRef
import com.pashkite.artium.core.data.mapper.toDomain
import com.pashkite.artium.core.data.mapper.toEntity
import com.pashkite.artium.core.model.Asset
import com.pashkite.artium.core.model.AssetCollection
import com.pashkite.artium.core.model.ClockProvider
import com.pashkite.artium.core.model.repository.AssetRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AssetRepositoryImpl @Inject constructor(
    private val assetDao: AssetDao,
    private val clockProvider: ClockProvider,
) : AssetRepository {

    override fun observeAssets(
        query: String,
        provider: String?,
        category: String?,
        clothedSafeOnly: Boolean,
    ): Flow<List<Asset>> = assetDao.observeAssets(
        query = query.trim().lowercase(),
        provider = provider,
        category = category,
        clothedSafeOnly = clothedSafeOnly,
    ).map { list -> list.map { it.toDomain() } }

    override suspend fun getById(assetId: String): Asset? =
        assetDao.getById(assetId)?.toDomain()

    override suspend fun findByCanonicalUrl(url: String): Asset? =
        assetDao.findByCanonicalUrl(url)?.toDomain()

    override suspend fun findBySha256(sha256: String): Asset? =
        assetDao.findBySha256(sha256)?.toDomain()

    override suspend fun upsertAsset(asset: Asset) {
        assetDao.upsertAsset(asset.toEntity())
    }

    override suspend fun deleteAsset(assetId: String) {
        assetDao.deleteAssetById(assetId)
    }

    override suspend fun setFavorite(assetId: String, favorite: Boolean) {
        assetDao.setFavorite(assetId, favorite, clockProvider.nowMillis())
    }

    override fun observeCollections(): Flow<List<AssetCollection>> =
        assetDao.observeCollections().map { list -> list.map { it.toDomain() } }

    override suspend fun upsertCollection(collection: AssetCollection) {
        assetDao.upsertCollection(collection.toEntity())
    }

    override suspend fun deleteCollection(collectionId: String) {
        assetDao.deleteCollectionById(collectionId)
    }

    override suspend fun addAssetToCollection(collectionId: String, assetId: String, addedAtMs: Long) {
        assetDao.upsertCrossRef(CollectionAssetCrossRef(collectionId, assetId, addedAtMs))
    }

    override suspend fun removeAssetFromCollection(collectionId: String, assetId: String) {
        assetDao.removeCrossRef(collectionId, assetId)
    }

    override fun observeAssetsInCollection(collectionId: String): Flow<List<Asset>> =
        assetDao.observeAssetsInCollection(collectionId).map { list -> list.map { it.toDomain() } }
}
