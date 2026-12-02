package com.murat.ehybrid.trip

import com.murat.ehybrid.model.EhevMode
import com.murat.ehybrid.model.EhevTelemetry
import com.murat.ehybrid.model.ObdConnectionStatus
import com.murat.ehybrid.model.TripStats
import com.murat.ehybrid.util.VoiceNotifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.roundToInt

object TripManager {

    private const val IDLE_NEW_TRIP_GAP_MS = 5L * 60L * 1000L

    private val _telemetry = MutableStateFlow(EhevTelemetry())
    val telemetry: StateFlow<EhevTelemetry> = _telemetry.asStateFlow()

    private val _tripStats = MutableStateFlow(TripStats())
    val tripStats: StateFlow<TripStats> = _tripStats.asStateFlow()

    private var lastUpdateTime = System.currentTimeMillis()
    private var lastActiveTelemetryTime = 0L
    private var isTripStarted = false
    private var hasTripMoved = false
    private var hasSavedCurrentTrip = false
    private var hasRemindedDoorLockThisTrip = false
    private var lastHardAccelTime = 0L

    private var totalActiveTimeSec = 0.0
    private var evTimeAccumSec = 0.0
    private var hybridTimeAccumSec = 0.0
    private var engineTimeAccumSec = 0.0
    private var actualFuelAccumLiters = 0.0

    private var dynamicSoc: Float = 62.0f
    private var lastSensorFuelExactPct: Float? = null
    private var consumedLitersSinceFuelTick: Float = 0f

