package com.seacat.grumhome;

/**
 * 🗺️ 손 체크포인트(카메라 0~1) → 화면(0~1) 좌표 매핑.
 *
 * v1.0.13: 커서의 기준점(체크포인트)이 **검지 끝(#8) → 엄지**로 옮겨갔어요.
 * - 검지는 엄지에 대려고 굽히거나 주먹을 쥐면 안쪽·아래로 말려서 커서가 같이 쏠렸어요.
 * - 엄지는 그때도 거의 제자리예요 → **엄지로 겨냥한 자리에서** 검지를 붙이거나 주먹을 쥐어도 커서가 안 움직여요.
 * - 체크포인트 = 엄지 끝(#4) 0.65 + 엄지 관절(#3) 0.35.
 *
 * 🎯 엄지는 검지보다 해부학적으로 **아래(+y)·안쪽**에 있어요. 그래서 엄지 좌표를 그대로 화면에 비추면
 *   커서가 실제로 가리키는 자리보다 아래로 처져요. {@link #aim} 의 **보정(aim fix)** 이 그 차이를 되돌려요:
 *   · 보정 = (가리키던 검지 자리 − 엄지 체크포인트). 검지가 **펴진 '가리키는 자세'에서만** 재고,
 *     검지를 굽히거나 주먹을 쥐면 그 값 그대로 **얼려** 둬요 → 클릭하는 동안 커서 이탈 0.
 *   · 보정 크기는 {@link #AIM_FIX_MAX}(카메라의 22%)로 묶어 한쪽으로 쏠려 반대쪽 끝에 못 닿는 일이 없게 해요.
 *   · 가운데(0.5)는 그대로 0.5라, 편한 자세에서 가운데를 가리키면 커서도 화면 한가운데예요.
 *
 * v1.0.12: 가로(X)도 세로처럼 '구간표'로 바꿨어요 (카메라 22% → 화면 0, 78% → 화면 1).
 *
 * v1.0.16: 세로(Y) 구간표를 **완만하게** 다시 그렸어요.
 * - v1.0.15까지는 카메라 50%→72%, 53%→85%, 56%→96.5%로 아래쪽 기울기가 **4.3배**까지 치솟았어요.
 *   그래서 손을 조금만 내려도 커서가 화면 아래로 '쏠' 하고 미끄러졌고, 그 구간에서 손떨림도 4배로 보였어요.
 *
 * ✋ v1.0.20: "아래 바까지 너무 순식간에 내려가서 위치조절이 쉽지 않아" 제보 → 세로를 한 번 더 넓고 고르게.
 * - 손이 움직여야 하는 카메라 세로 구간을 0.64 → **0.70** 으로 넓히고(약 9% 더 여유),
 *   아래쪽 기울기 최대값을 2.2 → **1.63** 으로 낮췄어요(손떨림이 화면에서 보이는 배율도 같이 줄어요).
 *   · 카메라 45% → 화면 0.50(가운데) · 59% → 0.70 · 65% → 0.785 · 71% → 0.87 · 76% → 0.935 · 80% → 바닥(1.0)
 *   · 독(0.88)은 카메라 **71.8%** 에서 닿아요 (v1.0.16은 64.5%) — 예전에는 손을 조금만 내려도 독까지
 *     '쏠' 하고 미끄러졌는데, 이제 그 7%만큼을 실제로 더 내려야 해요. 그래서 아래 바에서 한 칸씩 조준하기 쉬워요.
 *   · 위쪽(화면 0~0.7)은 예전과 거의 같은 기울기(1.36~1.45배)라 올릴 때 답답하지 않아요.
 *   · 여기에 {@link PrecisionZone} 이 화면 0.65 아래에서 커서 속도를 절반쯤으로 늦춰요(정밀 모드).
 * - 화면 비율(ROI)마다 이 표의 입력 범위를 그대로 옮겨 써요 — 곡선 모양은 모든 기기에서 같아요.
 *
 * 📱 (v1.0.16) 화면 비율 자동 ROI: 기기 모양에 따라 쓸 수 있는 카메라 범위를 조금씩 바꿔요.
 *   · 좁고 긴 화면(폴드 접힘, aspect < 0.52): 세로를 넓게 / 가로는 좁게(작은 손 움직임으로 화면 폭)
 *   · 보통 세로(0.52~0.72): 지금까지의 범위 그대로
 *   · 폴드 펼침·정사각(0.72~1.18): 가로를 조금 좁게, 세로도 살짝 좁게
 *   · 태블릿·폴드 가로(> 1.18): 넓은 가로를 세밀하게(가로 넓게) / 세로는 좁게(적게 내려도 바닥)
 *   ROI 는 표의 입력 범위만 옮겨요(곡선 모양은 그대로) → 감각이 갑자기 바뀌지 않아요.
 *
 * 속도(🎯 느림/빠름)·좌우반전은 **매핑 전에** 적용해요: 느리게 두어도 손을 조금 더 옮기면 끝까지 닿아요.
 */
