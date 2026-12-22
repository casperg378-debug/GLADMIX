#include <jni.h>
#include <cmath>
#include <algorithm>
#include <atomic>

namespace {

constexpr float kPi = 3.14159265358979323846f;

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

    void setHighPass(float sr, float freq, float q) {
        freq = std::clamp(freq, 20.0f, sr * 0.45f);
        q = std::max(0.2f, q);
        float w0 = 2.0f * kPi * freq / sr;
        float cosW = std::cos(w0);
        float alpha = std::sin(w0) / (2.0f * q);
        float a0 = 1.0f + alpha;
        float b0 = (1.0f + cosW) * 0.5f;
        float b1 = -(1.0f + cosW);
        float b2 = (1.0f + cosW) * 0.5f;
        float a1 = -2.0f * cosW;
        float a2 = 1.0f - alpha;
        c = { b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0 };
    }

    void setPeaking(float sr, float freq, float gainDb, float q) {
        freq = std::clamp(freq, 20.0f, sr * 0.45f);
        q = std::max(0.2f, q);
        float A = std::pow(10.0f, std::clamp(gainDb, -18.0f, 18.0f) / 40.0f);
        float w0 = 2.0f * kPi * freq / sr;
        float cosW = std::cos(w0);
        float alpha = std::sin(w0) / (2.0f * q);
        float a0 = 1.0f + alpha / A;
        float b0 = 1.0f + alpha * A;
        float b1 = -2.0f * cosW;
        float b2 = 1.0f - alpha * A;
        float a1 = -2.0f * cosW;
        float a2 = 1.0f - alpha / A;
        c = { b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0 };
    }

    void setLowShelf(float sr, float freq, float gainDb, float q) {
        freq = std::clamp(freq, 20.0f, sr * 0.45f);
        q = std::max(0.3f, q);
        float A = std::pow(10.0f, std::clamp(gainDb, -18.0f, 18.0f) / 40.0f);
        float w0 = 2.0f * kPi * freq / sr;
        float cosW = std::cos(w0);
        float sinW = std::sin(w0);
        float alpha = sinW / (2.0f * q);
        float sqA2 = 2.0f * std::sqrt(A) * alpha;
        float a0 = (A + 1.0f) + (A - 1.0f) * cosW + sqA2;
        float b0 = A * ((A + 1.0f) - (A - 1.0f) * cosW + sqA2);
        float b1 = 2.0f * A * ((A - 1.0f) - (A + 1.0f) * cosW);
        float b2 = A * ((A + 1.0f) - (A - 1.0f) * cosW - sqA2);
        float a1 = -2.0f * ((A - 1.0f) + (A + 1.0f) * cosW);
        float a2 = (A + 1.0f) + (A - 1.0f) * cosW - sqA2;
        c = { b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0 };
    }

    void setHighShelf(float sr, float freq, float gainDb, float q) {
        freq = std::clamp(freq, 20.0f, sr * 0.45f);
        q = std::max(0.3f, q);
        float A = std::pow(10.0f, std::clamp(gainDb, -18.0f, 18.0f) / 40.0f);
        float w0 = 2.0f * kPi * freq / sr;
        float cosW = std::cos(w0);
        float sinW = std::sin(w0);
        float alpha = sinW / (2.0f * q);
        float sqA2 = 2.0f * std::sqrt(A) * alpha;
        float a0 = (A + 1.0f) - (A - 1.0f) * cosW + sqA2;
        float b0 = A * ((A + 1.0f) + (A - 1.0f) * cosW + sqA2);
        float b1 = -2.0f * A * ((A - 1.0f) + (A + 1.0f) * cosW);
        float b2 = A * ((A + 1.0f) + (A - 1.0f) * cosW - sqA2);
        float a1 = 2.0f * ((A - 1.0f) - (A + 1.0f) * cosW);
        float a2 = (A + 1.0f) - (A - 1.0f) * cosW - sqA2;
        c = { b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0 };
    }
};

