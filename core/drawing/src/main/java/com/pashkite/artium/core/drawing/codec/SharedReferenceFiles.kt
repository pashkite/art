package com.pashkite.artium.core.drawing.codec

import java.io.File

/** App-private files that one screen leaves for another (e.g. a 3D pose sent to the drawing studio). */
object SharedReferenceFiles {
    /** Latest 3D mannequin pose rendered by the practice screen for use in the studio. */
    fun mannequinPng(filesDir: File): File = File(File(filesDir, "shared"), "mannequin_reference.png")
}
