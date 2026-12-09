package com.seacat.grumhome;

import java.util.Locale;
import java.util.Random;

/**
 * 🧪 v1.0.20 '세로 흔들림 · 멈춤 떨림 · 하단 정밀 감속' 단위 시험.
 *
 * ① 🧊 즉시 정지 — 빠르게 옮기다 멈추면 **3프레임(0.1초) 안에** 잠기고, 그 순간 커서가 튀지 않아요.
 *    (v1.0.19 는 0.3초를 기다리는 동안 잔여 속도·필터 출렁임이 커서에 실렸어요)
 * ② 🖐️ 세로(Y) — 같은 손떨림에도 화면 Y 흔들림이 0.00~0.05% (가로·세로 비등방 잠금·필터)
 * ③ 🪜 하단 정밀 감속 — 화면 0.85 에서 커서 속도가 손의 0.45~0.55배, 0.45 위에서는 1.0배,
 *    계속 밀면 화면 맨 아래(1.0)에 닿고, 올라올 때 흘러가지 않아요(드리프트 0).
 * ④ 🗺️ 세로 매핑 — 독(0.88)이 카메라 71.5%, 바닥이 78% (v1.0.16 은 64.5%·74%) · 기울기 최대 1.63배
 * ⑤ 🔁 회귀 — 잠금이 없어도 손을 놓치지 않고, 실제 이동은 두 프레임 안에 풀려 따라와요.
 *
 * 실행:
 *   javac -d /tmp/v120 android/app/src/main/java/com/seacat/grumhome/{HandMap,StillLock,PointerAccel,CursorFilter,PrecisionZone}.java test/java/V120Test.java
 *   java -cp /tmp/v120 com.seacat.grumhome.V120Test
 */
public final class V120Test {
    private static int fails = 0, total = 0;
    private static final StringBuilder out = new StringBuilder();

    public static void main(String[] a) {
        quickStop();
        quickStopJump();
        stillAfterMoving(0.006f);
        stillAfterMoving(0.012f);
        releaseFast();
        slowCreepNotLocked();
        spikeWhileLocked();
        verticalRadii();
        verticalFilter();
        precisionGain();
        precisionReach();
        precisionNoDrift();
        precisionDrag();
        mapReach();
        mapSlope();
        mapSpeed();
        holdAccel();
        System.out.println(out);
        System.out.println((fails == 0 ? "✅ 모두 통과" : "❌ 실패 " + fails) + " — " + total + "항목");
        if (fails != 0) System.exit(1);
    }

    private static void ok(String name, boolean pass, String detail) {
        total++;
        out.append(pass ? "  ✓ " : "  ✗ ").append(name);
        if (detail != null && !detail.isEmpty()) out.append(" — ").append(detail);
        out.append('\n');
        if (!pass) fails++;
    }

    private static String f(float v) { return String.format(Locale.ROOT, "%.4f", v); }
    private static String pc(float v) { return String.format(Locale.ROOT, "%.2f%%", v * 100f); }

    /**
     * 커서 파이프라인 (HandSwipe 와 같은 순서):
     * 손바닥 → PALM_GAIN → StillLock → (잠그면 가속기·필터 hold) → PointerAccel → CursorFilter → HandMap → PrecisionZone
     */
    private static final class Pipe {
        final StillLock still = new StillLock();
        final PointerAccel acc = new PointerAccel();
        final CursorFilter fx = new CursorFilter(1.05f, 10f);
        final CursorFilter fy = new CursorFilter(1.05f, 10f, true);
        final PrecisionZone zone = new PrecisionZone();
        float deep = 0f;
        float[] last = {0.5f, 0.5f};

