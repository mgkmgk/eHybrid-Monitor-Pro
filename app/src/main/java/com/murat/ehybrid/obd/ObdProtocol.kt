package com.murat.ehybrid.obd

object ObdProtocol {

    /**
     * RPM (Motor Devri) Parsing
     * Komut: 010C\r
     * Yanıt Örneği: 41 0C 1A F8  -> ((0x1A * 256) + 0xF8) / 4 = 1726 RPM
     */
    fun parseRpm(response: String): Int? {
        val clean = cleanResponse(response)
        val match = Regex("410C([0-9A-Fa-f]{4})").find(clean) ?: return null
        val hex = match.groupValues[1]
        val a = hex.substring(0, 2).toIntOrNull(16) ?: return null
        val b = hex.substring(2, 4).toIntOrNull(16) ?: return null
        return ((a * 256) + b) / 4
    }

    /**
     * Hız (Vehicle Speed) Parsing
     * Komut: 010D\r
     * Yanıt Örneği: 41 0D 32 -> 0x32 = 50 km/s
     */
    fun parseSpeed(response: String): Int? {
        val clean = cleanResponse(response)
        val match = Regex("410D([0-9A-Fa-f]{2})").find(clean) ?: return null
        val hex = match.groupValues[1]
        return hex.toIntOrNull(16)
    }

    /**
     * Motor Harareti (Coolant Temp) Parsing
     * Komut: 0105\r
     * Yanıt Örneği: 41 05 7D -> 0x7D (125) - 40 = 85 °C
     */
    fun parseCoolantTemp(response: String): Int? {
        val clean = cleanResponse(response)
        val match = Regex("4105([0-9A-Fa-f]{2})").find(clean) ?: return null
        val hex = match.groupValues[1]
        val a = hex.toIntOrNull(16) ?: return null
        return a - 40
    }

    /**
     * Hibrit Batarya Kalan Şarj (SOC - State of Charge) Parsing
     * Standart PID: 015B\r
     * Yanıt Örneği: 41 5B 96 -> 0x96 (150) * 100 / 255 = %58
     */
    fun parseBatterySoc(response: String): Int? {
        val clean = cleanResponse(response)
        val match = Regex("415B([0-9A-Fa-f]{2})").find(clean) ?: return null
        val hex = match.groupValues[1]
        val a = hex.toIntOrNull(16) ?: return null
        return ((a * 100) / 255).coerceIn(10, 100)
    }

    /**
     * e-Hybrid Mode 22 BMS (Battery Management System) Parsing
     */
    fun parseHybridBmsSoc(response: String): Int? {
        val clean = cleanResponse(response)
        val match = Regex("622002([0-9A-Fa-f]{2})").find(clean) ?: return null
        val hex = match.groupValues[1]
        val a = hex.toIntOrNull(16) ?: return null
        return ((a * 100) / 255).coerceIn(10, 100)
    }

    /**
     * Yakıt Deposu Seviyesi (Fuel Tank Level Input) Parsing — Yüksek Hassasiyetli (255 adım)
     * Komut: 012F\r
     * Yanıt Örneği: 41 2F 96 -> 0x96 (150) * 100f / 255f = %58.82
     */
    fun parseFuelLevelExact(response: String): Float? {
        val clean = cleanResponse(response)
        val match = Regex("412F([0-9A-Fa-f]{2})").find(clean) ?: return null
        val hex = match.groupValues[1]
        val a = hex.toIntOrNull(16) ?: return null
        return ((a * 100.0f) / 255.0f).coerceIn(0f, 100f)
    }

    fun parseFuelLevel(response: String): Int? {
        return parseFuelLevelExact(response)?.toInt()
    }

    /**
     * 12V Akü Voltajı (ELM327 Doğrudan Voltaj Okuma: AT RV\r)
     * Yanıt Örneği: "12.6V" veya "14.2V"
     */
    fun parseVoltage(response: String): Float? {
        val clean = cleanResponse(response)
        val match = Regex("([0-9]+\\.[0-9]+)").find(clean) ?: return null
        return match.groupValues[1].toFloatOrNull()
    }

    /**
     * OBD-II Standart Kontrol Modülü Voltajı (0142\r)
     */
    fun parseControlModuleVoltage(response: String): Float? {
        val clean = cleanResponse(response)
        val match = Regex("4142([0-9A-Fa-f]{4})").find(clean) ?: return null
        val hex = match.groupValues[1]
        val a = hex.substring(0, 2).toIntOrNull(16) ?: return null
        val b = hex.substring(2, 4).toIntOrNull(16) ?: return null
        return ((a * 256) + b) / 1000f
    }

    /**
     * Motor Yükü (Calculated Engine Load - PID 0104) -> %0..100
     */
    fun parseEngineLoad(response: String): Int? {
        val clean = cleanResponse(response)
        val match = Regex("4104([0-9A-Fa-f]{2})").find(clean) ?: return null
        val a = match.groupValues[1].toIntOrNull(16) ?: return null
        return ((a * 100) / 255).coerceIn(0, 100)
    }

    /**
     * Emme Manifoldu Basıncı (Intake MAP - PID 010B) -> kPa (0..255)
     */
    fun parseMapKpa(response: String): Int? {
        val clean = cleanResponse(response)
        val match = Regex("410B([0-9A-Fa-f]{2})").find(clean) ?: return null
        return match.groupValues[1].toIntOrNull(16)
    }

    /**
     * Gaz Kelebeği Pozisyonu (Throttle Position - PID 0111) -> %0..100
     */
    fun parseThrottlePos(response: String): Int? {
        val clean = cleanResponse(response)
        val match = Regex("4111([0-9A-Fa-f]{2})").find(clean) ?: return null
        val a = match.groupValues[1].toIntOrNull(16) ?: return null
        return ((a * 100) / 255).coerceIn(0, 100)
    }

    /**
     * Kısa (0106) / Uzun (0107) Vadeli Yakıt Düzeltme (STFT / LTFT)
     */
    fun parseFuelTrim(response: String, pidHex: String): Float? {
        val clean = cleanResponse(response)
        val match = Regex("41${pidHex.uppercase()}([0-9A-Fa-f]{2})").find(clean) ?: return null
        val a = match.groupValues[1].toIntOrNull(16) ?: return null
        return (((a - 128) * 100.0f) / 128.0f).coerceIn(-50f, 50f)
    }

    /**
     * Dış Ortam Hava Sıcaklığı (Ambient Air Temp - PID 0146) -> °C
     */
    fun parseAmbientTemp(response: String): Int? {
        val clean = cleanResponse(response)
        val match = Regex("4146([0-9A-Fa-f]{2})").find(clean) ?: return null
        val a = match.groupValues[1].toIntOrNull(16) ?: return null
        val c = a - 40
        return if (c in -40..70) c else null
    }

    private fun cleanResponse(raw: String): String {
        return raw.replace(" ", "")
            .replace("\r", "")
            .replace("\n", "")
            .replace(">", "")
            .trim()
    }
}
