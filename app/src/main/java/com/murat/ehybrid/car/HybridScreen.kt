package com.murat.ehybrid.car

import android.content.Intent
import android.os.Build
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.*
import androidx.car.app.navigation.model.NavigationTemplate
import com.murat.ehybrid.model.ObdConnectionStatus
import com.murat.ehybrid.model.RecordedTrip
import com.murat.ehybrid.obd.ObdService
import com.murat.ehybrid.trip.TripManager
import com.murat.ehybrid.trip.TripStorage

class HybridScreen(carContext: CarContext) : Screen(carContext) {

    private val renderer = EhevSurfaceRenderer(carContext)

    init {
        com.murat.ehybrid.license.LicenseManager.init(carContext)
        TripStorage.init(carContext)
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(renderer)

        // Ekran kapandığında sürüşü otomatik kaydet
        lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
            override fun onDestroy(owner: androidx.lifecycle.LifecycleOwner) {
                TripManager.autoSaveTripIfEligible()
            }
        })

        // Android Auto açıldığında OBD bağlantı servisini otomatik başlat
        try {
            val serviceIntent = Intent(carContext, ObdService::class.java).apply {
                action = "CONNECT_OBD"
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                carContext.startForegroundService(serviceIntent)
            } else {
                carContext.startService(serviceIntent)
            }
        } catch (_: Exception) {}
    }

    override fun onGetTemplate(): Template {
        val isExpired = com.murat.ehybrid.license.LicenseManager.isDemoExpired()
        val isPro = com.murat.ehybrid.license.LicenseManager.isPro.value
        val actionStripBuilder = ActionStrip.Builder()

        if (isExpired) {
            actionStripBuilder
                .addAction(
                    Action.Builder()
                        .setTitle("Cihaz Kodu")
                        .setOnClickListener {
                            screenManager.push(LicenseDetailScreen(carContext))
                        }
                        .build()
                )
                .addAction(
                    Action.Builder()
                        .setTitle("Yenile")
                        .setOnClickListener {
                            invalidate()
                        }
                        .build()
                )
        } else {
            actionStripBuilder
                .addAction(
                    Action.Builder()
                        .setTitle("Sürüşü Bitir")
                        .setOnClickListener {
                            val stats = TripManager.finishTripAndGetStats()
                            screenManager.push(TripFinishedSummaryScreen(carContext, stats))
                        }
                        .build()
                )
                .addAction(
                    Action.Builder()
                        .setTitle("Anlık Durum")
                        .setOnClickListener {
                            screenManager.push(HybridSummaryScreen(carContext))
                        }
                        .build()
                )
                .addAction(
                    Action.Builder()
                        .setTitle("Günlük (10)")
                        .setOnClickListener {
                            screenManager.push(HybridHistoryScreen(carContext))
                        }
                        .build()
                )

            if (!isPro) {
                val rem = com.murat.ehybrid.license.LicenseManager.remainingDemoTrips
                actionStripBuilder.addAction(
                    Action.Builder()
                        .setTitle("Demo ($rem)")
                        .setOnClickListener {
                            screenManager.push(LicenseDetailScreen(carContext))
                        }
                        .build()
                )
            }
        }

        return NavigationTemplate.Builder()
            .setActionStrip(actionStripBuilder.build())
            .build()
    }
}

/**
 * Sürüş Bittiğinde Açılan Detaylı Özet Pop-up Ekranı
 */
