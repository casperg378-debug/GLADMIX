#include <jni.h>
#include <cmath>
#include <algorithm>
#include <atomic>
#include <cstring>

namespace {

constexpr float kTwoPi = 6.28318530717958647692f;

inline float clampf(float v, float lo, float hi) {
    return std::max(lo, std::min(hi, v));
}

inline float dbToLin(float db) {
    return std::pow(10.0f, db * 0.05f);
}

inline float linToDb(float lin) {
    return 20.0f * std::log10(std::max(lin, 1e-6f));
}

/**
 * Transparent soft limiter: strictly linear below 0.85f, smoothly asymptotic to +/-1.0f.
 * Prevents harsh clipping while preserving clean vocal dynamics (no double-tanh squash).
 */
inline float softLimit(float x) {
    const float ax = std::fabs(x);
    if (ax <= 0.85f) return x;
    const float excess = (ax - 0.85f) / 0.15f;
    const float limited = 0.85f + 0.15f * std::tanh(excess);
    return (x >= 0.0f) ? limited : -limited;
}

/**
 * 1st-order DC blocker (~20 Hz corner, sample-rate adaptive).
 */
struct DcBlocker {
    float r = 0.997f;
    float x1 = 0.0f;
    float y1 = 0.0f;

    void setSampleRate(float sr) {
        r = std::exp(-kTwoPi * 20.0f / std::max(8000.0f, sr));
    }

    inline void reset() {
        x1 = 0.0f;
        y1 = 0.0f;
    }

    inline float process(float x) {
        float y = x - x1 + r * y1;
        x1 = x;
        y1 = std::isfinite(y) ? y : 0.0f;
        return y1;
    }
};

struct BiquadCoeffs {
    float b0 = 1.0f, b1 = 0.0f, b2 = 0.0f;
    float a1 = 0.0f, a2 = 0.0f;
};

struct Biquad {
    BiquadCoeffs c;
    float z1 = 0.0f, z2 = 0.0f;

    inline void reset() { z1 = 0.0f; z2 = 0.0f; }

    inline float process(float x) {
        // Direct Form II Transposed — numerically rock-solid for float32 audio
        float y = c.b0 * x + z1;
        z1 = c.b1 * x - c.a1 * y + z2;
        z2 = c.b2 * x - c.a2 * y;
        if (!std::isfinite(y)) {
            z1 = 0.0f;
            z2 = 0.0f;
            return 0.0f;
        }
        return y;
    }

    void setBypass() {
        c = { 1.0f, 0.0f, 0.0f, 0.0f, 0.0f };
    }

    void setHighPass(float sr, float freq, float q) {
        freq = clampf(freq, 20.0f, sr * 0.45f);
        q = std::max(0.25f, q);
        float w0 = kTwoPi * freq / sr;
        float cosW = std::cos(w0);
        float alpha = std::sin(w0) / (2.0f * q);
        float a0 = 1.0f + alpha;
        float invA0 = 1.0f / a0;
        float b0 = (1.0f + cosW) * 0.5f;
        float b1 = -(1.0f + cosW);
        float b2 = (1.0f + cosW) * 0.5f;
        float a1 = -2.0f * cosW;
        float a2 = 1.0f - alpha;
        c = { b0 * invA0, b1 * invA0, b2 * invA0, a1 * invA0, a2 * invA0 };
    }

    void setLowPass(float sr, float freq, float q) {
        freq = clampf(freq, 40.0f, sr * 0.46f);
        q = std::max(0.25f, q);
        float w0 = kTwoPi * freq / sr;
        float cosW = std::cos(w0);
        float alpha = std::sin(w0) / (2.0f * q);
        float a0 = 1.0f + alpha;
        float invA0 = 1.0f / a0;
        float b0 = (1.0f - cosW) * 0.5f;
        float b1 = 1.0f - cosW;
        float b2 = (1.0f - cosW) * 0.5f;
        float a1 = -2.0f * cosW;
        float a2 = 1.0f - alpha;
        c = { b0 * invA0, b1 * invA0, b2 * invA0, a1 * invA0, a2 * invA0 };
    }

    // Constant 0 dB peak-gain bandpass (RBJ cookbook)
    void setBandPass(float sr, float freq, float q) {
        freq = clampf(freq, 30.0f, sr * 0.45f);
        q = std::max(0.3f, q);
        float w0 = kTwoPi * freq / sr;
        float cosW = std::cos(w0);
        float alpha = std::sin(w0) / (2.0f * q);
        float a0 = 1.0f + alpha;
        float invA0 = 1.0f / a0;
        c = { alpha * invA0, 0.0f, -alpha * invA0, (-2.0f * cosW) * invA0, (1.0f - alpha) * invA0 };
    }

    void setPeaking(float sr, float freq, float gainDb, float q) {
        if (std::fabs(gainDb) < 0.01f) {
            setBypass();
            return;
        }
        freq = clampf(freq, 20.0f, sr * 0.45f);
        q = clampf(q, 0.25f, 8.0f);
        float A = std::pow(10.0f, clampf(gainDb, -18.0f, 18.0f) / 40.0f);
        float w0 = kTwoPi * freq / sr;
        float cosW = std::cos(w0);
        float alpha = std::sin(w0) / (2.0f * q);
        float a0 = 1.0f + alpha / A;
        float invA0 = 1.0f / a0;
        float b0 = 1.0f + alpha * A;
        float b1 = -2.0f * cosW;
        float b2 = 1.0f - alpha * A;
        float a1 = -2.0f * cosW;
        float a2 = 1.0f - alpha / A;
        c = { b0 * invA0, b1 * invA0, b2 * invA0, a1 * invA0, a2 * invA0 };
    }

    void setLowShelf(float sr, float freq, float gainDb, float q) {
        if (std::fabs(gainDb) < 0.01f) {
            setBypass();
            return;
        }
        freq = clampf(freq, 25.0f, sr * 0.45f);
        q = clampf(q, 0.35f, 2.5f);
        float A = std::pow(10.0f, clampf(gainDb, -18.0f, 18.0f) / 40.0f);
        float w0 = kTwoPi * freq / sr;
        float cosW = std::cos(w0);
        float sinW = std::sin(w0);
        float alpha = sinW / (2.0f * q);
        float sqA2 = 2.0f * std::sqrt(A) * alpha;
        float a0 = (A + 1.0f) + (A - 1.0f) * cosW + sqA2;
        float invA0 = 1.0f / a0;
        float b0 = A * ((A + 1.0f) - (A - 1.0f) * cosW + sqA2);
        float b1 = 2.0f * A * ((A - 1.0f) - (A + 1.0f) * cosW);
        float b2 = A * ((A + 1.0f) - (A - 1.0f) * cosW - sqA2);
        float a1 = -2.0f * ((A - 1.0f) + (A + 1.0f) * cosW);
        float a2 = (A + 1.0f) + (A - 1.0f) * cosW - sqA2;
        c = { b0 * invA0, b1 * invA0, b2 * invA0, a1 * invA0, a2 * invA0 };
    }

    void setHighShelf(float sr, float freq, float gainDb, float q) {
        if (std::fabs(gainDb) < 0.01f) {
            setBypass();
            return;
        }
        freq = clampf(freq, 1000.0f, sr * 0.45f);
        q = clampf(q, 0.35f, 2.5f);
        float A = std::pow(10.0f, clampf(gainDb, -18.0f, 18.0f) / 40.0f);
        float w0 = kTwoPi * freq / sr;
        float cosW = std::cos(w0);
        float sinW = std::sin(w0);
        float alpha = sinW / (2.0f * q);
        float sqA2 = 2.0f * std::sqrt(A) * alpha;
        float a0 = (A + 1.0f) - (A - 1.0f) * cosW + sqA2;
        float invA0 = 1.0f / a0;
        float b0 = A * ((A + 1.0f) + (A - 1.0f) * cosW + sqA2);
        float b1 = -2.0f * A * ((A - 1.0f) + (A + 1.0f) * cosW);
        float b2 = A * ((A + 1.0f) + (A - 1.0f) * cosW - sqA2);
        float a1 = 2.0f * ((A - 1.0f) - (A + 1.0f) * cosW);
        float a2 = (A + 1.0f) - (A - 1.0f) * cosW - sqA2;
        c = { b0 * invA0, b1 * invA0, b2 * invA0, a1 * invA0, a2 * invA0 };
    }
};

// ==================== NATIVE VOCAL DSP + REAL 7-BAND RTA ====================
struct NativeVocalState {
    float sampleRate = 48000.0f;

    DcBlocker dcBlock;
    Biquad hpf1;
    Biquad hpf2; // Optional 24 dB/oct stage rumble cut
    Biquad eq[7]; // Sub, Low, LowMid, Mid, UpperMid, Pres, High
    Biquad clarityHp;
    Biquad deEssDetHp;
    Biquad rtaBp[7]; // Real 7-band analyzer filterbank

    // Lock-free target parameters from UI
    std::atomic<bool> dirty{false};
    std::atomic<float> targetHpfFreq{85.0f};
    std::atomic<float> targetEqFreq[7];
    std::atomic<float> targetEqGain[7];
    std::atomic<float> targetEqQ[7];

    // Smoothed audio-thread parameter copies (prevents zipper noise on drag)
    float curHpfFreq = 85.0f;
    float curEqFreq[7] = { 60.0f, 140.0f, 380.0f, 1000.0f, 2400.0f, 4500.0f, 10000.0f };
    float curEqGain[7] = { 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f };
    float curEqQ[7]    = { 0.707f, 1.1f, 1.35f, 1.1f, 1.3f, 1.25f, 0.707f };

    // Complementary 1st-order LP state for phase-coherent split-band de-esser (~5.5 kHz)
    float deEssLpCoeff = 0.5f;
    float deEssLpState = 0.0f;
    float deEssEnv = 0.0f;
    float deEssGr = 1.0f;

    // Gate with hysteresis + hold timer
    float gateEnv = 0.0f;
    float gateGain = 1.0f;
    int gateHoldRemaining = 0;
    bool gateOpen = true;

    // Soft-knee Compressor
    float compEnv = 0.0f;
    float compGrLin = 1.0f;

    // Telemetry exported to UI
    std::atomic<float> lastCompGrDb{0.0f};
    std::atomic<bool> lastGateClosed{false};
    std::atomic<float> rtaLevels[7];
    float rtaEnv[7] = { 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f };

