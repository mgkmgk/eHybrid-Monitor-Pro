package com.murat.ehybrid.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.sin

object VoiceNotifier : TextToSpeech.OnInitListener {
    private const val TAG = "VoiceNotifier"
    private var tts: TextToSpeech? = null
    private var audioManager: AudioManager? = null
    private var isInitialized = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioExecutor = Executors.newSingleThreadExecutor()

    private var activeFocusRequest: AudioFocusRequest? = null
    private var savedMusicVolume: Int? = null
    private var pendingReleaseRunnable: Runnable? = null

    var isEnabled: Boolean = true

    private var lastFuelWarningTime = 0L
    private var lastTempWarningTime = 0L
    private var lastIceWarningTime = 0L
    private var lastFuelHealthWarningTime = 0L
    private var hasWelcomedThisSession = false

    // Android Auto & araç radyosu/Spotify sesini otomatik kısan Navigasyon Rehberlik kanalı
    private val navAudioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }

    fun init(context: Context) {
        val appCtx = context.applicationContext
        if (audioManager == null) {
            audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        }
        if (tts == null) {
            tts = TextToSpeech(appCtx, this)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("tr", "TR"))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.language = Locale.getDefault()
            }
            tts?.setAudioAttributes(navAudioAttributes)
            tts?.setSpeechRate(0.92f)
            tts?.setPitch(1.02f)

            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}

                override fun onDone(utteranceId: String?) {
                    scheduleFocusRelease(delayMs = 350L)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    scheduleFocusRelease(delayMs = 100L)
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    scheduleFocusRelease(delayMs = 100L)
                }
            })

            isInitialized = true
            Log.d(TAG, "TTS Türkçe Asistan (Navigasyon Kanalı + Müzik Kısma) hazırlandı.")
        } else {
            Log.e(TAG, "TTS başlatılamadı: $status")
        }
    }

    private fun acquireDuckingFocus(boostVolume: Boolean) {
        val am = audioManager ?: return
        pendingReleaseRunnable?.let { mainHandler.removeCallbacks(it) }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (activeFocusRequest == null) {
                    val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(navAudioAttributes)
                        .setAcceptsDelayedFocusGain(false)
                        .setWillPauseWhenDucked(false)
                        .build()
                    val granted = am.requestAudioFocus(req)
                    if (granted == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                        activeFocusRequest = req
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }

            if (boostVolume && savedMusicVolume == null) {
                val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                val targetVol = (maxVol * 0.90f).toInt().coerceAtLeast(1)
                if (curVol < targetVol) {
                    savedMusicVolume = curVol
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "AudioFocus / ses yükseltme hatası: ${e.message}")
        }

        scheduleFocusRelease(delayMs = 7000L)
    }

    private fun scheduleFocusRelease(delayMs: Long) {
        pendingReleaseRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable { releaseDuckingFocus() }
        pendingReleaseRunnable = r
        mainHandler.postDelayed(r, delayMs)
    }

    private fun releaseDuckingFocus() {
        val am = audioManager ?: return
        try {
            savedMusicVolume?.let { origVol ->
                am.setStreamVolume(AudioManager.STREAM_MUSIC, origVol, 0)
                savedMusicVolume = null
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                activeFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                activeFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        } catch (e: Exception) {
            Log.w(TAG, "AudioFocus bırakma hatası: ${e.message}")
        }
    }

    private fun playAttentionChimeBlocking() {
        try {
            val sampleRate = 24000
            val tone1Samples = (sampleRate * 0.10).toInt()
            val gapSamples = (sampleRate * 0.025).toInt()
            val tone2Samples = (sampleRate * 0.12).toInt()
            val totalSamples = tone1Samples + gapSamples + tone2Samples
            val pcm = ShortArray(totalSamples)

            fun fillTone(offset: Int, len: Int, freqHz: Double) {
                val fade = (len * 0.15).toInt().coerceAtLeast(1)
                for (i in 0 until len) {
                    val env = when {
                        i < fade -> i.toDouble() / fade
                        i > len - fade -> (len - i).toDouble() / fade
                        else -> 1.0
                    }
                    val s = sin(2.0 * PI * freqHz * i / sampleRate) * 0.85 * env
                    pcm[offset + i] = (s * Short.MAX_VALUE).toInt().toShort()
                }
            }

            fillTone(0, tone1Samples, 880.0)
            fillTone(tone1Samples + gapSamples, tone2Samples, 1174.66)

            val track = AudioTrack.Builder()
                .setAudioAttributes(navAudioAttributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build()

            track.write(pcm, 0, pcm.size)
            track.setVolume(1.0f)
            track.play()
            Thread.sleep(270L)
            track.stop()
            track.release()
        } catch (e: Exception) {
            Log.w(TAG, "Uyarı zili çalınamadı: ${e.message}")
        }
    }

    fun speak(
        text: String,
        isPriority: Boolean = false,
        playChime: Boolean = false,
        boostVolume: Boolean = isPriority
    ) {
        if (!isEnabled || !isInitialized || tts == null) return

        audioExecutor.execute {
            acquireDuckingFocus(boostVolume = boostVolume)

            if (playChime) {
                playAttentionChimeBlocking()
                try { Thread.sleep(120L) } catch (_: Exception) {}
            } else {
                try { Thread.sleep(220L) } catch (_: Exception) {}
            }

            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            }
            val queueMode = if (isPriority) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val uttId = "ehybrid_voice_${System.currentTimeMillis()}"
            tts?.setAudioAttributes(navAudioAttributes)
            tts?.speak(text, queueMode, params, uttId)
        }
    }

    fun notifyObdConnected() {
        if (!hasWelcomedThisSession) {
            hasWelcomedThisSession = true
            speak("e-Hybrid sistemi bağlandı. İyi yolculuklar.", isPriority = false, playChime = false, boostVolume = false)
        }
    }

    fun notifyDoorLockReminder() {
        speak(
            text = "Dikkat! Kapıları kilitlemeyi unutmayın.",
            isPriority = true,
            playChime = true,
            boostVolume = true
        )
    }

    fun notifyIceWarning(tempC: Int) {
        val now = System.currentTimeMillis()
        if (now - lastIceWarningTime > 30 * 60 * 1000) {
            lastIceWarningTime = now
            speak("Dikkat! Dış hava sıcaklığı $tempC derece. Gizli buzlanma riski olabilir.", isPriority = true, playChime = true, boostVolume = true)
        }
    }

    fun notifyAbnormalFuelTrim(ltft: Float) {
        val now = System.currentTimeMillis()
        if (now - lastFuelHealthWarningTime > 60 * 60 * 1000) {
            lastFuelHealthWarningTime = now
            speak("Uyarı! Yakıt karışım değeri anormal. Aldığınız yakıtı kontrol ediniz.", isPriority = true, playChime = true, boostVolume = true)
        }
    }

    fun notifyLowFuel(percent: Int) {
        val now = System.currentTimeMillis()
        if (now - lastFuelWarningTime > 15 * 60 * 1000) {
            lastFuelWarningTime = now
            speak("Dikkat! Kalan yakıt seviyesi yüzde $percent. Lütfen yakıt alınız.", isPriority = true, playChime = true, boostVolume = true)
        }
    }

    fun notifyHighCoolant(temp: Int) {
        val now = System.currentTimeMillis()
        if (now - lastTempWarningTime > 5 * 60 * 1000) {
            lastTempWarningTime = now
            speak("Dikkat! Motor harareti $temp dereceye ulaştı.", isPriority = true, playChime = true, boostVolume = true)
        }
    }

    fun notifyTripFinished(distKm: Double, evPercent: Int, ecoScore: Int) {
        if (distKm < 0.2) return
        val distStr = String.format(Locale("tr"), "%.1f", distKm)
        speak("Sürüş tamamlandı. Toplam $distStr kilometre. Saf elektrikli sürüş yüzde $evPercent, eko puanınız $ecoScore.", isPriority = true, playChime = false, boostVolume = true)
    }

    fun shutdown() {
        try {
            releaseDuckingFocus()
            tts?.stop()
            tts?.shutdown()
            tts = null
            isInitialized = false
        } catch (_: Exception) {}
    }
}
