package com.seacat.grumhome;

/**
 * 🤙 (v1.0.17) 프레임 간격에 맞춘 마디 평활 — ⚔️ 소드 월드와 같은 '시간 기준' 섞기.
 *
 * 무엇이 문제였나요
 * - v1.0.12 부터 랜드마크를 **프레임마다 고정 비율**로 섞었어요(손목 0.86 · 손바닥 0.80 · 엄지 0.62 ·
 *   PIP 0.50 · DIP 0.46 · 손끝 0.45). 이 값들은 30fps 를 전제로 고른 값이에요.
 * - 그런데 MediaPipe 추론은 기기에 따라 15~22fps 로 떨어져요(640×480 변환 + 추론). 그때 같은 비율은
 *   '두 배 무거운' 평활이 돼서, 손끝이 손을 뒤늦게 따라왔어요(제보: "반응이 둔해").
 *   손끝 0.45 는 30fps 에서 약 57ms, 15fps 에서 약 114ms 지연이에요.
 * - ⚔️ 소드 월드는 `alpha = dt / 16ms` 로 섞어서 fps 가 변해도 반응(시간)이 같아요.
 *   여기서는 구름 홈의 기존 세기(손목은 가볍게, 손끝은 묵직하게)를 그대로 두고 **dt 만큼만** 키워요.
 *
 * 식: alpha(dt) = 1 − (1 − base)^(dt / 33.3ms)
 *  · dt = 33.3ms(30fps) → alpha = base (지금까지의 감각 그대로)
 *  · dt = 66.6ms(15fps) → alpha = 1 − (1 − base)² (지연이 30fps 와 같아져요)
 *  · dt 가 아주 짧거나(60fps) 길어도(느린 기기) 0.45~2.6배 안에서만 움직여요 (급격한 변화 방지)
 */
final class LandSmooth {
    /** 기준 프레임 간격 (30fps) — base 값들이 이 간격에서 고른 값이에요 */
    static final float REF_MS = 33.3f;
    /** dt 배율 하한·상한: 60fps(0.5배) ~ 8fps(2.6배) */
    static final float MIN_SCALE = 0.45f, MAX_SCALE = 2.6f;
    /** dt 를 잴 수 없을 때(첫 프레임 등) 쓰는 간격 */
    static final long DEFAULT_MS = 33L;

    /** 손목·손바닥 뿌리(0·5·9·13·17)는 손 전체가 크게 움직여 가볍게 섞어요 (지체 없이) */
    static final float WRIST = 0.86f, PALM = 0.80f;
    /** 엄지(1~4)는 커서 체크포인트라 조금 더 빨리 따라와요 (무게는 CursorFilter 가 잡아요) */
    static final float THUMB = 0.62f;
    /** 마디(PIP·DIP)와 손끝(TIP)은 묵직하게 — 순간 튐을 줄여 판정을 안정시켜요 */
    static final float PIP = 0.50f, DIP = 0.46f, TIP = 0.45f;

    private LandSmooth() { }

    /** dt(ms) 배율: 30fps=1.0 · 15fps=2.0 · 60fps=0.5 (0.45~2.6 로 자름) */
    static float scale(long dtMs) {
        long d = dtMs <= 0 ? DEFAULT_MS : dtMs;
        float s = d / REF_MS;
        return s < MIN_SCALE ? MIN_SCALE : (s > MAX_SCALE ? MAX_SCALE : s);
    }

    /** 이번 프레임에 쓸 섞기 비율 (base 를 dt 에 맞춰 키운 값) */
    static float alpha(float base, long dtMs) {
        float b = base < 0f ? 0f : (base > 1f ? 1f : base);
        if (b <= 0f) return 0f;
        if (b >= 1f) return 1f;
        float s = scale(dtMs);
        float a = 1f - (float) Math.pow(1f - b, s);
        return a < 0f ? 0f : (a > 1f ? 1f : a);
    }

    /** 랜드마크 번호별 기본 세기 (0 = 손목 … 20 = 소지 끝) */
    static float baseFor(int k) {
        if (k <= 0) return WRIST;
        if (k <= 4) return THUMB;
        int r = k % 4;                    // 1 = MCP · 2 = PIP · 3 = DIP · 0 = TIP
        if (r == 1) return PALM;
        if (r == 2) return PIP;
        if (r == 3) return DIP;
        return TIP;
    }

    /** 이번 프레임 랜드마크 k 에 쓸 섞기 비율 */
    static float alphaFor(int k, long dtMs) { return alpha(baseFor(k), dtMs); }

    /** 깊이(z)는 잡음이 더 커서 20% 더 묵직하게 섞어요 (기존 규칙 유지) */
    static float alphaZ(float a) { return a * 0.80f; }

    /**
     * 같은 시간 동안 얼마나 따라오는지 시험할 때 쓰는 값:
     * '한 번에 확 튄 손끝'이 base·dt 로 몇 ms 만에 63% 따라오는가(시정수).
     */
    static float tauMs(float base, long dtMs) {
        float a = alpha(base, dtMs);
        if (a <= 0f) return 99999f;
        return (float) (dtMs / -Math.log(1f - a));
    }

    /** 한 dt 만큼 섞은 새 값 (시험·검산용) */
    static float blend(float prev, float now, float base, long dtMs) {
        float a = alpha(base, dtMs);
        return prev + (now - prev) * a;
    }
}
