package com.murat.ehybrid.license

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.security.MessageDigest
import kotlin.math.abs

object LicenseManager {

    private const val PREFS_NAME = "ehybrid_license_prefs"
    private const val KEY_IS_PRO = "is_pro_active"
    private const val KEY_TRIPS_USED = "demo_trips_used"
    private const val KEY_ACTIVATION_CODE = "activation_code"

    private const val SECRET_SALT = "MURAT_EHYBRID_KEY_2026"
    private const val DEVICE_SALT = "EHYBRID_SALT_2026"

    const val MAX_DEMO_TRIPS = 3
    const val MAX_DEMO_TRIP_DURATION_SECONDS = 20 * 60L // 20 dakika

    private var prefs: SharedPreferences? = null
    private var backupFile: File? = null

    private val _isPro = MutableStateFlow(false)
    val isPro: StateFlow<Boolean> = _isPro.asStateFlow()

    private val _demoTripsUsed = MutableStateFlow(0)
    val demoTripsUsed: StateFlow<Int> = _demoTripsUsed.asStateFlow()

    private var cachedDeviceId: String = ""

    fun init(context: Context) {
        if (prefs != null) return
        val appContext = context.applicationContext
        prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        backupFile = File(appContext.filesDir, ".ehybrid_lic.dat")

        cachedDeviceId = generateDeviceId(appContext)

        // Verileri yükle (önce SharedPreferences, sonra yedek dosya kontrolü)
        var proState = prefs?.getBoolean(KEY_IS_PRO, false) ?: false
        var tripsUsed = prefs?.getInt(KEY_TRIPS_USED, 0) ?: 0

        // Eğer SharedPreferences silinmişse yedek dosyadan kurtar
        if (!proState && backupFile?.exists() == true) {
            try {
                val lines = backupFile!!.readLines()
                for (line in lines) {
                    val parts = line.split("=")
                    if (parts.size == 2) {
                        when (parts[0]) {
                            KEY_IS_PRO -> proState = parts[1].toBoolean()
                            KEY_TRIPS_USED -> tripsUsed = maxOf(tripsUsed, parts[1].toIntOrNull() ?: 0)
                        }
                    }
                }
                // Geri yükle
                prefs?.edit()
                    ?.putBoolean(KEY_IS_PRO, proState)
                    ?.putInt(KEY_TRIPS_USED, tripsUsed)
                    ?.apply()
            } catch (_: Exception) {}
        }

        _isPro.value = proState
        _demoTripsUsed.value = tripsUsed
    }

    fun getDeviceId(): String = cachedDeviceId

    val remainingDemoTrips: Int
        get() = (MAX_DEMO_TRIPS - _demoTripsUsed.value).coerceAtLeast(0)

    /**
     * Sürüş kısıtlaması kontrolü:
     * - Pro ise asla engellenmez.
     * - Demo hakları bittiyse (>= 3 sürüş) engellenir.
     * - Mevcut sürüş 20 dakikayı (1200 sn) aştıysa bu sürüş için demo biter.
     */
    fun isDemoExpired(currentTripDurationSeconds: Long = 0): Boolean {
        if (_isPro.value) return false
        if (_demoTripsUsed.value >= MAX_DEMO_TRIPS) return true
        if (currentTripDurationSeconds >= MAX_DEMO_TRIP_DURATION_SECONDS) return true
        return false
    }

    /**
     * Tamamlanan demo sürüşünü düşür
     */
    fun consumeDemoTrip() {
        if (_isPro.value) return
        val newUsed = (_demoTripsUsed.value + 1).coerceAtMost(MAX_DEMO_TRIPS)
        _demoTripsUsed.value = newUsed

        prefs?.edit()?.putInt(KEY_TRIPS_USED, newUsed)?.apply()
        saveBackup()
    }

    /**
     * Kullanıcının girdiği lisans anahtarını doğrula ve etkinleştir
     */
    fun verifyAndActivate(enteredKey: String): Boolean {
        val expected = generateExpectedKey(cachedDeviceId)
        val cleanEntered = enteredKey.replace("-", "").replace(" ", "").trim()
        val cleanExpected = expected.replace("-", "").trim()

        if (cleanEntered.equals(cleanExpected, ignoreCase = true)) {
            _isPro.value = true
            prefs?.edit()
                ?.putBoolean(KEY_IS_PRO, true)
                ?.putString(KEY_ACTIVATION_CODE, cleanEntered)
                ?.apply()
            saveBackup()
            return true
        }
        return false
    }

    /**
     * Murat'ın lisans üreticisinin formülü ile birebir aynı anahtar üretimi
     */
    fun generateExpectedKey(devId: String): String {
        val clean = devId.replace("-", "").trim().uppercase()
        val combined = "$clean:$SECRET_SALT"
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(combined.toByteArray(Charsets.UTF_8))
        var num = 0L
        for (i in 0 until 6) {
            num = (num shl 8) or (digest[i].toLong() and 0xFF)
        }
        val pin = ((abs(num) % 900000) + 100000).toString()
        return "${pin.substring(0, 3)}-${pin.substring(3, 6)}"
    }

    private fun generateDeviceId(context: Context): String {
        val rawId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "EHYBRID_DEFAULT_ID"
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest((rawId + DEVICE_SALT).toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02X".format(it) }
        return "HYB-${hex.substring(0, 4)}-${hex.substring(4, 8)}"
    }

    private fun saveBackup() {
        try {
            backupFile?.writeText(
                "$KEY_IS_PRO=${_isPro.value}\n$KEY_TRIPS_USED=${_demoTripsUsed.value}\n"
            )
        } catch (_: Exception) {}
    }
}
