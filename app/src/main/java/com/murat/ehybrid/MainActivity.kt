package com.murat.ehybrid

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.murat.ehybrid.car.EnergyMonitorDrawer
import com.murat.ehybrid.license.LicenseManager
import com.murat.ehybrid.model.EhevTelemetry
import com.murat.ehybrid.model.ObdConnectionStatus
import com.murat.ehybrid.model.RecordedTrip
import com.murat.ehybrid.model.TripStats
import com.murat.ehybrid.obd.ObdService
import com.murat.ehybrid.trip.TripManager
import com.murat.ehybrid.trip.TripStorage
import com.murat.ehybrid.util.VoiceNotifier

class MainActivity : ComponentActivity() {

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        checkAndRequestPermissions()

        LicenseManager.init(this)
        TripStorage.init(this)
        VoiceNotifier.init(this)

        val serviceIntent = Intent(this, ObdService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF0F141C)
                ) {
                    HybridDashboardScreen(
                        onConnectObd = {
                            val intent = Intent(this, ObdService::class.java).apply {
                                action = "FORCE_RECONNECT_OBD"
                            }
                            startService(intent)
                        },
                        onToggleSimulation = {
                            val intent = Intent(this, ObdService::class.java).apply {
                                action = "START_SIMULATION"
                            }
                            startService(intent)
                        },
                        onResetTrip = {
                            TripManager.resetTrip()
                        }
                    )
                }
            }
        }
    }

    private fun checkAndRequestPermissions() {
        val permissions = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions.add(Manifest.permission.BLUETOOTH_CONNECT)
            permissions.add(Manifest.permission.BLUETOOTH_SCAN)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        val needed = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }
}

