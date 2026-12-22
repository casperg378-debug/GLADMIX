package com.lotus.mixmobile

import android.graphics.Color

/**
 * Full 7-band EQ preset catalog for BOTH Vocal (CH 1) and Music (CH 2).
 * Each preset specifies exact gains (dB), center frequencies (Hz), and Q factors
 * so the audio engine (C++ & Kotlin) and ParametricEqView match 100%.
 */
data class EqPresetDef(
    val id: String,
    val label: String,
    val desc: String,
    val accentColor: Int,
    val gains: FloatArray,
    val freqs: FloatArray,
    val qs: FloatArray,
    val hpfEnabled: Boolean = false,
    val hpfFreq: Float = 85f,
    // Music-only FX shaping (ignored for Vocal)
    val bassStrength: Int = 0,     // 0..1000 (Android BassBoost)
    val virtStrength: Int = 0,     // 0..1000 (Android Virtualizer)
    val loudMb: Int = 0,           // 0..1000 (Android LoudnessEnhancer)
    val vocalCut: Float = 0f,      // 0..1 (Native M/S karaoke cut)
    val bassPunch: Float = 0f,     // 0..1 (Native dynamic sub-punch)
    val stereoWidth: Float = 1.0f  // 0..1.8 (Native M/S width)
)

object EqPresetCatalog {
    private val vDefF = floatArrayOf(60f, 140f, 380f, 1000f, 2400f, 4500f, 10000f)
    private val mDefF = floatArrayOf(60f, 140f, 380f, 1000f, 2400f, 4800f, 11000f)
    private val defQ  = floatArrayOf(0.707f, 1.1f, 1.35f, 1.1f, 1.3f, 1.25f, 0.707f)
    private val mDefQ = floatArrayOf(0.707f, 1.0f, 1.2f, 1.0f, 1.2f, 1.15f, 0.707f)

