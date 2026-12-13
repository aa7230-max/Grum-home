package com.seacat.grumhome;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.Window;
import android.webkit.WebView;

import androidx.core.view.WindowCompat;

import com.getcapacitor.BridgeActivity;

import java.util.Locale;

/**
 * 🪐 (v1.0.23) 태양계 위젯 창.
 *
 * 아무 홈 화면(One UI 등)에 올린 「구름이」 위젯(SolarWidgetProvider)을 누르면 이 투명 창이 떠요.
 * 화면은 구름 홈과 같은 launcher.html 을 `?solar=1` 로 열어서 **태양계만** 그려요
 * (궤도에 떠 있는 앱 · 가운데 구름이 · 운석 · 블랙홀 · 빅뱅 · 손 시뮬레이션 켜기).
 * 창 바탕이 투명해서 뒤에 원래 홈 화면과 배경화면이 그대로 비쳐 보여요.
 *
 * · 위젯을 누른 자리(Intent.getSourceBounds)를 화면 비율로 웹에 넘겨, 그 자리에서 커지며 펼쳐져요
 * · 뒤로 가기 → 웹이 위젯 자리로 작아지는 연출을 한 뒤 GrumSolar.close() 로 닫아요
 * · 앱을 열거나 홈 버튼을 눌러 화면이 가려지면(onStop) 바로 접혀요 — 남아서 떠 있지 않게
 */
public class SolarActivity extends BridgeActivity {
    private boolean ready = false;
    private boolean closing = false;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(GrumLauncherPlugin.class);   // 앱 목록·실행
        registerPlugin(GrumOverlayPlugin.class);    // ✋ 손 시뮬레이션 켜기/끄기
        registerPlugin(GrumVoicePlugin.class);      // 🔊 짧은 안내
        registerPlugin(GrumSolarPlugin.class);      // 🪐 창 닫기
        super.onCreate(savedInstanceState);
        try { overridePendingTransition(0, 0); } catch (Throwable ignored) { }
        see_through();
        ready = true;
        try {
            WebView wv = getBridge() == null ? null : getBridge().getWebView();
            if (wv != null) {
                wv.setBackgroundColor(Color.TRANSPARENT);
                wv.loadUrl(getBridge().getLocalUrl() + "/index.html?solar=1" + boundsQuery(getIntent()));
            }
        } catch (Throwable ignored) { }
    }

    /** 창·바탕·웹뷰를 모두 투명하게 (BridgeActivity 가 불투명 테마를 다시 입혀서 여기서 한 번 더 지워요) */
    private void see_through() {
        try {
            Window w = getWindow();
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowCompat.setDecorFitsSystemWindows(w, false);
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= 29) w.setNavigationBarContrastEnforced(false);
            View content = findViewById(android.R.id.content);
            if (content != null) content.setBackgroundColor(Color.TRANSPARENT);
            if (content instanceof android.view.ViewGroup && ((android.view.ViewGroup) content).getChildCount() > 0) {
                ((android.view.ViewGroup) content).getChildAt(0).setBackgroundColor(Color.TRANSPARENT);
            }
        } catch (Throwable ignored) { }
    }

    /** 위젯을 누른 자리 → 화면 비율(0~1) 쿼리 (&bx=&by=&bw=&bh=) */
    private String boundsQuery(Intent it) {
        try {
            Rect b = it == null ? null : it.getSourceBounds();
            if (b == null || b.width() <= 0 || b.height() <= 0) return "";
            float W, H;
            if (Build.VERSION.SDK_INT >= 30) {
                Rect r = getWindowManager().getCurrentWindowMetrics().getBounds();
                W = r.width(); H = r.height();
            } else {
                DisplayMetrics dm = new DisplayMetrics();
                getWindowManager().getDefaultDisplay().getRealMetrics(dm);
                W = dm.widthPixels; H = dm.heightPixels;
            }
            if (W <= 0 || H <= 0) return "";
            return String.format(Locale.US, "&bx=%.4f&by=%.4f&bw=%.4f&bh=%.4f",
                b.left / W, b.top / H, b.width() / W, b.height() / H);
        } catch (Throwable e) { return ""; }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (!ready || intent == null) return;   // 처음 만들 때(BridgeActivity.load)도 여기로 와요 — 그땐 무시
        setIntent(intent);
        closing = false;
        // 이미 떠 있는데 위젯을 또 누르면: 그 자리에서 다시 펼쳐요
        String q = boundsQuery(intent);
        StringBuilder js = new StringBuilder("window.grumSolarOpen&&window.grumSolarOpen(");
        if (q.isEmpty()) js.append("null");
        else {
            String[] kv = q.substring(1).split("&");
            js.append('{');
            for (int i = 0; i < kv.length; i++) {
                String[] p = kv[i].split("=");
                if (p.length != 2) continue;
                if (js.charAt(js.length() - 1) != '{') js.append(',');
                js.append(p[0]).append(':').append(p[1]);
            }
            js.append('}');
        }
        js.append(')');
        runJs(js.toString());
    }

    private void runJs(String js) {
        try {
            if (getBridge() != null && getBridge().getWebView() != null) getBridge().getWebView().evaluateJavascript(js, null);
        } catch (Throwable ignored) { }
    }

    /** 뒤로 가기: 위젯 자리로 작아지며 접혀요 (웹이 대답하지 않으면 0.9초 뒤 그냥 닫아요) */
    @Override
    public void onBackPressed() {
        if (closing) { finishNow(); return; }
        closing = true;
        runJs("window.grumSolarClose&&window.grumSolarClose()");
        ui.postDelayed(this::finishNow, 900L);
    }

    /** 앱을 열었거나 홈 버튼으로 가려지면 남지 않고 바로 접혀요 */
    @Override
    public void onStop() {
        super.onStop();
        if (!isChangingConfigurations() && !isFinishing()) finishNow();
    }

    void finishNow() {
        if (isFinishing() || isDestroyed()) return;
        closing = true;
        try { finish(); } catch (Throwable ignored) { }
        try { overridePendingTransition(0, 0); } catch (Throwable ignored) { }
    }

    @Override
    public void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
