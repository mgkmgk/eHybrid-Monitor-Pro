package com.murat.ehybrid.util

import android.content.Context
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale

object VoiceNotifier : TextToSpeech.OnInitListener {
    private const val TAG = "VoiceNotifier"
    private var tts: TextToSpeech? = null
    private var isInitialized = false

    var isEnabled: Boolean = true

    private var lastFuelWarningTime = 0L
    private var lastTempWarningTime = 0L
    private var lastIceWarningTime = 0L
    private var lastFuelHealthWarningTime = 0L
    private var hasWelcomedThisSession = false

    fun init(context: Context) {
        if (tts == null) {
            tts = TextToSpeech(context.applicationContext, this)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("tr", "TR"))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.language = Locale.getDefault()
            }
            tts?.setSpeechRate(0.95f)
            isInitialized = true
        } else {
            Log.e(TAG, "TTS başlatılamadı: $status")
        }
    }

    fun speak(text: String, isPriority: Boolean = false) {
        if (!isEnabled || !isInitialized || tts == null) return
        val queueMode = if (isPriority) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        tts?.speak(text, queueMode, null, "ehybrid_voice_${System.currentTimeMillis()}")
    }

    fun notifyObdConnected() {
        if (!hasWelcomedThisSession) {
            hasWelcomedThisSession = true
            speak("e-Hybrid sistemi bağlandı. İyi yolculuklar.", isPriority = false)
        }
    }

    fun notifyDoorLockReminder() {
        speak("Kapıları kilitlemeyi unutmayın.", isPriority = false)
    }

    fun notifyIceWarning(tempC: Int) {
        val now = System.currentTimeMillis()
        if (now - lastIceWarningTime > 30 * 60 * 1000) {
            lastIceWarningTime = now
            speak("Dikkat, dış hava sıcaklığı $tempC derece. Gizli buzlanma riski olabilir.", isPriority = true)
        }
    }

    fun notifyAbnormalFuelTrim(ltft: Float) {
        val now = System.currentTimeMillis()
        if (now - lastFuelHealthWarningTime > 60 * 60 * 1000) {
            lastFuelHealthWarningTime = now
            speak("Uyarı, yakıt karışım değeri anormal. Aldığınız yakıtı kontrol ediniz.", isPriority = false)
        }
    }

    fun notifyLowFuel(percent: Int) {
        val now = System.currentTimeMillis()
        if (now - lastFuelWarningTime > 15 * 60 * 1000) {
            lastFuelWarningTime = now
            speak("Dikkat, kalan yakıt seviyesi yüzde $percent. Lütfen yakıt alınız.", isPriority = true)
        }
    }

    fun notifyHighCoolant(temp: Int) {
        val now = System.currentTimeMillis()
        if (now - lastTempWarningTime > 5 * 60 * 1000) {
            lastTempWarningTime = now
            speak("Dikkat, motor harareti $temp dereceye ulaştı.", isPriority = true)
        }
    }

    fun notifyTripFinished(distKm: Double, evPercent: Int, ecoScore: Int) {
        if (distKm < 0.2) return
        val distStr = String.format(Locale("tr"), "%.1f", distKm)
        speak("Sürüş tamamlandı. Toplam $distStr kilometre. Saf elektrikli sürüş yüzde $evPercent, eko puanınız $ecoScore.", isPriority = true)
    }

    fun shutdown() {
        try {
            tts?.stop()
            tts?.shutdown()
            tts = null
            isInitialized = false
        } catch (_: Exception) {}
    }
}
