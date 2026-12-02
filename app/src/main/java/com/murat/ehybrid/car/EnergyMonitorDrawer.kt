package com.murat.ehybrid.car

import android.content.Context
import android.graphics.*
import com.murat.ehybrid.R
import com.murat.ehybrid.model.EhevMode
import com.murat.ehybrid.model.EhevTelemetry
import com.murat.ehybrid.model.ObdConnectionStatus
import com.murat.ehybrid.model.TripStats
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.sqrt

object EnergyMonitorDrawer {

    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    // 3D Arka Plan Bitmap Önbelleği
    private var cachedBgBitmap: Bitmap? = null

    // Boyalar
    private val textPaint = Paint().apply {
        color = Color.WHITE
        isAntiAlias = true
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private val tagBgPaint = Paint().apply {
        color = Color.argb(195, 8, 22, 32) // Lüks yarı saydam füme kokpit camı
        style = Paint.Style.FILL
        isAntiAlias = true
    }

    private val tagBorderPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        isAntiAlias = true
    }

    private val subTextPaint = Paint().apply {
        color = Color.parseColor("#9CB6CC")
        isAntiAlias = true
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    }

    fun draw(context: Context, canvas: Canvas, w: Float, h: Float, tel: EhevTelemetry, trip: TripStats, wavePhase: Float) {
        // Demo Kısıtlama Kontrolü (3 sürüş veya 20 dk sınır)
        if (com.murat.ehybrid.license.LicenseManager.isDemoExpired(trip.totalTimeSeconds)) {
            drawDemoExpiredOverlay(canvas, w, h)
            return
        }

        // 1. 3D e-Hybrid SUV Arka Planını Çiz
        draw3DCarBackground(context, canvas, w, h)

        // 2. Canlı Enerji Akış Işıklarını ve Fotonlarını Çiz
        drawEnergyFlowRays(canvas, w, h, tel, wavePhase)

        // 3. Bileşenlerin Üzerindeki Şık HUD Etiketleri (Engine, Motor, Battery)
        drawHudTags(canvas, w, h, tel)

        // 4. Üst Başlık & Aktif Sürüş Modu Rozeti & OBD Bağlantı Durumu & Demo Rozeti
        drawHeader(canvas, w, h, tel, trip)

        // 5. Güvenli Alanda Canlı Sürüş & Mod Tüketim Yüzdeleri Barı
        drawBottomBar(canvas, w, h, tel, trip)
    }

    private fun draw3DCarBackground(context: Context, canvas: Canvas, w: Float, h: Float) {
        if (cachedBgBitmap == null) {
            try {
                val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
                cachedBgBitmap = BitmapFactory.decodeResource(context.resources, R.drawable.bg_hybrid_suv_3d, opts)
            } catch (_: Exception) {}
        }

        val bitmap = cachedBgBitmap
        if (bitmap != null) {
            val srcRect = Rect(0, 0, bitmap.width, bitmap.height)
            val dstRect = RectF(0f, 0f, w, h)
            canvas.drawBitmap(bitmap, srcRect, dstRect, null)
        } else {
            // Yedek koyu zemin
            canvas.drawColor(Color.parseColor("#081622"))
        }

        // Üst ve alt kenarlara hafif karartma gradyanı
        val topVignette = LinearGradient(
            0f, 0f, 0f, h * 0.22f,
            Color.argb(170, 4, 12, 18), Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h * 0.22f, Paint().apply { shader = topVignette })

        val bottomVignette = LinearGradient(
            0f, h * 0.65f, 0f, h,
            Color.TRANSPARENT, Color.argb(190, 4, 12, 18),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, h * 0.65f, w, h, Paint().apply { shader = bottomVignette })
    }