final class HandMap {
    private HandMap() { }

    /** 🖐️ 체크포인트 = 엄지: 엄지 끝(#4) 0.65 + 엄지 관절(#3) 0.35 */
    static final float THUMB_TIP_W = 0.65f, THUMB_IP_W = 0.35f;
    /** 가리키던 자리로 옮기는 보정의 최대 크기(카메라 비율) — 이보다 크면 보정을 잘라요 */
    static final float AIM_FIX_MAX = 0.22f;
    /** 보정을 다시 잴 수 있는 '검지가 펴진 가리키는 자세' 문턱: 엄지-검지 거리(손바닥 크기 기준). */
    static final float AIM_MIN_SEP = 0.70f;
    /** 처음 한 번은 조금 더 너그럽게(0.55) */
    static final float AIM_MIN_SEP_FIRST = 0.55f;
    /** 보정이 한 프레임에 움직일 수 있는 최대 (카메라 비율) */
    static final float AIM_FIX_STEP = 0.0007f;

    /** 가로 구간표: (속도·감도 적용 뒤) 카메라 x → 화면 x (단조 증가, 구간 사이는 직선) */
    static final float[] X_IN  = {0.19f, 0.22f, 0.30f, 0.38f, 0.50f, 0.62f, 0.70f, 0.78f, 0.81f};
    static final float[] X_OUT = {0.00f, 0.00f, 0.14f, 0.31f, 0.50f, 0.69f, 0.86f, 1.00f, 1.00f};

    /** 세로 구간표: 카메라 y → 화면 y — v1.0.20에서 범위를 넓히고 아래쪽을 고르게 폈어요 */
    static final float[] Y_IN  = {0.10f, 0.20f, 0.30f, 0.38f, 0.45f, 0.52f, 0.59f, 0.65f, 0.71f, 0.76f, 0.80f};
    static final float[] Y_OUT = {0.00f, 0.14f, 0.28f, 0.40f, 0.50f, 0.60f, 0.70f, 0.785f, 0.87f, 0.935f, 1.00f};

    /** (v1.0.20) 아래쪽 기울기(화면%/카메라%) 최대값 — 시험·안내용 */
    static float maxSlopeBelow(float from) {
        float m = 0f;
        for (int i = 1; i < Y_IN.length; i++) {
            if (Y_IN[i - 1] < from) continue;
            m = Math.max(m, (Y_OUT[i] - Y_OUT[i - 1]) / (Y_IN[i] - Y_IN[i - 1]));
        }
        return m;
    }

    /** 하단 독이 있는지 확인할 때 쓰는 '바닥' 문턱 (화면 비율) */
    static final float DOCK_TOP = 0.88f;

    /** 🖐️ (v1.0.18) 손바닥은 손끝보다 덜 움직여요(회전 중심) → 화면 끝에 닿도록 조금 더 키워 매핑해요 */
    static final float PALM_GAIN = 1.14f;

    /** 🪜 화면 하단 보강을 시작하는 y — 이 아래로 내려갈수록 커서를 더 무겁게 담고 보정을 얼려요 */
    static final float DEEP_TOP = 0.62f;

    /** 이 자리가 화면 하단(독 근처)에서 얼마나 깊은가: 0 = 0.62 위 · 1 = 화면 바닥 */
    static float deepK(float screenY) {
        float k = (screenY - DEEP_TOP) / (1f - DEEP_TOP);
        return k < 0 ? 0 : (k > 1 ? 1 : k);
    }

