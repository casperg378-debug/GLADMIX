# GLADMIX MOBILE v0.3.0 (Android Studio / GitHub Actions)

Digital audio mixer Android yang berfokus pada **Vocal (CH 1)** dan **Musik YouTube (CH 2)** dengan efek **Reverb**, **Delay**, dan **Harmony** real-time, menggunakan tampilan konsol *dark slate-blue* lengkap dengan animasi pembuka `GLADMIX MOBILE`.

## Fitur Utama v0.3.0
- **Tanpa Channel Instrumen**: Hanya `CH 1 (VOCAL)`, `CH 2 (YOUTUBE)`, dan `MASTER L/R`.
- **Vocal DSP Real-Time**: `HPF 85 Hz` → 3-Band Biquad EQ → Smooth Noise Gate → Vocal Compressor (dengan readout GR dB).
- **Efek Vocal Harmony Real-Time (`VocalHarmony`)**: Dual-grain Hann-window pitch shifter tanpa alokasi memori di audio thread (`+3rd`, `-3rd`, `+5th`, `OCT+`, `DUO`).
- **Stereo Schroeder Reverb & Feedback-Safe Delay/Echo**.
- **YouTube Music Source**: Pemutar YouTube tertanam (`WebView` + IFrame API) yang tersinkronisasi langsung dengan fader & tombol Mute/Solo pada `CH 2 (YOUTUBE)`.
- **Stabilitas Android**: Deteksi sample rate adaptif (48 kHz / 44.1 kHz), fallback input mikrofon (`UNPROCESSED` → `VOICE_RECOGNITION` → `MIC`), USB Audio routing (`setPreferredDevice`), dan soft limiter (`tanh`).

## Build APK Otomatis (GitHub Actions)
1. Push seluruh isi folder ini (termasuk folder `.github/workflows/build-apk.yml`) ke repositori GitHub Anda.
2. Buka tab **Actions** → jalankan **Build GLADMIX APK**.
3. Unduh artefak **`GLADMIX-v0.3.0-debug-apk`**, ekstrak, dan install `app-debug.apk` di perangkat Android Anda.
