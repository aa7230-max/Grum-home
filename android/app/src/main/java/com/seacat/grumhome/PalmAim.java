package com.seacat.grumhome;

/**
 * 🖐️ (v1.0.18) 손바닥 기준 포인터 + **첫 1초 자동 맞춤**.
 *
 * 왜 손바닥 중심인가요
 * - v1.0.13~17 은 엄지 끝(#4)·관절(#3)을 체크포인트로 쓰고, 엄지가 검지보다 아래·안쪽인 만큼을
 *   {@link AimFix} 로 되돌렸어요. 그런데 엄지는 손을 조금만 돌려도·주먹을 쥐어도 프레임 안에서
 *   흔들리고, '가리키는 자세'에서만 재는 보정도 검지가 굽으면 얼어 버려서, 실기기에서는
 *   "커서가 손끝과 따로 놀고 떨린다"는 제보로 돌아왔어요.
 * - 손바닥 중심 = **손목(#0) + 네 MCP(#5·#9·#13·#17)의 평균** 은 손가락을 오므려도(주먹·핀치)
 *   좌표가 거의 움직이지 않아요. 클릭하는 동안 커서가 밀리지 않고, 5개 점을 평균 내므로
 *   한 점의 떨림이 1/√5 로 줄어 손떨림도 작아요 (⚔️ 소드 월드와 같은 기준).
 *
 * 첫 1초 자동 맞춤 (사용자가 기다리지 않아요)
 * - 손이 처음 잡히면 **12~15프레임(약 0.4~0.5초, 늦어도 1.2초)** 동안 손바닥이 안정적으로 잡힌
 *   프레임만 모아 ① 손바닥 크기 ② 손이 기울어진 기준 각도 ③ 편하게 든 자리의 중앙 오프셋을 재요.
 * - 그동안에도 커서는 **즉시 손바닥 그대로** 움직여요(학습은 옆에서 조용히).
 * - 재고 나면 보정은 {@link #RAMP_MS}(0.45초) 동안 천천히 스며들어 커서가 '툭' 튀지 않아요.
 * - 손을 2.5초 넘게 놓쳤다 다시 잡으면 새 자세로 다시 배워요(같은 세션 안에서도).
 *   ⚙ 설정의 「✋ 내 손 3초 맞춤」(HandCal)은 주먹·핀치 문턱을 배우는 별개 기능이라 그대로 남아요.
 *
 * 재는 값
 * 1) 크기(sRef): 이번 세션의 '가까움' 기준. 손이 그때보다 멀어 보이면(작아지면) 움직임을 조금 키워
 *    같은 손동작이 같은 화면 이동이 되게 해요. 배율 0.86~1.18배로 묶어 과하게 증폭하지 않아요.
 * 2) 각도(rRef): 손목→중지뿌리 각도. 손을 튼 채로 움직여도 커서가 비스듬히 가지 않게
 *    손바닥 중심에서의 오프셋을 그만큼(-) 돌려요. ±0.42rad(≈24°)까지만.
 * 3) 중앙(offX·offY): 편하게 든 자리가 화면 한가운데 오도록 옮겨요. ±{@link #OFF_MAX}까지만
 *    (이 크기면 양쪽 끝이 카메라 ROI 끝과 맞아, 오프셋이 붙어도 화면 끝까지 닿아요).
 *
 * 순수 계산이라 실기기 없이 시험할 수 있어요.
 */
final class PalmAim {

    /** 모을 안정 프레임 수 (12~15) */
    static final int WANT_FRAMES = 14;
    /** 학습을 마치는 최대 시간 — 이 안에 못 모으면 배운 것 없이 끝내요 (기다리게 하지 않아요) */
    static final long WINDOW_MS = 1200L;
    /** 이 시간이 지나도 안정 프레임이 이만큼도 안 모이면 학습을 포기해요 */
    static final long GIVE_UP_MS = 2400L;
    /** 학습이 끝난 뒤 보정이 스며드는 시간 */
    static final long RAMP_MS = 450L;
    /** 중앙 오프셋의 최대 크기 (카메라 비율) — 이 값이면 화면 양 끝이 카메라 ROI 끝(0.19·0.81)과 맞아요 */
    static final float OFF_MAX = 0.040f;
    /** 크기 배율 범위 */
    static final float GAIN_MIN = 0.86f, GAIN_MAX = 1.18f;
    /** 기준 각도와 이만큼 넘게 틀어졌을 때만 돌려 줘요 (작은 흔들림은 그대로) */
    static final float ROT_DEAD = 0.10f;
    /** 돌려 주는 각도의 최대 (rad) — 약 24° */
    static final float ROT_MAX = 0.42f;
    /** 프레임 사이 손바닥 이동이 이보다 크면 '안정 프레임'이 아니에요 (화면 3.5%) */
    static final float STILL_STEP = 0.035f;
    /** 학습이 끝났다고 보는 최소 프레임 (모자라면 배운 것을 쓰지 않아요) */
    static final int MIN_FRAMES = 8;

    private final float[] px = new float[WANT_FRAMES];
    private final float[] py = new float[WANT_FRAMES];
    private final float[] ps = new float[WANT_FRAMES];
    private final float[] pr = new float[WANT_FRAMES];
    private final float[] buf = new float[WANT_FRAMES];
    private int n = 0;
    private long firstAt = 0, doneAt = 0;
    private boolean done = false;
    private float lastPx = Float.NaN, lastPy = Float.NaN;
    private float offX = 0, offY = 0, refSize = 0, refRoll = 0;