    /**
     * 3D e-Hybrid SUV modelinin gerçek bileşen koordinatları:
     * - Engine (Benzin Motoru): (27%, 48%)
     * - Electric Motor (e-CVT Çekiş Motoru): (31%, 64%)
     * - Front Wheel (Ön Tekerlek): (42%, 75%)
     * - Conduit Bend (Şasi Tüneli Kıvrımı): (54%, 58%)
     * - Battery (Hibrit Batarya Paketi): (66%, 51%)
     */
    private fun drawEnergyFlowRays(canvas: Canvas, w: Float, h: Float, tel: EhevTelemetry, wavePhase: Float) {
        val engX = w * 0.27f
        val engY = h * 0.48f

        val motX = w * 0.31f
        val motY = h * 0.64f

        val whlX = w * 0.42f
        val whlY = h * 0.75f

        val conduitMidX = w * 0.54f
        val conduitMidY = h * 0.58f

        val batX = w * 0.66f
        val batY = h * 0.51f

        when (tel.mode) {
            EhevMode.EV_DRIVE -> {
                // ⚡ SAF EV MODU: Bataryadan elektrik motoruna, oradan tekerleğe neon yeşil güç akışı
                drawGlowBeam(canvas, batX, batY, conduitMidX, conduitMidY, Color.parseColor("#00E676"), reverse = true, wavePhase)
                drawGlowBeam(canvas, conduitMidX, conduitMidY, motX, motY, Color.parseColor("#00E676"), reverse = true, wavePhase)
                drawGlowBeam(canvas, motX, motY, whlX, whlY, Color.parseColor("#00E676"), reverse = false, wavePhase)
            }
            EhevMode.HYBRID_DRIVE -> {
                // 🔋 HİBRİT MOD (Seri Hibrit):
                // 1. Benzin motoru jeneratörü çevirir (Canlı turuncu akış)
                drawGlowBeam(canvas, engX, engY, motX, motY, Color.parseColor("#FF7A00"), reverse = false, wavePhase)
                // 2. Elektrik motoru tekerleği sürer (Neon yeşil)
                drawGlowBeam(canvas, motX, motY, whlX, whlY, Color.parseColor("#00E676"), reverse = false, wavePhase)
                // 3. Bataryaya fazla enerji şarj edilir (Yeşil/Sarı)
                drawGlowBeam(canvas, motX, motY, conduitMidX, conduitMidY, Color.parseColor("#76FF03"), reverse = false, wavePhase)
                drawGlowBeam(canvas, conduitMidX, conduitMidY, batX, batY, Color.parseColor("#76FF03"), reverse = false, wavePhase)
            }
            EhevMode.ENGINE_DRIVE -> {
                // ⛽ DİREKT MOTOR SÜRÜŞÜ (Otoyol Kilidi): Benzin motorundan tekerleğe doğrudan mekanik kırmızı hat
                drawGlowBeam(canvas, engX, engY, whlX, whlY, Color.parseColor("#FF5252"), reverse = false, wavePhase)
            }
            EhevMode.REGENERATION -> {
                // 🔄 REJENERATİF FRENLEME: Tekerlekten elektrik motoruna, oradan bataryaya geri şarj (Cyan)
                drawGlowBeam(canvas, whlX, whlY, motX, motY, Color.parseColor("#00E5FF"), reverse = true, wavePhase)
                drawGlowBeam(canvas, motX, motY, conduitMidX, conduitMidY, Color.parseColor("#00E5FF"), reverse = false, wavePhase)
                drawGlowBeam(canvas, conduitMidX, conduitMidY, batX, batY, Color.parseColor("#00E5FF"), reverse = false, wavePhase)
            }
            EhevMode.STOPPED -> {
                // Duruyor, hazır beklemede
            }
        }
    }

    private fun drawGlowBeam(canvas: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, color: Int, reverse: Boolean, wavePhase: Float) {
        val startX = if (reverse) x2 else x1
        val startY = if (reverse) y2 else y1
        val endX = if (reverse) x1 else x2
        val endY = if (reverse) y1 else y2

        val dx = endX - startX
        val dy = endY - startY
        val len = sqrt(dx * dx + dy * dy)
        if (len < 5) return

        val nx = dx / len
        val ny = dy / len

        // 1. Dış Neon Parlama (Glow)
        val outerGlow = Paint().apply {
            this.color = Color.argb(120, Color.red(color), Color.green(color), Color.blue(color))
            strokeWidth = 14f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            isAntiAlias = true
        }
        canvas.drawLine(startX, startY, endX, endY, outerGlow)

        // 2. İç Parlak Çekirdek Hat
        val coreBeam = Paint().apply {
            this.color = Color.argb(230, 240, 255, 255)
            strokeWidth = 4.5f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            isAntiAlias = true
        }
        canvas.drawLine(startX, startY, endX, endY, coreBeam)

        // 3. Hat Üzerinde Akan Parlak Foton Topları
        val orbCount = 3
        for (i in 0 until orbCount) {
            val progress = ((wavePhase + (i.toFloat() / orbCount)) % 1f)
            val orbDist = progress * len
            val ox = startX + nx * orbDist
            val oy = startY + ny * orbDist

            val orbPaint = Paint().apply {
                shader = RadialGradient(
                    ox, oy, 16f,
                    intArrayOf(Color.WHITE, color, Color.TRANSPARENT),
                    floatArrayOf(0.0f, 0.45f, 1.0f),
                    Shader.TileMode.CLAMP
                )
                isAntiAlias = true
            }
            canvas.drawCircle(ox, oy, 15f, orbPaint)
        }
    }

