package com.seacat.grumhome;

/**
 * ✋ (v1.0.16) 내 손 3초 맞춤(캘리브레이션) — 사람마다 다른 손가락 비율·주먹 접힘·핀치 거리를 배워요.
 *
 * 왜 필요한가요
 * - FistGate(주먹 0.72)·PinchGate(붙음 0.25) 문턱은 "평균적인 손"으로 정한 값이에요.
 *   손가락이 길거나 두꺼운 손, 손등을 비스듬히 보여 주는 습관에 따라 주먹이 안 잡히거나
 *   엄지·검지가 붙어도 클릭이 안 나가는 일이 생겨요.
 * - ⚙ 설정의 **✋ 내 손 3초 맞춤**을 누르고 ①편 손 1초 → ②주먹 1초 → ③엄지·검지 붙이기 1초를
 *   보여 주면, 그 값의 평균을 재서 문턱에 개인 오프셋으로 반영해요.
 *
 * 계산 (기본값은 지금까지의 값 그대로 — 맞춤을 안 하면 아무 것도 바뀌지 않아요)
 *  · 주먹 접힘 = 편 손가락(≈0.97)과 주먹(≈0.55) 사이의 **42% 지점** → 두 자세의 중간보다 살짝
 *    편 쪽이라 살짝 쥔 주먹도 클릭이에요. 범위 0.58~0.84로 묶어 이상한 측정을 막아요.
 *  · 핀치 붙음 = 측정한 붙은 거리 × 1.55 + 0.05 (범위 0.16~0.34), 떨림은 ×1.6, 확실히 뗌은 ×2.2.
 *  · 편 손과 주먹의 차이가 0.12보다 작으면 "손을 더 크게 펴고 쥐어 달라"고 하고 기본값을 지켜요.
 */
final class HandCal {
    /** 아직 안 쟀어요 */
    static final float NONE = -1f;
    /** 편 손 / 주먹 / 핀치 거리 */
    float open = NONE, fist = NONE, pinch = NONE;
    /** 마지막으로 맞춘 시각 (ms) */
    long at = 0;

    boolean valid() {
        return open > 0.5f && fist > 0.05f && open - fist >= 0.12f && pinch > 0.01f && pinch < 0.60f;
    }

    void clear() { open = fist = pinch = NONE; at = 0; }

    float fistTight() {
        if (!valid()) return FistGate.CURL_TIGHT;
        float k = fist + (open - fist) * 0.42f;
        return clamp(k, 0.58f, 0.84f);
    }

    float fistLoose() { return Math.min(0.92f, fistTight() + 0.10f); }

    float pinchOn() {
        if (!valid()) return PinchGate.ON;
        return clamp(pinch * 1.55f + 0.05f, 0.16f, 0.34f);
    }

    float pinchOff() { return pinchOn() * 1.6f; }

    float pinchSure() { return Math.min(0.78f, pinchOn() * 2.2f); }

    /** SharedPreferences 에 넣을 한 줄: open,fist,pinch,at */
    String save() {
        return open + "," + fist + "," + pinch + "," + at;
    }

    static HandCal load(String s) {
        HandCal c = new HandCal();
        if (s == null || s.isEmpty()) return c;
        try {
            String[] p = s.split(",");
            if (p.length >= 3) { c.open = Float.parseFloat(p[0]); c.fist = Float.parseFloat(p[1]); c.pinch = Float.parseFloat(p[2]); }
            if (p.length >= 4) c.at = Long.parseLong(p[3]);
        } catch (Throwable ignored) { }
        if (!c.valid()) c.clear();
        return c;
    }

    private static float clamp(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }
}
