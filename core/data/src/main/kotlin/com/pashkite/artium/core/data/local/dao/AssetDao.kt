package com.pashkite.artium.core.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.pashkite.artium.core.data.local.entity.AssetEntity
import com.pashkite.artium.core.data.local.entity.CollectionAssetCrossRef
import com.pashkite.artium.core.data.local.entity.CollectionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AssetDao {
    @Query(
        """
        SELECT * FROM assets
        WHERE (:query = '' OR searchText LIKE '%' || :query || '%' OR tagsText LIKE '%' || :query || '%')
          AND (:provider IS NULL OR provider = :provider)
          AND (:category IS NULL OR category = :category)
          AND (:clothedSafeOnly = 0 OR isClothedSafe = 1)
        ORDER BY isFavorite DESC, updatedAtMs DESC
        """
    )
    fun observeAssets(
        query: String,
        provider: String?,
        category: String?,
        clothedSafeOnly: Boolean,
    ): Flow<List<AssetEntity>>

    @Query("SELECT * FROM assets WHERE id = :assetId")
    suspend fun getById(assetId: String): AssetEntity?

    @Query("SELECT * FROM assets WHERE canonicalUrl = :url LIMIT 1")
    suspend fun findByCanonicalUrl(url: String): AssetEntity?

    @Query("SELECT * FROM assets WHERE sha256 = :sha256 LIMIT 1")
    suspend fun findBySha256(sha256: String): AssetEntity?

    @Upsert
    suspend fun upsertAsset(asset: AssetEntity)

    @Upsert
    suspend fun upsertAssets(assets: List<AssetEntity>)

    @Query("DELETE FROM assets WHERE id = :assetId")
    suspend fun deleteAssetById(assetId: String)

    @Query("UPDATE assets SET isFavorite = :favorite, updatedAtMs = :updatedAtMs WHERE id = :assetId")
    suspend fun setFavorite(assetId: String, favorite: Boolean, updatedAtMs: Long)

    @Query("SELECT * FROM collections ORDER BY name ASC")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Upsert
    suspend fun upsertCollection(collection: CollectionEntity)

    @Upsert
    suspend fun upsertCollections(collections: List<CollectionEntity>)

    @Query("DELETE FROM collections WHERE id = :collectionId")
    suspend fun deleteCollectionById(collectionId: String)

    @Upsert
    suspend fun upsertCrossRef(crossRef: CollectionAssetCrossRef)

    @Upsert
    suspend fun upsertCrossRefs(crossRefs: List<CollectionAssetCrossRef>)

    @Query("DELETE FROM collection_assets WHERE collectionId = :collectionId AND assetId = :assetId")
    suspend fun removeCrossRef(collectionId: String, assetId: String)

    @Query(
        """
        SELECT a.* FROM assets a
        INNER JOIN collection_assets ca ON a.id = ca.assetId
        WHERE ca.collectionId = :collectionId
        ORDER BY ca.addedAtMs DESC
        """
    )
    fun observeAssetsInCollection(collectionId: String): Flow<List<AssetEntity>>

    @Query("SELECT * FROM assets")
    suspend fun getAllAssetsOnce(): List<AssetEntity>

    @Query("SELECT * FROM collections")
    suspend fun getAllCollectionsOnce(): List<CollectionEntity>

    @Query("SELECT * FROM collection_assets")
    suspend fun getAllCrossRefsOnce(): List<CollectionAssetCrossRef>

    @Query("DELETE FROM collection_assets")
    suspend fun deleteAllCrossRefs()

    @Query("DELETE FROM collections")
    suspend fun deleteAllCollections()

    @Query("DELETE FROM assets")
    suspend fun deleteAllAssets()
}
