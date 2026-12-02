package com.murat.ehybrid.trip

import com.murat.ehybrid.model.EhevMode
import com.murat.ehybrid.model.EhevTelemetry
import com.murat.ehybrid.model.ObdConnectionStatus
import com.murat.ehybrid.model.TripStats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.roundToInt

object TripManager {

    private const val IDLE_NEW_TRIP_GAP_MS = 5L * 60L * 1000L // 5 dk+ kesinti/park sonrası otomatik yeni sürüş

    private val _telemetry = MutableStateFlow(EhevTelemetry())
    val telemetry: StateFlow<EhevTelemetry> = _telemetry.asStateFlow()

    private val _tripStats = MutableStateFlow(TripStats())
    val tripStats: StateFlow<TripStats> = _tripStats.asStateFlow()

    private var lastUpdateTime = System.currentTimeMillis()
    private var lastActiveTelemetryTime = 0L
    private var isTripStarted = false
    private var hasTripMoved = false
    private var hasSavedCurrentTrip = false

    // Kesin ondalıklı süre biriktiricileri (aktif sürüş süresi)
    private var totalActiveTimeSec = 0.0
    private var evTimeAccumSec = 0.0
    private var hybridTimeAccumSec = 0.0
    private var engineTimeAccumSec = 0.0

    // Dinamik batarya tamponu
    private var dynamicSoc: Float = 62.0f

    // Yakıt seviyesi hassas takibi (012F şamandıra adımları arası canlı tüketim enterpolasyonu)
    private var lastSensorFuelExactPct: Float? = null
    private var consumedLitersSinceFuelTick: Float = 0f

    private fun clearAccumulators(now: Long) {
        lastUpdateTime = now
        totalActiveTimeSec = 0.0
        evTimeAccumSec = 0.0
        hybridTimeAccumSec = 0.0
        engineTimeAccumSec = 0.0
        hasTripMoved = false
        hasSavedCurrentTrip = false
        _tripStats.value = TripStats(startTime = now)
        isTripStarted = true
    }

    fun onObdConnected() {
        val now = System.currentTimeMillis()
        val current = _tripStats.value
        val idleTooLong = lastActiveTelemetryTime > 0L && (now - lastActiveTelemetryTime) > IDLE_NEW_TRIP_GAP_MS

        if (idleTooLong || current.totalDistanceKm < 0.05) {
            if (current.totalDistanceKm >= 0.1 && !hasSavedCurrentTrip) {
                TripStorage.recordTrip(current)
                com.murat.ehybrid.license.LicenseManager.consumeDemoTrip()
            }
            clearAccumulators(now)
            lastActiveTelemetryTime = now
        }
    }

    fun resetTrip() {
        val current = _tripStats.value
        if (!hasSavedCurrentTrip && (current.totalDistanceKm >= 0.1 || current.totalTimeSeconds >= 60)) {
            TripStorage.recordTrip(current)
            com.murat.ehybrid.license.LicenseManager.consumeDemoTrip()
        }
        val now = System.currentTimeMillis()
        clearAccumulators(now)
        lastActiveTelemetryTime = now
    }

    fun finishTripAndGetStats(): TripStats {
        val current = _tripStats.value
        if (!hasSavedCurrentTrip && (current.totalDistanceKm >= 0.1 || current.totalTimeSeconds >= 60)) {
            TripStorage.recordTrip(current)
            com.murat.ehybrid.license.LicenseManager.consumeDemoTrip()
            hasSavedCurrentTrip = true
        }
        return current
    }

