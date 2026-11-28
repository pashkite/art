package com.pashkite.artium.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

interface ClockProvider {
    fun nowMillis(): Long
    fun zoneId(): ZoneId
}

object SystemClockProvider : ClockProvider {
    override fun nowMillis(): Long = System.currentTimeMillis()
    override fun zoneId(): ZoneId = ZoneId.systemDefault()
}

object TimeUtils {
    const val MILLIS_PER_DAY: Long = 86_400_000L

    fun toLocalDate(epochMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate()

    fun toLocalDateKey(epochMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): String =
        toLocalDate(epochMillis, zoneId).format(DateTimeFormatter.ISO_LOCAL_DATE)

    /**
     * Returns [startInclusiveMillis, endExclusiveMillis) in UTC epoch millis for the given local date.
     * Note: LongRange is inclusive on both ends, so endInclusive = nextDayStart - 1L.
     */
    fun localDayBoundsUtcMillis(
        localDate: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): LongRange {
        val startMillis = localDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val nextDayStartMillis = localDate.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        return startMillis until nextDayStartMillis
    }
}
