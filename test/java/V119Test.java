package com.seacat.grumhome;

import java.util.Locale;
import java.util.Random;

/**
 * 🧪 v1.0.19 '정지 잠금 · 음성 제스처 분리' 단위 시험.
 *
 * ① 🧊 StillLock — 손을 가만히 들면 커서 이동 **정확히 0** (σ=0.6% · 1.2% 떨림, 한 프레임 튐 포함)
 * ② ⚡ 실제로 옮기면 **지연 없이** 따라와요 (잠금 해제 → 가속기 증분 전달 → 커서 필터 깨우기)
 * ③ 🎙 VoiceGate — ✌️·🤙·🖕·🤟 모양을 말림 비율로 '확실히' 구분 (핀치·편 손은 절대 ✌️가 아니에요)
 * ④ 🚫 입력칸이 없거나 클릭 의도가 있으면 음성 제스처가 **발동하지 않아요** (클릭을 가로채지 않음)
 *
 * 실행:
 *   javac -d /tmp/v119 android/app/src/main/java/com/seacat/grumhome/{HandMap,StillLock,PointerAccel,CursorFilter,FistGate,VoiceGate}.java test/java/V119Test.java
 *   java -cp /tmp/v119 com.seacat.grumhome.V119Test
 */
public final class V119Test {
    private static int fails = 0, total = 0;
    private static final StringBuilder out = new StringBuilder();

