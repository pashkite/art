package com.pashkite.artium

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CrashLogTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun crashIsKeptOnTheDevice_untilDismissed() {
        CrashLog.clear(context)
        assertThat(CrashLog.pending(context)).isNull()

        CrashLog.write(context, "1.0.0-test", "main", IllegalStateException("boom"), nowMs = 0L)
        val report = CrashLog.pending(context)!!
        assertThat(report).contains("Artium 1.0.0-test")
        assertThat(report).contains("IllegalStateException: boom")
        assertThat(report).contains("스레드: main")

        CrashLog.clear(context)
        assertThat(CrashLog.pending(context)).isNull()
    }

    @Test
    fun veryLongTraces_areCut() {
        fun deep(n: Int): Nothing = if (n == 0) throw RuntimeException("deep") else deep(n - 1)
        val error = runCatching { deep(3000) }.exceptionOrNull()!!
        CrashLog.write(context, "1.0.0-test", "main", error)
        assertThat(CrashLog.pending(context)!!.length).isLessThan(17_000)
        CrashLog.clear(context)
    }

    @Test
    fun handler_recordsAndHandsOnToThePreviousOne() {
        CrashLog.clear(context)
        var handedOn: Throwable? = null
        val original = Thread.getDefaultUncaughtExceptionHandler()
        try {
            Thread.setDefaultUncaughtExceptionHandler { _, e -> handedOn = e }
            CrashLog.install(context, "1.0.0-test")
            val error = RuntimeException("uncaught")
            Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), error)
            assertThat(handedOn).isSameInstanceAs(error)
            assertThat(CrashLog.pending(context)).contains("uncaught")
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(original)
            CrashLog.clear(context)
        }
    }
}
