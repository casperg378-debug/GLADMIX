# GLADMIX MOBILE v1.1.0 (Android Studio / GitHub Actions)

Digital audio mixer Android untuk **Vocal (CH 1)**, **Musik YouTube / Lokal MP3-WAV (CH 2)**, dan **FX Bus** dengan mesin DSP & EQ Native C++17 real-time, Smart Stereo Vocal Harmony, dan tampilan konsol *dark slate-blue*.

## Pembaruan Utama v1.1.0
- **Mesin DSP C++17 Disempurnakan**:
  - **Pre-fader Signal Flow** (menggeser fader vokal tidak mengubah threshold Gate, De-Esser, dan Compressor).
  - **DC Blocker (~20 Hz)** & **Anti-Zipper Parameter Smoothing** (menggeser node/slider EQ bebas bunyi kretek/klik).
  - **Noise Gate dengan Hysteresis & Hold Timer** (menghilangkan *chattering* pada mikrofon sensitif).
  - **Complementary Split-Band De-Esser** (meredam sibilansi "s/sh/t" tanpa membuat vokal mendem).
  - **Soft-Knee Vocal Compressor (6 dB knee)** dengan **pembacaan GR dB & Gate LED aktif langsung di mode Native C++**.
  - **Real 7-Band RTA Spectrum Analyzer** langsung dari filterbank C++ di belakang kurva EQ.
  - **Transparent Soft Limiter** (menggantikan *double-tanh* agar vokal tetap dinamis dan bersih).
- **EQ 7-Band RBJ Akurat + 36 Preset EQ Baru**:
  - Kurva `ParametricEqView` sekarang menghitung respons magnitudo **biquad RBJ asli** + kontrol **Q factor** per band.
  - **16 Preset EQ Vokal**: `FLAT`, `CLARITY`, `WARM`, `AIR+`, `BROADCAST`, `KARAOKE`, `POP LEAD`, `BALLAD`, `DANGDUT`, `KOPLO`, `ROCK GRIT`, `RAP / HIP`, `FEMALE`, `MALE`, `ACOUSTIC`, `TELEPHONE`.
  - **20 Preset EQ Musik**: `FLAT`, `POP`, `ROCK`, `DANGDUT`, `KOPLO`, `BASS+`, `KARAOKE`, `VOCAL CUT`, `ACOUSTIC`, `JAZZ`, `R&B`, `HIP-HOP`, `EDM`, `CLASSIC`, `BALLAD`, `REGGAE`, `HALL`, `TREBLE+`, `LO-FI`, `NIGHT`.
  - **Music Stereo DSP**: Tambahan **Karaoke Vocal Cut (M/S dengan bass preserve)**, **Sub-Bass Punch (72 Hz)**, dan **Stereo Width**.
- **Smart Stereo Vocal Harmony (Native C++17)**:
  - **4-point Cubic Hermite (Catmull-Rom) Interpolation** untuk suara jauh lebih halus dan natural.
  - **9 Mode Harmony**: `+3rd`, `-3rd`, `+5th`, `OCT+`, `DUO`, `OCT-`, `DBL`, `CHOIR` (3 suara), dan `WIDE5`.
  - **Auto-Harmony Diatonis**: Detektor nada *pitch tracking* real-time dengan pilihan kunci `C`–`B` (`MAJOR` / `MINOR`).
  - Kontrol **Tone / Formant (Warm ↔ Bright)**, **Stereo Spread**, dan **Humanize (Micro-Detune & Haas Delay)**.
- **Reverb & Delay Studio**:
  - **Freeverb-style 6-comb / 3-allpass Stereo Reverb** dengan *pre-delay 22 ms* dan *tail HPF 180 Hz*.
  - **Fractional-delay Echo & Ping-Pong Delay** bebas klik saat ganti tempo (`TAP BPM`) dengan *band-limited analog feedback*.
- **8 Preset Mixer Bawaan**: `Live Vocal`, `Karaoke Hall`, `Duet Harmony`, `Choir Stage`, `Dangdut Live`, `Broadcast Voice`, `Warm Acoustic`, `Flat Studio`.

## Build APK Otomatis (GitHub Actions)
1. Upload/push seluruh isi folder ini (termasuk folder `.github/workflows/build-apk.yml`) ke repositori GitHub Anda.
2. Buka tab **Actions** → jalankan **Build GLADMIX APK**.
3. Unduh artefak **`GLADMIX-v1.1.0-debug-apk`**, ekstrak, dan install `app-debug.apk` di perangkat Android Anda.

## v1.5.6 – microphone latency update

- Native AAudio input now feeds a preallocated single-producer/single-consumer ring buffer; the output callback no longer performs a synchronous `AAudioStream_read()` call.
- The output callback processes callbacks larger than 1,024 frames in chunks instead of truncating the remainder.
- ULTRA and LOW use a two-hardware-burst target; SAFE uses three bursts.
- The displayed latency estimate is calculated from the actual AAudio stream buffer sizes after the device accepts them. It is an engine-side estimate, not a measured acoustic round-trip latency.
- This update has not been acoustically tested on every Android device. Actual latency depends on the phone, Android audio HAL, selected USB interface, and output route.