struct NativeVocalState {
    float sampleRate = 48000.0f;
    Biquad hpf;
    Biquad eq[7]; // Sub, Low, LowMid, Mid, UpperMid, Pres, High
    Biquad clarityHp;
    Biquad deEssBp;

    // Pending parameter buffer for lock-free UI -> audio thread updates
    std::atomic<bool> dirty{false};
    std::atomic<float> hpfFreq{85.0f};
    std::atomic<float> eqFreq[7];
    std::atomic<float> eqGain[7];

    // Dynamics envelopes
    float gateEnv = 0.0f;
    float gateGain = 1.0f;
    float deEssEnv = 0.0f;
    float compEnv = 0.0f;

    NativeVocalState() {
        const float defF[7] = { 65.0f, 160.0f, 380.0f, 1000.0f, 2200.0f, 4200.0f, 10000.0f };
        for (int i = 0; i < 7; ++i) {
            eqFreq[i].store(defF[i], std::memory_order_relaxed);
            eqGain[i].store(0.0f, std::memory_order_relaxed);
        }
        applySampleRate(48000.0f);
    }

    void applySampleRate(float sr) {
        sampleRate = std::max(8000.0f, sr);
        clarityHp.setHighPass(sampleRate, 3200.0f, 0.707f);
        deEssBp.setPeaking(sampleRate, 6800.0f, 6.0f, 2.2f);
        updateFilters();
    }

    void updateFilters() {
        hpf.setHighPass(sampleRate, std::clamp(hpfFreq.load(std::memory_order_relaxed), 40.0f, 220.0f), 0.707f);
        eq[0].setLowShelf(sampleRate, std::clamp(eqFreq[0].load(std::memory_order_relaxed), 30.0f, 120.0f),
                          eqGain[0].load(std::memory_order_relaxed), 0.707f);
        eq[1].setPeaking(sampleRate, std::clamp(eqFreq[1].load(std::memory_order_relaxed), 70.0f, 280.0f),
                         eqGain[1].load(std::memory_order_relaxed), 1.1f);
        eq[2].setPeaking(sampleRate, std::clamp(eqFreq[2].load(std::memory_order_relaxed), 180.0f, 750.0f),
                         eqGain[2].load(std::memory_order_relaxed), 1.35f);
        eq[3].setPeaking(sampleRate, std::clamp(eqFreq[3].load(std::memory_order_relaxed), 550.0f, 2000.0f),
                         eqGain[3].load(std::memory_order_relaxed), 1.1f);
        eq[4].setPeaking(sampleRate, std::clamp(eqFreq[4].load(std::memory_order_relaxed), 1300.0f, 4000.0f),
                         eqGain[4].load(std::memory_order_relaxed), 1.3f);
        eq[5].setPeaking(sampleRate, std::clamp(eqFreq[5].load(std::memory_order_relaxed), 2400.0f, 7500.0f),
                         eqGain[5].load(std::memory_order_relaxed), 1.25f);
        eq[6].setHighShelf(sampleRate, std::clamp(eqFreq[6].load(std::memory_order_relaxed), 6000.0f, 16500.0f),
                           eqGain[6].load(std::memory_order_relaxed), 0.707f);
        dirty.store(false, std::memory_order_release);
    }

    void reset() {
        hpf.reset();
        for (int i = 0; i < 7; ++i) eq[i].reset();
        clarityHp.reset();
        deEssBp.reset();
        gateEnv = 0.0f;
        gateGain = 1.0f;
        deEssEnv = 0.0f;
        compEnv = 0.0f;
    }
};

NativeVocalState gState;

} // namespace

extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeInit(JNIEnv*, jobject, jint sampleRate) {
    gState.reset();
    gState.applySampleRate(static_cast<float>(sampleRate));
}

extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeReset(JNIEnv*, jobject) {
    gState.reset();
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
    gState.hpfFreq.store(hpfFreq, std::memory_order_relaxed);
    const float fs[7] = { subF, lowF, lmF, midF, umF, prF, hiF };
    const float gs[7] = { subDb, lowDb, lmDb, midDb, umDb, prDb, hiDb };
    for (int i = 0; i < 7; ++i) {
        gState.eqFreq[i].store(fs[i], std::memory_order_relaxed);
        gState.eqGain[i].store(gs[i], std::memory_order_relaxed);
    }
    gState.dirty.store(true, std::memory_order_release);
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
    if (gState.dirty.load(std::memory_order_acquire)) {
        gState.updateFilters();
    }

    jfloat* data = env->GetFloatArrayElements(buffer, nullptr);
    if (!data) return;

    const float sr = gState.sampleRate;
    const float gateAtt = std::exp(-1.0f / (0.002f * sr));
    const float gateRel = std::exp(-1.0f / (0.085f * sr));
    const float deAtt = std::exp(-1.0f / (0.002f * sr));
    const float deRel = std::exp(-1.0f / (0.045f * sr));
    const float compAtt = std::exp(-1.0f / (0.006f * sr));
    const float compRel = std::exp(-1.0f / (0.110f * sr));
    const float makeupLin = std::pow(10.0f, compMakeupDb / 20.0f);
    const float ratioSafe = std::max(1.0f, compRatio);
    const float clAmt = std::clamp(clarityAmt, 0.0f, 1.0f);
    const float dsAmt = std::clamp(deEssAmt, 0.0f, 1.0f);

    for (int i = 0; i < count; ++i) {
        float x = data[i] * gainLin;

        if (hpfEn) {
            x = gState.hpf.process(x);
        }

        if (eqEn) {
            for (int b = 0; b < 7; ++b) {
                x = gState.eq[b].process(x);
            }
        }

        if (clarityEn && clAmt > 0.001f) {
            float hi = gState.clarityHp.process(x);
            float excited = std::tanh(hi * (1.0f + clAmt * 2.2f)) * 0.42f * clAmt;
            x += excited;
        }

        if (gateEn && gateThr > 0.0001f) {
            float ax = std::fabs(x);
            gState.gateEnv = (ax > gState.gateEnv)
                ? gateAtt * gState.gateEnv + (1.0f - gateAtt) * ax
                : gateRel * gState.gateEnv + (1.0f - gateRel) * ax;
            float target = (gState.gateEnv >= gateThr) ? 1.0f : 0.02f;
            float coeff = (target > gState.gateGain) ? gateAtt : gateRel;
            gState.gateGain = coeff * gState.gateGain + (1.0f - coeff) * target;
            x *= gState.gateGain;
        }

        if (deEssEn && dsAmt > 0.001f) {
            float sib = gState.deEssBp.process(x);
            float as = std::fabs(sib);
            gState.deEssEnv = (as > gState.deEssEnv)
                ? deAtt * gState.deEssEnv + (1.0f - deAtt) * as
                : deRel * gState.deEssEnv + (1.0f - deRel) * as;
            float thr = 0.06f * (1.15f - dsAmt * 0.85f);
            if (gState.deEssEnv > thr) {
                float over = (gState.deEssEnv - thr) / (thr + 1e-4f);
                float gr = 1.0f / (1.0f + over * dsAmt * 2.4f);
                x *= std::clamp(gr, 0.25f, 1.0f);
            }
        }

        if (compEn) {
            float ax = std::fabs(x);
            gState.compEnv = (ax > gState.compEnv)
                ? compAtt * gState.compEnv + (1.0f - compAtt) * ax
                : compRel * gState.compEnv + (1.0f - compRel) * ax;
            float envDb = 20.0f * std::log10(std::max(gState.compEnv, 1e-5f));
            float grDb = 0.0f;
            if (envDb > compThrDb) {
                float over = envDb - compThrDb;
                grDb = -over * (1.0f - 1.0f / ratioSafe);
            }
            float grLin = std::pow(10.0f, grDb / 20.0f);
            x *= grLin * makeupLin;
        }

        // Gentle safety ceiling against harsh digital clipping
        data[i] = std::tanh(x);
    }

    env->ReleaseFloatArrayElements(buffer, data, 0);
}

