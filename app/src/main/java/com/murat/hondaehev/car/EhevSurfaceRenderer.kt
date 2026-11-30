package com.murat.hondaehev.car

import android.view.Surface
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import com.murat.hondaehev.trip.TripManager
import kotlinx.coroutines.*

class EhevSurfaceRenderer(private val carContext: CarContext) : SurfaceCallback {

    private var currentSurface: Surface? = null
    private var surfaceWidth = 1280
    private var surfaceHeight = 720
    private var isRendering = false
    private var renderJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var wavePhase = 0f

    override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
        currentSurface = surfaceContainer.surface
        surfaceWidth = surfaceContainer.width.coerceAtLeast(800)
        surfaceHeight = surfaceContainer.height.coerceAtLeast(480)
        startRendering()
    }

    override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
        stopRendering()
        currentSurface = null
    }

    private fun startRendering() {
        if (isRendering) return
        isRendering = true
        renderJob?.cancel()
        renderJob = scope.launch {
            while (isActive && isRendering) {
                val surface = currentSurface ?: break
                if (!surface.isValid) {
                    delay(30)
                    continue
                }

                try {
                    val canvas = surface.lockCanvas(null)
                    if (canvas != null) {
                        wavePhase = (wavePhase + 0.05f) % 1f
                        EnergyMonitorDrawer.draw(
                            carContext,
                            canvas,
                            surfaceWidth.toFloat(),
                            surfaceHeight.toFloat(),
                            TripManager.telemetry.value,
                            TripManager.tripStats.value,
                            wavePhase
                        )
                        surface.unlockCanvasAndPost(canvas)
                    }
                } catch (_: Exception) {}

                delay(33) // ~30 FPS
            }
        }
    }

    private fun stopRendering() {
        isRendering = false
        renderJob?.cancel()
        renderJob = null
    }
}
