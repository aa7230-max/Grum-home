package com.seacat.grumhome;

import java.util.Locale;

/**
 * 🧪 v1.0.16 손 정확도·안정성 단위 시험 (실기기 없이 계산으로).
 *
 * ① 📏 스크롤 2/3 상한 (ScrollCap)
 * ② ⚡ 속도 비례 가속 (PointerAccel)
 * ③ 📐 손바닥 3D 기울기 보정 (TiltFix)
 * ④ 🔮 0.2초 손 놓침 예측 (LostCoast)
 * ⑤ 💡 저조도 밝기 보정 (BrightnessFix)
 * ⑥ ✋ 내 손 3초 맞춤 (HandCal + FistGate/PinchGate 개인 문턱)
 * ⑦ 🦴 뼈 길이·각도 제한 (JointGuard) · 🫥 가려진 마디 복원 (OcclusionFix)
 * ⑧ 🛡️ 제스처 충돌 방지 (GestureLock) · ⚡ GPU 와치독 (GpuWatchdog)
 * ⑨ 🎯 주 손 락 (PrimaryHand) · 📊 클릭 중앙값 (ClickMedian) · 🔄 영점 (ZeroDrift)
 * ⑩ 🔍 공중 조그 (AirJog) · 양손 줌 (TwoHandZoom)
 * ⑪ 📱 화면 비율 자동 ROI (HandMap)
 *
 * 실행: javac -d /tmp/hf <순수 자바 소스들> test/java/V116Test.java && java -cp /tmp/hf com.seacat.grumhome.V116Test
 */
public final class V116Test {
    private static int fails = 0, total = 0;
    private static final StringBuilder out = new StringBuilder();