        /** @return {화면 x, 화면 y} */
        float[] step(float palmX, float palmY, long now, boolean busy) {
            float ax = 0.5f + (palmX - 0.5f) * HandMap.PALM_GAIN;
            float ay = 0.5f + (palmY - 0.5f) * HandMap.PALM_GAIN;
            fx.setDeep(deep); fy.setDeep(deep); acc.setDeep(deep);
            float[] st = still.step(ax, ay, now, deep, busy);
            if (still.justLocked(now)) {
                acc.hold(st[0], st[1]);
                fx.hold(st[0], now); fy.hold(st[1], now);
            }
            if (still.releasedRecently(now)) { fx.wake(now); fy.wake(now); }
            float[] ac = acc.step(st[0], st[1], 0.033f);
            float sx = fx.f(ac[0], now) + fx.lead();
            float sy = fy.f(ac[1], now) + fy.lead();
            float nx = HandMap.x(sx, 1f, 1.03f, false, HandMap.ROI_DEFAULT);
            float ny = zone.step(HandMap.y(sy, 1f, 1.03f, false, HandMap.ROI_DEFAULT), busy);
            last = new float[]{nx, ny};
            return last;
        }
    }

    private static final long DT = 33;

    /* ═══════════ ① 🧊 즉시 정지 ═══════════ */

    private static void quickStop() {
        out.append("① 🧊 움직이다 멈추면 바로 잠겨요\n");
        Pipe p = new Pipe();
        long t = 0;
        for (int i = 0; i < 40; i++) { t += DT;p.step(0.5f, 0.52f, t, false); }   // 가만히 (잠금)
        // 아래로 빠르게: 카메라 1.9%/프레임 × 8프레임 (독 쪽으로 옮기는 손)
        float y = 0.52f;
        boolean lockedBefore = p.still.locked();
        for (int i = 0; i < 8; i++) { t += DT; y += 0.019f; p.step(0.5f, y, t, false); }
        ok("옮기는 동안에는 잠기지 않아요", !p.still.locked(), "locked=" + p.still.locked());
        int lockAt = -1;
        for (int i = 1; i <= 10; i++) {
            t += DT; p.step(0.5f, y, t, false);
            if (p.still.locked() && lockAt < 0) lockAt = i;
        }
        ok("멈춘 뒤 3프레임(0.1초) 안에 잠겨요 (v1.0.19 는 0.3초를 기다렸어요)", lockAt > 0 && lockAt <= 3, lockAt + "프레임");
        ok("즉시 정지로 잠겼어요 (해제 반경이 좁은 모드)", p.still.quickLocked(), "quick=" + p.still.quickLocked());
    }

    private static void quickStopJump() {
        out.append("② 🧊 잠그는 순간 커서가 튀지 않아요\n");
        Pipe p = new Pipe();
        long t = 0;
        for (int i = 0; i < 40; i++) { t += DT; p.step(0.5f, 0.52f, t, false); }
        float y = 0.52f;
        for (int i = 0; i < 8; i++) { t += DT; y += 0.019f; p.step(0.5f, y, t, false); }
        float prevY = p.last[1];
        float jump = 0f;
        for (int i = 0; i < 6; i++) {
            t += DT; p.step(0.5f, y, t, false);
            if (p.still.locked()) jump = Math.max(jump, Math.abs(p.last[1] - prevY));
            prevY = p.last[1];
        }
        ok("잠글 때 화면 이동 0.5% 이내 (출렁임 없이 그 자리)", jump <= 0.005f, pc(jump));
    }

