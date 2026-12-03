package com.pashkite.artium.feature.practice

import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MannequinPoseStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun savedPose_roundTrips_andCanBeDeleted() {
        val store = MannequinPoseStore(tmp.newFolder("poses"))
        val base = Mannequin3DEngine.createDefaultSkeleton()
        val posed = Mannequin3DEngine.applyPreset(base, Mannequin3DEngine.PRESETS.first { it.id == "pose_18" })

        val saved = store.save("무릎/꿇기 연습", posed)
        assertThat(saved.name).isEqualTo("무릎_꿇기 연습")
        assertThat(store.list().map { it.name }).containsExactly("무릎_꿇기 연습")

        val loaded = store.load(store.list().single(), base)
        assertThat(loaded.first { it.id == "knee_L" }.rotXDeg).isEqualTo(posed.first { it.id == "knee_L" }.rotXDeg)
        assertThat(loaded.map { it.id }).isEqualTo(base.map { it.id })

        // Saving again under the same name replaces the file instead of adding a second entry.
        store.save("무릎/꿇기 연습", base)
        assertThat(store.list()).hasSize(1)
        assertThat(store.load(store.list().single(), base).first { it.id == "knee_L" }.rotXDeg).isEqualTo(0f)

        assertThat(store.delete(store.list().single())).isTrue()
        assertThat(store.list()).isEmpty()
    }
}
