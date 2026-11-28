package com.pashkite.artium.core.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "collections",
    indices = [
        Index(value = ["name"]),
    ],
)
data class CollectionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)