    /** 예전 직선 가로 여백 (참고용 · 시험 스크립트가 '예전보다 넓어졌는지' 견줄 때 써요) */
    static final float PAD_X_OLD = 0.16f;

    /* ───────── 📱 화면 비율 자동 ROI ───────── */

    /** 쓸 카메라 범위(0~1). 기본값은 표의 입력 범위와 같아서 '보정 없음'이에요. */
    static final class Roi {
        final float x0, x1, y0, y1;
        Roi(float x0in, float x1in, float y0in, float y1in) { x0 = x0in; x1 = x1in; y0 = y0in; y1 = y1in; }
        float xw() { return x1 - x0; }
        float yw() { return y1 - y0; }
    }

    /** 기본(보통 세로 폰): 표의 입력 범위 그대로 */
    static final Roi ROI_DEFAULT = new Roi(X_IN[0], X_IN[X_IN.length - 1], Y_IN[0], Y_IN[Y_IN.length - 1]);
    /** 좁고 긴 화면(Z 폴드 접힘): 세로를 넓게, 가로는 좁게 */
    static final Roi ROI_NARROW = new Roi(0.23f, 0.77f, 0.07f, 0.79f);
    /** 폴드 펼침·정사각: 가로를 조금 좁게 */
    static final Roi ROI_SQUARE = new Roi(0.21f, 0.79f, 0.10f, 0.72f);
    /** 태블릿·폴드 가로: 가로를 넓게(세밀), 세로는 좁게(적게 내려도 바닥) */
    static final Roi ROI_WIDE = new Roi(0.16f, 0.84f, 0.12f, 0.69f);

    /** 화면 가로/세로 비율로 기기 모양을 골라요 */
    static Roi roiFor(float aspect) {
        if (aspect <= 0f) return ROI_DEFAULT;
        if (aspect < 0.52f) return ROI_NARROW;
        if (aspect < 0.72f) return ROI_DEFAULT;
        if (aspect <= 1.18f) return ROI_SQUARE;
        return ROI_WIDE;
    }

    /** 기기 모양 이름 (안내·시험용) */
    static String roiName(float aspect) {
        if (aspect <= 0f) return "기본";
        if (aspect < 0.52f) return "좁고 긴 화면";
        if (aspect < 0.72f) return "보통 세로";
        if (aspect <= 1.18f) return "펼친 화면";
        return "가로 화면";
    }

    /** ROI 창 안의 값(0~1)을 표의 입력 범위(lo~hi)로 옮겨요 (창 밖은 끝에 붙어요) */
    static float intoTable(float v, float a, float b, float lo, float hi) {
        float t = (v - a) / Math.max(1e-4f, b - a);
        t = clamp01(t);
        return lo + t * (hi - lo);
    }

    /* ───────── 🖐️ (v1.0.18) 손바닥 기준 좌표 ───────── */

    /** 손바닥 중심 x = 손목(#0) + 네 MCP(#5·#9·#13·#17) 평균 (평활한 63칸 배열) */
    static float palmX(float[] s) { return (s[0] + s[15] + s[27] + s[39] + s[51]) / 5f; }

    /** 손바닥 중심 y */
    static float palmY(float[] s) { return (s[1] + s[16] + s[28] + s[40] + s[52]) / 5f; }

    /** 손바닥은 손끝보다 덜 움직여요(회전 중심) → 가운데를 기준으로 조금 펴서 매핑해요 */
    static float palmInputX(float v) { return 0.5f + (v - 0.5f) * PALM_GAIN; }

    static float palmInputY(float v) { return 0.5f + (v - 0.5f) * PALM_GAIN; }

    /** 손목→중지뿌리(#9) 각도(rad) — 손이 돌아간 기준 (PalmAim 이 기준 각도와 견줘요) */
    static float roll(float[] s) {
        return (float) Math.atan2(s[9 * 3 + 1] - s[1], s[9 * 3] - s[0]);
    }

    /* ───────── 🖐️ 체크포인트 좌표 (v1.0.13~17 엄지 기준 · 기록용) ───────── */

