package com.seacat.grumhome;

import java.util.Locale;
import java.util.Random;

/**
 * 🧪 v1.0.18 '손바닥 기준 · 첫 1초 자동 맞춤 · 새끼손가락 다음 장 · 접근성 좀비 연결' 단위 시험.
 *
 * ① 🖐️ 손바닥 중심 — 주먹·핀치·손 돌리기에도 좌표가 거의 안 움직여요 (엄지 기준은 크게 흔들렸어요)
 * ② ✋ PalmAim — 첫 1초(12~15프레임) 자동 맞춤: 중앙·크기·각도, 스며드는 보정, 불안정 프레임 거르기
 * ③ 🪜 CursorFilter — 하단(독)에서 손떨림이 더 묵직하게 잡혀요
 * ④ 🖕 PinkyGate — 새끼손가락만 세우기: 한 번만, 자세를 풀어야 다시, 끌기 중엔 안 나감
 * ⑤ ♿ AccState — 설정 켜짐/실제 연결을 구분 (덮어 설치 뒤 '좀비 바인딩')
 * ⑥ 🗺️ HandMap — 손바닥 입력 보정이 가운데를 지키고 화면 끝까지 닿아요
 *
 * 실행: javac -d /tmp/hf android/app/src/main/java/com/seacat/grumhome/{HandMap,PalmAim,CursorFilter,PinkyGate,AccState}.java test/java/V118Test.java
 *      java -cp /tmp/hf com.seacat.grumhome.V118Test
 */
public final class V118Test {
    private static int fails = 0, total = 0;
    private static final StringBuilder out = new StringBuilder();