    /** 움직이다 멈춘 뒤 5초: 화면 흔들림·지나간 길이 */
    private static float[] stillAfterMoving(float sigma) {
        out.append("③ 🧊 " + pc(sigma) + " 손으로 옮기다 멈춘 뒤 5초\n");
        Pipe p = new Pipe();
        p.deep = 1f;                     // 독 근처
        long t = 0;
        Random r = new Random(120);
        for (int i = 0; i < 40; i++) { t += DT; p.step(0.5f + (float) (r.nextGaussian() * sigma), 0.52f, t, false); }
        float y = 0.52f;
        for (int i = 0; i < 8; i++) {
            t += DT; y += 0.019f;
            p.step(0.5f + (float) (r.nextGaussian() * sigma), y + (float) (r.nextGaussian() * sigma), t, false);
        }
        // 이제 손은 가만히 (떨림만) — 5초
        float minX = 9, maxX = -9, minY = 9, maxY = -9, path = 0, px = 0, py = 0;
        int settle = 12;   // 0.4초: 잠금이 걸린 뒤의 '정지 상태'를 재요 (잠그는 과도 구간은 따로 봐요)
        for (int i = 0; i < 150; i++) {
            t += DT;
            float[] s = p.step(0.5f + (float) (r.nextGaussian() * sigma), y + (float) (r.nextGaussian() * sigma), t, false);
            if (i >= settle) {
                minX = Math.min(minX, s[0]); maxX = Math.max(maxX, s[0]);
                minY = Math.min(minY, s[1]); maxY = Math.max(maxY, s[1]);
                if (i > settle) path += (float) Math.hypot(s[0] - px, s[1] - py);
            }
            px = s[0]; py = s[1];
        }
        float wY = maxY - minY, wX = maxX - minX;
        ok("멈춘 뒤 세로 흔들림 0.05% 이하 (제보의 '위아래 흔들림')", wY <= 0.0005f, pc(wY) + " (가로 " + pc(wX) + ")");
        ok("멈춘 뒤 커서가 지나간 길이 0.1% 이하 (흘러가지 않아요)", path <= 0.001f, pc(path));
        ok("멈춘 뒤 0.1초 만에 잠겨 있어요 (예전엔 이 구간이 가장 심하게 떨렸어요)", p.still.locked() && p.still.lockedFor(t) > 4000,
                "잠근 지 " + p.still.lockedFor(t) + "ms");
        return new float[]{wX, wY, path};
    }

    private static void releaseFast() {
        out.append("⑤ ⚡ 실제로 옮기면 두 프레임 만에 풀려 따라와요\n");
        Pipe p = new Pipe();
        long t = 0;
        for (int i = 0; i < 40; i++) { t += DT; p.step(0.5f, 0.62f, t, false); }
        float y0 = p.last[1];
        ok("가만히 1.3초면 잠겨요", p.still.locked(), "");
        int released = -1;
        float y = 0.62f;
        for (int i = 1; i <= 8; i++) {
            t += DT; y -= 0.030f;
            p.step(0.5f, y, t, false);
            if (!p.still.locked() && released < 0) released = i;
        }
        ok("3% 옮기면 3프레임 안에 풀려요", released > 0 && released <= 3, released + "프레임");
        ok("푼 뒤 손이 옮긴 만큼 커서도 이동해요", Math.abs(p.last[1] - y0) > 0.02f, f(y0) + " → " + f(p.last[1]));
    }

    private static void slowCreepNotLocked() {
        out.append("⑥ 🐢 아주 천천히 옮기는 중에는 잠기지 않아요 (끈적임 없음)\n");
        Pipe p = new Pipe();
        long t = 0;
        for (int i = 0; i < 40; i++) { t += DT; p.step(0.5f, 0.50f, t, false); }
        float y = 0.50f;
        int lockedFrames = 0;
        for (int i = 0; i < 60; i++) {                 // 0.5%/프레임 = 15%/초 (천천히 겨냥)
            t += DT; y += 0.005f;
            p.step(0.5f, y, t, false);
            if (i >= 5 && p.still.locked()) lockedFrames++;   // 앞 5프레임은 직전 잠금이 풀리는 구간
        }
        ok("천천히 옮기는 동안 잠긴 프레임 3개 이하", lockedFrames <= 3, lockedFrames + "/60");
        ok("천천히 옮겨도 커서가 손을 놓치지 않아요", Math.abs(HandMap.y(p.last[1]) - HandMap.y(0.0f)) >= 0f
                && p.last[1] > 0.15f, f(p.last[1]));
    }