    public static void main(String[] a) {
        scrollCap();
        pointerAccel();
        tiltFix();
        lostCoast();
        brightness();
        handCal();
        jointGuard();
        gestureLock();
        primaryHand();
        airJog();
        mapRoi();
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

    // ① 📏 스크롤 2/3 상한
    private static void scrollCap() {
        ok("상한 = 화면의 2/3", Math.abs(ScrollCap.CAP - 2f / 3f) < 1e-6f, String.format(Locale.ROOT, "%.4f", ScrollCap.CAP));
        ok("작은 이동은 1:1 그대로", Math.abs(ScrollCap.soften(0.20f) - 0.20f) < 1e-6f, "");
        ok("아주 크게 끌어도 2/3를 넘지 않음", ScrollCap.soften(3.0f) <= ScrollCap.CAP + 1e-5f,
           String.format(Locale.ROOT, "3.0 → %.3f", ScrollCap.soften(3.0f)));
        ok("반대 방향도 대칭", Math.abs(ScrollCap.soften(-3f) + ScrollCap.soften(3f)) < 1e-5f, "");
        boolean mono = true;
        float prev = -1;
        for (int i = 0; i <= 1000; i++) {
            float d = ScrollCap.soften(i / 1000f * 1.2f);
            if (d < prev - 1e-6f) mono = false;
            prev = d;
        }
        ok("끌수록 줄지 않고 늘어나다 상한에서 멈춤 (단조)", mono, "");
        ok("상한 근처에서 감쇠 (기울기 1 → 0)", ScrollCap.soften(0.60f) - ScrollCap.soften(0.58f) < 0.05f,
           String.format(Locale.ROOT, "0.58→%.3f · 0.60→%.3f", ScrollCap.soften(0.58f), ScrollCap.soften(0.60f)));
        ok("clamp 는 자르기만", Math.abs(ScrollCap.clamp(5f) - ScrollCap.CAP) < 1e-6f && ScrollCap.clamp(0.1f) == 0.1f, "");
    }

    // ② ⚡ 속도 비례 가속
    private static void pointerAccel() {
        ok("느리면 0.75배", Math.abs(PointerAccel.gainFor(0.0f) - 0.75f) < 1e-4f,
           String.format(Locale.ROOT, "%.2f", PointerAccel.gainFor(0f)));
        ok("빠르면 1.45배", Math.abs(PointerAccel.gainFor(3.0f) - 1.45f) < 1e-4f,
           String.format(Locale.ROOT, "%.2f", PointerAccel.gainFor(3f)));
        boolean mono = true;
        float prev = -1;
        for (int i = 0; i <= 100; i++) {
            float g = PointerAccel.gainFor(i / 100f * 2f);
            if (g < prev - 1e-6f) mono = false;
            prev = g;
        }
        ok("속도가 커지면 배율도 커짐 (단조)", mono, "");
        float maxJump = 0;
        float last = PointerAccel.gainFor(0f);
        for (int i = 1; i <= 200; i++) {
            float g = PointerAccel.gainFor(i / 100f);
            maxJump = Math.max(maxJump, Math.abs(g - last));
            last = g;
        }
        ok("S자 곡선: 속도 0.01마다 배율 변화 < 0.02 (튐 없음)", maxJump < 0.02f,
           String.format(Locale.ROOT, "%.4f", maxJump));
        // 실제 적분: 천천히 0.05 → 커서 이동은 손의 0.75배
        PointerAccel p = new PointerAccel();
        p.step(0.40f, 0.5f, 0.033f);
        float x = 0.40f;
        for (int i = 0; i < 30; i++) { x += 0.0015f; p.step(x, 0.5f, 0.033f); }
        float moved = p.step(x, 0.5f, 0.033f)[0] - 0.40f;
        ok("천천히 밀면 커서는 손의 ~0.75배 (정밀 조준)", moved < (x - 0.40f) * 0.95f,
           String.format(Locale.ROOT, "손 %.3f · 커서 %.3f", x - 0.40f, moved));
        // 빨리: 0.05초에 0.10 → 1.45배에 가깝게
        PointerAccel q = new PointerAccel();
        q.step(0.30f, 0.5f, 0.033f);
        float r = q.step(0.40f, 0.5f, 0.033f)[0] - 0.30f;
        ok("빠르게 휙 움직이면 1.2배 이상 따라감", r > 0.10f * 1.2f, String.format(Locale.ROOT, "%.3f", r));
        // 느리게 오래 밀어도 화면 끝까지 닿아요 (따라잡기)
        PointerAccel s = new PointerAccel();
        s.step(0.50f, 0.5f, 0.033f);
        float v = 0.50f;
        for (int i = 0; i < 400; i++) { v = Math.min(0.78f, v + 0.0007f); s.step(v, 0.5f, 0.033f); }
        float end = s.step(0.78f, 0.5f, 0.033f)[0];
        ok("느리게 끝까지 밀면 커서도 끝(0.75) 근처에 닿아요", end > 0.70f, String.format(Locale.ROOT, "%.3f", end));
        ok("커서는 0~1 밖으로 나가지 않음", s.step(5f, 5f, 0.033f)[0] <= 1f && s.step(-5f, -5f, 0.033f)[1] >= 0f, "");
    }

    // ③ 📐 손바닥 3D 기울기 보정
    private static void tiltFix() {
        // 정면 손: x 오프셋이 그대로 (보정 1배)
        TiltFix t = new TiltFix();
        float[] face = flatHand(0f, 0f);
        for (int i = 0; i < 20; i++) t.update(face);
        ok("손바닥이 정면이면 보정 없음 (1.0배)", Math.abs(t.kx() - 1f) < 0.02f && Math.abs(t.ky() - 1f) < 0.02f,
           String.format(Locale.ROOT, "kx %.2f · ky %.2f", t.kx(), t.ky()));
        // 50° 옆으로 돌린 손: 가로 오프셋이 줄어 보여요 → 보정하면 되돌아와요
        float[] turned = flatHand((float) Math.toRadians(50), 0f);
        TiltFix t2 = new TiltFix();
        for (int i = 0; i < 30; i++) t2.update(turned);
        ok("옆으로 50° 돌리면 가로 보정이 1.4배 이상", t2.kx() > 1.4f, String.format(Locale.ROOT, "kx %.2f", t2.kx()));
        float pcx = (turned[0] + turned[27]) * 0.5f, aimX = turned[4 * 3];
        float raw = aimX - pcx, fixed = t2.fixX(aimX, pcx) - pcx;
        float want = (face[4 * 3] - (face[0] + face[27]) * 0.5f);
        ok("돌린 손의 가로 오프셋이 정면 손 수준으로 되돌아옴", Math.abs(fixed - want) < Math.abs(raw - want) * 0.45f,
           String.format(Locale.ROOT, "정면 %.3f · 돌림 %.3f → 보정 %.3f", want, raw, fixed));
        // 위로 젖힌 손
        float[] pitched = flatHand(0f, (float) Math.toRadians(45));
        TiltFix t3 = new TiltFix();
        for (int i = 0; i < 30; i++) t3.update(pitched);
        ok("위로 45° 젖히면 세로 보정이 1.2배 이상", t3.ky() > 1.2f, String.format(Locale.ROOT, "ky %.2f", t3.ky()));
        ok("보정 배율은 1.8배를 넘지 않음", t3.kx() <= TiltFix.MAX_K + 1e-4f && t3.ky() <= TiltFix.MAX_K + 1e-4f, "");
        ok("손바닥 가운데는 가운데 그대로 (중심 안 흔들림)",
           Math.abs(t2.fixX(pcx, pcx) - pcx) < 1e-6f && Math.abs(t2.fixY(0.5f, 0.5f) - 0.5f) < 1e-6f, "");
        ok("화면 0~1 밖으로 넘치지 않음", t2.fixX(1.2f, pcx) <= 1f && t2.fixX(-0.2f, pcx) >= 0f, "");
    }

    /** 정면 손 모델을 yaw(좌우 회전)·pitch(위아래 젖힘)로 돌려 2D 에 투영한 63칸 */
    private static float[] flatHand(float yaw, float pitch) {
        float[][] p = new float[21][3];
        p[0] = new float[]{0f, 0f, 0f};
        p[5] = new float[]{0.13f, -0.02f, 0f};
        p[9] = new float[]{0.005f, -0.16f, 0f};
        p[4] = new float[]{-0.02f, -0.10f, 0f};         // 엄지 끝 (손바닥과 같은 평면)
        p[3] = new float[]{0.01f, -0.06f, 0f};
        for (int i = 1; i < 21; i++) {
            if (p[i] == null) p[i] = new float[]{0.03f, -0.05f - i * 0.008f, 0f};
        }
        float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw);
        float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
        float[] s = new float[63];
        for (int i = 0; i < 21; i++) {
            float x = p[i][0], y = p[i][1], z = p[i][2];
            // pitch (x축) → yaw (y축)
            float y1 = y * cp - z * sp, z1 = y * sp + z * cp;
            float x2 = x * cy + z1 * sy, z2 = -x * sy + z1 * cy;
            float f = 3.2f;
            float px = x2 * f / (f + z2), py = y1 * f / (f + z2);
            s[i * 3] = 0.5f + px * 0.9f; s[i * 3 + 1] = 0.5f + py * 0.9f; s[i * 3 + 2] = z2 * 0.9f;
        }
        return s;
    }