    private fun clearAccumulators(now: Long) {
        lastUpdateTime = now
        totalActiveTimeSec = 0.0
        evTimeAccumSec = 0.0
        hybridTimeAccumSec = 0.0
        engineTimeAccumSec = 0.0
        actualFuelAccumLiters = 0.0
        hasTripMoved = false
        hasSavedCurrentTrip = false
        hasRemindedDoorLockThisTrip = false
        lastHardAccelTime = 0L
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
                VoiceNotifier.notifyTripFinished(current.totalDistanceKm, current.evPercent, current.ecoScore)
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
            VoiceNotifier.notifyTripFinished(current.totalDistanceKm, current.evPercent, current.ecoScore)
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
            VoiceNotifier.notifyTripFinished(current.totalDistanceKm, current.evPercent, current.ecoScore)
            com.murat.ehybrid.license.LicenseManager.consumeDemoTrip()
            hasSavedCurrentTrip = true
        }
        return current
    }

    fun autoSaveTripIfEligible() {
        val current = _tripStats.value
        if (!hasSavedCurrentTrip && (current.totalDistanceKm >= 0.1 || (current.totalTimeSeconds >= 120 && current.totalDistanceKm >= 0.05))) {
            TripStorage.recordTrip(current)
            VoiceNotifier.notifyTripFinished(current.totalDistanceKm, current.evPercent, current.ecoScore)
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
        if (status == ObdConnectionStatus.CONNECTED) {
            VoiceNotifier.notifyObdConnected()
        }
    }

    fun updateTelemetry(
        speedKmH: Int,
        engineRpm: Int,
        coolantTempC: Int,
        isConnected: Boolean,
        batterySocPercent: Int? = null,
        battery12vVoltage: Float = 12.6f,
        fuelLevelPercent: Int? = null,
        fuelLevelExactPercent: Float? = null,
        engineLoadPercent: Int = 0,
        mapKpa: Int? = null,
        throttlePercent: Int = 0,
        stftPercent: Float? = null,
        ltftPercent: Float? = null,
        ambientTempC: Int? = null,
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
                instantLitersPer100Km = 0f,
                instantLitersPerHour = 0f,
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
                VoiceNotifier.notifyTripFinished(prev.totalDistanceKm, prev.evPercent, prev.ecoScore)
                com.murat.ehybrid.license.LicenseManager.consumeDemoTrip()
            }
            clearAccumulators(now)
        }
        lastActiveTelemetryTime = now

        TripStorage.process12vVoltage(battery12vVoltage)

        val mode = when {
            speedKmH == 0 -> EhevMode.STOPPED
            engineRpm < 300 -> {
                if (speedKmH < _telemetry.value.speedKmH) EhevMode.REGENERATION else EhevMode.EV_DRIVE
            }
            speedKmH >= 75 && engineRpm in 1200..3200 -> EhevMode.ENGINE_DRIVE
            else -> EhevMode.HYBRID_DRIVE
        }

        val litersPerHour: Double = if (engineRpm > 300) {
            val effectiveMap = (mapKpa ?: (28 + (engineLoadPercent * 0.72).toInt())).coerceIn(20, 105)
            val mafGps = (engineRpm / 120.0) * 1.498 * (effectiveMap / 101.325) * 0.80 * 1.184
            ((mafGps / 14.7) * 3600.0 / 745.0).coerceIn(0.55, 14.0)
        } else {
            0.0
        }
        val instantL100: Float = if (litersPerHour > 0.0 && speedKmH >= 5) {
            ((litersPerHour / speedKmH.toDouble()) * 100.0).coerceIn(0.0, 25.0).toFloat()
        } else {
            0f
        }
        val deltaFuelLiters = (litersPerHour / 3600.0) * dtSeconds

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
        if (deltaFuelLiters > 0.0 && lastSensorFuelExactPct != null) {
            consumedLitersSinceFuelTick = (consumedLitersSinceFuelTick + deltaFuelLiters.toFloat())
                .coerceAtMost(1.8f)
        }

        val computedExactFuelPct: Float? = lastSensorFuelExactPct?.let { sensorPct ->
            val sensorLiters = (sensorPct * 40.0f) / 100.0f
            val adjLiters = (sensorLiters - consumedLitersSinceFuelTick).coerceIn(0f, 40.0f)
            (adjLiters / 40.0f) * 100.0f
        }
        val finalFuelExact = computedExactFuelPct ?: _telemetry.value.fuelLevelExactPercent
        val finalFuelInt = finalFuelExact?.roundToInt() ?: fuelLevelPercent ?: _telemetry.value.fuelLevelPercent ?: 65

        val effectiveStft = stftPercent ?: _telemetry.value.stftPercent
        val effectiveLtft = ltftPercent ?: _telemetry.value.ltftPercent
        val effectiveAmbient = ambientTempC ?: _telemetry.value.ambientTempC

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
            instantLitersPer100Km = instantL100,
            instantLitersPerHour = litersPerHour.toFloat(),
            engineLoadPercent = engineLoadPercent,
            throttlePercent = throttlePercent,
            stftPercent = effectiveStft,
            ltftPercent = effectiveLtft,
            ambientTempC = effectiveAmbient,
            parkDrainSummary = TripStorage.parkDrainSummaryFlow.value,
            isConnected = true,
            obdStatus = effectiveStatus,
            obdMessage = effectiveMsg,
            obdDebugInfo = effectiveDebug
        )

        if (effectiveStatus == ObdConnectionStatus.CONNECTED) {
            VoiceNotifier.notifyObdConnected()
        }
        if (!hasRemindedDoorLockThisTrip && speedKmH >= 15) {
            hasRemindedDoorLockThisTrip = true
            VoiceNotifier.notifyDoorLockReminder()
        }
        if (effectiveAmbient != null && effectiveAmbient <= 3) {
            VoiceNotifier.notifyIceWarning(effectiveAmbient)
        }
        if (effectiveLtft != null && abs(effectiveLtft) > 12.0f) {
            VoiceNotifier.notifyAbnormalFuelTrim(effectiveLtft)
        }
        if (finalFuelInt <= 15) {
            VoiceNotifier.notifyLowFuel(finalFuelInt)
        }
        if (coolantTempC >= 100) {
            VoiceNotifier.notifyHighCoolant(coolantTempC)
        }

        if (!hasTripMoved && (speedKmH > 0 || engineRpm > 300)) {
            hasTripMoved = true
            _tripStats.value = _tripStats.value.copy(startTime = now)
        }
        if (!hasTripMoved) return

        val deltaDistKm = if (speedKmH > 0) (speedKmH / 3600.0) * dtSeconds else 0.0
        val current = _tripStats.value

        var evDist = current.evDistanceKm
        var hybDist = current.hybridDistanceKm
        var engDist = current.engineDistanceKm
        var newRegenKwh = current.regenKwh
        var hardAccels = current.hardAccelEvents

        if (throttlePercent >= 65 && speedKmH > 5 && (now - lastHardAccelTime) > 10_000L) {
            hardAccels++
            lastHardAccelTime = now
        }

        totalActiveTimeSec += dtSeconds
        actualFuelAccumLiters += deltaFuelLiters

        when (mode) {
            EhevMode.EV_DRIVE, EhevMode.STOPPED -> {
                evDist += deltaDistKm
                evTimeAccumSec += dtSeconds
            }
            EhevMode.REGENERATION -> {
                evDist += deltaDistKm
                evTimeAccumSec += dtSeconds
                if (speedKmH > 5) {
                    val powerKw = (speedKmH * 0.22).coerceIn(3.0, 22.0)
                    val deltaKwh = (powerKw * dtSeconds) / 3600.0
                    newRegenKwh += deltaKwh
                }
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
            maxSpeedKmH = maxSpeed,
            regenKwh = newRegenKwh,
            actualFuelLiters = actualFuelAccumLiters,
            hardAccelEvents = hardAccels
        )
    }
}