class TripFinishedSummaryScreen(
    carContext: CarContext,
    private val trip: com.murat.ehybrid.model.TripStats
) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val tel = TripManager.telemetry.value
        val mins = trip.totalTimeSeconds / 60
        val timeStr = if (mins >= 60) "${mins / 60} sa ${mins % 60} dk" else "$mins dakika"

        val paneBuilder = Pane.Builder()

        // 1. Toplam Mesafe, Süre ve Hız
        paneBuilder.addRow(
            Row.Builder()
                .setTitle("📍 Sürüş Mesafesi & Süresi")
                .addText("${String.format("%.1f", trip.totalDistanceKm)} km  •  $timeStr  •  Ort: ${String.format("%.1f", trip.avgSpeedKmH)} km/s  •  Max: ${trip.maxSpeedKmH} km/s")
                .build()
        )

        // 2. Saf Elektrik (EV)
        paneBuilder.addRow(
            Row.Builder()
                .setTitle("⚡ Saf Elektrik (EV Sürüşü)")
                .addText("${String.format("%.1f", trip.evDistanceKm)} km  (%${trip.evPercent})  •  Süre: ${trip.evTimeSeconds / 60} dk")
                .build()
        )

        // 3. Seri Hibrit
        paneBuilder.addRow(
            Row.Builder()
                .setTitle("🔋 Seri Hibrit Sürüş (Jeneratör)")
                .addText("${String.format("%.1f", trip.hybridDistanceKm)} km  (%${trip.hybridPercent})  •  Süre: ${trip.hybridTimeSeconds / 60} dk")
                .build()
        )

        // 4. Direkt Motor
        paneBuilder.addRow(
            Row.Builder()
                .setTitle("⛽ Direkt Motor Sürüşü (Otoyol)")
                .addText("${String.format("%.1f", trip.engineDistanceKm)} km  (%${trip.enginePercent})  •  Süre: ${trip.engineTimeSeconds / 60} dk")
                .build()
        )

        // 5. Verimlilik Değerlendirmesi
        val electricRatio = (trip.evPercent + trip.hybridPercent).coerceIn(0, 100)
        val scoreText = when {
            electricRatio >= 80 -> "🌟 Mükemmel Elektrikli Verimlilik (%$electricRatio)"
            electricRatio >= 60 -> "👍 İyi Hibrit Verimlilik (%$electricRatio)"
            else -> "⛽ Dengeli / Otoyol Odaklı Sürüş (%$electricRatio)"
        }
        paneBuilder.addRow(
            Row.Builder()
                .setTitle("🌿 Sürüş Verimlilik Analizi")
                .addText(scoreText)
                .build()
        )

        // 6. 12V Akü & Kalan Yakıt Durumu
        val vText = String.format("%.2fV", tel.battery12vVoltage)
        val vStatus = if (tel.battery12vVoltage >= 12.4f) "Sağlıklı" else "Kontrol Önerilir"
        val fuelPct = tel.fuelLevelPercent ?: 65
        val fuelL = tel.fuelLevelLiters
        paneBuilder.addRow(
            Row.Builder()
                .setTitle("🔋 Akü: $vText ($vStatus)  •  ⛽ Kalan Yakıt: %$fuelPct (~${String.format("%.0f", fuelL)}L)")
                .addText("Depoda tahmini ${String.format("%.1f", fuelL)} Litre benzin mevcut (40L Depo).")
                .build()
        )

        // Buton: Yeni Sürüş Başlat
        paneBuilder.addAction(
            Action.Builder()
                .setTitle("Yeni Sürüş Başlat")
                .setOnClickListener {
                    TripManager.resetTrip()
                    screenManager.pop()
                }
                .build()
        )

        return PaneTemplate.Builder(paneBuilder.build())
            .setTitle("🏁 Sürüş Tamamlandı (Özet)")
            .setHeaderAction(Action.BACK)
            .build()
    }
}

/**
 * Mevcut Sürüş Özeti Ekranı
 */
class HybridSummaryScreen(carContext: CarContext) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val trip = TripManager.tripStats.value
        val tel = TripManager.telemetry.value
        val mins = trip.totalTimeSeconds / 60
        val timeStr = if (mins >= 60) "${mins / 60} sa ${mins % 60} dk" else "$mins dakika"

        val paneBuilder = Pane.Builder()

        // 1. Canlı OBD Bağlantı Durumu
        val obdIcon = when (tel.obdStatus) {
            ObdConnectionStatus.CONNECTED -> "🟢"
            ObdConnectionStatus.CONNECTING -> "🟡"
            ObdConnectionStatus.SIMULATION -> "🔵"
            ObdConnectionStatus.DISCONNECTED -> "🔴"
        }
        paneBuilder.addRow(
            Row.Builder()
                .setTitle("$obdIcon OBD-2 Bağlantı Durumu")
                .addText(tel.obdMessage)
                .build()
        )

        // 2. Toplam Mesafe & Süre
        paneBuilder.addRow(
            Row.Builder()
                .setTitle("Toplam Mesafe & Süre")
                .addText("${String.format("%.1f", trip.totalDistanceKm)} km  •  $timeStr  •  Ort: ${String.format("%.1f", trip.avgSpeedKmH)} km/s")
                .build()
        )

        // 3. Sürüş Modları Dağılımı
        paneBuilder.addRow(
            Row.Builder()
                .setTitle("⚡ Saf Elektrik (EV Drive)")
                .addText("${String.format("%.1f", trip.evDistanceKm)} km  (%${trip.evPercent})  •  Süre: ${trip.evTimeSeconds / 60} dk")
                .build()
        )

        paneBuilder.addRow(
            Row.Builder()
                .setTitle("🔋 Hibrit Sürüş (Seri e:HEV)")
                .addText("${String.format("%.1f", trip.hybridDistanceKm)} km  (%${trip.hybridPercent})  •  Süre: ${trip.hybridTimeSeconds / 60} dk")
                .build()
        )

        paneBuilder.addRow(
            Row.Builder()
                .setTitle("⛽ Direkt Motor Sürüşü (Otoyol)")
                .addText("${String.format("%.1f", trip.engineDistanceKm)} km  (%${trip.enginePercent})  •  Süre: ${trip.engineTimeSeconds / 60} dk")
                .build()
        )

        // 4. 12V Akü, Kalan Yakıt & Park Tüketim Durumu
        val drainInfo = if (tel.parkDrainSummary.isNotEmpty()) tel.parkDrainSummary else "Park tüketim verisi hesaplanıyor..."
        val fuelPct = tel.fuelLevelPercent ?: 65
        val fuelL = tel.fuelLevelLiters
        paneBuilder.addRow(
            Row.Builder()
                .setTitle("🔋 Akü: ${String.format("%.2f", tel.battery12vVoltage)}V  •  ⛽ Kalan: %$fuelPct (~${String.format("%.0f", fuelL)}L)")
                .addText("Tahmini Depo: ${String.format("%.1f", fuelL)} Litre / 40L  •  $drainInfo")
                .build()
        )

        return PaneTemplate.Builder(paneBuilder.build())
            .setTitle("🏁 Mevcut Sürüş Analizi")
            .setHeaderAction(Action.BACK)
            .build()
    }
}