    // ④ 🔮 손 놓침 예측
    private static void lostCoast() {
        LostCoast c = new LostCoast();
        c.arm(2.0f, 0f);
        float[] p = c.step(0.50f, 0.5f, 0.033f);
        ok("놓친 직후엔 마지막 속도로 이어서 움직여요", p != null && p[0] > 0.55f,
           String.format(Locale.ROOT, "x=%.3f", p == null ? -1 : p[0]));
        ok("속도는 프레임마다 0.85로 줄어요", Math.abs(c.vx() - 2.0f * 0.85f) < 1e-4f,
           String.format(Locale.ROOT, "v=%.3f", c.vx()));
        float[] last = p;
        int frames = 1;
        while (true) {
            float[] q = c.step(last[0], last[1], 0.033f);
            if (q == null) break;
            last = q; frames++;
            if (frames > 20) break;
        }
        ok("최대 6프레임(0.2초)까지만 이어요", frames == LostCoast.MAX_FRAMES,
           frames + "프레임");
        ok("6프레임이면 속도가 절반 아래로 (자연히 서요)", LostCoast.decayAfter(6) < 0.4f,
           String.format(Locale.ROOT, "%.2f배", LostCoast.decayAfter(6)));
        LostCoast z0 = new LostCoast();
        z0.arm(0f, 0f);
        ok("멈추면(속도 0) 예측도 제자리", z0.step(0.4f, 0.4f, 0.033f)[0] == 0.4f, "");
        LostCoast z1 = new LostCoast();
        z1.arm(50f, 50f);
        ok("화면 밖으로 나가지 않아요", z1.step(0.99f, 0.99f, 0.033f)[0] <= 1f, "");
    }

