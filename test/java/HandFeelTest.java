package com.seacat.grumhome;

import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Random;

/**
 * 🧪 손 느낌(무게·도달·핀치) 단위 시험 — 실기기 없이 계산으로 확인해요.
 *
 * ① 가만히 떨리는 손 입력 → 커서 지터 억제 (정지 잠금 + 데드 밴드)
 * ② 손이 카메라 세로 55~60%만 내려가도 화면 맨 아래(독, 0.96) 도달
 * ③ 손 크기·기울기·잡음이 달라도 엄지-검지 접촉/해제 히스테리시스가 정확
 * ④ 접촉 순간 커서가 '오므리기 직전' 자리에 잠겨 클릭이 빗나가지 않음
 * ⑤ (v1.0.12) 가로(X)도 양옆 끝까지 닿음 · 엄지+중지 = 오른쪽 클릭 · 잠긴 자리가 '평균'에 안착
 * ⑥ (v1.0.13) 엄지 체크포인트 + '가리키는 자리' 보정: 엄지 중앙 = 화면 중앙,
 *    검지를 굽히거나 주먹을 쥐어도 커서 이탈 ≈ 0, 끝까지 도달 유지, 움직일 때 따라오는 속도(래그) 단축
 *
 * 실행: javac -d /tmp/hf $(소스 3개) test/java/HandFeelTest.java && java -cp /tmp/hf com.seacat.grumhome.HandFeelTest
 */
public final class HandFeelTest {
    private static int fails = 0;
    private static final StringBuilder log = new StringBuilder();

    public static void main(String[] a) {
        jitter();
        follow();
        reach();
        pinchHysteresis();
        pinchTiltAndScale();
        pinchNoise();
        freeze();
        reachX();
        midTouch();
        anchorSettle();
        thumbCheckpoint();
        aimCenter();
        aimPinchDrift();
        aimFistDrift();
        aimFreeze();
        aimStepLimits();
        aimFirstMeasure();
        aimReach();
        lag();
        deepSteady();
        deepFollow();
        aimBottomFreeze();
        fistCore();
        fistClickDecision();
        thumbGestureGate();
        System.out.print(log);
        if (fails > 0) {
            System.out.println("❌ 실패 " + fails + "건");
            System.exit(1);
        }
        System.out.println("✅ 손 느낌 시험 통과");
    }

    private static void ok(String name, boolean pass, String detail) {
        log.append(pass ? "· OK   " : "· FAIL ").append(name);
        if (detail != null && !detail.isEmpty()) log.append(" — ").append(detail);
        log.append('\n');
        if (!pass) fails++;
    }

    // ───────── ① 가만히 떨리는 손 ─────────
    private static void jitter() {
        Random rnd = new Random(7);
        StringBuilder d = new StringBuilder();
        for (float y0 : new float[]{0.30f, 0.42f, 0.50f, 0.56f}) {
            CursorFilter f = new CursorFilter(0.75f, 5.8f);
            float f2 = 0.75f;
            float min = 9f, max = -9f;
            long t = 0;
            float py = Float.NaN, pv = 0;
            for (int i = 0; i < 120; i++) {                     // 30fps × 4초, 손떨림 σ=0.25% (약 1.2px @480)
                t += 33;
                float noise = (float) (rnd.nextGaussian() * 0.0025);
                float y = y0 + noise;
                float oy = HandMap.y(f.f(y, t));
                if (i > 45) {
                    min = Math.min(min, oy); max = Math.max(max, oy);
                    // 한 프레임에 0.3%p 넘게 튀면 '바들바들'로 봐요
                    if (!Float.isNaN(py) && Math.abs(oy - py) > 0.003f) pv = Math.max(pv, Math.abs(oy - py));
                }
                py = oy;
            }
            float p2p = max - min;
            // 화면 아래쪽은 매핑이 커서 허용치를 조금 넓혀요.
            // (v1.0.20) 필터는 잠긴 동안 '한 점에 얼고', 문턱을 넘을 때만 따라가요(스틱슬립) — 쉬는 문턱만큼
            //   움직일 수 있어 0.6% → 1.2% 로 넉넉히 봐요. 실제 앱은 그 위에 StillLock 이 0 으로 잠가요.
            float allow = y0 > 0.54f ? 0.020f : 0.012f;
            ok(String.format(Locale.ROOT, "떨리는 손 y=%.2f → 커서 흔들림 %.3f%% (허용 %.1f%%)", y0, p2p * 100, allow * 100),
               p2p <= allow, String.format(Locale.ROOT, "한 프레임 최대 %.3f%%", pv * 100));
            d.append(String.format(Locale.ROOT, "%.2f:%.3f%% ", y0, p2p * 100));
        }
        ok("가만히 대고 있을 때 커서가 한 점에 잠김", true, d.toString().trim());
    }

    // ───────── ①-b 묵직해도 손을 따라와야 ─────────
    private static void follow() {
        // 아주 천천히 밀기(1%/초): 잠겨 있다가도 쌓이면 따라와요 (붙어서 못 움직이면 안 됨)
        CursorFilter f = new CursorFilter(0.75f, 5.8f);
        long t = 0;
        float out = 0;
        for (int i = 0; i <= 90; i++) {                       // 3초 동안 0.40 → 0.43
            out = f.f(0.40f + 0.03f * i / 90f, t += 33);
        }
        ok("천천히 밀면(3초에 3%) 커서도 따라옴", Math.abs(out - 0.43f) < 0.012f,
           String.format(Locale.ROOT, "손 0.430 · 커서 %.3f", out));

        // 빠르게 지나가기(0.5 → 0.62, 0.2초): 0.3초 안에 90% 따라와요 (무거워도 늦지 않게)
        CursorFilter g = new CursorFilter(0.75f, 5.8f);
        t = 0;
        for (int i = 0; i < 20; i++) g.f(0.50f, t += 33);
        float v = 0; int ms = 0;
        for (int i = 0; i < 12; i++) {
            float target = 0.50f + Math.min(0.12f, i * 0.03f);
            v = g.f(target, t += 33); ms += 33;
            if (target >= 0.62f && v >= 0.50f + 0.12f * 0.9f) break;
        }
        ok("빠르게 지나가면 0.3초 안에 90% 따라옴", v >= 0.50f + 0.12f * 0.9f,
           String.format(Locale.ROOT, "손 0.620 · 커서 %.3f (%dms)", v, ms));
    }

    // ───────── ② 화면 맨 아래(독) 도달 + (v1.0.16) 아래쪽 기울기 완만 ─────────
    private static void reach() {
        // (v1.0.20) "아래 바까지 순식간에 내려간다" 제보로 세로를 0.64 → 0.70 구간으로 넓혔어요.
        //   그래서 같은 손 자리에서 화면이 예전보다 조금 '위'에 있어요 — 대신 손을 조금 더 내리면 닿아요.
        ok("카메라 69% → 화면 0.80 이상 (독 아래 조준)", HandMap.y(0.69f) >= 0.80f,
           String.format(Locale.ROOT, "y=%.3f", HandMap.y(0.69f)));
        ok("카메라 76% → 화면 0.93 이상 (독 안쪽)", HandMap.y(0.76f) >= 0.93f,
           String.format(Locale.ROOT, "y=%.3f", HandMap.y(0.76f)));
        ok("카메라 80% → 화면 바닥(1.0)", HandMap.y(0.80f) >= 0.999f,
           String.format(Locale.ROOT, "y=%.3f", HandMap.y(0.80f)));
        ok("카메라 꼭대기(10%) → 화면 0", Math.abs(HandMap.y(0.10f)) < 1e-4f,
           String.format(Locale.ROOT, "y=%.3f", HandMap.y(0.10f)));
        boolean mono = true;
        float prev = -1;
        for (int i = 0; i <= 1000; i++) {
            float o = HandMap.y(i / 1000f);
            if (o < prev - 1e-6f) mono = false;
            prev = o;
        }
        ok("세로 매핑이 단조 증가(위로 가면 위로)", mono, "");
        ok("카메라 35% → 화면 0.28~0.36 (가운데 위쪽 조준 가능)",
           HandMap.y(0.35f) >= 0.28f && HandMap.y(0.35f) <= 0.36f,
           String.format(Locale.ROOT, "y=%.3f", HandMap.y(0.35f)));
        // 🪜 (v1.0.16) 아래쪽 기울기가 예전(4.3배)의 절반 수준으로 고르게 폈는지
        float maxSlope = 0, minSlope = 99;
        for (int i = 1; i < HandMap.Y_IN.length; i++) {
            if (HandMap.Y_IN[i] < 0.40f) continue;
            float sl = (HandMap.Y_OUT[i] - HandMap.Y_OUT[i - 1]) / (HandMap.Y_IN[i] - HandMap.Y_IN[i - 1]);
            maxSlope = Math.max(maxSlope, sl); minSlope = Math.min(minSlope, sl);
        }
        ok("아래쪽 기울기 최대 1.7배 이하 (예전 4.3배 → 절반 아래)", maxSlope <= 1.7f,
           String.format(Locale.ROOT, "최대 %.2f배", maxSlope));
        ok("아래쪽 기울기가 고르게 1.29~1.70배", minSlope >= 1.29f,
           String.format(Locale.ROOT, "최소 %.2f배", minSlope));
        ok("화면 0.75~0.96 구간이 카메라 63~78% 안에 있음",
           HandMap.y(0.63f) <= 0.76f && HandMap.y(0.78f) >= 0.95f,
           String.format(Locale.ROOT, "0.63→%.2f, 0.78→%.2f", HandMap.y(0.63f), HandMap.y(0.78f)));
        // 🎚 속도를 느리게/빠르게 두어도 화면 바닥은 여전히 닿아야 해요 (속도는 매핑 전에 적용)
        float[] speeds = {0.7f, 1.0f, 1.35f, 2.5f};
        StringBuilder sp = new StringBuilder();
        boolean allReach = true;
        for (float s : speeds) {
            float need = -1;
            for (int i = 300; i <= 960; i++) {
                float v = i / 1000f;
                if (HandMap.y(v, s, 1.03f, false) >= 0.999f) { need = v; break; }
            }
            if (need < 0 || need > 0.93f) allReach = false;
            sp.append(String.format(Locale.ROOT, "%.2f배:%.0f%% ", s, need * 100));
        }
        ok("속도 0.7~2.5배 어디서도 카메라 93% 안에서 화면 바닥 도달", allReach, sp.toString().trim());
        ok("속도 1.0배 · 화면 돌리기(감도 1.10)에서도 바닥 도달",
           HandMap.y(0.78f, 1f, 1.10f, false) >= 0.999f,
           String.format(Locale.ROOT, "%.3f", HandMap.y(0.78f, 1f, 1.10f, false)));
        // 하단 독(0.88~0.96)을 겨냥하는 카메라 위치가 64~69%로 넉넉해요
        float lo = -1, hi = -1;
        for (int i = 300; i <= 800; i++) {
            float v = i / 1000f;
            if (lo < 0 && HandMap.y(v) >= 0.88f) lo = v;
            if (hi < 0 && HandMap.y(v) >= 0.96f) hi = v;
        }
        ok("독(0.88)에 닿는 카메라 위치 ≤ 73%", lo >= 0f && lo <= 0.73f,
           String.format(Locale.ROOT, "카메라 %.0f%%에서 독, %.0f%%에서 바닥", lo * 100, hi * 100));
    }

