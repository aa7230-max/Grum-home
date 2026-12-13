package com.seacat.grumhome;

/**
 * ⚡ 속도 비례 가속 커서(포인터 가속) — 천천히는 0.75배 정밀, 빠르게는 1.45배 가속.
 *
 * 왜 이렇게 했나요
 * - 예전에는 손이 어디 있든 커서가 1:1로 따라가서, 작은 아이콘을 겨냥할 때는 손떨림이 그대로
 *   커서가 됐고(정밀 조준 어려움), 반대로 화면 반대편으로 크게 옮길 때는 손을 크게 휘둘러야 했어요.
 * - 마우스 포인터 가속과 같은 원리로 **손이 움직인 거리(증분)에 배율을 곱해** 쌓아요.
 *   위치에 배율을 곱하면 손을 멈췄을 때 커서가 가운데로 되돌아가 버리므로, 반드시 증분 적분이에요.
 *     커서 += (이번 손 위치 − 지난 손 위치) × gain(속도)
 * - gain 은 smoothstep S자 곡선이라 속도가 바뀌는 순간에도 배율이 툭 튀지 않아요(프레임 간 변화 < 0.2).
 * - 느리게 오래 밀면 커서가 손보다 뒤처지는데(0.75배), 그대로 두면 화면 끝에 못 닿아요.
 *   그래서 **손과 커서의 간격(lag)** 이 0.10을 넘으면 배율을 조금씩 올려 끝까지 닿게 해요(최대 1.45).
 * - 🧊 v1.0.20: 손이 멈춘 것을 알면 {@link #hold} 로 속도·기준점을 그 자리에 붙여 출렁임을 지워요.
 *
 * 🪜 v1.0.20 — 화면 아래(독 근처)에서는 **기어를 낮춰요** ({@link #setDeep}).
 * - 실기기 제보: "아래 바까지 너무 순식간에 내려가서 위치조절이 쉽지 않아".
 * - 원인을 재 보니 가속기가 이 구간에서 최대 1.45배까지 곱해, 손이 옮긴 거리의 **1.5배**를 커서가 갔어요.
 *   하단 매핑 기울기(1.6~1.9배)까지 얹히면 손을 조금만 내려도 커서가 독을 지나쳐 버렸어요.
 * - 그래서 화면 0.62 아래로 내려갈수록 느린 배율 0.75 → **0.62**, 빠른 배율 1.45 → **1.05** 로 낮춰요.
 *   (같은 손 놀림에 커서가 0.72배만 움직여 '묵직하고 차분한' 하단이 돼요. 끝 도달은 lag 따라잡기가 지켜요)
 */
final class PointerAccel {
    /** 느린 손: 정밀 조준 (0.75배) */
    static final float SLOW = 0.90f;   // (v1.0.24) 0.75 → 0.90
    /** 빠른 손: 크게 옮기기 (1.45배) */
    static final float FAST = 1.70f;   // (v1.0.24) 1.45 → 1.70: 손을 조금만 옮겨도 멀리
    /** 🪜 (v1.0.20) 화면 바닥에서의 느린 배율 (0.75 → 0.62) */
    static final float SLOW_DEEP = 0.75f;
    /** 🪜 (v1.0.20) 화면 바닥에서의 빠른 배율 (1.45 → 1.05) */
    static final float FAST_DEEP = 1.00f;
    /** 이 속도(카메라 비율/초)까지는 느림 — 손떨림·미세 조정 구간 */
    static final float V0 = 0.10f;
    /** 이 속도부터는 빠름 (카메라 비율/초) */
    static final float V1 = 1.10f;
    /** 이만큼 커서가 손보다 뒤처지면 배율을 올려 따라잡아요 (화면 끝 도달 보장) */
    static final float LAG = 0.10f;
    /** 따라잡기 계수 (lag 1.0 초과에서 최대) */
    static final float CATCH = 2.0f;

    private float x = 0.5f, y = 0.5f;
    private float px = Float.NaN, py = Float.NaN;
    private boolean ready = false;
    private float sp = 0;                       // 평활한 손 속도 (카메라 비율/초)
    private float lastGain = 1f;
    private float deep = 0f;                    // 0 = 보통 · 1 = 화면 바닥(독)

