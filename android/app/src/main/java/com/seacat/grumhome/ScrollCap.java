package com.seacat.grumhome;

/**
 * 📏 (v1.0.16) 한 번 잡아 끄는 스크롤의 이동량 상한 — 화면 높이의 2/3(약 66%).
 *
 * 왜 필요했나요
 * - 손으로 잡아끄는 스크롤은 손끝이 지나간 거리만큼 화면이 그대로 따라와요. 손을 크게 한 번
 *   휘두르면 한 번에 화면 두세 장이 지나가 버려서, 긴 페이지에서 원하는 자리를 잃기 쉬웠어요.
 * - 그래서 한 번의 끌기(누른 뒤 떼기까지) 동안 화면이 따라가는 거리를 **화면 높이의 2/3**로 묶어요.
 * - 끝에 닿을 때 딱딱 멈추면 손가락이 걸린 느낌이라, 상한의 78%부터는 점점 감쇠해
 *   "더 끌어도 여기서 술술 멈춘다"는 감각으로 이어져요. (기울기는 시작 1:1 → 끝 0:1)
 *
 * 쓰는 곳: HandSwipe(끌기 좌표를 상한 안으로 접기) · GrumAgentService(마지막 관성까지 합친 끝점 보정)
 */
final class ScrollCap {
    /** 한 번에 스크롤하는 최대 거리 (화면 비율). 2/3 ≒ 0.6667 */
    static final float CAP = 0.90f;   // (v1.0.24) 2/3 → 0.9: 한 번에 더 멀리 스크롤
    /** 이 비율(상한의 78%)까지는 1:1로 따라와요 */
    static final float KNEE = 0.78f;

    private ScrollCap() { }

    /** 상한의 78%까지는 그대로, 그 뒤로는 점점 잦아들어 상한에서 멈춰요 (부호 유지) */
    static float soften(float d) {
        float a = Math.abs(d);
        float knee = CAP * KNEE;
        if (a <= knee) return d;
        float p = (a - knee) / (CAP - knee);
        if (p > 1f) p = 1f;
        // 1-(1-p)^2: 시작은 빠르게 잦아들고 끝에서는 기울기가 0에 가까워져요
        float eased = 1f - (1f - p) * (1f - p);
        float out = knee + (CAP - knee) * eased;
        return d < 0 ? -out : out;
    }

    /** 상한을 넘지 않게 자르기만 해요 (관성·마지막 끝점 보정용) */
    static float clamp(float d) {
        if (d > CAP) return CAP;
        if (d < -CAP) return -CAP;
        return d;
    }
}
