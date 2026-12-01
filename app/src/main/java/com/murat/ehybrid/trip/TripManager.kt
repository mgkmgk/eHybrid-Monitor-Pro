package com.murat.ehybrid.trip

import com.murat.ehybrid.model.EhevMode
import com.murat.ehybrid.model.EhevTelemetry
import com.murat.ehybrid.model.ObdConnectionStatus
import com.murat.ehybrid.model.TripStats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

object TripManager {

    private val _telemetry = MutableStateFlow(EhevTelemetry())
    val telemetry: StateFlow<EhevTelemetry> = _telemetry.asStateFlow()

    private val _tripStats = MutableStateFlow(TripStats())
    val tripStats: StateFlow<TripStats> = _tripStats.asStateFlow()

    private var lastUpdateTime = System.currentTimeMillis()
    private var isTripStarted = false

    // Dinamik batarya hesaplama tamponu
    private var dynamicSoc: Float = 62.0f

    fun resetTrip() {
        if (_tripStats.value.totalDistanceKm >= 0.1 || _tripStats.value.totalTimeSeconds >= 60) {
            TripStorage.recordTrip(_tripStats.value)
            com.murat.ehybrid.license.LicenseManager.consumeDemoTrip()
        }
        lastUpdateTime = System.currentTimeMillis()
        _tripStats.value = TripStats(startTime = lastUpdateTime)
        isTripStarted = true
    }

    /**
     * Sürüş Bitti butonuna basıldığında sürüşü kaydeder ve özet pop-up'ı için döndürür
     */
    fun finishTripAndGetStats(): TripStats {
        val current = _tripStats.value
        if (current.totalDistanceKm >= 0.1 || current.totalTimeSeconds >= 60) {
            TripStorage.recordTrip(current)
            com.murat.ehybrid.license.LicenseManager.consumeDemoTrip()
        }
        return current
    }

    /**
     * Kontak kapandığında veya bağlantı koptuğunda tamamlanmış sürüşü otomatik kaydet
     */
    fun autoSaveTripIfEligible() {
        val current = _tripStats.value
        if (current.totalDistanceKm >= 0.2 || (current.totalTimeSeconds >= 120 && current.totalDistanceKm >= 0.05)) {
            TripStorage.recordTrip(current)
            com.murat.ehybrid.license.LicenseManager.consumeDemoTrip()
            lastUpdateTime = System.currentTimeMillis()
            _tripStats.value = TripStats(startTime = lastUpdateTime)
        }
    }

    fun updateObdStatus(status: ObdConnectionStatus, message: String, debugInfo: String? = null) {
        val current = _telemetry.value
        _telemetry.value = current.copy(
            obdStatus = status,
            obdMessage = message,
            obdDebugInfo = debugInfo ?: current.obdDebugInfo,
            isConnected = (status == ObdConnectionStatus.CONNECTED || status == ObdConnectionStatus.SIMULATION)
        )
    }