    private fun drawHudTags(canvas: Canvas, w: Float, h: Float, tel: EhevTelemetry) {
        val engX = w * 0.27f
        val engY = h * 0.38f // Motorun biraz üstünde yüzen etiket

        val motX = w * 0.22f
        val motY = h * 0.61f // Elektrik motorunun yanında (alt barda çakışmaması için hafif yukarı alındı)

        val batX = w * 0.70f
        val batY = h * 0.40f // Bataryanın üstünde

        // 1. Motor Etiketi
        val rpmText = if (tel.engineRpm > 300) "${tel.engineRpm} RPM" else "KAPALI"
        val engBorder = if (tel.engineRpm > 300) Color.parseColor("#FF7A00") else Color.parseColor("#385068")
        drawFloatingPill(canvas, engX, engY, "1.5L BENZİN MOTORU", rpmText, engBorder)

        // 2. Elektrik Motoru Etiketi
        val motState = if (tel.speedKmH > 0) "${tel.speedKmH} km/s" else "0 km/s (HAZIR)"
        val motBorder = if (tel.speedKmH > 0) Color.parseColor("#00E676") else Color.parseColor("#385068")
        drawFloatingPill(canvas, motX, motY, "ELEKTRİK MOTORU", motState, motBorder)

        // 3. Batarya Etiketi
        drawFloatingPill(canvas, batX, batY, "HİBRİT BATARYA", "%${tel.batterySocPercent} ŞARJ", Color.parseColor("#00E5FF"))
    }

    private fun drawFloatingPill(canvas: Canvas, cx: Float, cy: Float, title: String, value: String, accentColor: Int) {
        val pillW = 145f
        val pillH = 50f
        val rect = RectF(cx - pillW / 2, cy - pillH / 2, cx + pillW / 2, cy + pillH / 2)

        canvas.drawRoundRect(rect, 12f, 12f, tagBgPaint)

        tagBorderPaint.color = accentColor
        canvas.drawRoundRect(rect, 12f, 12f, tagBorderPaint)

        // Üst Başlık
        subTextPaint.textSize = 12f
        subTextPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(title, cx, cy - 6f, subTextPaint)

        // Alt Değer
        textPaint.textSize = 15f
        textPaint.color = accentColor
        textPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(value, cx, cy + 14f, textPaint)

        textPaint.textAlign = Paint.Align.LEFT
    }

