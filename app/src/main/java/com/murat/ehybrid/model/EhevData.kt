package com.murat.ehybrid.model

import kotlin.math.abs
import kotlin.math.roundToInt

enum class EhevMode(val label: String, val colorHex: Long) {
    EV_DRIVE("EV SÜRÜŞÜ", 0xFF00E676),
    HYBRID_DRIVE("HİBRİT SÜRÜŞ", 0xFFFF9100),
    ENGINE_DRIVE("MOTOR SÜRÜŞÜ", 0xFFFF5252),
    REGENERATION("ŞARJ OLUYOR", 0xFF00E5FF),
    STOPPED("BEKLEME", 0xFF90A4AE)
}

enum class ObdConnectionStatus(val label: String, val colorHex: Long) {
    DISCONNECTED("OBD BAĞLANTISI YOK", 0xFFFF5252),
    CONNECTING("OBD ARANIYOR...", 0xFFFFD600),
    CONNECTED("OBD BAĞLANTISI YAPILDI", 0xFF00E676),
    SIMULATION("SİMÜLASYON TEST MODU", 0xFF00E5FF)
}

data class EhevTelemetry(
    val speedKmH: Int = 0,
    val engineRpm: Int = 0,
    val coolantTempC: Int = 85,
    val mode: EhevMode = EhevMode.STOPPED,
    val isEngineClutchedToWheels: Boolean = false,
    val isRegenerating: Boolean = false,
    val batterySocPercent: Int = 60,
    val battery12vVoltage: Float = 12.6f,
    val fuelLevelPercent: Int? = 65,
    val fuelLevelExactPercent: Float? = null,
    val instantLitersPer100Km: Float = 0f,
    val instantLitersPerHour: Float = 0f,
    val engineLoadPercent: Int = 0,
    val throttlePercent: Int = 0,
    val stftPercent: Float? = null,
    val ltftPercent: Float? = null,
    val ambientTempC: Int? = null,
    val parkDrainSummary: String = "",
    val isConnected: Boolean = false,
    val obdStatus: ObdConnectionStatus = ObdConnectionStatus.DISCONNECTED,
    val obdMessage: String = "OBD Aranıyor...",
    val obdDebugInfo: String = ""
) {
    val fuelLevelLiters: Float
        get() {
            val pct = fuelLevelExactPercent ?: (fuelLevelPercent ?: 65).toFloat()
            return ((pct * 40.0f) / 100.0f).coerceIn(0f, 40.0f)
        }

    val isIceWarning: Boolean
        get() = ambientTempC != null && ambientTempC <= 3

    val fuelHealthLabel: String
        get() {
            val lt = ltftPercent ?: return "Ölçülüyor..."
            val a = abs(lt)
            return when {
                a <= 7.0f -> "Mükemmel (${String.format("%+.1f", lt)}%)"
                a <= 12.0f -> "Normal (${String.format("%+.1f", lt)}%)"
                else -> "Anormal Yakıt! (${String.format("%+.1f", lt)}%)"
            }
        }

    val isFuelHealthAbnormal: Boolean
        get() = ltftPercent != null && abs(ltftPercent) > 12.0f
}

data class TripStats(
    val startTime: Long = System.currentTimeMillis(),
    val totalDistanceKm: Double = 0.0,
    val evDistanceKm: Double = 0.0,
    val hybridDistanceKm: Double = 0.0,
    val engineDistanceKm: Double = 0.0,
    val totalTimeSeconds: Long = 0,
    val evTimeSeconds: Long = 0,
    val hybridTimeSeconds: Long = 0,
    val engineTimeSeconds: Long = 0,
    val maxSpeedKmH: Int = 0,
    val regenKwh: Double = 0.0,
    val actualFuelLiters: Double = 0.0,
    val hardAccelEvents: Int = 0
) {
    val fuelConsumedLiters: Double
        get() {
            if (actualFuelLiters > 0.005) return actualFuelLiters
            return (totalDistanceKm * 0.048 * (1.0 - (evPercent / 100.0))).coerceAtLeast(0.0)
        }

    val avgLitersPer100Km: Double
        get() = if (totalDistanceKm >= 0.15) {
            ((fuelConsumedLiters / totalDistanceKm) * 100.0).coerceIn(0.0, 25.0)
        } else 0.0

    val ecoScore: Int
        get() {
            if (totalDistanceKm < 0.05 && totalTimeSeconds < 10) return 85
            val modePts = (evPercent * 0.55) + (hybridPercent * 0.25)
            val throttlePenalty = (hardAccelEvents * 3.5).coerceAtMost(28.0)
            val throttlePts = (30.0 - throttlePenalty).coerceAtLeast(2.0)
            val regenBonus = ((regenKwh / (totalDistanceKm.coerceAtLeast(1.0) * 0.025)) * 15.0).coerceIn(4.0, 15.0)
            return (modePts + throttlePts + regenBonus).roundToInt().coerceIn(20, 100)
        }

    val evPercent: Int
        get() {
            if (totalDistanceKm >= 0.02) {
                return ((evDistanceKm / totalDistanceKm) * 100).roundToInt().coerceIn(0, 100)
            }
            val activeTime = evTimeSeconds + hybridTimeSeconds + engineTimeSeconds
            if (activeTime > 0) {
                return ((evTimeSeconds.toDouble() / activeTime) * 100).roundToInt().coerceIn(0, 100)
            }
            return 0
        }

    val hybridPercent: Int
        get() {
            if (totalDistanceKm >= 0.02) {
                return ((hybridDistanceKm / totalDistanceKm) * 100).roundToInt().coerceIn(0, 100)
            }
            val activeTime = evTimeSeconds + hybridTimeSeconds + engineTimeSeconds
            if (activeTime > 0) {
                return ((hybridTimeSeconds.toDouble() / activeTime) * 100).roundToInt().coerceIn(0, 100)
            }
            return 0
        }

    val enginePercent: Int
        get() {
            if (totalDistanceKm >= 0.02) {
                return (100 - (evPercent + hybridPercent)).coerceIn(0, 100)
            }
            val activeTime = evTimeSeconds + hybridTimeSeconds + engineTimeSeconds
            if (activeTime > 0) {
                return (100 - (evPercent + hybridPercent)).coerceIn(0, 100)
            }
            return 0
        }

    val avgSpeedKmH: Double
        get() = if (totalTimeSeconds > 0) (totalDistanceKm / (totalTimeSeconds / 3600.0)) else 0.0
}
