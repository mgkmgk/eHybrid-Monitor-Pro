# Honda e:HEV Enerji Monitörü & Telemetri - Pro Sürüm (Android Auto)

**Honda e:HEV hibrit araçlar** (2021–2025 HR-V, Civic, Jazz, ZR-V, CR-V) için özel olarak geliştirilmiş; **Android Auto** ve cep telefonunda canlı 3D enerji akış animasyonu, sürüş modları dağılımı ve batarya sağlığını gösteren gelişmiş araç telemetri uygulamasıdır. Standart Bluetooth OBD-2 adaptörleri (Vgate, ELM327 vb.) ile çalışır.

---

## 🌟 Pro Sürüm Özellikleri

- **Cihaz Donanımına Kilitli Güvenli Lisanslama:**
  - Telefona özel benzersiz donanım kimliği (`HRV-XXXX-XXXX`).
  - **Dene ve Satın Al (Demo Modu):** İlk 3 test sürüşü veya sürüş başı 20 dakika boyunca tamamen serbest ve kısıtlamasız deneme imkanı. Süre dolduğunda şık bir kilit ekranı devreye girer.
  - Tek tıkla WhatsApp üzerinden lisans isteme butonu.
  - Kriptografik anahtar doğrulama (şifre başka telefona kopyalanamaz, korsan dağıtılamaz).
- **Sinematik 3D Gövde ve Canlı Enerji Akışı:**
  - Batarya gücü, seri hibrit şarj jeneratörü, direkt motor otoyol debriyajı (lock-up) ve rejeneratif frenleme akışlarını canlı foton animasyonlarıyla çizer.
- **Sürüş Sonu Detaylı Özet Kartı (Pop-up):**
  - "Sürüşü Bitir" butonu ile yapılan toplam km, süre, ortalama/maksimum hız, %EV, %Hibrit, %Motor dağılımı, elektrikli verimlilik skoru ve 12V akü durumu ekrana gelir.
  - "Yeni Sürüş Başlat" butonu ile tek tıkla rota sıfırlama.
- **Kontak Kapanması / Otomatik Kayıt Güvencesi:**
  - Butona basmayı unutsanız bile araç kontağı kapandığında veya OBD bağlantısı koptuğunda sürüş verileri asla kaybolmaz, son 10 sürüş günlüğüne otomatik işlenir.
- **Honda CONNECT Ekranına Özel Optimize Alt Bar:**
  - Bilgi kutusu ve 3 renkli sürüş dağılım çizgisi, aracın ön tekerlek görselini kapatmayacak ve Android Auto alt çubuğunun tam üstüne oturacak şekilde hizalanmıştır.
- **12V Akü & Park Tüketim Takibi:**
  - Akünün şarj durumu ve gece park halindeki voltaj düşüşünü takip ederek akü bitme sürprizlerini önler.
- **Son 10 Sürüş Günlüğü:**
  - Geçmiş sürüşlerinizi tarih, km, süre ve hibrit dağılım yüzdeleriyle saklar.
- **Test & Simülasyon Modu:**
  - Araca bağlı değilken evde deneme yapabilmeniz için gerçekçi hızlanma ve mod geçişi simülatörü.

---

## 🔑 Lisans Üretici Aracı (Dağıtıcı İçin)

Proje içerisinde yer alan `tools/Honda_Lisans_Uretici.html` dosyasını bilgisayarınızda veya telefonunuzda açarak; müşterinin gönderdiği Cihaz Kodunu girip saniyeler içinde 6 haneli aktivasyon şifresini üretebilirsiniz.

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
   git clone https://github.com/mgkmgk/HondaEhev-Pro.git
   cd HondaEhev-Pro
   ```
2. **Android Studio Ladybug (2024.2+)** ve JDK 21 ile açın.
3. Terminalden derlemek için:
   ```bash
   ./gradlew assembleDebug
   ```
   Üretilen APK konumu:
   `app/build/outputs/apk/debug/app-debug.apk`

---

## ⚠️ Yasal Uyarı

Bu yazılım bağımsız bir geliştirme projesidir. Honda Motor Co., Ltd. veya bağlı kuruluşları ile resmi bir ortaklığı, sponsorluğu veya bağı bulunmamaktadır. Tüm marka ve model isimleri yalnızca donanım ve araç uyumluluğunu belirtmek amacıyla adil kullanım kapsamında kullanılmıştır.
