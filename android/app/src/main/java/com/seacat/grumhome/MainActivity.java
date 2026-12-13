package com.seacat.grumhome;

import android.Manifest;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.webkit.WebView;

import androidx.core.app.ActivityCompat;

import com.getcapacitor.BridgeActivity;

/**
 * 🪐 구름 홈 — 대화창이 없는 초경량 홈(런처).
 *
 * 화면은 launcher.html 하나예요. 무거운 AI 본체(index.html·발성 랩·VRM·음성 모델)는
 * 이 앱에 아예 들어 있지 않아요. 구름과 이야기할 때는 설치된 구름 앱(com.seacat.clover)을 열어요.
 *
 * 폰 설정 > 기본 앱 > 홈 앱에서 「구름 홈」을 고르면 홈 버튼이 이 런처로 와요.
 * 폰·Z 폴드(접힘/펼침)·갤럭시 패드(가로/세로) 모두에서 화면을 다시 만들지 않고(configChanges)
 * 꽉 찬 한 화면으로 그려요.
 */
public class MainActivity extends BridgeActivity {
    private static final int REQ_CALENDAR = 7;
    private static final int REQ_NOTIF = 8;

    static volatile boolean launcherActive = true;
    /** ✋ (v1.0.18) 지금 살아 있는 런처 화면 — 손 제스처가 '우리 화면'을 직접 눌러 줄 때(웹 클릭) 써요 */
    private static volatile MainActivity inst;
    private static volatile long accNoticeAt = 0;

    /** ✋ 손 탭을 웹에 맡길 수 있나 (런처가 화면에 보이고 다리가 살아 있나) */
    private boolean alive() {
        try { return launcherActive && getBridge() != null && getBridge().getWebView() != null; }
        catch (Throwable e) { return false; }
    }

    /** ✊ 손 탭 (0~1): 런처 화면이면 웹이 그 자리 요소를 찾아 누르고(자석 포함), 아니면 false */
    static boolean tapNorm(float x, float y) {
        MainActivity a = inst;
        if (a == null || !a.alive()) return false;
        return a.runJs("window.grumClickAt&&window.grumClickAt(" + x + "," + y + ")");
    }

    /** 🖕 다음 장: 런처 화면이면 웹이 페이지를 넘기고, 아니면 false (다른 앱은 손 넘기기로) */
    static boolean flipPage(int dir) {
        MainActivity a = inst;
        if (a == null || !a.alive()) return false;
        return a.runJs("window.grumFlip&&window.grumFlip(" + (dir >= 0 ? 1 : -1) + ")");
    }

    /** 🎙 (v1.0.24) ✌️ 음성 명령: 런처 화면이 떠 있으면 웹의 말 처리(앱 열기·검색)로 넘겨요 */
    static boolean voiceText(String t) {
        MainActivity a = inst;
        if (a == null || !a.alive()) return false;
        return a.runJs("window.grumVoiceText&&window.grumVoiceText(" + org.json.JSONObject.quote(t) + ")");
    }

    /** ♿ 누가 켜 놓았는데 연결만 끊긴 상태(덮어 설치 뒤) — 화면에 한 번 알려 주세요 */
    static void accNoticeSoon() {
        MainActivity a = inst;
        if (a == null || !a.alive()) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (accNoticeAt != 0 && now - accNoticeAt < 60000L) return;
        accNoticeAt = now;
        a.runJs("window.grumAccStale&&window.grumAccStale()");
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(GrumLauncherPlugin.class);   // 앱 목록·실행·검색·기본 홈·캘린더·날씨 자리
        registerPlugin(GrumWidgetPlugin.class);     // 폰에 설치된 진짜 안드로이드 위젯
        registerPlugin(GrumOverlayPlugin.class);    // ✋ 손 시뮬레이션 켜기/끄기
        registerPlugin(GrumUpdatePlugin.class);     // 📲 새 APK 받아 설치
        registerPlugin(GrumVoicePlugin.class);      // 🔊 짧게 읽어 주기 · 🎙 한 번 듣기
        super.onCreate(savedInstanceState);
        inst = this;
        GrumWidgetPlugin.ensureLayer(this);
        askCalendarOnce();
    }