    /** 🖐️ 엄지 체크포인트 x (평활한 63칸 배열: 21점 × x,y,z) */
    static float thumbX(float[] s) { return s[4 * 3] * THUMB_TIP_W + s[3 * 3] * THUMB_IP_W; }

    /** 🖐️ 엄지 체크포인트 y */
    static float thumbY(float[] s) { return s[4 * 3 + 1] * THUMB_TIP_W + s[3 * 3 + 1] * THUMB_IP_W; }

    /** 가리키던 검지 자리 x (v1.0.12 커서와 같은 값: 검지 끝 0.85 + DIP 0.15) */
    static float indexX(float[] s) { return s[8 * 3] * 0.85f + s[7 * 3] * 0.15f; }

    /** 가리키던 검지 자리 y */
    static float indexY(float[] s) { return s[8 * 3 + 1] * 0.85f + s[7 * 3 + 1] * 0.15f; }

    /** 보정 크기 제한: 한쪽으로 쏠려 반대쪽 끝에 못 닿는 일이 없게 */
    static float clampFix(float v) {
        return v < -AIM_FIX_MAX ? -AIM_FIX_MAX : (v > AIM_FIX_MAX ? AIM_FIX_MAX : v);
    }

    /** 체크포인트 + 보정 = 화면에 비출 조준점 (카메라 0~1 밖으로 넘치지 않아요) */
    static float aim(float p, float fix) { return clamp01(p + fix); }

    /** 보정이 한 프레임에 움직이는 몫: want 쪽으로 {@link #AIM_FIX_STEP}까지 (커서가 흐르지 않게) */
    static float stepFix(float cur, float want) {
        float d = want - cur;
        if (d > AIM_FIX_STEP) d = AIM_FIX_STEP;
        else if (d < -AIM_FIX_STEP) d = -AIM_FIX_STEP;
        return clamp01(cur + d);
    }

    /* ───────── 🗺️ 매핑 ───────── */

    /** 커서 x: 가로 구간표를 직선으로 이어 읽어요 (0.22 → 0.00, 0.78 → 1.00) */
    static float x(float v) {
        return table(X_IN, X_OUT, v);
    }

    /** 커서 y: 세로 구간표를 직선으로 이어 읽어요 */
    static float y(float v) {
        return table(Y_IN, Y_OUT, v);
    }

    /** 구간표 읽기: 표 밖은 양 끝 값에 붙어요(화면 밖으로 넘치지 않아요) */
    private static float table(float[] in, float[] out, float v) {
        if (v <= in[0]) return out[0];
        for (int i = 1; i < in.length; i++) {
            if (v <= in[i]) {
                float t = (v - in[i - 1]) / (in[i] - in[i - 1]);
                return clamp01(out[i - 1] + (out[i] - out[i - 1]) * t);
            }
        }
        return out[out.length - 1];
    }

    /**
     * 🎯 커서 속도·감도·반전까지 한 번에: 가운데(0.5)를 기준으로 손 움직임을 늘리거나 줄인 뒤 매핑해요.
     * 속도를 **매핑 전에** 적용하므로, 느리게(0.7배) 두어도 손을 조금 더 움직이면 화면 끝·독까지 그대로 닿아요.
     */
    static float x(float v, float speed, float gain, boolean flip) {
        return x(v, speed, gain, flip, ROI_DEFAULT);
    }

    static float y(float v, float speed, float gain, boolean flip) {
        return y(v, speed, gain, flip, ROI_DEFAULT);
    }

    /** 📱 기기 모양(ROI)까지 반영한 매핑 */
    static float x(float v, float speed, float gain, boolean flip, Roi roi) {
        float t = 0.5f + (v - 0.5f) * speed * gain;
        float m = x(intoTable(t, roi.x0, roi.x1, X_IN[0], X_IN[X_IN.length - 1]));
        return flip ? 1f - m : m;
    }

    static float y(float v, float speed, float gain, boolean flip, Roi roi) {
        float t = 0.5f + (v - 0.5f) * speed * gain;
        float m = y(intoTable(t, roi.y0, roi.y1, Y_IN[0], Y_IN[Y_IN.length - 1]));
        return flip ? 1f - m : m;
    }

    static float clamp01(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }
}
