package com.seacat.grumhome;

/**
 * 🖐️ 묵직한 커서 거르기 — 손 체크포인트 좌표(카메라 0~1)를 화면에 옮기기 **전에** 담아 둬요.
 *
 * 왜 화면 좌표가 아니라 손 좌표에서 거르나요?
 * - 아래로 갈수록 매핑이 2~4배 늘어나요(독까지 닿게 하려고). 화면 좌표에서 거르면
 *   손떨림도 그만큼 같이 커져서, 같은 세기로 흔들려도 화면 아래쪽에서 더 크게 떨려요.
 * - 손 좌표에서 한 번 묵직하게 담은 뒤 매핑하면, 어디를 가리키든 커서가 같은 무게로 움직여요.
 *
 * 네 겹으로 무게를 줘요 (v1.0.13: '가만히 있을 땐 딱 붙고, 움직일 땐 곧바로 따라오게' 다듬었어요)
 * 1) 원유로필터(One Euro): 느리게 조준할 때는 낮은 minCut 으로 붙잡고,
 *    **빠르게 움직일 때는 beta·속도만큼 문을 크게 열어** 지체 없이 따라와요.
 * 2) 데드 밴드: 커서에서 {@link #DEAD}(카메라 높이의 0.75%) 안쪽의 미세한 흔들림은 커서를 움직이지 않아요.
 * 3) 정지 잠금(rest lock): 0.15초 넘게 미세하게만 흔들리면 그 자리에 '딱' 붙어 버려요.
 *    다시 움직이려면 {@link #RELEASE}배(≈1.05%)만큼 벌어져야 풀려요(히스테리시스).
 * 4) 따라잡기(catch-up): 크게 옮겼거나({@link #CATCH}) 잠금에서 막 풀렸을 때는
 *    문턱을 확 열어({@link #CATCH_CUT}·{@link #RELEASE_CUT}) **뒤늦게 끌려오는 느낌을 없앴어요**.
 *    (묵직함은 '가만히 있을 때'만 남기고, 움직임 자체는 손을 그대로 따라가요)
 *
 * v1.0.14: 화면 **아래쪽(독 근처)일수록** 한 단계 더 묵직하게 담아요({@link #setDeep}).
 * - 하단은 매핑 기울기가 카메라 1%당 화면 3.8~4.3%로 커서, 같은 손떨림이 4배로 보여요.
 *   게다가 손이 카메라 아래 가장자리에 걸쳐 랜드마크가 흔들리고 일부가 잘려요.
 * - 그래서 화면 0.62 아래로 내려갈수록 **데드 밴드를 넓히고(0.75% → 1.84%) 붙잡는 문턱을 낮추고
 *   (minCut 1.05 → 0.50) 재출발 문턱을 올려(1.40 → 1.95)** 그 자리에 묵직하게 서요.
 *   (v1.0.18: 하단 데드 밴드 1.65% → 1.84% · 붙잡기 0.58 → 0.50 — 독에서 손이 바들바들해도 안 흔들리게)
 *   크게 옮길 때의 '따라잡기'(CATCH_CUT)는 그대로라 내려가고 올라오는 건 답답하지 않아요.
 */
final class CursorFilter {
    /** 데드 밴드: 카메라 높이의 0.75% (640×480 이면 약 4px) — 이 안의 떨림은 커서에 닿지 않아요 */
    static final float DEAD = 0.0075f;
    /** 잠긴 자리에서 다시 움직이기 시작하는 문턱 (DEAD × 1.40 ≈ 1.05%) — 조금만 움직여도 곧바로 풀려요 */
    static final float RELEASE = 1.40f;
    /** 이만큼 조용하면 그 자리에 잠가요 */
    static final long REST_MS = 150L;
    /** 끄는 동안(손가락이 화면을 미는 동안)은 1:1로 붙어요 */
    static final float DRAG_CUT = 16f;
    /** 손이 크게 옮겨진 프레임(카메라의 2.5%): 뒤늦게 끌려오지 않게 문을 확 열어요 */
    static final float CATCH = 0.025f;
    static final float CATCH_CUT = 18f;
    /** 잠금에서 풀린 직후 이만큼은 조금 더 열어 둬요 (0.1초) */
    static final long RELEASE_MS = 100L;
    static final float RELEASE_CUT = 5.0f;
    // 🪜 (v1.0.14) 화면 하단(독 근처)일수록 더 묵직하게 — 하단에서만 점진적으로
    /** 하단에서 넓히는 데드 밴드 배수 (0.75% → 1.84%) */
    static final float DEEP_DEAD = 1.45f;
    /** 하단에서 낮추는 붙잡기 문턱 배수: minCut 1.05 → 0.50 (0.55만큼 깎아요) */
    static final float DEEP_CUT = 0.55f;
    /** 하단에서 줄이는 속도 반응(0.28배) — 천천히 조준할 때 더 무겁게 */
    static final float DEEP_BETA = 0.28f;
    /** 하단에서 늘리는 재출발 문턱 (1.40 → 1.95) — 손떨림에 잠금이 풀리지 않게 */
    static final float DEEP_RELEASE = 0.55f;

