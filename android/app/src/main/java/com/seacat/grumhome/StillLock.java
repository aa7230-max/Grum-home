package com.seacat.grumhome;

import java.util.ArrayDeque;

/**
 * 🧊 정지 잠금 — 손을 가만히 들고 있으면 커서를 **완전히 0 이동**으로 붙잡아요.
 *
 * 왜 필요한가요 (실기기 제보)
 * - "손바닥 가만히 있어도 제자리에서 떨리거나 움직여" — MediaPipe 랜드마크는 가만히 있어도
 *   프레임마다 조금씩 흔들려요. 게다가 커서 가속({@link PointerAccel})은 **프레임마다 움직인 만큼을
 *   더해 가는** 방식이라, 작은 떨림도 시간이 지나면 **무작위 걸음(random walk)** 으로 쌓여
 *   가만히 있는데도 커서가 몇 %씩 흘러갔어요(σ=0.6%면 10초에 화면 5%).
 * - 그래서 손을 멈추면 ① 손 좌표 자체를 고정하고(가속기에 들어가는 증분 0)
 *   ② **실제로 옮겨 간** 때만 풀리게 했어요(히스테리시스).
 *
 * 어떻게 판단하나요 — 두 길이 있어요
 * - **① 즉시 정지 (v1.0.20 신규)**: "움직이다 멈추면 그 순간부터 더 심하게 떨려요" 제보.
 *   예전에는 0.3초 전과 견주기만 해서, 손이 멈춘 뒤 **0.3~0.5초 동안은 잠기지 않은 채**
 *   가속기의 잔여 속도·필터의 출렁임이 그대로 커서에 실렸어요.
 *   이제는 **연속 두 프레임 걸음이 확 줄면(속도 급감)** 0.3초를 기다리지 않고 그 자리에서 잠가요.
 *   · 최근 두 걸음의 중앙값 ≤ {@link #STOP_ABS}(또는 손 흔들림의 2배)
 *   · 그 앞 세 걸음의 중앙값 ≥ {@link #MOVE_ABS}(또는 그 문턱의 2.2배) — 방금까지 **정말 움직이던** 손
 *   · 최근 걸음 ≤ 직전 걸음의 {@link #DECEL_RATIO}(0.55)배 — 속도가 꺾였어요
 *   · 잠그는 자리는 최근 3표본 중앙값(튐에 강함). 잠그면 {@link #justLocked}(now) 가 참이라,
 *     HandSwipe 가 가속기 누적·속도와 커서 필터 버퍼를 **그 자리에 딱 붙여** 출렁임을 지워요.
 *   · 즉시 잠금은 실수로 잠가도 답답하지 않게 해제 반경이 0.72배로 좁아요({@link #QUICK_EXIT}).
 * - **② 0.3초 정지 (v1.0.19)**: 최근 3표본 중앙값과 0.3초 전 3표본 중앙값이 거의 같으면 = 멈춘 것.
 *   한두 표본이 아니라 중앙값을 써서 한 프레임 튐(스파이크)에 흔들리지 않아요.
 *   천천히 계속 옮기는 손은 0.3초 동안에도 1.8% 넘게 벌어져서 잠기지 않아요(끈적임 없음).
 * - **풀리나**: 최근 3표본 중앙값이 잠근 자리에서 {@link #EXIT_R}보다 멀어지기를 두 표본 연속.
 *   중앙값이라 튐에 안 풀리고, 진짜 이동은 두 프레임(약 0.07초) 만에 잡아요.
 * - 반경은 **손이 흔들리는 만큼 키워요**(적응): 흔한 손(σ=0.6%)은 1.6%만 옮겨도 풀리고,
 *   많이 떨리는 손(σ=1.2%)은 3.4%쯤에서 풀려요 — 억지로 참느라 답답해지지 않아요.
 * - 잠글 때는 **직전에 내보낸 자리**에 그대로 붙어요(잠글 때 커서가 튀지 않음). 풀 때는 최근 중앙값으로
 *   넘겨줘서 가속기가 그 차이를 한 번에 받아 손이 옮긴 만큼 따라가요.
 * - **세로(Y)는 더 넉넉하게 (v1.0.20)**: 카메라 투영·종횡비 때문에 손바닥 중심의 Y 떨림이 화면 Y에서
 *   더 크게 보여요. 반경을 타원으로 재서 Y 허용치를 {@link #Y_R}(1.45배)만큼 넓혔어요
 *   — 가로로 1.3% 흔들면 풀리지만 세로로 1.3% 흔들면 잠긴 채 버텨요.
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
    static final float STILL_R = 0.007f;   // (v1.0.24) 덜 끈적하게
    static final float STILL_R_DEEP = 0.010f;
    /** 잠금 해제 반경 */
    static final float EXIT_R = 0.011f;
    static final float EXIT_R_DEEP = 0.015f;
    /** 흔들림(σ)에 비례해 반경을 키우는 배수 (v1.0.20: 2.8 → 3.2 — 떨리는 손이 잠금을 놓쳤다 다시 잡는 일 줄임) */
    static final float NOISE_K = 3.2f;
    /** 흔들림 추정 상한 (너무 크게 잡으면 답답해져요) */
    static final float NOISE_MAX = 0.020f;
    /** 이만큼 연속으로 벗어나야 풀어요 (한 표본 튐은 무시) */
    static final int EXIT_N = 2;
    /** 손이 많이 떨릴 때(σ>0.9%)는 세 표본이 같은 쪽으로 벗어나야 풀어요 — 떨림에 잠금이 풀리지 않게 */
    static final int EXIT_N_NOISY = 3;
    static final float NOISY = 0.009f;
    /** 🖐️ (v1.0.20) 세로(Y) 반경 배수 — Y 떨림이 화면에서 더 크게 보여요 (타원 잠금) */
    static final float Y_R = 1.45f;
    /** 🧊 (v1.0.20) 즉시 정지: 이보다 조용하면 '멈춘 것' (카메라 비율/프레임) */
    static final float STOP_ABS = 0.0035f;
    /** 손이 흔들리는 손(σ)이면 그만큼 문턱도 올려요 */
    static final float STOP_NOISE_K = 2.0f;
    /** 직전 세 걸음이 이만큼은 움직이고 있어야 '멈춘 것'으로 봐요 */
    static final float MOVE_ABS = 0.016f;
    static final float MOVE_NOISE_K = 2.2f;
    /** 최근 걸음이 직전 걸음의 이 비율 밑으로 떨어지면 감속(정지 직전)으로 봐요 */
    static final float DECEL_RATIO = 0.55f;
    /** 즉시 잠금은 더 좁은 반경에서 풀려요 (실수로 잠가도 끈적이지 않게) */
    static final float QUICK_EXIT = 0.72f;

    private final ArrayDeque<float[]> buf = new ArrayDeque<>();   // {t, x, y}
    private boolean locked = false;
    private boolean quick = false;           // 즉시 정지로 잠갔나 (해제 반경이 좁아요)
    private float lx = 0.5f, ly = 0.5f;      // 잠근 자리
    private float ox = 0.5f, oy = 0.5f;      // 직전에 내보낸 자리
    private int exitN = 0;
    private long lockedAt = 0;
    private long releasedAt = 0;             // 잠금이 방금 풀렸나 (커서 필터도 같이 풀어 주려고)
    private float lastDX = 0f, lastDY = 0f;  // 직전 표본의 '잠근 자리에서 벗어난 방향'
    private float noise = 0f;                // 손 흔들림 추정 (특징: 중앙값 반경 / 1.18)

    void reset() {
        buf.clear(); locked = false; quick = false; exitN = 0; lockedAt = 0; releasedAt = 0; noise = 0f;
    }

    boolean locked() { return locked; }

    /** 즉시 정지로 잠갔나 (해제 반경이 좁아요) */
    boolean quickLocked() { return locked && quick; }

    /** 이번 프레임에 **방금** 잠갔나 — HandSwipe 가 가속기·필터를 그 자리에 붙여요 */
    boolean justLocked(long now) { return locked && lockedAt == now; }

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
            buf.clear(); locked = false; quick = false; exitN = 0; releasedAt = 0; lastDX = lastDY = 0f;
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
            float d = ell(dx, dy, Y_R);
            // 손 흔들림 추정 = **이웃 표본 사이의 거리**(한 프레임에 얼마나 튀나)의 중앙값.
            //   창 전체의 흩어짐으로 재면 천천히 옮기는 동안에도 부풀어 잠금이 영영 안 풀려요.
            //   튐 거리는 손이 가만히 있으면 작고(σ), 옮기면 그만큼 커져요(0.5%/프레임이면 0.28%).
            //   ⚠️ v1.0.20: 흔들림(σ) 추정은 **가만히 있어서 잠글 때**(0.3초 경로)만 새로 재요.
            //   · 잠근 채 계속 재면, 손을 옮기는 프레임이 섞여 σ가 2배로 부풀고 → 잠금 해제 반경과
            //     '즉시 정지' 문턱이 같이 부풀어 다음부터 영영 안 걸렸어요(시험으로 재현).
            //   · 즉시 정지(quick)로 잠글 때도 최근 걸음이 '옮기던 걸음'이라 재지 않아요.
            float exitR = Math.max(exitBase * (quick ? QUICK_EXIT : 1f), NOISE_K * noise);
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
            if (exitN >= (noise > NOISY ? EXIT_N_NOISY : EXIT_N)) {
                // 실제로 옮겼어요: 잠금을 풀고 최근 중앙값으로 넘겨줘요 —
                //   가속기가 그 차이를 한 번에 받아 손이 옮긴 만큼 따라가요(지연 없이).
                locked = false; quick = false; exitN = 0; lockedAt = 0; releasedAt = now; lastDX = lastDY = 0f;
                ox = rec[0]; oy = rec[1];
                return new float[]{rec[0], rec[1]};
            }
            // 🔒 잠긴 동안: 눈에 보이는 떨림 0
            return new float[]{lx, ly};
        }

        // ① 🧊 (v1.0.20) 즉시 정지: 방금까지 움직이다가 두 프레임 만에 **걸음이 꺾였어요**.
        //   판정은 '절대 문턱'이 아니라 **직전 걸음 대비 비율**로 해요 — 손이 많이 떨려도(σ=1.2%)
        //   가만히 있을 때는 직전과 지금이 똑같이 흔들려서 비율이 1에 가깝고(잠그지 않아요),
        //   옮기다 멈추면 걸음이 절반 아래로 떨어져요. (절대 문턱은 떨리는 손에서 영영 안 걸렸어요)
        float[] sp = stepStats();
        if (sp != null) {
            float recent = sp[0], past = sp[1];
            float pastFloor = Math.max(MOVE_ABS, MOVE_NOISE_K * noise);
            float recentCap = Math.max(STOP_ABS, STOP_NOISE_K * noise);
            if (past >= pastFloor && recent <= recentCap && recent <= DECEL_RATIO * past) {
                locked = true; quick = true; exitN = 0; lockedAt = now; lastDX = lastDY = 0f;
                lx = rec[0]; ly = rec[1];      // 최근 3표본 중앙값 = 튐에 강한 정지 자리
                return new float[]{lx, ly};
            }
        }

        // ② 아직 안 잠갔어요: 지금 중앙값과 0.3초 전 중앙값이 거의 같으면 = 가만히 있는 것
        float[] past3 = medianAround(now - PAST_MS, 3);
        if (past3 != null && buf.size() >= MIN_N && now - buf.peekFirst()[0] >= PAST_MS * 0.8f
                && ell(rec[0] - past3[0], rec[1] - past3[1], Y_R) <= stillR) {
            noise = Math.min(NOISE_MAX, Math.max(stepNoise(), noise));
            locked = true; quick = false; exitN = 0; lockedAt = now; lastDX = lastDY = 0f;
            lx = ox; ly = oy;          // 직전에 내보낸 자리에 그대로 붙어요 (잠글 때 튐 0)
            return new float[]{lx, ly};
        }
        ox = x; oy = y;
        return new float[]{x, y};
    }

    /** 타원 거리: 세로(Y)는 {@code ry}배 넉넉하게 봐요 */
    static float ell(float dx, float dy, float ry) {
        float ay = dy / (ry < 1e-3f ? 1e-3f : ry);
        return (float) Math.sqrt(dx * dx + ay * ay);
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

    /** {최근 두 걸음의 중앙값, 그 앞 세 걸음의 중앙값} — 즉시 정지 판정용 */
    private float[] stepStats() {
        int n = buf.size();
        if (n < 6) return null;
        float[] xs = new float[n], ys = new float[n];
        int i = 0;
        for (float[] v : buf) { xs[i] = v[1]; ys[i] = v[2]; i++; }
        float[] st = new float[n - 1];
        for (int j = 1; j < n; j++) st[j - 1] = (float) Math.hypot(xs[j] - xs[j - 1], ys[j] - ys[j - 1]);
        float a0 = st[n - 3], a1 = st[n - 2];
        float recent = (a0 + a1) * 0.5f;
        float b0 = st[n - 6], b1 = st[n - 5], b2 = st[n - 4];
        float past = Math.max(Math.min(b0, b1), Math.min(Math.max(b0, b1), b2));   // 세 걸음의 중앙값
        return new float[]{recent, past};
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
        // (v1.0.20) 중앙값 대신 **평균**을 써요 — 표본 다섯 개의 중앙값은 흔들림이 1.6배씩 튀어서,
        //   그 값으로 잠금 반경을 정하면 어떤 때는 너무 좁아(떨림에 잠금이 풀려요) 어떤 때는 너무 넓어졌어요.
        float sum = 0f;
        for (int k = 0; k < j; k++) sum += d[k];
        return (sum / j) / 1.772f;   // 레일리 분포 평균 = 1.772σ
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
