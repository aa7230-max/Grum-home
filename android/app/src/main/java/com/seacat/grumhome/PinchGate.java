package com.seacat.grumhome;

/**
 * 🤏 엄지-검지 접촉(핀치) 판정 — MediaPipe 손 랜드마크 21개의 3D 기하로 봐요.
 *
 * 왜 이렇게 바꿨나요 (v1.0.11)
 * - 예전엔 손목~중지뿌리 거리로만 나누고 2D 위주로 봐서, 손이 카메라 쪽으로 기울거나
 *   손등이 비스듬해지면 엄지·검지가 붙어 있어도 거리가 부풀어 '안 붙은 것'으로 보였어요.
 *   (반대로 손이 멀어지면 문턱이 상대적으로 좁아져 헛클릭이 났어요)
 * - 이제 **손바닥 크기**로 나눈 **3D 거리**를 봐요:
 *     palm = 0.62 × (손목 #0 → 중지 뿌리 #9) + 0.38 × (검지 뿌리 #5 → 소지 뿌리 #17)
 *     d    = |엄지 끝 #4 − 검지 끝 #8| / palm   (z는 0.55만 반영해 깊이 잡음을 덜어요)
 *   손이 가까워지고 멀어져도, 손목을 비틀어도 문턱이 같은 '손 기준' 거리로 유지돼요.
 * - **이중 문턱(히스테리시스)**: 붙는 문턱(ON)보다 떼는 문턱(OFF)을 넓게 두어, 손끝이 미세하게
 *   떨려도 접촉이 깜빡이지 않아요. 확실히 벌어지면(SURE) 두 프레임을 기다리지 않고 바로 풀어요.
 * - **이동 평균**: 거리 값과 손바닥 크기를 프레임마다 조금씩 섞어(EMA), 한 프레임 튐이
 *   헛클릭·헛해제로 이어지지 않아요. 단, 진짜 접촉은 두 프레임(약 0.07초) 안에 잡혀요.
 */
final class PinchGate {
    /** 깊이(z) 반영 비율: 0.55 — 손을 기울여도 접촉이 유지되고, z 잡음은 덜 들어와요 */
    static final float Z_W = 0.55f;
    /** 붙는 문턱 (손바닥 크기 기준) */
    static final float ON = 0.25f;
    /** 떼는 문턱: ON보다 넓게 두어 히스테리시스를 만들어요 */
    static final float OFF = 0.40f;
    /** 이만큼 벌어지면 두 프레임 안 기다리고 바로 뗀 것 */
    static final float SURE = 0.55f;
    /** 접촉이 가까워졌다고 보고 커서를 잠그기 시작하는 거리 */
    static final float APPROACH = 0.55f;
    /** 붙였던 거리의 이 배수… (지금은 OFF 이중 문턱만으로 판단해요) */
    /** 거리·손바닥 스무딩 계수: 가까워질 때는 빠르게(접촉을 놓치지 않게), 멀어질 때는 천천히 */
    static final float SMOOTH_IN = 0.75f, SMOOTH_OUT = 0.55f, PALM_SMOOTH = 0.18f;

    private float palm = Float.NaN;
    private float dS = Float.NaN;
    private float dRaw = Float.NaN;
    private int parkFrames = 0;
    private boolean on = false;
    private boolean justOn = false, justOff = false;
    private int relFrames = 0;

    /** 손을 놓쳤거나 카메라가 바뀌면 처음부터 */
    void reset() {
        palm = Float.NaN; dS = Float.NaN; dRaw = Float.NaN; parkFrames = 0;
        on = false; justOn = false; justOff = false; relFrames = 0;
    }

    float palm() { return Float.isNaN(palm) ? 1e-4f : palm; }
    float dist() { return Float.isNaN(dS) ? 1f : dS; }
    boolean isOn() { return on; }
    boolean justOn() { return justOn; }
    boolean justOff() { return justOff; }
    /** 접촉이 가까워지는 중 (커서를 잠글 때) */
    boolean isNear() { return dist() < APPROACH; }

    /**
     * 한 프레임 갱신. pts는 21개 랜드마크를 x,y,z 순서로 편 것(길이 63).
     * 돌려주는 값 = 이번 프레임 접촉 상태.
     */
    boolean update(float[] pts, long now) {
        justOn = false; justOff = false;
        palm = palmOf(pts);
        dRaw = pair(pts, 4, 8, palm);
        if (Float.isNaN(dS)) dS = dRaw;
        else dS += (dRaw - dS) * (dRaw < dS ? SMOOTH_IN : SMOOTH_OUT);

        if (!on) {
            relFrames = 0;
            // 손끝이 가까워지면 평균이 문턱을 넘는 두 프레임(약 0.07초) 안에 붙어요.
            //   한 프레임만 스치는 잡음(그림자·가려짐)에는 반응하지 않아요.
            // 평균(dS)과 이번 프레임 실제 거리(dRaw)가 모두 문턱 아래로 두 프레임(약 0.07초) 이어져야 붙어요.
            //   단단히 붙은 접촉(문턱의 절반 아래)은 이 프레임에서 바로 인정해요.
            //   → 한 프레임 스침(그림자·순간 가려짐)이나 문턱 언저리의 잡음으로는 클릭이 새지 않아요.
            boolean near = dS < ON && dRaw < ON;
            if (near) parkFrames++; else parkFrames = 0;
            if (near && (parkFrames >= 2 || dRaw < ON * 0.50f)) {
                on = true; justOn = true; relFrames = 0;
            }
        } else {
            // 떼는 문턱(OFF)은 붙는 문턱(ON)보다 넓어요: 손끝이 조금 떨려도 접촉이 깜빡이지 않아요.
            //   확실히 벌리면(SURE) 두 프레임을 기다리지 않고 바로 풀어요.
            boolean hold = dS < OFF;
            if (hold) relFrames = 0; else relFrames++;
            if (dS > SURE || (!hold && relFrames >= 2)) {
                on = false; justOff = true; relFrames = 0; parkFrames = 0;
            }
        }
        return on;
    }

    /** 손바닥 크기(0~1 정규 좌표): 손목~중지 뿌리 길이 위주, 손바닥 폭을 보조로 */
    private float palmOf(float[] p) {
        float a = dist3(p, 0, 9);
        float b = dist3(p, 5, 17);
        float raw = 0.62f * a + 0.38f * b;
        if (raw < 0.015f) raw = 0.015f; else if (raw > 0.90f) raw = 0.90f;
        if (Float.isNaN(palm)) palm = raw;
        else palm += (raw - palm) * PALM_SMOOTH;
        return palm;
    }

    /** 두 점의 '손 기준' 3D 거리 (z는 Z_W만큼) */
    static float pair(float[] p, int i, int j, float palm) {
        float dx = p[i * 3] - p[j * 3];
        float dy = p[i * 3 + 1] - p[j * 3 + 1];
        float dz = (p[i * 3 + 2] - p[j * 3 + 2]) * Z_W;
        float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        return d / Math.max(1e-4f, palm);
    }

    static float dist3(float[] p, int i, int j) {
        float dx = p[i * 3] - p[j * 3];
        float dy = p[i * 3 + 1] - p[j * 3 + 1];
        float dz = p[i * 3 + 2] - p[j * 3 + 2];
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
