package com.seacat.grumhome;

/**
 * 🔄 (v1.0.17) 손이 옆으로 서는 '전환 구간' 감지 — ⚔️ 소드 월드의 edge 판정을 그대로 가져왔어요.
 *
 * 왜 필요한가요
 * - 손을 옆으로 돌리면 21점이 납작하게 뭉개져서 손가락이 겹쳐 보여요. 그 순간 펴짐·주먹 판정이
 *   한 프레임씩 튀어서, 손을 돌려 페이지를 넘기려다 주먹 클릭이 나가거나(오작동),
 *   반대로 돌리는 동안 주먹이 '펴짐'으로 읽혀 클릭이 씹혔어요.
 * - ⚔️ 소드 월드는 손바닥 법선(손목→검지MCP × 손목→새끼MCP)의 크기를 손 크기² 으로 나눈 값이
 *   0.34 아래면 '전환 구간'으로 보고, 그동안 손가락·손바닥/손등 판정을 **얼려** 직전 상태를 유지해요.
 *   덕분에 손을 돌리는 동안에도 모양이 깜빡이지 않아요.
 *
 * 여기서도 같은 값({@link #EDGE})을 써요. 다만 손을 아주 오래 옆으로 두면(주먹을 옆에서 쥐는 등)
 * 판정이 멈춰 버리므로 {@link #MAX_HOLD} 프레임(약 0.27초)까지만 얼려요.
 */
final class PalmTurn {
    /** 이 아래면 '손이 옆으로 섰다' (손 크기² 로 나눈 법선 크기) — 소드 월드와 같은 값 */
    static final float EDGE = 0.34f;
    /** 이 위로 올라와야 전환 구간을 벗어나요 (히스테리시스 — 경계에서 깜빡이지 않게) */
    static final float EXIT = 0.42f;
    /** 아무리 오래 돌아도 이 프레임(약 0.27초) 넘게 얼리지 않아요 */
    static final int MAX_HOLD = 8;

    private boolean turning = false;
    private boolean latch = false;   // 오래 얼린 뒤: 손이 전환 구간을 완전히 벗어날 때까지 다시 얼리지 않아요
    private int held = 0;

    void reset() { turning = false; latch = false; held = 0; }

    boolean turning() { return turning; }

    /** 지금까지 얼린 프레임 수 (시험·안내용) */
    int held() { return held; }

    /**
     * 손바닥 법선의 크기: |(검지MCP−손목) × (새끼MCP−손목)| ÷ |중지MCP−손목|²
     * · 손바닥이 카메라를 보면 0.4~0.6, 손이 옆으로 서면 0.0~0.2 로 떨어져요.
     * · 손 크기로 나누므로 손이 가깝든 멀든 같은 값이 나와요.
     */
    static float norm(float[] s) {
        float ax = s[5 * 3] - s[0], ay = s[5 * 3 + 1] - s[1];
        float bx = s[17 * 3] - s[0], by = s[17 * 3 + 1] - s[1];
        float cr = Math.abs(ax * by - ay * bx);
        float sx = s[9 * 3] - s[0], sy = s[9 * 3 + 1] - s[1];
        float s2 = Math.max(1e-6f, sx * sx + sy * sy);
        return cr / s2;
    }

    /** 이번 프레임 랜드마크(평활한 63칸)로 전환 구간인지 갱신해요 */
    boolean update(float[] s) {
        float n = norm(s);
        if (turning) {
            if (n >= EXIT) { turning = false; held = 0; }
            else if (++held >= MAX_HOLD) { turning = false; held = 0; latch = true; }   // 너무 오래 얼리지 않아요
        } else if (n < EDGE && !latch) {
            turning = true; held = 1;
        }
        if (latch && n >= EXIT) latch = false;   // 손이 돌아 나오면 다시 얼릴 수 있어요
        return turning;
    }
}