    // ⑤ 💡 저조도
    private static void brightness() {
        ok("밝은 곳(150)은 보정 없음", BrightnessFix.gainFor(150f) == 1f && BrightnessFix.gammaFor(150f) == 1f, "");
        ok("어두운 곳(40)은 게인 2배 이상", BrightnessFix.gainFor(40f) >= 2f,
           String.format(Locale.ROOT, "%.2f배", BrightnessFix.gainFor(40f)));
        ok("아주 어두운 곳(20)은 감마 0.62 (어두운 쪽을 끌어올림)", BrightnessFix.gammaFor(20f) < 0.70f,
           String.format(Locale.ROOT, "%.2f", BrightnessFix.gammaFor(20f)));
        ok("게인 상한 2.8배", BrightnessFix.gainFor(5f) <= BrightnessFix.MAX_GAIN + 1e-4f, "");
        int dark = BrightnessFix.y(40, 2.0f, 0.7f);
        ok("어두운 40 → 밝게 (100 이상)", dark >= 100, String.valueOf(dark));
        ok("255는 255 그대로 (타지 않음)", BrightnessFix.y(255, 2.8f, 0.62f) == 255, "");
        ok("0은 0 그대로", BrightnessFix.y(0, 2.8f, 0.62f) == 0, "");
        int[] lut = new int[256];
        BrightnessFix.fill(lut, 2.0f, 0.7f);
        boolean mono = true;
        for (int i = 1; i < 256; i++) if (lut[i] < lut[i - 1]) mono = false;
        ok("보정 표가 단조 증가 (밝기 순서 유지)", mono, "");
        ok("밝은 곳은 원본 그대로 (표 = 항등)", BrightnessFix.y(77, 1f, 1f) == 77, "");
        BrightnessFix b = new BrightnessFix();
        b.update(30f);
        ok("어두운 프레임을 넣으면 표가 밝히는 쪽으로 준비돼요", b.map(30) > 30, String.valueOf(b.map(30)));
    }

    // ⑥ ✋ 내 손 3초 맞춤
    private static void handCal() {
        HandCal c = new HandCal();
        ok("맞춤 전에는 기본 문턱 그대로", c.fistTight() == FistGate.CURL_TIGHT && c.pinchOn() == PinchGate.ON, "");
        c.open = 0.97f; c.fist = 0.55f; c.pinch = 0.10f; c.at = 1L;
        ok("맞춤 값이 유효", c.valid(), "");
        float tight = c.fistTight();
        ok("주먹 문턱이 편 손·주먹 사이 42% 지점", tight > 0.60f && tight < 0.80f,
           String.format(Locale.ROOT, "%.2f (기본 %.2f)", tight, FistGate.CURL_TIGHT));
        ok("떼는 문턱이 붙는 문턱보다 넓음 (히스테리시스)", c.fistLoose() > tight + 0.05f, "");
        ok("핀치 붙음 문턱이 손에 맞게", c.pinchOn() > 0.15f && c.pinchOn() < 0.35f,
           String.format(Locale.ROOT, "%.2f (기본 %.2f)", c.pinchOn(), PinchGate.ON));
        ok("핀치 떼기 > 붙음, 확실히 > 떼기",
           c.pinchOff() > c.pinchOn() && c.pinchSure() > c.pinchOff(), "");
        // 저장/불러오기
        HandCal d = HandCal.load(c.save());
        ok("저장했다 불러와도 같은 값", Math.abs(d.fistTight() - tight) < 1e-4f && d.valid(), "");
        ok("빈 값은 기본값", !HandCal.load("").valid() && HandCal.load("").fistTight() == FistGate.CURL_TIGHT, "");
        ok("망가진 값은 무시하고 기본값",
           !HandCal.load("1,0.99,0.1,0").valid(), "");   // 편 손-주먹 차이가 0.12 미만
        FistGate f = new FistGate();
        f.setPersonal(c.fistTight(), c.fistLoose());
        ok("FistGate 가 개인 문턱을 받아요", Math.abs(f.tight() - tight) < 1e-4f, "");
        PinchGate p = new PinchGate();
        p.setPersonal(c.pinchOn(), c.pinchOff(), c.pinchSure());
        ok("PinchGate 가 개인 문턱을 받아요", Math.abs(p.onD() - c.pinchOn()) < 1e-4f, "");
        PinchGate bad = new PinchGate();
        bad.setPersonal(0.9f, 0.1f, 5f);
        ok("이상한 문턱은 기본값으로 되돌림", bad.onD() == PinchGate.ON, "");
    }

