package com.seacat.grumhome;

/**
 * 🔮 (v1.0.16) 0.2초 손 놓침 예측 이어주기 — 빠른 손동작·일시 가림에도 커서가 뚝 끊기지 않게.
 *
 * 왜 필요한가요
 * - 손을 빨리 휘두르면 MediaPipe가 1~3프레임(0.03~0.1초) 손을 놓쳐요. 예전에는 그 순간 커서가
 *   그 자리에 얼어붙었다가, 손이 다시 잡히면 새 자리로 '툭' 튀었어요(끊김·튐).
 * - 마지막 속도 벡터를 0.85씩 줄여 가며 최대 6프레임(0.2초)까지 자리를 이어 가요.
 *   · 0.85 감쇠라 3프레임이면 속도의 절반(0.61배) — 실제 손이 멈췄으면 자연스럽게 서요.
 *   · 6프레임을 넘으면(진짜로 손이 사라짐) 예측을 멈추고 '손 안 보임' 상태로 넘어가요.
 * - 커서만 움직이고 클릭·끌기 시작은 하지 않아요(없는 손으로 누르면 안 되니까).
 *   단, 이미 끌고 있는 중(DRAG)이면 예측 좌표로 끌기를 이어 가 손가락이 끊기지 않게 해요.
 */
final class LostCoast {
    /** 이어 가는 최대 프레임 (30fps 기준 6프레임 ≈ 0.2초) */
    static final int MAX_FRAMES = 6;
    /** 프레임마다 속도에 곱하는 감쇠 */
    static final float DECAY = 0.85f;

    private int frames = MAX_FRAMES + 1;      // 처음엔 꺼져 있어요
    private float vx = 0, vy = 0;

    /** 손을 잃은 순간: 지금 속도(화면 비율/초)를 기억하고 예측을 시작해요 */
    void arm(float vxPerSec, float vyPerSec) {
        vx = vxPerSec; vy = vyPerSec; frames = 0;
    }

    void reset() { frames = MAX_FRAMES + 1; vx = 0; vy = 0; }

    int frames() { return frames; }
    boolean inUse() { return frames <= MAX_FRAMES; }
    float vx() { return vx; }
    float vy() { return vy; }

    /**
     * 한 프레임 예측: 지금 자리에서 속도만큼(감쇠 적용 전 속도) 움직인 뒤 속도를 0.85배로 줄여요.
     * 예측을 그만둘 때(6프레임 초과)는 null.
     */
    float[] step(float x, float y, float dt) {
        if (frames > MAX_FRAMES) return null;
        frames++;
        if (dt < 0.008f) dt = 0.008f; else if (dt > 0.12f) dt = 0.12f;
        float nx = HandMap.clamp01(x + vx * dt);
        float ny = HandMap.clamp01(y + vy * dt);
        vx *= DECAY; vy *= DECAY;
        if (frames > MAX_FRAMES) return null;
        return new float[]{nx, ny};
    }

    /** n프레임 뒤 남는 속도 비율 (시험·설명용) */
    static float decayAfter(int n) {
        float k = 1f;
        for (int i = 0; i < n; i++) k *= DECAY;
        return k;
    }
}