    // ==================== 16 VOCAL EQ PRESETS ====================
    val vocalPresets: List<EqPresetDef> = listOf(
        EqPresetDef(
            id = "FLAT", label = "FLAT", desc = "Netral tanpa pewarnaan",
            accentColor = Color.parseColor("#64748b"),
            gains = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f),
            freqs = vDefF, qs = defQ
        ),
        EqPresetDef(
            id = "CLARITY", label = "CLARITY", desc = "Jernih, anti-mendem, fokus",
            accentColor = Color.parseColor("#22d3ee"),
            gains = floatArrayOf(-3.0f, -0.5f, -3.0f, 0.5f, 2.2f, 3.6f, 2.6f),
            freqs = floatArrayOf(65f, 150f, 360f, 1000f, 2600f, 4600f, 10500f),
            qs = floatArrayOf(0.707f, 1.1f, 1.5f, 1.1f, 1.2f, 1.2f, 0.707f),
            hpfEnabled = true, hpfFreq = 90f
        ),
        EqPresetDef(
            id = "WARM", label = "WARM", desc = "Hangat, tebal & lembut",
            accentColor = Color.parseColor("#f59e0b"),
            gains = floatArrayOf(0.5f, 2.8f, 0.8f, 0.0f, -1.2f, -0.8f, 1.2f),
            freqs = floatArrayOf(70f, 155f, 340f, 950f, 2500f, 4800f, 9500f),
            qs = floatArrayOf(0.707f, 0.95f, 1.1f, 1.0f, 1.3f, 1.2f, 0.707f),
            hpfEnabled = true, hpfFreq = 75f
        ),
        EqPresetDef(
            id = "AIR+", label = "AIR+", desc = "Udara studio berkilau 10 kHz+",
            accentColor = Color.parseColor("#a78bfa"),
            gains = floatArrayOf(-2.0f, 0.0f, -1.8f, 0.0f, 1.5f, 3.2f, 5.2f),
            freqs = floatArrayOf(65f, 145f, 370f, 1000f, 2700f, 4800f, 10000f),
            qs = floatArrayOf(0.707f, 1.0f, 1.4f, 1.0f, 1.2f, 1.1f, 0.707f),
            hpfEnabled = true, hpfFreq = 90f
        ),
        EqPresetDef(
            id = "BROADCAST", label = "BROADCAST", desc = "Radio / Podcast / Voice-Over",
            accentColor = Color.parseColor("#36c98e"),
            gains = floatArrayOf(-3.5f, 2.6f, -3.5f, 0.8f, 2.4f, 3.0f, 2.2f),
            freqs = floatArrayOf(60f, 125f, 350f, 1100f, 2600f, 4400f, 9500f),
            qs = floatArrayOf(0.707f, 1.0f, 1.6f, 1.2f, 1.3f, 1.2f, 0.707f),
            hpfEnabled = true, hpfFreq = 75f
        ),
        EqPresetDef(
            id = "KARAOKE", label = "KARAOKE", desc = "Menonjol di atas musik",
            accentColor = Color.parseColor("#818cf8"),
            gains = floatArrayOf(-2.5f, 1.0f, -2.6f, 0.8f, 2.6f, 3.8f, 3.2f),
            freqs = floatArrayOf(70f, 150f, 380f, 1050f, 2500f, 4600f, 10500f),
            qs = floatArrayOf(0.707f, 1.05f, 1.4f, 1.1f, 1.25f, 1.15f, 0.707f),
            hpfEnabled = true, hpfFreq = 90f
        ),
        EqPresetDef(
            id = "POP LEAD", label = "POP LEAD", desc = "Vokal pop modern siap rilis",
            accentColor = Color.parseColor("#f472b6"),
            gains = floatArrayOf(-2.5f, 0.8f, -2.8f, 0.2f, 2.5f, 3.8f, 4.5f),
            freqs = floatArrayOf(65f, 145f, 340f, 1000f, 2800f, 5200f, 11500f),
            qs = floatArrayOf(0.707f, 1.1f, 1.45f, 1.1f, 1.25f, 1.15f, 0.707f),
            hpfEnabled = true, hpfFreq = 95f
        ),
        EqPresetDef(
            id = "BALLAD", label = "BALLAD", desc = "Lembut, intim & emosional",
            accentColor = Color.parseColor("#38bdf8"),
            gains = floatArrayOf(-1.5f, 2.0f, -2.0f, 0.5f, 1.2f, 2.0f, 3.4f),
            freqs = floatArrayOf(65f, 150f, 360f, 900f, 2400f, 4500f, 10000f),
            qs = floatArrayOf(0.707f, 0.95f, 1.3f, 1.0f, 1.2f, 1.15f, 0.707f),
            hpfEnabled = true, hpfFreq = 80f
        ),
        EqPresetDef(
            id = "DANGDUT", label = "DANGDUT", desc = "Cengkok bening, tegas & punchy",
            accentColor = Color.parseColor("#fb923c"),
            gains = floatArrayOf(-3.0f, 1.2f, -2.2f, 1.5f, 3.2f, 4.0f, 2.8f),
            freqs = floatArrayOf(75f, 160f, 390f, 1150f, 2400f, 4400f, 10000f),
            qs = floatArrayOf(0.707f, 1.1f, 1.5f, 1.15f, 1.2f, 1.2f, 0.707f),
            hpfEnabled = true, hpfFreq = 100f
        ),
        EqPresetDef(
            id = "KOPLO", label = "KOPLO", desc = "Tembus sound panggung outdoor",
            accentColor = Color.parseColor("#ef4444"),
            gains = floatArrayOf(-4.0f, 0.5f, -3.2f, 2.0f, 3.6f, 4.4f, 3.2f),
            freqs = floatArrayOf(85f, 165f, 370f, 1200f, 2600f, 4600f, 10500f),
            qs = floatArrayOf(0.707f, 1.2f, 1.6f, 1.2f, 1.2f, 1.2f, 0.707f),
            hpfEnabled = true, hpfFreq = 110f
        ),
        EqPresetDef(
            id = "ROCK GRIT", label = "ROCK GRIT", desc = "Memotong gitar & drum tebal",
            accentColor = Color.parseColor("#dc2626"),
            gains = floatArrayOf(-3.5f, 0.0f, -2.8f, 1.8f, 4.0f, 3.5f, 2.2f),
            freqs = floatArrayOf(80f, 155f, 350f, 1100f, 2300f, 4200f, 9500f),
            qs = floatArrayOf(0.707f, 1.2f, 1.5f, 1.15f, 1.35f, 1.25f, 0.707f),
            hpfEnabled = true, hpfFreq = 105f
        ),
        EqPresetDef(
            id = "RAP / HIP", label = "RAP / HIP", desc = "Artikulasi tajam & kering",
            accentColor = Color.parseColor("#eab308"),
            gains = floatArrayOf(-3.0f, 1.5f, -3.2f, 0.5f, 2.8f, 4.2f, 3.0f),
            freqs = floatArrayOf(70f, 130f, 340f, 950f, 2700f, 4900f, 11000f),
            qs = floatArrayOf(0.707f, 1.05f, 1.6f, 1.2f, 1.35f, 1.25f, 0.707f),
            hpfEnabled = true, hpfFreq = 95f
        ),
        EqPresetDef(
            id = "FEMALE", label = "FEMALE", desc = "Seimbang untuk vokal wanita",
            accentColor = Color.parseColor("#ec4899"),
            gains = floatArrayOf(-3.5f, 1.8f, -1.5f, -0.8f, 1.6f, 2.4f, 4.2f),
            freqs = floatArrayOf(80f, 185f, 420f, 1100f, 2800f, 5200f, 11000f),
            qs = floatArrayOf(0.707f, 1.0f, 1.3f, 1.2f, 1.35f, 1.25f, 0.707f),
            hpfEnabled = true, hpfFreq = 110f
        ),
        EqPresetDef(
            id = "MALE", label = "MALE", desc = "Tebal 120 Hz, bebas boomy",
            accentColor = Color.parseColor("#0ea5e9"),
            gains = floatArrayOf(-2.5f, 2.2f, -3.4f, 0.8f, 2.4f, 3.4f, 2.6f),
            freqs = floatArrayOf(60f, 125f, 310f, 1000f, 2500f, 4500f, 10000f),
            qs = floatArrayOf(0.707f, 1.0f, 1.55f, 1.15f, 1.25f, 1.2f, 0.707f),
            hpfEnabled = true, hpfFreq = 80f
        ),
        EqPresetDef(
            id = "ACOUSTIC", label = "ACOUSTIC", desc = "Natural untuk live akustik",
            accentColor = Color.parseColor("#2dd4bf"),
            gains = floatArrayOf(-2.0f, 1.2f, -1.5f, 0.4f, 1.2f, 2.2f, 2.4f),
            freqs = floatArrayOf(65f, 145f, 360f, 950f, 2400f, 4400f, 10000f),
            qs = floatArrayOf(0.707f, 0.95f, 1.25f, 1.0f, 1.2f, 1.15f, 0.707f),
            hpfEnabled = true, hpfFreq = 80f
        ),
        EqPresetDef(
            id = "TELEPHONE", label = "TELEPHONE", desc = "Efek lo-fi radio/telepon",
            accentColor = Color.parseColor("#94a3b8"),
            gains = floatArrayOf(-12f, -10f, -2f, 6.5f, 5.0f, -8f, -12f),
            freqs = floatArrayOf(80f, 180f, 450f, 1100f, 2200f, 4200f, 8000f),
            qs = floatArrayOf(0.707f, 1.0f, 1.4f, 1.2f, 1.3f, 1.1f, 0.707f),
            hpfEnabled = true, hpfFreq = 220f
        )
    )

    // ==================== 20 MUSIC EQ PRESETS ====================
    val musicPresets: List<EqPresetDef> = listOf(
        EqPresetDef(
            id = "FLAT", label = "FLAT", desc = "Netral / Bypass EQ musik",
            accentColor = Color.parseColor("#64748b"),
            gains = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f),
            freqs = mDefF, qs = mDefQ
        ),
        EqPresetDef(
            id = "POP", label = "POP", desc = "Cerah, punchy & modern",
            accentColor = Color.parseColor("#36c98e"),
            gains = floatArrayOf(2.5f, 4.0f, 0.5f, -1.8f, 1.2f, 3.2f, 4.8f),
            freqs = mDefF, qs = mDefQ,
            bassStrength = 420, virtStrength = 450, loudMb = 420, bassPunch = 0.25f, stereoWidth = 1.12f
        ),
        EqPresetDef(
            id = "ROCK", label = "ROCK", desc = "Gitar bertenaga & drum crisp",
            accentColor = Color.parseColor("#ef4444"),
            gains = floatArrayOf(4.2f, 5.5f, -1.2f, -2.8f, 2.5f, 4.5f, 5.8f),
            freqs = mDefF, qs = mDefQ,
            bassStrength = 640, virtStrength = 620, loudMb = 520, bassPunch = 0.35f, stereoWidth = 1.18f
        ),
        EqPresetDef(
            id = "DANGDUT", label = "DANGDUT", desc = "Kendang & bass mantap, vokal jelas",
            accentColor = Color.parseColor("#fb923c"),
            gains = floatArrayOf(5.8f, 7.2f, 1.0f, 1.8f, 2.8f, 3.6f, 4.5f),
            freqs = floatArrayOf(55f, 125f, 350f, 1000f, 2500f, 4800f, 11000f),
            qs = mDefQ,
            bassStrength = 820, virtStrength = 480, loudMb = 600, bassPunch = 0.58f, stereoWidth = 1.14f
        ),
        EqPresetDef(
            id = "KOPLO", label = "KOPLO", desc = "Sub-bass outdoor & ketipung nonjok",
            accentColor = Color.parseColor("#f97316"),
            gains = floatArrayOf(8.0f, 6.8f, -1.5f, 0.8f, 3.0f, 4.5f, 5.2f),
            freqs = floatArrayOf(52f, 115f, 330f, 1000f, 2600f, 5000f, 11500f),
            qs = mDefQ,
            bassStrength = 920, virtStrength = 520, loudMb = 680, bassPunch = 0.78f, stereoWidth = 1.22f
        ),
        EqPresetDef(
            id = "BASS+", label = "BASS+", desc = "Deep sub-bass boost terkontrol",
            accentColor = Color.parseColor("#22d3ee"),
            gains = floatArrayOf(9.0f, 8.2f, 2.2f, -1.5f, -0.5f, 1.5f, 2.4f),
            freqs = floatArrayOf(50f, 110f, 300f, 950f, 2400f, 4800f, 11000f),
            qs = floatArrayOf(0.707f, 0.9f, 1.1f, 1.0f, 1.1f, 1.1f, 0.707f),
            bassStrength = 960, virtStrength = 340, loudMb = 620, bassPunch = 0.85f, stereoWidth = 1.08f
        ),
        EqPresetDef(
            id = "KARAOKE", label = "KARAOKE", desc = "Mid scoop beri ruang vokal live",
            accentColor = Color.parseColor("#818cf8"),
            gains = floatArrayOf(4.2f, 5.0f, -2.0f, -5.2f, -3.5f, 2.5f, 4.2f),
            freqs = floatArrayOf(60f, 135f, 380f, 1150f, 2600f, 5200f, 11500f),
            qs = floatArrayOf(0.707f, 1.0f, 1.15f, 0.95f, 1.15f, 1.15f, 0.707f),
            bassStrength = 520, virtStrength = 680, loudMb = 500, vocalCut = 0.25f, bassPunch = 0.30f, stereoWidth = 1.26f
        ),
        EqPresetDef(
            id = "VOCAL CUT", label = "VOCAL CUT", desc = "Redam vokal asli lagu (karaoke M/S)",
            accentColor = Color.parseColor("#a78bfa"),
            gains = floatArrayOf(3.5f, 3.8f, -1.5f, -6.5f, -4.5f, 2.0f, 3.8f),
            freqs = floatArrayOf(60f, 135f, 360f, 1100f, 2500f, 5200f, 11500f),
            qs = mDefQ,
            bassStrength = 550, virtStrength = 750, loudMb = 520, vocalCut = 0.85f, bassPunch = 0.35f, stereoWidth = 1.38f
        ),
        EqPresetDef(
            id = "ACOUSTIC", label = "ACOUSTIC", desc = "Hangat, natural & detail senar",
            accentColor = Color.parseColor("#2dd4bf"),
            gains = floatArrayOf(1.5f, 2.5f, 1.2f, -0.5f, 1.5f, 2.8f, 3.8f),
            freqs = mDefF, qs = mDefQ,
            bassStrength = 220, virtStrength = 380, loudMb = 250, stereoWidth = 1.10f
        ),
        EqPresetDef(
            id = "JAZZ", label = "JAZZ", desc = "Halus, bass kayu & brass natural",
            accentColor = Color.parseColor("#f59e0b"),
            gains = floatArrayOf(2.8f, 3.2f, 1.5f, -1.0f, 0.8f, 2.0f, 3.2f),
            freqs = floatArrayOf(58f, 145f, 400f, 1000f, 2400f, 4500f, 10500f),
            qs = mDefQ,
            bassStrength = 320, virtStrength = 420, loudMb = 240, stereoWidth = 1.16f
        ),
        EqPresetDef(
            id = "R&B / SOUL", label = "R&B", desc = "Sub dalam, mid silky, air lembut",
            accentColor = Color.parseColor("#c084fc"),
            gains = floatArrayOf(5.8f, 4.5f, 0.5f, -1.8f, 0.8f, 2.4f, 4.0f),
            freqs = floatArrayOf(52f, 125f, 350f, 1000f, 2400f, 5000f, 11500f),
            qs = mDefQ,
            bassStrength = 680, virtStrength = 520, loudMb = 440, bassPunch = 0.50f, stereoWidth = 1.20f
        ),
        EqPresetDef(
            id = "HIP-HOP", label = "HIP-HOP", desc = "Sub-bass berat & snare tajam",
            accentColor = Color.parseColor("#eab308"),
            gains = floatArrayOf(7.2f, 6.2f, -1.0f, -1.8f, 1.5f, 3.8f, 4.2f),
            freqs = floatArrayOf(50f, 115f, 320f, 950f, 2500f, 4800f, 11000f),
            qs = mDefQ,
            bassStrength = 850, virtStrength = 420, loudMb = 560, bassPunch = 0.72f, stereoWidth = 1.15f
        ),
        EqPresetDef(
            id = "EDM / CLUB", label = "EDM", desc = "V-shape bertenaga untuk pesta",
            accentColor = Color.parseColor("#06b6d4"),
            gains = floatArrayOf(7.5f, 5.2f, -2.5f, -3.2f, 1.5f, 4.8f, 6.2f),
            freqs = floatArrayOf(48f, 120f, 340f, 1000f, 2600f, 5200f, 12000f),
            qs = mDefQ,
            bassStrength = 880, virtStrength = 720, loudMb = 650, bassPunch = 0.76f, stereoWidth = 1.32f
        ),
        EqPresetDef(
            id = "CLASSICAL", label = "CLASSIC", desc = "Dinamis, lebar & detail orkestra",
            accentColor = Color.parseColor("#38bdf8"),
            gains = floatArrayOf(1.8f, 1.5f, 0.5f, 0.0f, 1.2f, 2.5f, 3.8f),
            freqs = mDefF, qs = mDefQ,
            bassStrength = 180, virtStrength = 580, loudMb = 180, stereoWidth = 1.28f
        ),
        EqPresetDef(
            id = "BALLAD", label = "BALLAD", desc = "Lembut & hangat tanpa tajam",
            accentColor = Color.parseColor("#60a5fa"),
            gains = floatArrayOf(2.5f, 3.4f, 0.8f, -1.5f, -0.5f, 1.2f, 2.8f),
            freqs = mDefF, qs = mDefQ,
            bassStrength = 340, virtStrength = 450, loudMb = 300, stereoWidth = 1.18f
        ),
        EqPresetDef(
            id = "REGGAE", label = "REGGAE", desc = "Sub tebal, mid santai, rimshot jelas",
            accentColor = Color.parseColor("#84cc16"),
            gains = floatArrayOf(6.8f, 5.5f, -0.5f, -2.5f, 0.5f, 3.0f, 3.2f),
            freqs = floatArrayOf(52f, 120f, 340f, 1000f, 2400f, 4500f, 10000f),
            qs = mDefQ,
            bassStrength = 800, virtStrength = 400, loudMb = 480, bassPunch = 0.65f, stereoWidth = 1.14f
        ),
        EqPresetDef(
            id = "LIVE HALL", label = "HALL", desc = "Atmosfer panggung luas & mega",
            accentColor = Color.parseColor("#14b8a6"),
            gains = floatArrayOf(3.8f, 3.2f, -1.2f, -1.8f, 1.2f, 3.0f, 4.5f),
            freqs = mDefF, qs = mDefQ,
            bassStrength = 450, virtStrength = 860, loudMb = 420, stereoWidth = 1.48f
        ),
        EqPresetDef(
            id = "TREBLE+", label = "TREBLE+", desc = "Ekstra detail & kejernihan atas",
            accentColor = Color.parseColor("#f472b6"),
            gains = floatArrayOf(-1.0f, 0.0f, -1.0f, 0.5f, 2.8f, 5.2f, 7.2f),
            freqs = floatArrayOf(60f, 140f, 360f, 1000f, 2600f, 5000f, 10500f),
            qs = mDefQ,
            virtStrength = 520, loudMb = 360, stereoWidth = 1.16f
        ),
        EqPresetDef(
            id = "LO-FI", label = "LO-FI", desc = "Hangat vintage, roll-off treble",
            accentColor = Color.parseColor("#94a3b8"),
            gains = floatArrayOf(2.5f, 4.0f, 2.5f, 0.5f, -3.5f, -7.5f, -10.5f),
            freqs = floatArrayOf(60f, 150f, 380f, 950f, 2200f, 4500f, 8500f),
            qs = mDefQ,
            bassStrength = 380, stereoWidth = 0.85f
        ),
        EqPresetDef(
            id = "NIGHT", label = "NIGHT", desc = "Nyaman di volume pelan (loudness)",
            accentColor = Color.parseColor("#6366f1"),
            gains = floatArrayOf(5.0f, 3.8f, -1.0f, -2.0f, 0.0f, 2.2f, 4.0f),
            freqs = mDefF, qs = mDefQ,
            bassStrength = 520, virtStrength = 300, loudMb = 280, bassPunch = 0.35f, stereoWidth = 1.05f
        )
    )

    fun findVocal(id: String): EqPresetDef? = vocalPresets.firstOrNull { it.id.equals(id, ignoreCase = true) || it.label.equals(id, ignoreCase = true) }
    fun findMusic(id: String): EqPresetDef? = musicPresets.firstOrNull { it.id.equals(id, ignoreCase = true) || it.label.equals(id, ignoreCase = true) }
}