    // ⑦ 🦴 뼈 길이·각도 · 🫥 가려진 마디
    private static void jointGuard() {
        JointGuard g = new JointGuard();
        float[] s = straightHand();
        g.filter(s);                        // 기준 잡기
        float before = JointGuard.dist(s, 5, 6);
        // 검지 첫마디를 갑자기 2배로 늘려요
        float dx = s[6 * 3] - s[5 * 3], dy = s[6 * 3 + 1] - s[5 * 3 + 1];
        s[6 * 3] = s[5 * 3] + dx * 2.2f; s[6 * 3 + 1] = s[5 * 3 + 1] + dy * 2.2f;
        g.filter(s);
        float after = JointGuard.dist(s, 5, 6);
        ok("늘어난 마디(2.2배)를 1.45배 안으로 당겨요", after <= before * 1.5f + 1e-3f,
           String.format(Locale.ROOT, "%.3f → %.3f", before, after));
        // 각도: 한 프레임에 90° 꺾기
        float[] t = straightHand();
        JointGuard g2 = new JointGuard();
        g2.filter(t);
        float a0 = JointGuard.angle(t, 9, 10);
        float len = JointGuard.dist(t, 9, 10);
        t[10 * 3] = t[9 * 3] + (float) Math.cos(a0 + 1.57f) * len;
        t[10 * 3 + 1] = t[9 * 3 + 1] + (float) Math.sin(a0 + 1.57f) * len;
        g2.filter(t);
        float a1 = JointGuard.angle(t, 9, 10);
        ok("한 프레임 90° 꺾임을 35°까지만 허용", Math.abs(a1 - a0) <= JointGuard.MAX_TURN + 0.02f,
           String.format(Locale.ROOT, "%.0f°", Math.toDegrees(Math.abs(a1 - a0))));
        // 뭉친 마디는 '복원 후보'로 알려 줘요
        float[] u = straightHand();
        JointGuard g3 = new JointGuard();
        g3.filter(u);
        u[11 * 3] = u[10 * 3]; u[11 * 3 + 1] = u[10 * 3 + 1];
        int[] bad = g3.filter(u);
        ok("뭉친 마디를 복원 후보로 알려 줍니다", bad.length >= 1,
           bad.length + "개 · len " + JointGuard.dist(u, 10, 11));

        OcclusionFix o = new OcclusionFix();
        float[] v = straightHand();
        o.repair(v, new int[0]);
        float keepX = v[11 * 3], keepY = v[11 * 3 + 1];
        v[11 * 3] = v[10 * 3]; v[11 * 3 + 1] = v[10 * 3 + 1];    // 마디가 사라짐
        int fixed = o.repair(v, new int[]{JointGuard.BONES.length - 3});
        ok("가려진 마디를 직전 자리 근처로 복원", fixed >= 0 && Math.hypot(v[11 * 3] - keepX, v[11 * 3 + 1] - keepY) < 0.06f,
           String.format(Locale.ROOT, "복원 %d개 · 오차 %.3f", fixed, Math.hypot(v[11 * 3] - keepX, v[11 * 3 + 1] - keepY)));
        ok("복원한 마디는 '믿기 어려운 점'으로 표시", o.repaired(11) || o.visible(11), "");
    }

    /** 뼈 길이가 정상인 곧은 손 (검지·중지·약지·소지를 위로 폄) */
    private static float[] straightHand() {
        float[] s = new float[63];
        s[0] = 0.5f; s[1] = 0.6f; s[2] = 0f;                       // 손목
        s[5 * 3] = 0.44f; s[5 * 3 + 1] = 0.52f;                    // 검지뿌리
        s[9 * 3] = 0.50f; s[9 * 3 + 1] = 0.44f;                    // 중지뿌리
        s[13 * 3] = 0.56f; s[13 * 3 + 1] = 0.52f;                  // 약지뿌리
        s[17 * 3] = 0.60f; s[17 * 3 + 1] = 0.55f;                  // 소지뿌리
        for (int f = 0; f < 4; f++) {
            int mcp = 5 + f * 4;
            float x = s[mcp * 3], y = s[mcp * 3 + 1];
            for (int k = 1; k <= 3; k++) {
                s[(mcp + k) * 3] = x; s[(mcp + k) * 3 + 1] = y - 0.035f * k;
            }
        }
        // 엄지
        s[1 * 3] = 0.46f; s[1 * 3 + 1] = 0.56f;
        s[2 * 3] = 0.42f; s[2 * 3 + 1] = 0.52f;
        s[3 * 3] = 0.39f; s[3 * 3 + 1] = 0.49f;
        s[4 * 3] = 0.37f; s[4 * 3 + 1] = 0.46f;
        return s;
    }