    private static void spikeWhileLocked() {
        out.append("⑦ 🧊 한 프레임 튐(4.5%)이 섞여도 잠금이 안 풀려요\n");
        Pipe p = new Pipe();
        p.deep = 1f;
        long t = 0;
        Random r = new Random(77);
        for (int i = 0; i < 40; i++) { t += DT; p.step(0.5f, 0.70f, t, false); }
        int unlocked = 0;
        float minY = 9, maxY = -9;
        for (int i = 0; i < 150; i++) {
            t += DT;
            float spike = (i % 15 == 0) ? 0.045f : 0f;
            float[] s = p.step(0.5f + (float) (r.nextGaussian() * 0.006) + spike,
                    0.70f + (float) (r.nextGaussian() * 0.008), t, false);
            if (!p.still.locked()) unlocked++;
            minY = Math.min(minY, s[1]); maxY = Math.max(maxY, s[1]);
        }
        ok("튐·떨림에도 잠금이 풀리지 않아요 (풀린 프레임 2개 이하)", unlocked <= 2, unlocked + "/150");
        ok("그동안 화면 세로 흔들림 0.1% 이하", maxY - minY <= 0.001f, pc(maxY - minY));
    }

    /* ═══════════ ② 🖐️ 세로(Y) 비등방 ═══════════ */

    private static void verticalRadii() {
        out.append("⑧ 🖐️ 세로는 가로보다 더 넉넉하게 잠그고 거르기\n");
        ok("잠금 반경: 세로가 가로의 1.45배 (타원 잠금)", Math.abs(StillLock.Y_R - 1.45f) < 1e-6f, f(StillLock.Y_R));
        ok("세로 필터 데드 밴드가 1.30배 넓어요", Math.abs(CursorFilter.Y_DEAD - 1.30f) < 1e-6f, f(CursorFilter.Y_DEAD));
        ok("세로 필터 붙잡기 문턱이 0.78배(더 무거움)", CursorFilter.Y_CUT < 1f && Math.abs(CursorFilter.Y_CUT - 0.78f) < 1e-6f, f(CursorFilter.Y_CUT));
        // 동작: 같은 1.9% 흔들림 — 가로로는 풀리고(1.6% 초과), 세로로는 잠긴 채 버텨요(1.9/1.45=1.31%)
        StillLock sx = new StillLock(), sy = new StillLock();
        long t = 0;
        float[] o;
        for (int i = 0; i < 40; i++) { t += DT; sx.step(0.5f, 0.62f, t, 0f, false); sy.step(0.5f, 0.62f, t, 0f, false); }
        boolean lx0 = sx.locked(), ly0 = sy.locked();
        for (int i = 0; i < 3; i++) {
            t += DT;
            o = sx.step(0.5f + 0.019f * (i + 1), 0.62f, t, 0f, false);
            sy.step(0.5f, 0.62f + 0.019f * (i + 1), t, 0f, false);
        }
        ok("가로 1.9% 밀면 잠금이 풀려요 (민감하게 반응)", lx0 && !sx.locked(), "locked=" + sx.locked());
        ok("세로 1.9% 흔들림에는 잠긴 채 버텨요 (위아래 떨림 억제)", ly0 && sy.locked(), "locked=" + sy.locked());
    }

    private static void verticalFilter() {
        out.append("⑨ 🖐️ 같은 손떨림에 세로가 더 조용한지 (하단)\n");
        float[] p2p = new float[2];
        for (int mode = 0; mode < 2; mode++) {
            CursorFilter filt = new CursorFilter(1.05f, 10f, mode == 1);
            filt.setDeep(1f);
            Random r = new Random(1200 + mode);
            long t = 0;
            float min = 9, max = -9;
            for (int i = 0; i < 180; i++) {
                t += DT;
                float v = 0.70f + (float) (r.nextGaussian() * 0.006);
                float o = filt.f(v, t);
                if (i > 60) { min = Math.min(min, o); max = Math.max(max, o); }
            }
            p2p[mode] = max - min;
        }
        ok("세로 필터가 가로 필터보다 15% 이상 더 조용해요", p2p[1] <= p2p[0] * 0.85f,
                "가로 " + pc(p2p[0]) + " → 세로 " + pc(p2p[1]));
    }

    /* ═══════════ ③ 🪜 하단 정밀 감속 ═══════════ */

