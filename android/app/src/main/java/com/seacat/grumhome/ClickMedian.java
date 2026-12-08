package com.seacat.grumhome;

/**
 * 📊 (v1.0.16) 클릭 직전 3프레임 중앙값 좌표 — 클릭 순간의 1프레임 튐을 원천 차단.
 *
 * 왜 필요한가요
 * - 주먹을 쥐거나 엄지·검지를 붙이는 순간, 손가락이 말리며 랜드마크가 한 프레임 크게 튀어요.
 *   그 프레임의 좌표로 누르면 아이콘 옆을 눌러 버려요(주먹 클릭이 '안 맞는' 느낌의 큰 원인).
 * - 그래서 클릭을 확정할 때는 **최근 3프레임 커서 좌표의 중앙값(median)** 을 써요.
 *   가운데 값이라 한 프레임이 튀어도 결과가 흔들리지 않아요(평균은 튄 값에 끌려가요).
 * - 0.17초 전 자리로 잠그는 기존 방식(top-1)과 함께: 먼저 그 자리 근처로 잠그고,
 *   최종 좌표는 이 중앙값으로 다듬어요. 두 장치가 서로 다른 튐을 잡아요.
 */
final class ClickMedian {
    private final float[] xs = new float[3];
    private final float[] ys = new float[3];
    private int n = 0, at = 0;

    void reset() { n = 0; at = 0; }

    void push(float x, float y) {
        xs[at] = x; ys[at] = y;
        at = (at + 1) % 3;
        if (n < 3) n++;
    }

    int size() { return n; }

    /** 최근 n개(최대 3)의 중앙값. 하나도 없으면 null */
    float[] median() {
        if (n == 0) return null;
        float[] a = new float[n], b = new float[n];
        for (int i = 0; i < n; i++) { a[i] = xs[i]; b[i] = ys[i]; }
        java.util.Arrays.sort(a); java.util.Arrays.sort(b);
        return new float[]{a[n / 2], b[n / 2]};
    }

    /** 지금 자리와 중앙값을 섞어요: 중앙값이 있으면 그쪽으로 60% (너무 딱딱하지 않게) */
    float[] blend(float x, float y) {
        float[] m = median();
        if (m == null) return new float[]{x, y};
        return new float[]{x + (m[0] - x) * 0.60f, y + (m[1] - y) * 0.60f};
    }
}
