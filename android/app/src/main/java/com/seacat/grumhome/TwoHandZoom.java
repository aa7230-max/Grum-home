package com.seacat.grumhome;

/**
 * 🔍 (v1.0.16) 양손 핀치 줌 — 두 손을 모두 비추고 양손 엄지·검지를 집은 채 벌리면 확대, 오므리면 축소.
 *
 * 왜 필요한가요
 * - 사진·지도·웹툰을 볼 때 손가락 두 개로 확대하는 것이 자연스러운데, 한 손 커서로는 두 손가락
 *   제스처를 만들 수 없어요. 두 손이 **동시에** 잡히면 양손 사이 거리를 재서 2핑거 핀치를 주입해요.
 * - 두 손이 다 보일 때만 동작해요 → 한 손으로 그리는 블랙홀 원(홈 화면)과 섞이지 않아요.
 * - 거리 변화 문턱(손 크기의 4.5%)마다 한 걸음씩. 한 걸음마다 0.28초 쉬어요(너무 빠른 연속 줌 방지).
 * - 양손이 0.3초 넘게 안 보이거나 한 손이 사라지면 기준 거리를 새로 잡아요(갑자기 확대되지 않게).
 */
final class TwoHandZoom {
    /** 한 걸음으로 보는 거리 변화 (양손 거리 ÷ 화면 대각선) */
    static final float STEP = 0.028f;
    /** 걸음 사이 최소 간격 (ms) */
    static final long GAP_MS = 280;
    /** 이만큼 지나도 두 손이 계속 보이지 않으면 기준을 놓아요 */
    static final long STALE_MS = 300;

    private float base = Float.NaN;
    private long lastStep = -GAP_MS, lastSeen = 0;
    private int dir = 0;

    void reset() { base = Float.NaN; lastStep = -GAP_MS; lastSeen = 0; dir = 0; }

    boolean armed() { return !Float.isNaN(base); }

    /**
     * @param dist 두 손(손바닥 중심) 사이 거리 — 화면 대각선으로 나눈 값
     * @param two  두 손이 모두 보이는가
     * @return +1 = 확대(핀치 아웃), -1 = 축소(핀치 인), 0 = 없음
     */
    int feed(float dist, boolean two, long now) {
        if (!two) {
            if (now - lastSeen > STALE_MS) base = Float.NaN;
            return 0;
        }
        lastSeen = now;
        if (Float.isNaN(base)) { base = dist; return 0; }
        base += (dist - base) * 0.35f;          // 기준도 천천히 따라가요
        float d = dist - base;
        if (Math.abs(d) < STEP || now - lastStep < GAP_MS) return 0;
        lastStep = now;
        dir = d > 0 ? 1 : -1;
        base = dist;                            // 한 걸음 뒤 기준을 새로
        return dir;
    }

    int dir() { return dir; }
}
