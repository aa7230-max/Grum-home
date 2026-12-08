package com.seacat.grumhome;

/**
 * 🔄 (v1.0.16) 손 편 자세 자동 영점 보정 — 오래 써도 커서가 한쪽으로 밀리지 않게.
 *
 * 왜 필요한가요
 * - 같은 자세로 1~2분 쓰다 보면 손이 조금씩 처지고, 카메라 노출·화이트밸런스가 바뀌며
 *   랜드마크가 1~3%씩 흘러요. 그러면 커서가 화면 한쪽으로 조금씩 밀린 채 굳어요.
 * - 손을 **1초 이상 거의 같은 자세로** 두고 있을 때(움직임 < 0.35%/프레임), 그 자리를 '편한 중심'으로
 *   천천히 다시 잡아 오프셋을 흡수해요. 아주 느리게(초당 3%)만 움직여 눈에 안 띄어요.
 * - 화면 하단(독 근처, deep > 0.55)에서는 하지 않아요: 독을 겨냥해 오래 대고 있을 때
 *   그 자리가 중심으로 재정렬되면 독에 못 닿게 돼요. (예전에 겪은 문제라 명시적으로 막아요)
 * - 클릭·끌기·주먹 중에는 멈춰요(누르는 동안 좌표가 흐르면 안 되니까).
 */
final class ZeroDrift {
    /** 이만큼 가만히 있으면 영점을 다시 잡기 시작해요 (ms) */
    static final long STILL_MS = 1000;
    /** 영점을 흡수하는 속도 (프레임당 섞는 비율) */
    static final float RATE = 0.010f;
    /** 한 번에 흡수하는 최대 거리 (카메라 비율/프레임) */
    static final float MAX_STEP = 0.0045f;
    /** 이보다 크게 움직이면 '가만히 있는 것'이 아니에요 */
    static final float MOVE_EPS = 0.0035f;
    /** 이보다 깊은(화면 하단) 자리에서는 영점을 잡지 않아요 */
    static final float DEEP_BLOCK = 0.55f;

    private float ox = 0, oy = 0;            // 누적 오프셋
    private float px = Float.NaN, py = Float.NaN;
    private long stillFrom = 0;
    private boolean active = false;

    void reset() { ox = 0; oy = 0; px = py = Float.NaN; stillFrom = 0; active = false; }

    float offsetX() { return ox; }
    float offsetY() { return oy; }
    boolean active() { return active; }

    /**
     * @param x,y    지금 (보정 전) 카메라 좌표
     * @param deepK  화면 하단 깊이 (0~1)
     * @param busy   클릭·끌기·주먹 등으로 좌표가 고정돼야 하는 중인가
     * @return 이번 프레임에 흡수한 오프셋 (x,y)
     */
    float[] update(float x, float y, float deepK, boolean busy, long now) {
        if (busy || deepK > DEEP_BLOCK) {
            stillFrom = 0; px = x; py = y; active = false;
            return new float[]{0, 0};
        }
        if (Float.isNaN(px)) { px = x; py = y; stillFrom = now; return new float[]{0, 0}; }
        float d = (float) Math.hypot(x - px, y - py);
        px = x; py = y;
        if (d > MOVE_EPS) { stillFrom = now; active = false; return new float[]{0, 0}; }
        if (stillFrom == 0) stillFrom = now;
        if (now - stillFrom < STILL_MS) return new float[]{0, 0};
        active = true;
        // 흡수량: 지금 자리가 '중심에서 벗어난 만큼'을 아주 조금씩 되돌려요
        float sx = Math.max(-MAX_STEP, Math.min(MAX_STEP, -x * RATE));
        float sy = Math.max(-MAX_STEP, Math.min(MAX_STEP, -y * RATE));
        ox += sx; oy += sy;
        return new float[]{sx, sy};
    }

    /** 보정된 좌표 */
    float fixX(float x) { return HandMap.clamp01(x + ox); }
    float fixY(float y) { return HandMap.clamp01(y + oy); }
}