    private fun drawHeader(canvas: Canvas, w: Float, h: Float, tel: EhevTelemetry, trip: TripStats) {
        val headerH = h * 0.14f

        // 1. Sol Üst: e-HYBRID Başlığı + Versiyon
        textPaint.textSize = h * 0.048f
        textPaint.color = Color.WHITE
        val titleStr = "e-HYBRID"
        canvas.drawText(titleStr, w * 0.04f, headerH * 0.50f, textPaint)
        val titleW = textPaint.measureText(titleStr)
        subTextPaint.textSize = h * 0.022f
        subTextPaint.color = Color.parseColor("#8FA8BE")
        subTextPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("v${com.murat.ehybrid.BuildConfig.VERSION_NAME}", w * 0.04f + titleW + 10f, headerH * 0.50f, subTextPaint)
        subTextPaint.textAlign = Paint.Align.CENTER

        // 2. Sol Üst Başlık Altı: Canlı OBD Bağlantı Durumu Rozeti
        drawObdStatusBadge(canvas, w, h, tel)

        // 3. Orta: 12V Akü Voltajı, Kalan Yakıt, Dış Hava / Buzlanma & Lisans Durumu
        val vText = String.format("%.2fV", tel.battery12vVoltage)
        val vColor = when {
            tel.isIceWarning -> Color.parseColor("#40C4FF")
            tel.battery12vVoltage >= 13.5f -> Color.parseColor("#00E5FF")
            tel.battery12vVoltage >= 12.3f -> Color.parseColor("#00E676")
            else -> Color.parseColor("#FF9100")
        }
        val fuelPct = tel.fuelLevelPercent ?: 65
        val fuelL = tel.fuelLevelLiters
        val ambStr = when {
            tel.ambientTempC == null -> ""
            tel.isIceWarning -> " • ❄️${tel.ambientTempC}°C"
            else -> " • ${tel.ambientTempC}°C"
        }
        subTextPaint.textSize = h * 0.028f
        subTextPaint.color = vColor
        subTextPaint.textAlign = Paint.Align.CENTER
        canvas.drawText("12V: $vText • ⛽%$fuelPct (~${String.format("%.0f", fuelL)}L)$ambStr", w * 0.50f, headerH * 0.44f, subTextPaint)

        // Alt ince satır: Buzlanma uyarısı varsa öncelikli, yoksa Anlık tüketim + Lisans
        subTextPaint.textSize = h * 0.022f
        val isPro = com.murat.ehybrid.license.LicenseManager.isPro.value
        val instStr = if (tel.instantLitersPer100Km > 0.05f) String.format("%.1f L/100", tel.instantLitersPer100Km) else "0.0 L (EV)"
        if (tel.isIceWarning) {
            subTextPaint.color = Color.parseColor("#40C4FF")
            canvas.drawText("❄️ GİZLİ BUZLANMA RİSKİ (${tel.ambientTempC}°C)", w * 0.50f, headerH * 0.82f, subTextPaint)
        } else if (isPro) {
            subTextPaint.color = Color.parseColor("#00E676")
            canvas.drawText("Anlık: $instStr  •  PRO", w * 0.50f, headerH * 0.82f, subTextPaint)
        } else {
            val remTrips = com.murat.ehybrid.license.LicenseManager.remainingDemoTrips
            val remSeconds = (com.murat.ehybrid.license.LicenseManager.MAX_DEMO_TRIP_DURATION_SECONDS - trip.totalTimeSeconds).coerceAtLeast(0)
            val remMins = remSeconds / 60
            subTextPaint.color = Color.parseColor("#FFD180")
            canvas.drawText("Anlık: $instStr  •  DEMO ($remTrips/$remMins dk)", w * 0.50f, headerH * 0.82f, subTextPaint)
        }

        textPaint.textAlign = Paint.Align.LEFT

        // 4. Sağ Üst / Orta-Sağ: Aktif Sürüş Modu Rozeti
        val modeText = when (tel.mode) {
            EhevMode.EV_DRIVE -> "⚡ SAF ELEKTRİK (EV)"
            EhevMode.HYBRID_DRIVE -> "🔋 HİBRİT SÜRÜŞ"
            EhevMode.ENGINE_DRIVE -> "⛽ MOTOR SÜRÜŞÜ"
            EhevMode.REGENERATION -> "🔄 ŞARJ OLUYOR"
            EhevMode.STOPPED -> "HAZIR (BEKLEMEDE)"
        }
        val modeColor = tel.mode.colorHex.toInt()
        val badgeW = w * 0.28f
        val badgeH = headerH * 0.50f
        val badgeL = w * 0.68f
        val badgeT = headerH * 0.18f

        val badgePaint = Paint().apply {
            this.color = Color.argb(195, 8, 22, 32)
            style = Paint.Style.FILL
            isAntiAlias = true
        }
        val badgeBorder = Paint().apply {
            this.color = modeColor
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            isAntiAlias = true
        }
        val rect = RectF(badgeL, badgeT, badgeL + badgeW, badgeT + badgeH)
        canvas.drawRoundRect(rect, 12f, 12f, badgePaint)
        canvas.drawRoundRect(rect, 12f, 12f, badgeBorder)

        textPaint.textSize = h * 0.030f
        textPaint.color = modeColor
        textPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(modeText, badgeL + badgeW / 2, badgeT + badgeH * 0.68f, textPaint)
        textPaint.textAlign = Paint.Align.LEFT
    }

