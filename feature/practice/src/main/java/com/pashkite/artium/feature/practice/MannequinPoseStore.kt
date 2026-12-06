package com.pashkite.artium.feature.practice

import java.io.File

/** A pose the user saved from the 3D mannequin (F23 save/load). */
data class SavedMannequinPose(val name: String, val file: File)

/**
 * Saves mannequin poses as JSON files (one per pose) in the app's private storage. Names are kept readable
 * (Korean allowed); only characters that are unsafe in file names are replaced.
 */
class MannequinPoseStore(private val dir: File) {
    fun list(): List<SavedMannequinPose> =
        (dir.listFiles { f -> f.isFile && f.name.endsWith(SUFFIX) } ?: emptyArray())
            .sortedByDescending { it.lastModified() }
            .map { SavedMannequinPose(it.name.removeSuffix(SUFFIX), it) }

    fun save(name: String, skeleton: List<ArticulatedJoint>): SavedMannequinPose {
        val safe = name.trim().replace(Regex("[\\\\/:*?\"<>|]+"), "_").take(40).ifBlank { "내 포즈" }
        dir.mkdirs()
        val target = File(dir, safe + SUFFIX)
        val tmp = File(dir, "$safe$SUFFIX.tmp")
        tmp.writeText(Mannequin3DEngine.encodePose(skeleton))
        if (!tmp.renameTo(target)) {
            target.delete()
            check(tmp.renameTo(target)) { "포즈 파일을 저장하지 못했습니다" }
        }
        return SavedMannequinPose(safe, target)
    }

    /** Reads a saved pose onto the current skeleton definition (joints missing from the file keep their rest pose). */
    fun load(pose: SavedMannequinPose, base: List<ArticulatedJoint>): List<ArticulatedJoint> {
        val saved = Mannequin3DEngine.decodePose(pose.file.readText()).associateBy { it.id }
        return base.map { j -> saved[j.id]?.let { s -> j.withClampedRotation(s.rotXDeg, s.rotYDeg, s.rotZDeg) } ?: j }
    }

    fun delete(pose: SavedMannequinPose): Boolean = pose.file.delete()

    private companion object { const val SUFFIX = ".pose.json" }
}