@Composable
fun HybridDashboardScreen(
    onConnectObd: () -> Unit,
    onToggleSimulation: () -> Unit,
    onResetTrip: () -> Unit
) {
    val telemetry by TripManager.telemetry.collectAsState()
    val trip by TripManager.tripStats.collectAsState()
    val history by TripStorage.historyFlow.collectAsState()
    val isPro by LicenseManager.isPro.collectAsState()
    val demoTripsUsed by LicenseManager.demoTripsUsed.collectAsState()
    val deviceId = remember { LicenseManager.getDeviceId() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Üst Başlık
        Text(
            text = "e-HYBRID",
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        Text(
            text = "Akıllı Hibrit SUV Enerji Monitörü  •  v${BuildConfig.VERSION_NAME}",
            fontSize = 13.sp,
            color = Color(0xFF00E5FF)
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Canlı OBD Bağlantı Durumu Kartı
        val (obdColor, obdText) = when (telemetry.obdStatus) {
            ObdConnectionStatus.CONNECTED -> Color(0xFF00E676) to "🟢 ${telemetry.obdMessage}"
            ObdConnectionStatus.CONNECTING -> Color(0xFFFFD600) to "🟡 ${telemetry.obdMessage}"
            ObdConnectionStatus.SIMULATION -> Color(0xFF00E5FF) to "🔵 ${telemetry.obdMessage}"
            ObdConnectionStatus.DISCONNECTED -> Color(0xFFFF5252) to "🔴 ${telemetry.obdMessage}"
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF14202C))
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = obdText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = obdColor
                )
                if (telemetry.obdDebugInfo.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = telemetry.obdDebugInfo,
                        fontSize = 10.sp,
                        color = Color(0xFF8E9EB5),
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // LİSANS VE DEMO DURUM KARTI
        LicenseStatusCard(
            isPro = isPro,
            tripsUsed = demoTripsUsed,
            deviceId = deviceId,
            onActivate = { code ->
                LicenseManager.verifyAndActivate(code)
            }
        )

        Spacer(modifier = Modifier.height(12.dp))

        // CANLI 3D ENERGY MONITOR
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF102635))
        ) {
            EnergyMonitorView(
                telemetry = telemetry,
                tripStats = trip,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Canlı Göstergeler (Hız & RPM & Hararet)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Card(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF182232))
            ) {
                Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("HIZ", fontSize = 11.sp, color = Color(0xFF8E9EB5))
                    Text("${telemetry.speedKmH}", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("km/s", fontSize = 10.sp, color = Color.Gray)
                }
            }

            Card(
                modifier = Modifier.weight(1.1f),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF182232))
            ) {
                Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("MOTOR", fontSize = 11.sp, color = Color(0xFF8E9EB5))
                    val rpmColor = if (telemetry.engineRpm > 300) Color(0xFFFF9100) else Color.Gray
                    Text("${telemetry.engineRpm}", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = rpmColor, maxLines = 1)
                    Text("RPM", fontSize = 10.sp, color = Color.Gray)
                }
            }

            Card(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF182232))
            ) {
                Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("HARARET", fontSize = 11.sp, color = Color(0xFF8E9EB5))
                    Text("${telemetry.coolantTempC}", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("°C", fontSize = 10.sp, color = Color.Gray)
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 12V Akü & Yakıt Deposu Kartları (Yan Yana)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 12V Akü Kartı
            Card(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF182232))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("12V AKÜ", fontSize = 11.sp, color = Color(0xFF8E9EB5))
                        val vStatus = if (telemetry.battery12vVoltage >= 13.5f) "Şarj ⚡" else "Normal"
                        Text(vStatus, fontSize = 10.sp, color = if (telemetry.battery12vVoltage >= 13.5f) Color(0xFF00E5FF) else Color(0xFF00E676))
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${String.format("%.2f", telemetry.battery12vVoltage)}V",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (telemetry.parkDrainSummary.isNotEmpty()) telemetry.parkDrainSummary else "Sağlıklı",
                        fontSize = 10.sp,
                        color = Color(0xFF00E676),
                        maxLines = 1
                    )
                }
            }

            // Yakıt Deposu Kartı (40 Litre Depo)
            val fuelPct = telemetry.fuelLevelPercent ?: 65
            val fuelL = telemetry.fuelLevelLiters
            val fuelColor = when {
                fuelPct <= 15 -> Color(0xFFFF5252)
                fuelPct <= 30 -> Color(0xFFFFD600)
                else -> Color(0xFF00E676)
            }
            Card(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF182232))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("YAKIT DEPOSU", fontSize = 11.sp, color = Color(0xFF8E9EB5))
                        Text("%$fuelPct", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = fuelColor)
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "~${String.format("%.1f", fuelL)} L",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { (fuelPct / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                        color = fuelColor,
                        trackColor = Color(0xFF243242)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 🏆 Anlık Tüketim, Eko-Sürüş Puanı, Yakıt Kalitesi (LTFT) & Dış Hava / Buzlanma Kartı
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (telemetry.isIceWarning) Color(0xFF10283E) else Color(0xFF182232)
            )
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("🏆 EKO PUAN & ANLIK TÜKETİM", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00E676))
                    val ambText = when {
                        telemetry.ambientTempC == null -> "Dış Hava: --"
                        telemetry.isIceWarning -> "❄️ ${telemetry.ambientTempC}°C BUZLANMA!"
                        else -> "🌡️ Dış: ${telemetry.ambientTempC}°C"
                    }
                    Text(
                        text = ambText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (telemetry.isIceWarning) Color(0xFF40C4FF) else Color(0xFF8E9EB5)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Anlık Tüketim", fontSize = 10.sp, color = Color(0xFF8E9EB5))
                        val instTxt = if (telemetry.instantLitersPer100Km > 0.05f) {
                            "${String.format("%.1f", telemetry.instantLitersPer100Km)} L/100"
                        } else "0.0 L (EV)"
                        Text(
                            text = instTxt,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (telemetry.instantLitersPer100Km <= 0.05f) Color(0xFF00E676) else Color.White
                        )
                        val avgTxt = if (trip.avgLitersPer100Km > 0.1) "Ort: ${String.format("%.1f", trip.avgLitersPer100Km)} L/100" else "Yük: %${telemetry.engineLoadPercent}"
                        Text(text = avgTxt, fontSize = 9.sp, color = Color(0xFF00E5FF))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Eko Puan", fontSize = 10.sp, color = Color(0xFF8E9EB5))
                        val ecoCol = when {
                            trip.ecoScore >= 80 -> Color(0xFF00E676)
                            trip.ecoScore >= 60 -> Color(0xFFFFD600)
                            else -> Color(0xFFFF5252)
                        }
                        Text(
                            text = "${trip.ecoScore} / 100",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = ecoCol
                        )
                        Text(text = "Gaz: %${telemetry.throttlePercent}", fontSize = 9.sp, color = Color.Gray)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Yakıt Kalitesi", fontSize = 10.sp, color = Color(0xFF8E9EB5))
                        Text(
                            text = telemetry.fuelHealthLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (telemetry.isFuelHealthAbnormal) Color(0xFFFF5252) else Color(0xFF00E676)
                        )
                        Text(text = "🔒 15 km/s Kilit İkazı", fontSize = 9.sp, color = Color(0xFF8E9EB5))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        var voiceEnabled by remember { mutableStateOf(VoiceNotifier.isEnabled) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    voiceEnabled = !voiceEnabled
                    VoiceNotifier.isEnabled = voiceEnabled
                    if (voiceEnabled) VoiceNotifier.speak("Sesli sürüş asistanı aktif.")
                },
                modifier = Modifier.weight(1.4f).height(40.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (voiceEnabled) Color(0xFF1E354A) else Color(0xFF182232)
                )
            ) {
                Text(
                    text = if (voiceEnabled) "🗣️ Sesli Asistan: Açık" else "🔇 Sesli: Kapalı",
                    fontSize = 11.sp,
                    color = if (voiceEnabled) Color(0xFF00E5FF) else Color.Gray
                )
            }
            Button(
                onClick = {
                    VoiceNotifier.isEnabled = true
                    voiceEnabled = true
                    VoiceNotifier.notifyDoorLockReminder()
                },
                modifier = Modifier.weight(1f).height(40.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF18362B))
            ) {
                Text(
                    text = "🔊 Kilit Ses Testi",
                    fontSize = 11.sp,
                    color = Color(0xFF00E676)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Mevcut Sürüş Analizi ve Yüzdeler
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF182232))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "MEVCUT SÜRÜŞ ANALİZİ",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(6.dp))

                val mins = trip.totalTimeSeconds / 60
                val timeStr = if (mins >= 60) "${mins / 60} sa ${mins % 60} dk" else "$mins dk"
                Text(
                    text = "Mesafe: ${String.format("%.1f", trip.totalDistanceKm)} km  |  Süre: $timeStr",
                    fontSize = 12.sp,
                    color = Color(0xFF8E9EB5)
                )

                Spacer(modifier = Modifier.height(14.dp))

                DistributionBar(title = "⚡ Saf Elektrik (EV Drive)", distKm = trip.evDistanceKm, percent = trip.evPercent, color = Color(0xFF00E676))
                Spacer(modifier = Modifier.height(8.dp))
                DistributionBar(title = "🔋 Hibrit Sürüş (Seri Hibrit)", distKm = trip.hybridDistanceKm, percent = trip.hybridPercent, color = Color(0xFFFF9100))
                Spacer(modifier = Modifier.height(8.dp))
                DistributionBar(title = "⛽ Direkt Motor Sürüşü (Otoyol)", distKm = trip.engineDistanceKm, percent = trip.enginePercent, color = Color(0xFFFF5252))
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 🔥 SON 10 SÜRÜŞ GÜNLÜĞÜ (HISTORY) 🔥
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF182232))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "📅 SON 10 SÜRÜŞ GÜNLÜĞÜ",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    if (history.isNotEmpty()) {
                        TextButton(onClick = { TripStorage.clearHistory() }) {
                            Text("Temizle", fontSize = 11.sp, color = Color.Gray)
                        }
                    }
                }

                if (history.isEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Henüz tamamlanmış sürüş kaydı bulunmuyor. Sürüş tamamlandığında veya sıfırlandığında buraya otomatik eklenir.",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                } else {
                    Spacer(modifier = Modifier.height(8.dp))
                    history.forEachIndexed { idx, item ->
                        TripHistoryItem(index = idx + 1, trip = item)
                        if (idx < history.size - 1) {
                            Divider(modifier = Modifier.padding(vertical = 10.dp), color = Color(0xFF263548))
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Kontrol Butonları
        Button(
            onClick = onConnectObd,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF))
        ) {
            Text("Vgate OBD-2 Cihazına Bağlan", color = Color.Black, fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedButton(
            onClick = onToggleSimulation,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("Test / Simülasyon Modu (Evde Deneme)", color = Color.White)
        }

        Spacer(modifier = Modifier.height(6.dp))

        TextButton(onClick = onResetTrip) {
            Text("Sürüşü Bitir & Yeni Sürüş Başlat", color = Color(0xFF00E5FF))
        }
    }
}

@Composable
fun LicenseStatusCard(
    isPro: Boolean,
    tripsUsed: Int,
    deviceId: String,
    onActivate: (String) -> Boolean
) {
    val context = LocalContext.current
    var keyInput by remember { mutableStateOf("") }
    val remaining = (LicenseManager.MAX_DEMO_TRIPS - tripsUsed).coerceAtLeast(0)
    val isExpired = !isPro && tripsUsed >= LicenseManager.MAX_DEMO_TRIPS

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isPro) Color(0xFF0F2B1D) else if (isExpired) Color(0xFF2D1414) else Color(0xFF241C12)
        ),
        border = androidx.compose.foundation.BorderStroke(
            1.5.dp,
            if (isPro) Color(0xFF00E676) else if (isExpired) Color(0xFFFF5252) else Color(0xFFFF9100)
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Başlık & Rozet
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isPro) "🌟 LİSANSLI TAM SÜRÜM (PRO)" else if (isExpired) "🔒 DENEME SÜRESİ DOLDU" else "⏳ DENEME SÜRÜMÜ (DEMO)",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isPro) Color(0xFF00E676) else if (isExpired) Color(0xFFFF5252) else Color(0xFFFF9100)
                )

                if (!isPro) {
                    Surface(
                        color = if (isExpired) Color(0xFF4A1818) else Color(0xFF3D2B12),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "$remaining / 3 Sürüş Kaldı",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isExpired) Color(0xFFFF8A80) else Color(0xFFFFD180)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (isPro) {
                Text(
                    text = "Android Auto ve tüm hibrit analiz özellikleri sınırsız aktiftir. Cihaz Kodu: $deviceId",
                    fontSize = 12.sp,
                    color = Color(0xFFA5D6A7)
                )
            } else {
                Text(
                    text = if (isExpired)
                        "3 deneme sürüşü veya 20 dk sürüş limitiniz dolmuştur. Kullanmaya devam etmek için lisans alınız."
                    else
                        "Her sürüş için 20 dk sınır ve toplam 3 test sürüşü hakkınız bulunmaktadır.",
                    fontSize = 12.sp,
                    color = Color(0xFFE0E0E0),
                    lineHeight = 16.sp
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Cihaz Kodu Kutusu
                Surface(
                    color = Color(0xFF0B141E),
                    shape = RoundedCornerShape(8.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF223548)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("CİHAZ KODUNUZ:", fontSize = 10.sp, color = Color(0xFF8E9EB5))
                            Text(
                                text = deviceId,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFF00E5FF)
                            )
                        }
                        TextButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = ClipData.newPlainText("Cihaz Kodu", deviceId)
                                clipboard.setPrimaryClip(clip)
                                Toast.makeText(context, "Cihaz kodu kopyalandı!", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Text("Kopyala", fontSize = 12.sp, color = Color(0xFF00E5FF))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // WhatsApp Butonu
                Button(
                    onClick = {
                        val msg = "Merhaba, e-Hybrid Monitör uygulaması için lisans almak istiyorum. Cihaz Kodum: $deviceId"
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            data = Uri.parse("https://api.whatsapp.com/send?text=" + Uri.encode(msg))
                        }
                        try {
                            context.startActivity(intent)
                        } catch (_: Exception) {
                            Toast.makeText(context, "WhatsApp açılamadı. Cihaz kodunuzu kopyalayabilirsiniz.", Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(40.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF25D366))
                ) {
                    Text("📲 WhatsApp ile Lisans İste", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Lisans Anahtarı Girme Satırı
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { if (it.length <= 10) keyInput = it },
                        modifier = Modifier.weight(1f).height(50.dp),
                        placeholder = { Text("Şifre (Örn: 748-291)", fontSize = 12.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters)
                    )

                    Button(
                        onClick = {
                            if (keyInput.isBlank()) {
                                Toast.makeText(context, "Lütfen şifre giriniz!", Toast.LENGTH_SHORT).show()
                            } else {
                                val success = onActivate(keyInput)
                                if (success) {
                                    Toast.makeText(context, "Tebrikler! e-Hybrid Monitör PRO Başarıyla Etkinleştirildi! 🚗🎉", Toast.LENGTH_LONG).show()
                                } else {
                                    Toast.makeText(context, "Hatalı lisans anahtarı! Lütfen kontrol ediniz.", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        modifier = Modifier.height(50.dp),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E676))
                    ) {
                        Text("Etkinleştir", color = Color(0xFF041B0D), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun TripHistoryItem(index: Int, trip: RecordedTrip) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "$index. ${trip.dateFormatted}",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = "${String.format("%.1f", trip.totalDistanceKm)} km  •  ${trip.durationFormatted}",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = Color(0xFF00E5FF)
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("⚡ %${trip.evPercent} EV", fontSize = 11.sp, color = Color(0xFF00E676))
            Text("🔋 %${trip.hybridPercent} Hibrit", fontSize = 11.sp, color = Color(0xFFFF9100))
            Text("⛽ %${trip.enginePercent} Benzin", fontSize = 11.sp, color = Color(0xFFFF5252))
        }
    }
}

@Composable
fun EnergyMonitorView(
    telemetry: EhevTelemetry,
    tripStats: TripStats,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val infiniteTransition = rememberInfiniteTransition(label = "energy_flow")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
    ) {
        drawIntoCanvas { canvas ->
            EnergyMonitorDrawer.draw(
                context,
                canvas.nativeCanvas,
                size.width,
                size.height,
                telemetry,
                tripStats,
                wavePhase
            )
        }
    }
}

@Composable
fun DistributionBar(title: String, distKm: Double, percent: Int, color: Color) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = title, fontSize = 12.sp, color = Color.White)
            Text(text = "${String.format("%.1f", distKm)} km (%$percent)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color)
        }
        Spacer(modifier = Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { (percent / 100f).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(7.dp),
            color = color,
            trackColor = Color(0xFF253448)
        )
    }
}
