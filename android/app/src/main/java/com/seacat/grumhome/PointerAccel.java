package com.seacat.grumhome;

/**
 * ⚡ (v1.0.16) 속도 비례 가속 커서(포인터 가속) — 천천히는 0.75배 정밀, 빠르게는 1.45배 가속.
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
 */
final class PointerAccel {
    /** 느린 손: 정밀 조준 (0.75배) */
    static final float SLOW = 0.75f;
    /** 빠른 손: 크게 옮기기 (1.45배) */
    static final float FAST = 1.45f;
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

    void reset() { ready = false; px = Float.NaN; py = Float.NaN; sp = 0; lastGain = 1f; }

    /** 지금 배율 (시험에서도 씀) */
    float gain() { return lastGain; }
    float speed() { return sp; }

    /** 속도 v(카메라 비율/초) → 배율: SLOW..FAST 를 smoothstep 으로 */
    static float gainFor(float v) {
        float t = (v - V0) / (V1 - V0);
        if (t < 0f) t = 0f; else if (t > 1f) t = 1f;
        float s = t * t * (3f - 2f * t);         // S자 곡선
        return SLOW + (FAST - SLOW) * s;
    }

    /**
     * 한 프레임: 손(카메라) 좌표 raw 를 받아 가속을 적용한 커서 좌표를 돌려줘요.
     * dt 는 초 단위(0.02~0.10). 처음 한 프레임은 손 자리를 그대로 써요.
     */
    float[] step(float rx, float ry, float dt) {
        if (!ready) { x = rx; y = ry; px = rx; py = ry; ready = true; lastGain = SLOW; return new float[]{x, y}; }
        if (dt < 0.008f) dt = 0.008f; else if (dt > 0.12f) dt = 0.12f;
        float dx = rx - px, dy = ry - py;
        float v = (float) Math.hypot(dx, dy) / dt;
        sp += (v - sp) * 0.35f;                            // 속도도 조금 묶어 봐요(한 프레임 튐 방지)
        float g = gainFor(sp);
        // 손과 커서가 벌어졌으면(느리게 오래 밀어 뒤처졌으면) 따라잡기: 화면 끝까지 닿게
        float lag = (float) Math.hypot(rx - x, ry - y);
        if (lag > LAG) g = Math.min(FAST, Math.max(g, SLOW + (lag - LAG) * CATCH));
        x += dx * g; y += dy * g;
        if (x < 0f) x = 0f; else if (x > 1f) x = 1f;
        if (y < 0f) y = 0f; else if (y > 1f) y = 1f;
        px = rx; py = ry;
        lastGain = g;
        return new float[]{x, y};
    }
}
