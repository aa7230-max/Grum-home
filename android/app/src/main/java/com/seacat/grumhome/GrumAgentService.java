package com.seacat.grumhome;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 👆 화면을 대신 눌러 주기: 서버(/v1/agent/actions/next)에 쌓인 '행동 지시'를 가져와 화면에서 실행해요.
 *
 * 이 서비스는 주인이 폰 설정의 "접근성"에서 직접 켜야만 동작해요. 앱 안의 스위치(agent_on)도 함께 켜져 있어야 하고,
 * 둘 중 하나라도 꺼지면 다음 스텝에서 즉시 멈춰요.
 *
 * 지키는 것
 *  - 좌표를 찍어 누르지 않아요. 화면 노드의 글자·ID·설명으로 찾아서 눌러요.
 *  - 결제·송금·현금인출·비밀번호 칸이 보이면 그 스텝을 하지 않고 즉시 멈춰 서버에 알려요(주인 확인 요청).
 *  - 한 번에 최대 12스텝, 한 번의 실행은 3분까지. 그 뒤에는 스스로 멈춰요.
 *  - 실행 전/후 화면 요약을 서버로 보내 기록해요(긴 숫자·이메일은 서버가 한 번 더 가려요).
 *  - 주인이 접근성 서비스를 끄면 시스템이 onDestroy 를 불러요. 그때는 바로 멈춰요.
 *
 * 포그라운드 서비스 표기는 필요 없어요: 접근성 서비스는 시스템이 붙잡는 서비스라서
 * 앱 화면이 백그라운드에 있어도(프로세스가 살아 있는 한) 계속 동작해요. Android 의 foregroundServiceType 은
 * startService 로 띄우는 서비스에 붙는 것이라 여기에는 해당하지 않아요. (그래서 매니페스트에 FGS 를 추가하지 않았어요)
 */
public class GrumAgentService extends AccessibilityService {

    static final String PREFS = "grum_overlay";
    static final String KEY_ON = "agent_on";          // 앱 안 스위치(주인이 앱에서 끄면 즉시 멈춤)
    static final String KEY_LAST = "agent_last";      // 마지막 실행 결과(앱이 보여 줌)
    static final String KEY_STOP = "agent_stop";      // 1이면 지금 실행을 멈춰요
    public static final int MAX_STEPS = 12;           // 서버(src/agentbridge.js)와 같은 값
    private static final long POLL_MS = 20000L;       // 지시 확인 주기
    private static final long POLL_SLOW_MS = 120000L; // 한참 조용하면 느리게(배터리)
    private static final int EMPTY_SLOW_AFTER = 15;   // 빈 확인 15번 뒤부터 느리게
    private static final long RUN_LIMIT_MS = 3 * 60000L;
    private static final long STEP_GAP_MS = 700L;     // 화면이 바뀔 시간을 줌
    private static final int SUMMARY_NODES = 60;      // 화면 요약에 모으는 노드 수
    private static final int SUMMARY_CHARS = 500;

    // 결제·송금·비밀번호로 보이는 낱말. 서버(/v1/agent/config)와 같은 목록을 여기에도 둬요(이중 점검).
    private static final String[] BLOCK = {
        "결제", "구매하기", "주문하기", "송금", "이체", "현금인출", "출금", "자동이체",
        "비밀번호", "암호", "카드번호", "cvc", "유효기간", "인증번호", "otp",
        "간편결제", "페이", "pay", "payment", "transfer", "password", "계좌번호", "대출",
    };

    private static volatile GrumAgentService live;    // 앱(플러그인)이 "지금 한 번 확인해"라고 두드릴 때 씀
    private static volatile long connectedAt = 0;     // ♿ (v1.0.18) 마지막으로 시스템이 붙여 준 시각
    private static volatile boolean pokeWanted = false;

