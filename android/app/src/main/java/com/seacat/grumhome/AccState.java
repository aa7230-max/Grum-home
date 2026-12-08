package com.seacat.grumhome;

/**
 * ♿ (v1.0.18) 접근성 연결 상태 — **'설정에 켜져 있음'과 '실제로 붙어 있음'은 달라요.**
 *
 * 실기기 제보: "구름 홈을 업데이트하면 손 시뮬레이션이 바로 적용되지 않고, 앱을 새로 받아야만
 * 되더라. 그냥 업데이트하면 접근성에서 계속 오류가 뜬다 — 이미 설정돼 있는데도 설정이 안 된
 * 것처럼 나온다."
 *
 * 왜 그런가요
 * - APK 를 덮어 설치하면 안드로이드는 `ENABLED_ACCESSIBILITY_SERVICES` 설정은 그대로 두지만,
 *   실행 중이던 접근성 서비스의 **바인딩을 끊어요**. 새 프로세스가 뜬 뒤 시스템이 다시 붙여 주지
 *   않으면(기기·상황에 따라 흔한 '좀비 바인딩') 설정 화면에는 **켜짐**으로 보이는데
 *   우리 쪽 인스턴스(`GrumAgentService.live`)는 **null** 이에요.
 * - 예전 코드는 `isOn()`(인스턴스) 하나만 보고 "접근성이 설정되지 않았어요"라고 안내했어요.
 *   → 설정은 켜져 있는데 켜라고만 하니 사용자는 더 헤매고, 손 시뮬레이션은 켜지는데
 *     화면을 누르는 일만 전부 실패했어요("설정은 켜져 있는데 클릭이 전혀 안 먹어요").
 *
 * 그래서 세 상태로 나눠요 (이 클래스는 순수 계산 — 시험 가능)
 *  · ON    : 설정 켜짐 + 실제로 붙음      → 그대로 써요
 *  · STALE : 설정 켜짐 + 붙지 않음        → 잠깐 기다려 보고(재바인딩), 안 되면 **껐다 켜기** 안내
 *  · OFF   : 설정 꺼짐                    → 접근성 설정 화면을 열어 켜 달라고 안내
 */
final class AccState {
    static final String ON = "on";
    static final String STALE = "stale";
    static final String OFF = "off";

    private AccState() { }

    /** 두 가지 사실만으로 상태를 정해요 */
    static String classify(boolean enabledInSettings, boolean connected) {
        if (connected) return ON;                       // 붙었으면 설정 값과 무관하게 쓸 수 있어요
        return enabledInSettings ? STALE : OFF;
    }

    static boolean canUse(String state) { return ON.equals(state); }

    /** 업데이트 직후처럼 '켜져 있는데 안 붙은' 상태 — 잠깐 기다려 볼 가치가 있어요 */
    static boolean waiting(String state) { return STALE.equals(state); }

    /** 사용자에게 보여 줄 한 줄 (설정 화면·토스트) */
    static String message(String state) {
        if (ON.equals(state)) return "연결됨 · 손으로 누르기가 켜져 있어요";
        if (STALE.equals(state)) return "설정은 켜져 있는데 연결이 끊겼어요 — 업데이트 뒤에 생기는 일이에요. 접근성에서 구름 홈을 껐다 켜 주세요";
        return "꺼져 있어요 — 접근성에서 「구름이 대신 눌러 주기」를 켜 주세요";
    }

    /** 켜기 버튼을 눌렀을 때 띄울 안내 */
    static String startRefusal(String state) {
        if (STALE.equals(state)) return "업데이트로 접근성 연결이 잠깐 끊겼어요 — 접근성에서 구름 홈을 한 번 껐다 켜 주세요";
        return "접근성에서 「구름이 대신 눌러 주기」를 켜 주세요";
    }
}