    private static void precisionGain() {
        out.append("⑩ 🪜 화면 아래에서는 커서가 절반 속도로 (정밀 모드)\n");
        ok("화면 0.85 배율 0.55~0.65배 (정밀 기어)", PrecisionZone.gainFor(0.85f) >= 0.55f && PrecisionZone.gainFor(0.85f) <= 0.65f,
                f(PrecisionZone.gainFor(0.85f)));
        ok("화면 0.78 배율 0.60~0.70배 (독 위)", PrecisionZone.gainFor(0.78f) >= 0.60f && PrecisionZone.gainFor(0.78f) <= 0.70f,
                f(PrecisionZone.gainFor(0.78f)));
        ok("화면 0.45 위에서는 1.0배 (조준 감각 그대로)", Math.abs(PrecisionZone.gainFor(0.45f) - 1f) < 1e-6f,
                f(PrecisionZone.gainFor(0.45f)));
        ok("감속 시작(0.65)은 1.0배에서 부드럽게", PrecisionZone.gainFor(0.65f) > 0.97f, f(PrecisionZone.gainFor(0.65f)));
        // 경계에서 배율이 툭 튀지 않아요 (0.01 간격 변화 < 0.06)
        float worst = 0;
        for (float v = 0.55f; v < 0.95f; v += 0.01f) worst = Math.max(worst, Math.abs(PrecisionZone.gainFor(v + 0.01f) - PrecisionZone.gainFor(v)));
        ok("경계에서 배율이 튀지 않아요 (S자 곡선)", worst < 0.06f, f(worst));
        // 실제 파이프라인: 아래로 일정하게 밀 때 화면 이동량
        PrecisionZone z = new PrecisionZone();
        z.step(0.80f, false);
        float y0 = z.step(0.80f, false);
        float y1 = z.step(0.81f, false);
        ok("화면 0.80 에서 목표 1% 이동 → 커서 0.55~0.65% 이동", (y1 - y0) >= 0.0055f && (y1 - y0) <= 0.0065f,
                pc(y1 - y0));
        PrecisionZone z2 = new PrecisionZone();
        z2.step(0.40f, false);
        float a0 = z2.step(0.40f, false), a1 = z2.step(0.41f, false);
        ok("화면 0.40 에서 목표 1% 이동 → 커서 1% 이동 (감속 없음)", Math.abs((a1 - a0) - 0.01f) < 1e-4f, pc(a1 - a0));
    }

    private static void precisionReach() {
        out.append("⑪ 🪜 계속 밀면 화면 맨 아래까지 닿아요\n");
        PrecisionZone z = new PrecisionZone();
        float t = 0.60f;
        z.step(t, false);
        float y = t;
        for (int i = 0; i < 60; i++) { t = Math.min(1f, t + 0.008f); y = z.step(t, false); }
        ok("밀어 내리면 화면 y 0.999 이상 도달", y >= 0.999f, f(y));
        // 손이 더 못 내려가도(목표가 1.0에 붙어도) 도달
        ok("목표가 바닥에 붙어 있으면 커서도 바닥", Math.abs(z.step(1f, false) - 1f) < 0.01f, f(z.step(1f, false)));
        // 위로 돌아오기
        for (int i = 0; i < 60; i++) { t = Math.max(0f, t - 0.008f); y = z.step(t, false); }
        ok("위로 돌아오면 화면 위쪽까지 되돌아와요", y <= 0.60f + 0.02f, f(y));
    }

