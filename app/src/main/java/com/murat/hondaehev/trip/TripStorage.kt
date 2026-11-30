package com.murat.hondaehev.trip

import android.content.Context
import android.content.SharedPreferences
import com.murat.hondaehev.model.RecordedTrip
import com.murat.hondaehev.model.TripStats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

object TripStorage {

    private const val PREFS_NAME = "honda_ehev_trips"
    private const val KEY_TRIPS = "trips_history_json"
    private const val KEY_LAST_PARK_VOLTAGE = "last_park_voltage"
    private const val KEY_LAST_PARK_TIME = "last_park_time"
    private const val KEY_PARK_DRAIN_SUMMARY = "park_drain_summary"
    private const val MAX_TRIPS = 10

    private var prefs: SharedPreferences? = null

    private val _historyFlow = MutableStateFlow<List<RecordedTrip>>(emptyList())
    val historyFlow: StateFlow<List<RecordedTrip>> = _historyFlow.asStateFlow()

    private val _parkDrainSummaryFlow = MutableStateFlow("")
    val parkDrainSummaryFlow: StateFlow<String> = _parkDrainSummaryFlow.asStateFlow()

    private var hasCalculatedMorningDrain = false

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            loadTrips()
            _parkDrainSummaryFlow.value = prefs?.getString(KEY_PARK_DRAIN_SUMMARY, "") ?: ""
        }
    }

    private fun loadTrips() {
        val jsonStr = prefs?.getString(KEY_TRIPS, null) ?: return
        try {
            val arr = JSONArray(jsonStr)
            val list = mutableListOf<RecordedTrip>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    RecordedTrip(
                        id = obj.optString("id"),
                        timestamp = obj.optLong("timestamp"),
                        totalDistanceKm = obj.optDouble("totalDistanceKm"),
                        evDistanceKm = obj.optDouble("evDistanceKm"),
                        hybridDistanceKm = obj.optDouble("hybridDistanceKm"),
                        engineDistanceKm = obj.optDouble("engineDistanceKm"),
                        totalTimeSeconds = obj.optLong("totalTimeSeconds"),
                        evPercent = obj.optInt("evPercent"),
                        hybridPercent = obj.optInt("hybridPercent"),
                        enginePercent = obj.optInt("enginePercent"),
                        avgSpeedKmH = obj.optDouble("avgSpeedKmH"),
                        maxSpeedKmH = obj.optInt("maxSpeedKmH")
                    )
                )
            }
            _historyFlow.value = list
        } catch (_: Exception) {}
    }

    fun recordTrip(stats: TripStats) {
        if (stats.totalDistanceKm < 0.2) return

        val newTrip = RecordedTrip(
            timestamp = stats.startTime,
            totalDistanceKm = stats.totalDistanceKm,
            evDistanceKm = stats.evDistanceKm,
            hybridDistanceKm = stats.hybridDistanceKm,
            engineDistanceKm = stats.engineDistanceKm,
            totalTimeSeconds = stats.totalTimeSeconds,
            evPercent = stats.evPercent,
            hybridPercent = stats.hybridPercent,
            enginePercent = stats.enginePercent,
            avgSpeedKmH = stats.avgSpeedKmH,
            maxSpeedKmH = stats.maxSpeedKmH
        )

        val currentList = _historyFlow.value.toMutableList()
        currentList.add(0, newTrip)
        val trimmed = if (currentList.size > MAX_TRIPS) currentList.take(MAX_TRIPS) else currentList

        _historyFlow.value = trimmed
        persist(trimmed)
    }

    /**
     * 12V Akü Park Takibi:
     * Kontak ilk açıldığında sabahki voltaj ile dünkü son kapanış voltajını karşılaştırır.
     */
    fun process12vVoltage(currentVoltage: Float) {
        val p = prefs ?: return
        val now = System.currentTimeMillis()

        // 1. Yeni sürüş başlangıcı: İlk kez voltaj geldiğinde farkı hesapla
        if (!hasCalculatedMorningDrain) {
            val lastParkV = p.getFloat(KEY_LAST_PARK_VOLTAGE, 0f)
            val lastParkT = p.getLong(KEY_LAST_PARK_TIME, 0L)

            if (lastParkV > 10.0f && lastParkT > 0L) {
                val elapsedHours = ((now - lastParkT) / (1000.0 * 3600.0)).coerceAtLeast(0.1)
                val diffV = currentVoltage - lastParkV

                // Şarj devrede değilken (akü < 13.0V iken dinlenme voltajı)
                val statusEmoji = when {
                    diffV >= -0.20f -> "🟢 Normal / Tüketim Çok Düşük"
                    diffV >= -0.40f -> "🟡 Orta Seviye Deşarj"
                    else -> "🔴 Yüksek Tüketim"
                }

                val timeStr = if (elapsedHours >= 24) {
                    "${String.format("%.1f", elapsedHours / 24)} gün"
                } else {
                    "${String.format("%.1f", elapsedHours)} saat"
                }

                val summary = String.format(
                    "Parktan Bu Yana: %.2fV (%s) • %s",
                    diffV, timeStr, statusEmoji
                )

                _parkDrainSummaryFlow.value = summary
                p.edit().putString(KEY_PARK_DRAIN_SUMMARY, summary).apply()
            }
            hasCalculatedMorningDrain = true
        }

        // 2. Her sürüş esnasında/bitiminde son voltajı park voltajı olarak güncelle
        p.edit()
            .putFloat(KEY_LAST_PARK_VOLTAGE, currentVoltage)
            .putLong(KEY_LAST_PARK_TIME, now)
            .apply()
    }

    private fun persist(trips: List<RecordedTrip>) {
        val p = prefs ?: return
        try {
            val arr = JSONArray()
            for (t in trips) {
                val obj = JSONObject().apply {
                    put("id", t.id)
                    put("timestamp", t.timestamp)
                    put("totalDistanceKm", t.totalDistanceKm)
                    put("evDistanceKm", t.evDistanceKm)
                    put("hybridDistanceKm", t.hybridDistanceKm)
                    put("engineDistanceKm", t.engineDistanceKm)
                    put("totalTimeSeconds", t.totalTimeSeconds)
                    put("evPercent", t.evPercent)
                    put("hybridPercent", t.hybridPercent)
                    put("enginePercent", t.enginePercent)
                    put("avgSpeedKmH", t.avgSpeedKmH)
                    put("maxSpeedKmH", t.maxSpeedKmH)
                }
                arr.put(obj)
            }
            p.edit().putString(KEY_TRIPS, arr.toString()).apply()
        } catch (_: Exception) {}
    }

    fun clearHistory() {
        prefs?.edit()?.remove(KEY_TRIPS)?.apply()
        _historyFlow.value = emptyList()
    }
}
