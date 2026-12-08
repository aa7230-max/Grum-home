package com.seacat.grumhome;

/**
 * 🔎 (v1.0.17) '진짜 손인가' 판정 — 왼손/오른손 확신(handedness score)을 손 검출 확신처럼 쓰지 않아요.
 *
 * 무엇이 문제였나요
 * - v1.0.10 부터 손인 척하는 얼굴·그림자를 막으려고 `ghost()` 가 **handedness 점수**로 손을 걸렀어요
 *   (밝을 때 0.62 · 어두울 때 0.50, 잡고 있던 손은 0.34).
 * - 그런데 MediaPipe 의 handedness 점수는 '손 검출 확신'이 아니라 **왼손/오른손 분류 확신**이에요.
 *   주먹을 쥐거나 손바닥을 카메라에 똑바로 대면 좌우가 대칭이라 0.5~0.6 으로 내려가요.
 *   → 진짜 손이 0.62 를 못 넘어 매 프레임 '유령'으로 버려졌고, '연속 3프레임'도 못 채워
 *     커서가 아예 붙지 못하거나 계속 끊겼어요. (제보: "인식이 잘 안 돼")
 * - ⚔️ 소드 월드(hands.js)는 점수로 손을 버리지 않아요. 손 21점의 **모양(기하)** 이 손이면 그대로 잡고,
 *   handedness 점수는 '어느 손인가'를 고르는 데만 써요. 실제로 그쪽 손 인식이 안정적이라는 평가를 받았어요.
 *
 * 지금 규칙 (점수는 '아주 낮을 때만' 거르는 바닥으로만 써요)
 *  · 완전히 새 손: 0.34(밝을 때) · 0.28(어두울 때) — 얼굴 턱·책상 그림자는 보통 0.1~0.25 로 나와요
 *  · 이미 잡고 있던 손: 0.12 — 손을 돌리거나 주먹을 쥐어 분류가 흔들려도 이어서 잡아요
 *  · 얼굴·그림자 차단은 **기하 검사**(HandSwipe.plausibleHand)가 두 겹으로 맡아요. 점수 하나에 기대지 않아요.
 *  · 주 손을 고를 때도 점수는 '거의 같은 크기일 때의 tie-break'로만 써요 ({@link #pickWeight}).
 *    예전엔 점수가 크기만큼 세게 작용해서, 주먹(0.5)을 든 주 손보다 배경의 그림자(0.9)가 뽑히기도 했어요.
 */
final class HandQuality {
    /** 새로 잡는 손의 최소 handedness 점수 (밝을 때) */
    static final float NEW_BRIGHT = 0.34f;
    /** 새로 잡는 손의 최소 handedness 점수 (어두울 때 — 랜드마크가 흔들려 점수가 더 낮게 나와요) */
    static final float NEW_DARK = 0.28f;
    /** 이미 잡고 있던 손은 이만큼만 넘으면 이어서 잡아요 (돌리기·주먹에서 분류 확신이 떨어져요) */
    static final float KEEP = 0.12f;
    /** 이보다 어두우면 '어두운 곳' 문턱을 써요 (BrightnessFix.DARK 와 같은 기준) */
    static final float DARK_LUMA = 95f;
    /** 손 크기(정규 좌표 #0↔#9) 허용 범위 — 소드 월드처럼 작은 손(멀리 든 손)도 받아요 */
    static final float SIZE_MIN = 0.024f, SIZE_MAX = 0.65f;

    private HandQuality() { }

    /** 지금 이 손에 요구하는 최소 점수 */
    static float minScore(boolean holding, float luma) {
        if (holding) return KEEP;
        return luma < DARK_LUMA ? NEW_DARK : NEW_BRIGHT;
    }

    /** 이 손을 받아들일까 (점수 바닥 검사만 — 모양 검사는 plausibleHand 가 해요) */
    static boolean accept(float score, boolean holding, float luma) {
        // handedness 항목이 비어 있거나 사실상 0 이면(분류 없음) **모양 검사에 맡겨요**.
        //  예전 코드도 점수가 없으면 통과시켰어요 — 여기서 버리면 그런 결과에서 손을 다 잃어요.
        if (score < 0.02f) return true;
        return score >= minScore(holding, luma);
    }

    /** 손 크기가 쓸 만한가 (너무 작으면 배경·먼 그림자, 너무 크면 화면을 덮은 얼굴) */
    static boolean sizeOk(float size) {
        return size >= SIZE_MIN && size <= SIZE_MAX;
    }

    /**
     * 주 손 후보 점수: **크기(가까움)가 기본**이고, handedness 점수는 12%만 보태요.
     * 예전 `size * (0.55 + 0.45*score)` 는 점수가 45%라서, 작고 먼 배경 손이 큰 손을 이길 수 있었어요.
     */
    static float pickWeight(float size, float score) {
        float s = score < 0f ? 0f : (score > 1f ? 1f : score);
        return size * (0.88f + 0.12f * s);
    }

    /** 시험·안내용 한 줄 */
    static String describe(boolean holding, float luma) {
        return String.format(java.util.Locale.ROOT, "손 문턱 %.2f (%s·%s)", minScore(holding, luma),
                holding ? "잡고 있음" : "새 손", luma < DARK_LUMA ? "어두움" : "밝음");
    }
}
