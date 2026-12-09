package com.seacat.grumhome;

import java.util.ArrayDeque;

/**
 * 🧊 (v1.0.19) 정지 잠금 — 손을 가만히 들고 있으면 커서를 **완전히 0 이동**으로 붙잡아요.
 *
 * 왜 필요한가요 (실기기 제보)
 * - "손바닥 가만히 있어도 제자리에서 떨리거나 움직여" — MediaPipe 랜드마크는 가만히 있어도
 *   프레임마다 조금씩 흔들려요. 게다가 커서 가속({@link PointerAccel})은 **프레임마다 움직인 만큼을
 *   더해 가는** 방식이라, 작은 떨림도 시간이 지나면 **무작위 걸음(random walk)** 으로 쌓여
 *   가만히 있는데도 커서가 몇 %씩 흘러갔어요(σ=0.6%면 10초에 화면 5%).
 * - 그래서 손을 멈추면 ① 손 좌표 자체를 고정하고(가속기에 들어가는 증분 0)
 *   ② **실제로 옮겨 간** 때만 풀리게 했어요(히스테리시스).
 *
 * 어떻게 판단하나요
 * - **가만히 있나**: 최근 3표본 중앙값과 0.3초 전 3표본 중앙값이 거의 같으면 = 멈춘 것.
 *   한두 표본이 아니라 중앙값을 써서 한 프레임 튐(스파이크)에 흔들리지 않아요.
 *   천천히 계속 옮기는 손은 0.3초 동안에도 1.8% 넘게 벌어져서 잠기지 않아요(끈적임 없음).
 * - **풀리나**: 최근 3표본 중앙값이 잠근 자리에서 {@link #EXIT_R}보다 멀어지기를 두 표본 연속.
 *   중앙값이라 튐에 안 풀리고, 진짜 이동은 두 프레임(약 0.07초) 만에 잡아요.
 * - 반경은 **손이 흔들리는 만큼 키워요**(적응): 흔한 손(σ=0.6%)은 1.6%만 옮겨도 풀리고,
 *   많이 떨리는 손(σ=1.2%)은 3.4%쯤에서 풀려요 — 억지로 참느라 답답해지지 않아요.
 * - 잠글 때는 **직전에 내보낸 자리**에 그대로 붙어요(잠글 때 커서가 튀지 않음). 풀 때는 최근 중앙값으로
 *   넘겨줘서 가속기가 그 차이를 한 번에 받아 손이 옮긴 만큼 따라가요.
 * - 화면 아래(독)에서는 손이 더 흔들리고 매핑도 커서 반경을 조금 더 넣어요({@link #deep}).
 * - 끌기·주먹·핀치처럼 손가락으로 화면을 누르는 동안({@code busy})에는 잠그지 않아요(1:1로 따라가야 해요).
 */
final class StillLock {
    /** 최근값과 견줄 과거 시점 (가만히 있는지) */
    static final long PAST_MS = 300L;
    /** 표본을 들고 있는 시간 */
    static final long BUF_MS = 420L;
    /** 잠그려면 이만큼은 표본이 쌓여야 해요 */
    static final int MIN_N = 4;
    /** 가만히 판정 반경 (카메라 비율) */
    static final float STILL_R = 0.010f;
    static final float STILL_R_DEEP = 0.013f;
    /** 잠금 해제 반경 */
    static final float EXIT_R = 0.016f;
    static final float EXIT_R_DEEP = 0.021f;
    /** 흔들림(σ)에 비례해 반경을 키우는 배수 */
    static final float NOISE_K = 2.8f;
    /** 흔들림 추정 상한 (너무 크게 잡으면 답답해져요) */
    static final float NOISE_MAX = 0.020f;
    /** 이만큼 연속으로 벗어나야 풀어요 (한 표본 튐은 무시) */
    static final int EXIT_N = 2;