    /**
     * Ekranda net olarak görünen OBD Bağlantı Durumu Rozeti
     */
    private fun drawObdStatusBadge(canvas: Canvas, w: Float, h: Float, tel: EhevTelemetry) {
        val badgeX = w * 0.04f
        val badgeY = h * 0.088f
        val badgeW = w * 0.32f
        val badgeH = h * 0.045f

        val (statusText, statusColor) = when (tel.obdStatus) {
            ObdConnectionStatus.CONNECTED -> "● OBD BAĞLANTISI YAPILDI" to Color.parseColor("#00E676")
            ObdConnectionStatus.CONNECTING -> "○ OBD ARANIYOR & BAĞLANILIYOR..." to Color.parseColor("#FFD600")
            ObdConnectionStatus.SIMULATION -> "★ TEST / SİMÜLASYON MODU" to Color.parseColor("#00E5FF")
            ObdConnectionStatus.DISCONNECTED -> "✕ OBD BAĞLANTISI YOK" to Color.parseColor("#FF5252")
        }

        val rect = RectF(badgeX, badgeY, badgeX + badgeW, badgeY + badgeH)
        val bgPaint = Paint().apply {
            color = Color.argb(210, 6, 18, 26)
            style = Paint.Style.FILL
            isAntiAlias = true
        }
        val borderPaint = Paint().apply {
            color = statusColor
            style = Paint.Style.STROKE
            strokeWidth = 2f
            isAntiAlias = true
        }
        canvas.drawRoundRect(rect, 8f, 8f, bgPaint)
        canvas.drawRoundRect(rect, 8f, 8f, borderPaint)

        textPaint.textSize = h * 0.024f
        textPaint.color = statusColor
        textPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(statusText, badgeX + badgeW / 2, badgeY + badgeH * 0.70f, textPaint)
        textPaint.textAlign = Paint.Align.LEFT
    }

    /**
     * Güvenli Bölgede (Android Auto alt taskbar'ının üzerinde) Canlı Yüzde Dağılım Çubuğu
     */
    private fun drawBottomBar(canvas: Canvas, w: Float, h: Float, tel: EhevTelemetry, trip: TripStats) {
        // Android Auto sistem çubuğu h*0.84'te başlar. Ön tekerlekten kurtulup tam taskbar üstüne oturması için h*0.745'e indirildi!
        val bottomY = h * 0.745f
        val btnH = h * 0.082f

        val barL = w * 0.04f
        val barW = w * 0.92f
        val barRect = RectF(barL, bottomY, barL + barW, bottomY + btnH)

        val barBg = Paint().apply {
            this.color = Color.argb(210, 8, 22, 32)
            style = Paint.Style.FILL
            isAntiAlias = true
        }
        val barBorder = Paint().apply {
            this.color = Color.argb(160, 56, 88, 118)
            style = Paint.Style.STROKE
            strokeWidth = 2.2f
            isAntiAlias = true
        }
        canvas.drawRoundRect(barRect, 14f, 14f, barBg)
        canvas.drawRoundRect(barRect, 14f, 14f, barBorder)

        val kmStr = String.format("%.1f km", trip.totalDistanceKm)
        val mins = trip.totalTimeSeconds / 60
        val timeStr = if (mins >= 60) "${mins / 60} sa ${mins % 60} dk" else "$mins dk"
        val fuelPct = tel.fuelLevelPercent ?: 65

        textPaint.textSize = h * 0.030f
        textPaint.color = Color.WHITE
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("Toplam: $kmStr ($timeStr)  •  ⛽ %$fuelPct", barL + 16f, bottomY + btnH * 0.42f, textPaint)

        // Canlı Dağılım Yüzdeleri
        val evP = trip.evPercent
        val hybP = trip.hybridPercent
        val engP = trip.enginePercent

        val badgeX = barL + w * 0.35f
        textPaint.color = Color.parseColor("#00E676")
        canvas.drawText("⚡ %$evP EV", badgeX, bottomY + btnH * 0.42f, textPaint)

        textPaint.color = Color.parseColor("#FF9100")
        canvas.drawText("🔋 %$hybP Hibrit", badgeX + w * 0.18f, bottomY + btnH * 0.42f, textPaint)

        textPaint.color = Color.parseColor("#FF5252")
        canvas.drawText("⛽ %$engP Benzin", badgeX + w * 0.36f, bottomY + btnH * 0.42f, textPaint)

        // İnce 3 Renkli Dağılım Progress Çizgisi
        val segY = bottomY + btnH * 0.70f
        val segH = 6f
        val segTotalW = barW - 36f
        val segStartX = barL + 18f

        val evW = (evP / 100f) * segTotalW
        val hybW = (hybP / 100f) * segTotalW
        val engW = segTotalW - evW - hybW

        val segPaint = Paint().apply { isAntiAlias = true }

        // EV Segmenti
        if (evW > 0) {
            segPaint.color = Color.parseColor("#00E676")
            canvas.drawRect(segStartX, segY, segStartX + evW, segY + segH, segPaint)
        }
        // Hibrit Segmenti
        if (hybW > 0) {
            segPaint.color = Color.parseColor("#FF9100")
            canvas.drawRect(segStartX + evW, segY, segStartX + evW + hybW, segY + segH, segPaint)
        }
        // Benzin Motoru Segmenti
        if (engW > 0) {
            segPaint.color = Color.parseColor("#FF5252")
            canvas.drawRect(segStartX + evW + hybW, segY, segStartX + segTotalW, segY + segH, segPaint)
        }
    }