    void reset() { ready = false; px = Float.NaN; py = Float.NaN; sp = 0; lastGain = 1f; deep = 0f; }

    /** 🪜 (v1.0.20) 지금 커서가 화면 아래쪽 어디쯤인가 (0 = 0.62 위 · 1 = 바닥) — 내려갈수록 기어가 낮아요 */
    void setDeep(float k) { deep = k < 0f ? 0f : (k > 1f ? 1f : k); }

    float deep() { return deep; }

    /**
     * 🧊 (v1.0.20) 정지 잠금 — 커서를 **지금 자리에 붙잡아요**.
     *
     * 손이 멈춘 순간 가속기에는 (a) 아직 줄어들지 않은 속도(sp)와 (b) 손과 커서의 간격이 남아 있어요.
     * 그것을 그대로 두면 잠근 뒤에도 필터가 그 간격을 따라가며 미세하게 출렁여요.
     * 그래서 기준점(px,py)을 지금 손 자리로 옮기고 속도를 0으로 지워요 — 커서 위치(x,y)는 **그대로** 두어
     * 튀지 않아요 (가속기는 '증분 적분'이라 위치를 손 좌표로 맞추면 커서가 툭 튀어요).
     */
    void hold(float rx, float ry) {
        if (!ready) { x = rx; y = ry; ready = true; }
        px = rx; py = ry; sp = 0f;
        lastGain = slowNow();
    }

    /** 지금 배율 (시험에서도 씀) */
    float gain() { return lastGain; }
    float speed() { return sp; }

    private float slowNow() { return SLOW + (SLOW_DEEP - SLOW) * deep; }

    private float fastNow() { return FAST + (FAST_DEEP - FAST) * deep; }

    /** 속도 v(카메라 비율/초) → 배율: SLOW..FAST 를 smoothstep 으로 (하단에서는 SLOW_DEEP..FAST_DEEP) */
    static float gainFor(float v) { return gainFor(v, 0f); }

    static float gainFor(float v, float deepK) {
        float d = deepK < 0f ? 0f : (deepK > 1f ? 1f : deepK);
        float slow = SLOW + (SLOW_DEEP - SLOW) * d;
        float fast = FAST + (FAST_DEEP - FAST) * d;
        float t = (v - V0) / (V1 - V0);
        if (t < 0f) t = 0f; else if (t > 1f) t = 1f;
        float s = t * t * (3f - 2f * t);         // S자 곡선
        return slow + (fast - slow) * s;
    }

    /**
     * 한 프레임: 손(카메라) 좌표 raw 를 받아 가속을 적용한 커서 좌표를 돌려줘요.
     * dt 는 초 단위(0.02~0.10). 처음 한 프레임은 손 자리를 그대로 써요.
     */
    float[] step(float rx, float ry, float dt) {
        float slow = slowNow(), fast = fastNow();
        if (!ready) { x = rx; y = ry; px = rx; py = ry; ready = true; lastGain = slow; return new float[]{x, y}; }
        if (dt < 0.008f) dt = 0.008f; else if (dt > 0.12f) dt = 0.12f;
        float dx = rx - px, dy = ry - py;
        float v = (float) Math.hypot(dx, dy) / dt;
        sp += (v - sp) * 0.35f;                            // 속도도 조금 묶어 봐요(한 프레임 튐 방지)
        float g = gainFor(sp, deep);
        // 손과 커서가 벌어졌으면(느리게 오래 밀어 뒤처졌으면) 따라잡기: 화면 끝까지 닿게
        float lag = (float) Math.hypot(rx - x, ry - y);
        if (lag > LAG) g = Math.min(fast, Math.max(g, slow + (lag - LAG) * CATCH));
        x += dx * g; y += dy * g;
        if (x < 0f) x = 0f; else if (x > 1f) x = 1f;
        if (y < 0f) y = 0f; else if (y > 1f) y = 1f;
        px = rx; py = ry;
        lastGain = g;
        return new float[]{x, y};
    }
}