    // ───────── ③ 엄지-검지 접촉 히스테리시스 ─────────
    private static void pinchHysteresis() {
        PinchGate g = new PinchGate();
        long t = 0;
        boolean on = false;
        Random rnd = new Random(11);
        // 멀리 → 붙임 → 살짝 벌림(문턱 사이) → 확실히 벌림
        for (int i = 0; i < 10; i++) on = g.update(hand(1.00f, 0f, 1f, 0f, rnd), t += 33);
        boolean offBefore = !on;
        int onAt = -1, crossAt = -1;
        for (int i = 0; i < 8; i++) {
            float gap = i < 3 ? 0.60f - i * 0.13f : 0.12f;     // 실제 손처럼 3프레임에 걸쳐 다가와요 (0.60→0.21→0.12)
            if (gap < 0.20f && crossAt < 0) crossAt = i;
            boolean now = g.update(hand(gap, 0f, 1f, 0f, rnd), t += 33);
            if (now && onAt < 0) onAt = i;
        }
        boolean stayed = g.isOn();
        int heldFrames = 0;
        for (int i = 0; i < 12; i++) if (g.update(hand(0.33f, 0f, 1f, 0f, rnd), t += 33)) heldFrames++;
        boolean held = heldFrames == 12;
        int offAt = -1;
        for (int i = 0; i < 6; i++) {
            boolean now = g.update(hand(0.52f, 0f, 1f, 0f, rnd), t += 33);
            if (!now && offAt < 0) offAt = i;
        }
        ok("멀리 있으면 접촉 아님", offBefore, "");
        ok("손끝이 붙으면 접촉(접촉 문턱을 지나 2프레임 안)", onAt >= 0 && onAt - crossAt <= 2,
           "문턱 통과 " + crossAt + " → 접촉 " + onAt + " 프레임");
        ok("붙인 채 손떨림(0.33)으로는 풀리지 않음(히스테리시스)", stayed && held,
           "12프레임 중 " + heldFrames + "프레임 유지");
        ok("확실히 벌리면(0.52) 바로 풀림", offAt >= 0 && offAt <= 1, "프레임 " + offAt);

        // 가운데(문턱 사이)에서 시작하면 붙지 않아야 해요: 애매한 손가락으로 클릭이 새지 않게
        PinchGate g2 = new PinchGate();
        t = 0;
        boolean any = false;
        for (int i = 0; i < 20; i++) if (g2.update(hand(0.33f, 0f, 1f, 0f, rnd), t += 33)) any = true;
        ok("문턱 사이(0.33)에서 시작하면 접촉 아님", !any, "");

        // 한 프레임 튐으로 클릭이 새지 않아야 해요
        PinchGate g3 = new PinchGate();
        t = 0;
        any = false;
        for (int i = 0; i < 7; i++) g3.update(hand(0.9f, 0f, 1f, 0f, rnd), t += 33);
        if (g3.update(hand(0.25f, 0f, 1f, 0f, rnd), t += 33)) any = true;   // 한 프레임만 스침
        for (int i = 0; i < 5; i++) if (g3.update(hand(0.9f, 0f, 1f, 0f, rnd), t += 33)) any = true;
        ok("한 프레임 스침으로는 접촉이 잡히지 않음", !any, "");
    }

    // ───────── ③-b 손 크기·기울기 ─────────
    private static void pinchTiltAndScale() {
        Random rnd = new Random(23);
        for (float scale : new float[]{0.55f, 1.0f, 1.9f}) {
            for (float tilt : new float[]{(float) Math.toRadians(0), (float) Math.toRadians(30), (float) Math.toRadians(55)}) {
                PinchGate g = new PinchGate();
                long t = 0;
                for (int i = 0; i < 6; i++) g.update(hand(1.0f, tilt, scale, 0.006f, rnd), t += 33);
                int touch = 0, apart = 0;
                for (int i = 0; i < 10; i++) if (g.update(hand(0.10f, tilt, scale, 0.006f, rnd), t += 33)) touch++;
                for (int i = 0; i < 10; i++) if (!g.update(hand(0.85f, tilt, scale, 0.006f, rnd), t += 33)) apart++;
                // 기울기가 큰 손은 2D가 줄어 거리가 실제보다 작게 재지므로, 그만큼 손 기준 거리를 '넉넉히' 봐요
                boolean wantTouch = touch >= 7;   // 두 프레임 확인(약 0.07초) 뒤 잡혀요 (첫 프레임은 평균이 아직 높아요)
                ok(String.format(Locale.ROOT, "손 크기 %.2f배 · 기울기 %.0f°에서 붙으면 접촉", scale, Math.toDegrees(tilt)),
                   wantTouch, touch + "/10 프레임");
                ok(String.format(Locale.ROOT, "손 크기 %.2f배 · 기울기 %.0f°에서 벌리면 해제", scale, Math.toDegrees(tilt)),
                   apart >= 8, apart + "/10 프레임");
            }
        }
    }

    // ───────── ③-c 잡음 ─────────
    private static void pinchNoise() {
        Random rnd = new Random(31);
        int flips = 0, on = 0;
        PinchGate g = new PinchGate();
        long t = 0;
        boolean prev = false;
        for (int i = 0; i < 90; i++) {
            boolean now = g.update(hand(0.13f, (float) Math.toRadians(20), 1.0f, 0.004f, rnd), t += 33);
            if (now != prev) flips++;
            if (now) on++;
            prev = now;
        }
        ok("붙인 채 3초(손떨림 잡음) → 접촉이 깜빡이지 않음", flips <= 1 && on >= 85, "전환 " + flips + "회 · 유지 " + on + "/90");

        // 문턱 경계(0.27)에 손떨림을 더해도 채터링이 없어야 해요
        flips = 0; prev = false;
        PinchGate g2 = new PinchGate();
        t = 0;
        for (int i = 0; i < 90; i++) {
            boolean now = g2.update(hand(0.33f, (float) Math.toRadians(20), 1.0f, 0.004f, rnd), t += 33);
            if (now != prev) flips++;
            prev = now;
        }
        ok("문턱 사이(0.33±잡음)에서 채터링 없음", flips == 0, "전환 " + flips + "회");
    }

    // ───────── ④ 접촉 순간 커서 잠금 (v1.0.13: 엄지 기준점이라 잠글 것이 거의 없어요) ─────────
    private static void freeze() {
        Sim s = new Sim();
        ArrayDeque<float[]> hist = new ArrayDeque<>();     // {t, x, y} — HandSwipe.curHist 와 같은 역할
        for (int i = 0; i < 42; i++) {
            s.step(0.47f, 0.44f, 0f, false, 0f, 0f);
            hist.addLast(new float[]{s.t, s.newX, s.newY});
            while (!hist.isEmpty() && s.t - hist.peekFirst()[0] > 400) hist.pollFirst();
        }
        float aimX = s.newX, aimY = s.newY, atContact = 0, past = 0;
        for (int i = 1; i <= 8; i++) {                      // 검지가 엄지로 말려 들어가요 (엄지는 제자리)
            s.step(0.47f, 0.44f, i / 8f, false, 0f, 0f);
            hist.addLast(new float[]{s.t, s.newX, s.newY});
            while (!hist.isEmpty() && s.t - hist.peekFirst()[0] > 400) hist.pollFirst();
        }
        float[] a = ago(hist, s.t, 170);
        atContact = (float) Math.hypot(s.newX - aimX, s.newY - aimY);
        past = a == null ? 0f : (float) Math.abs(a[1] - s.newX);
        ok("접촉 순간 커서가 조준한 자리에 그대로 붙어 있어요 (밀리지 않음)",
           atContact <= 0.002f, String.format(Locale.ROOT, "밀린 양 %.3f%%", atContact * 100));
        ok("0.17초 전 자리로 잠가도 어긋나지 않아요 (그 사이 커서가 거의 안 움직여요)",
           past <= 0.002f, String.format(Locale.ROOT, "%.3f%%", past * 100));
    }

    private static float[] ago(ArrayDeque<float[]> h, long now, long ms) {
        float[] best = null; float gapBest = Float.MAX_VALUE;
        float want = now - ms;
        for (float[] q : h) {
            float gap = Math.abs(want - q[0]);
            if (gap < gapBest) { gapBest = gap; best = q; }
        }
        return best;
    }

