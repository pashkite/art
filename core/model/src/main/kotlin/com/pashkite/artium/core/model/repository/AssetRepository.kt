package com.pashkite.artium.core.model.repository

import com.pashkite.artium.core.model.Asset
import com.pashkite.artium.core.model.AssetCollection
import kotlinx.coroutines.flow.Flow

interface AssetRepository {
    fun observeAssets(
        query: String = "",
        provider: String? = null,
        category: String? = null,
        clothedSafeOnly: Boolean = true,
    ): Flow<List<Asset>>

    suspend fun getById(assetId: String): Asset?
    suspend fun findByCanonicalUrl(url: String): Asset?
    suspend fun findBySha256(sha256: String): Asset?
    suspend fun upsertAsset(asset: Asset)
    suspend fun deleteAsset(assetId: String)
    suspend fun setFavorite(assetId: String, favorite: Boolean)

    fun observeCollections(): Flow<List<AssetCollection>>
    suspend fun upsertCollection(collection: AssetCollection)
    suspend fun deleteCollection(collectionId: String)
    suspend fun addAssetToCollection(collectionId: String, assetId: String, addedAtMs: Long)
    suspend fun removeAssetFromCollection(collectionId: String, assetId: String)
    fun observeAssetsInCollection(collectionId: String): Flow<List<Asset>>
}
