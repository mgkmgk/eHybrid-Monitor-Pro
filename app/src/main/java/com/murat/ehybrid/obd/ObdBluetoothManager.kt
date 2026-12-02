package com.murat.ehybrid.obd

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.util.Log
import com.murat.ehybrid.model.ObdConnectionStatus
import com.murat.ehybrid.trip.TripManager
import kotlinx.coroutines.*
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

@SuppressLint("MissingPermission")
class ObdBluetoothManager(private val context: Context) {

    private val tag = "ObdBluetoothManager"
    private val sppUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private var socket: BluetoothSocket? = null
    private var inputStream: InputStream? = null
    private var outputStream: OutputStream? = null

    private var connectJob: Job? = null
    private var pollingJob: Job? = null
    private var simulationJob: Job? = null
    private var reconnectJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @Volatile
    private var isConnecting: Boolean = false

    var isSimulationMode: Boolean = false
        private set

    private var connectedDeviceName: String = ""
    private var activeProtocol: String = "?"

    /**
     * Eşleşmiş (paired) cihazlar arasından OBD/ELM327 olanı otomatik bul ve bağlan.
     * Halihazırda bağlı veya bağlanıyorsa (ve forceReconnect=false ise) mevcut bağlantıyı bozmaz.
     */
    fun connectToPairedObd(forceReconnect: Boolean = false): Boolean {
        if (!forceReconnect && !isSimulationMode) {
            if (isConnecting || (socket?.isConnected == true && pollingJob?.isActive == true)) {
                Log.d(tag, "OBD zaten bağlı veya bağlanıyor, tekrar bağlantı atlandı.")
                return true
            }
        }

        stopSimulation()
        reconnectJob?.cancel()

        TripManager.updateObdStatus(ObdConnectionStatus.CONNECTING, "OBD Aranıyor...")

        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter == null || !adapter.isEnabled) {
            TripManager.updateObdStatus(ObdConnectionStatus.DISCONNECTED, "Bluetooth Kapalı")
            return false
        }