    /**
     * Demo Süresi Dolduğunda Android Auto Ekranında Gösterilen Şık Kilit Ekranı
     */
    private fun drawDemoExpiredOverlay(canvas: Canvas, w: Float, h: Float) {
        // Karartma Zemin
        canvas.drawColor(Color.argb(246, 10, 18, 28))

        val cardW = w * 0.78f
        val cardH = h * 0.68f
        val cardL = (w - cardW) / 2
        val cardT = (h - cardH) / 2
        val cardRect = RectF(cardL, cardT, cardL + cardW, cardT + cardH)

        val cardBg = Paint().apply {
            color = Color.argb(245, 16, 28, 42)
            style = Paint.Style.FILL
            isAntiAlias = true
        }
        val cardBorder = Paint().apply {
            color = Color.parseColor("#FF9100")
            style = Paint.Style.STROKE
            strokeWidth = 3f
            isAntiAlias = true
        }
        canvas.drawRoundRect(cardRect, 20f, 20f, cardBg)
        canvas.drawRoundRect(cardRect, 20f, 20f, cardBorder)

        // Başlık
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = h * 0.056f
        textPaint.color = Color.parseColor("#FF9100")
        canvas.drawText("🔒 DEMO SÜRÜMÜ TAMAMLANDI", w / 2, cardT + cardH * 0.22f, textPaint)

        // Açıklama Metinleri
        subTextPaint.textAlign = Paint.Align.CENTER
        subTextPaint.textSize = h * 0.034f
        subTextPaint.color = Color.WHITE
        canvas.drawText("3 deneme sürüşü veya 20 dk sürüş limitiniz dolmuştur.", w / 2, cardT + cardH * 0.36f, subTextPaint)

        subTextPaint.textSize = h * 0.030f
        subTextPaint.color = Color.parseColor("#9CB6CC")
        canvas.drawText("Tam sürüme geçmek ve lisans anahtarı almak için:", w / 2, cardT + cardH * 0.46f, subTextPaint)
        canvas.drawText("Lütfen telefonunuzdan 'e-Hybrid Monitör' uygulamasını açınız.", w / 2, cardT + cardH * 0.54f, subTextPaint)

        // Cihaz Kodu Rozeti
        val devId = com.murat.ehybrid.license.LicenseManager.getDeviceId()
        val pillW = w * 0.48f
        val pillH = cardH * 0.18f
        val pillL = (w - pillW) / 2
        val pillT = cardT + cardH * 0.64f
        val pillRect = RectF(pillL, pillT, pillL + pillW, pillT + pillH)

        val pillBg = Paint().apply {
            color = Color.argb(220, 8, 18, 28)
            style = Paint.Style.FILL
            isAntiAlias = true
        }
        val pillBorder = Paint().apply {
            color = Color.parseColor("#00E5FF")
            style = Paint.Style.STROKE
            strokeWidth = 2f
            isAntiAlias = true
        }
        canvas.drawRoundRect(pillRect, 12f, 12f, pillBg)
        canvas.drawRoundRect(pillRect, 12f, 12f, pillBorder)

        textPaint.textSize = h * 0.036f
        textPaint.color = Color.parseColor("#00E5FF")
        canvas.drawText("Cihaz Kodunuz: $devId", w / 2, pillT + pillH * 0.62f, textPaint)

        // Dipnot
        subTextPaint.textSize = h * 0.024f
        subTextPaint.color = Color.parseColor("#6D87A0")
        canvas.drawText("WhatsApp üzerinden lisans anahtarınızı hemen alabilirsiniz.", w / 2, cardT + cardH * 0.92f, subTextPaint)

        textPaint.textAlign = Paint.Align.LEFT
        subTextPaint.textAlign = Paint.Align.LEFT
    }
}
