package com.seacat.grumhome;

/**
 * 🎞 (v1.0.17) 추론 입력 크기를 '한 번 정하면 흔들리지 않게' — ⚔️ 소드 월드는 늘 320×240 으로 고정해요.
 *
 * 무엇이 문제였나요
 * - v1.0.16 은 추론이 45ms 를 넘으면 절반 해상도로 줄이고, 다시 45ms 아래로 내려가면 원래 크기로
 *   되돌렸어요(`inferBitmap`). 기기 성능이 경계에 있으면 **몇 초마다 입력 크기가 바뀌었어요**.
 * - MediaPipe 는 VIDEO 모드에서 '지난 프레임과 같은 크기·같은 화면'이라는 전제로 손을 이어서 추적해요.
 *   입력 크기가 바뀌면 추적 상태가 무효가 되어 매번 손을 새로 찾고, 그 사이 손을 놓쳐요.
 *   (제보: "인식이 잘 안 돼" — 특히 손이 떨리거나 빨리 움직일 때 끊김이 커요)
 * - 게다가 크기를 바꾸는 판단이 '직전 한 프레임'이라, 한 번 느린 프레임(앱 전환·발열)에도 크기가 튀었어요.
 *
 * 지금 규칙 (세션 동안 최대 2번만 바뀌어요)
 *  1) 처음 {@link #WARMUP} 프레임의 **중앙값**으로 한 번 판단해요.
 *     · 중앙값 > {@link #SLOW_MS}(45ms) → 절반 해상도로 내려요 (30fps 사수)
 *     · 그렇지 않으면 풀 해상도로 계속 가요 (먼 손·작은 손이 또렷하게 잡혀요)
 *  2) 내려간 뒤 **8초 내리 12ms 아래**로 아주 빠를 때만 딱 한 번 되돌려요.
 *  3) 그 뒤로는 세션이 끝날 때까지 그대로 — 입력 크기가 흔들리지 않아요.
 */
final class InferScale {
    /** 이보다 느리면(중앙값) 절반 해상도로 내려요 */
    static final float SLOW_MS = 45f;
    /** 되돌릴 만큼 아주 빠른 기준 (8초 지속) */
    static final float FAST_MS = 12f;
    /** 처음 몇 프레임의 중앙값으로 판단해요 (한 프레임 튐에 흔들리지 않게) */
    static final int WARMUP = 6;
    /** 빠른 상태가 이만큼 이어져야 되돌려요 */
    static final long BACK_WINDOW_MS = 8000L;
    /** 세션 동안 크기를 바꾸는 최대 횟수 */
    static final int MAX_SWITCH = 2;

    private final float[] warm = new float[WARMUP];
    private int n = 0;
    private boolean half = false;
    private int switches = 0;
    private long fastSince = 0;

    void reset() {
        n = 0; half = false; switches = 0; fastSince = 0;
        for (int i = 0; i < WARMUP; i++) warm[i] = 0f;
    }

    /** 지금 절반 해상도로 넣나 */
    boolean half() { return half; }

    /** 크기를 바꾼 횟수 (시험·안내용) */
    int switches() { return switches; }

    /** 처음 프레임들의 중앙값 (아직 다 모으면 -1) */
    float warmMedian() {
        if (n < WARMUP) return -1f;
        float[] c = warm.clone();
        java.util.Arrays.sort(c);
        return (c[WARMUP / 2 - 1] + c[WARMUP / 2]) * 0.5f;
    }

    /**
     * 프레임마다 부르세요. 크기가 **바뀌었으면 true** (그때만 비트맵을 새로 만들어요).
     * @param ms  이번 프레임 추론에 걸린 시간(ms)
     * @param now 지금 시각(ms)
     */
    boolean feed(float ms, long now) {
        if (n < WARMUP) {
            warm[n++] = ms;
            if (n == WARMUP && warmMedian() > SLOW_MS) { half = true; switches = 1; fastSince = now; }
            return false;
        }
        if (!half) return false;                        // 풀 해상도는 그대로 (흔들리지 않아요)
        if (switches >= MAX_SWITCH) return false;       // 한 번 되돌렸으면 끝
        if (ms < FAST_MS) {
            if (fastSince == 0) fastSince = now;
            if (now - fastSince >= BACK_WINDOW_MS) {     // 8초 내리 아주 빨랐어요 → 한 번만 되돌려요
                half = false; switches++; fastSince = 0;
                return true;
            }
        } else {
            fastSince = 0;                               // 느린 프레임이 하나라도 끼면 다시 8초를 세요
        }
        return false;
    }

    /** 안내용 한 줄 */
    String describe() {
        return String.format(java.util.Locale.ROOT, "추론 %s · 바뀐 횟수 %d", half ? "절반 해상도" : "풀 해상도", switches);
    }
}