        try {
            val pairedDevices: Set<BluetoothDevice> = adapter.bondedDevices ?: emptySet()
            // Öncelik sırası: Classic BT SPP uyumlu cihazlar (IOS-Vlink genelde BLE-only olduğu için en sona bırakılır)
            val priorityKeywords = listOf("ANDROID-VLINK", "VGATE", "VLINKER", "ICAR", "OBDII", "OBD", "ELM327", "ELM", "KONNWEI", "V-LINK", "BT-OBD")
            var targetDevice = pairedDevices
                .filter { !(it.name ?: "").uppercase().contains("IOS") }
                .firstOrNull { device ->
                    val name = (device.name ?: "").uppercase()
                    priorityKeywords.any { name.contains(it) }
                }

            if (targetDevice == null) {
                val fallbackKeywords = listOf("VGATE", "OBD", "ELM", "ICAR", "KONNWEI", "V-LINK", "LINK")
                targetDevice = pairedDevices.firstOrNull { device ->
                    val name = (device.name ?: "").uppercase()
                    fallbackKeywords.any { name.contains(it) }
                }
            }

            if (targetDevice != null) {
                connectToDevice(targetDevice)
                return true
            } else {
                TripManager.updateObdStatus(ObdConnectionStatus.DISCONNECTED, "Eşleşmiş OBD Bulunamadı")
                scheduleAutoReconnect()
                return false
            }
        } catch (e: Exception) {
            Log.e(tag, "Bluetooth izni veya listeleme hatası: ${e.message}")
            TripManager.updateObdStatus(ObdConnectionStatus.DISCONNECTED, "Bluetooth İzni Gerekli")
            return false
        }
    }

    fun connectToDevice(device: BluetoothDevice) {
        stopSimulation()
        reconnectJob?.cancel()
        pollingJob?.cancel()
        pollingJob = null
        connectJob?.cancel()

        isConnecting = true
        connectJob = scope.launch {
            try {
                connectedDeviceName = device.name ?: "Vgate OBD"
                Log.d(tag, "Bağlanılıyor: $connectedDeviceName (${device.address})")
                TripManager.updateObdStatus(
                    ObdConnectionStatus.CONNECTING,
                    "Bağlanılıyor: $connectedDeviceName",
                    "Soket açılıyor..."
                )

                closeSocketQuietly()

                try {
                    BluetoothAdapter.getDefaultAdapter()?.cancelDiscovery()
                } catch (_: Exception) {}

                val connectedSocket = openRfcommSocketWithFallback(device)
                socket = connectedSocket
                inputStream = connectedSocket.inputStream
                outputStream = connectedSocket.outputStream

                Log.d(tag, "OBD Soket Bağlandı, ELM327 başlatılıyor...")
                TripManager.updateObdStatus(
                    ObdConnectionStatus.CONNECTING,
                    "OBD Başlatılıyor ($connectedDeviceName)",
                    "ELM327 / CAN protokolü aranıyor..."
                )

                val ecuLocked = initElm327()
                isConnecting = false
                TripManager.onObdConnected()

                if (ecuLocked) {
                    Log.d(tag, "OBD & Araç ECU Bağlantısı Tamamlandı. Protokol: $activeProtocol")
                    TripManager.updateObdStatus(
                        ObdConnectionStatus.CONNECTED,
                        "OBD Bağlantısı Yapıldı ($connectedDeviceName)",
                        "Proto:$activeProtocol | ECU:OK"
                    )
                } else {
                    Log.w(tag, "OBD adaptörü bağlı ama ECU henüz yanıt vermedi (Kontak/READY kapalı olabilir).")
                    TripManager.updateObdStatus(
                        ObdConnectionStatus.CONNECTED,
                        "Vgate Bağlı • ECU Bekleniyor (Kontak Açın)",
                        "Proto:$activeProtocol | ECU:Bekleniyor"
                    )
                }

                startPolling(initialEcuLocked = ecuLocked)
            } catch (e: CancellationException) {
                isConnecting = false
                throw e
            } catch (e: Exception) {
                isConnecting = false
                Log.e(tag, "Bağlantı hatası: ${e.message}")
                disconnectInternal("Bağlantı Başarısız (${e.javaClass.simpleName})")
                scheduleAutoReconnect()
            }
        }
    }

    private fun openRfcommSocketWithFallback(device: BluetoothDevice): BluetoothSocket {
        try {
            val s = device.createRfcommSocketToServiceRecord(sppUuid)
            s.connect()
            return s
        } catch (e1: Exception) {
            Log.w(tag, "Standart RFCOMM başarısız, insecure deneniyor: ${e1.message}")
        }

        try {
            val s = device.createInsecureRfcommSocketToServiceRecord(sppUuid)
            s.connect()
            return s
        } catch (e2: Exception) {
            Log.w(tag, "Insecure RFCOMM başarısız, reflection kanal 1 deneniyor: ${e2.message}")
        }

        val method = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
        val s = method.invoke(device, 1) as BluetoothSocket
        s.connect()
        return s
    }

    private fun scheduleAutoReconnect() {
        if (isSimulationMode) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(5000)
            if (socket == null && !isConnecting && !isSimulationMode) {
                Log.d(tag, "OBD otomatik yeniden bağlanma deneniyor...")
                connectToPairedObd(forceReconnect = false)
            }
        }
    }

    /**
     * ELM327 / Vgate temiz başlatma ve hibrit CAN protokolü kilitleme
     */
    private fun initElm327(): Boolean {
        sendCommand("AT Z", 2500)
        Thread.sleep(350)

        sendCommand("AT E0", 600)    // Echo Off
        sendCommand("AT L0", 600)    // Linefeed Off
        sendCommand("AT S0", 600)    // Spaces Off
        sendCommand("AT H0", 600)    // Headers Off
        sendCommand("AT CAF1", 600)  // CAN Auto Formatting On
        sendCommand("AT AT1", 600)   // Adaptive Timing Auto1
        sendCommand("AT ST 64", 600) // ECU timeout = 400ms

        return probeCanProtocol()
    }

    /**
     * Araç CAN protokolünü algılar ve kilitler.
     * Önce AT SP 0 (Oto), yanıt yoksa CAN 29-bit 500k (AT SP 7) ve CAN 11-bit 500k (AT SP 6) dener.
     */
    private fun probeCanProtocol(): Boolean {
        sendCommand("AT SP 0", 800)
        var resp = cleanRaw(sendCommand("0100", 5000))
        if (resp.contains("4100")) {
            activeProtocol = cleanRaw(sendCommand("AT DPN", 600)).ifEmpty { "AUTO" }
            return true
        }

        // ISO 15765-4 CAN (29-bit ID, 500 kbaud)
        sendCommand("AT SP 7", 800)
        resp = cleanRaw(sendCommand("0100", 3000))
        if (resp.contains("4100")) {
            activeProtocol = "7(CAN29)"
            return true
        }

        // ISO 15765-4 CAN (11-bit ID, 500 kbaud)
        sendCommand("AT SP 6", 800)
        resp = cleanRaw(sendCommand("0100", 3000))
        if (resp.contains("4100")) {
            activeProtocol = "6(CAN11)"
            return true
        }

        sendCommand("AT SP 0", 800)
        activeProtocol = cleanRaw(sendCommand("AT DPN", 600)).ifEmpty { "AUTO" }
        return false
    }

    private fun startPolling(initialEcuLocked: Boolean) {
        pollingJob?.cancel()
        pollingJob = scope.launch {
            var cycle = 0
            var speed = 0
            var rpm = 0
            var coolantTemp = 85
            var batterySoc: Int? = null
            var battery12v: Float = 12.6f
            var fuelLevelExact: Float? = null
            var engineLoad = 0
            var mapKpa: Int? = null
            var throttlePos = 0
            var stft: Float? = null
            var ltft: Float? = null
            var ambientTemp: Int? = null

            var ecuResponding = initialEcuLocked
            var noDataStreak = 0
            var bms22FailCount = 0

            while (isActive) {
                try {
                    cycle++

                    // 1. Hız oku (010D)
                    val speedResp = sendCommand("010D", 1000)
                    val speedParsed = ObdProtocol.parseSpeed(speedResp)

                    // 2. Motor Devri oku (010C)
                    val rpmResp = sendCommand("010C", 1000)
                    val rpmParsed = ObdProtocol.parseRpm(rpmResp)

                    if (speedParsed != null || rpmParsed != null) {
                        if (speedParsed != null) speed = speedParsed
                        if (rpmParsed != null) rpm = rpmParsed
                        ecuResponding = true
                        noDataStreak = 0
                    } else {
                        noDataStreak++
                        if (noDataStreak >= 4) {
                            ecuResponding = false
                        }
                    }

                    // 3. İlk döngüde ve her 8 döngüde bir 12V Akü Voltajı oku
                    if (cycle == 1 || cycle % 8 == 0) {
                        val vResp = sendCommand("AT RV", 800)
                        val vParsed = ObdProtocol.parseVoltage(vResp)
                        if (vParsed != null && vParsed in 9.0f..16.0f) {
                            battery12v = vParsed
                        } else if (ecuResponding) {
                            val vModResp = sendCommand("0142", 800)
                            val vMod = ObdProtocol.parseControlModuleVoltage(vModResp)
                            if (vMod != null && vMod in 9.0f..16.0f) {
                                battery12v = vMod
                            }
                        }
                    }

                    if (ecuResponding) {
                        // 4. İlk döngüde ve her 10 döngüde bir Hibrit Batarya SOC oku
                        if (cycle == 1 || cycle % 10 == 0) {
                            val socResp = sendCommand("015B", 1000)
                            val parsedSoc = ObdProtocol.parseBatterySoc(socResp)
                            if (parsedSoc != null && parsedSoc > 0) {
                                batterySoc = parsedSoc
                            } else if (bms22FailCount < 2) {
                                val bmsSocResp = sendCommand("222002", 1000)
                                val bmsSoc = ObdProtocol.parseHybridBmsSoc(bmsSocResp)
                                if (bmsSoc != null && bmsSoc > 0) {
                                    batterySoc = bmsSoc
                                    bms22FailCount = 0
                                } else {
                                    bms22FailCount++
                                }
                            }
                        }

                        // 5. İlk döngüde ve her 15 döngüde bir Hararet oku
                        if (cycle == 1 || cycle % 15 == 0) {
                            val tempResp = sendCommand("0105", 1000)
                            coolantTemp = ObdProtocol.parseCoolantTemp(tempResp) ?: coolantTemp
                        }

                        // 6. İlk döngüde ve her 10 döngüde bir Kalan Yakıt Deposu Seviyesi oku (012F - 255 adım hassasiyet)
                        if (cycle == 1 || cycle % 10 == 0) {
                            val fuelResp = sendCommand("012F", 1000)
                            val parsedFuelExact = ObdProtocol.parseFuelLevelExact(fuelResp)
                            if (parsedFuelExact != null && parsedFuelExact in 0f..100f) {
                                fuelLevelExact = parsedFuelExact
                            }
                        }

                        // 7. Motor Yükü (0104) & MAP (010B) -> Gerçek anlık L/100km
                        if (rpm > 300) {
                            if (cycle % 2 == 0) {
                                val loadResp = sendCommand("0104", 700)
                                engineLoad = ObdProtocol.parseEngineLoad(loadResp) ?: engineLoad
                            }
                            if (cycle % 3 == 0) {
                                val mapResp = sendCommand("010B", 700)
                                mapKpa = ObdProtocol.parseMapKpa(mapResp) ?: mapKpa
                            }
                            if (cycle % 12 == 0) {
                                val stftResp = sendCommand("0106", 700)
                                stft = ObdProtocol.parseFuelTrim(stftResp, "06") ?: stft
                            }
                        } else {
                            engineLoad = 0
                            mapKpa = null
                        }

                        // 8. Gaz Kelebeği Pozisyonu (0111) -> Eko-Sürüş Puanı
                        if (speed > 0 && cycle % 4 == 0) {
                            val thrResp = sendCommand("0111", 700)
                            throttlePos = ObdProtocol.parseThrottlePos(thrResp) ?: throttlePos
                        } else if (speed == 0) {
                            throttlePos = 0
                        }

                        // 9. Uzun Vadeli Yakıt Düzeltme / Yakıt Kalitesi (0107 LTFT)
                        if (cycle == 2 || cycle % 25 == 0) {
                            val ltftResp = sendCommand("0107", 800)
                            ltft = ObdProtocol.parseFuelTrim(ltftResp, "07") ?: ltft
                        }

                        // 10. Dış Hava Sıcaklığı & Gizli Buzlanma (0146)
                        if (cycle == 1 || cycle % 30 == 0) {
                            val ambResp = sendCommand("0146", 800)
                            ambientTemp = ObdProtocol.parseAmbientTemp(ambResp) ?: ambientTemp
                        }
                    } else if (noDataStreak % 6 == 0) {
                        Log.d(tag, "ECU yanıt vermiyor, CAN protokolü tekrar yoklanıyor...")
                        if (probeCanProtocol()) {
                            ecuResponding = true
                            noDataStreak = 0
                            cycle = 0
                        }
                    }

                    val statusMsg = if (ecuResponding) {
                        "OBD Bağlantısı Yapıldı ($connectedDeviceName)"
                    } else {
                        "Vgate Bağlı • ECU Bekleniyor (Kontak/READY Açın)"
                    }

                    val debugStr = if (ecuResponding) {
                        val fStr = fuelLevelExact?.let { String.format("%%%.1f", it) } ?: "-"
                        val aStr = ambientTemp?.let { "${it}°C" } ?: "-"
                        val ltStr = ltft?.let { String.format("%+.1f%%", it) } ?: "-"
                        "Proto:$activeProtocol | Hız:$speed RPM:$rpm Yük:%$engineLoad Dış:$aStr LTFT:$ltStr Yakıt:$fStr"
                    } else {
                        val rawSample = cleanRaw(speedResp).take(18).ifEmpty { "BOS" }
                        "Proto:$activeProtocol | ECU:YOK | 010D Yanıt:$rawSample"
                    }

                    TripManager.updateTelemetry(
                        speedKmH = speed,
                        engineRpm = rpm,
                        coolantTempC = coolantTemp,
                        isConnected = true,
                        batterySocPercent = batterySoc,
                        battery12vVoltage = battery12v,
                        fuelLevelPercent = fuelLevelExact?.toInt(),
                        fuelLevelExactPercent = fuelLevelExact,
                        engineLoadPercent = engineLoad,
                        mapKpa = mapKpa,
                        throttlePercent = throttlePos,
                        stftPercent = stft,
                        ltftPercent = ltft,
                        ambientTempC = ambientTemp,
                        obdStatus = ObdConnectionStatus.CONNECTED,
                        obdMessage = statusMsg,
                        obdDebugInfo = debugStr
                    )

                    delay(if (ecuResponding) 80 else 600)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    Log.e(tag, "Bluetooth I/O koptu: ${e.message}")
                    break
                } catch (e: Exception) {
                    Log.e(tag, "Polling hatası: ${e.message}")
                    break
                }
            }
            if (isActive) {
                disconnectInternal("Bağlantı Kesildi")
                scheduleAutoReconnect()
            }
        }
    }

    /**
     * ELM327 / Vgate için '>' prompt karakterini bekleyen gerçek senkron komut okuyucu.
     */
    @Throws(IOException::class)
    private fun sendCommand(cmd: String, timeoutMs: Long): String {
        val out = outputStream ?: throw IOException("OutputStream null")
        val input = inputStream ?: throw IOException("InputStream null")

        val drainBuf = ByteArray(256)
        while (input.available() > 0) {
            input.read(drainBuf)
        }

        val fullCmd = if (cmd.endsWith("\r")) cmd else "$cmd\r"
        out.write(fullCmd.toByteArray(Charsets.US_ASCII))
        out.flush()

        val sb = StringBuilder()
        val buf = ByteArray(256)
        val deadline = System.currentTimeMillis() + timeoutMs

        while (System.currentTimeMillis() < deadline) {
            val avail = input.available()
            if (avail > 0) {
                val n = input.read(buf, 0, minOf(avail, buf.size))
                if (n < 0) {
                    throw IOException("Bluetooth akışı kapandı (EOF)")
                }
                if (n > 0) {
                    val chunk = String(buf, 0, n, Charsets.US_ASCII)
                    sb.append(chunk)
                    if (sb.indexOf(">") >= 0) {
                        break
                    }
                }
            } else {
                try {
                    Thread.sleep(10)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }

        return sb.toString()
    }

    private fun cleanRaw(raw: String): String {
        return raw.replace(" ", "")
            .replace("\r", "")
            .replace("\n", "")
            .replace(">", "")
            .trim()
    }

    private fun closeSocketQuietly() {
        try { inputStream?.close() } catch (_: Exception) {}
        try { outputStream?.close() } catch (_: Exception) {}
        try { socket?.close() } catch (_: Exception) {}
        inputStream = null
        outputStream = null
        socket = null
    }

    /**
     * Demo / Simülasyon Modu:
     * Gerçekçi hızlanma, mod geçişleri ve tüketim yüzdesi simülasyonu
     */
    fun startSimulation() {
        disconnect()
        isSimulationMode = true
        simulationJob?.cancel()
        simulationJob = scope.launch {
            TripManager.resetTrip()
            var speed = 15
            var rpm = 0
            val temp = 86
            var phase = 0
            var simSoc = 68

            TripManager.updateObdStatus(ObdConnectionStatus.SIMULATION, "Simülasyon / Test Modu", "Simülasyon Aktif")

            while (isActive) {
                when (phase) {
                    0 -> { // Saf EV Sürüşü
                        speed += 5
                        rpm = 0
                        simSoc = (simSoc - 1).coerceAtLeast(45)
                        if (speed >= 45) phase = 1
                    }
                    1 -> { // Hibrit Sürüş
                        speed += 4
                        rpm = 1900 + (speed * 8)
                        simSoc = (simSoc + 1).coerceAtMost(70)
                        if (speed >= 80) phase = 2
                    }
                    2 -> { // Direkt Motor Otoyol Sürüşü (Lock-up clutch)
                        speed = 90
                        rpm = 2350
                        delay(3500)
                        phase = 3
                    }
                    3 -> { // Yavaşlama / Rejeneratif Şarj
                        speed -= 8
                        rpm = 0
                        simSoc = (simSoc + 2).coerceAtMost(80)
                        if (speed <= 0) {
                            speed = 0
                            phase = 0
                            delay(2000)
                        }
                    }
                }

                TripManager.updateTelemetry(
                    speedKmH = speed.coerceAtLeast(0),
                    engineRpm = rpm,
                    coolantTempC = temp,
                    isConnected = true,
                    batterySocPercent = simSoc,
                    battery12vVoltage = 14.1f,
                    fuelLevelPercent = 65,
                    fuelLevelExactPercent = 65.0f,
                    engineLoadPercent = if (rpm > 300) 48 else 0,
                    mapKpa = if (rpm > 300) 68 else null,
                    throttlePercent = if (speed > 0) 24 else 0,
                    stftPercent = 1.2f,
                    ltftPercent = -1.6f,
                    ambientTempC = 14,
                    obdStatus = ObdConnectionStatus.SIMULATION,
                    obdMessage = "Simülasyon / Test Modu Aktif",
                    obdDebugInfo = "Simülasyon Modu (Demo Verileri)"
                )

                delay(800)
            }
        }
    }

    fun stopSimulation() {
        isSimulationMode = false
        simulationJob?.cancel()
        simulationJob = null
    }

    private fun disconnectInternal(reason: String) {
        isConnecting = false
        TripManager.autoSaveTripIfEligible()
        connectJob?.cancel()
        connectJob = null
        pollingJob?.cancel()
        pollingJob = null
        closeSocketQuietly()
        TripManager.updateTelemetry(
            speedKmH = 0,
            engineRpm = 0,
            coolantTempC = 85,
            isConnected = false,
            batterySocPercent = null,
            obdStatus = ObdConnectionStatus.DISCONNECTED,
            obdMessage = reason,
            obdDebugInfo = ""
        )
    }

    fun disconnect() {
        reconnectJob?.cancel()
        stopSimulation()
        disconnectInternal("OBD Bağlantısı Yok")
    }
}