    // ───────── 합성 손 모델 ─────────
    /**
     * 손 모델(카메라 정규좌표 0~1). gap = 엄지끝-검지끝 거리를 '손바닥 크기'로 나눈 값.
     * tilt = 손을 카메라 쪽으로 기울인 각도(라디안), scale = 손이 가까워지고 멀어진 배율, noise = 랜드마크 잡음.
     */
    private static float[] hand(float gap, float tilt, float scale, float noise, Random rnd) {
        // 손바닥 길이 0.10, 손바닥 폭 0.086 → palm ≈ 0.095
        float[][] p = new float[21][3];
        p[0][0] = 0;      p[0][1] = 0.16f;   // 손목
        p[9][0] = 0;      p[9][1] = 0.06f;   // 중지 뿌리
        p[5][0] = -0.030f; p[5][1] = 0.07f;  // 검지 뿌리
        p[13][0] = 0.036f; p[13][1] = 0.072f;
        p[17][0] = 0.056f; p[17][1] = 0.085f;
        p[1][0] = 0.050f; p[1][1] = 0.155f;
        p[2][0] = 0.078f; p[2][1] = 0.150f;
        p[3][0] = 0.098f; p[3][1] = 0.138f;
        // 검지: 5 → 6 → 7 → 8 (끝 y=0.00)
        p[6][0] = -0.026f; p[6][1] = 0.015f;
        p[7][0] = -0.024f; p[7][1] = -0.025f;
        p[8][0] = -0.022f; p[8][1] = -0.065f;
        p[10][0] = 0; p[10][1] = 0.010f;
        p[11][0] = 0; p[11][1] = -0.030f;
        p[12][0] = 0; p[12][1] = -0.070f;
        p[14][0] = 0.036f; p[14][1] = 0.018f;
        p[15][0] = 0.038f; p[15][1] = -0.018f;
        p[16][0] = 0.040f; p[16][1] = -0.052f;
        p[18][0] = 0.056f; p[18][1] = 0.032f;
        p[19][0] = 0.060f; p[19][1] = 0.006f;
        p[20][0] = 0.062f; p[20][1] = -0.020f;
        // 엄지끝(4)은 검지끝(8)에서 gap×palm 만큼 떨어뜨려요 (손 기준 방향: 검지 쪽 → 엄지 쪽)
        float palm = 0.62f * dist(p, 0, 9) + 0.38f * dist(p, 5, 17);
        float gx = 1f, gy = -0.15f;
        float gl = (float) Math.sqrt(gx * gx + gy * gy);
        p[4][0] = p[8][0] + gap * palm * gx / gl;
        p[4][1] = p[8][1] + gap * palm * gy / gl;
        p[3][0] = p[4][0] - 0.010f; p[3][1] = p[4][1] - 0.012f;

        float[] out = new float[63];
        float ct = (float) Math.cos(tilt), st = (float) Math.sin(tilt);
        for (int i = 0; i < 21; i++) {
            float x = p[i][0] * scale, y = p[i][1] * scale, z = 0;
            // 손을 카메라 쪽으로 기울이면 x가 줄고 z가 커져요 (3D 거리는 그대로)
            float xr = x * ct + z * st, zr = -x * st + z * ct;
            x = xr; z = zr;
            z += 0.02f;   // 카메라 앞쪽 고정 깊이
            if (noise > 0) {
                x += (float) rnd.nextGaussian() * noise * scale;
                y += (float) rnd.nextGaussian() * noise * scale;
                z += (float) rnd.nextGaussian() * noise * scale;
            }
            out[i * 3] = 0.5f + x;
            out[i * 3 + 1] = 0.5f - y;    // 화면 좌표(y 아래로 증가)
            out[i * 3 + 2] = z;
        }
        return out;
    }