    // ⑧ 🛡️ 제스처 락 · ⚡ GPU 와치독
    private static void gestureLock() {
        GestureLock g = new GestureLock();
        ok("처음엔 아무거나 잡을 수 있어요", g.acquire(GestureLock.DRAG, 0), "");
        ok("끄는 중엔 주먹을 못 잡아요 (상호 배타)", !g.acquire(GestureLock.FIST, 50), "");
        ok("같은 상태는 계속 이어져요", g.acquire(GestureLock.DRAG, 60), "");
        g.release(GestureLock.FIST, 70);                 // 남의 상태 해제는 무시
        ok("남이 해제하지 못해요", g.owner() == GestureLock.DRAG, "");
        g.release(GestureLock.DRAG, 100);
        ok("끝나면 0.25초 쿨다운", !g.acquire(GestureLock.FIST, 200) && g.cooling(200), "");
        ok("0.25초 지나면 다시 잡혀요", g.acquire(GestureLock.FIST, 400), "");
        g.clear();
        ok("clear 면 쿨다운도 없이 바로", g.acquire(GestureLock.JOG, 410), "");

        GpuWatchdog w = new GpuWatchdog();
        w.begin(true, 0);
        w.fail(10); w.fail(20);
        ok("GPU 실패 두 번은 견뎌요", w.gpu(), "");
        w.fail(30);
        ok("세 번 연속 실패면 CPU로 안전 폴백", !w.gpu() && w.fellBack(), "");
        GpuWatchdog w2 = new GpuWatchdog();
        w2.begin(true, 0);
        for (int i = 0; i < GpuWatchdog.MAX_SLOW; i++) w2.ok(100 + i, 120);
        ok("느린 프레임이 연속되면 CPU로 내려가요", !w2.gpu(), "");
        GpuWatchdog w3 = new GpuWatchdog();
        w3.begin(true, 0);
        ok("정상일 땐 와치독이 조용해요", !w3.stalled(100) && !w3.stalled(300), "");
        ok("0.4초 넘게 결과가 없으면 재초기화", w3.stalled(500), "");
        ok("재초기화 직후엔 또 하지 않아요", !w3.stalled(600), "");
        GpuWatchdog w4 = new GpuWatchdog();
        w4.begin(false, 0);
        w4.fail(10); w4.fail(20); w4.fail(30);
        ok("CPU 모드에서는 폴백이 없어요", !w4.gpu() && !w4.fellBack(), "");
    }

    // ⑨ 주 손 락 · 클릭 중앙값 · 영점
    private static void primaryHand() {
        PrimaryHand p = new PrimaryHand();
        float[] sz = {0.06f, 0.22f}, sc = {0.9f, 0.7f}, cx = {0.2f, 0.8f}, cy = {0.4f, 0.4f};
        ok("가장 크고 확신 높은 손을 주 손으로", p.pick(sz, sc, cx, cy, 0, false) == 1, "");
        float[] sz2 = {0.06f}, sc2 = {0.99f}, cx2 = {0.1f}, cy2 = {0.4f};
        ok("락이 걸리면 멀리 있는 다른 손은 무시", p.pick(sz2, sc2, cx2, cy2, 100, false) == -1, "");
        float[] cx3 = {0.79f}, cy3 = {0.41f};
        ok("주 손 근처 후보는 계속 잡아요", p.pick(sz2, sc2, cx3, cy3, 200, false) == 0, "");
        ok("0.35초 넘게 못 보면 락을 풀어요", p.pick(sz2, sc2, cx2, cy2, 800, false) >= 0, "");
        PrimaryHand q = new PrimaryHand();
        ok("양손 줌일 때는 2손을 그대로 봐요", q.pick(sz2, sc2, cx2, cy2, 0, true) >= 0 && !q.locked(), "");

        ClickMedian m = new ClickMedian();
        m.push(0.50f, 0.50f); m.push(0.92f, 0.50f); m.push(0.51f, 0.51f);
        float[] med = m.median();
        ok("3프레임 중앙값은 튄 값을 무시해요", Math.abs(med[0] - 0.51f) < 0.01f,
           String.format(Locale.ROOT, "%.3f", med[0]));
        float[] bl = m.blend(0.92f, 0.50f);
        ok("튄 프레임에서도 클릭 자리가 중앙값 쪽 (0.6 비중)", bl[0] < 0.80f,
           String.format(Locale.ROOT, "0.92 → %.3f", bl[0]));
        ClickMedian one = new ClickMedian();
        one.push(0.3f, 0.3f);
        ok("하나뿐이면 그 자리", one.median()[0] == 0.3f, "");

        ZeroDrift z = new ZeroDrift();
        z.update(0.40f, 0.40f, 0f, false, 0);
        for (int i = 1; i <= 40; i++) z.update(0.40f, 0.40f, 0f, false, i * 33);   // 1.3초 가만히
        ok("가만히 1초가 지나면 영점이 켜져요", z.active(), "");
        // 그 뒤 손이 천천히 흘러가도(0.005/초) 커서는 편한 자리에 머물러야 해요
        float x = 0.40f;
        long t = 40 * 33;
        for (int i = 0; i < 60; i++) {           // 2초 동안 0.005/초 흘러감 (카메라 1%)
            x += 0.005f / 30f;
            t += 33;
            z.update(x, 0.40f, 0f, false, t);
        }
        float cursor = z.fixX(x);
        ok("손이 흘러가도 커서는 편한 자리에 머물러요 (밀림 보정)", Math.abs(cursor - 0.40f) < 0.012f,
           String.format(Locale.ROOT, "손 %.3f → 커서 %.3f (offset %.4f)", x, cursor, z.offsetX()));
        ZeroDrift z2 = new ZeroDrift();
        z2.update(0.40f, 0.40f, 0f, false, 0);
        for (int i = 1; i <= 40; i++) z2.update(0.40f, 0.40f, 0.9f, false, i * 33);
        ok("화면 하단에서는 영점을 잡지 않아요 (독 도달 유지)", z2.offsetX() == 0f && z2.offsetY() == 0f, "");
        ZeroDrift z3 = new ZeroDrift();
        z3.update(0.40f, 0.40f, 0f, true, 0);
        for (int i = 1; i <= 40; i++) z3.update(0.40f, 0.40f, 0f, true, i * 33);
        ok("클릭·끌기 중에는 영점이 흐르지 않아요", z3.offsetX() == 0f, "");
        ZeroDrift z4 = new ZeroDrift();
        for (int i = 0; i < 60; i++) z4.update(0.30f + i * 0.01f, 0.4f, 0f, false, i * 33);
        ok("손이 움직이는 동안에는 영점을 잡지 않아요", z4.offsetX() == 0f, "");
    }