    public static void main(String[] a) {
        stillLockBasic();
        stillLockNoise(0.006f);
        stillLockNoise(0.012f);
        stillLockSpike();
        followMove();
        slowCreep();
        voicePoses();
        voiceGating();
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

    /* ═══════════ 커서 파이프라인 흉내 (HandSwipe 와 같은 순서) ═══════════ */

    /** 정지 잠금 → 가속 → 커서 필터 → 화면 매핑. 결과 = 화면 y(0~1) */
    private static final class Pipe {
        final StillLock still = new StillLock();
        final PointerAccel acc = new PointerAccel();
        final CursorFilter fx = new CursorFilter(1.05f, 10f);
        final CursorFilter fy = new CursorFilter(1.05f, 10f);
        final CursorFilter[] cf = {fx, fy};
        final float deep;

        Pipe(float deep) { this.deep = deep; }

        /** @return {화면 x, 화면 y} */
        float[] step(float palmX, float palmY, long now, boolean busy) {
            float ax = 0.5f + (palmX - 0.5f) * HandMap.PALM_GAIN;
            float ay = 0.5f + (palmY - 0.5f) * HandMap.PALM_GAIN;
            float[] st = still.step(ax, ay, now, deep, busy);
            if (still.releasedRecently(now)) { fx.wake(now); fy.wake(now); }
            float[] ac = acc.step(st[0], st[1], 0.033f);
            fx.setDeep(deep); fy.setDeep(deep);
            float gx = HandMap.x(fx.f(ac[0], now), 1f, 1.03f, false, HandMap.ROI_DEFAULT);
            float gy = HandMap.y(fy.f(ac[1], now), 1f, 1.03f, false, HandMap.ROI_DEFAULT);
            return new float[]{gx, gy};
        }
    }

    private static final long DT = 33;

    /** 손을 가만히 (노이즈만) 들고 있을 때 화면 커서가 얼마나 움직이나 */
    private static float[] stillRun(float sigma, float deep, boolean lock, int frames, int settle) {
        Pipe p = new Pipe(deep);
        Random r = new Random(119);
        float minX = 9, maxX = -9, minY = 9, maxY = -9, path = 0, lastX = 0, lastY = 0, worst = 0;
        long t = 0;
        for (int i = 0; i < frames; i++) {
            t += DT;
            float px = 0.5f + (float) (r.nextGaussian() * sigma);
            float py = 0.68f + (float) (r.nextGaussian() * sigma);   // 독 근처(카메라 0.68 → 화면 0.94)
            float[] s = p.step(px, py, t, !lock);
            if (i >= settle) {
                minX = Math.min(minX, s[0]); maxX = Math.max(maxX, s[0]);
                minY = Math.min(minY, s[1]); maxY = Math.max(maxY, s[1]);
                if (i > settle) {
                    float d = (float) Math.hypot(s[0] - lastX, s[1] - lastY);
                    path += d; worst = Math.max(worst, d);
                }
            }
            lastX = s[0]; lastY = s[1];
        }
        return new float[]{maxX - minX, maxY - minY, path, worst};
    }

    /* ═══════════ ① 🧊 정지 잠금 ═══════════ */

    private static void stillLockBasic() {
        out.append("① 🧊 StillLock 기본\n");
        StillLock s = new StillLock();
        long t = 0;
        float[] o = null;
        for (int i = 0; i < 16; i++) { t += DT; o = s.step(0.5f, 0.68f, t, 0, false); }
        ok("가만히 0.5초면 잠겨요", s.locked(), "locked=" + s.locked());
        ok("잠긴 자리는 직전 커서 자리 그대로 (잠글 때 튐 0)", Math.abs(o[0] - 0.5f) < 1e-6 && Math.abs(o[1] - 0.68f) < 1e-6,
                f(o[0]) + "," + f(o[1]));
        // 1.5% 모자란 움직임은 잠금을 풀지 않아요
        float[] m = s.step(0.5f + 0.012f, 0.68f, t += DT, 0, false);
        ok("1.2% 흔들림은 잠금 유지 (0 이동)", s.locked() && Math.abs(m[0] - 0.5f) < 1e-6, f(m[0]));
        // 실제 이동(3%)은 두 프레임 만에 풀려요
        s.step(0.5f + 0.030f, 0.68f, t += DT, 0, false);
        s.step(0.5f + 0.030f, 0.68f, t += DT, 0, false);
        float[] r = s.step(0.5f + 0.030f, 0.68f, t += DT, 0, false);
        ok("3% 옮기면 세 프레임(0.1초) 안에 잠금이 풀려요", !s.locked(), "locked=" + s.locked());
        ok("풀릴 때 옮긴 만큼 넘겨줘요 (증분 전달)", r[0] > 0.52f, f(r[0]));
        ok("잠금 해제 직후 표시가 있어요 (커서 필터 깨우기)", s.releasedRecently(t), "");
    }

    /* ═══════════ ② 떨림 → 화면 이동 0 ═══════════ */

    private static void stillLockNoise(float sigma) {
        out.append("② 🧊 손떨림 σ=" + pc(sigma) + " (독 근처 · 10초)\n");
        float[] withLock = stillRun(sigma, 1f, true, 300, 40);
        float[] noLock = stillRun(sigma, 1f, false, 300, 40);
        ok("잠금이면 화면 흔들림 0.1% 이내", withLock[1] <= 0.001f,
                "세로 " + pc(withLock[1]) + " · 가로 " + pc(withLock[0]));
        ok("잠금이면 커서가 지나간 길이 1% 이내 (흘러가지 않아요)", withLock[2] <= 0.01f, pc(withLock[2]));
        ok("잠금이 없으면 같은 떨림에 화면이 0.5% 넘게 흔들려요 (고치기 전 모습)", noLock[1] > 0.005f,
                "세로 " + pc(noLock[1]) + " · 길이 " + pc(noLock[2]));
        out.append("    · 잠금 없음: 세로 " + pc(noLock[1]) + " · 지나간 길이 " + pc(noLock[2])
                + " → 잠금: 세로 " + pc(withLock[1]) + " · 길이 " + pc(withLock[2]) + "\n");
    }

    private static void stillLockSpike() {
        out.append("③ 🧊 한 프레임 튐(4.5%)이 섞여도\n");
        StillLock s = new StillLock();
        Random r = new Random(77);
        long t = 0;
        int unlocked = 0;
        for (int i = 0; i < 200; i++) {
            t += DT;
            float spike = (i % 15 == 0) ? 0.045f : 0f;
            float x = 0.5f + (float) (r.nextGaussian() * 0.006) + spike;
            float y = 0.68f + (float) (r.nextGaussian() * 0.008);
            s.step(x, y, t, 1f, false);
            if (!s.locked() && i > 30) unlocked++;
        }
        ok("한 프레임 튐으로는 잠금이 안 풀려요", unlocked <= 1, "풀린 프레임 " + unlocked + "/170");
    }

    /* ═══════════ ④ 실제 이동은 지연 없이 ═══════════ */

    private static void followMove() {
        out.append("④ ⚡ 실제로 옮기면\n");
        float[] lock = moveRun(true);
        float[] noLock = moveRun(false);
        ok("잠금이 풀리면 손을 따라가요 (잠금 없는 것과 2% 안쪽)", Math.abs(lock[1] - noLock[1]) < 0.02f,
                "잠금 " + f(lock[1]) + " · 잠금없음 " + f(noLock[1]) + " (시작 " + f(lock[0]) + ")");
        ok("옮긴 거리의 80% 이상을 따라가요",
                Math.abs(lock[1] - lock[0]) >= Math.abs(noLock[1] - noLock[0]) * 0.80f,
                "잠금 " + pc(Math.abs(lock[1] - lock[0])) + " · 잠금없음 " + pc(Math.abs(noLock[1] - noLock[0])));
        ok("잠금이 풀린 뒤 첫 5프레임 안에 움직이기 시작해요", lock[2] <= 5, "지연 " + lock[2] + "프레임");
    }

    /** 가만히 1.3초 → 3% 위로 6프레임 → 가만히. @return {시작 화면 y, 끝 화면 y, 움직이기 시작한 프레임} */
    private static float[] moveRun(boolean lockOn) {
        Pipe p = new Pipe(1f);
        long t = 0;
        float startY = 0.68f;
        float[] s = null;
        for (int i = 0; i < 40; i++) { t += DT; s = p.step(0.5f, startY, t, !lockOn); }
        float y0 = s[1];
        int startFrame = 99;
        for (int i = 1; i <= 30; i++) {
            t += DT;
            float py = startY - Math.min(0.03f, 0.005f * i);
            s = p.step(0.5f, py, t, !lockOn);
            if (i >= 6 && Math.abs(s[1] - y0) > 0.002f && startFrame == 99) startFrame = i - 5;
        }
        return new float[]{y0, s[1], startFrame};
    }

    private static void slowCreep() {
        out.append("⑤ 🐢 아주 천천히 옮겨도 뒤처지지 않아요\n");
        float[] lock = creepRun(true), noLock = creepRun(false);
        ok("천천히 옮겨도 커서가 손을 놓치지 않아요 (잠금 없는 것과 2% 안쪽)",
                Math.abs(lock[1] - noLock[1]) < 0.02f, "잠금 " + f(lock[1]) + " · 잠금없음 " + f(noLock[1]));
    }

    /** 4초에 걸쳐 9.6% 천천히 올라가요. @return {시작 화면 y, 끝 화면 y} */
    private static float[] creepRun(boolean lockOn) {
        Pipe p = new Pipe(1f);
        long t = 0;
        float py = 0.68f;
        float[] s = null;
        for (int i = 0; i < 40; i++) { t += DT; s = p.step(0.5f, py, t, !lockOn); }
        float y0 = s[1];
        for (int i = 0; i < 120; i++) { t += DT; py -= 0.0008f; s = p.step(0.5f, py, t, !lockOn); }
        s = p.step(0.5f, py, t += DT, !lockOn);
        return new float[]{y0, s[1]};
    }

    /* ═══════════ 손 모양 만들기 (말림 각도로 실제처럼) ═══════════ */

    /**
     * @param curlish 검지·중지·약지·소지의 굽힘 0~1 (0 = 쭉 폄 · 1 = 주먹)
     * @param thumb  엄지 굽힘 0 = 곧게 벌림 · 1 = 손바닥에 감김
     * @param pinch  검지 끝을 엄지 끝으로 당기는 정도 0~1
     */
    private static float[] hand(float cx, float cy, float scale, float roll,
                                float[] curlish, float thumb, float pinch) {
        float[] o = new float[63];
        // 손목
        setP(o, 0, 0f, 0f, 0f);
        // 손가락 뿌리(MCP) · 뼈 길이
        float[][] mcp = {{-0.30f, -0.56f}, {-0.10f, -0.60f}, {0.10f, -0.56f}, {0.28f, -0.46f}};
        float[][] len = {{0.28f, 0.14f, 0.12f}, {0.32f, 0.16f, 0.14f}, {0.30f, 0.14f, 0.12f}, {0.24f, 0.12f, 0.10f}};
        float[] spread = {-9f, -3f, 4f, 10f};
        for (int fi = 0; fi < 4; fi++) {
            int m = 5 + fi * 4;
            float c = curlish[fi];
            float px = mcp[fi][0], py = mcp[fi][1];
            setP(o, m, px, py, 0f);
            double ang = Math.toRadians(-90 + spread[fi]);   // 위쪽(-y) + 손가락 벌림
            double[] bend = {12 * c, 95 * c, 70 * c};
            double cum = 0;
            for (int k = 0; k < 3; k++) {
                cum += Math.toRadians(bend[k]);
                double a = ang + cum * (spread[fi] > 0 ? -1 : 1) * 0 + cum;   // 손바닥 쪽으로 말림
                px += (float) (Math.cos(a) * len[fi][k]);
                py += (float) (Math.sin(a) * len[fi][k]);
                setP(o, m + 1 + k, px, py, 0f);
            }
        }
        // 엄지: 손목 옆에서 비스듬히 벌어짐 (thumb = 1 이면 검지 뿌리 쪽으로 감김)
        float[][] thOpen = {{-0.26f, -0.16f}, {-0.48f, -0.30f}, {-0.62f, -0.41f}, {-0.78f, -0.52f}};
        float[][] thCurl = {{-0.26f, -0.16f}, {-0.44f, -0.22f}, {-0.50f, -0.32f}, {-0.38f, -0.36f}};
        for (int i = 0; i < 4; i++) {
            setP(o, 1 + i,
                    thOpen[i][0] * (1 - thumb) + thCurl[i][0] * thumb,
                    thOpen[i][1] * (1 - thumb) + thCurl[i][1] * thumb, 0f);
        }
        if (pinch > 0) {   // 검지 끝을 엄지 끝 쪽으로 당겨요 (핀치)
            o[8 * 3] = o[8 * 3] * (1 - pinch) + o[4 * 3] * pinch;
            o[8 * 3 + 1] = o[8 * 3 + 1] * (1 - pinch) + o[4 * 3 + 1] * pinch;
        }
        // roll · scale · 이동
        double c = Math.cos(roll), s = Math.sin(roll);
        for (int i = 0; i < 21; i++) {
            float lx = o[i * 3] * scale, ly = o[i * 3 + 1] * scale;
            o[i * 3] = cx + (float) (lx * c - ly * s);
            o[i * 3 + 1] = cy + (float) (lx * s + ly * c);
        }
        return o;
    }

    private static void setP(float[] o, int i, float x, float y, float z) {
        o[i * 3] = x; o[i * 3 + 1] = y; o[i * 3 + 2] = z;
    }

    /* ═══════════ ⑥ 손 모양 판정 ═══════════ */

    private static void voicePoses() {
        out.append("⑥ 🎙 손 모양 판정 (말림 비율)\n");
        float none = 0f, half = 0.45f, all = 1f;
        float[] open = hand(0.5f, 0.5f, 0.30f, 0f, new float[]{none, none, none, none}, 0f, 0f);
        float[] v = hand(0.5f, 0.5f, 0.30f, 0f, new float[]{none, none, all, all}, 0.5f, 0f);
        float[] pinch = hand(0.5f, 0.5f, 0.30f, 0f, new float[]{half, none, all, all}, 0.25f, 0.85f);
        float[] fist = hand(0.5f, 0.5f, 0.30f, 0f, new float[]{all, all, all, all}, 1f, 0f);
        float[] shaka = hand(0.5f, 0.5f, 0.30f, 0f, new float[]{all, all, all, none}, 0f, 0f);
        float[] pinky = hand(0.5f, 0.5f, 0.30f, 0f, new float[]{all, all, all, none}, 0.85f, 0f);
        float[] ily = hand(0.5f, 0.5f, 0.30f, 0f, new float[]{none, all, all, none}, 0f, 0f);

        out.append("    · 편 손 " + cur(v) + "\n");
        out.append("    · ✌️    " + cur(v) + "\n");
        out.append("    · 핀치  " + cur(pinch) + "\n");
        out.append("    · 주먹  " + cur(fist) + "\n");
        out.append("    · 🤙    " + cur(shaka) + "\n");
        out.append("    · 새끼  " + cur(pinky) + "\n");

        ok("✌️ 모양은 브이로 인정", VoiceGate.vPose(v), "");
        ok("핀치(검지가 굽음)는 ✌️가 아니에요 — 클릭을 가로채지 않아요", !VoiceGate.vPose(pinch), "");
        ok("편안히 편 손은 ✌️가 아니에요", !VoiceGate.vPose(open), "");
        ok("주먹은 ✌️가 아니에요", !VoiceGate.vPose(fist), "");
        ok("🤙 모양은 전화 모양으로 인정", VoiceGate.shakaPose(shaka), "");
        ok("편 손·주먹은 🤙이 아니에요", !VoiceGate.shakaPose(open) && !VoiceGate.shakaPose(fist), "");
        ok("🤟 모양은 손 끄기로 인정", VoiceGate.ilyPose(ily), "");
        ok("✌️·🤙는 🤟(손 끄기)가 아니에요", !VoiceGate.ilyPose(v) && !VoiceGate.ilyPose(shaka), "");
        ok("새끼만 편 모양은 다음 장으로 인정", VoiceGate.pinkyPose(pinky), "");
        ok("🤙(엄지 펴짐)은 다음 장이 아니에요", !VoiceGate.pinkyPose(shaka), "");
        ok("독 띠 문턱은 화면 0.90 아래 (독 클릭과 겹치지 않게)", VoiceGate.DOCK_BAND_Y >= 0.88f,
                f(VoiceGate.DOCK_BAND_Y));
    }

    private static String cur(float[] s) {
        return String.format(Locale.ROOT, "i=%.2f m=%.2f r=%.2f p=%.2f th=%.2f",
                VoiceGate.curl(s, 8), VoiceGate.curl(s, 12), VoiceGate.curl(s, 16),
                VoiceGate.curl(s, 20), FistGate.thumbCurl(s));
    }

    /* ═══════════ ⑦ 음성 제스처 발동 조건 ═══════════ */

    private static void voiceGating() {
        out.append("⑦ 🚫 음성 제스처는 클릭을 가로채지 않아요\n");
        float[] v = hand(0.5f, 0.5f, 0.30f, 0f, new float[]{0f, 0f, 1f, 1f}, 0.5f, 0f);
        float[] pinch = hand(0.5f, 0.5f, 0.30f, 0f, new float[]{0.45f, 0f, 1f, 1f}, 0.25f, 0.85f);

        VoiceGate g = new VoiceGate();
        long t = 0;
        int fire = 0;
        for (int i = 0; i < 20; i++) { t += DT; if (g.tick(v, true, t) != VoiceGate.NONE) fire++; }
        ok("입력칸이 있고 클릭 의도가 없으면 ✌️ 0.2초에 발동", fire == 1, "발동 " + fire);

        ok("발동하면 '음성 모드'(커서·클릭 쉼)가 켜져요", g.mode(t), "");
        // 발동 뒤에는 같은 자세를 들고 있어도 다시 나가지 않아요
        int again = 0;
        for (int i = 0; i < 40; i++) { t += DT; if (g.tick(v, true, t) != VoiceGate.NONE) again++; }
        ok("자세를 들고 있는 동안 다시 발동하지 않아요", again == 0, "재발동 " + again);

        // 입력칸이 없으면 (독 위 등) 아예 발동하지 않아요
        VoiceGate g2 = new VoiceGate();
        long t2 = 0;
        int f2 = 0;
        for (int i = 0; i < 60; i++) { t2 += DT; if (g2.tick(v, false, t2) != VoiceGate.NONE) f2++; }
        ok("입력칸이 없으면(allow=false) ✌️가 발동하지 않아요", f2 == 0, "발동 " + f2);
        ok("입력칸이 없을 때는 음성 모드도 아니에요 (클릭 그대로)", !g2.mode(t2), "");

        // 클릭 의도가 있는 동안(핀치)에는 절대 음성이 나가지 않아요
        VoiceGate g3 = new VoiceGate();
        long t3 = 0;
        int f3 = 0;
        for (int i = 0; i < 60; i++) { t3 += DT; if (g3.tick(pinch, true, t3) != VoiceGate.NONE) f3++; }
        ok("핀치 자세는 ✌️로 발동하지 않아요 (클릭 우선)", f3 == 0, "발동 " + f3);

        // 핀치 도중 눌림이 풀려 allow 가 켜져도, 보류는 새로 세요
        VoiceGate g4 = new VoiceGate();
        long t4 = 0;
        for (int i = 0; i < 5; i++) { t4 += DT; g4.tick(v, true, t4); }     // 0.165초 보류
        int early = 0;
        for (int i = 0; i < 5; i++) { t4 += DT; if (g4.tick(v, false, t4) != VoiceGate.NONE) early++; }
        ok("중간에 클릭 의도가 생기면 보류를 버려요", early == 0, "");
        int later = 0;
        for (int i = 0; i < 10; i++) { t4 += DT; if (g4.tick(v, true, t4) != VoiceGate.NONE) later++; }
        ok("그 뒤 다시 0.2초를 채워야 발동해요", later == 1, "발동 " + later);
    }
}
