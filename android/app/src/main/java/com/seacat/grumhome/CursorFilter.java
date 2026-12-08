package com.seacat.grumhome;

/**
 * 🖐️ 묵직한 커서 거르기 — 손끝 좌표(카메라 0~1)를 화면에 옮기기 **전에** 담아 둬요.
 *
 * 왜 화면 좌표가 아니라 손 좌표에서 거르나요?
 * - 아래로 갈수록 매핑이 2~4배 늘어나요(독까지 닿게 하려고). 화면 좌표에서 거르면
 *   손떨림도 그만큼 같이 커져서, 같은 세기로 흔들려도 화면 아래쪽에서 더 크게 떨려요.
 * - 손 좌표에서 한 번 묵직하게 담은 뒤 매핑하면, 어디를 가리키든 커서가 같은 무게로 움직여요.
 *
 * 세 겹으로 무게를 줘요 (v1.0.12: 한 단계 더 무겁게)
 * 1) 원유로필터(One Euro): 느리게 조준할 때는 낮은 minCut 으로 무겁게 붙잡고,
 *    빠르게 지나갈 때는 beta·속도만큼 문을 열어 지체 없이 따라와요.
 * 2) 데드 밴드: 커서에서 {@link #DEAD}(카메라 높이의 0.75%) 안쪽의 미세한 흔들림은 커서를 움직이지 않아요.
 * 3) 정지 잠금(rest lock): 0.15초 넘게 미세하게만 흔들리면 그 자리에 '딱' 붙어 버려요.
 *    다시 움직이려면 {@link #RELEASE}배(≈1.16%)만큼 벌어져야 풀려요(히스테리시스).
 *    → 가만히 대고 있어도 커서가 바들바들 떨지 않고 묵직하게 버텨요.
 */
final class CursorFilter {
    /** 데드 밴드: 카메라 높이의 0.75% (640×480 이면 약 4px) — 이 안의 떨림은 커서에 닿지 않아요 */
    static final float DEAD = 0.0075f;
    /** 잠긴 자리에서 다시 움직이기 시작하는 문턱 (DEAD × 1.55 ≈ 1.16%) */
    static final float RELEASE = 1.55f;
    /** 이만큼 조용하면 그 자리에 잠가요 */
    static final long REST_MS = 150L;
    /** 끄는 동안(손가락이 화면을 미는 동안)은 1:1로 붙어요 */
    static final float DRAG_CUT = 16f;

    private float minCut;
    private float beta;
    private float x = Float.NaN;      // 거른 커서 (카메라 0~1)
    private float xAvg = Float.NaN;   // 아주 느린 평균 (정지 잠금의 '닻')
    private float dx = 0;             // 거른 속도 (1/초)
    private float lastRaw = Float.NaN;
    private long t = 0;
    private long stillSince = 0;
    private boolean rest = true;
    private boolean dragging = false;

    CursorFilter(float minCutIn, float betaIn) { minCut = minCutIn; beta = betaIn; }

    /** 화면 모양·끄는 상태가 바뀌면 무게만 조절해요 (커서 자리는 그대로) */
    void set(float minCutIn, float betaIn) { minCut = minCutIn; beta = betaIn; }

    /** 끄는 동안은 묵직함을 풀고 1:1로 붙여요 (화면을 미는 손가락은 늦으면 안 돼요) */
    void setDragging(boolean on) {
        if (dragging == on) return;
        dragging = on;
        rest = false;
        stillSince = 0;
        dx = 0;
    }

    boolean isRest() { return rest && !dragging; }

    float velocity() { return dx; }

    /** 완전히 새로 잡아요 (손을 놓쳤거나 카메라가 바뀌었을 때) */
    void reset() {
        x = Float.NaN; xAvg = Float.NaN; dx = 0; lastRaw = Float.NaN; t = 0; stillSince = 0; rest = true;
    }

    /** One Euro 계수: cut(Hz)이 낮을수록 무겁게(늦게) 따라와요 */
    private static float a(float cut, float dt) { return 1f / (1f + 1f / (6.2832f * cut * dt)); }

    float f(float v, long now) {
        if (Float.isNaN(x)) {
            x = v; xAvg = v; lastRaw = v; t = now; stillSince = now; rest = true;
            return v;
        }
        float dt = Math.max(0.008f, (now - t) / 1000f);
        t = now;
        // 아주 느린 평균(약 0.5초): 정지 잠금이 '어느 한 프레임'이 아니라 '손이 있는 자리'에 붙게 해요
        xAvg += (v - xAvg) * 0.055f;

        if (dragging) {
            // 끄는 동안: 손가락에 1:1로 붙어요 (아주 가벼운 평활만)
            float sp = (v - lastRaw) / dt;
            lastRaw = v;
            dx += a(2f, dt) * (sp - dx);
            x += a(DRAG_CUT, dt) * (v - x);
            return x;
        }

        float d = Math.abs(v - x);
        if (d <= DEAD) {
            if (stillSince == 0) stillSince = now;
            if (!rest && now - stillSince >= REST_MS) { rest = true; dx = 0; }
        } else {
            stillSince = 0;
        }
        if (rest) {
            // 잠긴 채 버텨요: 눈에 보이는 떨림 0
            if (d > DEAD * RELEASE) rest = false;
            else {
                // 닻을 천천히 '느린 평균' 자리로 내려요: 어느 한 프레임(튐)에 붙어 있다가
                // 나중에 한꺼번에 밀려나는 일이 없어요 (가만히 멈추면 조용히 안착).
                float gap = xAvg - x;
                if (Math.abs(gap) > 0.0008f) x += gap * 0.25f;
                lastRaw = v;
                return x;
            }
        }
        float sp = (v - lastRaw) / dt;
        lastRaw = v;
        dx += a(1f, dt) * (sp - dx);
        x += a(minCut + beta * Math.abs(dx), dt) * (v - x);
        return x;
    }

    /** 필터가 늦게 따라오는 몫을 줄이려고, 빠를 때만 아주 조금 앞을 그려요 (최대 0.4%p — 떨림이 커지지 않게) */
    float lead() {
        if (rest || Math.abs(dx) < 0.25f) return 0f;
        float l = dx * 0.015f;
        return l < -0.004f ? -0.004f : (l > 0.004f ? 0.004f : l);
    }
}