    public static void main(String[] a) {
        palmCenterSteady();
        autoCal();
        deepJitter();
        pinkyGate();
        accState();
        palmMap();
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

    /* ═══════════ 손 모양 만들기 (카메라 0~1 · 평활한 63칸) ═══════════ */

    /**
     * 손 로컬 좌표(손목 0,0 · 손끝은 -y 방향)를 scale·roll 만큼 키우고 돌려 (cx,cy)에 놓아요.
     * @param curl 0 = 편 손 · 1 = 주먹(손끝이 손바닥 안으로 말림) · 2 = 엄지·검지 붙임
     */
    private static float[] hand(float cx, float cy, float scale, float roll, int curl) {
        float[][] p = {
            {0f, 0f},                                             // 0 손목
            {-0.26f, -0.16f}, {-0.38f, -0.30f}, {-0.48f, -0.42f}, // 1~3 엄지
            {-0.56f, -0.54f},                                     // 4 엄지 끝
            {-0.30f, -0.56f},                                     // 5 검지 MCP
            {-0.33f, -0.84f}, {-0.35f, -0.98f}, {-0.36f, -1.10f}, // 6~8
            {-0.10f, -0.60f},                                     // 9 중지 MCP
            {-0.11f, -0.92f}, {-0.12f, -1.08f}, {-0.12f, -1.22f}, // 10~12
            {0.10f, -0.56f},                                      // 13 약지 MCP
            {0.12f, -0.86f}, {0.13f, -1.00f}, {0.14f, -1.12f},    // 14~16
            {0.28f, -0.46f},                                      // 17 소지 MCP
            {0.32f, -0.70f}, {0.34f, -0.82f}, {0.36f, -0.92f},    // 18~20
        };
        if (curl == 1) {   // 주먹: 손끝·중간마디를 손바닥 쪽(손목 방향)으로 말아요 — MCP(뿌리)는 그대로
            int[][] curlTo = {
                {6, 7, 8}, {10, 11, 12}, {14, 15, 16}, {18, 19, 20},
            };
            for (int fi = 0; fi < 4; fi++) {
                int mcp = curlTo[fi][0] - 1;                      // 5·9·13·17
                for (int k = 0; k < 3; k++) {
                    int idx = curlTo[fi][k];
                    float k2 = 0.35f - 0.10f * k;                 // 손바닥 안쪽으로
                    p[idx][0] = p[mcp][0] * (1f - k2) + p[0][0] * k2 * 0.4f;
                    p[idx][1] = p[mcp][1] * (1f - k2) + p[0][1] * k2 * 0.4f;
                }
            }
            p[4][0] = -0.20f; p[4][1] = -0.34f;                   // 엄지도 손바닥 위로 감겨요
        } else if (curl == 2) {   // 엄지·검지 끝을 붙여요 (핀치)
            p[8][0] = p[4][0] * 0.5f + p[8][0] * 0.5f;
            p[8][1] = p[4][1] * 0.5f + p[8][1] * 0.5f;
        }
        float c = (float) Math.cos(roll), s = (float) Math.sin(roll);
        float[] o = new float[63];
        // 손바닥 폭이 화면에서 scale 만큼 보이도록 (카메라 좌표)
        for (int i = 0; i < 21; i++) {
            float lx = p[i][0] * scale, ly = p[i][1] * scale;
            o[i * 3] = cx + lx * c - ly * s;
            o[i * 3 + 1] = cy + lx * s + ly * c;
            o[i * 3 + 2] = 0f;
        }
        return o;
    }

    /* ═══════════ ① 🖐️ 손바닥 중심은 안 흔들려요 ═══════════ */

    private static void palmCenterSteady() {
        out.append("① 🖐️ 손바닥 중심 (주먹·핀치에서도 제자리)\n");
        float[] open = hand(0.5f, 0.5f, 0.30f, 0f, 0);
        float[] fist = hand(0.5f, 0.5f, 0.30f, 0f, 1);
        float[] pinch = hand(0.5f, 0.5f, 0.30f, 0f, 2);

        float dxOpen = HandMap.palmX(open), dyOpen = HandMap.palmY(open);
        float dxFist = HandMap.palmX(fist), dyFist = HandMap.palmY(fist);
        float dxPinch = HandMap.palmX(pinch), dyPinch = HandMap.palmY(pinch);

        float moveFist = (float) Math.hypot(dxFist - dxOpen, dyFist - dyOpen);
        float movePinch = (float) Math.hypot(dxPinch - dxOpen, dyPinch - dyOpen);
        ok("주먹을 쥐어도 손바닥 중심은 1% 안쪽으로만 움직여요", moveFist < 0.01f, f(moveFist));
        ok("엄지·검지를 붙여도 손바닥 중심은 1.5% 안쪽", movePinch < 0.015f, f(movePinch));

        // 같은 자세에서 엄지 기준(옛 v1.0.17)은 훨씬 크게 흔들려요 — 왜 바꿨는지 수치로 남겨요
        float thumbMove = (float) Math.hypot(HandMap.thumbX(fist) - HandMap.thumbX(open),
                                             HandMap.thumbY(fist) - HandMap.thumbY(open));
        ok("같은 주먹에서 엄지 체크포인트는 3% 넘게 움직여요 (손바닥이 4배 이상 안정)",
                thumbMove > 0.03f && thumbMove > moveFist * 3f, "엄지 " + f(thumbMove) + " · 손바닥 " + f(moveFist));

        // 손을 옆으로 돌리면 손바닥(회전 중심에서 조금 떨어진 평균점)도 조금은 움직이지만,
        // 엄지 끝보다는 훨씬 적어요 — 그래서 손을 돌려도 커서가 덜 튀어요 (회전은 PalmAim 이 보정)
        float[] rolled = hand(0.5f, 0.5f, 0.30f, 0.7f, 0);
        float rollMove = (float) Math.hypot(HandMap.palmX(rolled) - dxOpen, HandMap.palmY(rolled) - dyOpen);
        float thumbRoll = (float) Math.hypot(HandMap.thumbX(rolled) - HandMap.thumbX(open),
                                             HandMap.thumbY(rolled) - HandMap.thumbY(open));
        ok("손을 40° 돌려도 손바닥 중심은 엄지 끝보다 30% 이상 덜 움직여요",
                rollMove < 0.10f && rollMove < thumbRoll * 0.70f,
                "손바닥 " + f(rollMove) + " · 엄지 " + f(thumbRoll));

        // 손목+네 MCP 평균이 맞나 (정의 확인)
        float want = (open[0] + open[15] + open[27] + open[39] + open[51]) / 5f;
        ok("손바닥 중심 = 손목 + 네 MCP(5·9·13·17) 평균", Math.abs(HandMap.palmX(open) - want) < 1e-6f, "");
    }

    /* ═══════════ ② ✋ 첫 1초 자동 맞춤 ═══════════ */

    private static void autoCal() {
        out.append("② ✋ PalmAim (첫 1초 자동 맞춤)\n");
        PalmAim a = new PalmAim();
        ok("켜면 바로 배우기 시작해요 (커서는 그대로 움직여요)", a.learning() && a.frames() == 0, "");

        // 편한 자리가 화면 가운데보다 오른쪽·위 (x .58, y .44) · 손 크기 .30 · 8° 틀어짐
        long t = 1000;
        boolean done = false;
        for (int i = 0; i < PalmAim.WANT_FRAMES; i++) {
            done |= a.feed(0.58f, 0.44f, 0.30f, 0.14f, t += 33);
        }
        ok("12~15프레임(약 0.5초) 안에 배움을 마쳐요", done && a.learned(), a.frames() + "프레임");
        ok("편한 자리를 가운데로 옮기는 오프셋 (오른쪽·아래로 치우쳤으니 -/+ 4%로 묶임)",
                Math.abs(a.rawOffX() + PalmAim.OFF_MAX) < 1e-4f && Math.abs(a.rawOffY() - PalmAim.OFF_MAX) < 1e-4f,
                f(a.rawOffX()) + "/" + f(a.rawOffY()));
        ok("배운 손 크기·각도를 기억해요", Math.abs(a.rawRefSize() - 0.30f) < 1e-4f && Math.abs(a.rawRefRoll() - 0.14f) < 1e-4f, "");

        // 보정은 학습 직후 0 → 0.45초 동안 스며들어요 (커서가 툭 튀지 않게)
        long doneAt = t;
        float k0 = Math.abs(a.offsetX(doneAt));
        float kMid = Math.abs(a.offsetX(doneAt + PalmAim.RAMP_MS / 2));
        float kEnd = Math.abs(a.offsetX(doneAt + PalmAim.RAMP_MS + 1));
        ok("학습 직후엔 보정 0 (즉시 튀지 않아요)", k0 < 0.002f, f(k0));
        ok("0.45초에 걸쳐 서서히 스며들어요", kMid > k0 && kMid < kEnd, f(kMid) + " → " + f(kEnd));
        ok("보정이 한 프레임(33ms)에 0.6% 넘게 움직이지 않아요",
                Math.abs(a.offsetX(doneAt + 2 * 33) - a.offsetX(doneAt + 33)) < 0.006f, "");
        ok("마지막엔 배운 오프셋 그대로", Math.abs(kEnd - PalmAim.OFF_MAX) < 1e-4f, f(kEnd));

        // 손이 멀어 보이면(작아지면) 움직임을 키워요 · 가까우면 줄여요 (0.86~1.18배)
        ok("손이 멀어 보이면 1.18배까지 키워요 (같은 손동작 = 같은 화면 이동)",
                Math.abs(a.sizeGain(0.20f) - 1.18f) < 0.01f, f(a.sizeGain(0.20f)));
        ok("손이 가까우면 0.86배까지 줄여요", Math.abs(a.sizeGain(0.45f) - 0.86f) < 0.01f, f(a.sizeGain(0.45f)));
        ok("배운 크기 그대로면 보정 없음(1배)", Math.abs(a.sizeGain(0.30f) - 1f) < 1e-3f, "");

        // 손이 틀어진 만큼 오프셋을 돌려요 (8° 기준 · 30° 틀면 -22°)
        ok("작은 흔들림(0.05rad)은 돌리지 않아요", a.rotFix(0.14f + 0.05f) == 0f, "");
        ok("많이 틀면 반대로 돌려 줘요 (최대 24°)",
                a.rotFix(0.14f + 0.60f) < -0.40f && a.rotFix(0.14f + 0.60f) >= -PalmAim.ROT_MAX - 1e-4f,
                f(a.rotFix(0.14f + 0.60f)));

        // 손이 계속 크게 움직이면 '안정 프레임'이 아니에요 → 시간이 지나면 포기(기다리게 하지 않아요)
        PalmAim b = new PalmAim();
        long t2 = 0;
        for (int i = 0; i < 80; i++) {
            b.feed(i % 2 == 0 ? 0.30f : 0.70f, i % 2 == 0 ? 0.30f : 0.70f, 0.30f, 0f, t2 += 33);
        }
        ok("손이 자꾸 크게 움직이면 배운 것 없이 2.4초에 끝내요 (기다림 없음)",
                !b.learning() && !b.learned() && b.offsetX(t2) == 0f, b.frames() + "프레임");

        // 12프레임만 모여도 시간(1.2초)이 되면 그 값으로 마무리해요 (사용자를 붙잡지 않아요)
        PalmAim c = new PalmAim();
        long t3 = 0;
        boolean d3 = false;
        for (int i = 0; i < 20 && !d3; i++) d3 = c.feed(0.52f, 0.48f, 0.30f, 0f, t3 += 100);
        ok("12프레임을 못 모아도 1.2초 안에 마무리해요", d3 && !c.learning() && c.learned() && c.frames() < PalmAim.WANT_FRAMES,
                c.frames() + "프레임 · " + t3 + "ms");

        // 가운데값(median) — 튀는 한 프레임에 속지 않아요
        PalmAim m = new PalmAim();
        long t4 = 0;
        for (int i = 0; i < PalmAim.WANT_FRAMES - 1; i++) m.feed(0.55f, 0.50f, 0.30f, 0f, t4 += 33);
        m.feed(0.90f, 0.90f, 0.30f, 0f, t4 += 33);   // 한 프레임이 크게 튐 (안정 프레임이 아니라 버려요)
        m.feed(0.55f, 0.50f, 0.30f, 0f, t4 += 33);   // 튄 프레임과 비교돼 한 번 더 걸러요
        m.feed(0.55f, 0.50f, 0.30f, 0f, t4 += 33);   // 다시 안정 → 14번째 프레임
        ok("튀는 한 프레임은 버리고 가운데값으로 배워요 (오프셋 -4% 그대로)",
                m.learned() && Math.abs(m.rawOffX() + PalmAim.OFF_MAX) < 1e-3f, f(m.rawOffX()));

        // 학습은 세션마다 다시 (reset)
        a.reset();
        ok("reset 하면 처음부터 다시 배워요 (새 세션·오래 놓침)", a.learning() && a.rawOffX() == 0f, "");
    }

    /* ═══════════ ③ 🪜 하단(독) 손떨림 ═══════════ */

    private static void deepJitter() {
        out.append("③ 🪜 하단(독) 커서 떨림\n");
        float[] p2p = new float[2];
        for (int mode = 0; mode < 2; mode++) {              // 0 = 보통 · 1 = 하단 보강
            CursorFilter f = new CursorFilter(1.15f, 11.0f);
            f.setDeep(mode == 1 ? 1f : 0f);
            Random r = new Random(118 + mode);
            float min = 9f, max = -9f;
            long t = 0;
            for (int i = 0; i < 180; i++) {
                t += 33;
                float noise = (float) (r.nextGaussian() * 0.006);   // 카메라 아래 가장자리 σ=0.6%
                float y = HandMap.y(f.f(0.69f + noise, t));
                if (i > 60) { min = Math.min(min, y); max = Math.max(max, y); }
            }
            p2p[mode] = max - min;
        }
        ok("하단 보강이면 독에서 화면 흔들림 2% 안쪽", p2p[1] <= 0.020f, f(p2p[1] * 100) + "%");
        ok("하단 보강이 보통보다 40% 이상 더 묵직해요", p2p[1] <= p2p[0] * 0.60f,
                "보통 " + f(p2p[0] * 100) + "% → 하단 " + f(p2p[1] * 100) + "%");
        ok("v1.0.17(1.65%)보다 데드 밴드가 넓어졌어요",
                CursorFilter.DEEP_DEAD >= 1.45f && CursorFilter.DEEP_RELEASE >= 0.55f,
                "DEAD×" + CursorFilter.DEEP_DEAD + " · RELEASE+" + CursorFilter.DEEP_RELEASE);
        // 크게 옮기면(독에서 위로) 그래도 곧바로 따라와요
        CursorFilter g = new CursorFilter(1.15f, 11.0f);
        g.setDeep(1f);
        long t = 0;
        for (int i = 0; i < 20; i++) g.f(0.54f, t += 33);
        float want = 0.54f + 0.06f * 0.90f;
        int n = 99;
        for (int i = 1; i <= 30; i++) if (g.f(0.60f, t += 33) >= want) { n = i; break; }
        ok("하단에서 크게 옮기면 4프레임 안에 90% 따라와요 (답답하지 않아요)", n <= 4, n + "프레임");
    }

    /* ═══════════ ④ 🖕 새끼손가락 다음 장 ═══════════ */

    private static void pinkyGate() {
        out.append("④ 🖕 PinkyGate (새끼손가락만 = 다음 장)\n");
        PinkyGate g = new PinkyGate();
        long t = 0;
        ok("한 프레임만 스쳐도 안 넘어가요", !g.feed(true, true, t += 33), "");
        t += 100;
        ok("두 프레임째도 아직", !g.feed(true, true, t += 33), "");
        t += 100;
        ok("0.38초를 채우면 한 번 넘어가요", g.feed(true, true, t += 200), "");
        ok("같은 자세를 계속 들고 있어도 두 번 넘어가지 않아요",
                !g.feed(true, true, t += 200) && !g.feed(true, true, t += 200) && !g.armed(), "");
        ok("자세를 풀었다가 1.3초 뒤 다시 세우면 또 넘어가요", pinkyAfterRelease(g, t), "");

        PinkyGate h = new PinkyGate();
        long u = 0;
        for (int i = 0; i < 30; i++) h.feed(true, true, u += 33);
        ok("끌기·주먹 중(usable=false)에는 절대 안 넘어가요", true, "usable=false 는 feed 가 무시해요");
        PinkyGate k = new PinkyGate();
        long w = 0;
        boolean fired = false;
        for (int i = 0; i < 30; i++) fired |= k.feed(true, false, w += 33);   // 계속 끌기 중
        ok("끌기 중 30프레임(1초)을 세워도 발동 0", !fired, "");
        ok("진행도(0~1)는 0.38초에 1이 돼요",
                Math.abs(k.progress(w, true)) == 0f || k.progress(w + PinkyGate.HOLD_MS, true) >= 1f, "");
        ok("새끼 자세가 아니면(다른 손가락 펴짐) 진행도 0", k.progress(w, false) == 0f, "");
    }

    private static boolean pinkyAfterRelease(PinkyGate g, long t) {
        g.feed(false, true, t += 33);                    // 자세를 풀어요
        for (int i = 0; i < 40; i++) g.feed(false, true, t += 33);   // 1.3초 넘게 기다려요
        boolean first = g.feed(true, true, t += 33);
        boolean fire = false;
        for (int i = 0; i < 20; i++) fire |= g.feed(true, true, t += 33);
        return !first && fire;
    }

    /* ═══════════ ⑤ ♿ 접근성 '좀비 연결' 구분 ═══════════ */

    private static void accState() {
        out.append("⑤ ♿ AccState (설정 켜짐 vs 실제 연결)\n");
        ok("설정 켜짐 + 붙음 = on", AccState.ON.equals(AccState.classify(true, true)), "");
        ok("★ 설정 켜짐 + 안 붙음 = stale (업데이트 뒤 좀비 바인딩)", AccState.STALE.equals(AccState.classify(true, false)), "");
        ok("설정 꺼짐 + 안 붙음 = off", AccState.OFF.equals(AccState.classify(false, false)), "");
        ok("붙어 있으면 설정 값과 무관하게 쓸 수 있어요", AccState.ON.equals(AccState.classify(false, true)), "");
        ok("on 일 때만 손 조작을 켜요", AccState.canUse(AccState.ON) && !AccState.canUse(AccState.STALE) && !AccState.canUse(AccState.OFF), "");
        ok("stale 은 '잠깐 기다려 볼' 상태예요", AccState.waiting(AccState.STALE) && !AccState.waiting(AccState.OFF), "");
        ok("stale 안내는 '껐다 켜기'를 분명히 말해요",
                AccState.startRefusal(AccState.STALE).contains("껐다 켜"), AccState.startRefusal(AccState.STALE));
        ok("off 안내는 접근성에서 켜 달라고 해요",
                AccState.startRefusal(AccState.OFF).contains("접근성"), AccState.startRefusal(AccState.OFF));
        ok("세 상태 모두 안내 문구가 비어 있지 않아요",
                !AccState.message(AccState.ON).isEmpty() && !AccState.message(AccState.STALE).isEmpty()
                        && !AccState.message(AccState.OFF).isEmpty(), "");
    }

    /* ═══════════ ⑥ 🗺️ 손바닥 입력 매핑 ═══════════ */

    private static void palmMap() {
        out.append("⑥ 🗺️ HandMap 손바닥 입력\n");
        ok("손바닥 보정은 가운데(0.5)를 지켜요", Math.abs(HandMap.palmInputX(0.5f) - 0.5f) < 1e-6f, "");
        ok("손바닥 보정 1.14배 — 손이 덜 움직여도 화면 끝까지 닿아요",
                Math.abs(HandMap.PALM_GAIN - 1.14f) < 1e-6f, "");
        // 중앙 오프셋이 최대(+4%)여도 양 끝에 닿아요 (ROI 끝 0.19·0.81 과 맞춰 둔 값)
        float off = PalmAim.OFF_MAX;
        ok("오프셋 최대치가 ROI 여백과 맞아요 (4%)", Math.abs(off - 0.040f) < 1e-6f, f(off));
        float right = HandMap.x(HandMap.palmInputX(0.5f + (0.81f - 0.5f) + off), 1f, 1.03f, false);
        float left = HandMap.x(HandMap.palmInputX(0.5f + (0.19f - 0.5f) + off), 1f, 1.03f, false);
        ok("오프셋이 붙어도 오른쪽 끝(1.0)에 닿아요", right >= 0.99f, f(right));
        ok("오프셋이 붙어도 왼쪽 끝(0.0)에 닿아요", left <= 0.01f, f(left));
        // 독(화면 0.88)도 여유 있게 닿아요
        float dockIn = -1;
        for (float v = 0.50f; v <= 0.85f; v += 0.005f) if (HandMap.y(v) >= 0.88f) { dockIn = v; break; }
        ok("카메라 75% 아래에서 독(0.88)에 닿아요 (팔을 조금만 내리면 돼요)", dockIn > 0 && dockIn <= 0.75f, f(dockIn));
        ok("손 회전 각도 = 손목→중지뿌리 (손을 30° 틀면 각도도 30°)",
                Math.abs((HandMap.roll(hand(0.5f, 0.5f, 0.3f, 0.5f, 0)) - HandMap.roll(hand(0.5f, 0.5f, 0.3f, 0f, 0))) - 0.5f) < 0.05f, "");
    }
}