// ==================== NATIVE STEREO 7-BAND MUSIC EQ ====================
namespace {

struct NativeMusicState {
    float sampleRate = 48000.0f;
    Biquad eqL[7];
    Biquad eqR[7];
    std::atomic<bool> dirty{false};
    std::atomic<float> eqFreq[7];
    std::atomic<float> eqGain[7];

    NativeMusicState() {
        const float defF[7] = { 60.0f, 150.0f, 360.0f, 1000.0f, 2400.0f, 4800.0f, 11000.0f };
        for (int i = 0; i < 7; ++i) {
            eqFreq[i].store(defF[i], std::memory_order_relaxed);
            eqGain[i].store(0.0f, std::memory_order_relaxed);
        }
        applySampleRate(48000.0f);
    }

    void applySampleRate(float sr) {
        sampleRate = std::max(8000.0f, sr);
        updateFilters();
    }

    void updateFilters() {
        const float qs[7] = { 0.707f, 1.0f, 1.2f, 1.0f, 1.2f, 1.15f, 0.707f };
        for (int b = 0; b < 7; ++b) {
            float f = eqFreq[b].load(std::memory_order_relaxed);
            float g = eqGain[b].load(std::memory_order_relaxed);
            if (b == 0) {
                eqL[b].setLowShelf(sampleRate, std::clamp(f, 30.0f, 140.0f), g, qs[b]);
                eqR[b].setLowShelf(sampleRate, std::clamp(f, 30.0f, 140.0f), g, qs[b]);
            } else if (b == 6) {
                eqL[b].setHighShelf(sampleRate, std::clamp(f, 6000.0f, 16500.0f), g, qs[b]);
                eqR[b].setHighShelf(sampleRate, std::clamp(f, 6000.0f, 16500.0f), g, qs[b]);
            } else {
                eqL[b].setPeaking(sampleRate, std::clamp(f, 60.0f, sampleRate * 0.42f), g, qs[b]);
                eqR[b].setPeaking(sampleRate, std::clamp(f, 60.0f, sampleRate * 0.42f), g, qs[b]);
            }
        }
        dirty.store(false, std::memory_order_release);
    }

    void reset() {
        for (int i = 0; i < 7; ++i) {
            eqL[i].reset();
            eqR[i].reset();
        }
    }
};

NativeMusicState gMusicState;

} // namespace

extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeMusicInit(JNIEnv*, jobject, jint sampleRate) {
    gMusicState.reset();
    gMusicState.applySampleRate(static_cast<float>(sampleRate));
}

extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeMusicReset(JNIEnv*, jobject) {
    gMusicState.reset();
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
        gMusicState.eqFreq[i].store(fs[i], std::memory_order_relaxed);
        gMusicState.eqGain[i].store(gs[i], std::memory_order_relaxed);
    }
    gMusicState.dirty.store(true, std::memory_order_release);
}

extern "C" JNIEXPORT void JNICALL
Java_com_lotus_mixmobile_NativeDsp_nativeMusicProcessStereo(
    JNIEnv* env, jobject,
    jfloatArray interleaved, jint frames,
    jfloat gainLin, jboolean eqEn
) {
    if (!interleaved || frames <= 0) return;
    if (gMusicState.dirty.load(std::memory_order_acquire)) {
        gMusicState.updateFilters();
    }
    jfloat* data = env->GetFloatArrayElements(interleaved, nullptr);
    if (!data) return;

    for (int i = 0; i < frames; ++i) {
        float l = data[i * 2] * gainLin;
        float r = data[i * 2 + 1] * gainLin;
        if (eqEn) {
            for (int b = 0; b < 7; ++b) {
                l = gMusicState.eqL[b].process(l);
                r = gMusicState.eqR[b].process(r);
            }
        }
        data[i * 2] = std::tanh(l);
        data[i * 2 + 1] = std::tanh(r);
    }
    env->ReleaseFloatArrayElements(interleaved, data, 0);
}