    private float minCut;
    private float beta;
    private float x = Float.NaN;      // 거른 커서 (카메라 0~1)
    private float xAvg = Float.NaN;   // 아주 느린 평균 (정지 잠금의 '닻')
    private float dx = 0;             // 거른 속도 (1/초)
    private float lastRaw = Float.NaN;
    private long t = 0;
    private long stillSince = 0;
    private long releasedAt = 0;      // 잠금에서 막 풀린 때
    private boolean rest = true;
    private boolean dragging = false;
    private float deep = 0;           // 0 = 보통 · 1 = 화면 바닥(독)

    CursorFilter(float minCutIn, float betaIn) { minCut = minCutIn; beta = betaIn; }

    /** 화면 모양·끄는 상태가 바뀌면 무게만 조절해요 (커서 자리는 그대로) */
    void set(float minCutIn, float betaIn) { minCut = minCutIn; beta = betaIn; }

    /** 🪜 (v1.0.14) 지금 커서가 화면 아래쪽 어디쯤인가 (0 = 0.62 위 · 1 = 바닥) — 내려갈수록 무겁게 */
    void setDeep(float k) { deep = k < 0 ? 0 : (k > 1 ? 1 : k); }

    float deep() { return deep; }

    /** 지금 적용되는 데드 밴드 (카메라 비율) — 하단일수록 넓어요 */
    private float deadNow() { return DEAD * (1f + DEEP_DEAD * deep); }

    /** 잠긴 자리에서 다시 움직이기 시작하는 문턱 배수 — 하단일수록 커요 */
    private float releaseNow() { return RELEASE + DEEP_RELEASE * deep; }

    /** 끄는 동안은 묵직함을 풀고 1:1로 붙여요 (화면을 미는 손가락은 늦으면 안 돼요) */
    void setDragging(boolean on) {
        if (dragging == on) return;
        dragging = on;
        rest = false;
        stillSince = 0;
        dx = 0;
    }

    boolean isRest() { return rest && !dragging; }

    /** (v1.0.19) 정지 잠금이 풀렸어요: 커서 필터의 잠금도 즉시 깨워 손을 곧바로 따라가게 해요 */
    void wake(long now) { rest = false; stillSince = 0; releasedAt = now; }

    float velocity() { return dx; }

    /** 완전히 새로 잡아요 (손을 놓쳤거나 카메라가 바뀌었을 때) */
    void reset() {
        x = Float.NaN; xAvg = Float.NaN; dx = 0; lastRaw = Float.NaN; t = 0; stillSince = 0; releasedAt = 0; rest = true;
    }

    /** One Euro 계수: cut(Hz)이 낮을수록 무겁게(늦게) 따라와요 */
    private static float a(float cut, float dt) { return 1f / (1f + 1f / (6.2832f * cut * dt)); }

    float f(float v, long now) {
        if (Float.isNaN(x)) {
            x = v; xAvg = v; lastRaw = v; t = now; stillSince = now; releasedAt = 0; rest = true;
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
        float dead = deadNow();
        if (d <= dead) {
            if (stillSince == 0) stillSince = now;
            if (!rest && now - stillSince >= REST_MS) { rest = true; dx = 0; releasedAt = 0; }
        } else {
            stillSince = 0;
        }
        if (rest) {
            // 잠긴 채 버텨요: 눈에 보이는 떨림 0
            if (d > dead * releaseNow()) { rest = false; releasedAt = now; }   // 곧바로 풀려요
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
        float cut = minCut * (1f - DEEP_CUT * deep) + beta * (1f - DEEP_BETA * deep) * Math.abs(dx);
        // 🏃 크게 옮겼거나 잠금에서 막 풀렸으면 문을 확 열어요: 묵직함 때문에 뒤늦게 끌려오지 않게
        if (d > CATCH) cut = Math.max(cut, CATCH_CUT);
        else if (releasedAt != 0 && now - releasedAt <= RELEASE_MS) cut = Math.max(cut, RELEASE_CUT);
        else if (releasedAt != 0 && now - releasedAt > RELEASE_MS) releasedAt = 0;
        x += a(cut, dt) * (v - x);
        return x;
    }

    /** 필터가 늦게 따라오는 몫을 줄이려고, 빠를 때만 아주 조금 앞을 그려요 (최대 0.4%p — 떨림이 커지지 않게)
     *  (v1.0.13) 여기는 v1.0.12 그대로예요: 앞그리기를 키우면 클릭 순간 자리가 밀려서, 대신 '따라잡기'로 지연을 줄였어요. */
    float lead() {
        if (rest || Math.abs(dx) < 0.25f) return 0f;
        float l = dx * 0.015f;
        return l < -0.004f ? -0.004f : (l > 0.004f ? 0.004f : l);
    }
}