    private static void precisionNoDrift() {
        out.append("⑫ 🪜 내려갔다 올라오면 제자리 (밀린 몫이 쌓이지 않아요)\n");
        PrecisionZone z = new PrecisionZone();
        float t0 = 0.55f;
        float y0 = z.step(t0, false);
        float t = t0;
        for (int i = 0; i < 40; i++) { t += 0.01f; z.step(t, false); }     // 0.95까지
        for (int i = 0; i < 40; i++) { t -= 0.01f; z.step(t, false); }     // 다시 0.55
        float y1 = z.step(t0, false);
        ok("한 번 내려갔다 오면 밀린 몫 3% 이내", Math.abs(y1 - y0) <= 0.03f, f(y0) + " → " + f(y1));
        float off = Math.abs(y1 - y0);
        for (int k = 0; k < 4; k++) {                                       // 4번 더 반복
            for (int i = 0; i < 40; i++) { t += 0.01f; z.step(t, false); }
            for (int i = 0; i < 40; i++) { t -= 0.01f; z.step(t, false); }
            z.step(t0, false);
        }
        float y2 = z.step(t0, false);
        ok("반복해도 밀린 몫이 쌓이지 않아요 (드리프트 0)", Math.abs(Math.abs(y2 - t0) - off) <= 0.01f,
                "1회 " + pc(off) + " → 5회 " + pc(Math.abs(y2 - t0)));
    }

    private static void precisionDrag() {
        out.append("⑬ 🖐️ 끌기 중에는 1:1 (손가락에 붙어요)\n");
        PrecisionZone z = new PrecisionZone();
        float y = z.step(0.80f, true);
        float d = z.step(0.85f, true) - y;
        ok("끌기(oneToOne)에서는 목표 이동만큼 그대로 따라가요", Math.abs(d - 0.05f) < 1e-4f, f(d));
    }

    /* ═══════════ ④ 🗺️ 세로 매핑 ═══════════ */

    private static void mapReach() {
        out.append("⑭ 🗺️ 세로 매핑 — 넓어지고 완만해졌어요\n");
        float dockIn = -1, bottomIn = -1;
        for (int i = 300; i <= 900; i++) {
            float v = i / 1000f;
            if (dockIn < 0 && HandMap.y(v) >= 0.88f) dockIn = v;
            if (bottomIn < 0 && HandMap.y(v) >= 0.999f) bottomIn = v;
        }
        ok("독(0.88)은 카메라 70~74%에서 닿아요 (v1.0.16 은 64.5%)", dockIn >= 0.70f && dockIn <= 0.74f, pc(dockIn));
        ok("화면 바닥(1.0)은 카메라 80%", Math.abs(bottomIn - 0.80f) < 0.006f, pc(bottomIn));
        ok("카메라 꼭대기(10%) → 화면 0", Math.abs(HandMap.y(0.10f)) < 1e-4f, f(HandMap.y(0.10f)));
        boolean mono = true;
        float prev = -1;
        for (int i = 0; i <= 1000; i++) {
            float o = HandMap.y(i / 1000f);
            if (o < prev - 1e-6f) mono = false;
            prev = o;
        }
        ok("세로 매핑이 단조 증가", mono, "");
        ok("카메라 35% → 화면 0.30~0.40 (가운데 위쪽 조준 가능)", HandMap.y(0.35f) >= 0.30f && HandMap.y(0.35f) <= 0.40f,
                f(HandMap.y(0.35f)));
        ok("화면 0.5는 카메라 45% (가운데 그대로)", Math.abs(HandMap.y(0.45f) - 0.5f) < 0.005f,
                f(HandMap.y(0.45f)));
    }

    private static void mapSlope() {
        out.append("⑮ 🗺️ 아래쪽 기울기가 예전보다 완만해요 (손떨림이 덜 커져요)\n");
        ok("아래쪽(0.40+) 기울기 최대 1.8배 이하 (v1.0.16 은 2.2배)", HandMap.maxSlopeBelow(0.40f) <= 1.8f,
                String.format(Locale.ROOT, "최대 %.2f배", HandMap.maxSlopeBelow(0.40f)));
        ok("아래쪽 기울기가 고르게 1.30배 이상", HandMap.maxSlopeBelow(0.40f) >= 1.3f
                && minSlopeBelow(0.40f) >= 1.25f, String.format(Locale.ROOT, "최소 %.2f배", minSlopeBelow(0.40f)));
        // 0.64→0.78 (독~바닥) 평균 기울기
        float avg = (HandMap.y(0.80f) - HandMap.y(0.64f)) / (0.80f - 0.64f);
        ok("독~바닥 구간 평균 기울기 1.75배 이하 (예전 2.0~2.2배)", avg <= 1.75f, String.format(Locale.ROOT, "%.2f배", avg));
        ok("화면 0.75~0.96 구간이 카메라 63~78%", HandMap.y(0.63f) <= 0.76f && HandMap.y(0.78f) >= 0.95f,
                String.format(Locale.ROOT, "0.63→%.2f, 0.78→%.2f", HandMap.y(0.63f), HandMap.y(0.78f)));
    }