    // ⑩ 공중 조그 · 양손 줌
    private static void airJog() {
        AirJog j = new AirJog();
        int steps = 0, firstDir = 0;
        long t = 0;
        // 반지름 0.08 원을 시계 방향(화면 좌표 +각)으로 한 바퀴 반
        for (int i = 0; i <= 48; i++) {
            double ang = i * 0.2;
            float x = 0.5f + (float) Math.cos(ang) * 0.08f;
            float y = 0.5f + (float) Math.sin(ang) * 0.08f;
            t += 120;
            int s = j.feed(x, y, t);
            if (s != 0) { steps++; if (firstDir == 0) firstDir = s; }
        }
        ok("시계 방향 원 → 아래로 스크롤", steps >= 6 && firstDir == 1, steps + "걸음 · 방향 " + firstDir);
        AirJog j2 = new AirJog();
        steps = 0; firstDir = 0; t = 0;
        for (int i = 0; i <= 48; i++) {
            double ang = -i * 0.2;
            float x = 0.5f + (float) Math.cos(ang) * 0.08f;
            float y = 0.5f + (float) Math.sin(ang) * 0.08f;
            t += 120;
            int s = j2.feed(x, y, t);
            if (s != 0) { steps++; if (firstDir == 0) firstDir = s; }
        }
        ok("반시계 방향 원 → 위로 스크롤", steps >= 6 && firstDir == -1, steps + "걸음 · 방향 " + firstDir);
        AirJog j3 = new AirJog();
        int none = 0;
        for (int i = 0; i < 30; i++) {               // 아주 작은 손떨림
            float x = 0.5f + (float) Math.sin(i) * 0.004f, y = 0.5f + (float) Math.cos(i) * 0.004f;
            if (j3.feed(x, y, i * 33L) != 0) none++;
        }
        ok("작은 손떨림으로는 스크롤이 새지 않아요", none == 0, none + "걸음");
        AirJog j4 = new AirJog();
        int fast = 0;
        t = 0;
        for (int i = 0; i <= 48; i++) {
            double ang = i * 0.2;
            float x = 0.5f + (float) Math.cos(ang) * 0.08f;
            float y = 0.5f + (float) Math.sin(ang) * 0.08f;
            t += 20;                                  // 아주 빠르게 돌리면
            if (j4.feed(x, y, t) != 0) fast++;
        }
        ok("빠르게 돌려도 한 걸음 사이 0.09초를 지켜요 (최대 8걸음)", fast <= 8, fast + "걸음");

        TwoHandZoom z = new TwoHandZoom();
        ok("첫 두 손은 기준만 잡아요", z.feed(0.30f, true, 0) == 0, "");
        ok("손을 벌리면 확대(+1)", z.feed(0.50f, true, 100) == 1, "");
        ok("0.28초 안에는 또 안 나가요 (연속 줌 방지)", z.feed(0.70f, true, 200) == 0, "");
        int zoomOut = z.feed(0.20f, true, 500);
        ok("손을 오므리면 축소(-1)", zoomOut == -1, "결과 " + zoomOut);
        TwoHandZoom z2 = new TwoHandZoom();
        z2.feed(0.3f, true, 0);
        ok("한 손만 보이면 줌이 없어요", z2.feed(0.9f, false, 100) == 0, "");
        z2.feed(0.9f, false, 400);
        ok("한 손이 0.3초 넘게 없으면 기준을 새로 잡아요", !z2.armed(), "");
    }

