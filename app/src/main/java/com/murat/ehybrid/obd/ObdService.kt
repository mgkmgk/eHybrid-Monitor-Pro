package com.murat.ehybrid.obd

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

class ObdService : Service() {

    companion object {
        var bluetoothManager: ObdBluetoothManager? = null
            private set
    }

    override fun onCreate() {
        super.onCreate()
        if (bluetoothManager == null) {
            bluetoothManager = ObdBluetoothManager(applicationContext)
        }
        startForegroundServiceNotification()
        // Otomatik olarak eşleşmiş Vgate / OBD cihazına bağlan
        bluetoothManager?.connectToPairedObd()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == "START_SIMULATION") {
            bluetoothManager?.startSimulation()
        } else if (action == "CONNECT_OBD") {
            bluetoothManager?.connectToPairedObd()
        } else {
            // Normal başlangıçta da bağlanmayı dene
            if (bluetoothManager?.isSimulationMode != true) {
                bluetoothManager?.connectToPairedObd()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundServiceNotification() {
        val channelId = "ehybrid_ehev_channel"
        val manager = getSystemService(NotificationManager::class.java)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "e-Hybrid Monitör Telemetri",
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }

        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("e-Hybrid Monitör Aktif")
            .setContentText("OBD-2 Canlı telemetri ve enerji akışı dinleniyor...")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                1001,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(1001, notification)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        bluetoothManager?.disconnect()
    }
}
