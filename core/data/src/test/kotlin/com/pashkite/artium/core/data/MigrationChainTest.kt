package com.pashkite.artium.core.data

import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.data.local.ArtiumDatabase
import com.pashkite.artium.core.data.local.ArtiumMigrations
import org.junit.Test

/**
 * An app update must open the database the previous version left behind. Artium never falls back to a
 * destructive migration (that would erase the user's progress and artwork records), so every schema
 * version step needs its own migration. This test fails when CURRENT_SCHEMA_VERSION is raised without
 * adding the migration for each step.
 */
class MigrationChainTest {

    @Test
    fun everySchemaVersionStep_hasAMigration() {
        val steps = ArtiumMigrations.ALL.map { it.startVersion to it.endVersion }.toSet()
        for (v in 2..ArtiumDatabase.CURRENT_SCHEMA_VERSION) {
            assertThat(steps).contains((v - 1) to v)
        }
        // No migration may point past the current schema or go backwards.
        ArtiumMigrations.ALL.forEach {
            assertThat(it.endVersion).isAtMost(ArtiumDatabase.CURRENT_SCHEMA_VERSION)
            assertThat(it.endVersion).isGreaterThan(it.startVersion)
        }
    }
}