    /** 손을 놓쳤거나 새 세션: 처음부터 다시 배워요 */
    void reset() {
        n = 0; firstAt = 0; doneAt = 0; done = false;
        lastPx = Float.NaN; lastPy = Float.NaN;
        offX = 0; offY = 0; refSize = 0; refRoll = 0;
    }

    boolean learning() { return !done; }

    boolean learned() { return done && n >= MIN_FRAMES; }

    int frames() { return n; }

    /** 배운 중앙 오프셋 (보정 전 원값 · 시험용) */
    float rawOffX() { return offX; }

    float rawOffY() { return offY; }

    float rawRefSize() { return refSize; }

    float rawRefRoll() { return refRoll; }

    /**
     * 한 프레임 먹이기.
     * @param cx   손바닥 중심 x (카메라 0~1)
     * @param cy   손바닥 중심 y
     * @param size 손 크기 (#0↔#9)
     * @param roll 손목→중지뿌리 각도(rad)
     * @param now  지금(ms)
     * @return 이번 프레임에 학습을 마쳤으면 true (안내 문구를 한 번 띄울 때 써요)
     */
    boolean feed(float cx, float cy, float size, float roll, long now) {
        if (done) return false;
        if (firstAt == 0) firstAt = now;
        boolean still = Float.isNaN(lastPx) || (Math.abs(cx - lastPx) + Math.abs(cy - lastPy)) <= STILL_STEP;
        lastPx = cx; lastPy = cy;
        if (still && n < WANT_FRAMES) {
            px[n] = cx; py[n] = cy; ps[n] = size; pr[n] = roll; n++;
        }
        boolean enough = n >= WANT_FRAMES;
        boolean late = n >= MIN_FRAMES && now - firstAt >= WINDOW_MS;
        boolean gaveUp = now - firstAt >= GIVE_UP_MS;
        if (!enough && !late && !gaveUp) return false;
        done = true;
        doneAt = now;
        if (n >= MIN_FRAMES) {
            float mx = median(px, n), my = median(py, n), ms = median(ps, n), mr = median(pr, n);
            offX = clamp(0.5f - mx, -OFF_MAX, OFF_MAX);
            offY = clamp(0.5f - my, -OFF_MAX, OFF_MAX);
            refSize = ms;
            refRoll = mr;
        }
        return true;
    }

    /** 보정이 스며든 정도 0~1 (학습 직후 0.45초 동안 서서히) */
    private float fadeK(long now) {
        if (!learned() || doneAt == 0) return 0f;
        if (now <= doneAt) return 0f;
        long d = now - doneAt;
        return d >= RAMP_MS ? 1f : (float) d / RAMP_MS;
    }

    /** 지금 적용되는 중앙 오프셋 (0~1 좌표에 더해요) */
    float offsetX(long now) { return learned() ? offX * fadeK(now) : 0f; }

    float offsetY(long now) { return learned() ? offY * fadeK(now) : 0f; }

    /** 손이 그때보다 멀어 보이면(작아지면) 1보다 큰 배율 — 같은 손동작이 같은 화면 이동이 되게 */
    float sizeGain(float curSize) {
        if (!learned() || refSize <= 1e-4f || curSize <= 1e-4f) return 1f;
        return clamp(refSize / curSize, GAIN_MIN, GAIN_MAX);
    }

    /** 손이 기울어진 만큼 오프셋을 돌려 줄 각도(rad) */
    float rotFix(float roll) {
        if (!learned()) return 0f;
        float d = roll - refRoll;
        while (d > Math.PI) d -= (float) (Math.PI * 2);
        while (d < -Math.PI) d += (float) (Math.PI * 2);
        if (Math.abs(d) < ROT_DEAD) return 0f;
        return clamp(-d, -ROT_MAX, ROT_MAX);
    }

    /** 손바닥 중심 → 화면에 비출 입력 x (중앙 오프셋 적용) */
    float applyX(float cx, long now) { return clamp01(cx + offsetX(now)); }

    float applyY(float cy, long now) { return clamp01(cy + offsetY(now)); }

    /** 설정·배지에 보여 줄 한 줄 */
    String describe() {
        if (!done) return "🖐️ 손바닥 자동 맞춤 중… (" + n + "/" + WANT_FRAMES + ")";
        if (!learned()) return "🖐️ 손바닥 자동 맞춤을 건너뛰었어요 (손이 자주 움직였어요)";
        return String.format(java.util.Locale.ROOT,
                "🖐️ 손바닥 자동 맞춤 완료 · 중앙 %+.1f%%/%+.1f%% · 크기 %.2f배 · 각도 %+.0f°",
                offX * 100f, offY * 100f, refSize, Math.toDegrees(refRoll));
    }

    /* ───────── 순수 도우미 (시험에서도 같은 값을 써요) ───────── */

    /** 가운데값 (정렬은 buf 를 써서 원본을 건드리지 않아요) */
    float median(float[] a, int len) {
        if (len <= 0) return 0f;
        if (len > buf.length) len = buf.length;
        System.arraycopy(a, 0, buf, 0, len);
        java.util.Arrays.sort(buf, 0, len);
        return (len & 1) == 1 ? buf[len / 2] : (buf[len / 2 - 1] + buf[len / 2]) * 0.5f;
    }

    static float clamp(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }

    static float clamp01(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }
}
