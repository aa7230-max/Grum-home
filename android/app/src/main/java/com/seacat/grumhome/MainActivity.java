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

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(GrumLauncherPlugin.class);   // 앱 목록·실행·검색·기본 홈·캘린더·날씨 자리
        registerPlugin(GrumWidgetPlugin.class);     // 폰에 설치된 진짜 안드로이드 위젯
        registerPlugin(GrumOverlayPlugin.class);    // ✋ 손 시뮬레이션 켜기/끄기
        registerPlugin(GrumUpdatePlugin.class);     // 📲 새 APK 받아 설치
        registerPlugin(GrumVoicePlugin.class);      // 🔊 짧게 읽어 주기 · 🎙 한 번 듣기
        super.onCreate(savedInstanceState);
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

    private void runJs(String js) {
        try {
            if (getBridge() == null || getBridge().getWebView() == null) return;
            getBridge().getWebView().evaluateJavascript(js, null);
        } catch (Exception ignored) { }
    }

    @Override public void onStart() { super.onStart(); GrumWidgetPlugin.onAppStart(this); }
    @Override public void onResume() { super.onResume(); GrumWidgetPlugin.onAppStart(this); }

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
