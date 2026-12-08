package com.seacat.grumhome;

/**
 * 🔍 (v1.0.16) 공중 조그 스크롤 — 검지만 펴고 작은 원을 그리면 그 방향으로 술술 스크롤해요.
 *
 * 왜 필요한가요
 * - 긴 페이지를 손 커서로 끌어 내리려면 팔을 크게, 여러 번 움직여야 해요. 마우스의 '조그 휠'처럼
 *   작은 원을 계속 돌리면 한 걸음씩 스크롤되면 팔이 편해요.
 * - **시계 방향 = 아래로, 반시계 방향 = 위로** (손으로 동그라미를 그리면 화면이 따라 흐르는 느낌).
 * - 검지 하나만 폈을 때만(다른 손가락은 접힘) 동작해요: ✊ 주먹 클릭·🤏 핀치 끌기와 겹치지 않아요.
 *   홈 화면의 블랙홀 원 그리기는 **손가락(터치)** 이 그리는 원이고, 이건 카메라 앞 **공중**의
 *   검지 원이라 서로 자리가 달라요. 앱 실행 중(런처가 아닐 때)에는 조그가 우선이에요.
 * - 한 걸음 = 31°(0.54rad). 반지름 18~150px 사이의 동그란 움직임만 세요(직선으로 흔든 것은 제외).
 * - 걸음 사이에는 최소 간격(0.09초)을 두어 손떨림으로 연속 스크롤이 새지 않게 해요.
 */
final class AirJog {
    /** 한 걸음 각도 (ra) — 약 31° */
    static final float STEP = 0.54f;
    /** 이 반지름(화면 비율)보다 작으면 손떨림, 크면 그냥 휘젓기로 봐요 */
    static final float R_MIN = 0.018f, R_MAX = 0.20f;
    /** 걸음 사이 최소 간격 (ms) */
    static final long GAP_MS = 90;
    /** 같은 방향이 이만큼 이어져야 조그로 인정 (한 걸음 반대 흔들림 무시) */
    static final int ARM_STEPS = 2;

    private float cx = Float.NaN, cy = Float.NaN;
    private float lastAng = Float.NaN;
    private float acc = 0;
    private long lastAt = 0;
    private int sameDir = 0;
    private int dir = 0;

    void reset() { cx = cy = Float.NaN; lastAng = Float.NaN; acc = 0; lastAt = 0; sameDir = 0; dir = 0; }

    float radius() { return Float.isNaN(cx) ? 0f : 0f; }
    boolean armed() { return sameDir >= ARM_STEPS; }
    int dir() { return dir; }

    /**
     * 이번 프레임 검지 끝 좌표(화면 0~1)를 넣어요.
     * @return +1 = 아래로 한 걸음, -1 = 위로 한 걸음, 0 = 아직
     */
    int feed(float x, float y, long now) {
        if (Float.isNaN(cx)) { cx = x; cy = y; lastAng = Float.NaN; return 0; }
        // 중심은 천천히 따라가요: 작은 원을 계속 그려도 중심이 흘러가지 않게
        cx += (x - cx) * 0.10f; cy += (y - cy) * 0.10f;
        float dx = x - cx, dy = y - cy;
        float r = (float) Math.hypot(dx, dy);
        if (r < R_MIN || r > R_MAX) { lastAng = Float.NaN; acc = 0; return 0; }
        float ang = (float) Math.atan2(dy, dx);
        if (Float.isNaN(lastAng)) { lastAng = ang; return 0; }
        float d = ang - lastAng;
        while (d > Math.PI) d -= 6.2832f;
        while (d < -Math.PI) d += 6.2832f;
        lastAng = ang;
        if (Math.abs(d) > 0.9f) { acc = 0; return 0; }   // 한 프레임에 50° 넘게 튀면 원이 아니에요
        acc += d;
        int step = 0;
        if (Math.abs(acc) >= STEP) {
            int sd = acc > 0 ? 1 : -1;                   // 화면 좌표에서 +각 = 시계 방향
            acc -= sd * STEP;
            if (sd == dir) sameDir++; else { dir = sd; sameDir = 1; }
            if (now - lastAt >= GAP_MS) { lastAt = now; step = sd; }
        }
        return step;
    }
}