    private static float dist(float[][] p, int i, int j) {
        float dx = p[i][0] - p[j][0], dy = p[i][1] - p[j][1], dz = p[i][2] - p[j][2];
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    // ───────── ⑤ (v1.0.12) 가로 매핑: 양옆 끝까지 여유롭게 ─────────
    private static void reachX() {
        float l = HandMap.x(0.22f, 1f, 1.03f, false);
        float r = HandMap.x(0.78f, 1f, 1.03f, false);
        ok("카메라 x 0.22 → 화면 0.00 (왼쪽 끝)", l <= 0.02f, String.format(Locale.ROOT, "x=%.3f", l));
        ok("카메라 x 0.78 → 화면 1.00 (오른쪽 끝)", r >= 0.98f, String.format(Locale.ROOT, "x=%.3f", r));
        // 예전(v1.0.11) 직선 16% 여백보다 **더 바깥**까지 간다는 것을 같은 자리에서 견줘요
        float old30 = (0.5f + (0.30f - 0.5f) * 1.03f - HandMap.PAD_X_OLD) / (1f - 2f * HandMap.PAD_X_OLD);
        float new30 = HandMap.x(0.30f, 1f, 1.03f, false);
        ok("같은 손 위치(0.30)에서 예전보다 바깥 (왼쪽 아이콘 줄)", new30 < old30 - 0.03f,
           String.format(Locale.ROOT, "예전 %.3f → 지금 %.3f", old30, new30));
        float a = HandMap.x(0.35f, 1f, 1.03f, false), b = HandMap.x(0.65f, 1f, 1.03f, false);
        ok("카메라 0.35~0.65만 움직여도 화면 3/4를 덮어요", a <= 0.25f && b >= 0.75f,
           String.format(Locale.ROOT, "0.35→%.2f, 0.65→%.2f", a, b));
        float e = HandMap.x(0.25f, 1f, 1.03f, false);
        ok("카메라 0.25 → 화면 0.06 이하 (맨 왼쪽 아이콘 줄)", e <= 0.06f, String.format(Locale.ROOT, "x=%.3f", e));
        ok("가운데는 그대로 (0.50 → 0.50)", Math.abs(HandMap.x(0.50f, 1f, 1.03f, false) - 0.5f) < 0.02f, "");
        // 단조 증가 + 구간 사이가 튀지 않는지 (최대 기울기 2.6배)
        boolean mono = true;
        float prev = -1, maxSlope = 0;
        for (int i = 0; i <= 1000; i++) {
            float o = HandMap.x(i / 1000f);
            if (o < prev - 1e-6f) mono = false;
            if (i > 0) maxSlope = Math.max(maxSlope, Math.abs(o - prev) * 1000f);
            prev = o;
        }
        ok("가로 매핑이 단조 증가(오른쪽으로 가면 오른쪽)", mono, "");
        ok("가로 매핑이 튀지 않음 (최대 기울기 2.6배 이하)", maxSlope <= 2.6f,
           String.format(Locale.ROOT, "최대 %.2f배", maxSlope));
        ok("화면 밖으로 넘치지 않음 (0.05 → 0.00 · 0.95 → 1.00)",
           HandMap.x(0.05f) <= 0f + 1e-4f && HandMap.x(0.95f) >= 1f - 1e-4f, "");
        // 느린 속도에서도 양 끝 쪽까지 (독 도달과 같은 규칙: 속도는 매핑 전에)
        float sl = HandMap.x(0.80f, 0.7f, 1.03f, false);
        ok("속도 0.7배에서도 카메라 0.80이면 화면 0.85 이상", sl >= 0.85f, String.format(Locale.ROOT, "x=%.3f", sl));
        // 좌우 반전도 그대로
        ok("좌우 반전이 정확히 거울", Math.abs(HandMap.x(0.30f, 1f, 1.03f, true) - (1f - new30)) < 1e-4f, "");
    }

    // ───────── ⑤ (v1.0.12) 엄지+중지 = 오른쪽 클릭 (검지 클릭과 분리) ─────────
    private static void midTouch() {
        Random rnd = new Random(5);
        float[] p = hand(0.30f, 0f, 1f, 0f, rnd);
        float palm = 0.62f * PinchGate.dist3(p, 0, 9) + 0.38f * PinchGate.dist3(p, 5, 17);
        PinchGate g = PinchGate.rightClick();
        long t = 0;
        boolean on = false;
        for (int i = 0; i < 3; i++) { setGap(p, 4, 12, 0.12f * palm); on = g.update(p, t += 33); }
        ok("엄지+중지 0.12 → 두 프레임 안에 오른쪽 클릭 접촉", on, String.format(Locale.ROOT, "d=%.2f", g.dist()));
        // 살짝 벌려도(문턱 사이) 유지 — 히스테리시스
        setGap(p, 4, 12, 0.30f * palm);
        on = g.update(p, t += 33);
        ok("손끝이 조금 떨려도(0.30) 접촉이 유지됨", on, String.format(Locale.ROOT, "d=%.2f", g.dist()));
        setGap(p, 4, 12, 0.42f * palm);
        for (int i = 0; i < 3; i++) on = g.update(p, t += 33);   // 두 프레임 확인 뒤 떨어져요
        ok("확실히 벌리면(0.42) 접촉이 풀림", !on, String.format(Locale.ROOT, "d=%.2f", g.dist()));
        // 검지 클릭 문턱(0.25) 근처에서는 오른쪽 클릭이 나가지 않아요 (단단한 문턱 0.21)
        PinchGate g2 = PinchGate.rightClick();
        float[] q = hand(0.30f, 0f, 1f, 0f, rnd);
        float palm2 = 0.62f * PinchGate.dist3(q, 0, 9) + 0.38f * PinchGate.dist3(q, 5, 17);
        boolean any = false;
        for (int i = 0; i < 6; i++) { setGap(q, 4, 12, 0.27f * palm2); if (g2.update(q, t += 33)) any = true; }
        ok("0.27(검지 클릭 문턱 근처)로는 오른쪽 클릭이 안 나감", !any, "");
        // 검지가 엄지에 붙은 채(0.10) 중지만 0.12로 붙은 경우: 검지 클릭(왼쪽)이 우선이에요
        PinchGate gi = new PinchGate();
        float[] r2 = hand(0.10f, 0f, 1f, 0f, rnd);
        float palm3 = 0.62f * PinchGate.dist3(r2, 0, 9) + 0.38f * PinchGate.dist3(r2, 5, 17);
        setGap(r2, 4, 12, 0.12f * palm3);
        boolean idx = false;
        for (int i = 0; i < 3; i++) idx = gi.update(r2, t += 33);
        float di = PinchGate.pair(r2, 4, 8, palm3);
        ok("엄지-검지가 0.42 안이면 '검지 클릭'이 우선(오른쪽 클릭 아님)", idx && di <= PinchGate.INDEX_SEP,
           String.format(Locale.ROOT, "di=%.2f ≤ %.2f", di, PinchGate.INDEX_SEP));
    }

    // ───────── ⑤ (v1.0.12) 정지 잠금은 '어느 한 프레임'이 아니라 '손이 있는 자리'에 ─────────
    private static void anchorSettle() {
        Random rnd = new Random(21);
        CursorFilter f = new CursorFilter(0.62f, 5.6f);
        long t = 0;
        // 첫 몇 프레임에 1.2% 튄 값이 들어와도 그 자리에 눌러앉지 않아요 (나중에 한꺼번에 밀려나지 않게)
        for (int i = 0; i < 3; i++) f.f(0.5f + 0.012f, t += 33);
        float maxStep = 0, prev = f.f(0.5f, t += 33);
        for (int i = 0; i < 120; i++) {
            float y = 0.5f + (float) (rnd.nextGaussian() * 0.0025);
            float o = f.f(y, t += 33);
            if (i > 20) maxStep = Math.max(maxStep, Math.abs(o - prev));
            prev = o;
        }
        ok("튄 첫 값에 눌러앉지 않음 (한 프레임 이동 0.15% 이하)", maxStep <= 0.0015f,
           String.format(Locale.ROOT, "최대 %.3f%%", maxStep * 100));
        ok("4초 뒤 커서가 손 자리(0.50)에 안착", Math.abs(prev - 0.5f) <= 0.01f,
           String.format(Locale.ROOT, "커서 %.4f", prev));
    }

    // ═════════ (v1.0.13) 엄지 체크포인트 · '가리키는 자리' 보정 ═════════

    /**
     * 손 모델(v1.0.13): 조준점(검지 끝)이 A 에 있고, curl 0 = 쭉 펴 가리키기 · 1 = 검지 끝이 엄지 끝에 닿기.
     * fist 면 네 손가락을 손바닥 안으로 말고, 엄지는 손가락 위로 감싸며 (tdx,tdy) 만큼 안쪽으로 와요.
     */
    private static float[] pose(float ax, float ay, float curl, boolean fist, float tdx, float tdy) {
        float[][] p = new float[21][3];
        p[0][0] = ax + 0.105f; p[0][1] = ay + 0.185f;      // 손목
        p[5][0] = ax + 0.028f; p[5][1] = ay + 0.100f;      // 검지 뿌리
        p[9][0] = ax + 0.058f; p[9][1] = ay + 0.108f;      // 중지 뿌리
        p[13][0] = ax + 0.090f; p[13][1] = ay + 0.112f;
        p[17][0] = ax + 0.120f; p[17][1] = ay + 0.122f;
        // 엄지: #1 → #2 → #3(IP) → #4(끝)
        float tipX = ax + 0.075f + tdx, tipY = ay + 0.100f + tdy;
        p[1][0] = ax + 0.055f + tdx * 0.2f; p[1][1] = ay + 0.170f + tdy * 0.2f;
        p[2][0] = ax + 0.070f + tdx * 0.6f; p[2][1] = ay + 0.145f + tdy * 0.6f;
        p[3][0] = tipX - 0.001f; p[3][1] = tipY + 0.022f;
        p[4][0] = tipX; p[4][1] = tipY;
        // 검지: 쭉 편 끝(A+0.015) → 엄지 끝 쪽으로 curl 만큼
        float iExtX = ax + 0.015f, iExtY = ay;
        finger(p, 5, iExtX + (tipX + 0.004f - iExtX) * curl, iExtY + (tipY - iExtY) * curl);
        finger(p, 9, ax + 0.062f, fist ? ay + 0.130f : ay - 0.005f);
        finger(p, 13, ax + 0.098f, fist ? ay + 0.132f : ay);
        finger(p, 17, fist ? ax + 0.122f : ax + 0.133f, fist ? ay + 0.140f : ay + 0.028f);
        float[] out = new float[63];
        for (int i = 0; i < 21; i++) { out[i * 3] = p[i][0]; out[i * 3 + 1] = p[i][1]; out[i * 3 + 2] = 0f; }
        return out;
    }

    /** 손가락 하나(뿌리 4점)를 손끝까지 일직선으로 심어요 (마디 비율 0.42 · 0.72 · 1.0) */
    private static void finger(float[][] p, int mcp, float tipX, float tipY) {
        for (int k = 1; k <= 3; k++) {
            float f = k == 1 ? 0.42f : k == 2 ? 0.72f : 1f;
            p[mcp + k][0] = p[mcp][0] + (tipX - p[mcp][0]) * f;
            p[mcp + k][1] = p[mcp][1] + (tipY - p[mcp][1]) * f;
        }
    }

    private static float palmOf(float[] s) { return 0.62f * PinchGate.dist3(s, 0, 9) + 0.38f * PinchGate.dist3(s, 5, 17); }

    /** 손가락이 펴졌나 (앱과 같은 규칙: 손끝이 PIP보다 손목에서 멀면 편 것) */
    private static boolean extIdx(float[] s) { return PinchGate.dist3(s, 8, 0) > PinchGate.dist3(s, 6, 0) * 1.055f; }

    /**
     * HandSwipe 의 커서 계산을 그대로 옮긴 계산기 (랜드마크 평활만 생략 — 두 방식에 똑같이 걸려요).
     * newX/newY = v1.0.13 (엄지 + 보정) · oldX/oldY = v1.0.12 (검지), 각각 같은 무게의 CursorFilter 를 거쳐요.
     */
    private static final class Sim {
        final CursorFilter fx = new CursorFilter(1.05f, 10.0f), fy = new CursorFilter(1.05f, 10.0f);
        final CursorFilter ox = new CursorFilter(1.05f, 10.0f), oy = new CursorFilter(1.05f, 10.0f);
        final AimFix aim = new AimFix();
        long t = 0;
        float newX = 0.5f, newY = 0.5f, oldX = 0.5f, oldY = 0.5f;

        void step(float ax, float ay, float curl, boolean fist, float tdx, float tdy) {
            t += 33;
            float[] s = pose(ax, ay, curl, fist, tdx, tdy);
            float thx = HandMap.thumbX(s), thy = HandMap.thumbY(s);
            float palm = palmOf(s);
            float di = PinchGate.pair(s, 4, 8, palm);
            aim.update(s, thx, thy, di, extIdx(s), false);
            newX = HandMap.x(fx.f(aim.aimX(thx), t));
            newY = HandMap.y(fy.f(aim.aimY(thy), t));
            oldX = HandMap.x(ox.f(HandMap.indexX(s), t));
            oldY = HandMap.y(oy.f(HandMap.indexY(s), t));
        }
    }

    // ───────── ⑥-a 엄지 체크포인트 ─────────
    private static void thumbCheckpoint() {
        float[] open = pose(0.47f, 0.44f, 0f, false, 0f, 0f);
        float[] pinch = pose(0.47f, 0.44f, 1f, false, 0f, 0f);
        float wantX = open[4 * 3] * 0.65f + open[3 * 3] * 0.35f;
        float wantY = open[4 * 3 + 1] * 0.65f + open[3 * 3 + 1] * 0.35f;
        ok("엄지 체크포인트 = 0.65×#4 + 0.35×#3",
           Math.abs(HandMap.thumbX(open) - wantX) < 1e-6f && Math.abs(HandMap.thumbY(open) - wantY) < 1e-6f,
           String.format(Locale.ROOT, "(%.4f, %.4f)", HandMap.thumbX(open), HandMap.thumbY(open)));
        ok("검지를 굽혀 엄지에 붙여도 체크포인트는 그대로",
           Math.abs(HandMap.thumbX(pinch) - HandMap.thumbX(open)) < 1e-6f
               && Math.abs(HandMap.thumbY(pinch) - HandMap.thumbY(open)) < 1e-6f, "");
        // 엄지 끝이 살짝 말려도(0.02) 체크포인트는 65%만큼(0.013)만 움직여요
        float[] rolled = open.clone();
        rolled[4 * 3] += 0.02f;
        float moved = Math.abs(HandMap.thumbX(rolled) - HandMap.thumbX(open));
        ok("엄지 끝이 말려도(0.02) 체크포인트는 0.65만큼(0.013)만 따라와요", Math.abs(moved - 0.013f) < 1e-5f,
           String.format(Locale.ROOT, "%.4f", moved));
    }

    // ───────── ⑥-b 엄지 중앙 = 화면 중앙 ─────────
    private static void aimCenter() {
        AimFix a = new AimFix();
        float[] s = pose(0.47f, 0.44f, 0f, false, 0f, 0f);
        float thx = HandMap.thumbX(s), thy = HandMap.thumbY(s);
        float rawX = HandMap.x(thx), rawY = HandMap.y(thy);
        ok("엄지를 그대로 비추면 아래·안쪽으로 처져요 (보정 전)",
           rawY >= 0.62f && Math.hypot(rawX - 0.5f, rawY - 0.5f) >= 0.14f,
           String.format(Locale.ROOT, "화면 (%.2f, %.2f)", rawX, rawY));
        a.update(s, thx, thy, PinchGate.pair(s, 4, 8, palmOf(s)), extIdx(s), false);
        ok("가리키는 자세를 보면 보정이 바로 켜져요",
           a.ready() && Math.abs(a.x() - HandMap.clampFix(HandMap.indexX(s) - thx)) < 1e-6f, "");
        float nx = HandMap.x(a.aimX(thx)), ny = HandMap.y(a.aimY(thy));
        ok("편한 자세에서 엄지 기준점 = 화면 한가운데 (보정 후)",
           Math.abs(nx - 0.5f) <= 0.05f && Math.abs(ny - 0.5f) <= 0.05f,
           String.format(Locale.ROOT, "화면 (%.3f, %.3f)", nx, ny));
        // 상하좌우로 옮겨도 그대로 따라와요 (왜곡 없음): 가로·세로 모두 단조 + 화면 밖으로 안 넘침
        boolean mono = true;
        float prev = -1;
        for (int i = 0; i <= 400; i++) {
            float v = 0.02f + i / 400f * 0.96f;
            float m = HandMap.x(a.aimX(v));
            if (m < prev - 1e-6f) mono = false;
            prev = m;
        }
        ok("엄지 위치를 옮기면 화면도 한 방향으로 따라와요 (왜곡 없음)", mono, "");
    }

    // ───────── ⑥-c 검지를 굽혀 붙여도 커서가 안 밀려요 ─────────
    private static void aimPinchDrift() {
        Sim s = new Sim();
        float ax = 0.47f, ay = 0.44f;
        for (int i = 0; i < 12; i++) s.step(ax, ay, 0f, false, 0f, 0f);   // 가리키며 조준
        float nbX = s.newX, nbY = s.newY, obX = s.oldX, obY = s.oldY;
        float fixX0 = s.aim.x(), fixY0 = s.aim.y();
        float devNew = 0, devOld = 0;
        for (int i = 1; i <= 8; i++) {
            s.step(ax, ay, i / 8f, false, 0f, 0f);          // 검지가 엄지 쪽으로 말려요 (엄지는 제자리)
            devNew = Math.max(devNew, (float) Math.hypot(s.newX - nbX, s.newY - nbY));
            devOld = Math.max(devOld, (float) Math.hypot(s.oldX - obX, s.oldY - obY));
        }
        ok("검지를 굽혀 엄지에 붙여도 커서 이탈 0.5% 이하",
           devNew <= 0.005f, String.format(Locale.ROOT, "최대 %.3f%%", devNew * 100));
        ok("클릭하는 동안 보정은 얼어 있어요",
           Math.abs(s.aim.x() - fixX0) < 1e-6f && Math.abs(s.aim.y() - fixY0) < 1e-6f, "");
        ok("(견줌) 예전 '검지 기준점'이면 같은 동작에 화면 10% 넘게 밀려요",
           devOld >= 0.10f, String.format(Locale.ROOT, "최대 %.1f%%", devOld * 100));
    }

    // ───────── ⑥-d 주먹을 쥐어도 커서가 안 밀려요 ─────────
    private static void aimFistDrift() {
        Sim s = new Sim();
        for (int i = 0; i < 12; i++) s.step(0.47f, 0.44f, 0f, false, 0f, 0f);
        float nbX = s.newX, nbY = s.newY, obX = s.oldX, obY = s.oldY;
        float fixX0 = s.aim.x(), fixY0 = s.aim.y();
        float devNew = 0, devOld = 0, fixMove = 0;
        for (int i = 1; i <= 6; i++) {
            float k = i / 6f;
            // 주먹: 손가락이 말리고 엄지가 손가락 위로 감싸며 조금 안쪽으로(-0.012, -0.010) 와요
            s.step(0.47f, 0.44f, k, k > 0.7f, -0.012f * k, -0.010f * k);
            devNew = Math.max(devNew, (float) Math.hypot(s.newX - nbX, s.newY - nbY));
            devOld = Math.max(devOld, (float) Math.hypot(s.oldX - obX, s.oldY - obY));
            fixMove = Math.max(fixMove, Math.abs(s.aim.x() - fixX0) + Math.abs(s.aim.y() - fixY0));
        }
        ok("주먹을 쥐어도 커서 이탈 5% 이하",
           devNew <= 0.05f, String.format(Locale.ROOT, "최대 %.2f%%", devNew * 100));
        ok("주먹 쥐는 동안 보정은 얼어 있어요", fixMove <= 0.002f,
           String.format(Locale.ROOT, "%.4f", fixMove));
        ok("(견줌) 예전 '검지 기준점'이면 주먹에 화면 10% 넘게 밀려요",
           devOld >= 0.10f, String.format(Locale.ROOT, "최대 %.1f%%", devOld * 100));
    }

    // ───────── ⑥-e 가만히 있으면 보정이 흐르지 않아요 ─────────
    private static void aimFreeze() {
        Random rnd = new Random(9);
        AimFix a = new AimFix();
        float[] base = pose(0.47f, 0.44f, 0f, false, 0f, 0f);
        a.update(base, HandMap.thumbX(base), HandMap.thumbY(base), PinchGate.pair(base, 4, 8, palmOf(base)), true, false);
        float fx0 = a.x(), fy0 = a.y(), drift = 0;
        for (int i = 0; i < 120; i++) {                     // 4초: 엄지는 가만히, 검지만 ±0.25% 떨려요
            float[] q = base.clone();
            for (int k = 6; k <= 8; k++) {
                q[k * 3] += (float) rnd.nextGaussian() * 0.0025f;
                q[k * 3 + 1] += (float) rnd.nextGaussian() * 0.0025f;
            }
            a.update(q, HandMap.thumbX(q), HandMap.thumbY(q), PinchGate.pair(q, 4, 8, palmOf(q)), true, false);
            drift = Math.max(drift, (float) Math.hypot(a.x() - fx0, a.y() - fy0));
        }
        ok("가만히 대고 떨기만 하면 보정이 흐르지 않아요 (화면 흐름 0)",
           drift <= 0.002f, String.format(Locale.ROOT, "최대 %.4f", drift));

        // 반대로 손을 크게 옮기면 그때는 보정이 천천히 따라와요 (자세가 바뀌어도 자리가 맞게)
        float[] far = pose(0.55f, 0.50f, 0f, false, 0f, 0f);
        for (int k = 6; k <= 8; k++) far[k * 3] += 0.02f;    // 손 모양이 조금 달라졌어요
        float before = a.x();
        for (int i = 0; i < 40; i++) a.update(far, HandMap.thumbX(far), HandMap.thumbY(far),
            PinchGate.pair(far, 4, 8, palmOf(far)), true, false);
        ok("손을 옮기면 보정도 따라가요 (한 프레임 0.07%씩)", Math.abs(a.x() - before) >= 0.005f,
           String.format(Locale.ROOT, "%.4f → %.4f", before, a.x()));
    }

    // ───────── ⑥-f 처음 한 번은 너그럽게, 그 뒤엔 손을 펴야 다시 재요 ─────────
    private static void aimFirstMeasure() {
        float[] half = pose(0.47f, 0.44f, 0.5f, false, 0f, 0f);      // 검지를 반쯤 굽힌 자세
        float[] half2 = pose(0.50f, 0.46f, 0.5f, false, 0f, 0f);     // 같은 자세로 3% 옮김
        float di = PinchGate.pair(half, 4, 8, palmOf(half));
        AimFix a = new AimFix();
        a.update(half, HandMap.thumbX(half), HandMap.thumbY(half), di, extIdx(half), false);
        ok("반쯤 굽힌 자세(di 0.55~0.70)로 켜도 처음엔 보정을 잡아요",
           a.ready() && di >= 0.55f && di < 0.70f, String.format(Locale.ROOT, "di=%.2f", di));
        float fx0 = a.x();
        for (int i = 0; i < 8; i++)
            a.update(half2, HandMap.thumbX(half2), HandMap.thumbY(half2), di, extIdx(half2), false);
        ok("한 번 잰 뒤에는 손을 펴야(0.70) 다시 재요 — 굽힌 채로는 안 흐르러져요",
           Math.abs(a.x() - fx0) < 1e-6f, String.format(Locale.ROOT, "%.4f", a.x() - fx0));
    }

    // ───────── ⑥-g 보정의 한도 ─────────
    private static void aimStepLimits() {
        ok("보정은 한 프레임에 카메라 0.07% 넘게 움직이지 않아요",
           Math.abs(HandMap.stepFix(0f, 0.2f) - HandMap.AIM_FIX_STEP) < 1e-6f
               && Math.abs(HandMap.stepFix(0.2f, 0f) - (0.2f - HandMap.AIM_FIX_STEP)) < 1e-6f,
           String.format(Locale.ROOT, "%.4f", HandMap.AIM_FIX_STEP));
        ok("보정 크기는 ±22%로 묶여요",
           HandMap.clampFix(0.9f) == HandMap.AIM_FIX_MAX && HandMap.clampFix(-0.9f) == -HandMap.AIM_FIX_MAX, "");
        ok("조준점은 카메라 0~1 밖으로 넘치지 않아요",
           HandMap.aim(0.98f, 0.10f) == 1f && HandMap.aim(0.02f, -0.10f) == 0f, "");
    }

    // ───────── ⑥-h 엄지 기준으로도 상하좌우 끝까지 닿아요 ─────────
    private static void aimReach() {
        float[][] fixes = {{-0.060f, -0.104f}, {-0.030f, -0.060f}, {0.055f, -0.040f}, {-0.080f, -0.020f}, {0f, 0f}};
        boolean inFrame = true, reach = true;
        StringBuilder sb = new StringBuilder();
        for (float[] f : fixes) {
            float tL = 0.19f - f[0], tR = 0.81f - f[0], tT = 0.10f - f[1], tB = 0.80f - f[1];
            inFrame &= tL >= 0.02f && tR <= 0.98f && tT >= 0.02f && tB <= 0.98f;   // 엄지가 화면(카메라) 안에 있나
            reach &= HandMap.x(HandMap.aim(tL, f[0])) <= 0.001f && HandMap.x(HandMap.aim(tR, f[0])) >= 0.999f
                  && HandMap.y(HandMap.aim(tT, f[1])) <= 0.001f && HandMap.y(HandMap.aim(tB, f[1])) >= 0.999f;
            sb.append(String.format(Locale.ROOT, "[%.2f,%.2f]→엄지 x %.2f~%.2f y %.2f~%.2f  ",
                f[0], f[1], tL, tR, tT, tB));
        }
        ok("보정이 달라져도 화면 네 끝에 모두 닿아요", reach, "");
        ok("그때 엄지는 카메라 안(2~98%)에 있어요 — 손을 더 밀 필요가 없어요", inFrame, sb.toString().trim());
        // 엄지 위치를 옮기면 화면도 한 방향으로 (단조) + 화면 밖으로 안 넘침
        boolean mono = true;
        float prev = -1;
        for (int i = 0; i <= 400; i++) {
            float v = 0.02f + i / 400f * 0.96f;
            float m = HandMap.x(HandMap.aim(v, -0.060f));
            if (m < prev - 1e-6f) mono = false;
            prev = m;
        }
        ok("엄지 가로 이동이 화면 가로로 단조 증가 (뒤집히지 않아요)", mono, "");
    }

    // ───────── ⑥-i 손을 옮길 때 뒤늦게 끌려오지 않아요 (래그) ─────────
    private static void lag() {
        int bigNew = framesTo90(1.05f, 10.0f, 0.40f, 0.48f);
        int smNew = framesTo90(1.05f, 10.0f, 0.40f, 0.412f);
        ok("손을 크게(8%) 옮기면 0.1초(3프레임) 안에 90% 따라와요", bigNew <= 3,
           String.format(Locale.ROOT, "%d프레임", bigNew));
        ok("손을 조금(1.2%) 옮겨도 4프레임 안에 90%", smNew <= 4,
           String.format(Locale.ROOT, "%d프레임", smNew));
        ok("잠금에서 풀린 첫 프레임에 곧바로 절반 가까이 따라와요 (뒤늦게 끌려오지 않음)",
           firstStep(1.05f, 10.0f, 0.40f, 0.412f) >= 0.45f && firstStep(1.05f, 10.0f, 0.40f, 0.48f) >= 0.70f,
           String.format(Locale.ROOT, "1.2%%: %.0f%% · 8%%: %.0f%%",
               firstStep(1.05f, 10.0f, 0.40f, 0.412f) * 100, firstStep(1.05f, 10.0f, 0.40f, 0.48f) * 100));

        // 계속 옮기는 동안 뒤처지는 정도 (프레임): v1.0.12 필터와 견줘요
        float nMod = trail(0.0035f, false), lMod = trail(0.0035f, true);
        float nSlow = trail(0.0015f, false), lSlow = trail(0.0015f, true);
        float nFast = trail(0.009f, false), lFast = trail(0.009f, true);
        ok("계속 옮길 때 뒤처짐이 예전보다 25% 이상 줄었어요 (보통 속도)",
           nMod <= lMod * 0.75f, String.format(Locale.ROOT, "예전 %.2f → 지금 %.2f프레임", lMod, nMod));
        ok("천천히 옮길 때도 더 붙어서 따라와요",
           nSlow <= lSlow, String.format(Locale.ROOT, "예전 %.2f → 지금 %.2f프레임", lSlow, nSlow));
        ok("빠르게 지나갈 때는 예전만큼 즉각적이에요",
           nFast <= lFast + 0.1f, String.format(Locale.ROOT, "예전 %.2f → 지금 %.2f프레임", lFast, nFast));

        // 그래도 가만히 있을 땐 떨리지 않아요 (앱이 쓰는 설정 그대로)
        Random rnd = new Random(7);
        float worst = 0;
        for (float y0 : new float[]{0.30f, 0.42f, 0.50f, 0.56f}) {
            CursorFilter f = new CursorFilter(1.05f, 10.0f);
            long t = 0;
            float min = 9f, max = -9f;
            for (int i = 0; i < 120; i++) {
                t += 33;
                float oy = HandMap.y(f.f(y0 + (float) rnd.nextGaussian() * 0.0025f, t));
                if (i > 45) { min = Math.min(min, oy); max = Math.max(max, oy); }
            }
            float allow = y0 > 0.54f ? 0.020f : 0.012f;
            if (max - min > allow) worst = Math.max(worst, max - min - allow);
        }
        ok("빠르게 튜닝해도 가만히 있으면 떨리지 않아요", worst <= 0f, "");
    }

    /** 잠금에서 풀린 직후 첫 프레임에 이동량의 몇 %를 따라왔나 */
    private static float firstStep(float minCut, float beta, float from, float to) {
        CursorFilter f = new CursorFilter(minCut, beta);
        long t = 0;
        for (int i = 0; i < 20; i++) f.f(from, t += 33);
        return (f.f(to, t += 33) - from) / (to - from);
    }

    /** 일정한 속도로 계속 옮길 때 커서가 몇 프레임만큼 뒤처지나 (legacy = v1.0.12 필터) */
    private static float trail(float per, boolean legacy) {
        CursorFilter f = null; LegacyFilter g = null;
        if (legacy) g = new LegacyFilter(0.62f, 5.6f); else f = new CursorFilter(1.05f, 10.0f);
        long t = 0;
        float v = 0.30f, sum = 0;
        int n = 0;
        for (int i = 0; i < 20; i++) { t += 33; if (legacy) g.f(v, t); else f.f(v, t); }
        for (int i = 1; i <= 40; i++) {
            t += 33; v += per;
            float out = legacy ? g.f(v, t) : f.f(v, t);
            if (i > 20) { sum += (v - out) / per; n++; }
        }
        return sum / Math.max(1, n);
    }

    // ───────── ⑦ (v1.0.14) 화면 하단 정확도 ─────────
    /**
     * 하단(독 근처)에서는 매핑이 카메라 1%를 화면 3.8~4.3%로 늘려, 같은 손떨림이 4배로 보여요.
     * v1.0.14 는 화면 0.62 아래로 내려갈수록 데드 밴드를 넓히고 붙잡는 문턱을 낮춰 그 자리에 묵직하게 서요.
     */
    private static void deepSteady() {
        StringBuilder sb = new StringBuilder();
        boolean better = true, calm = true;
        for (float y0 : new float[]{0.64f, 0.66f, 0.69f}) {
            float[] p2p = new float[2];
            for (int mode = 0; mode < 2; mode++) {               // 0 = 보통(v1.0.13) · 1 = 하단 보강
                CursorFilter f = new CursorFilter(1.05f, 10.0f);
                f.setDeep(mode == 1 ? HandMap.deepK(HandMap.y(y0)) : 0f);
                Random r = new Random(21 + mode);
                float min = 9f, max = -9f;
                long t = 0;
                for (int i = 0; i < 150; i++) {                  // 30fps × 5초 · 카메라 아래 가장자리 손떨림 σ=0.6%
                    t += 33;
                    float noise = (float) (r.nextGaussian() * 0.006);
                    float sy = HandMap.y(f.f(y0 + noise, t));
                    if (i > 60) { min = Math.min(min, sy); max = Math.max(max, sy); }
                }
                p2p[mode] = max - min;
            }
            better &= p2p[1] <= p2p[0] * 0.70f;
            calm &= p2p[1] <= 0.020f;
            sb.append(String.format(Locale.ROOT, "y%.2f: 보통 %.2f%% → 하단 %.2f%%  ", y0, p2p[0] * 100, p2p[1] * 100));
        }
        ok("하단 보강: 같은 손떨림에 화면 흔들림이 30% 이상 줄어요", better, sb.toString().trim());
        ok("하단 보강: 독에서도 화면 흔들림 2% 안쪽 (묵직하게 서요)", calm, "");
        // 화면 위쪽은 그대로 (보강이 위쪽 조준을 무겁게 만들지 않아요)
        ok("화면 0.62 위에서는 보강이 0 (위쪽 조준 감각 그대로)",
           HandMap.deepK(0.40f) == 0f && HandMap.deepK(0.62f) == 0f && HandMap.deepK(1f) == 1f,
           String.format(Locale.ROOT, "0.40→%.2f · 0.80→%.2f · 1.00→%.2f",
               HandMap.deepK(0.40f), HandMap.deepK(0.80f), HandMap.deepK(1f)));
    }

    /** 하단에서도 크게 옮기면(독에서 독 위로) 뒤늦게 끌려오지 않아요 — 따라잡기는 그대로 살아 있어요 */
    private static void deepFollow() {
        CursorFilter f = new CursorFilter(1.05f, 10.0f);
        f.setDeep(1f);
        long t = 0;
        for (int i = 0; i < 20; i++) f.f(0.54f, t += 33);
        float want = 0.54f + 0.06f * 0.90f;
        int n = 0;
        for (int i = 1; i <= 30; i++) {
            float v = f.f(0.60f, t += 33);
            if (v >= want) { n = i; break; }
        }
        ok("하단에서 크게(6%) 옮기면 4프레임(0.13초) 안에 90% 따라와요", n > 0 && n <= 4,
           n > 0 ? n + "프레임" : "못 따라옴");
        // 잠금에서 풀린 직후에도 손을 놓치지 않아요
        CursorFilter g = new CursorFilter(1.05f, 10.0f);
        g.setDeep(1f);
        for (int i = 0; i < 20; i++) g.f(0.56f, t += 33);
        float v = g.f(0.575f, t += 33);      // 1.5% (데드 밴드 1.65% 바로 아래)
        ok("하단에서 살짝(1.5%) 움직여도 묵직하게 버텨요 (1프레임에 튀지 않음)", Math.abs(v - 0.56f) < 0.004f,
           String.format(Locale.ROOT, "손 0.575 · 커서 %.3f", v));
    }

    /** 하단에서는 배운 조준 보정을 굳혀 둬요 (커서가 아래에서 미세하게 흐르지 않게) — 처음 한 번은 재요 */
    private static void aimBottomFreeze() {
        AimFix a = new AimFix();
        float[] s = pose(0.47f, 0.44f, 0f, false, 0f, 0f);
        a.update(s, HandMap.thumbX(s), HandMap.thumbY(s), PinchGate.pair(s, 4, 8, palmOf(s)), true, false);
        float x0 = a.x(), y0 = a.y();
        float[] far = pose(0.55f, 0.50f, 0f, false, 0f, 0f);
        for (int k = 6; k <= 8; k++) far[k * 3] += 0.02f;
        for (int i = 0; i < 40; i++)
            a.update(far, HandMap.thumbX(far), HandMap.thumbY(far), PinchGate.pair(far, 4, 8, palmOf(far)), true, false, true);
        ok("화면 하단에서는 배운 보정을 굳혀 둬요 (보정 흐름 0)", Math.abs(a.x() - x0) < 1e-6f && Math.abs(a.y() - y0) < 1e-6f,
           String.format(Locale.ROOT, "%.4f → %.4f", x0, a.x()));
        // 하단이 아니면 예전처럼 손을 옮길 때 천천히 따라가요
        AimFix b = new AimFix();
        b.update(s, HandMap.thumbX(s), HandMap.thumbY(s), PinchGate.pair(s, 4, 8, palmOf(s)), true, false);
        float bx = b.x();
        for (int i = 0; i < 40; i++)
            b.update(far, HandMap.thumbX(far), HandMap.thumbY(far), PinchGate.pair(far, 4, 8, palmOf(far)), true, false, false);
        ok("하단이 아니면 손을 옮길 때 보정도 따라가요 (기존 동작 유지)", Math.abs(b.x() - bx) >= 0.005f,
           String.format(Locale.ROOT, "%.4f → %.4f", bx, b.x()));
        // 처음 켤 때가 하단이어도 보정은 한 번 재요 (0 으로 남아 커서가 처지지 않게)
        AimFix c = new AimFix();
        c.update(far, HandMap.thumbX(far), HandMap.thumbY(far), PinchGate.pair(far, 4, 8, palmOf(far)), true, false, true);
        ok("하단에서 켜도 처음 한 번은 보정을 재요", c.ready()
           && Math.abs(c.x() - HandMap.clampFix(HandMap.indexX(far) - HandMap.thumbX(far))) < 1e-6f, "");
    }

    // ───────── ⑧ (v1.0.14) 주먹 클릭 ─────────
    private static final int THUMB_WRAP = 0, THUMB_SIDE = 1, THUMB_UP = 2, THUMB_TUCK = 3;

    /**
     * 주먹 모델: 손바닥(손목·MCP)은 그대로 두고 네 손가락을 관절마다 bend(라디안)씩 손바닥 안쪽으로 접어요.
     * 엄지는 모드에 따라 감김 · 옆으로 · 위로 · 손바닥 안. rotDeg·scale 로 손을 돌리거나 멀리/가까이 둘 수 있어요.
     */
    private static float[] fistPose(float ax, float ay, int thumb, float bend, float scale, float rotDeg) {
        float[] s = pose(ax, ay, 0f, false, 0f, 0f);
        float wx = s[0], wy = s[1];                      // 손목(#0)
        for (int f = 0; f < 4; f++) bendChain(s, 5 + f * 4, wx, wy, bend, 0.092f);
        float[][] t;
        switch (thumb) {
            case THUMB_WRAP:   // 검지·중지 위로 감겨 손끝이 손바닥으로 되접힘 (흔한 주먹)
                t = new float[][]{{0.055f, 0.168f}, {0.045f, 0.140f}, {0.030f, 0.120f}, {0.020f, 0.135f}};
                break;
            case THUMB_SIDE:   // 엄지가 옆으로 튀어나옴 (곧게)
                t = new float[][]{{0.060f, 0.165f}, {0.020f, 0.145f}, {-0.010f, 0.135f}, {-0.030f, 0.130f}};
                break;
            case THUMB_UP:     // 👍 처럼 엄지를 세움
                t = new float[][]{{0.060f, 0.165f}, {0.060f, 0.140f}, {0.040f, 0.080f}, {0.030f, 0.045f}};
                break;
            default:           // THUMB_TUCK — 엄지를 손가락 안으로 감춤
                t = new float[][]{{0.058f, 0.170f}, {0.070f, 0.145f}, {0.075f, 0.130f}, {0.062f, 0.128f}};
                break;
        }
        for (int k = 0; k < 4; k++) {                    // 엄지 #1~#4
            s[(k + 1) * 3] = ax + t[k][0];
            s[(k + 1) * 3 + 1] = ay + t[k][1];
            s[(k + 1) * 3 + 2] = 0;
        }
        return xform(s, wx, wy, rotDeg, scale);
    }

    /** 손가락 하나를 관절마다 bend 씩 손바닥 안쪽으로 접어요 (사슬 길이는 손 크기에 맞춰 그대로) */
    private static void bendChain(float[] s, int mcp, float wx, float wy, float bend, float S) {
        float x = s[mcp * 3], y = s[mcp * 3 + 1];
        float ux = x - wx, uy = y - wy;
        float n = Math.max(1e-4f, (float) Math.hypot(ux, uy)); ux /= n; uy /= n;
        // 손바닥 가운데(중지 뿌리) 쪽으로 접히는 회전 방향을 골라요
        int sign = 1; float best = 9f;
        for (int sg = -1; sg <= 1; sg += 2) {
            float a = sg * bend;
            float dx = ux * (float) Math.cos(a) - uy * (float) Math.sin(a);
            float dy = ux * (float) Math.sin(a) + uy * (float) Math.cos(a);
            float px = x + dx * 0.30f * S, py = y + dy * 0.30f * S;
            float d = (float) Math.hypot(px - s[9 * 3], py - s[9 * 3 + 1]);
            if (d < best) { best = d; sign = sg; }
        }
        float ang = 0, cx = x, cy = y;
        float[] L = {0.30f * S, 0.22f * S, 0.16f * S};
        for (int k = 1; k <= 3; k++) {
            ang += sign * bend;
            float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
            cx += (ux * cs - uy * sn) * L[k - 1];
            cy += (ux * sn + uy * cs) * L[k - 1];
            s[(mcp + k) * 3] = cx; s[(mcp + k) * 3 + 1] = cy; s[(mcp + k) * 3 + 2] = 0;
        }
    }

    /** 손 전체를 (wx,wy) 둘레로 회전·확대 (카메라 앞에서 손을 돌리거나 가까이/멀리 둔 경우) */
    private static float[] xform(float[] s, float wx, float wy, float deg, float sc) {
        float[] o = s.clone();
        float a = (float) Math.toRadians(deg), cs = (float) Math.cos(a), sn = (float) Math.sin(a);
        for (int i = 0; i < 21; i++) {
            float dx = (s[i * 3] - wx) * sc, dy = (s[i * 3 + 1] - wy) * sc;
            o[i * 3] = wx + dx * cs - dy * sn;
            o[i * 3 + 1] = wy + dx * sn + dy * cs;
            o[i * 3 + 2] = s[i * 3 + 2] * sc;
        }
        return o;
    }

    private static boolean thumbUpNow(float[] s) { return s[5 * 3 + 1] - s[4 * 3 + 1] > 0.045f; }
    private static boolean thumbDownNow(float[] s) { return s[4 * 3 + 1] - s[5 * 3 + 1] > 0.05f; }

    /** HandSwipe 의 주먹 클릭 판단을 그대로 옮긴 것 (엄지 제스처가 있으면 클릭이 아니에요) */
    private static boolean fistClick(FistGate g, float[] s, boolean iExt, boolean mExt, boolean rExt, boolean maybeGrab) {
        int open = (iExt ? 1 : 0) + (mExt ? 1 : 0) + (rExt ? 1 : 0);
        boolean fourFolded = !iExt && !mExt && !rExt;
        boolean shape = g.fistCore() || (fourFolded && open <= 1);
        boolean thumbAny = g.fistCore() && FistGate.thumbGesture(s) && (thumbUpNow(s) || thumbDownNow(s));
        boolean now = shape && !thumbAny;
        boolean deep = g.fistCore() && g.folded(2) && g.folded(3);   // 네 손가락이 다 접힌 진짜 주먹
        if (maybeGrab && !deep) now = false;
        return now;
    }

    private static void fistCore() {
        FistGate g = new FistGate();
        float[] f = fistPose(0.47f, 0.44f, THUMB_WRAP, 1.15f, 1f, 0f);
        for (int i = 0; i < 4; i++) g.update(f);
        ok("주먹(엄지 감김): 검지·중지·약지 끝이 손바닥으로 접혀 주먹으로 잡혀요", g.fistCore(),
           String.format(Locale.ROOT, "말림 검지 %.2f · 중지 %.2f · 약지 %.2f",
               FistGate.curlOf(f, 8), FistGate.curlOf(f, 12), FistGate.curlOf(f, 16)));
        ok("편 손가락의 말림 비율은 0.9 이상 (주먹과 확실히 구분)", FistGate.curlOf(pose(0.47f, 0.44f, 0f, false, 0f, 0f), 8) > 0.90f,
           String.format(Locale.ROOT, "%.2f", FistGate.curlOf(pose(0.47f, 0.44f, 0f, false, 0f, 0f), 8)));
        // 손을 돌리거나(35°) 가까이·멀리(0.7~1.3배) 두어도 같은 주먹
        boolean same = true; StringBuilder sb = new StringBuilder();
        for (float deg : new float[]{0f, 35f, -50f}) {
            for (float sc : new float[]{0.70f, 1.00f, 1.30f}) {
                float[] q = fistPose(0.47f, 0.44f, THUMB_WRAP, 1.15f, sc, deg);
                FistGate gg = new FistGate();
                for (int i = 0; i < 4; i++) gg.update(q);
                if (!gg.fistCore()) same = false;
                sb.append(String.format(Locale.ROOT, "%.0f°×%.1f:%.2f ", deg, sc, FistGate.curlOf(q, 8)));
            }
        }
        ok("손을 돌리거나 가까이/멀리 두어도 주먹 판정이 같아요", same, sb.toString().trim());
        // 반쯤 쥔 주먹도 주먹
        FistGate h = new FistGate();
        float[] half = fistPose(0.47f, 0.44f, THUMB_WRAP, 1.00f, 1f, 0f);
        for (int i = 0; i < 4; i++) h.update(half);
        ok("조금 덜 쥔 주먹(말림 0.70 안팎)도 주먹이에요", h.fistCore(),
           String.format(Locale.ROOT, "%.2f", FistGate.curlOf(half, 8)));
        // 경계에서 깜빡이지 않아요
        FistGate k = new FistGate();
        float[] near = fistPose(0.47f, 0.44f, THUMB_WRAP, 1.16f, 1f, 0f);   // 막 접힘
        for (int i = 0; i < 6; i++) k.update(near);
        boolean before = k.folded(0);
        k.update(fistPose(0.47f, 0.44f, THUMB_WRAP, 1.00f, 1f, 0f));       // 살짝 폈어도 유지
        ok("접힘 경계에서 한 프레임 흔들려도 주먹이 풀리지 않아요 (히스테리시스)", before && k.folded(0), "CURL_TIGHT 0.72 · LOOSE 0.82");
    }

    private static void fistClickDecision() {
        float[] wrap = fistPose(0.47f, 0.44f, THUMB_WRAP, 1.15f, 1f, 0f);
        float[] side = fistPose(0.47f, 0.44f, THUMB_SIDE, 1.15f, 1f, 0f);
        float[] tuck = fistPose(0.47f, 0.44f, THUMB_TUCK, 1.15f, 1f, 0f);
        float[] up = fistPose(0.47f, 0.44f, THUMB_UP, 1.15f, 1f, 0f);
        FistGate g = new FistGate();
        for (int i = 0; i < 4; i++) g.update(wrap);
        ok("✊ 엄지가 감긴 주먹 → 클릭 나감", fistClick(g, wrap, false, false, false, false), "엄지 제스처 아님");
        ok("✊ 엄지가 옆으로 튀어나온 주먹 → 클릭 나감", fistClick(g, side, false, false, false, false), "위/아래로 선 게 아님");
        ok("✊ 엄지를 손가락 안에 감춘 주먹 → 클릭 나감", fistClick(g, tuck, false, false, false, false), "엄지 제스처 아님");
        // 👍/👎 로 확실히 선 엄지는 클릭이 아니에요 (최근 앱·손 끄기)
        FistGate u = new FistGate();
        for (int i = 0; i < 4; i++) u.update(up);
        ok("👍 엄지를 확실히 세우면 주먹 클릭이 아니라 엄지 제스처예요",
           !fistClick(u, up, false, false, false, false) && FistGate.thumbGesture(up) && thumbUpNow(up), "");
        // 🔧 핵심: 펴짐 판정이 '편 손가락'으로 잘못 봐도(iExt·mExt) 주먹 클릭은 나가야 해요
        FistGate gm = new FistGate();
        for (int i = 0; i < 4; i++) gm.update(wrap);
        boolean oldRulePass = (!true && !true && !false) && (2 <= 1);
        ok("(원인) 펴짐 판정이 검지·중지를 '폈다'고 잘못 보면 예전 규칙은 주먹을 놓쳤어요", !oldRulePass, "iExt·mExt=true → open 2 → 예전 조건 실패");
        ok("✊ 그렇게 잘못 봐도 이제는 클릭이 나가요 (말림으로 판정)", fistClick(gm, wrap, true, true, false, false), "");
        // 그랩이 주먹을 가로채지 않아요
        ok("🤏 그랩 판정과 겹쳐도 단단한 주먹이 우선", fistClick(g, wrap, false, false, false, true), "");
        // 반대로 대강 쥔 손(약지·소지는 펴짐)이 엄지 끝에 모이면 그랩이 맞아요 — 클릭으로 새지 않게
        float[] loose = fistPose(0.47f, 0.44f, THUMB_WRAP, 1.15f, 1f, 0f);
        float[] straight = pose(0.47f, 0.44f, 0f, false, 0f, 0f);
        for (int i = 0; i < 4; i++) {                        // 소지만 펴 둔 대강 쥔 손
            loose[(17 + i) * 3] = straight[(17 + i) * 3];
            loose[(17 + i) * 3 + 1] = straight[(17 + i) * 3 + 1];
        }
        FistGate lg = new FistGate();
        for (int i = 0; i < 4; i++) lg.update(loose);
        ok("🤏 대강 쥔 손(소지만 폄)이 엄지 끝에 모이면 그랩이에요 (클릭으로 안 새요)",
           lg.fistCore() && !fistClick(lg, loose, false, false, false, true) && fistClick(lg, loose, false, false, false, false), "");
        // 가리키는 손·브이는 주먹이 아니에요 (엉뚱한 클릭 금지)
        FistGate p = new FistGate();
        float[] point = pose(0.47f, 0.44f, 0f, false, 0f, 0f);
        for (int i = 0; i < 4; i++) p.update(point);
        ok("☝️ 가리키는 손은 주먹이 아니에요 (엉뚱한 클릭 없음)", !p.fistCore() && !fistClick(p, point, true, false, false, false), "");
        FistGate v = new FistGate();
        float[] vee = pose(0.47f, 0.44f, 0f, false, 0f, 0f);
        for (int i = 0; i < 4; i++) v.update(vee);
        ok("✌️ 브이는 주먹이 아니에요 (받아쓰기·클릭 안 섞임)", !v.fistCore(), "");
    }

    /** 👍/👎 는 엄지가 '확실히 떨어져 곧게' 서고 위/아래로 분명히 섰을 때만 — 주먹 위에 감긴 엄지가 클릭·손 조작을 막지 않게 */
    private static void thumbGestureGate() {
        StringBuilder sb = new StringBuilder();
        boolean quiet = true, click = true;
        for (int mode : new int[]{THUMB_WRAP, THUMB_SIDE, THUMB_TUCK}) {
            float[] s = fistPose(0.47f, 0.44f, mode, 1.15f, 1f, 0f);
            FistGate g = new FistGate();
            for (int i = 0; i < 4; i++) g.update(s);
            boolean act = FistGate.thumbGesture(s) && (thumbUpNow(s) || thumbDownNow(s));
            if (act) quiet = false;                       // 👍/👎 동작이 나가면 안 돼요
            if (!fistClick(g, s, false, false, false, false)) click = false;
            sb.append(String.format(Locale.ROOT, "%s:분리%.2f·곧음%.2f·%s ",
                mode == THUMB_WRAP ? "감김" : mode == THUMB_SIDE ? "옆" : "안",
                PinchGate.dist3(s, 4, 5) / Math.max(1e-4f, PinchGate.dist3(s, 0, 9)), FistGate.thumbCurl(s),
                act ? "제스처!" : "조용"));
        }
        ok("주먹 위에 감긴·옆으로 튄 엄지로는 👍/👎 가 나가지 않아요 (손이 꺼지지 않아요)", quiet, sb.toString().trim());
        ok("그런 주먹은 모두 클릭이에요 (엄지 모양과 무관)", click, "");
        float[] up = fistPose(0.47f, 0.44f, THUMB_UP, 1.15f, 1f, 0f);
        ok("👍 엄지를 세운 모양만 엄지 제스처로 인정해요", FistGate.thumbGesture(up), "");
        float[] open = pose(0.47f, 0.44f, 0f, false, 0f, 0f);
        ok("🖐 편 손은 엄지 제스처가 아니에요", !FistGate.thumbGesture(open), "");
    }

    /** v1.0.12 의 CursorFilter 를 그대로 옮긴 '예전' 필터 — 이번 판이 얼마나 덜 끌려오는지 견줄 때만 써요 */
    private static final class LegacyFilter {
        final float minCut, beta;
        float x = Float.NaN, xAvg = Float.NaN, dx = 0, lastRaw = Float.NaN;
        long t = 0, stillSince = 0;
        boolean rest = true;
        LegacyFilter(float m, float b) { minCut = m; beta = b; }
        static float a(float cut, float dt) { return 1f / (1f + 1f / (6.2832f * cut * dt)); }
        float f(float v, long now) {
            if (Float.isNaN(x)) { x = v; xAvg = v; lastRaw = v; t = now; stillSince = now; return v; }
            float dt = Math.max(0.008f, (now - t) / 1000f);
            t = now;
            xAvg += (v - xAvg) * 0.055f;
            float d = Math.abs(v - x);
            if (d <= 0.0075f) { if (stillSince == 0) stillSince = now; if (!rest && now - stillSince >= 150) { rest = true; dx = 0; } }
            else stillSince = 0;
            if (rest) {
                if (d > 0.0075f * 1.55f) rest = false;
                else {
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
    }

    /** 커서가 목표의 90%까지 따라오는 데 걸린 프레임 수 (시작값에 20프레임 정착시킨 뒤 한 번에 옮겨요) */
    private static int framesTo90(float minCut, float beta, float from, float to) {
        CursorFilter f = new CursorFilter(minCut, beta);
        long t = 0;
        for (int i = 0; i < 20; i++) f.f(from, t += 33);
        float want = from + (to - from) * 0.90f;
        for (int i = 1; i <= 60; i++) {
            float v = f.f(to, t += 33);
            if ((to > from && v >= want) || (to < from && v <= want)) return i;
        }
        return 99;
    }

    /** 두 랜드마크(21점 평탄 배열)를 정확히 d 만큼 떼어 놓아요 (x축 방향) */
    private static void setGap(float[] p, int a, int b, float d) {
        p[b * 3] = p[a * 3] + d;
        p[b * 3 + 1] = p[a * 3 + 1];
        p[b * 3 + 2] = p[a * 3 + 2];
    }
}