    NativeVocalState() {
        const float defF[7] = { 60.0f, 140.0f, 380.0f, 1000.0f, 2400.0f, 4500.0f, 10000.0f };
        const float defQ[7] = { 0.707f, 1.1f, 1.35f, 1.1f, 1.3f, 1.25f, 0.707f };
        for (int i = 0; i < 7; ++i) {
            targetEqFreq[i].store(defF[i], std::memory_order_relaxed);
            targetEqGain[i].store(0.0f, std::memory_order_relaxed);
            targetEqQ[i].store(defQ[i], std::memory_order_relaxed);
            rtaLevels[i].store(0.0f, std::memory_order_relaxed);
        }
        applySampleRate(48000.0f);
    }

    void applySampleRate(float sr) {
        sampleRate = std::max(8000.0f, sr);
        dcBlock.setSampleRate(sampleRate);
        clarityHp.setHighPass(sampleRate, 3500.0f, 0.707f);
        deEssDetHp.setBandPass(sampleRate, 6600.0f, 1.6f);
        deEssLpCoeff = std::exp(-kTwoPi * 5200.0f / sampleRate);
        const float rtaF[7] = { 63.0f, 150.0f, 400.0f, 1000.0f, 2500.0f, 4800.0f, 10000.0f };
        for (int i = 0; i < 7; ++i) {
            rtaBp[i].setBandPass(sampleRate, rtaF[i], 1.5f);
        }
        snapFiltersToTarget();
    }

    void snapFiltersToTarget() {
        curHpfFreq = clampf(targetHpfFreq.load(std::memory_order_relaxed), 40.0f, 240.0f);
        for (int i = 0; i < 7; ++i) {
            curEqFreq[i] = targetEqFreq[i].load(std::memory_order_relaxed);
            curEqGain[i] = targetEqGain[i].load(std::memory_order_relaxed);
            curEqQ[i] = targetEqQ[i].load(std::memory_order_relaxed);
        }
        rebuildFilterCoeffs();
        dirty.store(false, std::memory_order_release);
    }

    void smoothAndUpdateFilters() {
        const float tHpf = clampf(targetHpfFreq.load(std::memory_order_relaxed), 40.0f, 240.0f);
        const float alpha = 0.35f; // smooth across blocks (~5 ms per block)
        bool changed = false;

        if (std::fabs(tHpf - curHpfFreq) > 0.25f) {
            curHpfFreq += (tHpf - curHpfFreq) * alpha;
            changed = true;
        } else {
            curHpfFreq = tHpf;
        }

        for (int i = 0; i < 7; ++i) {
            const float tf = targetEqFreq[i].load(std::memory_order_relaxed);
            const float tg = targetEqGain[i].load(std::memory_order_relaxed);
            const float tq = clampf(targetEqQ[i].load(std::memory_order_relaxed), 0.35f, 6.0f);
            if (std::fabs(tf - curEqFreq[i]) > 0.5f) {
                curEqFreq[i] += (tf - curEqFreq[i]) * alpha;
                changed = true;
            } else if (curEqFreq[i] != tf) {
                curEqFreq[i] = tf;
                changed = true;
            }
            if (std::fabs(tg - curEqGain[i]) > 0.02f) {
                curEqGain[i] += (tg - curEqGain[i]) * alpha;
                changed = true;
            } else if (curEqGain[i] != tg) {
                curEqGain[i] = tg;
                changed = true;
            }
            if (std::fabs(tq - curEqQ[i]) > 0.01f) {
                curEqQ[i] += (tq - curEqQ[i]) * alpha;
                changed = true;
            } else if (curEqQ[i] != tq) {
                curEqQ[i] = tq;
                changed = true;
            }
        }

        if (changed || dirty.load(std::memory_order_acquire)) {
            rebuildFilterCoeffs();
            if (!changed) dirty.store(false, std::memory_order_release);
        }
    }

    void rebuildFilterCoeffs() {
        hpf1.setHighPass(sampleRate, curHpfFreq, 0.707f);
        hpf2.setHighPass(sampleRate, curHpfFreq, 0.707f);

        eq[0].setLowShelf(sampleRate, clampf(curEqFreq[0], 30.0f, 160.0f), curEqGain[0], clampf(curEqQ[0], 0.4f, 1.8f));
        eq[1].setPeaking(sampleRate, clampf(curEqFreq[1], 70.0f, 320.0f), curEqGain[1], clampf(curEqQ[1], 0.4f, 5.0f));
        eq[2].setPeaking(sampleRate, clampf(curEqFreq[2], 180.0f, 800.0f), curEqGain[2], clampf(curEqQ[2], 0.4f, 5.0f));
        eq[3].setPeaking(sampleRate, clampf(curEqFreq[3], 500.0f, 2200.0f), curEqGain[3], clampf(curEqQ[3], 0.4f, 5.0f));
        eq[4].setPeaking(sampleRate, clampf(curEqFreq[4], 1200.0f, 4500.0f), curEqGain[4], clampf(curEqQ[4], 0.4f, 5.0f));
        eq[5].setPeaking(sampleRate, clampf(curEqFreq[5], 2400.0f, 8500.0f), curEqGain[5], clampf(curEqQ[5], 0.4f, 5.0f));
        eq[6].setHighShelf(sampleRate, clampf(curEqFreq[6], 5500.0f, 16500.0f), curEqGain[6], clampf(curEqQ[6], 0.4f, 1.8f));
    }

    void reset() {
        dcBlock.reset();
        hpf1.reset();
        hpf2.reset();
        for (int i = 0; i < 7; ++i) {
            eq[i].reset();
            rtaBp[i].reset();
            rtaEnv[i] = 0.0f;
            rtaLevels[i].store(0.0f, std::memory_order_relaxed);
        }
        clarityHp.reset();
        deEssDetHp.reset();
        deEssLpState = 0.0f;
        deEssEnv = 0.0f;
        deEssGr = 1.0f;
        gateEnv = 0.0f;
        gateGain = 1.0f;
        gateHoldRemaining = 0;
        gateOpen = true;
        compEnv = 0.0f;
        compGrLin = 1.0f;
        lastCompGrDb.store(0.0f, std::memory_order_relaxed);
        lastGateClosed.store(false, std::memory_order_relaxed);
    }
};

// ==================== NATIVE STEREO MUSIC DSP + EQ + VOCAL CUT ====================
struct NativeMusicState {
    float sampleRate = 48000.0f;
    DcBlocker dcL;
    DcBlocker dcR;
    Biquad eqL[7];
    Biquad eqR[7];
    Biquad bassCutHpL; // Bass-preserve crossover for Karaoke Vocal Cut
    Biquad bassCutHpR;
    Biquad vocalCutLp; // Keep cymbals/air (>6.5 kHz) stereo during Vocal Cut
    Biquad subPunchL;
    Biquad subPunchR;

    std::atomic<bool> dirty{false};
    std::atomic<float> targetEqFreq[7];
    std::atomic<float> targetEqGain[7];
    std::atomic<float> targetEqQ[7];

    float curEqFreq[7] = { 60.0f, 140.0f, 380.0f, 1000.0f, 2400.0f, 4500.0f, 10500.0f };
    float curEqGain[7] = { 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f };
    float curEqQ[7]    = { 0.707f, 1.0f, 1.2f, 1.0f, 1.2f, 1.15f, 0.707f };

    // Mid-band filter for clean Karaoke Vocal Cut (~180 Hz .. 5.8 kHz)
    Biquad vcMidHp;
    Biquad vcMidLp;

    // Live 7-band Music RTA (optional future readout)
    float lastSubPunch = -1.0f;

    NativeMusicState() {
        const float defF[7] = { 60.0f, 140.0f, 380.0f, 1000.0f, 2400.0f, 4500.0f, 10500.0f };
        const float defQ[7] = { 0.707f, 1.0f, 1.2f, 1.0f, 1.2f, 1.15f, 0.707f };
        for (int i = 0; i < 7; ++i) {
            targetEqFreq[i].store(defF[i], std::memory_order_relaxed);
            targetEqGain[i].store(0.0f, std::memory_order_relaxed);
            targetEqQ[i].store(defQ[i], std::memory_order_relaxed);
        }
        applySampleRate(48000.0f);
    }

    void applySampleRate(float sr) {
        sampleRate = std::max(8000.0f, sr);
        dcL.setSampleRate(sampleRate);
        dcR.setSampleRate(sampleRate);
        vcMidHp.setHighPass(sampleRate, 190.0f, 0.707f);
        vcMidLp.setLowPass(sampleRate, 5600.0f, 0.707f);
        bassCutHpL.setHighPass(sampleRate, 180.0f, 0.707f);
        bassCutHpR.setHighPass(sampleRate, 180.0f, 0.707f);
        vocalCutLp.setLowPass(sampleRate, 5800.0f, 0.707f);
        subPunchL.setPeaking(sampleRate, 72.0f, 0.0f, 0.9f);
        subPunchR.setPeaking(sampleRate, 72.0f, 0.0f, 0.9f);
        lastSubPunch = 0.0f;
        snapFiltersToTarget();
    }

    void snapFiltersToTarget() {
        for (int i = 0; i < 7; ++i) {
            curEqFreq[i] = targetEqFreq[i].load(std::memory_order_relaxed);
            curEqGain[i] = targetEqGain[i].load(std::memory_order_relaxed);
            curEqQ[i] = targetEqQ[i].load(std::memory_order_relaxed);
        }
        rebuildFilterCoeffs();
        dirty.store(false, std::memory_order_release);
    }

    void smoothAndUpdateFilters() {
        const float alpha = 0.35f;
        bool changed = false;
        for (int i = 0; i < 7; ++i) {
            const float tf = targetEqFreq[i].load(std::memory_order_relaxed);
            const float tg = targetEqGain[i].load(std::memory_order_relaxed);
            const float tq = clampf(targetEqQ[i].load(std::memory_order_relaxed), 0.35f, 6.0f);
            if (std::fabs(tf - curEqFreq[i]) > 0.5f) { curEqFreq[i] += (tf - curEqFreq[i]) * alpha; changed = true; }
            else if (curEqFreq[i] != tf) { curEqFreq[i] = tf; changed = true; }
            if (std::fabs(tg - curEqGain[i]) > 0.02f) { curEqGain[i] += (tg - curEqGain[i]) * alpha; changed = true; }
            else if (curEqGain[i] != tg) { curEqGain[i] = tg; changed = true; }
            if (std::fabs(tq - curEqQ[i]) > 0.01f) { curEqQ[i] += (tq - curEqQ[i]) * alpha; changed = true; }
            else if (curEqQ[i] != tq) { curEqQ[i] = tq; changed = true; }
        }
        if (changed || dirty.load(std::memory_order_acquire)) {
            rebuildFilterCoeffs();
            if (!changed) dirty.store(false, std::memory_order_release);
        }
    }