/**
 * Son 10 Sürüş Günlüğü Ekranı (Android Auto)
 */
class HybridHistoryScreen(carContext: CarContext) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val trips = TripStorage.historyFlow.value
        val listBuilder = ItemList.Builder()

        if (trips.isEmpty()) {
            listBuilder.addItem(
                Row.Builder()
                    .setTitle("Henüz Kayıtlı Sürüş Yok")
                    .addText("Aracı sürdükten sonra sürüşler otomatik olarak buraya kaydedilir.")
                    .build()
            )
        } else {
            trips.forEachIndexed { index, trip ->
                listBuilder.addItem(
                    Row.Builder()
                        .setTitle("${index + 1}. ${trip.dateFormatted}  •  ${String.format("%.1f", trip.totalDistanceKm)} km")
                        .addText("⚡ %${trip.evPercent} EV  |  🔋 %${trip.hybridPercent} Hibrit  |  ⛽ %${trip.enginePercent} Benzin (${trip.durationFormatted})")
                        .setOnClickListener {
                            screenManager.push(TripDetailScreen(carContext, trip))
                        }
                        .build()
                )
            }
        }

        return ListTemplate.Builder()
            .setTitle("📅 Son 10 Sürüş Günlüğü")
            .setHeaderAction(Action.BACK)
            .setSingleList(listBuilder.build())
            .build()
    }
}

/**
 * Tek Bir Geçmiş Sürüşün Detayı
 */
class TripDetailScreen(carContext: CarContext, private val trip: RecordedTrip) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val paneBuilder = Pane.Builder()

        paneBuilder.addRow(
            Row.Builder()
                .setTitle("Tarih & Toplam Yol")
                .addText("${trip.dateFormatted}  •  ${String.format("%.1f", trip.totalDistanceKm)} km (${trip.durationFormatted})")
                .build()
        )

        paneBuilder.addRow(
            Row.Builder()
                .setTitle("⚡ Saf Elektrik (EV Drive)")
                .addText("${String.format("%.1f", trip.evDistanceKm)} km (%${trip.evPercent})")
                .build()
        )

        paneBuilder.addRow(
            Row.Builder()
                .setTitle("🔋 Hibrit Sürüş (Seri e:HEV)")
                .addText("${String.format("%.1f", trip.hybridDistanceKm)} km (%${trip.hybridPercent})")
                .build()
        )

        paneBuilder.addRow(
            Row.Builder()
                .setTitle("⛽ Direkt Motor Sürüşü (Otoyol)")
                .addText("${String.format("%.1f", trip.engineDistanceKm)} km (%${trip.enginePercent})")
                .build()
        )

        return PaneTemplate.Builder(paneBuilder.build())
            .setTitle("Sürüş Detayı")
            .setHeaderAction(Action.BACK)
            .build()
    }
}

/**
 * Lisans Bilgisi Ekranı (Android Auto)
 */
class LicenseDetailScreen(carContext: CarContext) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val devId = com.murat.ehybrid.license.LicenseManager.getDeviceId()
        val isPro = com.murat.ehybrid.license.LicenseManager.isPro.value
        val remaining = com.murat.ehybrid.license.LicenseManager.remainingDemoTrips
        val isExpired = com.murat.ehybrid.license.LicenseManager.isDemoExpired()

        val paneBuilder = Pane.Builder()

        paneBuilder.addRow(
            Row.Builder()
                .setTitle("Cihaz Kodunuz")
                .addText(devId)
                .build()
        )

        val statusText = when {
            isPro -> "🌟 LİSANSLI TAM SÜRÜM (PRO)"
            isExpired -> "🔒 Deneme süresi doldu"
            else -> "⏳ Demo Sürüm: $remaining / 3 sürüş hakkı kaldı"
        }
        paneBuilder.addRow(
            Row.Builder()
                .setTitle("Lisans Durumu")
                .addText(statusText)
                .build()
        )

        paneBuilder.addRow(
            Row.Builder()
                .setTitle("Aktivasyon Adımları")
                .addText("1. Telefonunuzdaki uygulamayı açın.\n2. Cihaz kodunu WhatsApp ile iletip şifrenizi alın.\n3. Şifreyi telefondan girdiğinizde sistem hemen açılır.")
                .build()
        )

        return PaneTemplate.Builder(paneBuilder.build())
            .setTitle("🔐 Lisans ve Aktivasyon")
            .setHeaderAction(Action.BACK)
            .build()
    }
}
