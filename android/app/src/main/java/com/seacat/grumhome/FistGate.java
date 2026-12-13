package com.seacat.grumhome;

/**
 * ✊ 주먹 판정 (v1.0.14) — "손가락 끝이 손바닥 쪽으로 접혔나"만 봐요.
 *
 * 왜 바꿨나요
 * - v1.0.13 까지는 '펴짐'을 마디 비율(손끝이 PIP보다 손목에서 멀면 폄)로 봤어요. 그런데 손가락을
 *   **카메라 쪽으로 뻗으면** 원근 때문에 짧게 보여 주먹인데도 '편 것'으로 잡혔고, 그 순간
 *   ✌️(받아쓰기)·🤏(그랩)이 주먹을 가로채 **클릭이 안 나갔어요**. 반대로 손끝이 손바닥 안으로 말린
 *   진짜 주먹은 '편 손가락'으로 세어져 주먹 조건(open ≤ 1)을 못 넘겼어요.
 * - 이제는 **손가락 사슬 대비 손끝이 얼마나 가까운가**(=말린 정도)로 봐요:
 *     말림 = |MCP → TIP| ÷ (|MCP-PIP| + |PIP-DIP| + |DIP-TIP|)
 *   · 쭉 편 손가락 0.95~1.00 · 반쯤 굽힘 0.80 · 주먹 0.35~0.65
 *   손이 카메라 쪽으로 기울든, 손목을 비틀든, 손 크기가 달라지든 같은 비율이 나와요.
 * - 히스테리시스: 접힘 {@link #CURL_TIGHT}, 유지 {@link #CURL_LOOSE} — 경계에서 깜빡이지 않아요.
 * - 손가락을 프레임마다 0.55씩 섞어(EMA) 한 프레임 튐(그림자·가려짐)에 주먹이 흔들리지 않아요.
 *
 * 👍/👎(최근 앱·손 조작 끄기)와 겹치지 않게
 * - 엄지 제스처는 **엄지가 검지 뿌리에서 확실히 떨어져(0.60) 곧게 선(0.86)** 경우에만 인정해요.
 * - 주먹 위에 엄지가 감겼거나(index 옆에 얹힘) 살짝 튀어나온 모양은 엄지 제스처가 아니에요
 *   → **엄지 위치와 상관없이 주먹 클릭**이 나가요.
 */
final class FistGate {
    /** 이 아래면 '접힘' (주먹) — 쭉 편 손가락은 0.95~1.0, 가리키는 손가락은 0.97 이상이에요 */
    static final float CURL_TIGHT = 0.76f;   // (v1.0.24) 0.72 → 0.76: 주먹을 더 쉽게 알아봐요
    /** 한 번 접힌 손가락은 이만큼까지 유지 (히스테리시스) */
    static final float CURL_LOOSE = 0.86f;
    /** 엄지가 검지 뿌리에서 이만큼(손 크기 기준) 떨어져야 '엄지 제스처'예요 */
    static final float THUMB_GEST = 0.60f;
    /** 엄지 사슬 말림이 이보다 곧아야(0.86 이상) '엄지를 폈다' — 감긴 엄지는 0.6~0.8 */
    static final float THUMB_EXT = 0.86f;
    /** 엄지가 '폈다'고 보는 최소 거리 (손 조작 끄기의 엄지 판정에도 써요) */
    static final float THUMB_OUT = 0.38f;

    private final float[] curl = {Float.NaN, Float.NaN, Float.NaN, Float.NaN};   // 검지·중지·약지·소지
    private final boolean[] fold = new boolean[4];
    /** ✋ 내 손 3초 맞춤으로 바뀌는 개인 문턱 (기본값 = 위의 상수: 맞춤을 안 하면 그대로예요) */
    private float tight = CURL_TIGHT, loose = CURL_LOOSE;

    /** 개인화 문턱 (HandCal). 범위를 벗어난 값은 기본값으로 돌려요 */
    void setPersonal(float tightIn, float looseIn) {
        tight = (tightIn < 0.50f || tightIn > 0.90f) ? CURL_TIGHT : tightIn;
        loose = (looseIn <= tight || looseIn > 0.95f) ? Math.min(0.95f, tight + 0.10f) : looseIn;
    }