    private final ArrayDeque<float[]> buf = new ArrayDeque<>();   // {t, x, y}
    private boolean locked = false;
    private float lx = 0.5f, ly = 0.5f;      // 잠근 자리
    private float ox = 0.5f, oy = 0.5f;      // 직전에 내보낸 자리
    private int exitN = 0;
    private long lockedAt = 0;
    private long releasedAt = 0;             // 잠금이 방금 풀렸나 (커서 필터도 같이 풀어 주려고)
    private float lastDX = 0f, lastDY = 0f;  // 직전 표본의 '잠근 자리에서 벗어난 방향'
    private float noise = 0f;                // 손 흔들림 추정 (특징: 중앙값 반경 / 1.18)

    void reset() {
        buf.clear(); locked = false; exitN = 0; lockedAt = 0; releasedAt = 0; noise = 0f;
    }

    boolean locked() { return locked; }

    /** 방금(0.05초 안) 잠금이 풀렸나 — 커서 필터의 정지 잠금도 깨워요 */
    boolean releasedRecently(long now) { return releasedAt != 0 && now - releasedAt < 50; }

    /** 잠근 지 얼마나 됐나 (안내·시험용) */
    long lockedFor(long now) { return locked ? now - lockedAt : 0; }

    /** 추정한 손 흔들림 (시험·안내용) */
    float noise() { return noise; }

    /**
     * 한 프레임: 손 좌표(카메라 0~1)를 받아 '잠갔거나 그대로' 좌표를 돌려줘요.
     *
     * @param deep  화면 하단 깊이(0 = 보통 · 1 = 바닥) — 독에서는 더 넉넉하게
     * @param busy  끌기·주먹·핀치로 좌표가 고정돼야 하는 중이면 잠그지 않아요
     */
    float[] step(float x, float y, long now, float deep, boolean busy) {
        if (busy) {
            buf.clear(); locked = false; exitN = 0; releasedAt = 0; lastDX = lastDY = 0f;
            ox = x; oy = y;
            return new float[]{x, y};
        }
        float k = deep < 0 ? 0 : (deep > 1 ? 1 : deep);
        float exitBase = EXIT_R + (EXIT_R_DEEP - EXIT_R) * k;
        float stillR = STILL_R + (STILL_R_DEEP - STILL_R) * k + 1.4f * noise;

        buf.addLast(new float[]{now, x, y});
        while (!buf.isEmpty() && now - buf.peekFirst()[0] > BUF_MS) buf.pollFirst();

        // 최근 3표본 중앙값 = 지금 손이 있는 자리 (튐에 강함)
        float[] rec = medianTail(3);
        if (rec == null) { ox = x; oy = y; return new float[]{x, y}; }

        if (locked) {
            float dx = rec[0] - lx, dy = rec[1] - ly;
            float d = (float) Math.hypot(dx, dy);
            // 손 흔들림 추정 = **이웃 표본 사이의 거리**(한 프레임에 얼마나 튀나)의 중앙값.
            //   창 전체의 흩어짐으로 재면 천천히 옮기는 동안에도 부풀어 잠금이 영영 안 풀려요.
            //   튐 거리는 손이 가만히 있으면 작고(σ), 옮기면 그만큼 커져요(0.5%/프레임이면 0.28%).
            noise = Math.min(NOISE_MAX, Math.max(stepNoise(), noise * 0.99f));
            float exitR = Math.max(exitBase, NOISE_K * noise);
            // 같은 쪽으로 계속 멀어질 때만 '옮긴 것'이에요: 떨림은 반경 밖으로 나갔다가
            // 방향이 이리저리 바뀌므로 두 표본의 방향이 같은지(dot)도 봐요.
            boolean sameWay = false;
            if (d > 1e-6f && (lastDX != 0f || lastDY != 0f)) {
                float px2 = lastDX, py2 = lastDY;
                float pl = (float) Math.hypot(px2, py2);
                if (pl > 1e-6f) sameWay = (dx * px2 + dy * py2) / (d * pl) > 0.55f;
            }
            lastDX = dx; lastDY = dy;
            if (d > exitR && (exitN > 0 ? sameWay : true)) exitN++;
            else exitN = d > exitR ? 1 : 0;
            if (exitN >= EXIT_N) {
                // 실제로 옮겼어요: 잠금을 풀고 최근 중앙값으로 넘겨줘요 —
                //   가속기가 그 차이를 한 번에 받아 손이 옮긴 만큼 따라가요(지연 없이).
                locked = false; exitN = 0; lockedAt = 0; releasedAt = now; lastDX = lastDY = 0f;
                ox = rec[0]; oy = rec[1];
                return new float[]{rec[0], rec[1]};
            }
            // 🔒 잠긴 동안: 눈에 보이는 떨림 0
            return new float[]{lx, ly};
        }

        // 아직 안 잠갔어요: 지금 중앙값과 0.3초 전 중앙값이 거의 같으면 = 가만히 있는 것
        float[] past = medianAround(now - PAST_MS, 3);
        if (past != null && buf.size() >= MIN_N && now - buf.peekFirst()[0] >= PAST_MS * 0.8f
                && (float) Math.hypot(rec[0] - past[0], rec[1] - past[1]) <= stillR) {
            noise = Math.min(NOISE_MAX, Math.max(stepNoise(), noise));
            locked = true; exitN = 0; lockedAt = now; lastDX = lastDY = 0f;
            lx = ox; ly = oy;          // 직전에 내보낸 자리에 그대로 붙어요 (잠글 때 튐 0)
            return new float[]{lx, ly};
        }
        ox = x; oy = y;
        return new float[]{x, y};
    }

