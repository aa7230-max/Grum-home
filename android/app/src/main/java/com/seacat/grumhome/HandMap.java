package com.seacat.grumhome;

/**
 * 🗺️ 손끝(카메라 0~1) → 화면(0~1) 좌표 매핑.
 *
 * v1.0.11: 세로(Y) 매핑을 '구간표'로 바꿨어요.
 * - 예전(v1.0.10)은 화면 맨 아래(독·내비게이션)까지 닿으려면 손끝이 카메라 세로 66~70%까지
 *   내려와야 했어요. 팔을 편하게 든 자세에서는 거기까지 내리기 어려워서 **고정 바(독)가 있는
 *   앱의 맨 아랫줄을 누르지 못했어요.**
 * - 이제 카메라 세로 **53%만 내려와도 화면 85%, 55%면 93%, 58%면 98%, 60%면 바닥(100%)** 이에요.
 *   (구간표 Y_IN/Y_OUT 을 그대로 읽으면 돼요 — 시험 스크립트가 이 표로 확인해요)
 * - 위쪽은 예전과 거의 같아요(카메라 35% ≈ 화면 30%). 조준 감각이 바뀌지 않아요.
 *
 * 가로(X)는 예전처럼 좌우 16%만 잘라 써요: 손이 조금만 움직여도 화면 양 끝에 닿아요.
 */
final class HandMap {
    private HandMap() { }

    /** 좌우 여백 16% (카메라 가로의 가운데 68%가 화면 폭 전체) */
    static final float PAD_X = 0.16f;

    /** 세로 구간표: 카메라 y → 화면 y (단조 증가, 구간 사이는 직선) */
    static final float[] Y_IN  = {0.10f, 0.22f, 0.32f, 0.40f, 0.46f, 0.50f, 0.53f, 0.56f, 0.60f, 0.72f};
    static final float[] Y_OUT = {0.00f, 0.12f, 0.26f, 0.40f, 0.55f, 0.72f, 0.85f, 0.965f, 1.00f, 1.00f};

    /** 하단 독이 있는지 확인할 때 쓰는 '바닥' 문턱 (화면 비율) */
    static final float DOCK_TOP = 0.88f;

    /** 커서 x: 좌우 16%를 잘라 화면 폭 전체로 늘여요 */
    static float x(float v) {
        return clamp01((v - PAD_X) / (1f - 2f * PAD_X));
    }

    /** 커서 y: 구간표를 직선으로 이어 읽어요 (아래로 갈수록 기울기가 커져 팔을 편하게 들어도 바닥까지 닿아요) */
    static float y(float v) {
        if (v <= Y_IN[0]) return Y_OUT[0];
        for (int i = 1; i < Y_IN.length; i++) {
            if (v <= Y_IN[i]) {
                float t = (v - Y_IN[i - 1]) / (Y_IN[i] - Y_IN[i - 1]);
                return clamp01(Y_OUT[i - 1] + (Y_OUT[i] - Y_OUT[i - 1]) * t);
            }
        }
        return Y_OUT[Y_OUT.length - 1];
    }

    /**
     * 🎯 커서 속도·감도·반전까지 한 번에: 가운데(0.5)를 기준으로 손 움직임을 늘리거나 줄인 뒤 매핑해요.
     * 속도를 **매핑 전에** 적용하므로, 느리게(0.7배) 두어도 손을 조금 더 내리면 화면 끝·독까지 그대로 닿아요.
     * (매핑 뒤에 곱하면 느림 설정에서 화면 아래 12%가 영영 닿지 않아요)
     */
    static float x(float v, float speed, float gain, boolean flip) {
        float m = x(0.5f + (v - 0.5f) * speed * gain);
        return flip ? 1f - m : m;
    }

    static float y(float v, float speed, float gain, boolean flip) {
        float m = y(0.5f + (v - 0.5f) * speed * gain);
        return flip ? 1f - m : m;
    }

    static float clamp01(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }
}