    float tight() { return tight; }
    float loose() { return loose; }

    void reset() {
        for (int i = 0; i < 4; i++) { curl[i] = Float.NaN; fold[i] = false; }
    }

    /** 이번 프레임 랜드마크(63칸, 평활한 값)로 접힘 상태를 갱신해요 */
    void update(float[] s) { update(s, 0.55f); }

    /** 🤙 (v1.0.17) 섞는 세기를 프레임 간격에 맞춰 넘길 수 있어요 (LandSmooth.alpha(0.55f, dtMs)) */
    void update(float[] s, float mix) {
        float m = mix < 0f ? 0f : (mix > 1f ? 1f : mix);
        for (int i = 0; i < 4; i++) {
            float r = curlOf(s, tipOf(i));
            curl[i] = Float.isNaN(curl[i]) ? r : curl[i] + (r - curl[i]) * m;
            fold[i] = curl[i] < (fold[i] ? loose : tight);
        }
    }

    /** 0 = 검지 · 1 = 중지 · 2 = 약지 · 3 = 소지 */
    private static int tipOf(int i) { return i == 0 ? 8 : i == 1 ? 12 : i == 2 ? 16 : 20; }

    /** 이 손가락이 손바닥 쪽으로 접혔나 */
    boolean folded(int i) { return fold[i]; }

    /** 말린 정도 (1 = 폄 · 0.35~0.65 = 주먹) */
    float curlOf(int i) { return Float.isNaN(curl[i]) ? 1f : curl[i]; }

    /**
     * 주먹의 뼈대: 검지·중지가 손바닥 쪽으로 접히고, 약지나 소지 중 하나도 함께 접힘.
     * · 약지는 랜드마크가 가장 흔들리는 손가락이라 '셋 다'를 고집하면 진짜 주먹도 놓쳐요.
     * · 반대로 검지·중지가 접혀 있는데 약지·소지가 둘 다 펴져 있으면 주먹이 아니에요(가리키기·집기).
     */
    boolean fistCore() { return fold[0] && fold[1] && (fold[2] || fold[3]); }

    /**
     * 손가락 하나의 말림 비율: |MCP→TIP| ÷ 사슬 길이(MCP→PIP→DIP→TIP).
     * 손 방향·카메라 원근·손 크기와 무관한 값이에요.
     */
    static float curlOf(float[] s, int tip) {
        int mcp = tip - 3, pip = tip - 2, dip = tip - 1;
        float chain = d3(s, mcp, pip) + d3(s, pip, dip) + d3(s, dip, tip);
        return d3(s, mcp, tip) / Math.max(1e-4f, chain);
    }

    /** 엄지 말림 비율 (엄지 #2→#3→#4). 곧게 펴면 0.95 이상, 손가락 위로 감기면 0.6~0.8 */
    static float thumbCurl(float[] s) {
        float chain = d3(s, 2, 3) + d3(s, 3, 4);
        return d3(s, 2, 4) / Math.max(1e-4f, chain);
    }

    /** 엄지가 손가락에서 떨어져 있는가 (손 크기 기준) */
    static boolean thumbOut(float[] s) {
        return d3(s, 4, 5) / Math.max(1e-4f, d3(s, 0, 9)) > THUMB_OUT;
    }

    /**
     * 👍/👎 로 볼 만한 '확실한 엄지'인가: 검지 뿌리에서 충분히 떨어지고(0.60) 사슬이 곧게(0.86) 섰을 때.
     * 주먹 위에 감긴 엄지는 여기서 걸러져 주먹 클릭을 막지 않아요.
     */
    static boolean thumbGesture(float[] s) {
        float size = Math.max(1e-4f, d3(s, 0, 9));
        return d3(s, 4, 5) / size > THUMB_GEST && thumbCurl(s) > THUMB_EXT;
    }

    private static float d3(float[] s, int i, int j) {
        float dx = s[i * 3] - s[j * 3], dy = s[i * 3 + 1] - s[j * 3 + 1], dz = s[i * 3 + 2] - s[j * 3 + 2];
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
