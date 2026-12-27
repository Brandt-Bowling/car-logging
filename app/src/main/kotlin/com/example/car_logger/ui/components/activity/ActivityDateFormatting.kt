package com.example.car_logger.ui.components.activity

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun formatActivityDate(
    timestampMs: Long,
    includeTime: Boolean,
    zoneId: ZoneId = ZoneId.systemDefault()
): String {
    if (timestampMs <= 0L) return ""
    val zdt = Instant.ofEpochMilli(timestampMs).atZone(zoneId)
    val dateFmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
    val hasTime = includeTime && (zdt.hour != 0 || zdt.minute != 0)
    return if (hasTime) {
        val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
        "${zdt.format(dateFmt)} · ${zdt.format(timeFmt)}"
    } else {
        zdt.format(dateFmt)
    }
}
