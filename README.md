# e-Hybrid Enerji Monitörü & Telemetri - Pro Sürüm (Android Auto)

[![Release](https://img.shields.io/badge/Release-v1.2.4-success)](https://github.com/mgkmgk/eHybrid-Monitor-Pro/releases/latest)

![e-Hybrid Monitör Pro v1.2.4](docs/preview_v1.2.4.jpg)

Çift motorlu (e-CVT / seri-paralel) akıllı hibrit SUV ve binek araçlar için özel olarak geliştirilmiş; **Android Auto** ve cep telefonunda canlı 3D enerji akış animasyonu, gerçek anlık/ortalama yakıt tüketimi, yakıt kalitesi (LTFT) takibi, dış sıcaklık / kara buzlanma ikazı, eko-sürüş puanı (0–100), 15 km/s sesli kapı kilidi uyarısı ve batarya sağlığını gösteren gelişmiş araç telemetri uygulamasıdır. Standart Bluetooth OBD-2 adaptörleri (Vgate, ELM327 vb.) ile çalışır.

---

## 📥 Hazır APK İndir (v1.2.4)

- 📲 **[eHybrid_Monitor_Pro_v1.2.4.apk İndir (GitHub Repo)](https://github.com/mgkmgk/eHybrid-Monitor-Pro/raw/main/release/eHybrid_Monitor_Pro_v1.2.4.apk)**
- 🏷️ **[GitHub Releases Sayfasından İndir (v1.2.4)](https://github.com/mgkmgk/eHybrid-Monitor-Pro/releases/latest)**

---

## 🆕 v1.2.4 Yenilikleri

- **⛽ Gerçek Anlık & Ortalama Yakıt Tüketimi (`L/100km`):** Aracın canlı OBD-2 sensörlerinden (`010B` MAP, `0104` Motor Yükü, `010C` RPM) gerçek anlık ve sürüş ortalaması yakıt tüketimi hesaplanır; Android Auto üst barında ve telefon kartında canlı gösterilir.
- **🧪 Yakıt Kalitesi & Motor Sağlığı İzleyici (`STFT 0106` / `LTFT 0107`):** Uzun vadeli yakıt düzeltme oranı sürekli izlenir; `±%12` üzerindeki anormal sapmalarda (kalitesiz yakıt veya karışım sorunu) Türkçe sesli ikaz verir.
- **🏆 Canlı Eko-Sürüş Puanı (`0–100`):** Gaz pedalı pozisyonu (`0111` ani dip gaz olayları), saf elektrik (EV) oranı ve rejenerasyon enerjisiyle canlı eko puan hesaplanır ve sürüş karnesine işlenir.
- **🔒 15 km/s Sesli Kapı Kilidi Hatırlatıcısı:** Hızınız ilk kez `15 km/s`'ye ulaştığında sürüş başına 1 kez Türkçe sesli hatırlatma yapar (*"Kapıları kilitlemeyi unutmayın."*). Ana ekrandan **Sesli Sürüş Asistanı** tek tuşla açılıp kapatılabilir.
- **❄️ Dış Sıcaklık & Kara Buzlanma Uyarısı (`PID 0146`):** Dış hava sıcaklığı Android Auto üst barında canlı görünür; `3°C` ve altında buz mavisi **BUZLANMA RİSKİ** uyarısı ve sesli ikaz devreye girer.

| Gerçek Tüketim, Yakıt Kalitesi & Eko Puan | Türkçe Sesli Asistan (Kilit & Buzlanma) |
| :---: | :---: |
| ![Tüketim ve Eko Puan](docs/preview_eco_fuel.jpg) | ![Sesli Asistan ve Buzlanma](docs/preview_voice_safety.jpg) |

---

## 🌟 Pro Sürüm Özellikleri

- **Cihaz Donanımına Kilitli Güvenli Lisanslama:**
  - Telefona özel benzersiz donanım kimliği (`HYB-XXXX-XXXX`).
  - **Dene ve Satın Al (Demo Modu):** İlk 3 test sürüşü veya sürüş başı 20 dakika boyunca tamamen serbest ve kısıtlamasız deneme imkanı. Süre dolduğunda şık bir kilit ekranı devreye girer.
  - Tek tıkla WhatsApp üzerinden lisans isteme butonu.
  - Kriptografik anahtar doğrulama (şifre başka telefona kopyalanamaz, korsan dağıtılamaz).
- **Sinematik 3D SUV Gövde ve Canlı Enerji Akışı:**
  - Hibrit batarya gücü, seri hibrit şarj jeneratörü, direkt motor otoyol debriyajı (lock-up) ve rejeneratif frenleme akışlarını canlı foton animasyonlarıyla çizer.
  - Görsel üzerinde hiçbir marka veya ticari logo bulunmaz; modern bir hibrit SUV silüetine sahiptir.
- **Sürüş Sonu Detaylı Özet Kartı (Pop-up):**
  - "Sürüşü Bitir" butonu ile yapılan toplam km, süre, ortalama/maksimum hız, %EV, %Hibrit, %Motor dağılımı, elektrikli verimlilik skoru ve 12V akü durumu ekrana gelir.
  - "Yeni Sürüş Başlat" butonu ile tek tıkla rota sıfırlama.
- **Kontak Kapanması / Otomatik Kayıt Güvencesi:**
  - Butona basmayı unutsanız bile araç kontağı kapandığında veya OBD bağlantısı koptuğunda sürüş verileri asla kaybolmaz, son 10 sürüş günlüğüne otomatik işlenir.
- **Android Auto Uyumlu Optimize Alt Bar:**
  - Bilgi kutusu ve 3 renkli sürüş dağılım çizgisi, aracın ön tekerlek görselini kapatmayacak ve Android Auto alt sistem çubuğunun tam üstüne oturacak şekilde konumlandırılmıştır.
- **12V Akü & Park Tüketim Takibi:**
  - Akünün şarj durumu ve gece park halindeki voltaj düşüşünü takip ederek akü bitme sürprizlerini önler.
- **Son 10 Sürüş Günlüğü:**
  - Geçmiş sürüşlerinizi tarih, km, süre ve hibrit dağılım yüzdeleriyle saklar.
- **Test & Simülasyon Modu:**
  - Araca bağlı değilken evde deneme yapabilmeniz için gerçekçi hızlanma ve mod geçişi simülatörü.

---

## 🔑 Lisans Üretici Aracı (Dağıtıcı İçin)

Proje içerisinde yer alan `tools/Hybrid_Lisans_Uretici.html` dosyasını bilgisayarınızda veya telefonunuzda açarak; müşterinin gönderdiği Cihaz Kodunu girip saniyeler içinde 6 haneli aktivasyon şifresini üretebilirsiniz.

---

## 📱 Desteklenen OBD-2 Cihazları

- Vgate (iCar Pro Bluetooth, vLinker serisi)
- Standart ELM327 Bluetooth v1.5 / v2.1 adaptörleri
- Konnwei (KW902, KW903)
- Veepeak & Viecar Bluetooth adaptörleri

---

## 🛠️ Kaynak Koddan Derleme

1. Projeyi klonlayın:
   ```bash
   git clone https://github.com/mgkmgk/eHybrid-Monitor-Pro.git
   cd eHybrid-Monitor-Pro
   ```
2. **Android Studio Ladybug (2024.2+)** ve JDK 21 ile açın.
3. Terminalden derlemek için:
   ```bash
   ./gradlew assembleDebug
   ```
   Üretilen APK konumu:
   `app/build/outputs/apk/debug/app-debug.apk`

---

## 📄 Kullanıcı Kurulum Kılavuzu

Müşterilerinize iletebileceğiniz detaylı kurulum rehberi PDF olarak `docs/eHybrid_Kurulum_Rehberi.pdf` dosyasında yer almaktadır.
