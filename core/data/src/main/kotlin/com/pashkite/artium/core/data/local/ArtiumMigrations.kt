package com.pashkite.artium.core.data.local

import androidx.room.RoomDatabase
import androidx.room.migration.Migration

/**
 * Explicit Room migration registry.
 * Artium NEVER uses fallbackToDestructiveMigration() to protect user data.
 */
object ArtiumMigrations {
    val ALL: Array<Migration> = emptyArray()

    fun RoomDatabase.Builder<ArtiumDatabase>.applyArtiumMigrations(): RoomDatabase.Builder<ArtiumDatabase> {
        if (ALL.isNotEmpty()) {
            addMigrations(*ALL)
        }
        return this
    }
}
