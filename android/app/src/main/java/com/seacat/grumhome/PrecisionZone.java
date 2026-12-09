package com.seacat.grumhome;

/**
 * 🪜 (v1.0.20) 화면 하단 정밀 감속 — 아래 바(독) 근처로 갈수록 커서가 **손보다 느리게(≈0.52배)** 움직여요.
 *
 * 왜 필요한가요 (실기기 제보)
 * - "아래 바까지 너무 순식간에 내려가서 위치 조절이 쉽지 않아" — 하단은 매핑 기울기가 커서(카메라 1%가
 *   화면 1.6~1.9%), 게다가 손떨림까지 얹혀 카톡·파일·네이버 아이콘을 한 칸씩 조준하기 어려웠어요.
 * - 매핑표만 완만하게 하면 '화면 끝(1.0)에 닿는 손 위치'도 같이 내려가야 해서 손이 카메라 아래로 잘려요.
 *   그래서 **위치는 그대로 두고 속도만** 늦춰요(정밀 기어).
 *
 * 어떻게 동작하나요
 * - 목표(매핑이 계산한 화면 y)가 {@link #TOP}(0.65) 아래로 내려갈수록 배율이 1 → {@link #GAIN_MIN}(0.60)로
 *   부드럽게(S자) 줄어요. 화면 0.45 위에서는 1.0배 그대로라 조준 감각이 안 바뀌어요.
 *   (여기에 가속기 자체도 하단에서 기어를 낮춰요 — {@link PointerAccel#setDeep}. 둘을 합치면 하단 커서 속도가
 *   손 움직임의 **0.45~0.55배**가 돼요)
 * - 배율은 **목표 위치**로만 정해져요(커서 위치가 아니라서) → 올라갈 때와 내려갈 때가 같은 곡선이라
 *   커서가 한쪽으로 밀리며 흘러가지 않아요(드리프트 0).
 * - 손을 계속 내리면 커서와 목표가 벌어져요. 그 간격이 {@link #GAP}을 넘으면 배율을 1까지 풀고,
 *   목표가 화면 끝에 붙으면 {@link #CREEP} 만큼씩 다가가 **화면 맨 아래까지 반드시 닿게** 해요(도달 보장).
 * - 끌기(손가락으로 화면을 미는 동안)는 1:1이어야 해요 — {@code oneToOne=true} 로 부르면 배율을 풀되
 *   현재 자리에서 이어 가요(툭 튀지 않음).
 * - 손을 놓쳤다 다시 잡으면 {@link #reset} 으로 처음부터예요.
 */
final class PrecisionZone {
    /** 이 아래(화면 y)로 내려가면 감속을 시작해요 */
    static final float TOP = 0.65f;
    /** 여기부터 가장 느려요 (독 위 띠) */
    static final float FULL = 0.84f;
    /** 가장 느릴 때 배율 (0.45~0.55 정밀 모드) */
    static final float GAIN_MIN = 0.60f;
    /** 손과 커서가 이만큼 벌어지면 감속을 풀어 화면 끝까지 닿게 해요 (화면 비율) */
    static final float GAP = 0.012f;
    /** 화면 끝(0·1)에 목표가 붙어 있는데 커서가 덜 왔으면 이만큼씩 다가가요 (도달 보장) */
    static final float CREEP = 0.006f;

    private float y = Float.NaN;    // 감속을 적용한 커서 y
    private float ty = Float.NaN;   // 지난 프레임 목표 (증분을 재려고)

    void reset() { y = Float.NaN; ty = Float.NaN; }

    /** 지금 정밀 구간 안에 있나 (안내·시험용) */
    boolean active() { return !Float.isNaN(y) && y > TOP; }

    /** 지금 적용한 배율 (시험용) */
    static float gainFor(float target) {
        float k = (target - TOP) / (FULL - TOP);
        k = k < 0f ? 0f : (k > 1f ? 1f : k);
        float s = k * k * (3f - 2f * k);      // S자 곡선 (경계에서 툭 바뀌지 않게)
        return 1f - (1f - GAIN_MIN) * s;
    }

    /**
     * 한 프레임: 매핑된 목표(화면 y) → 감속된 커서 y.
     *
     * @param oneToOne 끌기처럼 1:1로 따라가야 할 때 true (배율 1, 현재 자리에서 이어 감)
     */
    float step(float target, boolean oneToOne) {
        if (Float.isNaN(ty)) { y = target; ty = target; return target; }
        float g = oneToOne ? 1f : gainFor(target);
        if (!oneToOne) {
            // 손을 계속 밀어 목표와 벌어졌으면 감속을 풀어요 — 화면 맨 아래까지 닿게
            float gap = Math.abs(target - y);
            if (gap > GAP) {
                float over = Math.min(1f, (gap - GAP) / Math.max(1e-3f, GAP));
                g = Math.min(1f, g + (1f - g) * over);
            }
        }
        y += (target - ty) * g;
        // 화면 끝에 붙은 목표(손을 더 못 내리는 자리)라도 커서는 끝까지 다가가요
        if (target >= 0.999f && y < target) y = Math.min(target, y + CREEP);
        else if (target <= 0.001f && y > target) y = Math.max(target, y - CREEP);
        if (y < 0f) y = 0f; else if (y > 1f) y = 1f;
        ty = target;
        return y;
    }
}