    private void askCalendarOnce() {
        try {
            if (CalendarReader.granted(this)) return;
            android.content.SharedPreferences sp = getSharedPreferences("grum_home", MODE_PRIVATE);
            if (sp.getBoolean("cal_asked", false)) return;
            sp.edit().putBoolean("cal_asked", true).apply();
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.READ_CALENDAR}, REQ_CALENDAR);
        } catch (Exception ignored) { }
    }

    private void askNotifOnce() {
        try {
            if (Build.VERSION.SDK_INT < 33) return;
            if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") == android.content.pm.PackageManager.PERMISSION_GRANTED) return;
            android.content.SharedPreferences sp = getSharedPreferences("grum_home", MODE_PRIVATE);
            if (sp.getBoolean("notif_asked", false)) return;
            sp.edit().putBoolean("notif_asked", true).apply();
            ActivityCompat.requestPermissions(this, new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIF);
        } catch (Exception ignored) { }
    }

    /** ✋ 손으로 조작을 켜면 카메라가 도는 동안 뜨는 알림을 보여 줄 수 있게 한 번 여쭤 봐요. */
    static void askNotifForHand(android.app.Activity a) {
        try {
            if (a == null || Build.VERSION.SDK_INT < 33) return;
            if (a.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == android.content.pm.PackageManager.PERMISSION_GRANTED) return;
            ActivityCompat.requestPermissions(a, new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIF);
        } catch (Exception ignored) { }
    }

    @Override public void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        // 홈 버튼을 다시 눌렀을 때: 지금 화면(한 장)을 그대로 보여 줘요.
        runJs("window.grumGoHome&&window.grumGoHome()");
    }

    private boolean runJs(String js) {
        try {
            if (getBridge() == null || getBridge().getWebView() == null) return false;
            getBridge().getWebView().evaluateJavascript(js, null);
            return true;
        } catch (Exception ignored) { return false; }
    }

    @Override public void onStart() { super.onStart(); GrumWidgetPlugin.onAppStart(this); }
    @Override public void onResume() {
        super.onResume();
        inst = this; launcherActive = true;
        GrumWidgetPlugin.onAppStart(this);
        // 📦 그사이 앱을 깔거나 지웠는지 웹에 확인시켜요 (새로고침 단추 없이 자동 반영).
        //    삭제 확인 창에서 돌아왔을 때도 이 길로 결과를 주워요 — WebView 의 visibilitychange 는
        //    기기마다 안 올 때가 있어서(그래서 v1.0.20 까지는 수동 새로고침이 필요했어요) 폰이 직접 불러요.
        try {
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                try { runJs("window.grumAppsCheck&&window.grumAppsCheck()"); } catch (Throwable ignored) { }
            }, 400L);
        } catch (Throwable ignored) { }
        // ♿ 덮어 설치 뒤 '설정은 켜졌는데 연결이 끊긴' 상태면 한 번 알려 줘요.
        //   (재바인딩이 조금 늦을 수 있으니 2.5초 기다렸다가 **그때도** 끊겨 있을 때만 — 거짓 경보 방지)
        try {
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                try { if (AccState.STALE.equals(GrumAgentService.accState(MainActivity.this))) accNoticeSoon(); }
                catch (Throwable ignored) { }
            }, 2500L);
        } catch (Throwable ignored) { }
    }
    @Override public void onPause() { launcherActive = false; super.onPause(); }

    /**
     * 뒤로가기: 앱을 끝내거나 다른 화면으로 넘어가지 않고, 열려 있는 시트·서랍·페이지를 하나씩 닫아요.
     */
    @Override public void onBackPressed() {
        WebView wv = null;
        try { if (getBridge() != null) wv = getBridge().getWebView(); } catch (Exception ignored) { }
        String url = "";
        try { url = wv == null ? "" : String.valueOf(wv.getUrl()); } catch (Exception ignored) { }
        if (url != null && (url.contains("launcher.html") || url.contains("index.html") || url.endsWith("/"))) {
            try { wv.evaluateJavascript("window.grumBack&&window.grumBack()", null); } catch (Exception ignored) { }
            return;
        }
        super.onBackPressed();
    }
}
