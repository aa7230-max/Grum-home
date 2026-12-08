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
            // 화면 아래쪽은 매핑이 4배 늘어나므로 허용치를 조금 넓혀요
            float allow = y0 > 0.54f ? 0.020f : 0.006f;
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

    // ───────── ② 화면 맨 아래(독) 도달 ─────────
    private static void reach() {
        ok("카메라 58%(팔을 편하게 든 자세) → 화면 0.96 이상(독 중앙~하단)",
           HandMap.y(0.58f) >= 0.96f, String.format(Locale.ROOT, "y=%.3f", HandMap.y(0.58f)));
        ok("카메라 55% → 화면 0.90 이상",
           HandMap.y(0.55f) >= 0.90f, String.format(Locale.ROOT, "y=%.3f", HandMap.y(0.55f)));
        ok("카메라 60% → 화면 바닥(1.0)",
           HandMap.y(0.60f) >= 0.999f, String.format(Locale.ROOT, "y=%.3f", HandMap.y(0.62f)));
        ok("카메라 꼭대기(10%) → 화면 0",
           Math.abs(HandMap.y(0.10f)) < 1e-4f, String.format(Locale.ROOT, "y=%.3f", HandMap.y(0.10f)));
        boolean mono = true;
        float prev = -1;
        for (int i = 0; i <= 1000; i++) {
            float o = HandMap.y(i / 1000f);
            if (o < prev - 1e-6f) mono = false;
            prev = o;
        }
        ok("세로 매핑이 단조 증가(위로 가면 위로)", mono, "");
        // 손을 편하게 든 자세(카메라 35%)에서 화면 가운데~위쪽을 가리킬 수 있어야 해요
        ok("카메라 35% → 화면 0.28~0.36 (가운데 위쪽 조준 가능)",
           HandMap.y(0.35f) >= 0.28f && HandMap.y(0.35f) <= 0.36f,
           String.format(Locale.ROOT, "y=%.3f", HandMap.y(0.35f)));
        // 화면 아래 1/4(0.75~0.96)은 카메라 51~58%에서 닿아요 = 팔을 조금만 내려도 됨
        ok("화면 0.75~0.96 구간이 카메라 50~58% 안에 있음",
           HandMap.y(0.50f) <= 0.76f && HandMap.y(0.58f) >= 0.96f,
           String.format(Locale.ROOT, "0.50→%.2f, 0.58→%.2f", HandMap.y(0.50f), HandMap.y(0.58f)));
        // 🎚 속도를 느리게/빠르게 두어도 화면 바닥은 여전히 닿아야 해요 (속도는 매핑 전에 적용)
        float[] speeds = {0.7f, 1.0f, 1.35f, 2.5f};
        StringBuilder sp = new StringBuilder();
        boolean allReach = true;
        for (float s : speeds) {
            float need = -1;
            for (int i = 300; i <= 900; i++) {
                float v = i / 1000f;
                if (HandMap.y(v, s, 1.03f, false) >= 0.999f) { need = v; break; }
            }
            if (need < 0 || need > 0.68f) allReach = false;
            sp.append(String.format(Locale.ROOT, "%.2f배:%.0f%% ", s, need * 100));
        }
        ok("속도 0.7~2.5배 어디서도 카메라 68% 안에서 화면 바닥 도달", allReach, sp.toString().trim());
        ok("속도 1.0배 · 화면 돌리기(감도 1.10)에서도 바닥 도달",
           HandMap.y(0.60f, 1f, 1.10f, false) >= 0.999f,
           String.format(Locale.ROOT, "%.3f", HandMap.y(0.60f, 1f, 1.10f, false)));
        // 하단 독(0.88~0.96)을 겨냥하는 카메라 위치가 55~58%로 넉넉해요
        float lo = -1, hi = -1;
        for (int i = 300; i <= 800; i++) {
            float v = i / 1000f;
            if (lo < 0 && HandMap.y(v) >= 0.88f) lo = v;
            if (hi < 0 && HandMap.y(v) >= 0.96f) hi = v;
        }
        ok("독(0.88)에 닿는 카메라 위치 ≤ 54%", lo >= 0f && lo <= 0.545f,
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

    // ───────── ④ 접촉 순간 커서 잠금 ─────────
    private static void freeze() {
        CursorFilter f = new CursorFilter(0.75f, 5.8f);
        ArrayDeque<float[]> hist = new ArrayDeque<>();     // {t, x, y} — HandSwipe.curHist 와 같은 역할
        float cx = 0.5f, cy = 0.5f;
        long t = 0;
        float pp = 0.50f, di = 1.0f;
        float beforeScreen = 0;
        for (int i = 0; i < 42; i++) {                      // 1.4초 동안 0.50에 조준
            t += 33;
            float sy = f.f(0.50f, t) + f.lead();
            cx = 0.5f; cy = HandMap.y(sy);
            beforeScreen = cy;
            hist.addLast(new float[]{t, cx, cy});
            while (!hist.isEmpty() && t - hist.peekFirst()[0] > 400) hist.pollFirst();
        }
        float anchor = -1, atContact = 0, atContactScreen = 0;
        for (int i = 0; i < 8; i++) {                       // 검지를 오므리며 0.50 → 0.545 로 내려감
            t += 33;
            pp = 0.50f + 0.045f * Math.min(1f, (i + 1) / 6f);
            di = i < 2 ? 0.55f : (i < 4 ? 0.30f : 0.08f);
            float sy = f.f(pp, t) + f.lead();
            // 엄지-검지가 가까워지면 커서를 잠가요 (HandSwipe 와 같은 규칙: nearPinch)
            boolean near = di < PinchGate.APPROACH;
            float mapped = HandMap.y(sy);
            if (!near) { cy = mapped; }
            if (anchor < 0 && di <= PinchGate.ON) {
                float[] past = ago(hist, t, 170);
                anchor = past != null && Math.abs(past[1] - cy) < 0.10f ? past[1] : cy;
                atContact = cy;
            }
            hist.addLast(new float[]{t, cx, cy});
            while (!hist.isEmpty() && t - hist.peekFirst()[0] > 400) hist.pollFirst();
            if (i == 7) atContactScreen = mapped;
        }
        ok("접촉 순간 커서가 '오므리기 직전' 자리에 잠김",
           anchor > 0 && Math.abs(anchor - beforeScreen) < 0.03f && Math.abs(anchor - atContactScreen) > 0.02f,
           String.format(Locale.ROOT, "조준 %.3f · 잠근 자리 %.3f · 지금 손끝 %.3f (튐 %.1f%%p)",
               beforeScreen, anchor, atContactScreen, (atContactScreen - anchor) * 100));
        ok("잠그기 직전 프레임에서 커서가 밀리지 않음",
           Math.abs(atContact - beforeScreen) < 0.02f, String.format(Locale.ROOT, "%.3f vs %.3f", atContact, beforeScreen));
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

    /** 두 랜드마크(21점 평탄 배열)를 정확히 d 만큼 떼어 놓아요 (x축 방향) */
    private static void setGap(float[] p, int a, int b, float d) {
        p[b * 3] = p[a * 3] + d;
        p[b * 3 + 1] = p[a * 3 + 1];
        p[b * 3 + 2] = p[a * 3 + 2];
    }
}
