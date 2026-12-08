package com.seacat.grumhome;

/**
 * 🖐️ (v1.0.13) 엄지 체크포인트 → **'가리키는 자리(검지)'** 보정.
 *
 * 왜 필요한가요
 * - 커서 기준점을 엄지로 옮기면, 검지를 붙이거나 주먹을 쥐어도 커서가 안 밀려요(엄지는 거의 제자리).
 * - 그런데 엄지는 검지보다 해부학적으로 **아래·안쪽**에 있어서, 엄지 좌표를 그대로 화면에 비추면
 *   실제로 가리키는 자리보다 커서가 처져요. 그 차이를 이 보정이 되돌려요.
 *
 * 어떻게 재나요
 * - 보정 = (검지가 가리키던 자리 − 엄지 체크포인트). **검지가 펴진 '가리키는 자세'(di ≥ 0.70)에서만** 다시 재요.
 *   (처음 한 번은 0.55까지 너그럽게 — 반쯤 굽힌 채 켜도 보정이 0으로 남지 않게)
 * - 검지를 굽혀 엄지에 붙이거나 주먹을 쥐면 검지 자리가 무너지는데, 그때는 **재지 않고 얼려** 둬요.
 *   → 클릭하는 동안 보정이 안 바뀌니 커서 이탈이 0이에요.
 * - 손이 **실제로 움직일 때만**(카메라의 1.2% 넘게 벗어날 때) 한 프레임에 {@link HandMap#AIM_FIX_STEP}만큼만 따라가요.
 *   가만히 대고 있을 때의 손떨림(±0.25%)은 이 문턱을 못 넘어서 보정이 흐르지 않아요 → 커서가 미끄러지지 않아요.
 * - 처음 한 번은 바로 적용해서, 손을 켜자마자 자리가 맞아요. 손을 놓쳤다 다시 잡으면(reset) 새로 재요.
 * - 보정 크기는 {@link HandMap#clampFix}로 묶어(카메라의 ±22%) 한쪽으로 쏠려 반대쪽 끝에 못 닿는 일이 없어요.
 *
 * v1.0.14: 화면 **하단(독 근처)**에서는 한 번 배운 보정을 그대로 **굳혀** 둬요.
 * - 하단은 매핑이 4배로 늘고 손이 카메라 아래 가장자리에 걸려 검지·엄지 랜드마크가 흔들려요.
 *   그때마다 보정을 다시 재면 커서가 아래에서 미세하게 흘러 '정확도가 떨어져' 보여요.
 *   → 하단에서는 다시 재지 않고, 손을 위로 올려 편하게 가리킬 때만 새로 재요.
 *   (처음 한 번은 하단이어도 재요 — 보정이 0으로 남아 커서가 처지는 일이 없게)
 */
final class AimFix {
    /** 이만큼(카메라 1.2%) 벗어나야 '손이 움직였다'로 봐요 — 손떨림(±0.25%)은 못 넘어요 */
    static final float MOVE_GATE = 0.012f;
    /** '가만히 있던 자리'를 아주 느리게 따라가요 (멈추면 곧 잠깁니다) */
    static final float STILL_ALPHA = 0.10f;
    /** 보정이 이보다 조금만 달라지면 그냥 둬요 (미세한 떨림으로 흐르지 않게) */
    static final float FIX_DEAD = 0.0015f;

    private float fixX = 0, fixY = 0;
    private boolean on = false;
    private float stillX = Float.NaN, stillY = Float.NaN;   // 손이 가만히 있던 자리 (움직임 판단의 닻)

    /** 손을 놓쳤거나 카메라가 바뀌면 처음부터 (다시 재면 바로 적용) */
    void reset() { fixX = 0; fixY = 0; on = false; stillX = Float.NaN; stillY = Float.NaN; }

    boolean ready() { return on; }
    float x() { return fixX; }
    float y() { return fixY; }

    /** 이번 프레임에 손이 실제로 움직였나 (떨림 말고) — 시험에서도 같은 규칙으로 봐요 */
    boolean moving() { return !Float.isNaN(stillX) && Math.hypot(lastDx, lastDy) > MOVE_GATE; }
    private float lastDx = 0, lastDy = 0;

    /**
     * 한 프레임 갱신.
     *
     * @param s      평활한 랜드마크(21점 × x,y,z = 63칸)
     * @param thX    엄지 체크포인트 x (카메라 0~1)
     * @param thY    엄지 체크포인트 y
     * @param di     엄지-검지 끝 거리(손바닥 크기 기준) — 가리키는 자세인지 판단
     * @param idxExt 검지가 펴져 있나
     * @param locked 클릭·끌기처럼 커서를 잠가야 하는 중인가
     */
    void update(float[] s, float thX, float thY, float di, boolean idxExt, boolean locked) {
        update(s, thX, thY, di, idxExt, locked, false);
    }

    /**
     * @param bottom 화면 하단(독 근처)인가 — 그 자리에서는 한 번 배운 보정을 굳혀 둬요
     */
    void update(float[] s, float thX, float thY, float di, boolean idxExt, boolean locked, boolean bottom) {
        if (Float.isNaN(stillX)) { stillX = thX; stillY = thY; lastDx = 0; lastDy = 0; }
        else {
            lastDx = thX - stillX;
            lastDy = thY - stillY;
            if (Math.hypot(lastDx, lastDy) > MOVE_GATE) { stillX = thX; stillY = thY; }   // 움직이는 동안은 닻을 끌고 가요
            else { stillX += lastDx * STILL_ALPHA; stillY += lastDy * STILL_ALPHA; }      // 가만히 있으면 닻이 따라붙어요
        }
        if (locked || !idxExt) return;                                // 검지가 굽었거나 붙였으면 얼려요
        if (bottom && on) return;                                     // 화면 하단에서는 배운 보정 그대로 (흐르지 않게)
        if (di < (on ? HandMap.AIM_MIN_SEP : HandMap.AIM_MIN_SEP_FIRST)) return;
        float wantX = HandMap.clampFix(HandMap.indexX(s) - thX);
        float wantY = HandMap.clampFix(HandMap.indexY(s) - thY);
        if (!on) { fixX = wantX; fixY = wantY; on = true; return; }  // 처음엔 바로
        if (Math.hypot(lastDx, lastDy) <= MOVE_GATE) return;         // 가만히 있으면 얼려요 (커서 흐름 0)
        if (Math.abs(wantX - fixX) < FIX_DEAD && Math.abs(wantY - fixY) < FIX_DEAD) return;
        fixX = HandMap.stepFix(fixX, wantX);
        fixY = HandMap.stepFix(fixY, wantY);
    }

    /** 엄지 체크포인트 + 보정 = 화면에 비출 조준점 (x) */
    float aimX(float thX) { return HandMap.aim(thX, fixX); }

    /** 엄지 체크포인트 + 보정 = 화면에 비출 조준점 (y) */
    float aimY(float thY) { return HandMap.aim(thY, fixY); }
}
