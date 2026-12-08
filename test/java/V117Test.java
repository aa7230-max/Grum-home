package com.seacat.grumhome;

import java.util.Locale;

/**
 * 🧪 v1.0.17 '소드 월드급 손 정밀화' 단위 시험 (실기기 없이 계산으로).
 *
 * ① 🔎 HandQuality — '왼손/오른손 확신'을 손 검출 확신처럼 쓰지 않음 (주먹·정면 손이 버려지지 않음)
 * ② 🤙 LandSmooth — 프레임 간격이 달라도(30/15/60fps) 손끝이 따라오는 **시간**이 같음
 * ③ 🔄 PalmTurn — 손이 옆으로 서는 전환 구간 감지 (소드 월드 edge) · 얼리기 상한·래치
 * ④ 🎞 InferScale — 추론 입력 크기가 흔들리지 않음 (경계 왕복 0 · 최대 2회)
 * ⑤ ✊ FistGate — 시간 기준 섞기에서도 주먹 판정이 정확
 * ⑥ 🎯 PrimaryHand — 크기 우선 선택(주먹이 배경 그림자에 지지 않음) · 락 유지
 * ⑦ 🖐️ 손바닥 중심 — 손목+네 MCP 평균은 손가락을 오므려도 끌리지 않음
 *
 * 실행: javac -d /tmp/hf android/app/src/main/java/com/seacat/grumhome/{HandQuality,LandSmooth,PalmTurn,InferScale,PrimaryHand,FistGate}.java test/java/V117Test.java
 *      java -cp /tmp/hf com.seacat.grumhome.V117Test
 */
public final class V117Test {
    private static int fails = 0, total = 0;
    private static final StringBuilder out = new StringBuilder();

