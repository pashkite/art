package com.pashkite.artium.core.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "sessions",
    indices = [
        Index(value = ["status"]),
        Index(value = ["startedAtMs"]),
    ],
)
data class SessionEntity(
    @PrimaryKey val id: String,
    val type: String,
    val status: String,
    val title: String,
    val configJson: String,
    val currentItemIndex: Int,
    val elapsedMillis: Long,
    val startedAtMs: Long,
    val updatedAtMs: Long,
    val completedAtMs: Long?,
)
