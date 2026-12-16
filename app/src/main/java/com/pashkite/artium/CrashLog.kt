package com.pashkite.artium

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the last crash on the device so the next launch can tell the user what happened (docs/RELEASE.md).
 *
 * Nothing is sent anywhere: the app has no network permission and no crash service. The record holds
 * the app version, the Android version, the device model and the stack trace — no drawings, file names
 * or settings. The user may share it themselves from the notice (an explicit share sheet), or dismiss it.
 */
object CrashLog {
    private const val DIR = "crash"
    private const val FILE = "last_crash.txt"

    /** Chains in front of the existing handler, so the system still shows its dialog and ends the process. */
    fun install(context: Context, versionName: String) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(appContext, versionName, thread.name, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    fun write(context: Context, versionName: String, threadName: String, error: Throwable, nowMs: Long = System.currentTimeMillis()) {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val text = buildString {
            appendLine("Artium $versionName")
            appendLine("시각: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT).format(Date(nowMs))}")
            appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("스레드: $threadName")
            appendLine()
            // Long traces (deep recursion) are cut so the file stays small.
            append(trace.take(MAX_TRACE_CHARS))
        }
        val dir = File(context.filesDir, DIR).apply { mkdirs() }
        val tmp = File(dir, "$FILE.tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(File(dir, FILE))) {
            File(dir, FILE).writeText(text)
            tmp.delete()
        }
    }

    /** The crash recorded since the user last dismissed one, or null. */
    fun pending(context: Context): String? =
        File(File(context.filesDir, DIR), FILE).takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }

    fun clear(context: Context) {
        File(File(context.filesDir, DIR), FILE).delete()
    }

    private const val MAX_TRACE_CHARS = 16_000
}