    void rebuildFilterCoeffs() {
        for (int b = 0; b < 7; ++b) {
            float f = curEqFreq[b];
            float g = curEqGain[b];
            float q = curEqQ[b];
            if (b == 0) {
                eqL[b].setLowShelf(sampleRate, clampf(f, 30.0f, 160.0f), g, clampf(q, 0.4f, 1.8f));
                eqR[b].setLowShelf(sampleRate, clampf(f, 30.0f, 160.0f), g, clampf(q, 0.4f, 1.8f));
            } else if (b == 6) {
                eqL[b].setHighShelf(sampleRate, clampf(f, 5500.0f, 16500.0f), g, clampf(q, 0.4f, 1.8f));
                eqR[b].setHighShelf(sampleRate, clampf(f, 5500.0f, 16500.0f), g, clampf(q, 0.4f, 1.8f));
            } else {
                eqL[b].setPeaking(sampleRate, clampf(f, 60.0f, sampleRate * 0.44f), g, clampf(q, 0.4f, 5.0f));
                eqR[b].setPeaking(sampleRate, clampf(f, 60.0f, sampleRate * 0.44f), g, clampf(q, 0.4f, 5.0f));
            }
        }
    }

    void reset() {
        dcL.reset();
        dcR.reset();
        vcMidHp.reset();
        vcMidLp.reset();
        bassCutHpL.reset();
        bassCutHpR.reset();
        vocalCutLp.reset();
        subPunchL.reset();
        subPunchR.reset();
        for (int i = 0; i < 7; ++i) {
            eqL[i].reset();
            eqR[i].reset();
        }
    }
};

// ==================== NATIVE STEREO SMART VOCAL HARMONY ENGINE ====================
/**
 * High-quality C++17 real-time Vocal Harmony Engine:
 * - Pre-bandlimited input (145 Hz HPF + 6.2 kHz LPF) so breath/plosives/"sss" stay clean.
 * - Lightweight normalized autocorrelation pitch detector (80..900 Hz) for Smart Diatonic Scale harmony!
 * - 4-point Cubic Hermite (Catmull-Rom) dual-grain Hann-window pitch shifters (up to 3 voices for CHOIR).
 * - Smooth ratio slew (~16 ms) prevents glitch jumps on vibrato & note changes.
 * - Automatic formant-style tilt compensation (gentle darken for pitched-up, lift for pitched-down).
 * - Stereo Haas micro-delay + micro-detune humanizing so harmonies sit WIDE around lead vocal!
 */
struct NativeHarmonyState {
    static constexpr int kRingSize = 8192;
    static constexpr int kRingMask = kRingSize - 1;
    static constexpr int kPitchBufSize = 1024;
    static constexpr int kPitchMask = kPitchBufSize - 1;
    static constexpr int kHaasSize = 2048;
    static constexpr int kHaasMask = kHaasSize - 1;

    float sampleRate = 48000.0f;
    float baseWindow = 1728.0f; // ~36 ms @ 48 kHz

    // Main pitch-shifter ring buffer
    float ring[kRingSize]{};
    int writeIdx = 0;

    // 3 independent dual-grain voice oscillators (phases 0..1)
    float ph1[3] = { 0.0f, 0.17f, 0.33f };
    float ph2[3] = { 0.5f, 0.67f, 0.83f };
    float curRatio[3] = { 1.25992f, 1.49831f, 0.5f };

    // Pre-harmony conditioning & post-harmony tone filters
    Biquad preHp;
    Biquad preLp;
    Biquad toneShelfL;
    Biquad toneShelfR;
    float lastToneKey = -999.0f;

    // Stereo Haas micro-delay lines for lush width
    float haasL[kHaasSize]{};
    float haasR[kHaasSize]{};
    int haasIdx = 0;

    // Decimated pitch-tracking buffer (~12 kHz effective) for fast low-CPU autocorrelation
    float pitchBuf[kPitchBufSize]{};
    int pitchWriteIdx = 0;
    int pitchDecimCount = 0;
    int pitchDecimFactor = 4;
    int pitchHopCounter = 0;
    float pitchDecimAccum = 0.0f;
    float detectedMidi = 60.0f; // Smooth tracked MIDI pitch
    float detectedHz = 0.0f;
    float lastValidSemi[3] = { 4.0f, 7.0f, -12.0f };
    float lfoPhase = 0.0f;

    // Exported telemetry
    std::atomic<float> lastDetectedHz{0.0f};
    std::atomic<int> lastTargetSemi{4};

    NativeHarmonyState() {
        applySampleRate(48000.0f);
    }

    void applySampleRate(float sr) {
        sampleRate = std::max(8000.0f, sr);
        baseWindow = clampf(sampleRate * 0.038f, 640.0f, 2600.0f);
        pitchDecimFactor = std::max(1, static_cast<int>(std::round(sampleRate / 12000.0f)));
        preHp.setHighPass(sampleRate, 145.0f, 0.707f);
        preLp.setLowPass(sampleRate, 6200.0f, 0.707f);
        lastToneKey = -999.0f;
        updateToneFilters(0.5f, 0);
        reset();
    }

    void updateToneFilters(float tone01, int mode) {
        float modeComp = 0.0f;
        if (mode == 3) modeComp = -2.8f;      // OCT+ darker to avoid chipmunk
        else if (mode == 5) modeComp = 2.5f;  // OCT- brighter so baritone cuts cleanly
        else if (mode == 2 || mode == 4 || mode == 7) modeComp = -1.2f;
        float shelfDb = clampf((tone01 - 0.5f) * 10.0f + modeComp, -9.0f, 7.0f);
        float key = shelfDb * 100.0f + mode;
        if (std::fabs(key - lastToneKey) > 4.0f) {
            toneShelfL.setHighShelf(sampleRate, 2600.0f, shelfDb, 0.707f);
            toneShelfR.setHighShelf(sampleRate, 2600.0f, shelfDb, 0.707f);
            lastToneKey = key;
        }
    }

    void reset() {
        std::memset(ring, 0, sizeof(ring));
        std::memset(haasL, 0, sizeof(haasL));
        std::memset(haasR, 0, sizeof(haasR));
        std::memset(pitchBuf, 0, sizeof(pitchBuf));
        writeIdx = 0;
        haasIdx = 0;
        pitchWriteIdx = 0;
        pitchDecimCount = 0;
        pitchHopCounter = 0;
        pitchDecimAccum = 0.0f;
        detectedHz = 0.0f;
        ph1[0] = 0.0f;  ph2[0] = 0.50f;
        ph1[1] = 0.17f; ph2[1] = 0.67f;
        ph1[2] = 0.33f; ph2[2] = 0.83f;
        curRatio[0] = 1.25992f;
        curRatio[1] = 1.49831f;
        curRatio[2] = 0.5f;
        preHp.reset();
        preLp.reset();
        toneShelfL.reset();
        toneShelfR.reset();
        lfoPhase = 0.0f;
        lastDetectedHz.store(0.0f, std::memory_order_relaxed);
    }

    // 4-point Cubic Hermite (Catmull-Rom) interpolation for silky high-frequency quality
    inline float readHermite(float delaySamples) const {
        float r = static_cast<float>(writeIdx) - delaySamples;
        while (r < 0.0f) r += static_cast<float>(kRingSize);
        int i1 = static_cast<int>(r) & kRingMask;
        float t = r - std::floor(r);
        int i0 = (i1 - 1) & kRingMask;
        int i2 = (i1 + 1) & kRingMask;
        int i3 = (i1 + 2) & kRingMask;

        float y0 = ring[i0];
        float y1 = ring[i1];
        float y2 = ring[i2];
        float y3 = ring[i3];

        float c0 = y1;
        float c1 = 0.5f * (y2 - y0);
        float c2 = y0 - 2.5f * y1 + 2.0f * y2 - 0.5f * y3;
        float c3 = 0.5f * (y3 - y0) + 1.5f * (y1 - y2);
        return ((c3 * t + c2) * t + c1) * t + c0;
    }

    inline float hann(float p) const {
        return 0.5f - 0.5f * std::cos(kTwoPi * p);
    }

    inline float wrapPhase(float p) const {
        if (p < 0.0f) p += 1.0f;
        if (p >= 1.0f) p -= 1.0f;
        if (p < 0.0f || p >= 1.0f) p -= std::floor(p);
        return p;
    }

    // Adaptive grain window: slightly shorter for pitch-up (tighter attack), slightly longer for pitch-down (smoother bass)
    inline float voiceWindowForRatio(float ratio) const {
        if (ratio >= 1.6f) return baseWindow * 0.80f;
        if (ratio <= 0.65f) return baseWindow * 1.25f;
        return baseWindow;
    }

    inline float stepVoice(int v, float ratio) {
        float win = voiceWindowForRatio(ratio);
        float w1 = hann(ph1[v]);
        float w2 = hann(ph2[v]);
        // Offset by +24 samples so cubic interpolation always stays safely behind writeIdx
        float d1 = ph1[v] * win + 24.0f;
        float d2 = ph2[v] * win + 24.0f;
        float out = readHermite(d1) * w1 + readHermite(d2) * w2;
        float inc = (1.0f - ratio) / win;
        ph1[v] = wrapPhase(ph1[v] + inc);
        ph2[v] = wrapPhase(ph2[v] + inc);
        return out;
    }

