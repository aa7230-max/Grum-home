package com.seacat.grumhome;

/**
 * 🫥 (v1.0.16) 가려진 마디 추정 복원 — 손등이 돌거나 손가락이 겹쳐 마디가 사라져도 몇 프레임은 이어 붙여요.
 *
 * 왜 필요한가요
 * - 손가락을 쥐거나 손을 돌리면 중지·약지가 서로 가려 MediaPipe가 그 마디를 **부모 관절 위에**
 *   뭉쳐 놓거나(길이 0에 가까움) 엉뚱한 곳으로 튀게 해요. 그 프레임에 펴짐/접힘·핀치 거리가
 *   흔들려 헛클릭이 나고, 커서도 튀어요.
 * - JointGuard 가 '뭉쳤다'고 표시한 마디는, ①직전 유효 위치와 ②부모 관절에서의 직전 방향·길이,
 *   ③직전 프레임의 이동 벡터를 섞어 **자연스럽게 복원**해요.
 * - 최대 5프레임(약 0.17초)까지만 복원해요. 그보다 오래 안 보이면 진짜로 접힌 손가락일 수 있으니
 *   손을 놓친 것으로 넘겨요(없는 손가락을 지어내지 않아요).
 * - 복원한 마디는 '복원됨'으로 표시해 두고, 판정(FistGate·PinchGate)에서 신뢰도를 조금 낮춰 봐요.
 */
final class OcclusionFix {
    /** 복원을 이어 가는 최대 프레임 */
    static final int MAX_FRAMES = 5;
    /** 직전 방향으로 되돌리는 세기 (1 = 완전히 직전 자리) */
    static final float PULL = 0.75f;

    private final float[] px = new float[21], py = new float[21], pz = new float[21];
    private final int[] missing = new int[21];
    private boolean ready = false;
    private int frames = 0;

    void reset() {
        ready = false; frames = 0;
        for (int i = 0; i < 21; i++) missing[i] = 0;
    }

    boolean visible(int i) { return missing[i] == 0; }

    /**
     * @param pts   63칸 (JointGuard 를 거친 이번 프레임)
     * @param bad   JointGuard 가 '뭉쳤다'고 알려 준 뼈 인덱스 (JointGuard.BONES 기준, 자식 점을 복원)
     * @return 복원한 점 개수 (0이면 그대로)
     */
    int repair(float[] pts, int[] bad) {
        frames++;
        boolean any = bad != null && bad.length > 0;
        if (!ready) { remember(pts); ready = true; if (any) return 0; return 0; }
        int fixed = 0;
        boolean[] mark = new boolean[21];
        if (any) for (int b : bad) mark[JointGuard.BONES[b][1]] = true;
        for (int i = 0; i < 21; i++) {
            if (mark[i]) {
                if (missing[i] < MAX_FRAMES) {
                    int parent = parentOf(i);
                    // 직전 자리 + (직전 방향/길이) + 이동 벡터를 섞어 이어 붙여요
                    float dx = px[i] - px[parent], dy = py[i] - py[parent], dz = pz[i] - pz[parent];
                    float tx = px[i] + (pts[parent * 3] - px[parent]) * 0.85f;
                    float ty = py[i] + (pts[parent * 3 + 1] - py[parent]) * 0.85f;
                    float tz = pz[i] + (pts[parent * 3 + 2] - pz[parent]) * 0.85f;
                    pts[i * 3] = tx + (pts[parent * 3] + dx - tx) * (1f - PULL);
                    pts[i * 3 + 1] = ty + (pts[parent * 3 + 1] + dy - ty) * (1f - PULL);
                    pts[i * 3 + 2] = tz + (pts[parent * 3 + 2] + dz - tz) * (1f - PULL);
                    missing[i]++;
                    fixed++;
                }
            } else missing[i] = 0;
        }
        remember(pts);
        return fixed;
    }

    /** 손을 놓쳤거나 새로 잡았을 때: 복원 상태를 처음부터 */
    void lost() { ready = false; frames = 0; for (int i = 0; i < 21; i++) missing[i] = 0; }

    /** 이 점이 여러 프레임 복원된 '믿기 어려운' 점인가 (판정에서 신뢰도를 낮출 때) */
    boolean repaired(int i) { return missing[i] >= 2; }

    private void remember(float[] pts) {
        for (int i = 0; i < 21; i++) { px[i] = pts[i * 3]; py[i] = pts[i * 3 + 1]; pz[i] = pts[i * 3 + 2]; }
    }

    static int parentOf(int i) {
        if (i == 0) return 0;
        if (i <= 4) return i - 1;                 // 엄지
        if (i == 5 || i == 9 || i == 13 || i == 17) return 0;
        return i - 1;                             // 그 밖의 마디는 바로 앞 관절
    }
}
