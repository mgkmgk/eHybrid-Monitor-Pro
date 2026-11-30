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

    private var pollingJob: Job? = null
    private var simulationJob: Job? = null
    private var reconnectJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    var isSimulationMode: Boolean = false
        private set

    private var connectedDeviceName: String = ""

    /**
     * Eşleşmiş (paired) cihazlar arasından OBD/ELM327 olanı otomatik bul ve bağlan
     */
    fun connectToPairedObd(): Boolean {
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
            val obdKeywords = listOf("VGATE", "OBD", "ELM", "ICAR", "KONNWEI", "V-LINK", "BT-OBD", "LINK")
            val targetDevice = pairedDevices.firstOrNull { device ->
                val name = (device.name ?: "").uppercase()
                obdKeywords.any { name.contains(it) }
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

        scope.launch {
            try {
                connectedDeviceName = device.name ?: "Vgate OBD"
                Log.d(tag, "Bağlanılıyor: $connectedDeviceName (${device.address})")
                TripManager.updateObdStatus(ObdConnectionStatus.CONNECTING, "Bağlanılıyor: $connectedDeviceName")

                socket?.close()
                socket = try {
                    device.createRfcommSocketToServiceRecord(sppUuid)
                } catch (e: Exception) {
                    // Reflection fallback
                    val method = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                    method.invoke(device, 1) as BluetoothSocket
                }

                socket?.connect()

                inputStream = socket?.inputStream
                outputStream = socket?.outputStream

                Log.d(tag, "OBD Soket Bağlandı, ELM başlatılıyor...")
                TripManager.updateObdStatus(ObdConnectionStatus.CONNECTING, "OBD Başlatılıyor ($connectedDeviceName)")
                initElm327()

                Log.d(tag, "OBD Bağlantısı Tamamlandı.")
                TripManager.updateObdStatus(ObdConnectionStatus.CONNECTED, "OBD Bağlantısı Yapıldı ($connectedDeviceName)")
                startPolling()
            } catch (e: Exception) {
                Log.e(tag, "Bağlantı hatası: ${e.message}")
                disconnectInternal("Bağlantı Başarısız")
                scheduleAutoReconnect()
            }
        }
    }

    private fun scheduleAutoReconnect() {
        if (isSimulationMode) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(5000)
            if (socket == null && !isSimulationMode) {
                Log.d(tag, "OBD otomatik yeniden bağlanma deneniyor...")
                connectToPairedObd()
            }
        }
    }

    private fun initElm327() {
        sendRaw("AT Z\r", 1000)      // Reset
        sendRaw("AT E0\r", 200)     // Echo Off
        sendRaw("AT L0\r", 200)     // Linefeed Off
        sendRaw("AT S0\r", 200)     // Spaces Off
        sendRaw("AT SP 0\r", 500)   // Otomatik protokol bul
    }

    private fun startPolling() {
        pollingJob?.cancel()
        pollingJob = scope.launch {
            var cycle = 0
            var coolantTemp = 85
            var batterySoc: Int? = null
            var battery12v: Float = 12.6f
            var fuelLevel: Int? = null

            while (isActive) {
                try {
                    // 1. Hız oku (010D)
                    val speedResp = sendRaw("010D\r", 120)
                    val speed = ObdProtocol.parseSpeed(speedResp) ?: 0

                    // 2. Motor Devri (010C)
                    val rpmResp = sendRaw("010C\r", 120)
                    val rpm = ObdProtocol.parseRpm(rpmResp) ?: 0

                    cycle++

                    // 3. Her 6 döngüde bir 12V Akü Voltajı oku
                    if (cycle % 6 == 0) {
                        val vResp = sendRaw("AT RV\r", 100)
                        val vParsed = ObdProtocol.parseVoltage(vResp)
                        if (vParsed != null && vParsed in 9.0f..16.0f) {
                            battery12v = vParsed
                        } else {
                            val vModResp = sendRaw("0142\r", 100)
                            val vMod = ObdProtocol.parseControlModuleVoltage(vModResp)
                            if (vMod != null && vMod in 9.0f..16.0f) {
                                battery12v = vMod
                            }
                        }
                    }

                    // 4. Her 8 döngüde bir Hibrit Batarya SOC oku
                    if (cycle % 8 == 0) {
                        val socResp = sendRaw("015B\r", 150)
                        val parsedSoc = ObdProtocol.parseBatterySoc(socResp)
                        if (parsedSoc != null && parsedSoc > 0) {
                            batterySoc = parsedSoc
                        } else {
                            val ehybridSocResp = sendRaw("222002\r", 150)
                            val ehybridSoc = ObdProtocol.parseHybridBmsSoc(ehybridSocResp)
                            if (ehybridSoc != null && ehybridSoc > 0) {
                                batterySoc = ehybridSoc
                            }
                        }
                    }

                    // 5. Her 15 döngüde bir Hararet oku
                    if (cycle % 15 == 0) {
                        val tempResp = sendRaw("0105\r", 120)
                        coolantTemp = ObdProtocol.parseCoolantTemp(tempResp) ?: coolantTemp
                    }

                    // 6. Her 20 döngüde bir Kalan Yakıt Deposu Seviyesi oku (012F)
                    if (cycle % 20 == 0) {
                        val fuelResp = sendRaw("012F\r", 120)
                        val parsedFuel = ObdProtocol.parseFuelLevel(fuelResp)
                        if (parsedFuel != null && parsedFuel in 0..100) {
                            fuelLevel = parsedFuel
                        }
                    }

                    // Telemetriyi güncelle
                    TripManager.updateTelemetry(
                        speedKmH = speed,
                        engineRpm = rpm,
                        coolantTempC = coolantTemp,
                        isConnected = true,
                        batterySocPercent = batterySoc,
                        battery12vVoltage = battery12v,
                        fuelLevelPercent = fuelLevel,
                        obdStatus = ObdConnectionStatus.CONNECTED,
                        obdMessage = "OBD Bağlantısı Yapıldı ($connectedDeviceName)"
                    )

                    delay(120)
                } catch (e: Exception) {
                    Log.e(tag, "Polling hatası: ${e.message}")
                    break
                }
            }
            disconnectInternal("Bağlantı Kesildi")
            scheduleAutoReconnect()
        }
    }

    private fun sendRaw(cmd: String, waitMs: Long): String {
        val out = outputStream ?: return ""
        val input = inputStream ?: return ""

        try {
            out.write(cmd.toByteArray())
            out.flush()
            Thread.sleep(waitMs)

            val buffer = ByteArray(256)
            val bytesRead = input.read(buffer)
            if (bytesRead > 0) {
                return String(buffer, 0, bytesRead)
            }
        } catch (e: Exception) {
            Log.e(tag, "sendRaw hatası: ${e.message}")
        }
        return ""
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

            TripManager.updateObdStatus(ObdConnectionStatus.SIMULATION, "Simülasyon / Test Modu")

            while (isActive) {
                when (phase) {
                    0 -> { // Saf EV Sürüşü
                        speed += 5
                        rpm = 0
                        simSoc = (simSoc - 1).coerceAtLeast(45)
                        if (speed >= 45) phase = 1
                    }
                    1 -> { // Hibrit Sürüş (Seri e:HEV)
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
                    obdStatus = ObdConnectionStatus.SIMULATION,
                    obdMessage = "Simülasyon / Test Modu Aktif"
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
        TripManager.autoSaveTripIfEligible()
        pollingJob?.cancel()
        pollingJob = null
        try {
            inputStream?.close()
            outputStream?.close()
            socket?.close()
        } catch (_: Exception) {}
        socket = null
        TripManager.updateTelemetry(
            speedKmH = 0,
            engineRpm = 0,
            coolantTempC = 85,
            isConnected = false,
            batterySocPercent = null,
            obdStatus = ObdConnectionStatus.DISCONNECTED,
            obdMessage = reason
        )
    }

    fun disconnect() {
        reconnectJob?.cancel()
        stopSimulation()
        disconnectInternal("OBD Bağlantısı Yok")
    }
}