    // Lightweight normalized autocorrelation pitch tracker with McLeod first-peak rule
    // (eliminates sub-harmonic octave errors) + parabolic sub-sample interpolation.
    void detectPitchIfReady() {
        const float effSr = sampleRate / static_cast<float>(pitchDecimFactor);
        const int minLag = std::max(8, static_cast<int>(effSr / 880.0f));
        const int maxLag = std::min(180, static_cast<int>(effSr / 82.0f));
        const int winLen = 320;

        // Energy gate — skip silence/breaths
        float energy = 0.0f;
        for (int i = 0; i < winLen; ++i) {
            float s = pitchBuf[(pitchWriteIdx - 1 - i) & kPitchMask];
            energy += s * s;
        }
        if (energy < 0.015f) {
            detectedHz = 0.0f;
            lastDetectedHz.store(0.0f, std::memory_order_relaxed);
            return;
        }

        // Compute normalized autocorrelation curve for [minLag .. maxLag]
        float corrArr[184]{};
        float bestCorr = 0.0f;
        for (int lag = minLag; lag <= maxLag; ++lag) {
            float sum = 0.0f;
            float e1 = 0.0f;
            float e2 = 0.0f;
            for (int i = 0; i < winLen; i += 2) {
                float a = pitchBuf[(pitchWriteIdx - 1 - i) & kPitchMask];
                float b = pitchBuf[(pitchWriteIdx - 1 - i - lag) & kPitchMask];
                sum += a * b;
                e1 += a * a;
                e2 += b * b;
            }
            float c = sum / (std::sqrt(e1 * e2) + 1e-6f);
            corrArr[lag] = c;
            if (c > bestCorr) bestCorr = c;
        }

        if (bestCorr > 0.62f) {
            // Pick the FIRST local maximum that reaches at least 85% of the global best correlation.
            // This locks onto the TRUE fundamental period T instead of 2T/3T/4T sub-harmonics!
            const float threshold = bestCorr * 0.85f;
            int chosenLag = -1;
            for (int lag = minLag + 1; lag < maxLag; ++lag) {
                float c = corrArr[lag];
                if (c >= threshold && c >= corrArr[lag - 1] && c >= corrArr[lag + 1]) {
                    chosenLag = lag;
                    break;
                }
            }
            if (chosenLag > minLag && chosenLag < maxLag) {
                // Parabolic interpolation around chosenLag for sub-sample precision
                float c0 = corrArr[chosenLag - 1];
                float c1 = corrArr[chosenLag];
                float c2 = corrArr[chosenLag + 1];
                float denom = (c0 - 2.0f * c1 + c2);
                float delta = (std::fabs(denom) > 1e-6f) ? clampf(0.5f * (c0 - c2) / denom, -0.5f, 0.5f) : 0.0f;
                float fineLag = static_cast<float>(chosenLag) + delta;
                float hz = effSr / fineLag;
                if (hz >= 80.0f && hz <= 900.0f) {
                    detectedHz = (detectedHz <= 1.0f) ? hz : (detectedHz * 0.65f + hz * 0.35f);
                    detectedMidi = 69.0f + 12.0f * std::log2(detectedHz / 440.0f);
                    lastDetectedHz.store(detectedHz, std::memory_order_relaxed);
                }
            }
        }
    }

    // Compute diatonic semitone offset for a given degree step in Major (0) or Natural Minor (1)
    float diatonicOffset(int degreeStep, int keyRoot, int scaleType) const {
        static constexpr int kMajor[7] = { 0, 2, 4, 5, 7, 9, 11 };
        static constexpr int kMinor[7] = { 0, 2, 3, 5, 7, 8, 10 };
        const int* sc = (scaleType == 1) ? kMinor : kMajor;

        int midiRound = static_cast<int>(std::round(detectedMidi));
        int rel = (midiRound - keyRoot) % 12;
        if (rel < 0) rel += 12;

        // Find nearest scale degree index (0..6)
        int bestDeg = 0;
        int bestDist = 99;
        for (int d = 0; d < 7; ++d) {
            int dist = std::abs(sc[d] - rel);
            dist = std::min(dist, 12 - dist);
            if (dist < bestDist) {
                bestDist = dist;
                bestDeg = d;
            }
        }

        int targetDeg = bestDeg + degreeStep;
        int octShift = 0;
        while (targetDeg < 0) { targetDeg += 7; octShift -= 12; }
        while (targetDeg >= 7) { targetDeg -= 7; octShift += 12; }
        int targetSemiFromRoot = sc[targetDeg] + octShift;
        int curSemiFromRoot = sc[bestDeg];
        return static_cast<float>(targetSemiFromRoot - curSemiFromRoot);
    }

    inline float semiToRatio(float semi) const {
        return std::pow(2.0f, semi / 12.0f);
    }

    void resolveTargetSemitones(int mode, int keyRoot, int scaleType, float outSemi[3]) {
        // Default fixed chromatic intervals (backward-compatible!)
        outSemi[0] = 4.0f;
        outSemi[1] = 7.0f;
        outSemi[2] = -12.0f;

        bool useScale = (keyRoot >= 0 && keyRoot <= 11 && detectedHz >= 80.0f);
        switch (mode) {
            case 0: // +3rd
                outSemi[0] = useScale ? diatonicOffset(+2, keyRoot, scaleType) : 4.0f;
                break;
            case 1: // -3rd
                outSemi[0] = useScale ? diatonicOffset(-2, keyRoot, scaleType) : -3.0f;
                break;
            case 2: // +5th
                outSemi[0] = useScale ? diatonicOffset(+4, keyRoot, scaleType) : 7.0f;
                break;
            case 3: // OCT+
                outSemi[0] = 12.0f;
                break;
            case 4: // DUO (+3rd L & +5th R)
                outSemi[0] = useScale ? diatonicOffset(+2, keyRoot, scaleType) : 4.0f;
                outSemi[1] = useScale ? diatonicOffset(+4, keyRoot, scaleType) : 7.0f;
                break;
            case 5: // OCT-
                outSemi[0] = -12.0f;
                break;
            case 6: // DBL (Stereo Doubler — slight micro-pitch detune handled below)
                outSemi[0] = 0.08f;
                outSemi[1] = -0.08f;
                break;
            case 7: // CHOIR (3-voice: +3rd L, +5th R, OCT- center-soft)
                outSemi[0] = useScale ? diatonicOffset(+2, keyRoot, scaleType) : 4.0f;
                outSemi[1] = useScale ? diatonicOffset(+4, keyRoot, scaleType) : 7.0f;
                outSemi[2] = -12.0f;
                break;
            case 8: // WIDE5 (+5th L & -4th R power harmony)
                outSemi[0] = useScale ? diatonicOffset(+4, keyRoot, scaleType) : 7.0f;
                outSemi[1] = useScale ? diatonicOffset(-3, keyRoot, scaleType) : -5.0f;
                break;
            default:
                outSemi[0] = 4.0f;
                break;
        }
    }
};

NativeVocalState gVocal;
NativeMusicState gMusic;
NativeHarmonyState gHarmony;

} // namespace

// ==================== VOCAL JNI ====================
extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeInit(JNIEnv*, jobject, jint sampleRate) {
    gVocal.applySampleRate(static_cast<float>(sampleRate));
    gVocal.reset();
    gHarmony.applySampleRate(static_cast<float>(sampleRate));
}

extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeReset(JNIEnv*, jobject) {
    gVocal.reset();
    gHarmony.reset();
}

extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeSyncFilters(
    JNIEnv*, jobject,
    jfloat hpfFreq,
    jfloat subF, jfloat subDb,
    jfloat lowF, jfloat lowDb,
    jfloat lmF, jfloat lmDb,
    jfloat midF, jfloat midDb,
    jfloat umF, jfloat umDb,
    jfloat prF, jfloat prDb,
    jfloat hiF, jfloat hiDb
) {
    gVocal.targetHpfFreq.store(hpfFreq, std::memory_order_relaxed);
    const float fs[7] = { subF, lowF, lmF, midF, umF, prF, hiF };
    const float gs[7] = { subDb, lowDb, lmDb, midDb, umDb, prDb, hiDb };
    for (int i = 0; i < 7; ++i) {
        gVocal.targetEqFreq[i].store(fs[i], std::memory_order_relaxed);
        gVocal.targetEqGain[i].store(gs[i], std::memory_order_relaxed);
    }
    gVocal.dirty.store(true, std::memory_order_release);
}

extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeSyncFilterQ(
    JNIEnv*, jobject,
    jfloat q0, jfloat q1, jfloat q2, jfloat q3, jfloat q4, jfloat q5, jfloat q6
) {
    const float qs[7] = { q0, q1, q2, q3, q4, q5, q6 };
    for (int i = 0; i < 7; ++i) {
        gVocal.targetEqQ[i].store(clampf(qs[i], 0.35f, 6.0f), std::memory_order_relaxed);
    }
    gVocal.dirty.store(true, std::memory_order_release);
}

