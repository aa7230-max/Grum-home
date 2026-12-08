package com.seacat.grumhome;

/**
 * ⚡ (v1.0.16) GPU → CPU 자동 안전 폴백 & 와치독.
 *
 * 왜 필요한가요
 * - 손 인식을 GPU로 돌리면 발열이 적고 빠르지만, 기기·드라이버에 따라 초기화가 실패하거나
 *   중간에 결과가 끊기는(프레임 드랍·타임아웃) 일이 있어요. 그때 앱이 멈추면 손 조작이 통째로
 *   먹통이 돼요(예전에 '먹통'으로 보였던 증상).
 * - 그래서 ①처음엔 GPU로 시도하고 실패하면 **즉시 CPU로 다시 만들어요**.
 *   ②도중에도 연속 실패·느린 프레임이 감지되면 CPU로 내려가요(한 번 내려가면 그 세션 동안 유지).
 *   ③400ms 넘게 결과가 없으면(루프가 멈춘 것) 재초기화를 요청해요 — 와치독.
 * - 판단은 시간(ms)만 보는 순수 계산이라 시험으로 확인할 수 있어요.
 */
final class GpuWatchdog {
    /** 결과가 이만큼 없으면 '멈춘 것'으로 보고 재초기화 */
    static final long STALL_MS = 400;
    /** 연속 실패가 이만큼이면 CPU로 내려가요 */
    static final int MAX_FAILS = 3;
    /** 한 프레임 추론이 이만큼 넘게 걸리면 느린 프레임 */
    static final long SLOW_MS = 90;
    /** 느린 프레임이 연속 이만큼이면 CPU로 내려가요 */
    static final int MAX_SLOW = 8;

    private boolean gpu = true;
    private int fails = 0, slows = 0;
    private long lastOk = 0, lastReinit = 0;
    private int reinits = 0;
    private boolean fallback = false;

    /** GPU를 시도할지 (세션 시작) */
    void begin(boolean wantGpu, long now) {
        gpu = wantGpu; fails = 0; slows = 0; lastOk = now; reinits = 0; fallback = false;
        // 처음엔 '마지막 재초기화'를 아주 옛날로 두어, 첫 멈춤도 바로 잡게 해요
        lastReinit = now - STALL_MS * 3 - 1;
    }

    boolean gpu() { return gpu; }
    boolean fellBack() { return fallback; }
    int reinits() { return reinits; }

    /** 매 프레임 성공: 경과 시간(ms)까지 알려 주면 느린 프레임을 셉니다 */
    void ok(long now, long tookMs) {
        lastOk = now;
        fails = 0;
        if (tookMs > SLOW_MS) slows++; else if (slows > 0) slows--;
        if (gpu && slows >= MAX_SLOW) { gpu = false; fallback = true; slows = 0; }
    }

    /** 예외·실패 한 번 */
    void fail(long now) {
        fails++;
        if (gpu && fails >= MAX_FAILS) { gpu = false; fallback = true; fails = 0; }
    }

    /** 루프가 멈췄나 (재초기화가 필요한가) — 필요하면 true 를 한 번만 돌려줘요 */
    boolean stalled(long now) {
        if (now - lastOk < STALL_MS) return false;
        if (now - lastReinit < STALL_MS * 3) return false;   // 너무 자주 재초기화하지 않아요
        lastReinit = now; lastOk = now; reinits++;
        return true;
    }

    /** 초기화를 새로 할 때 (와치독이 재초기화를 시킨 뒤) */
    void touch(long now) { lastOk = now; fails = 0; slows = 0; }
}
