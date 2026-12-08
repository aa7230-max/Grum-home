package com.seacat.grumhome;

/**
 * 🗺️ 손끝(카메라 0~1) → 화면(0~1) 좌표 매핑.
 *
 * v1.0.12: 가로(X)도 세로처럼 '구간표'로 바꿨어요.
 * - 예전(v1.0.11)은 가로가 **직선**(좌우 16%만 잘라 씀)이라, 손을 0.35~0.65 사이로만 움직이면
 *   화면의 27%~73% 밖에 누를 수 없었어요 → "아래는 잘 내려오는데 양옆으로는 잘 안 된다"의 원인.
 * - 이제 카메라 가로 **22%(0.22) → 화면 0.00, 78%(0.78) → 화면 1.00** 이에요.
 *   즉 자연스럽게 손을 조금만 옆으로 옮겨도 화면 양 끝 아이콘까지 닿아요.
 *   가운데는 기울기를 조금 눅여(≈1.6배) 정밀 조준이 살아 있고, 바깥 8%는 기울기를 올려(≈2.1배)
 *   맨 끝(가장자리 아이콘·독 끝)까지 여유롭게 닿아요. 0.22 밖은 화면 끝에 붙어 있어요(넘치지 않아요).
 * - 세로(Y)는 v1.0.11 그대로예요: 카메라 세로 **54%에서 화면 0.88(독), 56%에서 0.97, 58%에서 0.98, 60%에서 바닥(1.0)**.
 *   위쪽은 예전과 거의 같아요(카메라 35% ≈ 화면 30%). 조준 감각이 바뀌지 않아요.
 *
 * 속도(🎯 느림/빠름)·좌우반전은 **매핑 전에** 적용해요: 느리게 두어도 손을 조금 더 옮기면 끝까지 닿아요.
 */
final class HandMap {
    private HandMap() { }

    /** 가로 구간표: (속도·감도 적용 뒤) 카메라 x → 화면 x (단조 증가, 구간 사이는 직선) */
    static final float[] X_IN  = {0.19f, 0.22f, 0.30f, 0.38f, 0.50f, 0.62f, 0.70f, 0.78f, 0.81f};
    static final float[] X_OUT = {0.00f, 0.00f, 0.14f, 0.31f, 0.50f, 0.69f, 0.86f, 1.00f, 1.00f};

    /** 세로 구간표: 카메라 y → 화면 y (단조 증가, 구간 사이는 직선) */
    static final float[] Y_IN  = {0.10f, 0.22f, 0.32f, 0.40f, 0.46f, 0.50f, 0.53f, 0.56f, 0.60f, 0.72f};
    static final float[] Y_OUT = {0.00f, 0.12f, 0.26f, 0.40f, 0.55f, 0.72f, 0.85f, 0.965f, 1.00f, 1.00f};

    /** 하단 독이 있는지 확인할 때 쓰는 '바닥' 문턱 (화면 비율) */
    static final float DOCK_TOP = 0.88f;

    /** 예전 직선 가로 여백 (참고용 · 시험 스크립트가 '예전보다 넓어졌는지' 견줄 때 써요) */
    static final float PAD_X_OLD = 0.16f;

    /** 커서 x: 가로 구간표를 직선으로 이어 읽어요 (0.22 → 0.00, 0.78 → 1.00) */
    static float x(float v) {
        return table(X_IN, X_OUT, v);
    }

    /** 커서 y: 세로 구간표를 직선으로 이어 읽어요 (아래로 갈수록 기울기가 커져 팔을 편하게 들어도 바닥까지 닿아요) */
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
     * (매핑 뒤에 곱하면 느림 설정에서 화면 끝이 영영 닿지 않아요)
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