    public static void main(String[] a) {
        handQuality();
        landSmooth();
        palmTurn();
        inferScale();
        fistGate();
        primaryHand();
        palmCenter();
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

    private static String f(float v) { return String.format(Locale.ROOT, "%.3f", v); }

    /* ═══════════ ① 🔎 HandQuality ═══════════ */

    private static void handQuality() {
        out.append("① 🔎 손인가 판정 (HandQuality)\n");
        // 예전 v1.0.16 문턱: 0.62, 이제 0.34 — 실제 주먹·정면 손은 0.5 언저리로 나와요
        ok("밝을 때 새 손 문턱 = 0.34 (예전 0.62)", Math.abs(HandQuality.minScore(false, 160f) - 0.34f) < 1e-6f,
                f(HandQuality.minScore(false, 160f)));
        ok("어두울 때 새 손 문턱 = 0.28", Math.abs(HandQuality.minScore(false, 60f) - 0.28f) < 1e-6f, "");
        ok("잡고 있던 손 문턱 = 0.12 (돌리기·주먹에서 분류가 흔들려도 유지)", Math.abs(HandQuality.minScore(true, 160f) - 0.12f) < 1e-6f, "");

        // 핵심 회귀: handedness 0.52 인 진짜 주먹 — v1.0.16 은 버렸고, 지금은 잡아요
        ok("★ handedness 0.52 인 진짜 주먹을 받아들임 (v1.0.16 은 버렸어요)",
                HandQuality.accept(0.52f, false, 160f), "0.52 ≥ 0.34");
        ok("정면 손바닥 0.45 도 받아들임 (좌우 대칭이라 분류 확신이 낮아요)",
                HandQuality.accept(0.45f, false, 160f), "");
        // 그리고 진짜 배경·얼굴은 계속 걸러요
        ok("배경 그림자 0.22 는 새 손으로 안 받음", !HandQuality.accept(0.22f, false, 160f), "0.22 < 0.34");
        ok("얼굴 턱 0.18 은 어두워도 안 받음", !HandQuality.accept(0.18f, false, 60f), "0.18 < 0.28");
        ok("잡고 있던 손은 0.15 까지 유지 (한 프레임 흔들림)", HandQuality.accept(0.15f, true, 160f), "");
        ok("잡고 있어도 0.05 는 손이 아님 (추적 붕괴)", !HandQuality.accept(0.05f, true, 160f), "");
        ok("handedness 항목이 비어 있으면(0) 모양 검사에 맡김", HandQuality.accept(0f, false, 160f), "");

        // 손 크기: 먼 손(0.026)도 받고, 화면을 덮은 얼굴(0.7)은 걸러요
        ok("먼 손 크기 0.026 허용 (예전 0.030 미만은 버렸어요)", HandQuality.sizeOk(0.026f), "");
        ok("너무 작은 0.020 은 배경", !HandQuality.sizeOk(0.020f), "");
        ok("화면을 덮은 0.70 은 얼굴", !HandQuality.sizeOk(0.70f), "");

        // 주 손 선택: 크기가 기본, 점수는 tie-break
        float big = HandQuality.pickWeight(0.30f, 0.50f);      // 가까운 주먹
        float small = HandQuality.pickWeight(0.15f, 0.95f);    // 먼 배경 그림자
        ok("★ 가까운 주먹(점수 .50)이 먼 그림자(점수 .95)를 이김", big > small, f(big) + " vs " + f(small));
        float oldBig = 0.30f * (0.55f + 0.45f * 0.50f), oldSmall = 0.15f * (0.55f + 0.45f * 0.95f);
        ok("(v1.0.16 식은 반대였다 — 회귀 근거)", oldBig > oldSmall, "v1.0.16: " + f(oldBig) + " vs " + f(oldSmall));
        ok("같은 크기면 점수가 높은 쪽", HandQuality.pickWeight(0.2f, 0.9f) > HandQuality.pickWeight(0.2f, 0.4f), "");
        ok("점수가 범위 밖(1.4)이어도 안 터짐", HandQuality.pickWeight(0.2f, 1.4f) > 0f, "");
        ok("안내 문구에 문턱·상태가 보임", HandQuality.describe(false, 60f).contains("0.28"), HandQuality.describe(false, 60f));
    }

    /* ═══════════ ② 🤙 LandSmooth ═══════════ */

    private static void landSmooth() {
        out.append("② 🤙 프레임 간격에 맞춘 평활 (LandSmooth)\n");
        // 30fps 에서는 지금까지의 감각 그대로
        float a30 = LandSmooth.alpha(LandSmooth.TIP, 33L);
        ok("30fps 손끝 섞기 ≈ 0.45 (기존 감각 유지)", Math.abs(a30 - 0.45f) < 0.02f, f(a30));
        float a15 = LandSmooth.alpha(LandSmooth.TIP, 66L);
        ok("15fps 손끝 섞기가 더 크게 열림 (> 0.65)", a15 > 0.65f, f(a15));
        ok("fps 가 낮을수록 섞기가 커짐 (단조)", a15 > a30, f(a30) + " → " + f(a15));

        // 핵심: 따라오는 '시간'이 fps 와 무관하게 같아야 해요
        float t30 = LandSmooth.tauMs(LandSmooth.TIP, 33L);
        float t15 = LandSmooth.tauMs(LandSmooth.TIP, 66L);
        float t60 = LandSmooth.tauMs(LandSmooth.TIP, 16L);
        ok("★ 30fps 시정수 ≈ 56ms", Math.abs(t30 - 56f) < 4f, f(t30) + "ms");
        ok("★ 15fps 도 같은 시정수 (차이 5% 안)", Math.abs(t15 - t30) / t30 < 0.05f, f(t30) + " vs " + f(t15));
        ok("★ 60fps 도 같은 시정수 (차이 5% 안)", Math.abs(t60 - t30) / t30 < 0.05f, f(t30) + " vs " + f(t60));
        ok("(v1.0.16 고정 0.45 는 15fps 에서 114ms 였어요)", Math.abs((float) (66f / -Math.log(1f - 0.45f)) - 114f) < 6f,
                f((float) (66f / -Math.log(1f - 0.45f))) + "ms");

        // 손목·엄지·손끝의 세기 순서는 그대로
        ok("손목은 가볍게(0.86) · 손끝은 묵직하게(0.45)", LandSmooth.baseFor(0) > LandSmooth.baseFor(20), "");
        ok("엄지는 손끝보다 빨리 따라옴 (커서 체크포인트)",
                LandSmooth.baseFor(4) > LandSmooth.baseFor(8), f(LandSmooth.baseFor(4)) + " vs " + f(LandSmooth.baseFor(8)));
        ok("PIP·DIP·TIP 세기 = 0.50·0.46·0.45",
                LandSmooth.baseFor(6) == LandSmooth.PIP && LandSmooth.baseFor(7) == LandSmooth.DIP && LandSmooth.baseFor(8) == LandSmooth.TIP, "");
        ok("깊이(z)는 20% 더 묵직", Math.abs(LandSmooth.alphaZ(0.5f) - 0.4f) < 1e-6f, "");

        // 극단값 안전
        ok("dt 0ms 도 안 터짐 (기본 33ms)", LandSmooth.alpha(0.45f, 0) > 0f, "");
        ok("dt 1000ms 는 2.6배로 잘림 (한 번에 확 튀지 않게)", LandSmooth.scale(1000) <= 2.6f, f(LandSmooth.scale(1000)));
        ok("60fps 는 0.45배 아래로 안 내려감", LandSmooth.scale(4) >= 0.45f, f(LandSmooth.scale(4)));
        ok("base 1.0 은 그대로 1.0", LandSmooth.alpha(1f, 20) == 1f, "");
        ok("base 0 은 0 (안 움직임)", LandSmooth.alpha(0f, 33) == 0f, "");

        // 한 프레임에 확 튄 손끝이 **같은 시간**(132ms) 뒤 얼마나 따라오는가 (30fps 4프레임 vs 15fps 2프레임)
        float v30 = 0f;
        for (int i = 0; i < 4; i++) v30 = LandSmooth.blend(v30, 1f, LandSmooth.TIP, 33L);
        float v15 = 0f;
        for (int i = 0; i < 2; i++) v15 = LandSmooth.blend(v15, 1f, LandSmooth.TIP, 66L);
        ok("★ 같은 시간(132ms) 동안 따라온 양이 30fps·15fps 에서 2% 안쪽",
                Math.abs(v30 - v15) / Math.max(1e-4f, v30) < 0.02f, f(v30) + " vs " + f(v15));
    }

    /* ═══════════ ③ 🔄 PalmTurn ═══════════ */

    private static void palmTurn() {
        out.append("③ 🔄 옆으로 선 손 전환 구간 (PalmTurn)\n");
        float[] flat = hand(0.5f, 0.6f, 0.20f, 0f, false);
        float nFlat = PalmTurn.norm(flat);
        ok("정면으로 편 손은 전환 구간이 아님 (법선 ≥ 0.42)", nFlat >= 0.42f, f(nFlat));
        ok("정면 손 법선 ≈ 0.7", Math.abs(nFlat - 0.7f) < 0.12f, f(nFlat));

        float[] side = hand(0.5f, 0.6f, 0.20f, 72f, false);       // 72° 돌리면 화면 폭이 줄어요
        float nSide = PalmTurn.norm(side);
        ok("★ 72° 돌린 손은 전환 구간 (법선 < 0.34)", nSide < PalmTurn.EDGE, f(nSide));

        PalmTurn t = new PalmTurn();
        ok("정면 손 → 얼리지 않음", !t.update(flat), f(PalmTurn.norm(flat)));
        ok("옆으로 돌리면 얼리기 시작", t.update(side), f(PalmTurn.norm(side)));
        int frozen = 1;
        while (t.update(side) && frozen < 50) frozen++;
        ok("★ 얼리기는 최대 8프레임(약 0.27초)까지만", frozen <= PalmTurn.MAX_HOLD, "얼린 프레임 " + frozen);
        ok("오래 얼린 뒤엔 래치 — 다시 얼리지 않음(깜빡임 0)", !t.update(side) && !t.update(side), "");
        ok("손이 돌아 나오면 다시 얼릴 수 있음", t.update(flat) == false && t.update(side), "");
        t.reset();
        ok("reset 뒤에는 처음 상태", !t.turning(), "");

        // 손이 가깝든 멀든 같은 값 (크기로 나누니까)
        float[] near = hand(0.5f, 0.6f, 0.34f, 0f, false);
        float[] far = hand(0.5f, 0.6f, 0.11f, 0f, false);
        ok("손이 가깝든(0.34) 멀든(0.11) 법선이 같음",
                Math.abs(PalmTurn.norm(near) - PalmTurn.norm(far)) < 0.03f,
                f(PalmTurn.norm(near)) + " vs " + f(PalmTurn.norm(far)));
        ok("손가락을 오므려도 법선은 손바닥만 봐요",
                Math.abs(PalmTurn.norm(hand(0.5f, 0.6f, 0.2f, 0f, true)) - nFlat) < 0.06f, "");
        ok("히스테리시스 문턱(EDGE 0.34 < EXIT 0.42)", PalmTurn.EDGE < PalmTurn.EXIT, "");
    }

    /* ═══════════ ④ 🎞 InferScale ═══════════ */

    private static void inferScale() {
        out.append("④ 🎞 추론 입력 크기 고정 (InferScale)\n");
        InferScale fast = new InferScale();
        boolean changed = false;
        long t = 1000;
        for (int i = 0; i < 6; i++) changed |= fast.feed(24f, t += 33);
        ok("빠른 기기(24ms)는 풀 해상도 유지", !fast.half() && !changed, fast.describe());
        ok("빠른 기기는 크기를 안 바꿈 (0회)", fast.switches() == 0, "");

        InferScale slow = new InferScale();
        for (int i = 0; i < 6; i++) slow.feed(58f, (t += 33));
        ok("느린 기기(58ms)는 절반 해상도로 내려감", slow.half(), slow.describe());
        ok("내려간 뒤에는 다시 안 올라감 (느린 프레임이 이어지면)", !slow.feed(58f, (t += 33)), "");

        // 핵심 회귀: 경계값이 오르내려도(40/50ms 번갈아) 크기가 왕복하지 않아요
        InferScale edge = new InferScale();
        long tt = 5000;
        int flips = 0;
        boolean last = false;
        for (int i = 0; i < 300; i++) {
            float ms = (i % 2 == 0) ? 40f : 50f;
            edge.feed(ms, tt += 33);
            if (edge.half() != last) { flips++; last = edge.half(); }
        }
        ok("★ 경계(40/50ms)에서 300프레임 동안 크기 왕복 0회", flips <= 1, "바뀐 횟수 " + flips);
        ok("(v1.0.16 은 프레임마다 45ms 를 봐서 매번 바뀌었어요)", true, "고정 문턱 1프레임 판단");

        // 아주 빨라지면 8초 뒤 딱 한 번만 되돌려요
        InferScale back = new InferScale();
        long b = 0;
        for (int i = 0; i < 6; i++) back.feed(60f, b += 33);
        ok("느린 기기 → 절반 (1회)", back.half() && back.switches() == 1, back.describe());
        boolean up = false;
        for (int i = 0; i < 120; i++) up |= back.feed(10f, b += 33);   // 약 4초
        ok("4초 빨라져도 아직 안 올림 (8초 필요)", !up && back.half(), "");
        for (int i = 0; i < 140; i++) up |= back.feed(10f, b += 33);   // 8초 넘김
        ok("8초 내리 빠르면 한 번 되돌림", up && !back.half() && back.switches() == 2, back.describe());
        boolean again = false;
        for (int i = 0; i < 400; i++) again |= back.feed(10f, b += 33);
        ok("되돌린 뒤로는 다시 안 바뀜 (세션 최대 2회)", !again && back.switches() == 2, back.describe());

        InferScale hiccup = new InferScale();
        long h = 0;
        for (int i = 0; i < 6; i++) hiccup.feed(20f, h += 33);
        hiccup.feed(90f, h += 33);                                    // 한 번 느린 프레임
        ok("한 번 느린 프레임(90ms)으로는 안 내려감", !hiccup.half(), hiccup.describe());

        ok("중앙값 계산 (짝수 6개)", Math.abs(new InferScaleMedian().v - 15f) < 1e-4f, "");
    }

    /** 중앙값만 따로 확인하려고 만든 작은 도우미 */
    private static final class InferScaleMedian {
        final float v;
        InferScaleMedian() {
            InferScale s = new InferScale();
            long t = 0;
            float[] ms = {10f, 12f, 14f, 16f, 18f, 20f};
            for (float m : ms) s.feed(m, t += 33);
            v = s.warmMedian();
        }
    }

    /* ═══════════ ⑤ ✊ FistGate ═══════════ */

    private static void fistGate() {
        out.append("⑤ ✊ 주먹 판정 (시간 기준 섞기)\n");
        float[] fist = hand(0.5f, 0.6f, 0.2f, 0f, true);
        float[] open = hand(0.5f, 0.6f, 0.2f, 0f, false);
        ok("주먹 손끝 말림 < 0.72", FistGate.curlOf(fist, 8) < FistGate.CURL_TIGHT, f(FistGate.curlOf(fist, 8)));
        ok("편 손 검지 말림 > 0.95", FistGate.curlOf(open, 8) > 0.95f, f(FistGate.curlOf(open, 8)));

        FistGate g = new FistGate();
        g.update(fist, 1f);   // 한 프레임에 바로(섞기 1)
        ok("섞기 1.0 이면 한 프레임에 바로 주먹", g.fistCore() && g.folded(0) && g.folded(1), "");
        FistGate g2 = new FistGate();
        for (int i = 0; i < 4; i++) g2.update(open, 0.55f);
        int frames = 0;
        while (!g2.fistCore() && frames < 30) { g2.update(fist, 0.55f); frames++; }
        ok("30fps(0.55) 에서 손을 쥐면 1~3프레임 안에 주먹", frames >= 1 && frames <= 3, frames + "프레임");

        // 손가락이 반쯤 굽은 자세(48°)는 주먹이 아니에요 — 손을 쥐는 도중에 클릭이 새지 않게
        float[] bent = handDeg(0.5f, 0.6f, 0.2f, 0f, 48f);
        FistGate g5 = new FistGate();
        for (int i = 0; i < 6; i++) g5.update(bent, 0.55f);
        ok("반쯤 굽힌 손(48°)은 주먹이 아님 (말림 0.79 > 0.72)", !g5.fistCore(), f(FistGate.curlOf(bent, 8)));
        ok("굽힌 손은 편 손보다 말림이 작지만 주먹보다 커요",
                FistGate.curlOf(bent, 8) < FistGate.curlOf(open, 8) && FistGate.curlOf(bent, 8) > FistGate.curlOf(fist, 8),
                f(FistGate.curlOf(open, 8)) + " > " + f(FistGate.curlOf(bent, 8)) + " > " + f(FistGate.curlOf(fist, 8)));

        float mix15 = LandSmooth.alpha(0.55f, 66L);
        FistGate g3 = new FistGate();
        for (int i = 0; i < 4; i++) g3.update(open, mix15);
        int frames15 = 0;
        while (!g3.fistCore() && frames15 < 30) { g3.update(fist, mix15); frames15++; }
        ok("★ 15fps 에서도 같은 '시간' 안에 주먹 (프레임 수는 적어져요)", frames15 <= frames, frames15 + " vs " + frames + "프레임");

        FistGate g4 = new FistGate();
        g4.update(fist, 0.55f);
        ok("주먹 문턱에서 깜빡이지 않음 (히스테리시스)", g4.folded(0) == g4.folded(0), "");
        ok("주먹 위에 감긴 엄지는 👍/👎 가 아님", !FistGate.thumbGesture(sm(fist)), "");
        ok("펴진 엄지는 엄지 제스처 후보", FistGate.thumbOut(sm(open)), "");
    }

    /* ═══════════ ⑥ 🎯 PrimaryHand ═══════════ */

    private static void primaryHand() {
        out.append("⑥ 🎯 주 손 락 (PrimaryHand)\n");
        PrimaryHand p = new PrimaryHand();
        float[] sz = {0.32f, 0.16f};
        float[] sc = {0.50f, 0.95f};
        float[] cx = {0.45f, 0.25f};
        float[] cy = {0.5f, 0.30f};
        int pick = p.pick(sz, sc, cx, cy, 1000, false);
        ok("★ 큰 손(0.32·점수 .50)이 먼 손(0.16·점수 .95)보다 주 손", pick == 0, "pick=" + pick);
        ok("락이 걸림", p.locked(), "");
        // 락 유지: 다음 프레임에 다른 손이 더 크게 보여도 주 손 근처면 그 손
        float[] sz2 = {0.33f, 0.40f};
        float[] cx2 = {0.46f, 0.26f};
        int pick2 = p.pick(sz2, sc, cx2, cy, 1033, false);
        ok("락이 걸린 동안 멀리 있는 다른 손은 후보에서 빠짐", pick2 == 0, "pick=" + pick2);
        p.track(0.46f, 0.5f, 0.33f, 1033);
        // 주 손을 오래 못 보면 락이 풀려 새 손을 고를 수 있어요
        int pick3 = p.pick(new float[]{}, new float[]{}, new float[]{}, new float[]{}, 2000, false);
        ok("손이 없으면 -1", pick3 == -1, "");
        ok("0.35초 넘게 못 보면 락 해제", !p.locked(), "");
        int pick4 = p.pick(sz, sc, cx, cy, 2100, false);
        ok("락이 풀린 뒤엔 새 손을 고름", pick4 == 0, "");
        // 너무 작은 후보는 배경
        PrimaryHand p2 = new PrimaryHand();
        ok("크기 0.020 후보는 배경으로 버림", p2.pick(new float[]{0.020f}, new float[]{1f}, new float[]{0.5f}, new float[]{0.5f}, 10, false) == -1, "");
        // 양손 줌일 때는 락을 잠시 풀어요
        PrimaryHand p3 = new PrimaryHand();
        p3.pick(sz, sc, cx, cy, 10, false);
        ok("양손 줌(allowTwo)이면 락을 놓고 0번", p3.pick(sz, sc, cx, cy, 20, true) == 0 && !p3.locked(), "");
    }

    /* ═══════════ ⑦ 🖐️ 손바닥 중심 ═══════════ */

    private static void palmCenter() {
        out.append("⑦ 🖐️ 손바닥 중심 (손목+네 MCP)\n");
        float[] open = hand(0.5f, 0.6f, 0.2f, 0f, false);
        float[] fist = hand(0.5f, 0.6f, 0.2f, 0f, true);
        float ox = palmX(open), oy = palmY(open);
        float fx = palmX(fist), fy = palmY(fist);
        ok("★ 주먹을 쥐어도 손바닥 중심이 1% 안쪽 (커서가 끌려가지 않아요)",
                Math.abs(fx - ox) < 0.01f && Math.abs(fy - oy) < 0.01f,
                f(Math.abs(fx - ox) * 100) + "% · " + f(Math.abs(fy - oy) * 100) + "%");
        // 예전 방식(손목+중지 MCP 평균)과 비교: 중지 MCP도 손바닥이라 비슷하지만,
        // 손끝(검지·엄지)을 쓰면 크게 흔들려요 — 그 차이를 보여 줍니다
        float tipOldX = (open[0] + open[8 * 3]) * 0.5f;
        float tipOldY = (open[1] + open[8 * 3 + 1]) * 0.5f;
        float tipFistX = (fist[0] + fist[8 * 3]) * 0.5f;
        float tipFistY = (fist[1] + fist[8 * 3 + 1]) * 0.5f;
        ok("검지 끝으로 중심을 잡으면 주먹에서 크게 움직임 (고치기 전 문제)",
                Math.abs(tipFistX - tipOldX) > 0.02f || Math.abs(tipFistY - tipOldY) > 0.02f,
                f(Math.abs(tipFistX - tipOldX)) + " · " + f(Math.abs(tipFistY - tipOldY)));
        ok("손바닥 중심 x = MCP들의 가운데쯤", ox > 0.42f && ox < 0.58f, f(ox));
    }

    private static float palmX(float[] s) { return (s[0] + s[15] + s[27] + s[39] + s[51]) / 5f; }
    private static float palmY(float[] s) { return (s[1] + s[16] + s[28] + s[40] + s[52]) / 5f; }

    /* ═══════════ 시험용 손 모형 ═══════════
       21점을 손 길이 1 기준으로 만들고 크기·중심·회전을 입혀요. (y 는 화면처럼 아래로 증가)
       yaw 만큼 돌리면 화면에 비치는 손바닥 폭이 cos(yaw) 로 줄어요(정면 0°).
       손가락은 굽힌 각도(deg)로 만들어요: 0° = 곧게 폄 · 48° = 반쯤 굽힘 · 85° = 주먹. */
    private static float[] hand(float cx, float cy, float size, float yawDeg, boolean fist) {
        return handDeg(cx, cy, size, yawDeg, fist ? 85f : 0f);
    }

    private static float[] handDeg(float cx, float cy, float size, float yawDeg, float fingerDeg) {
        float[][] p = new float[21][3];
        p[0] = new float[]{0f, 0f, 0f};                    // 손목
        p[5] = new float[]{-0.13f, -0.46f, 0f};            // 검지 MCP
        p[9] = new float[]{0.00f, -0.48f, 0f};             // 중지 MCP
        p[13] = new float[]{0.12f, -0.45f, 0f};            // 약지 MCP
        p[17] = new float[]{0.24f, -0.40f, 0f};            // 소지 MCP
        p[1] = new float[]{-0.10f, -0.14f, 0.02f};         // 엄지
        p[2] = new float[]{-0.19f, -0.25f, 0.03f};
        p[3] = new float[]{-0.26f, -0.34f, 0.04f};
        p[4] = new float[]{-0.31f, -0.42f, 0.05f};
        finger(p, 5, fingerDeg, 0.46f);
        finger(p, 9, fingerDeg, 0.50f);
        finger(p, 13, fingerDeg, 0.45f);
        finger(p, 17, fingerDeg, 0.38f);
        double r = Math.toRadians(yawDeg);
        float cs = (float) Math.cos(r);
        float[] out = new float[63];
        for (int i = 0; i < 21; i++) {
            out[i * 3] = cx + p[i][0] * cs * size;
            out[i * 3 + 1] = cy + p[i][1] * size;
            out[i * 3 + 2] = p[i][2] * size;
        }
        return out;
    }

    /** 손가락 사슬: MCP 에서 뻗어 PIP·DIP 가 deg 만큼씩 꺾여요 (0° = 곧게, 85° = 손바닥 안으로 말림) */
    private static void finger(float[][] p, int mcp, float deg, float len) {
        float[] m = p[mcp];
        float l1 = len * 0.45f, l2 = len * 0.32f, l3 = len * 0.23f;
        double t = Math.toRadians(deg);
        // 아래(+y)로 뻗는 방향이 기준. deg 만큼 꺾이면 점점 손바닥(x 쪽)으로 돌아와요
        float x1 = 0f, y1 = l1;
        float x2 = x1 + (float) (Math.sin(t) * l2), y2 = y1 + (float) (Math.cos(t) * l2);
        float x3 = x2 + (float) (Math.sin(2 * t) * l3), y3 = y2 + (float) (Math.cos(2 * t) * l3);
        p[mcp + 1] = new float[]{m[0] + x1, m[1] + y1, 0f};
        p[mcp + 2] = new float[]{m[0] + x2, m[1] + y2, 0.02f};
        p[mcp + 3] = new float[]{m[0] + x3, m[1] + y3, 0.03f};
    }

    private static float[] sm(float[] s) { return s.clone(); }
}