    /** 최근 n표본의 중앙값 */
    private float[] medianTail(int n) {
        int size = buf.size();
        if (size < 1) return null;
        return medianRange(Math.max(0, size - n), size);
    }

    /** t0 무렵(그 시점 이하에서 가장 가까운) n표본의 중앙값 — 0.3초 전 자리 */
    private float[] medianAround(long t0, int n) {
        int size = buf.size();
        int end = 0;
        int i = 0;
        for (float[] v : buf) {
            if (v[0] <= t0) end = i + 1;
            i++;
        }
        if (end < 1) return null;
        return medianRange(Math.max(0, end - n), end);
    }

    /** 이웃 표본 사이 거리의 중앙값 ÷ 1.772 = 손 흔들림(σ) 추정. 가만히 있으면 작아요. */
    private float stepNoise() {
        int size = buf.size();
        if (size < 3) return 0f;
        int keep = Math.min(6, size);              // 최근 6표본 = 다섯 걸음
        float[] d = new float[keep - 1];
        float px = 0, py = 0;
        int i = 0, j = 0;
        for (float[] v : buf) {
            if (i >= size - keep) {
                if (i > size - keep) d[j++] = (float) Math.hypot(v[1] - px, v[2] - py);
                px = v[1]; py = v[2];
            }
            i++;
        }
        if (j == 0) return 0f;
        java.util.Arrays.sort(d, 0, j);
        return d[j / 2] / 1.772f;
    }

    private float[] medianRange(int from, int to) {
        int n = to - from;
        if (n <= 0) return new float[]{ox, oy};
        float[] xs = new float[n], ys = new float[n];
        int i = 0;
        for (float[] v : buf) {
            if (i >= from && i < to) { xs[i - from] = v[1]; ys[i - from] = v[2]; }
            i++;
        }
        java.util.Arrays.sort(xs);
        java.util.Arrays.sort(ys);
        int h = n / 2;
        float mx = (n % 2 == 1) ? xs[h] : (xs[h - 1] + xs[h]) * 0.5f;
        float my = (n % 2 == 1) ? ys[h] : (ys[h - 1] + ys[h]) * 0.5f;
        return new float[]{mx, my};
    }
}
