package com.seacat.grumhome;

/**
 * 💡 (v1.0.16) 저조도 자동 밝기 보정 — 어두운 방·역광에서도 손 윤곽이 뭉개지지 않게.
 *
 * 어떻게 보정하나요 (두 단을 같이 써요)
 *  1) **게인(gain)**: 어두울수록 Y(밝기)에 곱하는 배율.  목표 밝기 120에 미치도록 올려요(최대 2.8배).
 *  2) **감마(gamma)**: 게인만 올리면 밝은 부분이 먼저 타 버려 손가락 사이 경계가 사라져요.
 *     어두운 픽셀을 더 크게 들어 올리는 감마 곡선(0.62~1.0)을 함께 써서 윤곽(대비)을 살려요.
 *       Y' = 255 × (Y/255)^(gamma) × gain   (gamma < 1 이면 어두운 쪽이 밝아져요)
 *  · 한 프레임에 256칸 표(LUT)를 만들어 두고 픽셀마다 한 번만 읽어요 — 프레임 비용 거의 0.
 *  · 밝은 곳(평균 120 이상)은 게인 1 · 감마 1 = **원본 그대로**예요.
 *  · 지난 프레임 평균 밝기로 이번 프레임 값을 정하고, 급한 밝기 변화(불 켜기·가림)에는 조금씩
 *    섞어(EMA) 놀라지 않게 해요.
 */
final class BrightnessFix {
    /** 보정 목표 평균 밝기 */
    static final float TARGET = 120f;
    /** 게인 상한 */
    static final float MAX_GAIN = 2.8f;
    /** 이보다 어두우면 감마를 가장 세게(0.62) */
    static final float DARK = 55f;
    /** 이 밝기부터는 보정 없음(1배) */
    static final float BRIGHT = 120f;

    private float gain = 1f, gamma = 1f;
    private final int[] lut = new int[256];

    float gain() { return gain; }
    float gamma() { return gamma; }

    /** 지난 프레임 평균 밝기(luma)로 게인·감마·표를 갱신해요 */
    void update(float luma) {
        float g = gainFor(luma), gm = gammaFor(luma);
        gain += (g - gain) * 0.35f;
        gamma += (gm - gamma) * 0.20f;
        fill(lut, gain, gamma);
    }

    /** 밝기(luma) → 게인 */
    static float gainFor(float luma) {
        if (luma >= BRIGHT) return 1f;
        float l = Math.max(18f, luma);
        float g = TARGET / l;
        return g < 1f ? 1f : (g > MAX_GAIN ? MAX_GAIN : g);
    }

    /** 밝기(luma) → 감마 (어두울수록 1보다 작아요) */
    static float gammaFor(float luma) {
        if (luma >= BRIGHT) return 1f;
        float t = (BRIGHT - Math.max(DARK, luma)) / (BRIGHT - DARK);     // 0(밝음) ~ 1(아주 어두움)
        if (t < 0f) t = 0f; else if (t > 1f) t = 1f;
        return 1f - 0.38f * t;                                            // 1.0 → 0.62
    }

    /** Y 한 값을 보정 (0~255) */
    static int y(int raw, float gain, float gamma) {
        if (raw <= 0) return 0;
        if (gain <= 1.0001f && Math.abs(gamma - 1f) < 0.001f) return raw > 255 ? 255 : raw;
        float v = raw / 255f;
        if (Math.abs(gamma - 1f) > 0.001f) v = (float) Math.pow(v, gamma);
        v *= gain;
        int out = Math.round(v * 255f);
        return out < 0 ? 0 : (out > 255 ? 255 : out);
    }

    /** 표 만들기: LUT[i] = y(i) */
    static void fill(int[] lut, float gain, float gamma) {
        for (int i = 0; i < 256; i++) lut[i] = y(i, gain, gamma);
    }

    int map(int raw) { return lut[raw < 0 ? 0 : (raw > 255 ? 255 : raw)]; }
}
