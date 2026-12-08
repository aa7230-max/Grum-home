package com.seacat.grumhome;

/**
 * 🖕 (v1.0.18) 새끼손가락만 세우면 = 다음 장.
 *
 * 왜 바꿨나요
 * - 예전에는 손을 좌우로 **휘젓기만 해도** 페이지가 넘어가서(화면의 20% 이동, 0.38초 창),
 *   손이 조금만 옆으로 흔들려도 화면이 휙휙 넘어갔어요. 그래서 "양옆을 쓰기가 어렵다"는 제보.
 * - 이제 좌우 넘김은 ① 엄지+검지로 **잡아끌기** ② **새끼손가락만 세우기** 두 가지예요.
 *
 * 새끼손가락 판정은 HandSwipe 가 해요(다른 네 손가락이 접히고 엄지도 감춰진 자세).
 * 이 클래스는 **시간·쿨다운·재장전**만 맡아요 — 같은 자세를 들고 있어도 한 번만 넘어가고,
 * 자세를 풀었다가 다시 세워야 다음 장으로 넘어가요. 순수 계산이라 시험할 수 있어요.
 */
final class PinkyGate {
    /** 이만큼 유지하면 다음 장 (0.38초 — 오래 들고 있어도 답답하지 않게) */
    static final long HOLD_MS = 380L;
    /** 자세를 확실히 되풀었다고 볼 때까지 이만큼은 다시 발동하지 않아요 */
    static final long COOLDOWN_MS = 1300L;
    /** 이만큼 연속으로 보여야 후보 (첫 프레임 오인 차단) */
    static final int STABLE_FRAMES = 3;

    private int frames = 0;
    private long since = 0, lastAt = 0;
    private boolean armed = true;

    void reset() { frames = 0; since = 0; armed = true; }

    /** 발동 뒤에도 계속 들고 있으면 다시 장전되지 않아요 (자세를 풀어야 다음 번) */
    boolean armed() { return armed; }

    /**
     * @param pinkyOnly 새끼만 펴고 나머지는 접힌 자세인가 (엄지도 접힘)
     * @param usable    클릭·끌기·다른 제스처 중이 아닌가
     * @param now       지금(ms)
     * @return 이번 프레임에 '다음 장'이면 true (한 번만)
     */
    boolean feed(boolean pinkyOnly, boolean usable, long now) {
        if (!pinkyOnly || !usable) {
            if (frames > 0) frames = 0;
            if (since != 0) since = 0;
            if (!armed && now - lastAt >= COOLDOWN_MS) armed = true;
            return false;
        }
        if (frames == 0) since = now;
        if (frames < 99) frames++;
        if (!armed) return false;
        if (frames < STABLE_FRAMES) return false;
        if (now - since < HOLD_MS) return false;
        armed = false;
        lastAt = now;
        frames = 0;
        since = 0;
        return true;
    }

    /** 다음 장까지 얼마나 왔나 (0~1 · 배지에 보여 줘요) */
    float progress(long now, boolean pinkyOnly) {
        if (!pinkyOnly || since == 0 || !armed) return 0f;
        float k = (now - since) / (float) HOLD_MS;
        return k < 0 ? 0f : (k > 1f ? 1f : k);
    }
}
