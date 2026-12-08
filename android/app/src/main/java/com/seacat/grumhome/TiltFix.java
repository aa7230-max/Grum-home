package com.seacat.grumhome;

/**
 * 📐 (v1.0.16) 손바닥 3D 기울기 보정 — 손이 기울어도 커서가 '움직인 방향 그대로' 직진하게.
 *
 * 왜 필요한가요
 * - MediaPipe 21점은 2D로 투영되면서, 손바닥이 카메라를 정면으로 보지 않으면(옆으로 돌거나
 *   위아래로 젖히면) 그 축의 길이가 짧아 보여요(원근 단축). 그래서
 *   · 손을 옆으로 돌리면 엄지의 가로 오프셋이 줄어 커서가 손 쪽으로 쏠리고,
 *   · 위로 젖히면 세로 오프셋이 줄어 아래쪽이 겨냥되지 않았어요.
 * - 손바닥 뼈대의 3D 길이와 화면에 보이는 성분 비율로 단축 정도를 재서(cos) 그 축의
 *   오프셋만큼 되돌려요. 손목~검지뿌리(가로축)와 손목~중지뿌리(세로축)를 따로 봐요.
 *     cosX = |검지뿌리 − 손목| 의 x 성분 ÷ 3D 길이   (정면 0.95~1.0, 60° 돌면 ≈0.5)
 *     보정 = clamp(1 / max(0.55, cosX), 1, 1.8)     (정면은 1배 = 보정 없음)
 * - 보정은 **손바닥 중심에서의 오프셋**에만 곱해요: 손바닥 가운데는 늘 가운데(0.5)라
 *   조준 감각의 중심이 흔들리지 않아요.
 * - 값은 프레임마다 조금씩 섞어(EMA) 손이 돌아가는 동안에도 배율이 툭 튀지 않아요.
 */
final class TiltFix {
    /** 이보다 더 단축되면(≈56° 이상 기울면) 보정을 멈춰요 — 거짓 랜드마크에 커서가 날아가지 않게 */
    static final float MIN_COS = 0.55f;
    /** 보정 배율 상한 (정면 1.0) */
    static final float MAX_K = 1.8f;
    /** 프레임마다 섞는 세기 */
    static final float MIX = 0.25f;

    private float kx = 1f, ky = 1f;

    void reset() { kx = 1f; ky = 1f; }

    float kx() { return kx; }
    float ky() { return ky; }

    /** 63칸(21점 × x,y,z, 평활한 값)으로 이번 프레임 배율을 갱신해요 */
    void update(float[] s) {
        float axx = s[5 * 3] - s[0], axy = s[5 * 3 + 1] - s[1], axz = s[5 * 3 + 2] - s[2];
        float bxx = s[9 * 3] - s[0], bxy = s[9 * 3 + 1] - s[1], bxz = s[9 * 3 + 2] - s[2];
        float lax = (float) Math.sqrt(axx * axx + axy * axy + axz * axz);
        float lbx = (float) Math.sqrt(bxx * bxx + bxy * bxy + bxz * bxz);
        if (lax < 1e-4f || lbx < 1e-4f) return;
        // 가로축(검지뿌리)의 x 성분, 세로축(중지뿌리)의 y 성분 — 화면에 보이는 비율
        float cosX = Math.abs(axx) / lax;
        float cosY = Math.abs(bxy) / lbx;
        float tx = clampK(1f / Math.max(MIN_COS, cosX));
        float ty = clampK(1f / Math.max(MIN_COS, cosY));
        kx += (tx - kx) * MIX;
        ky += (ty - ky) * MIX;
    }

    /** 보정 배율: 1배(정면) ~ MAX_K(많이 기울어짐) */
    static float clampK(float k) {
        if (k < 1f) return 1f;
        if (k > MAX_K) return MAX_K;
        return k;
    }

    /** 손바닥 중심 palm 기준으로 오프셋을 되돌려요 (0~1 밖으로는 안 넘겨요) */
    float fixX(float aim, float palm) { return HandMap.clamp01(palm + (aim - palm) * kx); }
    float fixY(float aim, float palm) { return HandMap.clamp01(palm + (aim - palm) * ky); }
}
