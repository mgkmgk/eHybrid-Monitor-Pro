package com.murat.hondaehev.model

import java.text.SimpleDateFormat
import java.util.*

data class RecordedTrip(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val totalDistanceKm: Double = 0.0,
    val evDistanceKm: Double = 0.0,
    val hybridDistanceKm: Double = 0.0,
    val engineDistanceKm: Double = 0.0,
    val totalTimeSeconds: Long = 0,
    val evPercent: Int = 0,
    val hybridPercent: Int = 0,
    val enginePercent: Int = 0,
    val avgSpeedKmH: Double = 0.0,
    val maxSpeedKmH: Int = 0
) {
    val dateFormatted: String
        get() {
            val sdf = SimpleDateFormat("dd MMM HH:mm", Locale("tr"))
            return sdf.format(Date(timestamp))
        }

    val durationFormatted: String
        get() {
            val mins = totalTimeSeconds / 60
            return if (mins >= 60) "${mins / 60} sa ${mins % 60} dk" else "$mins dk"
        }
}