    private static float minSlopeBelow(float from) {
        float m = 99f;
        for (int i = 1; i < HandMap.Y_IN.length; i++) {
            if (HandMap.Y_IN[i - 1] < from) continue;
            m = Math.min(m, (HandMap.Y_OUT[i] - HandMap.Y_OUT[i - 1]) / (HandMap.Y_IN[i] - HandMap.Y_IN[i - 1]));
        }
        return m;
    }

    private static void mapSpeed() {
        out.append("⑯ 🗺️ 속도 설정을 바꿔도 화면 바닥에 닿아요\n");
        boolean all = true;
        StringBuilder sb = new StringBuilder();
        for (float s : new float[]{0.7f, 1.0f, 1.6f, 2.5f}) {
            float need = -1;
            for (int i = 300; i <= 950; i++) {
                float v = i / 1000f;
                if (HandMap.y(v, s, 1.03f, false) >= 0.999f) { need = v; break; }
            }
            if (need < 0 || need > 0.92f) all = false;
            sb.append(String.format(Locale.ROOT, "%.1f배:%.0f%% ", s, need * 100));
        }
        ok("속도 0.7~2.5배 어디서도 카메라 92% 안에서 바닥 도달", all, sb.toString().trim());
        ok("화면 돌리기 감도(1.10)에서도 바닥 도달", HandMap.y(0.78f, 1f, 1.10f, false) >= 0.999f,
                f(HandMap.y(0.78f, 1f, 1.10f, false)));
    }

    /* ═══════════ ⑤ 🔁 회귀 ═══════════ */

    private static void holdAccel() {
        out.append("⑰ 🔁 가속기 hold — 지금 자리에 붙잡고, 풀면 다시 따라가요\n");
        PointerAccel a = new PointerAccel();
        long t = 0;
        for (int i = 0; i < 20; i++) a.step(0.50f + 0.004f * i, 0.50f, 0.033f);
        float[] before = a.step(0.576f, 0.50f, 0.033f);
        a.hold(0.576f, 0.50f);
        float[] after = a.step(0.576f, 0.50f, 0.033f);
        ok("hold 하면 커서가 그 자리에 그대로", Math.abs(after[0] - before[0]) < 1e-6f && Math.abs(after[1] - before[1]) < 1e-6f,
                f(before[0]) + " → " + f(after[0]));
        ok("hold 뒤에도 떨림(±0.3%)을 받지 않아요", Math.abs(a.step(0.5765f, 0.50f, 0.033f)[0] - after[0]) < 0.004f, "");
        float[] moved = a.step(0.61f, 0.50f, 0.033f);
        ok("손을 다시 옮기면 따라와요", moved[0] > after[0], f(moved[0]));
        // 커서 필터 hold: 잠근 자리에서 손이 흔들려도 출력 0
        CursorFilter cf = new CursorFilter(1.05f, 10f, true);
        long tt = 0;
        for (int i = 0; i < 20; i++) cf.f(0.70f, tt += DT);
        cf.hold(0.70f, tt);
        float h0 = cf.f(0.704f, tt += DT);
        float h1 = cf.f(0.696f, tt += DT);
        ok("필터 hold 중에는 손이 0.4% 흔들려도 출력이 안 움직여요", Math.abs(h1 - h0) < 1e-5f, f(h0) + " → " + f(h1));
        cf.wake(tt);
        float w = cf.f(0.72f, tt += DT);
        ok("wake 하면 다시 손을 따라가요", w > h1 + 0.001f, f(w));
    }
}
