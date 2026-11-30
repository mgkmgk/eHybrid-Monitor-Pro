# Honda e:HEV Energy Monitor & Telemetry - Pro Edition (Android Auto)

An advanced real-time vehicle telemetry and 3D animated energy flow monitor designed for **Honda e:HEV hybrid vehicles** (2021–2025 HR-V, Civic, Jazz, ZR-V, CR-V), running natively on **Android Auto** and mobile devices via standard Bluetooth OBD-2 adapters (Vgate, ELM327).

---

## 🌟 Pro Edition Features

- **Hardware-Locked Commercial Licensing:**
  - Device-specific hardware ID generation (`HRV-XXXX-XXXX`).
  - Built-in **Try-Before-You-Buy Demo Mode:** 3 full test drives (up to 20 minutes per drive) with automatic lock overlay upon expiration.
  - One-tap WhatsApp request button for instant license procurement.
  - Offline cryptographic key verification (cannot be shared or pirated across devices).
- **Cinematic 3D Cutaway Display:** Real-time energy flow animations depicting battery power, series hybrid generation, direct engine lock-up clutch drive, and regenerative braking.
- **Trip Finished Summary Pop-up:**
  - Interactive "Sürüşü Bitir" action strip button displaying comprehensive trip analytics (% EV, % Hybrid, % Engine drive, average & maximum speed, efficiency score, and 12V battery health).
  - "Yeni Sürüş Başlat" one-tap trip reset.
- **Fail-Safe Trip Auto-Saving:**
  - Automatic trip logging upon car ignition off or Bluetooth OBD disconnect, ensuring zero lost telemetry.
- **Optimized UI Coordinates:**
  - Bottom driving distribution bar carefully positioned above Android Auto taskbar without obscuring the vehicle front wheels.
- **12V Auxiliary Battery Health Guard:** Continuous monitoring of 12V battery voltage with overnight park drain calculations.
- **10-Trip Persistent History Log:** Stores and displays metrics for your last 10 driving sessions.
- **Simulation / Demo Mode:** Built-in test drive simulator for home testing without needing a vehicle connection.

---

## 🔑 License Generator Tool

Includes an offline single-file HTML generator (`Honda_Lisans_Uretici.html`) for the distributor to generate 6-digit cryptographic activation keys from buyer device IDs in seconds.

---

## Architecture & Tech Stack

- **Platform:** Android Auto (Car App Library) & Mobile
- **Language:** Kotlin 2.0+
- **UI:** Jetpack Compose (Mobile) & SurfaceRenderer Canvas (Android Auto)
- **OBD-2 Communication:** Bluetooth SPP / RFCOMM with standard SAE J1979 PIDs & Honda Mode 22 BMS monitoring
- **Async & Reactive Flow:** Kotlin Coroutines & StateFlow

---

## Supported OBD-2 Adapters

- Vgate (iCar Pro, vLinker series)
- Standard ELM327 Bluetooth v1.5 / v2.1 adapters
- Konnwei (KW902, KW903)
- Veepeak & Viecar Bluetooth adapters

---

## Building from Source

1. Clone this repository:
   ```bash
   git clone https://github.com/<your-username>/HondaEhev.git
   cd HondaEhev
   ```
2. Open in **Android Studio Ladybug (2024.2+)** with JDK 21.
3. Build debug APK using command line:
   ```bash
   ./gradlew assembleDebug
   ```
   The compiled APK will be located at:
   `app/build/outputs/apk/debug/app-debug.apk`

---

## Disclaimer

This software is an independent open-source project. It is not affiliated with, endorsed by, or sponsored by Honda Motor Co., Ltd. All vehicle brand names and model references are used solely for compatibility identification under fair use.