    fun autoSaveTripIfEligible() {
        val current = _tripStats.value
        if (!hasSavedCurrentTrip && (current.totalDistanceKm >= 0.1 || (current.totalTimeSeconds >= 120 && current.totalDistanceKm >= 0.05))) {
            TripStorage.recordTrip(current)
            com.murat.ehybrid.license.LicenseManager.consumeDemoTrip()
        }
        clearAccumulators(System.currentTimeMillis())
        lastActiveTelemetryTime = 0L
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
        fuelLevelExactPercent: Float? = null,
        obdStatus: ObdConnectionStatus? = null,
        obdMessage: String? = null,
        obdDebugInfo: String? = null
    ) {
        val now = System.currentTimeMillis()
        val rawGapMs = now - lastUpdateTime
        val dtSeconds = (rawGapMs / 1000.0).coerceIn(0.05, 3.0)
        lastUpdateTime = now

        val effectiveStatus = obdStatus ?: _telemetry.value.obdStatus
        val effectiveMsg = obdMessage ?: _telemetry.value.obdMessage
        val effectiveDebug = obdDebugInfo ?: _telemetry.value.obdDebugInfo

        if (!isConnected) {
            _telemetry.value = _telemetry.value.copy(
                speedKmH = 0,
                engineRpm = 0,
                mode = EhevMode.STOPPED,
                isEngineClutchedToWheels = false,
                isRegenerating = false,
                isConnected = false,
                obdStatus = effectiveStatus,
                obdMessage = effectiveMsg,
                obdDebugInfo = effectiveDebug
            )
            return
        }

        if (!isTripStarted || (lastActiveTelemetryTime > 0L && (now - lastActiveTelemetryTime) > IDLE_NEW_TRIP_GAP_MS)) {
            val prev = _tripStats.value
            if (!hasSavedCurrentTrip && prev.totalDistanceKm >= 0.1) {
                TripStorage.recordTrip(prev)
                com.murat.ehybrid.license.LicenseManager.consumeDemoTrip()
            }
            clearAccumulators(now)
        }
        lastActiveTelemetryTime = now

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

        val incomingExactFuel = fuelLevelExactPercent ?: fuelLevelPercent?.toFloat()
        if (incomingExactFuel != null) {
            val prevSensor = lastSensorFuelExactPct
            if (prevSensor == null || abs(incomingExactFuel - prevSensor) >= 0.35f) {
                lastSensorFuelExactPct = incomingExactFuel
                consumedLitersSinceFuelTick = 0f
            }
        }
        if (engineRpm > 400 && lastSensorFuelExactPct != null) {
            val litersPerSec = ((0.65 + (engineRpm / 1000.0) * 1.45) / 3600.0).toFloat()
            consumedLitersSinceFuelTick = (consumedLitersSinceFuelTick + litersPerSec * dtSeconds.toFloat())
                .coerceAtMost(1.8f)
        }

        val computedExactFuelPct: Float? = lastSensorFuelExactPct?.let { sensorPct ->
            val sensorLiters = (sensorPct * 40.0f) / 100.0f
            val adjLiters = (sensorLiters - consumedLitersSinceFuelTick).coerceIn(0f, 40.0f)
            (adjLiters / 40.0f) * 100.0f
        }
        val finalFuelExact = computedExactFuelPct ?: _telemetry.value.fuelLevelExactPercent
        val finalFuelInt = finalFuelExact?.roundToInt() ?: fuelLevelPercent ?: _telemetry.value.fuelLevelPercent ?: 65

        _telemetry.value = EhevTelemetry(
            speedKmH = speedKmH,
            engineRpm = engineRpm,
            coolantTempC = coolantTempC,
            mode = mode,
            isEngineClutchedToWheels = (mode == EhevMode.ENGINE_DRIVE),
            isRegenerating = (mode == EhevMode.REGENERATION),
            batterySocPercent = finalSoc,
            battery12vVoltage = battery12vVoltage,
            fuelLevelPercent = finalFuelInt,
            fuelLevelExactPercent = finalFuelExact,
            parkDrainSummary = TripStorage.parkDrainSummaryFlow.value,
            isConnected = true,
            obdStatus = effectiveStatus,
            obdMessage = effectiveMsg,
            obdDebugInfo = effectiveDebug
        )

        if (!hasTripMoved && (speedKmH > 0 || engineRpm > 300)) {
            hasTripMoved = true
            _tripStats.value = _tripStats.value.copy(startTime = now)
        }

        if (!hasTripMoved) {
            return
        }

        val deltaDistKm = if (speedKmH > 0) (speedKmH / 3600.0) * dtSeconds else 0.0
        val current = _tripStats.value

        var evDist = current.evDistanceKm
        var hybDist = current.hybridDistanceKm
        var engDist = current.engineDistanceKm

        totalActiveTimeSec += dtSeconds

        when (mode) {
            EhevMode.EV_DRIVE, EhevMode.REGENERATION, EhevMode.STOPPED -> {
                evDist += deltaDistKm
                evTimeAccumSec += dtSeconds
            }
            EhevMode.HYBRID_DRIVE -> {
                hybDist += deltaDistKm
                hybridTimeAccumSec += dtSeconds
            }
            EhevMode.ENGINE_DRIVE -> {
                engDist += deltaDistKm
                engineTimeAccumSec += dtSeconds
            }
        }

        val totalDist = evDist + hybDist + engDist
        val maxSpeed = maxOf(current.maxSpeedKmH, speedKmH)

        _tripStats.value = current.copy(
            totalDistanceKm = totalDist,
            evDistanceKm = evDist,
            hybridDistanceKm = hybDist,
            engineDistanceKm = engDist,
            totalTimeSeconds = totalActiveTimeSec.toLong().coerceAtLeast(1),
            evTimeSeconds = evTimeAccumSec.toLong(),
            hybridTimeSeconds = hybridTimeAccumSec.toLong(),
            engineTimeSeconds = engineTimeAccumSec.toLong(),
            maxSpeedKmH = maxSpeed
        )
    }
}
