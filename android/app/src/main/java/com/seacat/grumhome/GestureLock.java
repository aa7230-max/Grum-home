package com.seacat.grumhome;

/**
 * 🛡️ (v1.0.16) 제스처 충돌 방지 상태 머신 — 한 번에 하나의 제스처만, 끝나면 0.25초 쿨다운.
 *
 * 왜 필요한가요
 * - 손 제스처가 늘어나면서 서로 겹치는 순간이 생겼어요:
 *     · 주먹을 쥐며 엄지가 아래로 → 주먹 클릭 + 👎(손 조작 끄기)가 같이
 *     · 핀치로 끌다가 손을 펴며 검지로 원 → 끌기 + 블랙홀 원이 같이
 *     · 두 손 줌 도중 한 손이 사라져 핀치 클릭이 튀는 일
 * - 그래서 **하나의 상태**만 활성화되고, 그 상태가 끝난 뒤 0.25초 동안은 다른 제스처가 시작되지
 *   않게 했어요. 이미 진행 중인 동작은 끝까지 유지돼요(끌던 것을 뺏지 않아요).
 *
 * 상태: NONE · DRAG(핀치 끌기) · ZOOM(양손) · JOG(공중 조그) · FIST(주먹 클릭/보내기) · VOICE(🤙·✌️) · PINKY(🖕 다음 장)
 *  · 우선순위: 진행 중 > 새 요청. 같은 상태 재요청은 언제나 허용(계속 이어 가기).
 *  · 쿨다운은 '방금 끝난 상태'에만 걸려요: 드래그 직후 주먹은 0.25초 뒤에.
 */
final class GestureLock {
    static final int NONE = 0, DRAG = 1, ZOOM = 2, JOG = 3, FIST = 4, VOICE = 5, PINKY = 6;
    /** 한 제스처가 끝난 뒤 다른 제스처를 막는 시간 */
    static final long COOLDOWN_MS = 250;

    private int owner = NONE;
    private long ownerAt = 0;
    private int lastOwner = NONE;
    private long endedAt = 0;

    void reset() { owner = NONE; ownerAt = 0; lastOwner = NONE; endedAt = 0; }

    int owner() { return owner; }
    int lastOwner() { return lastOwner; }

    /** 지금 이 상태를 쓸 수 있나 (같은 상태면 언제나 true) */
    boolean can(int want, long now) {
        if (want == NONE) return true;
        if (owner == want) return true;
        if (owner != NONE) return false;
        if (lastOwner != NONE && now - endedAt < COOLDOWN_MS) return false;
        return true;
    }

    /** 상태를 잡아요. 잡히면 true */
    boolean acquire(int want, long now) {
        if (!can(want, now)) return false;
        if (owner == NONE && want != NONE) { owner = want; ownerAt = now; }
        return owner == want;
    }

    /** 진행 중인 상태를 끝내요 (다른 상태가 소유하고 있으면 무시) */
    void release(int state, long now) {
        if (owner != state) return;
        owner = NONE; lastOwner = state; endedAt = now;
    }

    /** 손을 놓쳤거나 조작을 끌 때: 전부 풀어요(쿨다운도 없애요) */
    void clear() { owner = NONE; lastOwner = NONE; endedAt = 0; ownerAt = 0; }

    /** 쿨다운 중인가 (안내 문구·시험용) */
    boolean cooling(long now) { return owner == NONE && lastOwner != NONE && now - endedAt < COOLDOWN_MS; }
}