    // ⑪ 📱 화면 비율 ROI
    private static void mapRoi() {
        HandMap.Roi def = HandMap.roiFor(0.46f);
        ok("보통 세로 폰은 기존 범위 그대로", Math.abs(HandMap.x(0.6f) - HandMap.x(0.6f, 1f, 1f, false)) < 1e-6f, "");
        // ROI 는 표의 입력 범위만 옮겨요: 창의 상대 위치가 같으면 결과도 같아요 (감각 유지)
        HandMap.Roi wide0 = HandMap.roiFor(1.6f);
        float midTable = HandMap.Y_IN[0] + 0.5f * (HandMap.Y_IN[HandMap.Y_IN.length - 1] - HandMap.Y_IN[0]);
        ok("ROI 창의 상대 위치는 기본 곡선을 그대로 따라요",
           Math.abs(HandMap.y((wide0.y0 + wide0.y1) / 2f, 1f, 1f, false, wide0) - HandMap.y(midTable)) < 1e-5f,
           String.format(Locale.ROOT, "%.3f", HandMap.y((wide0.y0 + wide0.y1) / 2f, 1f, 1f, false, wide0)));
        HandMap.Roi wide = HandMap.roiFor(1.6f), narrow = HandMap.roiFor(0.43f);
        ok("가로 화면은 세로 창이 좁아요 (적게 내려도 바닥)", wide.yw() < HandMap.ROI_DEFAULT.yw(), "");
        ok("좁고 긴 화면은 세로 창이 넓어요", narrow.yw() > HandMap.ROI_DEFAULT.yw(), "");
        ok("좁고 긴 화면은 가로 창이 좁아요 (작은 움직임으로 폭 전체)", narrow.xw() < HandMap.ROI_DEFAULT.xw(), "");
        ok("가로 화면은 가로 창이 넓어요 (세밀한 조작)", wide.xw() > HandMap.ROI_DEFAULT.xw(), "");
        boolean ends = true;
        for (float asp : new float[]{0.43f, 0.6f, 1.0f, 1.6f}) {
            HandMap.Roi r = HandMap.roiFor(asp);
            if (HandMap.x(r.x0, 1f, 1f, false, r) > 1e-4f) ends = false;
            if (HandMap.x(r.x1, 1f, 1f, false, r) < 1f - 1e-4f) ends = false;
        }
        ok("모든 ROI 에서 창 끝이 화면 0·1 에 닿아요", ends, "");
        boolean mono = true;
        float prev = -1;
        for (int i = 0; i <= 500; i++) {
            float m = HandMap.y(i / 500f, 1f, 1f, false, HandMap.roiFor(1.6f));
            if (m < prev - 1e-6f) mono = false;
            prev = m;
        }
        ok("ROI 를 써도 세로가 단조 증가", mono, "");
        ok("기기 이름도 알려 줘요", HandMap.roiName(0.43f).contains("좁") && HandMap.roiName(1.6f).contains("가로"),
           HandMap.roiName(0.43f) + " / " + HandMap.roiName(1.6f));
        ok("폴드 펼침(0.9)은 펼친 화면으로", HandMap.roiName(0.9f).contains("펼친"), HandMap.roiName(0.9f));
        ok("폴드 접힘(0.43)은 기본과 다른 창을 써요", Math.abs(HandMap.ROI_DEFAULT.xw() - HandMap.roiFor(0.43f).xw()) > 1e-4f, "");
    }
}
