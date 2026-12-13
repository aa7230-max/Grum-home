package com.seacat.grumhome;

/**
 * 🎙 (v1.0.19) 음성 제스처 문턱 — ✌️ 브이(받아쓰기) · 🤙 전화 모양(음성 입력).
 *
 * 왜 다시 만들었나요 (실기기 제보)
 * - "초점이 밑에 바에서 클릭이 안 돼 **입력칸이 없다는 알림만** 뜨고 …"
 *   하단 독을 겨냥해 엄지·검지를 붙이면(핀치) 검지가 살짝 굽은 채 '편 것'으로 세어지고,
 *   중지는 펴져 있고 약지·소지는 접혀 있어서 **✌️ 브이가 되는** 경우가 많았어요.
 *   그 순간 받아쓰기가 발동해 클릭 처리를 통째로 가로챘고(브이 경로는 그 프레임을 바로 끝냈어요),
 *   입력칸이 없으니 "받아쓸 입력창이 없어요" 알림만 떴어요. → **클릭이 전혀 안 됨**.
 * - 🤙 판정도 '약지가 접힌 것도 아닌 것도 아닌 애매한 구간'에서만 참이 되는 조건이라,
 *   손이 흔들리면 엉뚱하게 발동했어요.
 *
 * 이제는 이렇게 봐요
 * - **입력칸이 없으면 아예 받지 않아요**: 커서가 놓인 앱에 글자를 넣을 칸(포커스)이 없으면
 *   음성 제스처는 후보에서 빠져요. 클릭 의도(핀치·주먹·끌기)가 있으면 그것도 즉시 빠져요.
 * - **모양을 '확실히' 요구해요**: 손가락 말림 비율({@link #curl})로
 *   ✌️ = 검지·중지 0.93 이상, 약지·소지 0.72 미만 / 🤙 = 소지 0.93 이상, 검지·중지·약지 0.68 미만,
 *   엄지 곧음 0.92 이상·손가락에서 0.60 이상 떨어짐.
 *   핀치(검지가 굽음 0.8~0.9)나 편안히 편 손(약지·소지가 살짝 펴짐)은 절대 통과하지 못해요.
 * - **오래·꾸준히** 들고 있어야 해요: ✌️ 0.20초 · 🤙 0.48초. 그 사이에 클릭 의도가 생기면 보류를 버려요.
 * - 화면 맨 아래(독 띠)에서는 포커스가 없으면 받지 않아요 — 독 클릭과 절대 겹치지 않게.
 */
final class VoiceGate {
    /** ✌️ 유지 시간 */
    static final long V_HOLD_MS = 160L;   // (v1.0.24) 200 → 160ms
    /** 🤙 유지 시간 (전화 모양은 오래 잡기 쉬워서 더 길게) */
    static final long SHAKA_HOLD_MS = 480L;
    /** 발동 뒤 같은 자세를 들고 있는 동안은 '음성 모드'로 두고 커서·클릭을 쉬어요 */
    static final long MODE_GRACE_MS = 260L;
    /** 발동 뒤 재장전까지 (한 자세로 두 번 나가지 않게) */
    static final long COOLDOWN_MS = 900L;
    /** 화면 이 아래(독 띠)에서는 포커스가 없으면 음성 제스처를 받지 않아요 */
    static final float DOCK_BAND_Y = 0.88f;

    // 손가락 말림 비율: 1 = 쭉 폄 · 0.35~0.65 = 주먹
    static final float EXT = 0.93f;
    static final float FOLD = 0.72f;
    static final float FOLD_TIGHT = 0.68f;
    static final float THUMB_STRAIGHT = 0.92f;
    static final float THUMB_AWAY = 0.60f;
    /** ✌️ 두 손가락 끝이 이만큼은 벌어져야 해요 (손바닥 크기 기준) */
    static final float V_SEP = 0.30f;

    public static final int NONE = 0, V = 1, SHAKA = 2;

    private long vSince = 0, sSince = 0, lastFire = 0, modeUntil = 0;
    private boolean armed = true;

    void reset() {
        vSince = 0; sSince = 0; lastFire = 0; modeUntil = 0; armed = true;
    }

    /** 지금 이 자세를 들고 있어서 음성 모드(커서·클릭 쉼)인가 */
    boolean mode(long now) { return now < modeUntil; }

