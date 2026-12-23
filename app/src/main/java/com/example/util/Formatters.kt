package com.example.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object Formatters {
    fun formatBytes(bytes: Long, showUnitSpace: Boolean = true): String {
        if (bytes <= 0L) return if (showUnitSpace) "0 MB" else "0MB"
        val sep = if (showUnitSpace) " " else ""
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f%sGB", bytes / gb, sep)
            bytes >= mb * 10 -> String.format(Locale.US, "%.0f%sMB", bytes / mb, sep)
            bytes >= mb -> String.format(Locale.US, "%.1f%sMB", bytes / mb, sep)
            else -> String.format(Locale.US, "%.0f%sKB", bytes / kb, sep)
        }
    }

    fun formatCompactGb(bytes: Long): String {
        if (bytes <= 0L) return "0 GB"
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        return if (gb >= 10.0) {
            String.format(Locale.US, "%.0f GB", gb)
        } else {
            String.format(Locale.US, "%.1f GB", gb)
        }
    }

    fun formatAnimationScale(scale: Float): String {
        if (scale <= 0f) return "Off"
        return if (abs(scale - scale.toInt()) < 0.01f) {
            String.format(Locale.US, "%.0fx", scale)
        } else {
            String.format(Locale.US, "%.1fx", scale)
        }
    }

    fun formatRelativeTime(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (timestampMs <= 0L) return ""
        val diffMs = (nowMs - timestampMs).coerceAtLeast(0L)
        val minutes = diffMs / 60_000L
        val hours = minutes / 60L
        val days = hours / 24L
        return when {
            minutes < 1 -> "Just now"
            minutes < 60 -> "${minutes}m ago"
            hours < 24 -> "${hours}h ago"
            days < 7 -> "${days}d ago"
            else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timestampMs))
        }
    }

    fun formatTimeOfDay(timestampMs: Long): String =
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(timestampMs))

    fun formatDurationShort(ms: Long): String {
        if (ms < 60_000L) return ""
        val mins = ms / 60_000L
        val hrs = mins / 60L
        val remMins = mins % 60L
        return when {
            hrs > 0 && remMins > 0 -> "${hrs}h ${remMins}m today"
            hrs > 0 -> "${hrs}h today"
            else -> "${mins}m today"
        }
    }
}