    /**
     * e-Hybrid Monitör mantığı ile anlık telemetriyi güncelle ve sürüş mesafesini hesapla
     */
    fun updateTelemetry(
        speedKmH: Int,
        engineRpm: Int,
        coolantTempC: Int,
        isConnected: Boolean,
        batterySocPercent: Int? = null,
        battery12vVoltage: Float = 12.6f,
        fuelLevelPercent: Int? = null,
        obdStatus: ObdConnectionStatus? = null,
        obdMessage: String? = null,
        obdDebugInfo: String? = null
    ) {
        val now = System.currentTimeMillis()
        val dtSeconds = ((now - lastUpdateTime) / 1000.0).coerceIn(0.1, 5.0)
        lastUpdateTime = now

        if (!isTripStarted) {
            resetTrip()
        }

        // 12V Akü takibi & park analizi
        TripStorage.process12vVoltage(battery12vVoltage)

        // e-Hybrid Monitör Mod Tespiti
        val mode = when {
            speedKmH == 0 -> EhevMode.STOPPED

            engineRpm < 300 -> {
                if (speedKmH < _telemetry.value.speedKmH) {
                    EhevMode.REGENERATION
                } else {
                    EhevMode.EV_DRIVE
                }
            }

            speedKmH >= 75 && engineRpm in 1200..3200 -> EhevMode.ENGINE_DRIVE

            else -> EhevMode.HYBRID_DRIVE
        }

        // Hibrit Batarya Şarj Seviyesi (SOC):
        val finalSoc = if (batterySocPercent != null && batterySocPercent > 0) {
            dynamicSoc = batterySocPercent.toFloat()
            batterySocPercent
        } else {
            when (mode) {
                EhevMode.REGENERATION -> dynamicSoc += (0.22f * dtSeconds.toFloat())
                EhevMode.EV_DRIVE -> dynamicSoc -= (0.14f * dtSeconds.toFloat())
                EhevMode.HYBRID_DRIVE -> {
                    if (dynamicSoc < 68f) dynamicSoc += (0.08f * dtSeconds.toFloat())
                    else if (dynamicSoc > 72f) dynamicSoc -= (0.05f * dtSeconds.toFloat())
                }
                EhevMode.ENGINE_DRIVE -> {
                    if (dynamicSoc < 65f) dynamicSoc += (0.04f * dtSeconds.toFloat())
                }
                EhevMode.STOPPED -> { }
            }
            dynamicSoc = dynamicSoc.coerceIn(35f, 85f)
            dynamicSoc.roundToInt()
        }

        val effectiveStatus = obdStatus ?: _telemetry.value.obdStatus
        val effectiveMsg = obdMessage ?: _telemetry.value.obdMessage
        val effectiveDebug = obdDebugInfo ?: _telemetry.value.obdDebugInfo

        _telemetry.value = EhevTelemetry(
            speedKmH = speedKmH,
            engineRpm = engineRpm,
            coolantTempC = coolantTempC,
            mode = mode,
            isEngineClutchedToWheels = (mode == EhevMode.ENGINE_DRIVE),
            isRegenerating = (mode == EhevMode.REGENERATION),
            batterySocPercent = finalSoc,
            battery12vVoltage = battery12vVoltage,
            fuelLevelPercent = fuelLevelPercent ?: _telemetry.value.fuelLevelPercent ?: 65,
            parkDrainSummary = TripStorage.parkDrainSummaryFlow.value,
            isConnected = isConnected,
            obdStatus = effectiveStatus,
            obdMessage = effectiveMsg,
            obdDebugInfo = effectiveDebug
        )

        // Sürüş İstatistiklerini güncelle
        val deltaDistKm = if (speedKmH > 0) (speedKmH / 3600.0) * dtSeconds else 0.0
        val current = _tripStats.value

        var evDist = current.evDistanceKm
        var evTime = current.evTimeSeconds
        var hybDist = current.hybridDistanceKm
        var hybTime = current.hybridTimeSeconds
        var engDist = current.engineDistanceKm
        var engTime = current.engineTimeSeconds

        val dtSecLong = dtSeconds.toLong().coerceAtLeast(1)

        when (mode) {
            EhevMode.EV_DRIVE, EhevMode.REGENERATION, EhevMode.STOPPED -> {
                evDist += deltaDistKm
                evTime += dtSecLong
            }
            EhevMode.HYBRID_DRIVE -> {
                hybDist += deltaDistKm
                hybTime += dtSecLong
            }
            EhevMode.ENGINE_DRIVE -> {
                engDist += deltaDistKm
                engTime += dtSecLong
            }
        }

        val totalDist = evDist + hybDist + engDist
        val totalTime = ((now - current.startTime) / 1000).coerceAtLeast(1)
        val maxSpeed = maxOf(current.maxSpeedKmH, speedKmH)

        _tripStats.value = current.copy(
            totalDistanceKm = totalDist,
            evDistanceKm = evDist,
            hybridDistanceKm = hybDist,
            engineDistanceKm = engDist,
            totalTimeSeconds = totalTime,
            evTimeSeconds = evTime,
            hybridTimeSeconds = hybTime,
            engineTimeSeconds = engTime,
            maxSpeedKmH = maxSpeed
        )
    }
}