static void processVocalBufferInternal(
    float* data, int count,
    float gainLin,
    bool hpfEn,
    bool eqEn,
    bool clarityEn, float clarityAmt,
    bool gateEn, float gateThr,
    bool deEssEn, float deEssAmt,
    bool compEn, float compThrDb, float compRatio, float compMakeupDb
) {
    if (!data || count <= 0) return;
    gVocal.smoothAndUpdateFilters();

    const float sr = gVocal.sampleRate;
    const float gateAtt = std::exp(-1.0f / (0.0018f * sr));
    const float gateRel = std::exp(-1.0f / (0.055f * sr));
    const float gateCloseGainAtt = std::exp(-1.0f / (0.002f * sr));
    const float gateCloseGainRel = std::exp(-1.0f / (0.065f * sr));
    const int gateHoldSamples = static_cast<int>(0.040f * sr);

    const float deAtt = std::exp(-1.0f / (0.0012f * sr));
    const float deRel = std::exp(-1.0f / (0.042f * sr));

    const float compAtt = std::exp(-1.0f / (0.006f * sr));
    const float compRel = std::exp(-1.0f / (0.115f * sr));
    const float makeupLin = dbToLin(clampf(compMakeupDb, 0.0f, 18.0f));
    const float ratioSafe = std::max(1.0f, compRatio);
    const float kneeWidth = 6.0f; // Musical 6 dB soft knee

    const float clAmt = clampf(clarityAmt, 0.0f, 1.0f);
    const float dsAmt = clampf(deEssAmt, 0.0f, 1.0f);

    const float rtaAtt = std::exp(-1.0f / (0.012f * sr));
    const float rtaRel = std::exp(-1.0f / (0.130f * sr));
    float blockGrDb = 0.0f;
    float blockRtaPeak[7] = { 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f };

    for (int i = 0; i < count; ++i) {
        // 1. Preamp GAIN + DC Blocker
        float x = gVocal.dcBlock.process(data[i] * gainLin);

        // 2. High-Pass Filter (clean 12 dB/oct Butterworth rumble cut)
        if (hpfEn) {
            x = gVocal.hpf1.process(x);
        }

        // 3. Noise Gate with hysteresis + hold (before EQ/Comp so silent mic hiss stays muted)
        if (gateEn && gateThr > 0.0001f) {
            float ax = std::fabs(x);
            gVocal.gateEnv = (ax > gVocal.gateEnv)
                ? gateAtt * gVocal.gateEnv + (1.0f - gateAtt) * ax
                : gateRel * gVocal.gateEnv + (1.0f - gateRel) * ax;

            float closeThr = gateThr * 0.62f;
            if (gVocal.gateEnv >= gateThr) {
                gVocal.gateOpen = true;
                gVocal.gateHoldRemaining = gateHoldSamples;
            } else if (gVocal.gateOpen && gVocal.gateEnv < closeThr) {
                if (gVocal.gateHoldRemaining > 0) {
                    gVocal.gateHoldRemaining--;
                } else {
                    gVocal.gateOpen = false;
                }
            }
            float targetG = gVocal.gateOpen ? 1.0f : 0.025f;
            float coeff = (targetG > gVocal.gateGain) ? gateCloseGainAtt : gateCloseGainRel;
            gVocal.gateGain = coeff * gVocal.gateGain + (1.0f - coeff) * targetG;
            x *= gVocal.gateGain;
        } else {
            gVocal.gateOpen = true;
            gVocal.gateGain = 1.0f;
        }

        // 4. 7-Band Parametric EQ (per-band Freq, Gain, and Q)
        if (eqEn) {
            for (int b = 0; b < 7; ++b) {
                x = gVocal.eq[b].process(x);
            }
        }

        // 5. Phase-coherent Split-Band De-Esser (tames only harsh sibilance ~5.2-8 kHz)
        if (deEssEn && dsAmt > 0.001f) {
            float det = gVocal.deEssDetHp.process(x);
            float ad = std::fabs(det);
            gVocal.deEssEnv = (ad > gVocal.deEssEnv)
                ? deAtt * gVocal.deEssEnv + (1.0f - deAtt) * ad
                : deRel * gVocal.deEssEnv + (1.0f - deRel) * ad;

            float thr = 0.068f * (1.12f - dsAmt * 0.80f);
            float targetGr = 1.0f;
            if (gVocal.deEssEnv > thr) {
                float over = (gVocal.deEssEnv - thr) / (thr + 1e-4f);
                targetGr = clampf(1.0f / (1.0f + over * (1.2f + dsAmt * 2.6f)), 0.25f, 1.0f);
            }
            float gc = (targetGr < gVocal.deEssGr) ? deAtt : deRel;
            gVocal.deEssGr = gc * gVocal.deEssGr + (1.0f - gc) * targetGr;

            // Complementary 1st-order split: lp + hi === x with zero phase distortion when idle
            gVocal.deEssLpState = gVocal.deEssLpState * gVocal.deEssLpCoeff + x * (1.0f - gVocal.deEssLpCoeff);
            float hiBand = x - gVocal.deEssLpState;
            x = gVocal.deEssLpState + hiBand * gVocal.deEssGr;
        }

        // 6. Clarity / Air Exciter (gentle harmonic sparkle with soft saturation)
        if (clarityEn && clAmt > 0.001f) {
            float hi = gVocal.clarityHp.process(x);
            float drive = 1.15f + clAmt * 1.9f;
            float sat = std::tanh(hi * drive) * (0.58f / (0.65f + clAmt * 0.35f));
            // Blend harmonics subtly over original air
            x += (sat - hi * 0.25f) * (clAmt * 0.48f);
        }

        // 7. Soft-Knee Vocal Compressor (6 dB knee + accurate GR dB readout)
        if (compEn && ratioSafe > 1.01f) {
            float ax = std::fabs(x);
            gVocal.compEnv = (ax > gVocal.compEnv)
                ? compAtt * gVocal.compEnv + (1.0f - compAtt) * ax
                : compRel * gVocal.compEnv + (1.0f - compRel) * ax;

            float envDb = linToDb(gVocal.compEnv);
            float over = envDb - compThrDb;
            float grDb = 0.0f;
            float slope = 1.0f - (1.0f / ratioSafe);

            if (2.0f * over < -kneeWidth) {
                grDb = 0.0f;
            } else if (2.0f * std::fabs(over) <= kneeWidth) {
                float y = over + kneeWidth * 0.5f;
                grDb = -slope * (y * y) / (2.0f * kneeWidth);
            } else {
                grDb = -over * slope;
            }
            grDb = clampf(grDb, -24.0f, 0.0f);
            float targetLin = dbToLin(grDb);
            float cc = (targetLin < gVocal.compGrLin) ? compAtt : compRel;
            gVocal.compGrLin = cc * gVocal.compGrLin + (1.0f - cc) * targetLin;
            x *= gVocal.compGrLin * makeupLin;

            if (grDb < blockGrDb) blockGrDb = grDb;
        } else {
            gVocal.compGrLin = 1.0f;
        }

        // 8. Clean transparent safety ceiling (keeps normal singing untouched)
        x = softLimit(x);
        data[i] = x;

        // 9. Real 7-Band RTA energy analyzer (post-EQ/dynamics)
        for (int b = 0; b < 7; ++b) {
            float bp = std::fabs(gVocal.rtaBp[b].process(x));
            gVocal.rtaEnv[b] = (bp > gVocal.rtaEnv[b])
                ? rtaAtt * gVocal.rtaEnv[b] + (1.0f - rtaAtt) * bp
                : rtaRel * gVocal.rtaEnv[b] + (1.0f - rtaRel) * bp;
            if (gVocal.rtaEnv[b] > blockRtaPeak[b]) blockRtaPeak[b] = gVocal.rtaEnv[b];
        }
    }

    gVocal.lastCompGrDb.store(blockGrDb, std::memory_order_relaxed);
    gVocal.lastGateClosed.store(!gVocal.gateOpen, std::memory_order_relaxed);
    for (int b = 0; b < 7; ++b) {
        // Map band RMS/peak to pleasing 0..1 visual meter height
        float norm = clampf(std::pow(blockRtaPeak[b] * 2.4f, 0.72f), 0.0f, 1.0f);
        gVocal.rtaLevels[b].store(norm, std::memory_order_relaxed);
    }

}

extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeProcessVocalBlock(
    JNIEnv* env, jobject,
    jfloatArray buffer, jint count,
    jfloat gainLin,
    jboolean hpfEn,
    jboolean eqEn,
    jboolean clarityEn, jfloat clarityAmt,
    jboolean gateEn, jfloat gateThr,
    jboolean deEssEn, jfloat deEssAmt,
    jboolean compEn, jfloat compThrDb, jfloat compRatio, jfloat compMakeupDb
) {
    if (!buffer || count <= 0) return;
    jfloat* data = env->GetFloatArrayElements(buffer, nullptr);
    if (!data) return;
    processVocalBufferInternal(
        data, count, gainLin,
        hpfEn == JNI_TRUE, eqEn == JNI_TRUE,
        clarityEn == JNI_TRUE, clarityAmt,
        gateEn == JNI_TRUE, gateThr,
        deEssEn == JNI_TRUE, deEssAmt,
        compEn == JNI_TRUE, compThrDb, compRatio, compMakeupDb
    );
    env->ReleaseFloatArrayElements(buffer, data, 0);
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeGetCompGrDb(JNIEnv*, jobject) {
    return gVocal.lastCompGrDb.load(std::memory_order_relaxed);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeIsGateClosed(JNIEnv*, jobject) {
    return gVocal.lastGateClosed.load(std::memory_order_relaxed) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeGetRtaLevels(JNIEnv* env, jobject, jfloatArray outArr) {
    if (!outArr) return;
    jsize len = env->GetArrayLength(outArr);
    if (len < 7) return;
    jfloat tmp[7];
    for (int i = 0; i < 7; ++i) {
        tmp[i] = gVocal.rtaLevels[i].load(std::memory_order_relaxed);
    }
    env->SetFloatArrayRegion(outArr, 0, 7, tmp);
}

// ==================== NATIVE SMART HARMONY JNI ====================
extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeHarmonyReset(JNIEnv*, jobject) {
    gHarmony.reset();
}

extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeHarmonyProcessBlock(
    JNIEnv* env, jobject,
    jfloatArray inMono,
    jfloatArray outL,
    jfloatArray outR,
    jint count,
    jint mode,
    jint keyRoot,     // -1 = Fixed Chromatic, 0..11 = C..B
    jint scaleType,   // 0 = Major, 1 = Minor
    jfloat tone01,    // 0.0 (Warm) .. 1.0 (Bright)
    jfloat spread01,  // 0.0 (Mono) .. 1.0 (Wide Stereo)
    jfloat humanize01 // 0.0 (Tight) .. 1.0 (Lush micro-detune + Haas)
) {
    if (!inMono || !outL || !outR || count <= 0) return;

    jfloat* inPtr = env->GetFloatArrayElements(inMono, nullptr);
    jfloat* lPtr = env->GetFloatArrayElements(outL, nullptr);
    jfloat* rPtr = env->GetFloatArrayElements(outR, nullptr);
    if (!inPtr || !lPtr || !rPtr) {
        if (inPtr) env->ReleaseFloatArrayElements(inMono, inPtr, JNI_ABORT);
        if (lPtr) env->ReleaseFloatArrayElements(outL, lPtr, JNI_ABORT);
        if (rPtr) env->ReleaseFloatArrayElements(outR, rPtr, JNI_ABORT);
        return;
    }

    gHarmony.updateToneFilters(clampf(tone01, 0.0f, 1.0f), mode);
    const float sp = clampf(spread01, 0.0f, 1.0f);
    const float hum = clampf(humanize01, 0.0f, 1.0f);
    const float sr = gHarmony.sampleRate;
    const float ratioSmooth = std::exp(-1.0f / (0.016f * sr));
    const float lfoInc = kTwoPi * 0.45f / sr;
    const int haasDelayL = clampf((6.0f + 9.0f * hum) * 0.001f * sr, 1.0f, NativeHarmonyState::kHaasSize - 2.0f);
    const int haasDelayR = clampf((11.0f + 13.0f * hum) * 0.001f * sr, 1.0f, NativeHarmonyState::kHaasSize - 2.0f);

    float targetSemi[3] = { 4.0f, 7.0f, -12.0f };
    gHarmony.resolveTargetSemitones(mode, keyRoot, scaleType, targetSemi);
    gHarmony.lastTargetSemi.store(static_cast<int>(std::round(targetSemi[0])), std::memory_order_relaxed);

    for (int i = 0; i < count; ++i) {
        // 1. Pre-condition harmony send (cuts rumble & harsh "sss" before pitch-shifting)
        float dry = gHarmony.preLp.process(gHarmony.preHp.process(inPtr[i]));
        gHarmony.ring[gHarmony.writeIdx] = dry;

        // 2. Feed decimated pitch detector
        gHarmony.pitchDecimAccum += dry;
        if (++gHarmony.pitchDecimCount >= gHarmony.pitchDecimFactor) {
            gHarmony.pitchBuf[gHarmony.pitchWriteIdx] = gHarmony.pitchDecimAccum / static_cast<float>(gHarmony.pitchDecimFactor);
            gHarmony.pitchWriteIdx = (gHarmony.pitchWriteIdx + 1) & NativeHarmonyState::kPitchMask;
            gHarmony.pitchDecimAccum = 0.0f;
            gHarmony.pitchDecimCount = 0;
            if (++gHarmony.pitchHopCounter >= 64) {
                gHarmony.pitchHopCounter = 0;
                gHarmony.detectPitchIfReady();
                gHarmony.resolveTargetSemitones(mode, keyRoot, scaleType, targetSemi);
                gHarmony.lastTargetSemi.store(static_cast<int>(std::round(targetSemi[0])), std::memory_order_relaxed);
            }
        }

        // 3. Subtle humanize drift (+/- up to 6 cents)
        float lfo = std::sin(gHarmony.lfoPhase);
        gHarmony.lfoPhase += lfoInc;
        if (gHarmony.lfoPhase >= kTwoPi) gHarmony.lfoPhase -= kTwoPi;
        float drift = lfo * hum * 0.06f; // in semitones

        // 4. Smoothly slew pitch ratios (musical glide, zero zipper clicks)
        float r0Target = gHarmony.semiToRatio(targetSemi[0] + drift);
        float r1Target = gHarmony.semiToRatio(targetSemi[1] - drift);
        float r2Target = gHarmony.semiToRatio(targetSemi[2]);
        gHarmony.curRatio[0] = gHarmony.curRatio[0] * ratioSmooth + r0Target * (1.0f - ratioSmooth);
        gHarmony.curRatio[1] = gHarmony.curRatio[1] * ratioSmooth + r1Target * (1.0f - ratioSmooth);
        gHarmony.curRatio[2] = gHarmony.curRatio[2] * ratioSmooth + r2Target * (1.0f - ratioSmooth);

        // 5. Render voices & stereo pan
        float vl = 0.0f;
        float vr = 0.0f;
        if (mode == 4 || mode == 6 || mode == 8) {
            // Stereo Dual Voices: DUO / DBL / WIDE5
            float v0 = gHarmony.stepVoice(0, gHarmony.curRatio[0]);
            float v1 = gHarmony.stepVoice(1, gHarmony.curRatio[1]);
            float gain = (mode == 6) ? 0.65f : 0.72f;
            float mono = (v0 + v1) * 0.5f;
            vl = (mono + (v0 - mono) * sp) * gain;
            vr = (mono + (v1 - mono) * sp) * gain;
        } else if (mode == 7) {
            // 3-Voice Lush Stereo CHOIR (+3rd L, +5th R, OCT- subtle center support)
            float v0 = gHarmony.stepVoice(0, gHarmony.curRatio[0]);
            float v1 = gHarmony.stepVoice(1, gHarmony.curRatio[1]);
            float v2 = gHarmony.stepVoice(2, gHarmony.curRatio[2]) * 0.42f;
            float mono = (v0 + v1) * 0.5f;
            vl = (mono + (v0 - mono) * sp + v2) * 0.62f;
            vr = (mono + (v1 - mono) * sp + v2) * 0.62f;
        } else {
            // Single voice (+3rd, -3rd, +5th, OCT+, OCT-) with subtle stereo Haas width
            float v0 = gHarmony.stepVoice(0, gHarmony.curRatio[0]);
            vl = v0;
            vr = v0;
        }

        // 6. Micro-Haas stereo decorrelation for lush studio backing feel
        gHarmony.haasL[gHarmony.haasIdx] = vl;
        gHarmony.haasR[gHarmony.haasIdx] = vr;
        float dL = gHarmony.haasL[(gHarmony.haasIdx - haasDelayL) & NativeHarmonyState::kHaasMask];
        float dR = gHarmony.haasR[(gHarmony.haasIdx - haasDelayR) & NativeHarmonyState::kHaasMask];
        gHarmony.haasIdx = (gHarmony.haasIdx + 1) & NativeHarmonyState::kHaasMask;

        float wetL = vl * (1.0f - sp * 0.45f) + dL * (sp * 0.45f);
        float wetR = vr * (1.0f - sp * 0.45f) + dR * (sp * 0.45f);

        // 7. Post-harmony formant/tone shelf
        lPtr[i] = softLimit(gHarmony.toneShelfL.process(wetL));
        rPtr[i] = softLimit(gHarmony.toneShelfR.process(wetR));

        gHarmony.writeIdx = (gHarmony.writeIdx + 1) & NativeHarmonyState::kRingMask;
    }

    env->ReleaseFloatArrayElements(inMono, inPtr, JNI_ABORT);
    env->ReleaseFloatArrayElements(outL, lPtr, 0);
    env->ReleaseFloatArrayElements(outR, rPtr, 0);
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeGetHarmonyDetectedHz(JNIEnv*, jobject) {
    return gHarmony.lastDetectedHz.load(std::memory_order_relaxed);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeGetHarmonyTargetSemi(JNIEnv*, jobject) {
    return gHarmony.lastTargetSemi.load(std::memory_order_relaxed);
}

// ==================== NATIVE STEREO 7-BAND MUSIC EQ & KARAOKE DSP ====================
extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeMusicInit(JNIEnv*, jobject, jint sampleRate) {
    gMusic.applySampleRate(static_cast<float>(sampleRate));
    gMusic.reset();
}

extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeMusicReset(JNIEnv*, jobject) {
    gMusic.reset();
}

extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeMusicSyncEq(
    JNIEnv*, jobject,
    jfloat subF, jfloat subDb,
    jfloat lowF, jfloat lowDb,
    jfloat lmF, jfloat lmDb,
    jfloat midF, jfloat midDb,
    jfloat umF, jfloat umDb,
    jfloat prF, jfloat prDb,
    jfloat hiF, jfloat hiDb
) {
    const float fs[7] = { subF, lowF, lmF, midF, umF, prF, hiF };
    const float gs[7] = { subDb, lowDb, lmDb, midDb, umDb, prDb, hiDb };
    for (int i = 0; i < 7; ++i) {
        gMusic.targetEqFreq[i].store(fs[i], std::memory_order_relaxed);
        gMusic.targetEqGain[i].store(gs[i], std::memory_order_relaxed);
    }
    gMusic.dirty.store(true, std::memory_order_release);
}

extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeMusicSyncEqQ(
    JNIEnv*, jobject,
    jfloat q0, jfloat q1, jfloat q2, jfloat q3, jfloat q4, jfloat q5, jfloat q6
) {
    const float qs[7] = { q0, q1, q2, q3, q4, q5, q6 };
    for (int i = 0; i < 7; ++i) {
        gMusic.targetEqQ[i].store(clampf(qs[i], 0.35f, 6.0f), std::memory_order_relaxed);
    }
    gMusic.dirty.store(true, std::memory_order_release);
}

extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeMusicProcessStereo(
    JNIEnv* env, jobject,
    jfloatArray interleaved, jint frames,
    jfloat gainLin, jboolean eqEn
) {
    if (!interleaved || frames <= 0) return;
    gMusic.smoothAndUpdateFilters();

    jfloat* data = env->GetFloatArrayElements(interleaved, nullptr);
    if (!data) return;

    for (int i = 0; i < frames; ++i) {
        float l = gMusic.dcL.process(data[i * 2] * gainLin);
        float r = gMusic.dcR.process(data[i * 2 + 1] * gainLin);
        if (eqEn) {
            for (int b = 0; b < 7; ++b) {
                l = gMusic.eqL[b].process(l);
                r = gMusic.eqR[b].process(r);
            }
        }
        data[i * 2] = softLimit(l);
        data[i * 2 + 1] = softLimit(r);
    }
    env->ReleaseFloatArrayElements(interleaved, data, 0);
}

extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeMusicProcessStereoEx(
    JNIEnv* env, jobject,
    jfloatArray interleaved, jint frames,
    jfloat gainLin, jboolean eqEn,
    jfloat vocalCut01,
    jfloat bassPunch01,
    jfloat stereoWidth
) {
    if (!interleaved || frames <= 0) return;
    gMusic.smoothAndUpdateFilters();

    const float bp = clampf(bassPunch01, 0.0f, 1.0f);
    if (std::fabs(bp - gMusic.lastSubPunch) > 0.01f) {
        gMusic.subPunchL.setPeaking(gMusic.sampleRate, 72.0f, bp * 5.5f, 0.9f);
        gMusic.subPunchR.setPeaking(gMusic.sampleRate, 72.0f, bp * 5.5f, 0.9f);
        gMusic.lastSubPunch = bp;
    }

    jfloat* data = env->GetFloatArrayElements(interleaved, nullptr);
    if (!data) return;

    const float vc = clampf(vocalCut01, 0.0f, 1.0f);
    const float w = clampf(stereoWidth, 0.0f, 1.8f);

    for (int i = 0; i < frames; ++i) {
        float l = gMusic.dcL.process(data[i * 2] * gainLin);
        float r = gMusic.dcR.process(data[i * 2 + 1] * gainLin);

        // Optional Karaoke Center Vocal Cut with Bass & Air Preservation
        if (vc > 0.01f) {
            float mid = (l + r) * 0.5f;
            float side = (l - r) * 0.5f;
            // Isolate only the vocal band (~190 Hz .. 5.6 kHz) in the center Mid signal
            float midVocal = gMusic.vcMidLp.process(gMusic.vcMidHp.process(mid));
            float midKept = mid - midVocal * (vc * 0.92f);
            float sideBoost = side * (1.0f + vc * 0.25f);
            l = midKept + sideBoost;
            r = midKept - sideBoost;
        }

        // 7-Band Stereo Parametric EQ
        if (eqEn) {
            for (int b = 0; b < 7; ++b) {
                l = gMusic.eqL[b].process(l);
                r = gMusic.eqR[b].process(r);
            }
        }

        // Musical Sub-Bass Punch
        if (bp > 0.01f) {
            l = gMusic.subPunchL.process(l);
            r = gMusic.subPunchR.process(r);
        }

        // M/S Stereo Widener
        if (std::fabs(w - 1.0f) > 0.01f) {
            float mid = (l + r) * 0.5f;
            float side = (l - r) * 0.5f * w;
            l = mid + side;
            r = mid - side;
        }

        data[i * 2] = softLimit(l);
        data[i * 2 + 1] = softLimit(r);
    }
    env->ReleaseFloatArrayElements(interleaved, data, 0);
}


// ============================================================================
// GLADMIX v1.2.0 — NATIVE C++17 AAUDIO FULL-DUPLEX LOW-LATENCY ENGINE
// Direct mic -> C++ DSP (shared processVocalBufferInternal) -> stereo FX ->
// speaker with zero Java/JNI buffer copies on the real-time audio callback.
// ============================================================================
#include <aaudio/AAudio.h>

namespace {

struct AaComb {
    float buf[2400]{};
    int len = 1200;
    int pos = 0;
    float lp = 0.0f;
    void setLen(int n) { len = std::max(64, std::min(n, 2399)); if (pos >= len) pos = 0; }
    void reset() { std::memset(buf, 0, sizeof(buf)); pos = 0; lp = 0.0f; }
    inline float tick(float x, float fb, float damp) {
        float y = buf[pos];
        lp = y + (lp - y) * damp;
        buf[pos] = x + lp * fb;
        if (++pos >= len) pos = 0;
        return y;
    }
};

struct AaAllpass {
    float buf[600]{};
    int len = 240;
    int pos = 0;
    void setLen(int n) { len = std::max(32, std::min(n, 599)); if (pos >= len) pos = 0; }
    void reset() { std::memset(buf, 0, sizeof(buf)); pos = 0; }
    inline float tick(float x) {
        float b = buf[pos];
        float y = -x + b;
        buf[pos] = x + b * 0.5f;
        if (++pos >= len) pos = 0;
        return y;
    }
};

struct AaudioEngineState {
    AAudioStream* inStream = nullptr;
    AAudioStream* outStream = nullptr;
    std::atomic<bool> running{false};
    int sampleRate = 48000;

    std::atomic<float> gainLin{2.0f};
    std::atomic<bool> hpfEn{true};
    std::atomic<bool> eqEn{true};
    std::atomic<bool> clarityEn{true};
    std::atomic<float> clarityAmt{0.35f};
    std::atomic<bool> gateEn{true};
    std::atomic<float> gateThr{0.015f};
    std::atomic<bool> deEssEn{false};
    std::atomic<float> deEssAmt{0.4f};
    std::atomic<bool> compEn{true};
    std::atomic<float> compThrDb{-16.0f};
    std::atomic<float> compRatio{3.0f};
    std::atomic<float> compMakeupDb{5.0f};

    std::atomic<float> vocalGain{1.0f};
    std::atomic<float> vocalPan{0.0f};
    std::atomic<float> masterGainL{1.0f};
    std::atomic<float> masterGainR{1.0f};
    std::atomic<float> reverbSend{0.26f};
    std::atomic<float> reverbMix{0.28f};
    std::atomic<float> reverbRoom{0.55f};
    std::atomic<float> echoSend{0.14f};
    std::atomic<float> echoMix{0.20f};
    std::atomic<float> echoFeedback{0.32f};
    std::atomic<float> echoDelayMs{260.0f};

    std::atomic<float> outPeakL{0.0f};
    std::atomic<float> outPeakR{0.0f};
    std::atomic<float> vocalPeak{0.0f};
    std::atomic<float> estLatencyMs{0.0f};

    static constexpr uint64_t kInputRingCapacity = 16384;
    float inBuf[1024]{};
    float inputRing[kInputRingCapacity]{};
    std::atomic<uint64_t> inputWritePos{0};
    std::atomic<uint64_t> inputReadPos{0};
    float echoBuf[48000]{};
    int echoPos = 0;
    float echoLp = 0.0f;
    AaComb combL[2], combR[2];
    AaAllpass apL, apR;

    void initFx(int sr) {
        sampleRate = (sr > 8000) ? sr : 48000;
        const float sc = static_cast<float>(sampleRate) / 48000.0f;
        combL[0].setLen(static_cast<int>(1187 * sc));
        combL[1].setLen(static_cast<int>(1699 * sc));
        combR[0].setLen(static_cast<int>(1231 * sc));
        combR[1].setLen(static_cast<int>(1747 * sc));
        apL.setLen(static_cast<int>(241 * sc));
        apR.setLen(static_cast<int>(277 * sc));
        combL[0].reset(); combL[1].reset();
        combR[0].reset(); combR[1].reset();
        apL.reset(); apR.reset();
        std::memset(echoBuf, 0, sizeof(echoBuf));
        inputWritePos.store(0, std::memory_order_relaxed);
        inputReadPos.store(0, std::memory_order_relaxed);
        std::memset(inputRing, 0, sizeof(inputRing));
        echoPos = 0;
        echoLp = 0.0f;
    }
};

static AaudioEngineState gAa;

static inline float aaSoftLimit(float x) {
    if (!std::isfinite(x)) return 0.0f;
    const float ax = std::fabs(x);
    if (ax <= 0.85f) return x;
    const float sign = (x >= 0.0f) ? 1.0f : -1.0f;
    return sign * (0.85f + 0.15f * std::tanh((ax - 0.85f) / 0.15f));
}

static aaudio_data_callback_result_t gladmixAaudioInCallback(
    AAudioStream* /*stream*/, void* userData, void* audioData, int32_t numFrames
) {
    auto* st = static_cast<AaudioEngineState*>(userData);
    const auto* input = static_cast<const float*>(audioData);
    if (!st || !input || numFrames <= 0) return AAUDIO_CALLBACK_RESULT_CONTINUE;
    uint64_t write = st->inputWritePos.load(std::memory_order_relaxed);
    const uint64_t read = st->inputReadPos.load(std::memory_order_acquire);
    const uint64_t freeFrames = AaudioEngineState::kInputRingCapacity - (write - read);
    const int32_t framesToCopy = static_cast<int32_t>(std::min<uint64_t>(
        static_cast<uint64_t>(numFrames), freeFrames));
    for (int32_t i = 0; i < framesToCopy; ++i) {
        st->inputRing[(write + static_cast<uint64_t>(i)) &
            (AaudioEngineState::kInputRingCapacity - 1)] = input[i];
    }
    st->inputWritePos.store(write + static_cast<uint64_t>(framesToCopy), std::memory_order_release);
    return AAUDIO_CALLBACK_RESULT_CONTINUE;
}

static aaudio_data_callback_result_t gladmixAaudioOutCallback(
    AAudioStream* /*stream*/, void* userData, void* audioData, int32_t numFrames
) {
    auto* st = static_cast<AaudioEngineState*>(userData);
    auto* out = static_cast<float*>(audioData);
    if (!st || !out || numFrames <= 0) return AAUDIO_CALLBACK_RESULT_CONTINUE;

    const float vGain = st->vocalGain.load(std::memory_order_relaxed);
    const float vPan = std::max(-1.0f, std::min(1.0f, st->vocalPan.load(std::memory_order_relaxed)));
    const float panL = std::cos((vPan + 1.0f) * 0.78539816f);
    const float panR = std::sin((vPan + 1.0f) * 0.78539816f);
    const float mL = st->masterGainL.load(std::memory_order_relaxed);
    const float mR = st->masterGainR.load(std::memory_order_relaxed);
    const float revAmt = st->reverbSend.load(std::memory_order_relaxed) * st->reverbMix.load(std::memory_order_relaxed);
    const float revFb = 0.50f + 0.36f * std::max(0.0f, std::min(1.0f, st->reverbRoom.load(std::memory_order_relaxed)));
    const float dlyAmt = st->echoSend.load(std::memory_order_relaxed) * st->echoMix.load(std::memory_order_relaxed);
    const float dlyFb = std::max(0.0f, std::min(0.82f, st->echoFeedback.load(std::memory_order_relaxed)));
    const int dlySamples = std::max(64, std::min(47900, static_cast<int>(st->echoDelayMs.load(std::memory_order_relaxed) * 0.001f * st->sampleRate)));

    float peakL = 0.0f, peakR = 0.0f, vPeak = 0.0f;
    int32_t offset = 0;
    while (offset < numFrames) {
        const int32_t frames = std::min<int32_t>(1024, numFrames - offset);
        const uint64_t read = st->inputReadPos.load(std::memory_order_relaxed);
        const uint64_t write = st->inputWritePos.load(std::memory_order_acquire);
        const int32_t available = static_cast<int32_t>(std::min<uint64_t>(
            static_cast<uint64_t>(frames), write - read));
        for (int32_t i = 0; i < available; ++i) {
            st->inBuf[i] = st->inputRing[(read + static_cast<uint64_t>(i)) &
                (AaudioEngineState::kInputRingCapacity - 1)];
        }
        if (available < frames) {
            std::memset(st->inBuf + available, 0, static_cast<size_t>(frames - available) * sizeof(float));
        }
        st->inputReadPos.store(read + static_cast<uint64_t>(available), std::memory_order_release);

        processVocalBufferInternal(
            st->inBuf, frames,
            st->gainLin.load(std::memory_order_relaxed),
            st->hpfEn.load(std::memory_order_relaxed),
            st->eqEn.load(std::memory_order_relaxed),
            st->clarityEn.load(std::memory_order_relaxed),
            st->clarityAmt.load(std::memory_order_relaxed),
            st->gateEn.load(std::memory_order_relaxed),
            st->gateThr.load(std::memory_order_relaxed),
            st->deEssEn.load(std::memory_order_relaxed),
            st->deEssAmt.load(std::memory_order_relaxed),
            st->compEn.load(std::memory_order_relaxed),
            st->compThrDb.load(std::memory_order_relaxed),
            st->compRatio.load(std::memory_order_relaxed),
            st->compMakeupDb.load(std::memory_order_relaxed)
        );
        for (int32_t i = 0; i < frames; ++i) {
            const float dry = st->inBuf[i] * vGain;
            vPeak = std::max(vPeak, std::fabs(dry));
            float dlyOut = 0.0f;
            if (dlyAmt > 0.001f) {
                int rIdx = st->echoPos - dlySamples;
                if (rIdx < 0) rIdx += 48000;
                dlyOut = st->echoBuf[rIdx];
                st->echoLp = st->echoLp * 0.55f + dlyOut * 0.45f;
                st->echoBuf[st->echoPos] = dry + st->echoLp * dlyFb;
                if (++st->echoPos >= 48000) st->echoPos = 0;
            }
            float revL = 0.0f, revR = 0.0f;
            if (revAmt > 0.001f) {
                const float revIn = dry + dlyOut * 0.25f;
                revL = (st->combL[0].tick(revIn, revFb, 0.28f) + st->combL[1].tick(revIn, revFb, 0.30f)) * 0.35f;
                revR = (st->combR[0].tick(revIn, revFb, 0.28f) + st->combR[1].tick(revIn, revFb, 0.30f)) * 0.35f;
                revL = st->apL.tick(revL); revR = st->apR.tick(revR);
            }
            const float l = aaSoftLimit((dry * panL + dlyOut * dlyAmt + revL * revAmt) * mL);
            const float r = aaSoftLimit((dry * panR + dlyOut * dlyAmt + revR * revAmt) * mR);
            out[(offset + i) * 2] = l; out[(offset + i) * 2 + 1] = r;
            peakL = std::max(peakL, std::fabs(l)); peakR = std::max(peakR, std::fabs(r));
        }
        offset += frames;
    }
    st->outPeakL.store(peakL, std::memory_order_relaxed);
    st->outPeakR.store(peakR, std::memory_order_relaxed);
    st->vocalPeak.store(vPeak, std::memory_order_relaxed);
    return AAUDIO_CALLBACK_RESULT_CONTINUE;
}

static void gladmixStopAaudioInternal() {
    gAa.running.store(false, std::memory_order_release);
    if (gAa.outStream) {
        AAudioStream_requestStop(gAa.outStream);
        AAudioStream_close(gAa.outStream);
        gAa.outStream = nullptr;
    }
    if (gAa.inStream) {
        AAudioStream_requestStop(gAa.inStream);
        AAudioStream_close(gAa.inStream);
        gAa.inStream = nullptr;
    }
    gAa.outPeakL.store(0.0f, std::memory_order_relaxed);
    gAa.outPeakR.store(0.0f, std::memory_order_relaxed);
    gAa.vocalPeak.store(0.0f, std::memory_order_relaxed);
}

} // namespace

extern "C" JNIEXPORT jboolean JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeAaudioStart(
    JNIEnv*, jobject,
    jint sampleRate, jint bufferMode, jint inputDeviceId, jint outputDeviceId
) {
    gladmixStopAaudioInternal();
    gAa.initFx(sampleRate);

    AAudioStreamBuilder* outBuilder = nullptr;
    if (AAudio_createStreamBuilder(&outBuilder) != AAUDIO_OK || !outBuilder) return JNI_FALSE;
    AAudioStreamBuilder_setDirection(outBuilder, AAUDIO_DIRECTION_OUTPUT);
    AAudioStreamBuilder_setSampleRate(outBuilder, sampleRate);
    AAudioStreamBuilder_setChannelCount(outBuilder, 2);
    AAudioStreamBuilder_setFormat(outBuilder, AAUDIO_FORMAT_PCM_FLOAT);
    AAudioStreamBuilder_setPerformanceMode(outBuilder, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
    AAudioStreamBuilder_setSharingMode(outBuilder, AAUDIO_SHARING_MODE_EXCLUSIVE);
    if (outputDeviceId > 0) AAudioStreamBuilder_setDeviceId(outBuilder, outputDeviceId);
    AAudioStreamBuilder_setDataCallback(outBuilder, gladmixAaudioOutCallback, &gAa);

    aaudio_result_t res = AAudioStreamBuilder_openStream(outBuilder, &gAa.outStream);
    if (res != AAUDIO_OK) {
        AAudioStreamBuilder_setSharingMode(outBuilder, AAUDIO_SHARING_MODE_SHARED);
        res = AAudioStreamBuilder_openStream(outBuilder, &gAa.outStream);
    }
    AAudioStreamBuilder_delete(outBuilder);
    if (res != AAUDIO_OK || !gAa.outStream) { gladmixStopAaudioInternal(); return JNI_FALSE; }

    const int32_t outSr = AAudioStream_getSampleRate(gAa.outStream);
    const int32_t outBurst = std::max<int32_t>(32, AAudioStream_getFramesPerBurst(gAa.outStream));
    // Keep the low-latency path at two hardware bursts; SAFE uses three for stability.
    const int32_t mult = (bufferMode == 2) ? 3 : 2;
    AAudioStream_setBufferSizeInFrames(gAa.outStream, outBurst * mult);
    gAa.initFx(outSr);

    AAudioStreamBuilder* inBuilder = nullptr;
    if (AAudio_createStreamBuilder(&inBuilder) != AAUDIO_OK || !inBuilder) { gladmixStopAaudioInternal(); return JNI_FALSE; }
    AAudioStreamBuilder_setDirection(inBuilder, AAUDIO_DIRECTION_INPUT);
    AAudioStreamBuilder_setSampleRate(inBuilder, outSr);
    AAudioStreamBuilder_setChannelCount(inBuilder, 1);
    AAudioStreamBuilder_setFormat(inBuilder, AAUDIO_FORMAT_PCM_FLOAT);
    AAudioStreamBuilder_setPerformanceMode(inBuilder, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
    AAudioStreamBuilder_setSharingMode(inBuilder, AAUDIO_SHARING_MODE_EXCLUSIVE);
    AAudioStreamBuilder_setInputPreset(inBuilder, AAUDIO_INPUT_PRESET_UNPROCESSED);
    AAudioStreamBuilder_setDataCallback(inBuilder, gladmixAaudioInCallback, &gAa);
    if (inputDeviceId > 0) AAudioStreamBuilder_setDeviceId(inBuilder, inputDeviceId);

    res = AAudioStreamBuilder_openStream(inBuilder, &gAa.inStream);
    if (res != AAUDIO_OK) {
        AAudioStreamBuilder_setSharingMode(inBuilder, AAUDIO_SHARING_MODE_SHARED);
        AAudioStreamBuilder_setInputPreset(inBuilder, AAUDIO_INPUT_PRESET_VOICE_RECOGNITION);
        res = AAudioStreamBuilder_openStream(inBuilder, &gAa.inStream);
    }
    AAudioStreamBuilder_delete(inBuilder);
    if (res != AAUDIO_OK || !gAa.inStream) { gladmixStopAaudioInternal(); return JNI_FALSE; }

    const int32_t inBurst = std::max<int32_t>(32, AAudioStream_getFramesPerBurst(gAa.inStream));
    AAudioStream_setBufferSizeInFrames(gAa.inStream, inBurst * mult);
    const int32_t actualOutFrames = std::max<int32_t>(outBurst, AAudioStream_getBufferSizeInFrames(gAa.outStream));
    const int32_t actualInFrames = std::max<int32_t>(inBurst, AAudioStream_getBufferSizeInFrames(gAa.inStream));
    const float latMs = (static_cast<float>(actualOutFrames + actualInFrames) * 1000.0f) / static_cast<float>(outSr > 0 ? outSr : 48000);
    gAa.estLatencyMs.store(latMs, std::memory_order_relaxed);

    gAa.running.store(true, std::memory_order_release);
    if (AAudioStream_requestStart(gAa.inStream) != AAUDIO_OK ||
        AAudioStream_requestStart(gAa.outStream) != AAUDIO_OK) {
        gladmixStopAaudioInternal();
        return JNI_FALSE;
    }
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeAaudioStop(JNIEnv*, jobject) {
    gladmixStopAaudioInternal();
}

extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeAaudioSyncParams(
    JNIEnv*, jobject,
    jfloat gainLin,
    jboolean hpfEn, jboolean eqEn,
    jboolean clarityEn, jfloat clarityAmt,
    jboolean gateEn, jfloat gateThr,
    jboolean deEssEn, jfloat deEssAmt,
    jboolean compEn, jfloat compThrDb, jfloat compRatio, jfloat compMakeupDb,
    jfloat vocalGain, jfloat vocalPan,
    jfloat masterGainL, jfloat masterGainR,
    jfloat reverbSend, jfloat reverbMix, jfloat reverbRoom,
    jfloat echoSend, jfloat echoMix, jfloat echoFeedback, jfloat echoDelayMs
) {
    gAa.gainLin.store(gainLin, std::memory_order_relaxed);
    gAa.hpfEn.store(hpfEn == JNI_TRUE, std::memory_order_relaxed);
    gAa.eqEn.store(eqEn == JNI_TRUE, std::memory_order_relaxed);
    gAa.clarityEn.store(clarityEn == JNI_TRUE, std::memory_order_relaxed);
    gAa.clarityAmt.store(clarityAmt, std::memory_order_relaxed);
    gAa.gateEn.store(gateEn == JNI_TRUE, std::memory_order_relaxed);
    gAa.gateThr.store(gateThr, std::memory_order_relaxed);
    gAa.deEssEn.store(deEssEn == JNI_TRUE, std::memory_order_relaxed);
    gAa.deEssAmt.store(deEssAmt, std::memory_order_relaxed);
    gAa.compEn.store(compEn == JNI_TRUE, std::memory_order_relaxed);
    gAa.compThrDb.store(compThrDb, std::memory_order_relaxed);
    gAa.compRatio.store(compRatio, std::memory_order_relaxed);
    gAa.compMakeupDb.store(compMakeupDb, std::memory_order_relaxed);
    gAa.vocalGain.store(vocalGain, std::memory_order_relaxed);
    gAa.vocalPan.store(vocalPan, std::memory_order_relaxed);
    gAa.masterGainL.store(masterGainL, std::memory_order_relaxed);
    gAa.masterGainR.store(masterGainR, std::memory_order_relaxed);
    gAa.reverbSend.store(reverbSend, std::memory_order_relaxed);
    gAa.reverbMix.store(reverbMix, std::memory_order_relaxed);
    gAa.reverbRoom.store(reverbRoom, std::memory_order_relaxed);
    gAa.echoSend.store(echoSend, std::memory_order_relaxed);
    gAa.echoMix.store(echoMix, std::memory_order_relaxed);
    gAa.echoFeedback.store(echoFeedback, std::memory_order_relaxed);
    gAa.echoDelayMs.store(echoDelayMs, std::memory_order_relaxed);
}

extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeAaudioGetTelemetry(JNIEnv* env, jobject, jfloatArray outArr) {
    if (!outArr) return;
    jsize len = env->GetArrayLength(outArr);
    if (len < 4) return;
    jfloat buf[4] = {
        gAa.outPeakL.load(std::memory_order_relaxed),
        gAa.outPeakR.load(std::memory_order_relaxed),
        gAa.vocalPeak.load(std::memory_order_relaxed),
        gAa.estLatencyMs.load(std::memory_order_relaxed)
    };
    env->SetFloatArrayRegion(outArr, 0, 4, buf);
}
