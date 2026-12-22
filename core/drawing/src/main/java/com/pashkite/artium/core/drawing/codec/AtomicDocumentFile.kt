package com.pashkite.artium.core.drawing.codec

import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Write and sync a sibling before publishing. Never unlink or copy over a good document. */
internal fun writeDocumentAtomically(
    target: File,
    publish: (File, File) -> Unit = { staged, destination ->
        Files.move(staged.toPath(), destination.toPath(),
            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    },
    write: (OutputStream) -> Unit,
) {
    val destination = target.absoluteFile
    val directory = requireNotNull(destination.parentFile)
    directory.mkdirs()
    val staged = File.createTempFile("artium-", ".tmp", directory)
    try {
        FileOutputStream(staged).use { stream ->
            write(stream)
            stream.flush()
            stream.fd.sync()
        }
        publish(staged, destination)
    } finally {
        staged.delete()
    }
}
