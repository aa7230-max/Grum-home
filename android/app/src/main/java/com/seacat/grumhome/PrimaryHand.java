package com.seacat.grumhome;

/**
 * 🎯 (v1.0.16) 주 손(Primary Hand) 고정 락 + 배경 노이즈 차단.
 *
 * 왜 필요한가요
 * - 카메라 앞에 두 손(또는 배경의 손처럼 보이는 것·얼굴 일부)이 같이 잡히면, 프레임마다
 *   MediaPipe가 먼저 잡은 손이 바뀌어 커서가 화면 반대편으로 '툭' 튀었어요.
 * - 그래서 **가장 크고(가까운) 확신 높은 손 하나**를 주 손으로 정해 락을 걸고,
 *   그 손이 잡히는 동안에는 다른 손을 후보에서 빼요. 주 손의 크기·위치에서 크게 벗어난 후보도
 *   배경 노이즈로 보고 버려요.
 * - 두 손이 모두 필요할 때(양손 핀치 줌)만 락을 잠시 풀어 2손을 봐요(`allowTwo`).
 * - 주 손을 0.35초 넘게 못 보면 락을 풀어 새 손을 고를 수 있게 해요(카메라를 바꾸거나 손을 바꿀 때).
 */
final class PrimaryHand {
    /** 후보를 받아들이는 최소 손 크기(정규 좌표 #0↔#9) — 너무 작으면 배경이에요 (v1.0.17: HandQuality 와 같은 값) */
    static final float MIN_SIZE = HandQuality.SIZE_MIN;
    /** 주 손을 놓친 지 이만큼 지나면 락을 풀어요 */
    static final long HOLD_MS = 350;
    /** 주 손에서 이만큼(손 크기 배) 벗어난 후보는 다른 손으로 봐요 */
    static final float FAR = 3.2f;

    private float sx = 0.5f, sy = 0.5f;      // 주 손의 마지막 중심
    private float size = 0;                  // 주 손 크기
    private long lastAt = 0;
    private boolean locked = false;
    private int switched = 0;

    void reset() { locked = false; size = 0; lastAt = 0; sx = sy = 0.5f; switched = 0; }

    boolean locked() { return locked; }
    int switched() { return switched; }
    float size() { return size; }

    /**
     * 후보 손 목록에서 주 손을 골라요 (락이 살아 있으면 그 손에 가장 가까운 후보).
     * @param sizes   후보별 손 크기(#0↔#9, 정규 좌표)
     * @param scores  후보별 왼손/오른손 확신 (0~1)
     * @param cxs     후보별 중심 x (0~1)
     * @param cys     후보별 중심 y (0~1)
     * @param now     지금 시각(ms)
     * @param allowTwo true면 락을 풀고 2손을 그대로 돌려줘요(양손 줌)
     * @return 고른 손의 인덱스 (없으면 -1) · allowTwo 이면 그대로 첫 손 인덱스(커서용)
     */
    int pick(float[] sizes, float[] scores, float[] cxs, float[] cys, long now, boolean allowTwo) {
        int n = sizes == null ? 0 : sizes.length;
        // (v1.0.17) 손이 아예 안 보여도 락을 풀어야 해요: 예전엔 빈 목록이면 여기서 돌아가 락이 남아 있었어요.
        if (locked && now - lastAt > HOLD_MS) locked = false;
        if (n == 0) return -1;
        if (allowTwo) {                       // 🖐️🖐️ 양손 줌: 락을 잠시 풀어요
            locked = false;
            return 0;
        }
        int best = -1;
        float bestScore = -1;
        for (int i = 0; i < n; i++) {
            if (sizes[i] < MIN_SIZE) continue;
            // 🎯 (v1.0.17) 크기(가까움)가 기본, handedness 점수는 12%만 — 주먹(점수 0.5)이 배경 그림자(0.9)에 지지 않게
            float sc = HandQuality.pickWeight(sizes[i], scores[i]);
            if (locked) {
                // 락이 걸려 있으면 주 손 근처 후보만 인정 (다른 손·배경 차단)
                float d = (float) Math.hypot(cxs[i] - sx, cys[i] - sy);
                float maxD = Math.max(0.18f, Math.min(0.45f, size * FAR));
                if (d > maxD) continue;
                // 🎯 (v1.0.17) 잡고 있던 자리에 가까운 후보를 우선: 옆에 큰 손이 나타나도 커서가 안 건너뛰어요
                float prox = 1f - Math.min(1f, d / Math.max(1e-4f, maxD));
                sc *= 0.55f + 0.45f * prox;
            }
            if (sc > bestScore) { bestScore = sc; best = i; }
        }
        if (best < 0 && locked) {             // 주 손을 잠깐 놓쳤어요: 락 유지하고 '없음'
            return -1;
        }
        if (best < 0) return -1;
        if (!locked) { locked = true; switched++; }
        size = sizes[best] > 0 ? sizes[best] : size;
        sx = cxs[best]; sy = cys[best]; lastAt = now;
        return best;
    }

    /** 잡은 손의 중심을 매 프레임 갱신해 락이 따라가게 해요 */
    void track(float cx, float cy, float sz, long now) {
        sx = cx; sy = cy; if (sz > 0) size = sz; lastAt = now;
    }
}
