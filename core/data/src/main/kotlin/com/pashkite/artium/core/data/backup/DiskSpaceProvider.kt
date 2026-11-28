package com.pashkite.artium.core.data.backup

import android.os.StatFs
import java.io.File

interface DiskSpaceProvider {
    fun availableBytes(path: File): Long
}

class AndroidDiskSpaceProvider : DiskSpaceProvider {
    override fun availableBytes(path: File): Long {
        val target = if (path.exists()) path else path.parentFile ?: path
        return runCatching { StatFs(target.absolutePath).availableBytes }
            .getOrElse { target.usableSpace }
    }
}