    // ✋ 손 조작 보호(v10): 주인이 화면을 직접 만지는 동안은 손 카메라 클릭·입력이 끼어들지 않게 잠깐 쉬어요.
    //   · lastUserTouchAt = 주인이 손가락으로 만졌거나 키보드를 쳤을 때 (접근성 이벤트로만 봐요)
    //   · injectBusyUntil = 우리가 주입한 제스처가 화면에 닿는 동안 (그 사이 이벤트는 '주인 터치'가 아니에요)
    private static volatile long lastUserTouchAt = 0;
    private static volatile long injectBusyUntil = 0;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private volatile boolean busy = false;
    private volatile boolean destroyed = false;
    private int emptyPolls = 0;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (destroyed) return;
            boolean go = false;
            synchronized (GrumAgentService.this) {
                if (!busy) { busy = true; go = true; }
            }
            if (go) {
                io.execute(new Runnable() { @Override public void run() {
                    try { runOnce(); } catch (Exception e) { note("확인 실패: " + e.getMessage()); }
                    finally { synchronized (GrumAgentService.this) { busy = false; } }
                } });
            }
            handler.postDelayed(this, emptyPolls >= EMPTY_SLOW_AFTER ? POLL_SLOW_MS : POLL_MS);
        }
    };

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        live = this;
        connectedAt = SystemClock.uptimeMillis();   // ♿ 덮어 설치 뒤 재바인딩되면 여기서 새로 찍혀요
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null) {
            // 화면의 모든 노드를 읽고 ID 로도 찾을 수 있게 해요 (좌표 클릭은 하지 않아요)
            info.flags |= AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                    | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                    | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
            // ✋ 손 조작이 '주인이 직접 만지는 중'을 알아야 해요: 터치 시작·누르기·글자 입력만 받아요(모든 이벤트는 안 받아요)
            info.eventTypes |= AccessibilityEvent.TYPE_TOUCH_INTERACTION_START
                    | AccessibilityEvent.TYPE_VIEW_CLICKED
                    | AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED;
            setServiceInfo(info);
        }
        destroyed = false;
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 2000L);   // 켜자마자 한 번은 빨리 확인
    }

    @Override public void onDestroy() {
        destroyed = true;
        live = null;
        handler.removeCallbacks(tick);
        handler.removeCallbacks(snapTick);
        snapOn = false;
        snapPts = java.util.Collections.emptyList();
        io.shutdownNow();
        super.onDestroy();
    }

    // 화면 글자를 모아 판단하는 일은 실행할 때만 해요(배터리). 여기서는 '주인이 직접 만졌나'만 조용히 기록해요.
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        long now = SystemClock.uptimeMillis();
        if (now < injectBusyUntil) return;      // 방금 우리가 넣은 제스처가 만든 이벤트예요(주인 터치 아님)
        int t = event.getEventType();
        // 1) 손가락이 화면에 닿기 시작 = 가장 확실한 '직접 만짐'
        // 2) 누르기·글자 입력도 받아요(키보드 자판 입력이 터치 시작 이벤트를 안 보내는 기기가 있어요)
        if (t == AccessibilityEvent.TYPE_TOUCH_INTERACTION_START
                || t == AccessibilityEvent.TYPE_VIEW_CLICKED
                || t == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
            lastUserTouchAt = now;
        }
    }
    @Override public void onInterrupt() { }

    static boolean isOn() { return live != null; }

    /** ♿ (v1.0.18) 시스템 설정에 **켜져 있다고 적혀 있는지** (실제 바인딩과 다를 수 있어요) */
    static boolean settingsEnabled(Context c) {
        if (c == null) return false;
        try {
            String s = android.provider.Settings.Secure.getString(c.getContentResolver(),
                    android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (s == null || s.isEmpty()) return false;
            String me = c.getPackageName();
            for (String part : s.split(":")) {
                if (part != null && part.toLowerCase(java.util.Locale.ROOT).contains(me.toLowerCase(java.util.Locale.ROOT)))
                    return true;
            }
            return false;
        } catch (Throwable e) { return false; }
    }

    /** ♿ 세 상태: on(붙음) · stale(켜졌는데 안 붙음) · off(꺼짐) — AccState 가 판정해요 */
    static String accState(Context c) { return AccState.classify(settingsEnabled(c), isOn()); }

    /** ♿ 덮어 설치 뒤 재바인딩을 잠깐 기다려요 (화면을 막지 않게 짧게) */
    static boolean waitForBind(Context c, long maxMs) {
        long t0 = SystemClock.uptimeMillis();
        while (!isOn() && SystemClock.uptimeMillis() - t0 < maxMs) {
            try { Thread.sleep(60L); } catch (InterruptedException e) { return isOn(); }
        }
        return isOn();
    }

    /** ✋ 손 조작이 볼 때: 주인이 방금 화면을 직접 만졌나(ms 안). 그동안은 카메라 제스처 클릭·입력을 멈춰요. */
    static boolean handUserTouched(long ms) {
        long t = lastUserTouchAt;
        return t != 0 && SystemClock.uptimeMillis() - t < ms;
    }
    /** 우리가 주입한 제스처가 화면에 닿는 동안 표시해 둬요: 그 사이 접근성 이벤트를 '주인 터치'로 오해하지 않게 */
    private static void markInjected(long durMs) {
        long now = SystemClock.uptimeMillis();
        long until = now + Math.max(60L, durMs) + 400L;
        if (until > injectBusyUntil) injectBusyUntil = until;
    }

    /**
     * ⌨️ 지금 올라와 있는 키보드(입력기)의 위쪽 y(0~1). 없으면 0.
     * 손가락 주먹 클릭이 자판을 누르지 않게, 키보드가 차지한 화면 영역을 재요.
     */
    static float handKeyboardTop() {
        GrumAgentService s = live;
        if (s == null) return 0f;
        try {
            java.util.List<AccessibilityWindowInfo> ws = s.getWindows();
            if (ws == null || ws.isEmpty()) return 0f;
            android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
            ((android.view.WindowManager) s.getSystemService(WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
            int H = Math.max(1, dm.heightPixels);
            float top = 1f;
            for (AccessibilityWindowInfo w : ws) {
                if (w == null || w.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
                android.graphics.Rect r = new android.graphics.Rect();
                w.getBoundsInScreen(r);
                if (r.height() <= 0) continue;
                top = Math.min(top, Math.max(0f, r.top / (float) H));
            }
            return top >= 1f ? 0f : top;
        } catch (Throwable e) { return 0f; }
    }

    /**
     * 🛡 상태바 높이(px). 알림창이 내려오는 아주 좁은 영역을 재요.
     */
    static float statusBarPx(Context c) {
        if (c == null) return 0f;
        try {
            int id = c.getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (id > 0) {
                int px = c.getResources().getDimensionPixelSize(id);
                if (px > 0) return px;
            }
        } catch (Throwable ignored) { }
        return 24f * c.getResources().getDisplayMetrics().density;   // 못 재면 24dp 로
    }

    /**
     * 🛡 위쪽 안전선(px) = 상태바 + 24dp. 이보다 위에서 시작하는 '끌기·쓸기'는 안드로이드가
     * 알림창(상태바)을 내리는 동작으로 받아들여요 → 손 시뮬레이션에서는 그 위에서 끌기를 시작하지 않아요.
     */
    static float safeTopPx(Context c) {
        if (c == null) return 0f;
        return statusBarPx(c) + 24f * c.getResources().getDisplayMetrics().density;
    }

    // ───── 🧲 자석: 지금 화면의 버튼·앱 아이콘 자리를 모아 커서를 중심으로 끌어당겨요 ─────
    private static volatile java.util.List<float[]> snapPts = java.util.Collections.emptyList();
    private static volatile float[] webPts = null;        // 🧲 런처 웹이 알려 준 아이콘 자리(0~1 쌍)
    private static volatile int snapW = 0, snapH = 0;
    private static volatile boolean snapBig = false;      // 펼친 화면이면 반경을 조금 넓게
    private boolean snapOn = false;
    private final Runnable snapTick = new Runnable() {
        @Override public void run() {
            if (!snapOn || destroyed) return;
            try { collectSnap(); } catch (Throwable ignored) { }
            handler.postDelayed(this, 90L);   // 0.09초마다 새로 모아요
        }
    };
    /** ✋ 손 조작을 켤 때: 화면의 버튼·아이콘 자리를 계속 모아 둬요 */
    static void handSnapStart() {
        GrumAgentService s = live; if (s == null) return;
        s.snapOn = true; s.handler.removeCallbacks(s.snapTick); s.handler.post(s.snapTick);
    }
    static void handSnapStop() {
        GrumAgentService s = live;
        if (s != null) { s.snapOn = false; s.handler.removeCallbacks(s.snapTick); }
        snapPts = java.util.Collections.emptyList();
        snapLastX = Float.NaN;
    }
    /** 📱 Z 폴드 펼침/접힘에 맞춰 자석 반경을 조절해요 */
    static void handSnapConfig(boolean big) { snapBig = big; }

    private void collectSnap() {
        android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
        ((android.view.WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
        snapW = dm.widthPixels; snapH = dm.heightPixels;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) { snapPts = java.util.Collections.emptyList(); return; }
        CharSequence pk = root.getPackageName();
        boolean mineWin = pk != null && pk.toString().equals(getPackageName());
        if (!mineWin) webPts = null;      // 다른 앱 화면에서는 홈 아이콘 자석 목표를 지워요 (엉뚱한 곳에 붙지 않게)
        if (mineWin) {
            // 구름 앱 본체(전체 화면)는 자석 대상으로 삼고, 떠 있는 작은 대화창·설정창은 빼요
            android.graphics.Rect rr = new android.graphics.Rect();
            root.getBoundsInScreen(rr);
            if (rr.width() < snapW * 0.70f || rr.height() < snapH * 0.45f) { snapPts = java.util.Collections.emptyList(); return; }
        }
        java.util.ArrayList<float[]> out = new java.util.ArrayList<>();
        java.util.HashSet<Long> seenBox = new java.util.HashSet<>();   // 같은 자리를 두 번 넣지 않게
        java.util.ArrayDeque<AccessibilityNodeInfo> q = new java.util.ArrayDeque<>(); q.add(root);
        android.graphics.Rect r = new android.graphics.Rect();
        float maxW = snapW * 0.55f, maxH = snapH * 0.34f;
        int seen = 0;
        while (!q.isEmpty() && seen++ < 1200 && out.size() < 300) {
            AccessibilityNodeInfo n = q.poll(); if (n == null) continue;
            if (n.isVisibleToUser()) {
                // 누를 수 있는 요소는 그대로 넣고, 글자·설명만 있는 칸(앱 이름·목록 항목·카톡 대화)은
                // 위로 두세 단계까지 올라가 누를 수 있는 상자(행·카드)를 찾아 그 자리에 붙여요
                AccessibilityNodeInfo t = null;
                if (n.isEnabled() && (n.isClickable() || n.isCheckable() || n.isEditable() || n.isLongClickable())) t = n;
                else if (n.getText() != null || n.getContentDescription() != null) {
                    AccessibilityNodeInfo par = n;
                    for (int up = 0; up < 3 && par != null; up++) {
                        par = par.getParent();
                        if (par != null && par.isEnabled() && (par.isClickable() || par.isCheckable() || par.isLongClickable())) { t = par; break; }
                    }
                }
                if (t != null) {
                    t.getBoundsInScreen(r);
                    // 너무 작거나(장식) 너무 큰(화면 전체 목록) 요소는 자석 대상에서 빼요
                    if (r.width() >= 16 && r.height() >= 16 && r.width() <= maxW && r.height() <= maxH) {
                        long key = ((long) (r.exactCenterX() / 6) << 32) ^ (long) (r.exactCenterY() / 6);
                        if (seenBox.add(key)) out.add(new float[]{r.exactCenterX(), r.exactCenterY(), r.width() / 2f, r.height() / 2f});
                    }
                }
            }
            for (int i = 0; i < n.getChildCount(); i++) q.add(n.getChild(i));
        }
        snapPts = out;
    }

    // 🧲 자동 초점: 지금 붙어 있는 요소는 살짝 붙잡아 두고(히스테리시스), 손이 가는 쪽 요소를 먼저 봐요
    private static float snapLastX = Float.NaN, snapLastY = 0;

    /**
     * 🧲 커서(0~1)가 버튼·아이콘 근처면 그 중심 쪽으로 끌어당겨요.
     * 돌려주는 값: {중심 x, 중심 y, 당기는 세기 0~1}. 가까운 요소가 없으면 null.
     */
    static float[] handSnap(float nx, float ny, float predX, float predY) {
        float[] web = snapWeb(nx, ny, predX, predY);   // 🧲 홈 화면 아이콘(웹이 아는 자리) 먼저
        if (web != null) return web;
        java.util.List<float[]> t = snapPts;
        int W = snapW, H = snapH;
        if (t == null || t.isEmpty() || W <= 0 || H <= 0) { snapLastX = Float.NaN; return null; }
        float px = (nx + predX) * W, py = (ny + predY) * H;   // 0.07초 뒤 예상 위치까지 봐요
        // 🧲 (v1.0.14) 자석 반경을 한 단계 더 넓혔어요: 1px씩 겨냥하지 않아도 단추에 '찰싹' 붙게
        float pad = W * (snapBig ? 0.060f : 0.050f);         // 요소 가장자리 바깥 이만큼까지 붙어요 (0.048/0.038 → 0.060/0.050)
        float base = W * (snapBig ? 0.140f : 0.122f);         // 요소가 작아도 이 반경 안이면 끌어와요 (0.122/0.102 → 0.140/0.122)
        // ⬇ v1.0.11: 화면 맨 아래 고정 바(독·하단 탭)는 손이 거칠어도 아이콘에 '딱' 붙게 세로 여유를 넓게
        boolean bottomBand = py > H * 0.86f;
        float vPad = bottomBand ? pad * 2.1f : pad;
        // 손이 향하는 방향(진행 방향) 단위 벡터: 그쪽에 있는 아이콘·버튼에 먼저 힘을 실어요
        float vx = predX * W, vy = predY * H, vs = (float) Math.hypot(vx, vy);
        float ux = vs > 1e-4f ? vx / vs : 0, uy = vs > 1e-4f ? vy / vs : 0;
        float spd = Math.min(1f, vs / (W * 0.012f));          // 0.07초에 화면폭 1.2% = 1
        float bestScore = 9f; float[] best = null; float bestStr = 0;
        for (int i = 0; i < t.size(); i++) {
            float[] e = t.get(i);
            float dx = Math.abs(px - e[0]), dy = Math.abs(py - e[1]);
            if (dx > e[2] + pad || dy > e[3] + vPad) continue;              // 요소 네모 밖
            float d = (float) Math.hypot(px - e[0], py - e[1]);
            float rad = Math.max(base, Math.min(e[2], e[3]) + pad * 1.6f);
            float score = d / rad;
            if (score > 2.20f) continue;                                    // 너무 멀면 안 당겨요 (v1.0.10 1.55 → v1.0.14 2.20)
            float ahead = d > 1f ? (ux * (e[0] - px) + uy * (e[1] - py)) / d : 1f;   // 1 = 정면, -1 = 뒤
            if (spd > 0.05f) {
                if (ahead > 0) score *= 1f - 0.38f * spd * ahead;            // 가는 쪽에 있으면 먼저 끌어와요
                else score *= 1f + 0.20f * spd * (-ahead);                   // 지나온 쪽은 조금 미뤄요
            }
            if (Math.abs(e[0] - snapLastX) < 6 && Math.abs(e[1] - snapLastY) < 6) score *= 0.70f;   // 붙어 있던 곳은 한 번 더 붙잡아요
            if (score < bestScore) {
                bestScore = score; best = e;
                float str = 0.88f + 0.12f * (1f - Math.min(1f, score));      // 붙으면 아이콘 중심에 딱 (v1.0.10: 0.88)
                if (spd > 0.05f && ahead > 0) str += 0.15f * spd * ahead;
                bestStr = Math.min(1f, str);
            }
        }
        if (best == null) { snapLastX = Float.NaN; return null; }
        snapLastX = best[0]; snapLastY = best[1];
        return new float[]{best[0] / W, best[1] / H, bestStr};
    }

    /**
     * 🧲 런처 웹(launcher.js)이 알려 준 아이콘·단추 자리로 끌어당겨요.
     * 궤도 위 행성은 접근성 노드가 없어도 웹이 좌표를 알려 주니 클릭 성공률이 올라가요.
     */
    static float[] snapWeb(float nx, float ny, float predX, float predY) {
        float[] t = webPts;
        int W = snapW, H = snapH;
        if (t == null || t.length < 2 || W <= 0 || H <= 0) return null;
        float px = (nx + predX) * W, py = (ny + predY) * H;
        // 🧲 (v1.0.14) 홈 아이콘·궤도 행성·독 아이콘 자석 반경을 더 넓혔어요 (0.066 → 0.080)
        float rad = W * (snapBig ? 0.094f : 0.080f);     // 아이콘 반경 + 넉넉한 여유
        // 하단 독(화면 0.86 아래)은 세로 여유를 더 줘서, 손이 조금 위/아래로 벗어나도 아이콘에 붙어요
        boolean dock = py > H * 0.86f;
        if (dock) rad *= 1.35f;
        float best = 1e9f; float bx = 0, by = 0;
        for (int i = 0; i + 1 < t.length; i += 2) {
            if (t[i] < 0) continue;
            float dx = px - t[i] * W, dy = py - t[i + 1] * H;
            float d = (float) Math.hypot(dx, dy);
            if (d > rad) continue;
            if (d < best) { best = d; bx = t[i] * W; by = t[i + 1] * H; }
        }
        if (best > 1e8f) return null;
        snapLastX = bx; snapLastY = by;
        float k = 1f - Math.min(1f, best / rad);
        // 🧲 (v1.0.19) 독 아이콘은 **정중앙에 딱** 붙여요(세기 1.0): 작은 아이콘이라 1~2px만 빗나가도
        //   옆 칸을 눌렀어요. 자석에 붙으면 커서·클릭 모두 아이콘 중심으로 가요(HandSwipe 가 그 자리를 누름).
        if (dock) return new float[]{bx / W, by / H, 1f};
        return new float[]{bx / W, by / H, 0.90f + 0.10f * k};
    }

    /** 🧲 런처 화면이 아이콘 자리(0~1 쌍)를 알려 줘요. null/빈 값이면 지우기 */
    static void handWebTargets(float[] pts) {
        if (pts == null || pts.length < 2) { webPts = null; return; }
        webPts = pts;
    }

    /**
     * ✋ 손 넘기기(구름펫 카메라)가 부르는 곳: dir = next | prev | down | up.
     * 먼저 화면에서 넘길 수 있는 영역(목록·페이지)을 찾아 '앞으로/뒤로 넘기기'를 시키고,
     * 그런 영역이 없으면(그림처럼 그린 화면, PDF 뷰어 등) 손가락으로 쓸어 넘기는 동작을 대신 해요.
     * 결제·비밀번호 화면에서는 하지 않아요.
     */
    static String handSwipe(String dir) {
        GrumAgentService s = live;
        if (s == null) return "접근성에서 '구름이 대신 눌러 주기'를 켜 줘";
        try {
            AccessibilityNodeInfo root = s.getRootInActiveWindow();
            if (root != null && s.looksSensitive(root)) return "이 화면은 넘기지 않을게";
            boolean horiz = "next".equals(dir) || "prev".equals(dir), fwd = "next".equals(dir) || "down".equals(dir);
            AccessibilityNodeInfo sc = root == null ? null : s.bigScrollable(root, horiz);
            if (sc != null) {
                // 한 페이지씩 크게 넘겨요: SCROLL_FORWARD만 쓰면 앱에 따라 몇 줄/한 항목만 움직여 '약하다'고 느껴져요
                boolean ok = false;
                if (Build.VERSION.SDK_INT >= 29) {
                    AccessibilityNodeInfo.AccessibilityAction page = horiz
                        ? (fwd ? AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_RIGHT : AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_LEFT)
                        : (fwd ? AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_DOWN : AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_UP);
                    ok = sc.performAction(page.getId());
                }
                if (!ok) ok = sc.performAction(fwd ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
                if (ok) return label(dir);
            }
            if (s.swipeGesture(dir)) return label(dir);
            return "여기는 넘길 곳을 못 찾았어";
        } catch (Exception e) { return "못 넘겼어: " + e.getMessage(); }
    }
    /** 🖕 (v1.0.18) 새끼손가락 = 다음 장 — 구름 홈 화면이면 페이지를 직접 넘기고(웹에 맡김),
     *  다른 앱이면 그 앱의 넘길 수 있는 영역을 넘겨요. */
    static String handPage(int dir) {
        if (MainActivity.flipPage(dir)) return "";            // 🪐 구름 홈 화면: 웹이 페이지를 직접 넘겨요
        return handSwipe(dir > 0 ? "next" : "prev");
    }

    /** ✋ 손 손등 뒤집기 = 뒤로 가기. 접근성 서비스가 켜져 있어야 동작해요. */
    static String performGlobalBack() {
        GrumAgentService s = live;
        if (s == null) return "접근성에서 '구름이 대신 눌러 주기'를 켜 줘";
        try { return s.performGlobalAction(GLOBAL_ACTION_BACK) ? "" : "뒤로 가기를 못 했어"; }
        catch (Exception e) { return "뒤로 가기를 못 했어"; }
    }
    /** 👍 엄지 위로 · 👎 엄지 아래로 = 최근 앱(사용 중인 앱 목록). 접근성 서비스가 켜져 있어야 동작해요. */
    static String performGlobalRecents() {
        GrumAgentService s = live;
        if (s == null) return "접근성에서 '구름이 대신 눌러 주기'를 켜 줘";
        try { return s.performGlobalAction(GLOBAL_ACTION_RECENTS) ? "" : "최근 앱을 못 열었어"; }
        catch (Exception e) { return "최근 앱을 못 열었어"; }
    }
    /** 🔔 알림 창 내리기: 접근성 서비스가 켜져 있으면 위에서 아래로 당긴 것과 같아요. */
    static String performGlobalNotifications() {
        GrumAgentService s = live;
        if (s == null) return "no_accessibility";
        try { return s.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) ? "" : "알림 창을 못 내렸어"; }
        catch (Exception e) { return "알림 창을 못 내렸어"; }
    }
    /** 🏠 홈(기본 홈 앱)으로: 접근성 서비스가 켜져 있으면 홈 버튼과 같아요. */
    static String performGlobalHome() {
        GrumAgentService s = live;
        if (s == null) return "no_accessibility";
        try { return s.performGlobalAction(GLOBAL_ACTION_HOME) ? "" : "홈으로 못 갔어"; }
        catch (Exception e) { return "홈으로 못 갔어"; }
    }

    /**
     * ✊ 주먹 = 보내기. 화면에 '전송/보내기' 버튼(카카오톡의 > 같은 아이콘 단추 포함)이 보이면 그 버튼을,
     * 없을 때만(브라우저 주소창처럼 한 줄 입력칸) 키보드 '엔터'를 눌러요. 결제·비밀번호 화면에서는 하지 않아요.
     * (엔터를 먼저 누르면 카카오톡 같은 여러 줄 입력창에서는 줄바꿈만 되고 전송이 안 돼요)
     */
    static String handSend() {
        GrumAgentService s = live;
        if (s == null) return "접근성에서 '구름이 대신 눌러 주기'를 켜 줘";
        if (Build.VERSION.SDK_INT < 24) return "이 폰에서는 손으로 보내기가 안 돼요";
        try {
            AccessibilityNodeInfo root = s.getRootInActiveWindow();
            if (root == null) return "화면을 못 봤어요";
            if (s.looksSensitive(root)) return "이 화면(결제·비밀번호)은 손으로 보내지 않을게";
            AccessibilityNodeInfo focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            AccessibilityNodeInfo input = (focused != null && focused.isEditable() && focused.isVisibleToUser())
                ? focused : s.findFocusableEditable(root, 0);
            // 1) 전송 버튼을 먼저 찾아 눌러요 (카카오톡·문자·메신저의 전송 아이콘)
            AccessibilityNodeInfo b = s.findSendNode(root, input);
            if (b != null) {
                markInjected(80);   // 우리가 누른 '전송'은 주인 터치가 아니에요
                if (b.isClickable() && b.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return "보냈어";
                if (s.tapNode(b)) return "보냈어";
            }
            // 2) 버튼이 없을 때만 키보드 엔터로 (주소창·검색창 같은 한 줄 입력칸)
            if (input != null && Build.VERSION.SDK_INT >= 30) {
                markInjected(80);
                if (input.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId())) return "보냈어";
            }
            return "보낼 곳을 못 찾았어";
        } catch (Exception e) { return "못 보냈어: " + e.getMessage(); }
    }
    // 보내기·전송·완료·검색: 화면마다 부르는 이름이 달라서 넓게 봐요
    private static final String[] SEND_WORDS = {
        "보내기", "전송", "보냄", "메시지 전송", "완료", "검색", "엔터",
        "send", "submit", "done", "search", "enter"
    };
    private AccessibilityNodeInfo findSendNode(AccessibilityNodeInfo root) { return findSendNode(root, null); }
    /**
     * 보낼 버튼 찾기. 글자·설명에 보내기/전송이 있는 단추를 우선하고, 입력칸(input) 바로 오른쪽에 붙은
     * 아이콘 단추(카카오톡 전송 '>' 처럼 글자가 없는 단추)도 후보로 봐요. 글자 단추가 있으면 그쪽을 먼저 써요.
     */
    private AccessibilityNodeInfo findSendNode(AccessibilityNodeInfo root, AccessibilityNodeInfo input) {
        java.util.ArrayDeque<AccessibilityNodeInfo> q = new java.util.ArrayDeque<>(); q.add(root);
        AccessibilityNodeInfo bestWord = null, bestIcon = null;
        int bestWordScore = -99, bestIconScore = -99, seen = 0;
        android.graphics.Rect r = new android.graphics.Rect();
        android.graphics.Rect in = new android.graphics.Rect();
        int inCx = -1, inCy = -1, inH = 0;
        if (input != null) {
            input.getBoundsInScreen(in);
            if (in.width() > 0 && in.height() > 0) { inCx = in.centerX(); inCy = in.centerY(); inH = in.height(); }
        }
        while (!q.isEmpty() && seen++ < 600) {
            AccessibilityNodeInfo n = q.poll(); if (n == null) continue;
            if (n.isVisibleToUser()) {
                String cd = str(n.getContentDescription()).toLowerCase();
                String hay = (str(n.getText()) + " " + cd + " " + str(n.getViewIdResourceName())).toLowerCase();
                boolean nearInput = false;
                n.getBoundsInScreen(r);
                if (inCx >= 0 && r.width() > 0 && r.height() > 0) {
                    // 입력칸과 세로로 겹치고, 입력칸 오른쪽에 바짝 붙은 단추
                    int dx = r.centerX() - inCx, dy = Math.abs(r.centerY() - inCy);
                    nearInput = dx > 0 && dx < Math.max(in.width(), 1) * 1.4f + r.width()
                        && dy < Math.max(inH, r.height()) * 0.9f;
                }
                boolean wordHit = false;
                for (String w : SEND_WORDS) {
                    if (!hay.contains(w)) continue;
                    if (n.isEditable()) break;   // 입력칸 자체는 건너뛰어요
                    int sc = n.isClickable() ? 5 : 0;
                    if (r.width() > 0 && r.height() > 0 && r.width() * r.height() < 480 * 480) sc += 2;
                    if (cd.contains("전송") || cd.contains("보내기") || cd.contains("send")) sc += 4;   // 아이콘 단추의 설명
                    if (nearInput) sc += 6;          // 입력칸 옆 = 보내기 단추일 확률이 높아요
                    if (sc > bestWordScore) { bestWordScore = sc; bestWord = n; }
                    wordHit = true;
                    break;
                }
                // 글자 없는 아이콘 단추: 입력칸 바로 오른쪽의 작고 누를 수 있는 것
                if (!wordHit && inCx >= 0 && nearInput && n.isClickable() && !n.isEditable()
                        && r.width() * r.height() < 200 * 200) {
                    int sc = -r.width() * r.height();   // 작을수록(아이콘일수록) 높게
                    if (sc > bestIconScore) { bestIconScore = sc; bestIcon = n; }
                }
            }
            for (int i = 0; i < n.getChildCount(); i++) q.add(n.getChild(i));
        }
        return bestWord != null ? bestWord : bestIcon;
    }
    private static String str(CharSequence c) { return c == null ? "" : c.toString(); }

    /**
     * ✌️ 브이·✊ 전송이 쓸 '지금 입력칸'. 다른 앱은 커서가 없어도 화면의 첫 입력칸을 봐요(앱마다 포커스 노출이 달라서).
     * 구름 앱 자기 창은 커서가 실제로 들어간 입력칸만 봐요: 떠 있는 대화창·설정창을 잘못 건드리지 않게.
     */
    private static AccessibilityNodeInfo focusedEditable(boolean includeOwn) {
        GrumAgentService s = live;
        if (s == null) return null;
        try {
            AccessibilityNodeInfo root = s.getRootInActiveWindow();
            if (root == null) return null;
            CharSequence pk = root.getPackageName();
            boolean own = pk != null && pk.toString().equals(s.getPackageName());
            if (own && !includeOwn) return null;
            AccessibilityNodeInfo f = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (f != null && f.isEditable() && f.isVisibleToUser()) return f.isPassword() ? null : f;
            if (own) return null;                      // 구름 자기 창은 커서가 들어간 칸만
            AccessibilityNodeInfo e = s.findFocusableEditable(root, 0);
            return (e != null && !e.isPassword()) ? e : null;
        } catch (Exception e) { return null; }
    }

    /** ✌️ 브이: 지금 입력창에 커서가 들어가 있나? (구름 앱 안이어도 그 칸에 받아써요) */
    static boolean handFocusedInput() { return focusedEditable(true) != null; }

    /**
     * ✊ 클릭 보호용: 정말 커서가 들어간 입력칸이 있나.
     * 화면에 입력칸이 '보이기만' 하는 것(홈 검색칸·목록 검색줄)과 구분해요: 그런 화면에서 아래쪽 아이콘 클릭이 막히지 않게.
     */
    static boolean handTypingFocus() {
        GrumAgentService s = live;
        if (s == null) return false;
        try {
            AccessibilityNodeInfo root = s.getRootInActiveWindow();
            if (root == null) return false;
            AccessibilityNodeInfo f = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            return f != null && f.isEditable() && f.isVisibleToUser();
        } catch (Exception e) { return false; }
    }

    /**
     * ✌️ 브이: 다른 앱(카톡·브라우저·메모)에서 아직 커서가 없을 때 화면에 보이는 입력칸을 먼저 눌러
     * 키보드를 띄워요. 그러면 이어지는 받아쓰기가 그 칸에 바로 들어가요.
     */
    static boolean handTapVisibleInput() {
        GrumAgentService s = live;
        if (s == null || Build.VERSION.SDK_INT < 24) return false;
        try {
            AccessibilityNodeInfo root = s.getRootInActiveWindow();
            if (root == null) return false;
            CharSequence pk = root.getPackageName();
            if (pk != null && pk.toString().equals(s.getPackageName())) return false;   // 구름 자기 창은 건드리지 않아요
            if (s.looksSensitive(root)) return false;                                     // 결제·비밀번호 화면은 안 돼요
            AccessibilityNodeInfo e = s.findFocusableEditable(root, 0);
            if (e == null) return false;
            android.graphics.Rect r = new android.graphics.Rect();
            e.getBoundsInScreen(r);
            if (r.width() <= 0 || r.height() <= 0) return false;
            e.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            return s.tapAt(r.centerX(), r.centerY());
        } catch (Exception ex) { return false; }
    }
    private boolean tapAt(float x, float y) {
        if (Build.VERSION.SDK_INT < 24 || x <= 0 || y <= 0) return false;
        android.graphics.Path p = new android.graphics.Path(); p.moveTo(x, y); p.lineTo(x + 1, y);
        android.accessibilityservice.GestureDescription g = new android.accessibilityservice.GestureDescription.Builder()
            .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(p, 0, 50)).build();
        markInjected(50);
        return dispatchGesture(g, null, null);
    }

    /** ✊ 손으로 보낼 글이 있나: 지금 입력창(카톡·문자·메모·구름 앱)에 글이 적혀 있나 */
    static boolean handFocusedText() {
        try {
            AccessibilityNodeInfo f = focusedEditable(true);
            if (f == null) return false;
            CharSequence t = f.getText();
            return t != null && t.toString().trim().length() > 0;
        } catch (Exception e) { return false; }
    }

    /** 받아쓴 글자를 지금 입력창 끝에 이어 붙여요. 앱이 직접 입력을 막으면 클립보드 복사 + 붙여넣기로 한 번 더. */
    static String handDictate(String text) {
        GrumAgentService s = live;
        if (s == null) return "접근성에서 '구름이 대신 눌러 주기'를 켜 줘";
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) return "";
        try {
            AccessibilityNodeInfo root = s.getRootInActiveWindow();
            if (root == null) return "화면을 못 봤어요";
            AccessibilityNodeInfo n = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (n == null || !n.isEditable()) n = s.findFocusableEditable(root, 0);
            if (n == null) return "입력창을 못 찾았어요";
            if (n.isPassword()) return "비밀번호 칸에는 받아쓰지 않을게요";
            CharSequence cur = n.getText();
            String s0 = cur == null ? "" : cur.toString();
            String sep = (s0.isEmpty() || s0.endsWith(" ") || s0.endsWith("\n")) ? "" : " ";
            String next = s0 + sep + t;
            Bundle b = new Bundle();
            b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, next);
            markInjected(120);   // 받아쓴 글자가 만든 '글자 바뀜'은 주인이 친 게 아니에요
            boolean ok = n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
            if (ok) { selectEnd(n, next.length()); return ""; }
            // 폴백: 클립보드에 넣고 붙여넣기
            android.content.ClipboardManager cm = (android.content.ClipboardManager) s.getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("구름 받아쓰기", sep + t));
            n.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            if (n.performAction(AccessibilityNodeInfo.ACTION_PASTE)) return "";
            return "이 입력창에는 글이 안 들어가요";
        } catch (Exception e) { return "받아쓰기를 못 넣었어요"; }
    }
    private static void selectEnd(AccessibilityNodeInfo n, int len) {
        try {
            Bundle sb = new Bundle();
            sb.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, len);
            sb.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, len);
            n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sb);
        } catch (Exception ignored) { }
    }
    private AccessibilityNodeInfo findFocusableEditable(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 16) return null;
        if (n.isEditable() && n.isVisibleToUser() && n.isFocusable()) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo c = findFocusableEditable(n.getChild(i), depth + 1);
            if (c != null) return c;
        }
        return null;
    }
    // 버튼 영역 가운데를 한 번 뜩
    private boolean tapNode(AccessibilityNodeInfo n) {
        if (Build.VERSION.SDK_INT < 24) return false;
        android.graphics.Rect r = new android.graphics.Rect(); n.getBoundsInScreen(r);
        if (r.width() <= 0 || r.height() <= 0) return false;
        float x = r.exactCenterX(), y = r.exactCenterY();
        android.graphics.Path p = new android.graphics.Path(); p.moveTo(x, y); p.lineTo(x + 1, y);
        android.accessibilityservice.GestureDescription g = new android.accessibilityservice.GestureDescription.Builder()
            .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(p, 0, 60)).build();
        markInjected(60);
        return dispatchGesture(g, null, null);
    }
    /** ✋ 손 커서: 0~1 좌표를 실제 화면 좌표로 바꿔서 누르기 · 길게 누르기 · 끌기. 결제·비밀번호 화면에서는 하지 않아요. */
    static String handTouch(String kind, float x0, float y0, float x1, float y1, long ms) {
        GrumAgentService s = live;
        if (s == null) return "접근성에서 '구름이 대신 눌러 주기'를 켜 줘";
        if (Build.VERSION.SDK_INT < 24) return "이 폰에서는 손으로 누르기가 안 돼요";
        try {
            AccessibilityNodeInfo root = s.getRootInActiveWindow();
            if (root != null && s.looksSensitive(root)) return "이 화면(결제·비밀번호)은 손으로 누르지 않을게";
            android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
            android.view.WindowManager wm = (android.view.WindowManager) s.getSystemService(WINDOW_SERVICE);
            wm.getDefaultDisplay().getRealMetrics(dm);
            float W = dm.widthPixels, H = dm.heightPixels;
            // 🧲 자석에 붙은 자리로 누르면 버튼 가운데를 정확히 눌러요
            if (!"drag".equals(kind)) {
                float[] sn = handSnap(x0, y0, 0f, 0f);
                if (sn != null && sn[2] >= 0.5f) { x0 = sn[0]; y0 = sn[1]; }
            }
            float ax = clamp01(x0) * (W - 1), ay = clamp01(y0) * (H - 1), bx = clamp01(x1) * (W - 1), by = clamp01(y1) * (H - 1);
            // 🛡 v1.0.10 위쪽 안전선 — 알림창이 실수로 내려오지 않게
            //   ① 끌기·길게 끌기는 상태바 + 24dp 아래에서 시작해요: 상태바에서 시작하는 아래 방향 끌기는
            //      안드로이드가 '알림창 내리기'로 받아들여요.
            //   ② 주인 폰의 다른 앱 상태바 자리는 누르지 않아요(퀵패널·알림창 오작동 방지).
            //      구름 홈은 상태바를 숨긴 전체 화면이라 위쪽 단추가 그 자리에 있어 그대로 눌려야 해요.
            float safe = safeTopPx(s);
            boolean ours = root != null && root.getPackageName() != null
                    && root.getPackageName().toString().equals(s.getPackageName());
            if ("drag".equals(kind)) {
                if (ay < safe) ay = safe;
                if (by < safe) by = safe;
            } else if (!ours && ay < statusBarPx(s)) {
                return "";   // 다른 앱의 상태바는 누르지 않아요
            }
            android.graphics.Path p = new android.graphics.Path(); p.moveTo(ax, ay);
            long dur;
            if ("drag".equals(kind)) { p.lineTo(bx, by); dur = Math.max(120, Math.min(900, ms)); }
            else { p.lineTo(ax + 1, ay); dur = "long".equals(kind) ? 650 : 40; }
            android.accessibilityservice.GestureDescription g = new android.accessibilityservice.GestureDescription.Builder()
                .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(p, 0, dur)).build();
            // ✊ 클릭이 다른 제스처(끌기 등)와 겹쳐 취소되면 한 번 더 눌러요: 손으로 눌렀는데 반응이 없던 문제
            boolean again = "tap".equals(kind) || "long".equals(kind);
            final float tapX = ax, tapY = ay;
            final String kk = kind;
            markInjected(dur);
            boolean sent = s.dispatchGesture(g, again ? new GestureResultCallback() {
                @Override public void onCancelled(android.accessibilityservice.GestureDescription gg) { retryTap(g, tapX, tapY, kk); }
            } : null, null);
            if (!sent) {
                // 주입이 먹하지 않는 앱이면 그 자리의 단추를 접근성으로 직접 눌러요
                // (v1.0.14) 그 자리에 단추가 없으면 **여유 범위(12dp) 안의 가장 가까운 단추**를 눌러요 — 손은 1px씩 겨냥하지 않아요
                if (again && "tap".equals(kind)
                        && (s.clickNodeAt(ax, ay) || s.clickNodeNear(ax, ay, Math.max(12f, dm.density * 12f)))) return "";
                return "못 눌렀어 · 접근성(구름이 대신 눌러 주기)이 켜져 있는지 확인해 줘";
            }
            return "drag".equals(kind) ? "" : "long".equals(kind) ? "길게 눌렀어" : "";
        } catch (Exception e) { return "못 눌렀어: " + e.getMessage(); }
    }
    /**
     * 🖱 오른쪽 클릭 (v1.0.12): 손으로 '엄지+중지'를 붙이면 그 자리에서 길게 누르기 메뉴를 열어요.
     * 1) 그 자리의 노드에서 길게 누르기를 받는(clickable) 단추를 찾아 ACTION_LONG_CLICK 으로 바로 열어요
     *    — 손가락으로 0.65초 누르는 것보다 빠르고, 홈(앱·위젯 메뉴)과 다른 앱 모두 같은 방식이에요.
     * 2) 그런 단추가 없으면(웹 화면·그림 등) 0.65초 길게 누르기를 손가락으로 대신해요.
     * 결제·비밀번호 화면에서는 하지 않아요.
     */
    static String handRightClick(float x0, float y0) {
        GrumAgentService s = live;
        if (s == null) return "접근성에서 '구름이 대신 눌러 주기'를 켜 줘";
        if (Build.VERSION.SDK_INT < 24) return "이 폰에서는 오른쪽 클릭이 안 돼요";
        try {
            AccessibilityNodeInfo root = s.getRootInActiveWindow();
            if (root != null && s.looksSensitive(root)) return "이 화면(결제·비밀번호)은 손으로 누르지 않을게";
            android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
            ((android.view.WindowManager) s.getSystemService(WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
            float W = dm.widthPixels, H = dm.heightPixels;
            // 🧲 자석에 붙은 자리면 단추 가운데를 정확히 눌러요
            float[] sn = handSnap(x0, y0, 0f, 0f);
            if (sn != null && sn[2] >= 0.5f) { x0 = sn[0]; y0 = sn[1]; }
            float ax = clamp01(x0) * (W - 1), ay = clamp01(y0) * (H - 1);
            boolean ours = root != null && root.getPackageName() != null
                    && root.getPackageName().toString().equals(s.getPackageName());
            if (!ours && ay < statusBarPx(s)) return "";   // 다른 앱의 상태바는 누르지 않아요
            // 1) 길게 누르기를 받는 단추를 접근성으로 직접 열어요
            AccessibilityNodeInfo n = root == null ? null : s.findNodeAt(root, ax, ay, 0);
            for (int i = 0; n != null && i < 8; i++) {
                if (n.isVisibleToUser() && n.isLongClickable()) {
                    markInjected(60);
                    if (n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_LONG_CLICK.getId()))
                        return "오른쪽 클릭";
                }
                n = n.getParent();
            }
            // 2) 단추가 없으면 길게 누르기를 손가락으로 대신해요 (웹 화면·그림)
            String r = handTouch("long", x0, y0, x0, y0, 0);
            return (r == null || r.isEmpty()) ? "오른쪽 클릭" : r;
        } catch (Exception e) { return "오른쪽 클릭을 못 했어: " + e.getMessage(); }
    }

    // ✋ 실시간 끌기: 손가락을 대고(0) → 손 따라 옮기고(1) → 떼기(2). 앞 조각이 끝나야 다음 조각을 이어 붙여요(안드로이드 규칙)
    private android.accessibilityservice.GestureDescription.StrokeDescription dragStroke;
    private float dragLX, dragLY, dragPX = Float.NaN, dragPY; private boolean dragBusy = false, dragEndWanted = false;
    /** 📏 (v1.0.16) 끌기 시작 자리 — 한 번 끌기에서 스크롤은 화면 높이의 2/3까지만 */
    private float dragSX, dragSY;
    /** 🔍 공중 조그 스크롤의 '한 번에 2/3' 예산 (px, 조용하면 풀려요) */
    private float jogUsed = 0; private long jogAt = 0;
    private float dragVX = 0, dragVY = 0, dragW = 0, dragH = 0; private long dragVAt = 0;
    static String handDragLive(int phase, float nx, float ny, float vx, float vy) {
        GrumAgentService s = live;
        if (s == null) return "접근성에서 '구름이 대신 눌러 주기'를 켜 줘";
        if (Build.VERSION.SDK_INT < 26) return phase == 0 ? "이 폰에서는 실시간 끌기가 안 돼요" : "";
        try {
            android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
            ((android.view.WindowManager) s.getSystemService(WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
            s.dragW = dm.widthPixels; s.dragH = dm.heightPixels;
            float x = clamp01(nx) * (s.dragW - 1), y = clamp01(ny) * (s.dragH - 1);
            // 🛡 (v1.0.10) 상태바에서 시작하는 끌기는 알림창을 내려 버려요 → 안전선 아래에서 시작해요
            if (phase == 0 && y < safeTopPx(s)) { y = safeTopPx(s); if (y > s.dragH - 2) y = s.dragH - 2; }
            if (phase == 0) {
                AccessibilityNodeInfo root = s.getRootInActiveWindow();
                if (root != null && s.looksSensitive(root)) { s.dragStroke = null; return "이 화면(결제·비밀번호)은 손으로 끌지 않을게"; }
                s.dragStroke = null; s.dragBusy = false; s.dragEndWanted = false; s.dragPX = Float.NaN;
                s.dragVX = 0; s.dragVY = 0; s.dragVAt = 0;
                android.graphics.Path p = new android.graphics.Path(); p.moveTo(x, y); p.lineTo(x + 0.5f, y);
                s.dragLX = x + 0.5f; s.dragLY = y;
                s.dragSX = x; s.dragSY = y;
                s.dragStroke = new android.accessibilityservice.GestureDescription.StrokeDescription(p, 0, 40, true);
                s.dragSend();
                if (s.dragStroke == null) return "화면을 못 눌렀어 · 접근성(구름이 대신 눌러 주기)을 껐다 켜 봐";
                return "";
            }
            if (s.dragStroke == null) return "";
            // 최근에 실제로 움직인 속도를 기억해 둬요: 떼는 순간 관성(플링)으로 넘겨 주려고요
            if (phase == 2) {
                // (v1.0.24) 떼는 순간 손이 보낸 속도를 그대로 써요 — 0이면 관성 없이 그 자리에서 멈춰요
                s.dragVX = vx; s.dragVY = vy; s.dragVAt = android.os.SystemClock.uptimeMillis();
            } else if (Math.abs(vx) > 0.05f || Math.abs(vy) > 0.05f) {
                s.dragVX = vx; s.dragVY = vy; s.dragVAt = android.os.SystemClock.uptimeMillis();
            }
            s.dragPX = x; s.dragPY = y; if (phase == 2) s.dragEndWanted = true;
            if (!s.dragBusy) s.dragNext();
            return "";
        } catch (Exception e) { s.dragStroke = null; return "못 끌었어: " + e.getMessage(); }
    }
    private void dragNext() {
        if (dragStroke == null) return;
        boolean end = dragEndWanted;
        float tx = Float.isNaN(dragPX) ? dragLX : dragPX, ty = Float.isNaN(dragPX) ? dragLY : dragPY;
        if (!end && Math.hypot(tx - dragLX, ty - dragLY) < 1) return;
        if (Math.hypot(tx - dragLX, ty - dragLY) < 1) tx = dragLX + 0.5f; // 길이 0 조각은 안 돼요
        long dur = 26;   // 0.026초씩: 반응이 빠르고 손을 뗀 순간을 늦게 알아채지 않아요
        boolean holdStill = false;
        if (end && Math.abs(dragVX) < 0.01f && Math.abs(dragVY) < 0.01f) {
            // 🛑 (v1.0.24) 놓으면 바로 멈추기: 끝점에서 0.14초 가만히 있다가 떼요.
            //   안드로이드는 마지막 0.1초의 속도로 관성(플링)을 정하는데, 그 사이 움직임이 없으니 미끄러지지 않아요.
            holdStill = true;
            dur = 140;
            if (Math.hypot(tx - dragLX, ty - dragLY) > 2) {
                // 아직 못 간 마지막 자리까지는 먼저 옮기고(한 조각), 다음 조각에서 멈춰 서요
                end = false;
            }
        } else if (end) {
            dur = 60;
            // 손을 뗄 때 마지막으로 움직인 방향·속도로 짧게 밀어 줘요.
            // 마지막 조각 속도가 0이면 안드로이드가 '천천히 당겼다'고 보고 화면을 제자리로 되돌려 놓기 때문이에요.
            // v7: 손끝이 실제로 지나간 속도를 그대로 실어(120ms분) 쓸어넘긴 듯한 관성을 냅니다
            float vx = dragVX, vy = dragVY;
            if (dragW > 0 && android.os.SystemClock.uptimeMillis() - dragVAt < 280) {
                float sp = (float) Math.hypot(vx, vy);
                if (sp > 0.22f) {
                    float dx = vx * 0.12f * dragW, dy = vy * 0.12f * dragH;     // 120ms 동안 갈 거리
                    float cap = Math.min(dragW, dragH) * 0.18f;                 // 화면의 18%까지만 (안 튀게)
                    float len = (float) Math.hypot(dx, dy);
                    if (len > cap) { dx = dx / len * cap; dy = dy / len * cap; }
                    tx = clampPx(tx + dx, dragW); ty = clampPx(ty + dy, dragH);
                }
            }
        }
        // 📏 (v1.0.16) 한 번의 끌기에서도 세로 스크롤은 화면 높이의 2/3를 넘지 않게 (관성까지 합친 끝점)
        if (dragH > 0) {
            float dyN = (ty - dragSY) / dragH;
            float dyC = ScrollCap.clamp(dyN);
            if (dyC != dyN) ty = dragSY + dyC * dragH;
        }
        android.graphics.Path p = new android.graphics.Path(); p.moveTo(dragLX, dragLY); p.lineTo(tx, ty);
        dragLX = tx; dragLY = ty; dragPX = Float.NaN;
        if (holdStill && !end) dur = 26;   // 남은 거리를 먼저 가요 (멈춤 조각은 다음 차례)
        try { dragStroke = dragStroke.continueStroke(p, 0, dur, !end); } catch (Exception e) { dragStroke = null; return; }
        if (end) dragEndWanted = false;
        dragSend();
        if (end) dragStroke = null;
    }
    private static float clampPx(float v, float max) { return v < 1f ? 1f : (v > max - 1f ? max - 1f : v); }
    private void dragSend() {
        final android.accessibilityservice.GestureDescription.StrokeDescription st = dragStroke;
        if (st == null) return;
        dragBusy = true;
        markInjected(120);
        boolean ok = dispatchGesture(new android.accessibilityservice.GestureDescription.Builder().addStroke(st).build(), new GestureResultCallback() {
            @Override public void onCompleted(android.accessibilityservice.GestureDescription g) { dragBusy = false; if (dragStroke != null && (dragEndWanted || !Float.isNaN(dragPX))) dragNext(); }
            @Override public void onCancelled(android.accessibilityservice.GestureDescription g) { dragBusy = false; dragStroke = null; }
        }, null);
        if (!ok) { dragBusy = false; dragStroke = null; }
    }
    private static float clamp01(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }

    /**
     * 🔍 (v1.0.16) 양손 핀치 줌: 두 손을 벌리면 확대, 오므리면 축소.
     * 두 손가락(두 개의 획)을 동시에 그려 안드로이드에 '핀치'로 전달해요.
     * @param dir +1 = 확대(핀치 아웃), -1 = 축소(핀치 인)
     */
    static String handPinchZoom(int dir) {
        GrumAgentService s = live;
        if (s == null) return "접근성에서 '구름이 대신 눌러 주기'를 켜 줘";
        if (Build.VERSION.SDK_INT < 26) return "이 폰에서는 두 손가락 제스처가 안 돼요";
        try {
            android.util.DisplayMetrics dm = s.dm();
            float cx = dm.widthPixels * 0.5f, cy = dm.heightPixels * 0.5f;
            float min = Math.min(dm.widthPixels, dm.heightPixels);
            float near = min * 0.10f, far = min * 0.34f;
            float x0 = dir > 0 ? near : far, x1 = dir > 0 ? far : near;
            // ✋ 카드·결제·비밀번호 화면에서는 건드리지 않아요
            try {
                AccessibilityNodeInfo root = s.getRootInActiveWindow();
                if (root != null && s.looksSensitive(root)) return "이 화면(결제·비밀번호)은 확대·축소하지 않을게";
            } catch (Throwable ignored) { }
            android.graphics.Path a = new android.graphics.Path();
            a.moveTo(cx - x0, cy); a.lineTo(cx - x1, cy);
            android.graphics.Path b = new android.graphics.Path();
            b.moveTo(cx + x0, cy); b.lineTo(cx + x1, cy);
            android.accessibilityservice.GestureDescription g = new android.accessibilityservice.GestureDescription.Builder()
                .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(a, 0, 260))
                .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(b, 0, 260))
                .build();
            s.markInjected(500);
            return s.dispatchGesture(g, null, null) ? "" : "두 손가락 제스처를 넣지 못했어";
        } catch (Exception e) { return "확대·축소를 넣지 못했어: " + e.getMessage(); }
    }

    /**
     * 🔍 (v1.0.16) 공중 조그 스크롤: 한 걸음 = 화면 높이의 30%를 부드럽게 밀어요.
     * 한 번에(멈추지 않고) 밀 수 있는 양은 2/3까지만 — 0.9초 쉬면 다시 새로 시작해요.
     * @param dir +1 = 아래로(다음 내용), -1 = 위로(이전 내용)
     */
    static String handScrollJog(int dir) {
        GrumAgentService s = live;
        if (s == null) return "접근성에서 '구름이 대신 눌러 주세요'를 켜 줘";
        if (Build.VERSION.SDK_INT < 26) return "이 폰에서는 스크롤 제스처가 안 돼요";
        try {
            android.util.DisplayMetrics dm = s.dm();
            long now = android.os.SystemClock.uptimeMillis();
            if (now - s.jogAt > 900) s.jogUsed = 0;          // 잠시 멈췄다면 다시 새로
            float step = dm.heightPixels * 0.30f;
            float cap = dm.heightPixels * ScrollCap.CAP;
            if (s.jogUsed + step > cap + 1) return "";       // 2/3를 넘지 않아요 (조용히 멈춤)
            s.jogUsed += step; s.jogAt = now;
            float cx = dm.widthPixels * 0.5f, y0 = dm.heightPixels * 0.55f;
            float y1 = y0 - step * (dir > 0 ? 1 : -1);
            if (y1 < safeTopPx(s) + 8) y1 = safeTopPx(s) + 8;
            if (y1 > dm.heightPixels - 8) y1 = dm.heightPixels - 8;
            android.graphics.Path p = new android.graphics.Path(); p.moveTo(cx, y0); p.lineTo(cx, y1);
            android.accessibilityservice.GestureDescription g = new android.accessibilityservice.GestureDescription.Builder()
                .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(p, 0, 190)).build();
            s.markInjected(300);
            return s.dispatchGesture(g, null, null) ? "" : "스크롤 제스처를 넣지 못했어";
        } catch (Exception e) { return "스크롤 오류: " + e.getMessage(); }
    }

    /** 화면 크기 (여러 곳에서 씨요) */
    private android.util.DisplayMetrics dm() {
        android.util.DisplayMetrics d = new android.util.DisplayMetrics();
        try { ((android.view.WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(d); } catch (Throwable ignored) { }
        if (d.widthPixels <= 0) { d.widthPixels = 1080; d.heightPixels = 2400; }
        return d;
    }

    /** ✊ 클릭이 취소됐을 때: 잠깐 뒤에 한 번 더 누르고, 그래도 안 되면 그 자리의 단추를 접근성으로 직접 눌러요 */
    private static void retryTap(final android.accessibilityservice.GestureDescription g, final float x, final float y, final String kind) {
        final GrumAgentService s = live;
        if (s == null) return;
        s.handler.postDelayed(() -> {
            if (s.dispatchGesture(g, null, null)) return;
            // 제스처 주입이 막힌 앱은 단추를 직접 눌러요 (+ 주변 12dp 여유)
            if (!s.clickNodeAt(x, y)) s.clickNodeNear(x, y, Math.max(12f, s.getResources().getDisplayMetrics().density * 12f));
        }, 110);
    }
    /**
     * 🎯 (v1.0.14) 그 자리 둘레(pad 픽셀)에서 가장 가까운 '누를 수 있는' 단추를 찾아 바로 눌러요.
     * 손 커서가 작은 단추를 1px까지 겨냥하지 않아도 여유 있게 눌리게 (특히 하단 독·작은 글자 단추).
     */
    private boolean clickNodeNear(float x, float y, float pad) {
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return false;
            float[] best = new float[]{Float.MAX_VALUE};
            AccessibilityNodeInfo n = findClickNear(root, x, y, pad, best, 0);
            if (n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
        } catch (Exception ignored) { }
        return false;
    }

    private AccessibilityNodeInfo findClickNear(AccessibilityNodeInfo n, float x, float y, float pad, float[] best, int depth) {
        if (n == null || depth > 24 || !n.isVisibleToUser()) return null;
        android.graphics.Rect r = new android.graphics.Rect();
        n.getBoundsInScreen(r);
        if (r.width() <= 0 || r.height() <= 0) return null;
        if (x < r.left - pad || x > r.right + pad || y < r.top - pad || y > r.bottom + pad) return null;
        AccessibilityNodeInfo found = null;
        float d = (float) Math.hypot(r.exactCenterX() - x, r.exactCenterY() - y);
        if (n.isClickable() && d < best[0]) { best[0] = d; found = n; }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo c = findClickNear(n.getChild(i), x, y, pad, best, depth + 1);
            if (c != null) found = c;          // 더 가까운/더 안쪽 단추
        }
        return found;
    }
    /** 그 자리(화면 픽셀)의 가장 안쪽 노드를 찾아 단추면 바로 눌러요 */
    private boolean clickNodeAt(float x, float y) {
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return false;
            AccessibilityNodeInfo n = findNodeAt(root, x, y, 0);
            for (int i = 0; i < 6 && n != null; i++) {
                if (n.isClickable() && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                n = n.getParent();
            }
        } catch (Exception ignored) { }
        return false;
    }
    private AccessibilityNodeInfo findNodeAt(AccessibilityNodeInfo n, float x, float y, int depth) {
        if (n == null || depth > 24) return null;
        android.graphics.Rect r = new android.graphics.Rect();
        n.getBoundsInScreen(r);
        if (!n.isVisibleToUser() || !r.contains((int) x, (int) y)) return null;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo c = findNodeAt(n.getChild(i), x, y, depth + 1);
            if (c != null) return c;      // 가장 안쪽(작은) 노드가 진짜 누를 곳이에요
        }
        return n;
    }
    private static String label(String d) { return "next".equals(d) ? "▶ 다음" : "prev".equals(d) ? "◀ 이전" : "down".equals(d) ? "⬇ 아래로" : "⬆ 위로"; }

    // 넘기기는 위험이 낮아서 좁게 봐요('페이지'의 '페이' 같은 건 막지 않게): 비밀번호 칸·인증·카드·송금 화면만
    private static final String[] SWIPE_BLOCK = { "password", "비밀번호", "인증번호", "카드번호", "cvc", "송금하기", "이체하기", "결제하기" };
    private boolean looksSensitive(AccessibilityNodeInfo root) {
        StringBuilder sb = new StringBuilder(); collectText(root, sb, 0);
        String t = sb.toString().toLowerCase();
        for (String w : SWIPE_BLOCK) if (t.contains(w)) return true;
        return false;
    }
    private void collectText(AccessibilityNodeInfo n, StringBuilder sb, int depth) {
        if (n == null || depth > 25 || sb.length() > 4000) return;
        if (n.isPassword()) sb.append(" password ");
        CharSequence t = n.getText(); if (t != null) sb.append(t).append(' ');
        for (int i = 0; i < n.getChildCount(); i++) collectText(n.getChild(i), sb, depth + 1);
    }
    // 화면에서 가장 큰 '넘길 수 있는' 영역 (가로 넘기기면 가로로 넓은 것 우선)
    private AccessibilityNodeInfo bigScrollable(AccessibilityNodeInfo root, boolean horiz) {
        java.util.ArrayDeque<AccessibilityNodeInfo> q = new java.util.ArrayDeque<>(); q.add(root);
        AccessibilityNodeInfo best = null; long area = 0; int seen = 0;
        android.graphics.Rect r = new android.graphics.Rect();
        while (!q.isEmpty() && seen++ < 600) {
            AccessibilityNodeInfo n = q.poll(); if (n == null) continue;
            if (n.isScrollable() && n.isVisibleToUser()) {
                n.getBoundsInScreen(r);
                long a = (long) r.width() * r.height();
                if (horiz && r.width() > r.height()) a *= 2;
                if (a > area) { area = a; best = n; }
            }
            for (int i = 0; i < n.getChildCount(); i++) q.add(n.getChild(i));
        }
        return best;
    }
    // 손가락으로 쓸기: 다음 장 = 오른쪽→왼쪽, 아래로 = 아래→위
    // 거리를 화면의 80%까지 늘리고 시간을 105~115ms로 줄여 손을 가볍게 쓸어도 관성 플링이 세게 걸려요.
    private boolean swipeGesture(String dir) {
        if (Build.VERSION.SDK_INT < 24) return false;
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        float w = dm.widthPixels, h = dm.heightPixels, cx = w / 2f, cy = h / 2f;
        android.graphics.Path p = new android.graphics.Path();
        long dur;
        switch (dir) {
            case "next": p.moveTo(w * 0.92f, cy); p.lineTo(w * 0.08f, cy); dur = 105; break;
            case "prev": p.moveTo(w * 0.08f, cy); p.lineTo(w * 0.92f, cy); dur = 105; break;
            case "down": p.moveTo(cx, h * 0.90f); p.lineTo(cx, h * 0.10f); dur = 115; break;
            // ⬆ up = 손가락이 아래로 내려가는 쓸기: 상태바에서 시작하면 알림창이 내려와요 → 안전선 아래(h의 22%~30%)에서 시작
            default: {
                float y0 = Math.max(h * 0.22f, safeTopPx(this) * 1.35f);
                if (y0 > h * 0.32f) y0 = h * 0.32f;
                p.moveTo(cx, y0); p.lineTo(cx, h * 0.92f); dur = 115; break;
            }
        }
        android.accessibilityservice.GestureDescription g = new android.accessibilityservice.GestureDescription.Builder()
            .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(p, 0, dur)).build();
        markInjected(dur);
        return dispatchGesture(g, null, null);
    }

    /** 앱에서 "지금 한 번 확인해" — 지시를 넣은 직후 기다리지 않게 해요. */
    public static void poke(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        sp.edit().putBoolean(KEY_STOP, false).apply();
        pokeWanted = true;
        GrumAgentService s = live;
        if (s != null) {
            s.emptyPolls = 0;
            s.handler.removeCallbacks(s.tick);
            s.handler.post(s.tick);
        }
    }

    /** 주인이 앱에서 스위치를 끌 때: 지금 실행 중이어도 다음 스텝에서 멈춰요. */
    public static void requestStop(Context ctx) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_STOP, true).apply();
    }

    private void runOnce() {
        Context ctx = getApplicationContext();
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!sp.getBoolean(KEY_ON, true)) return;          // 앱 스위치가 꺼져 있어요
        if (sp.getBoolean(KEY_STOP, false)) return;        // 멈춤 요청
        pokeWanted = false;
        String url = sp.getString("url", ""), tok = sp.getString("token", "");
        if (url.isEmpty() || tok.isEmpty()) return;
        try {
            PetNotes.Res r = PetNotes.call(url, tok, "GET", "/v1/agent/actions/next?device=" + deviceName(), null);
            if (r.code != 200) return;
            JSONObject j = new JSONObject(r.body);
            JSONObject a = j.optJSONObject("action");
            if (a == null) { emptyPolls++; return; }
            emptyPolls = 0;
            long id = a.optLong("id", 0);
            JSONArray steps = a.optJSONArray("steps");
            if (id <= 0 || steps == null || steps.length() == 0) {
                report(url, tok, id, "halt", "error", "", "지시에 스텝이 없어요", 0);
                return;
            }
            runPlan(ctx, sp, url, tok, id, steps);
        } catch (Exception e) {
            note("지시 확인 실패: " + e.getMessage());
        }
    }

    private void runPlan(Context ctx, SharedPreferences sp, String url, String tok, long id, JSONArray steps) {
        long started = System.currentTimeMillis();
        int total = Math.min(steps.length(), MAX_STEPS);
        report(url, tok, id, "before", "", screenSummary(), "실행 전 화면", 0);
        for (int i = 0; i < total; i++) {
            if (!stillOn(ctx, sp)) { halt(url, tok, id, "off", "주인이 껐거나 권한이 풀렸어요", i); return; }
            if (System.currentTimeMillis() - started > RUN_LIMIT_MS) { halt(url, tok, id, "error", "시간이 넘어서 멈췄어요", i); return; }
            String risky = riskWord();
            if (risky != null) { halt(url, tok, id, "blocked", "결제·비밀번호로 보이는 화면: " + risky, i); return; }
            JSONObject s = steps.optJSONObject(i);
            if (s == null) { halt(url, tok, id, "error", "스텝을 읽지 못했어요", i); return; }
            String err = doStep(ctx, s);
            if (err != null) { halt(url, tok, id, "error", err, i); return; }
            report(url, tok, id, "step", "", screenSummary(), s.optString("kind", ""), i);
            sleep(STEP_GAP_MS);
        }
        report(url, tok, id, "done", "done", screenSummary(), "지시를 마쳤어요", total);
    }

    private boolean stillOn(Context ctx, SharedPreferences sp) {
        if (sp.getBoolean(KEY_STOP, false)) return false;
        if (!sp.getBoolean(KEY_ON, true)) return false;
        return live != null;      // 시스템이 서비스를 끄면 onDestroy 에서 live 를 비워요
    }

    /** 한 스텝 실행. 문제가 있으면 이유(사람이 읽을 말)를 돌려줘요. */
    private String doStep(Context ctx, JSONObject s) {
        String kind = s.optString("kind", "");
        String text = s.optString("text", "");
        String into = s.optString("into", "");
        String idText = s.optString("id", "");
        if ("open_app".equals(kind)) {
            String pkg = s.optString("pkg", ""), app = s.optString("app", "");
            Intent i = launchIntent(ctx, pkg, app);
            if (i == null) return "앱을 찾지 못했어요: " + (pkg.isEmpty() ? app : pkg);
            try { ctx.startActivity(i); } catch (Exception e) { return "앱을 열지 못했어요(백그라운드 실행 제한일 수 있어요)"; }
            sleep(1200);
            return null;
        }
        if ("click_text".equals(kind)) {
            AccessibilityNodeInfo n = findText(text, true);
            if (n == null) n = findText(text, false);      // 정확히 같은 글자가 없으면 포함하는 글자
            if (n == null) return "화면에서 '" + text + "'를 찾지 못했어요";
            if (isSecret(n)) return "'" + text + "'가 비밀번호 칸이라 누르지 않았어요";
            if (!clickNode(n)) return "'" + text + "'를 누르지 못했어요";
            return null;
        }
        if ("click_id".equals(kind)) {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return "화면을 읽지 못했어요";
            List<AccessibilityNodeInfo> list = root.findAccessibilityNodeInfosByViewId(idText);
            if (list == null || list.isEmpty()) return "화면에서 ID(" + idText + ")를 찾지 못했어요";
            if (!clickNode(list.get(0))) return "ID(" + idText + ")를 누르지 못했어요";
            return null;
        }
        if ("type_text".equals(kind)) {
            AccessibilityNodeInfo target = into.isEmpty() ? findEditable(getRootInActiveWindow(), 0) : findText(into, false);
            if (target == null) return "입력칸을 찾지 못했어요";
            if (!target.isEditable()) { clickNode(target); sleep(500); target = findEditable(getRootInActiveWindow(), 0); }
            if (target == null) return "입력칸을 찾지 못했어요";
            if (target.isPassword()) return "비밀번호 칸이라 입력하지 않았어요";    // 안전장치
            Bundle b = new Bundle();
            b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
            boolean ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
            return ok ? null : "글자를 넣지 못했어요(앱이 직접 입력을 막는 칸일 수 있어요)";
        }
        if ("scroll".equals(kind)) {
            AccessibilityNodeInfo sc = findScrollable(getRootInActiveWindow(), 0);
            if (sc == null) return "스크롤할 화면이 없어요";
            boolean up = "up".equals(s.optString("dir", "down"));
            int times = Math.max(1, Math.min(5, s.optInt("times", 1)));
            for (int i = 0; i < times; i++) {
                if (!sc.performAction(up ? AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD : AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return "더 스크롤할 수 없어요";
                sleep(400);
            }
            return null;
        }
        if ("back".equals(kind)) { performGlobalAction(GLOBAL_ACTION_BACK); sleep(500); return null; }
        if ("home".equals(kind)) { performGlobalAction(GLOBAL_ACTION_HOME); sleep(500); return null; }
        if ("wait".equals(kind)) { sleep(Math.max(200, Math.min(10000, s.optInt("ms", 1000)))); return null; }
        if ("read".equals(kind)) return null;           // 화면 요약만 남기고 넘어가요
        return "모르는 지시 종류: " + kind;
    }

    // ---- 화면 다루기 ----

    private Intent launchIntent(Context ctx, String pkg, String app) {
        PackageManager pm = ctx.getPackageManager();
        if (!pkg.isEmpty()) {
            Intent i = pm.getLaunchIntentForPackage(pkg);
            if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); return i; }
        }
        if (!app.isEmpty()) {
            Intent q = new Intent(Intent.ACTION_MAIN);
            q.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> list = pm.queryIntentActivities(q, 0);
            for (int i = 0; i < list.size(); i++) {
                ResolveInfo ri = list.get(i);
                CharSequence label = ri.loadLabel(pm);
                if (label != null && label.toString().toLowerCase().contains(app.toLowerCase())) {
                    Intent x = pm.getLaunchIntentForPackage(ri.activityInfo.packageName);
                    if (x != null) { x.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); return x; }
                }
            }
        }
        return null;
    }

    private AccessibilityNodeInfo findText(String text, boolean exact) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || text.isEmpty()) return null;
        List<AccessibilityNodeInfo> list = root.findAccessibilityNodeInfosByText(text);
        if (list == null) return null;
        AccessibilityNodeInfo loose = null;
        for (int i = 0; i < list.size(); i++) {
            AccessibilityNodeInfo n = list.get(i);
            CharSequence t = n.getText();
            if (t == null) t = n.getContentDescription();
            if (t == null) continue;
            String s = t.toString().trim();
            if (s.equals(text)) return n;
            if (!exact && loose == null && s.contains(text)) loose = n;
        }
        return exact ? null : loose;
    }

    private AccessibilityNodeInfo findEditable(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 12) return null;
        if (n.isEditable()) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo c = findEditable(n.getChild(i), depth + 1);
            if (c != null) return c;
        }
        return null;
    }

    private AccessibilityNodeInfo findScrollable(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 12) return null;
        if (n.isScrollable()) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo c = findScrollable(n.getChild(i), depth + 1);
            if (c != null) return c;
        }
        return null;
    }

    /** 누를 수 있는 노드를 찾아 누름. 노드 자체가 안 눌리면 가까운 부모(누를 수 있는 것)를 눌러요. */
    private boolean clickNode(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo cur = n;
        for (int d = 0; cur != null && d < 6; d++) {
            if (cur.isClickable() && cur.isEnabled()) return cur.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            cur = cur.getParent();
        }
        return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    private boolean isSecret(AccessibilityNodeInfo n) { return n != null && n.isPassword(); }

    /** 지금 화면에 결제·비밀번호 낱말이 있으면 그 낱말을 돌려줘요(없으면 null). */
    private String riskWord() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return null;
        String text = collect(root, 0, new StringBuilder(), 0).toString().toLowerCase();
        for (int i = 0; i < BLOCK.length; i++) if (text.contains(BLOCK[i])) return BLOCK[i];
        return null;
    }

    /** 화면 요약: 글자와 설명을 모아 500자까지. 서버가 다시 한 번 가려요. */
    private String screenSummary() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return "(화면을 읽지 못했어요)";
        StringBuilder sb = collect(root, 0, new StringBuilder(), SUMMARY_NODES);
        String s = sb.toString().replaceAll("\\s+", " ").trim();
        return s.length() > SUMMARY_CHARS ? s.substring(0, SUMMARY_CHARS) : s;
    }

    private StringBuilder collect(AccessibilityNodeInfo n, int depth, StringBuilder sb, int limit) {
        if (n == null || depth > 14 || sb.length() > SUMMARY_CHARS) return sb;
        CharSequence t = n.getText(), d = n.getContentDescription();
        if (t != null) sb.append(t).append(' ');
        if (d != null && (t == null || !d.toString().equals(t.toString()))) sb.append(d).append(' ');
        int kids = n.getChildCount();
        for (int i = 0; i < kids; i++) {
            if (limit > 0 && depth == 0 && i >= limit) break;
            collect(n.getChild(i), depth + 1, sb, limit);
        }
        return sb;
    }

    // ---- 서버로 기록 ----

    private void halt(String url, String tok, long id, String status, String detail, int step) {
        note(detail);
        report(url, tok, id, "halt", status, screenSummary(), detail, step);
    }

    private void report(String url, String tok, long id, String phase, String status, String summary, String detail, int step) {
        if (id <= 0) return;
        try {
            JSONObject b = new JSONObject();
            b.put("id", id);
            b.put("phase", phase);
            if (!status.isEmpty()) b.put("status", status);
            b.put("summary", summary == null ? "" : summary);
            b.put("detail", detail == null ? "" : detail);
            b.put("step", step);
            PetNotes.call(url, tok, "POST", "/v1/agent/actions/report", b);
        } catch (Exception e) {
            note("기록을 보내지 못했어요: " + e.getMessage());
        }
    }

    private void note(String text) {
        try { getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LAST, text == null ? "" : text).apply(); } catch (Exception e) { }
    }

    private String deviceName() {
        String m = Build.MODEL == null ? "phone" : Build.MODEL;
        String s = m.replaceAll("[^A-Za-z0-9._-]", "");
        return s.isEmpty() ? "phone" : s;
    }

    private void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
