package com.murat.ehybrid.model

import kotlin.math.roundToInt

enum class EhevMode(val title: String, val colorHex: Long) {
    EV_DRIVE("EV SÜRÜŞÜ (SAF ELEKTRİK)", 0xFF00E676),        // Parlak Yeşil
    HYBRID_DRIVE("HİBRİT SÜRÜŞ (SERİ HİBRİT)", 0xFFFF9100),   // Canlı Turuncu
    ENGINE_DRIVE("DİREKT MOTOR SÜRÜŞÜ", 0xFFFF5252),         // Kırmızı
    REGENERATION("REJENERASYON (ŞARJ OLUYOR)", 0xFF00E5FF),    // Camgöbeği (Cyan)
    STOPPED("HAZIR (DURUYOR)", 0xFF9E9E9E)                   // Gri
}

enum class ObdConnectionStatus(val label: String, val colorHex: Long) {
    DISCONNECTED("OBD BAĞLANTISI YOK", 0xFFFF5252),          // Kırmızı
    CONNECTING("OBD ARANIYOR...", 0xFFFFD600),              // Sarı
    CONNECTED("OBD BAĞLANTISI YAPILDI", 0xFF00E676),        // Canlı Yeşil
    SIMULATION("SİMÜLASYON TEST MODU", 0xFF00E5FF)           // Mavi/Camgöbeği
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
    val maxSpeedKmH: Int = 0
) {
    /**
     * Sürüş yüzdeleri: Mesafe 20 metre (0.02 km) üzerindeyse mesafe bazlı;
     * Henüz araç yeni çalıştırıldıysa veya test modundaysa süre bazlı hesaplanır.
     * Böylece ekranda asla boş veya %0 kalmaz!
     */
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
                val rem = 100 - (evPercent + hybridPercent)
                return rem.coerceIn(0, 100)
            }
            val activeTime = evTimeSeconds + hybridTimeSeconds + engineTimeSeconds
            if (activeTime > 0) {
                val rem = 100 - (evPercent + hybridPercent)
                return rem.coerceIn(0, 100)
            }
            return 0
        }

    val avgSpeedKmH: Double
        get() = if (totalTimeSeconds > 0) (totalDistanceKm / (totalTimeSeconds / 3600.0)) else 0.0
}
