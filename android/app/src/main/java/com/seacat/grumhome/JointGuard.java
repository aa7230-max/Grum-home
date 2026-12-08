package com.seacat.grumhome;

/**
 * 🦴 (v1.0.16) 손가락 뼈 길이·각도 제한 필터 — 한 프레임에 늘어나거나 꺾인 마디를 바로잡아요.
 *
 * 왜 필요한가요
 * - MediaPipe는 손가락이 겹치거나 손등이 카메라를 등지면 마디 하나를 갑자기 길게(1.5~2배) 뽑거나
 *   반대로 한 점에 뭉쳐 버려요. 그 한 점 때문에 펴짐/접힘·핀치 거리가 흔들려 헛클릭이 나요.
 * - 손 크기(#0 손목 ↔ #9 중지뿌리) 대비 각 마디 길이는 사람마다 조금씩 다르지만 **거의 변하지 않아요**.
 *   그래서 손을 처음 잡았을 때의 길이를 '기준'으로 삼고,
 *     · 기준의 1.45배를 넘게 늘어난 마디 → 그 방향으로 기준 길이까지만 밀어 넣어요(클램프)
 *     · 0.55배보다 짧게 뭉친 마디 → 짧은 채로 두되 '가려짐' 후보로 표시(복원 단계가 이어받아요)
 *     · 한 프레임에 35° 넘게 꺾인 각도 → 직전 유효 각도에서 35°까지만 허용(튐 억제)
 * - 손을 새로 잡으면(놓쳤다 다시) 기준을 다시 재요 — 카메라를 바꾸거나 손 거리가 달라져도 OK.
 */
final class JointGuard {
    /** 기준 길이의 이 배를 넘으면 늘어난 것으로 봐요 */
    static final float MAX_RATIO = 1.45f;
    /** 이 배보다 짧으면 뭉친(가려진) 마디 후보 */
    static final float MIN_RATIO = 0.55f;
    /** 한 프레임에 허용하는 각도 변화 (라디안) */
    static final float MAX_TURN = 0.61f;   // ≈35°

    /** 뼈 15개: 0~4 엄지, 5~8 검지, 9~12 중지, 13~16 약지, 17~20 소지 (부모→자식) */
    static final int[][] BONES = {
        {0, 1}, {1, 2}, {2, 3}, {3, 4},
        {0, 5}, {5, 6}, {6, 7}, {7, 8},
        {0, 9}, {9, 10}, {10, 11}, {11, 12},
        {0, 13}, {13, 14}, {14, 15}, {15, 16},
        {0, 17}, {17, 18}, {18, 19}, {19, 20}
    };

    private final float[] ratio = new float[BONES.length];   // 손 크기 대비 마디 길이 (사람마다 고정)
    private final float[] ang = new float[BONES.length];
    private final boolean[] seen = new boolean[BONES.length];
    private float size = 0.16f;                              // #0↔#9 (손 크기)

    void reset() {
        for (int i = 0; i < BONES.length; i++) { seen[i] = false; ratio[i] = 0; ang[i] = 0; }
    }

    /** 이번 프레임을 정리해요. 반환값 = 뭉쳐서 복원이 필요한 마디(뼈) 인덱스 목록 (없으면 빈 배열) */
    int[] filter(float[] pts) {
        float s = dist(pts, 0, 9);
        if (s > 1e-4f) size = s;
        int[] bad = new int[BONES.length];
        int nb = 0;
        for (int b = 0; b < BONES.length; b++) {
            int a = BONES[b][0], c = BONES[b][1];
            float l = dist(pts, a, c);
            if (size < 1e-4f) continue;
            if (!seen[b]) {
                // 처음 본 손: 이 손의 마디 비율을 기준으로 삼아요 (손이 멀거나 가까워도 같은 값)
                ratio[b] = l / size; ang[b] = angle(pts, a, c); seen[b] = true;
                if (ratio[b] < 0.012f) { ratio[b] = 0.012f; }   // 한 점에 뭉친 채로 시작해도 기준이 0이 되지 않게
                continue;
            }
            float ref = size * ratio[b];
            // ① 길이: 기준의 1.45배를 넘게 늘어나면 그 방향으로 기준 길이까지 당겨요 (손 크기와 무관한 비율)
            if (l > ref * MAX_RATIO) {
                float k = (ref * MAX_RATIO) / l;
                pts[c * 3] = pts[a * 3] + (pts[c * 3] - pts[a * 3]) * k;
                pts[c * 3 + 1] = pts[a * 3 + 1] + (pts[c * 3 + 1] - pts[a * 3 + 1]) * k;
                pts[c * 3 + 2] = pts[a * 3 + 2] + (pts[c * 3 + 2] - pts[a * 3 + 2]) * k;
                l = dist(pts, a, c);
            } else if (l < ref * MIN_RATIO) {
                bad[nb++] = b;                    // 뭉쳤어요: 복원 후보
            }
            // ② 각도: 직전 유효 각도에서 35° 넘게 꺾이면 그만큼만 돌려요 (1프레임 튐 차단)
            float an = angle(pts, a, c);
            float d = an - ang[b];
            while (d > Math.PI) d -= 6.2832f;
            while (d < -Math.PI) d += 6.2832f;
            if (Math.abs(d) > MAX_TURN) {
                float want = ang[b] + (d > 0 ? MAX_TURN : -MAX_TURN);
                float cur = Math.max(1e-5f, l);
                pts[c * 3] = pts[a * 3] + (float) Math.cos(want) * cur;
                pts[c * 3 + 1] = pts[a * 3 + 1] + (float) Math.sin(want) * cur;
                an = want;
            }
            // ③ 정상 범위의 길이면 이 손의 비율을 조금씩 다듬어요 (사람마다 다른 손가락 비율 학습)
            if (l > ref * 0.7f && l < ref * 1.3f) ratio[b] += (l / size - ratio[b]) * 0.05f;
            ang[b] = an;
        }
        int[] out = new int[nb];
        System.arraycopy(bad, 0, out, 0, nb);
        return out;
    }

    /** 손목에서 본 마디의 각도(라디안) */
    static float angle(float[] pts, int a, int c) {
        return (float) Math.atan2(pts[c * 3 + 1] - pts[a * 3 + 1], pts[c * 3] - pts[a * 3]);
    }

    static float dist(float[] p, int i, int j) {
        float dx = p[i * 3] - p[j * 3], dy = p[i * 3 + 1] - p[j * 3 + 1], dz = p[i * 3 + 2] - p[j * 3 + 2];
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