    /**
     * 한 프레임 판정.
     *
     * @param s       평활한 63칸 랜드마크
     * @param allow   받아도 되는 상황인가 (입력칸 포커스가 있고 · 클릭 의도가 없고 · 독 띠가 아님)
     * @return {@link #V} · {@link #SHAKA} · {@link #NONE}
     */
    int tick(float[] s, boolean allow, long now) {
        if (lastFire != 0 && now - lastFire < COOLDOWN_MS) {
            // 발동 직후: 같은 자세를 들고 있으면 모드를 이어 가고, 풀면 재장전해요
            boolean holding = vPose(s) || shakaPose(s);
            if (holding && allow) modeUntil = now + MODE_GRACE_MS;
            else if (!holding) armed = true;
            return NONE;
        }
        if (!armed) {
            if (!vPose(s) && !shakaPose(s)) armed = true;
            return NONE;
        }
        if (!allow) { vSince = 0; sSince = 0; return NONE; }

        if (vPose(s)) {
            if (vSince == 0) vSince = now;
            if (now - vSince >= V_HOLD_MS) { fire(now); return V; }
        } else vSince = 0;

        if (shakaPose(s)) {
            if (sSince == 0) sSince = now;
            if (now - sSince >= SHAKA_HOLD_MS) { fire(now); return SHAKA; }
        } else sSince = 0;
        return NONE;
    }

    private void fire(long now) {
        armed = false; lastFire = now; modeUntil = now + MODE_GRACE_MS;
        vSince = 0; sSince = 0;
    }

    /* ───────── 손 모양 (말림 비율) ───────── */

    /** 손가락 하나의 말림 비율 (1 = 폄) */
    static float curl(float[] s, int tip) { return FistGate.curlOf(s, tip); }

    private static float d3(float[] s, int i, int j) {
        float dx = s[i * 3] - s[j * 3], dy = s[i * 3 + 1] - s[j * 3 + 1], dz = s[i * 3 + 2] - s[j * 3 + 2];
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static float palm(float[] s) { return Math.max(1e-4f, d3(s, 0, 9)); }

    /** ✌️ 브이: 검지·중지가 확실히 서고 약지·소지가 확실히 접힘 + 두 손끝이 벌어짐 */
    static boolean vPose(float[] s) {
        return curl(s, 8) >= EXT && curl(s, 12) >= EXT
                && curl(s, 16) < FOLD && curl(s, 20) < FOLD
                && d3(s, 8, 12) / palm(s) > V_SEP;
    }

    /** 🤙 전화 모양: 소지만 확실히 서고 검지·중지·약지가 확실히 접힘 + 엄지가 곧게 벌어짐 */
    static boolean shakaPose(float[] s) {
        return curl(s, 20) >= EXT
                && curl(s, 8) < FOLD_TIGHT && curl(s, 12) < FOLD_TIGHT && curl(s, 16) < FOLD_TIGHT
                && FistGate.thumbCurl(s) >= THUMB_STRAIGHT
                && d3(s, 4, 5) / palm(s) > THUMB_AWAY;
    }

    /** 🤟 엄지·검지·소지를 펴고 중지·약지를 접음 (손 조작 끄기) — 확실할 때만 */
    static boolean ilyPose(float[] s) {
        return curl(s, 8) >= EXT && curl(s, 20) >= EXT
                && curl(s, 12) < FOLD_TIGHT && curl(s, 16) < FOLD_TIGHT;
    }

    /** 🖕 중지만 확실히 폄 · 나머지 접힘 (손 조작 끄기 · 예전 손버릇) */
    static boolean midPose(float[] s) {
        return curl(s, 12) >= EXT
                && curl(s, 8) < FOLD && curl(s, 16) < FOLD && curl(s, 20) < FOLD;
    }

    /** 🖕 새끼손가락만 확실히 폄 · 나머지 접힘 · 엄지 감춤 (다음 장) */
    static boolean pinkyPose(float[] s) {
        return curl(s, 20) >= EXT
                && curl(s, 8) < FOLD_TIGHT && curl(s, 12) < FOLD_TIGHT && curl(s, 16) < FOLD_TIGHT
                && FistGate.thumbCurl(s) < THUMB_STRAIGHT;
    }
}
