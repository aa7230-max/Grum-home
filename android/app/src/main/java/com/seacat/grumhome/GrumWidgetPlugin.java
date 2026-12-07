package com.seacat.grumhome;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;

import androidx.activity.result.ActivityResult;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 🧩 폰에 설치된 진짜 안드로이드 위젯(삼성 캘린더·에브리타임·날씨 등)을 구름 홈 위에 올려요.
 *
 * 웹 화면(WebView)은 네이티브 뷰를 그릴 수 없어서, 화면 위에 투명한 네이티브 판(layer)을 하나 얹고
 * 그 위에 AppWidgetHostView 를 놓아요. 웹 쪽(launcher.js)이 지금 보이는 칸의 위치(px)를 알려 주면
 * 그 자리에 정확히 놓고, 홈 페이지를 벗어나면(GONE) 숨겨요.
 *
 * JS(window.Capacitor.registerPlugin('GrumWidgets')):
 *   ping()                                 -> { on:true }
 *   list()                                 -> { widgets:[{pkg,cls,label,minW,minH,resize}] }  (설치된 위젯 목록)
 *   pick()                                 -> ACTION_APPWIDGET_PICK → 고른 위젯을 바인딩/설정까지 마치고 {id,pkg,label}
 *   place({ id, x, y, w, h, visible })     -> 그 자리에 놓기 (x/y/w/h 는 웹 CSS px)
 *   sync({ list:[{id,x,y,w,h,visible}] })  -> 여러 개를 한 번에
 *   remove({ id })                         -> 위젯 지우기
 */
@CapacitorPlugin(name = "GrumWidgets")
public class GrumWidgetPlugin extends Plugin {

    static final String PREFS = "grum_widgets";
    static final String KEY_IDS = "ids";
    static final int HOST_ID = 0x6C6F7665;   // 'love' — 이 앱만 쓰는 위젯 호스트 번호
    static final String TAG = "GrumWidgets";

    /** 화면 위에 얹는 투명한 네이티브 판 (MainActivity 가 만들어 줘요) */
    static FrameLayout layer = null;
    /** 마지막 실패 이유 — 웹이 화면에 그대로 보여 줘요 (조용히 삼키지 않기) */
    static volatile String lastErr = "";
    static void note(String where, Throwable t) { lastErr = where + (t == null ? "" : ": " + t); Log.w(TAG, lastErr); }

    private AppWidgetHost host;
    private final List<Integer> ids = new ArrayList<>();

    @Override public void load() {
        super.load();
        ensureHost();
    }

    /** 위젯 호스트 준비 — 앱이 다시 켜질 때마다 부르면 좋아요 (죽었다 살아나도 놓친 업데이트를 다시 받아요) */
    private void ensureHost() {
        if (host != null) return;
        try {
            host = new AppWidgetHost(getContext(), HOST_ID);
            host.startListening();
            SharedPreferences sp = getContext().getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
            String raw = sp.getString(KEY_IDS, "[]");
            JSONArray a = new JSONArray(raw);
            for (int i = 0; i < a.length(); i++) { int id = a.getInt(i); if (!ids.contains(id)) ids.add(id); }
        } catch (Throwable t) { host = null; Log.w(TAG, "host_unavailable: " + t); }
    }

    /**
     * 위젯 판(레이어)을 화면 맨 앞에 확실히 올려요.
     * 웹뷰(WebView)는 Capacitor 가 content 안에 먼저 넣어 두므로, 이 판을 마지막(가장 앞) 자식으로 붙이고
     * bringToFront 로 다시 한 번 올려요. 판 자체는 클릭·포커스를 받지 않아서, 위젯이 없는 빈 곳의 손은 웹으로 그대로 지나가요.
     */
    static void ensureLayer(Activity act) {
        if (act == null) return;
        try {
            ViewGroup content = act.findViewById(android.R.id.content);
            if (content == null) { lastErr = "layer_no_content"; return; }
            if (layer == null) {
                FrameLayout fl = new FrameLayout(act);
                fl.setClipChildren(true);
                fl.setClickable(false);
                fl.setFocusable(false);
                fl.setFocusableInTouchMode(false);
                fl.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                fl.setBackgroundColor(0x00000000);
                layer = fl;
            }
            // 액티비티가 다시 만들어졌으면(회전·재시작) 예전 화면에 붙어 있는 판을 떼고 지금 화면에 다시 붙여요.
            ViewParent par = layer.getParent();
            if (par != null && par != content) {
                try { ((ViewGroup) par).removeView(layer); } catch (Throwable ignored) { }
                par = layer.getParent();
            }
            if (par == null) {
                content.addView(layer, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            layer.setVisibility(View.VISIBLE);
            layer.setElevation(20f);
            layer.setTranslationZ(20f);
            layer.bringToFront();

            // 웹뷰(WebView)가 담긴 부모 바로 위에 오도록 한 번 더 확인해요.
            ViewGroup webHolder = null;
            try {
                View wv = act.getWindow() != null ? act.getWindow().peekDecorView() : null;
                if (wv != null) webHolder = (ViewGroup) wv;
            } catch (Throwable ignored) { }
            if (webHolder != null && layer.getParent() == content) layer.bringToFront();
        } catch (Throwable t) { lastErr = "layer_failed: " + t; Log.w(TAG, "layer_failed: " + t); }
    }

    /** 앱이 앞으로 나올 때마다: 위젯 판을 맨 앞으로 + 위젯 업데이트 다시 듣기 */
    static void onAppStart(Activity act) {
        ensureLayer(act);
    }

    private void startListening() {
        try { if (host != null) host.startListening(); } catch (Throwable ignored) { }
    }

    @PluginMethod public void ping(PluginCall call) {
        JSObject o = new JSObject();
        o.put("on", host != null);
        call.resolve(o);
    }

    /** 설치된 위젯(제공자) 목록 — 시스템 기본 위젯까지 모두 나와요 */
    @PluginMethod public void list(PluginCall call) {
        JSArray out = new JSArray();
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(getContext());
            for (AppWidgetProviderInfo p : m.getInstalledProviders()) {
                JSObject o = new JSObject();
                o.put("pkg", p.provider.getPackageName());
                o.put("cls", p.provider.getClassName());
                o.put("label", String.valueOf(p.loadLabel(getContext().getPackageManager())));
                o.put("minW", p.minWidth);
                o.put("minH", p.minHeight);
                o.put("resize", p.resizeMode);
                out.put(o);
            }
        } catch (Throwable t) { /* 목록을 못 읽어도 고르기 창은 따로 떠요 */ }
        JSObject r = new JSObject();
        r.put("widgets", out);
        call.resolve(r);
    }

    /** 폰 기본 '위젯 고르기' 창 — 고르면 그 위젯을 이 홈에 붙여요 */
    @PluginMethod public void pick(PluginCall call) {
        if (host == null) { call.reject("widget_host_unavailable"); return; }
        try {
            int id = host.allocateAppWidgetId();
            Intent i = new Intent(AppWidgetManager.ACTION_APPWIDGET_PICK);
            i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            startActivityForResult(call, i, "picked");
        } catch (Throwable t) {
            call.reject("pick_failed: " + t.getMessage());
        }
    }

    @ActivityCallback
    private void picked(PluginCall call, ActivityResult res) {
        if (call == null) return;
        try {
            Intent data = res.getData();
            int id = data == null ? -1 : data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1);
            if (id < 0) { call.reject("canceled"); return; }
            AppWidgetManager m = AppWidgetManager.getInstance(getContext());
            AppWidgetProviderInfo info = m.getAppWidgetInfo(id);
            if (info == null) {
                // 아직 붙지 않은 위젯이에요 — 제공자를 찾아 바인딩을 요청해요
                ComponentName cn = data == null ? null :
                        (ComponentName) data.getParcelableExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER);
                if (cn == null) { host.deleteAppWidgetId(id); call.reject("no_provider"); return; }
                bindOrAsk(call, id, cn);
                return;
            }
            finishAdd(call, id, info);
        } catch (Throwable t) {
            call.reject("pick_result_failed: " + t.getMessage());
        }
    }

    /** BIND_APPWIDGET 권한이 있으면 바로, 없으면 주인에게 허락을 한 번 받아요 */
    private void bindOrAsk(PluginCall call, int id, ComponentName cn) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(getContext());
            boolean ok = m.bindAppWidgetIdIfAllowed(id, cn);
            if (ok) {
                AppWidgetProviderInfo info = m.getAppWidgetInfo(id);
                if (info == null) { host.deleteAppWidgetId(id); call.reject("no_info"); return; }
                finishAdd(call, id, info);
                return;
            }
            Intent bind = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
            bind.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            bind.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, cn);
            startActivityForResult(call, bind, "bound");
        } catch (Throwable t) {
            host.deleteAppWidgetId(id);
            call.reject("bind_failed: " + t.getMessage());
        }
    }

    @ActivityCallback
    private void bound(PluginCall call, ActivityResult res) {
        if (call == null) return;
        try {
            Intent data = res.getData();
            int id = data == null ? -1 : data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1);
            if (id < 0) { call.reject("canceled"); return; }
            AppWidgetProviderInfo info = AppWidgetManager.getInstance(getContext()).getAppWidgetInfo(id);
            if (info == null) { host.deleteAppWidgetId(id); call.reject("bind_denied"); return; }
            finishAdd(call, id, info);
        } catch (Throwable t) { call.reject("bind_result_failed: " + t.getMessage()); }
    }

    /** 위젯이 스스로 설정 화면(ACTION_APPWIDGET_CONFIGURE)을 요구하면 한 번 띄워요 */
    private void finishAdd(PluginCall call, int id, AppWidgetProviderInfo info) {
        if (info.configure != null) {
            try {
                Intent cfg = new Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE);
                cfg.setComponent(info.configure);
                cfg.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
                pending = new Pending(call, id, info);
                startActivityForResult(call, cfg, "configured");
                return;
            } catch (Throwable t) { /* 설정 화면을 못 열면 그냥 붙여요 */ }
        }
        added(call, id, info);
    }

    private static class Pending {
        final PluginCall call; final int id; final AppWidgetProviderInfo info;
        Pending(PluginCall c, int i, AppWidgetProviderInfo f) { call = c; id = i; info = f; }
    }
    private Pending pending;

    @ActivityCallback
    private void configured(PluginCall call, ActivityResult res) {
        Pending p = pending;
        pending = null;
        if (p == null) { if (call != null) call.reject("canceled"); return; }
        if (res.getResultCode() != Activity.RESULT_OK) { removeId(p.id); p.call.reject("canceled"); return; }
        added(p.call, p.id, p.info);
    }

    /** 위젯을 붙이고 웹에 알려 줘요 (처음 크기는 위젯이 요구하는 최소 크기) */
    private void added(PluginCall call, int id, AppWidgetProviderInfo info) {
        try {
            if (!ids.contains(id)) { ids.add(id); saveIds(); }
            int density = Math.max(1, Math.round(getContext().getResources().getDisplayMetrics().density));
            JSObject o = new JSObject();
            o.put("id", id);
            o.put("pkg", info.provider.getPackageName());
            o.put("label", String.valueOf(info.loadLabel(getContext().getPackageManager())));
            o.put("minW", info.minWidth);
            o.put("minH", info.minHeight);
            o.put("density", density);
            call.resolve(o);
        } catch (Throwable t) {
            call.reject("add_failed: " + t.getMessage());
        }
    }

    private void saveIds() {
        try {
            JSONArray a = new JSONArray();
            for (int i : ids) a.put(i);
            getContext().getSharedPreferences(PREFS, Activity.MODE_PRIVATE).edit().putString(KEY_IDS, a.toString()).apply();
        } catch (Throwable ignored) { }
    }

    /** 한 위젯을 그 자리에 (웹 CSS px 기준) */
    @PluginMethod public void place(PluginCall call) { sync(call); }

    @PluginMethod public void hide(PluginCall call) {
        try { if (layer != null) for (int i = 0; i < layer.getChildCount(); i++) layer.getChildAt(i).setVisibility(View.GONE); } catch (Throwable ignored) { }
        call.resolve();
    }

    /** 여러 위젯의 자리·보임을 한 번에 — 페이지를 넘기거나 서랍/시트가 열릴 때마다 불러요 */
    @PluginMethod public void sync(PluginCall call) {
        ensureHost();
        ensureLayer(getActivity());
        startListening();
        if (layer == null || host == null) { call.reject("widget_layer_unavailable"); return; }
        Activity act = getActivity();
        float density = act == null ? 1f : act.getResources().getDisplayMetrics().density;
        try {
            JSArray list = call.getArray("list");
            if (list == null && call.hasOption("id")) list = new JSArray();
            if (list != null && list.length() > 0) {
                for (int i = 0; i < list.length(); i++) {
                    JSONObject j = list.getJSONObject(i);
                    placeOne(j.optInt("id", -1), (float) j.optDouble("x", 0), (float) j.optDouble("y", 0),
                            (float) j.optDouble("w", 0), (float) j.optDouble("h", 0), j.optBoolean("visible", true), density);
                }
            } else if (call.hasOption("id")) {
                placeOne(call.getInt("id", -1), call.getFloat("x", 0f), call.getFloat("y", 0f),
                        call.getFloat("w", 0f), call.getFloat("h", 0f), !Boolean.FALSE.equals(call.getBoolean("visible", true)), density);
            }
            try { layer.setVisibility(View.VISIBLE); layer.bringToFront(); layer.requestLayout(); layer.invalidate(); } catch (Throwable ignored) { }
            JSObject ok = new JSObject();
            ok.put("ok", true);
            ok.put("err", lastErr == null ? "" : lastErr);
            ok.put("count", layer == null ? 0 : layer.getChildCount());
            call.resolve(ok);
        } catch (Throwable t) {
            call.reject("sync_failed: " + t.getMessage());
        }
    }

    /** 진단: 이 자리에 진짜 네이티브 위젯 뷰가 붙어 있는지 (웹이 '투명한 빈 위젯'을 알아채고 다시 붙이게) */
    @PluginMethod public void state(PluginCall call) {
        JSArray out = new JSArray();
        try {
            if (layer != null) {
                for (int i = 0; i < layer.getChildCount(); i++) {
                    View c = layer.getChildAt(i);
                    JSObject o = new JSObject();
                    o.put("id", c.getId());
                    o.put("view", true);
                    o.put("visible", c.getVisibility() == View.VISIBLE);
                    o.put("w", c.getWidth());
                    o.put("h", c.getHeight());
                    o.put("child", c instanceof ViewGroup ? ((ViewGroup) c).getChildCount() : 1);
                    out.put(o);
                }
            }
            for (int id : ids) {
                boolean seen = false;
                for (int i = 0; i < out.length(); i++) { try { if (out.getJSONObject(i).optInt("id", -1) == id) { seen = true; break; } } catch (Throwable ignored) { } }
                if (seen) continue;
                JSObject o = new JSObject();
                o.put("id", id); o.put("view", false); o.put("visible", false); o.put("w", 0); o.put("h", 0); o.put("child", 0);
                out.put(o);
            }
        } catch (Throwable ignored) { }
        JSObject r = new JSObject();
        r.put("host", host != null);
        r.put("layer", layer != null);
        r.put("attached", layer != null && layer.getParent() != null);
        r.put("children", layer == null ? 0 : layer.getChildCount());
        r.put("err", lastErr == null ? "" : lastErr);
        r.put("list", out);
        call.resolve(r);
    }

    /** 위젯 뷰를 모두 버리고 다시 만들어요 (호스트가 죽었다 살아나 빈 화면만 남았을 때) */
    @PluginMethod public void refresh(PluginCall call) {
        ensureHost();
        ensureLayer(getActivity());
        startListening();
        try {
            if (layer != null) {
                for (int id : new ArrayList<>(delBtns.keySet())) dropDelete(id);
                for (int i = layer.getChildCount() - 1; i >= 0; i--) {
                    View c = layer.getChildAt(i);
                    if (c instanceof AppWidgetHostView) layer.removeViewAt(i);
                }
            }
            call.resolve();
        } catch (Throwable t) { call.reject("refresh_failed: " + t.getMessage()); }
    }

    private void placeOne(int id, float x, float y, float w, float h, boolean visible, float density) {
        if (id < 0) { lastErr = "place_no_id"; return; }
        if (layer == null) { lastErr = "place_no_layer"; return; }
        try {
            AppWidgetHostView v = find(id);
            if (v == null) v = makeView(id);
            if (v == null) return;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
            if (lp == null) lp = new FrameLayout.LayoutParams(0, 0, Gravity.TOP | Gravity.LEFT);
            lp.width = Math.max(1, Math.round(w * density));
            lp.height = Math.max(1, Math.round(h * density));
            lp.leftMargin = Math.round(x * density);
            lp.topMargin = Math.round(y * density);
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            v.setLayoutParams(lp);
            v.setVisibility(visible ? View.VISIBLE : View.GONE);
            if (visible) {
                v.setElevation(18f); v.setTranslationZ(18f);
                v.bringToFront();          // ✕ 버튼보다 살짝 아래에 오도록 판 맨 앞으로
                layer.bringToFront();
                final AppWidgetHostView fv = v;
                v.post(() -> { try { fv.requestLayout(); fv.invalidate(); } catch (Throwable ignored) { } });
            }
            placeDelete(id, Math.round(x * density), Math.round(y * density), Math.round(w * density), visible, density);
            if (visible && w > 1 && h > 1) {
                // 위젯이 '몇 dp 칸'으로 그릴지 알아야 삼성 캘린더 같은 위젯이 내용을 채워요.
                // (옵션을 먼저 알려 주고 updateAppWidgetSize 로 한 번 더 — 안 하면 빈(투명) 위젯으로 남아요)
                int dw = Math.max(1, Math.round(w)), dh = Math.max(1, Math.round(h));
                try {
                    AppWidgetManager m = AppWidgetManager.getInstance(getContext());
                    Bundle opt = new Bundle();
                    opt.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, dw);
                    opt.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, dw);
                    opt.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, dh);
                    opt.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, dh);
                    m.updateAppWidgetOptions(id, opt);
                    v.updateAppWidgetSize(opt, dw, dw, dh, dh);
                } catch (Throwable ignored) { }
                v.requestLayout();
                v.invalidate();
            }
        } catch (Throwable ignored) { }
    }

    private AppWidgetHostView find(int id) {
        if (layer == null) return null;
        for (int i = 0; i < layer.getChildCount(); i++) {
            View c = layer.getChildAt(i);
            if (c instanceof AppWidgetHostView && c.getId() == id) return (AppWidgetHostView) c;
        }
        return null;
    }

    /* ✕ 지우기 버튼은 위젯 '위에' 네이티브로 얹어요 — 웹의 ✕ 는 위젯에 가려 눌리지 않기 때문이에요. */
    private final java.util.HashMap<Integer, View> delBtns = new java.util.HashMap<>();

    private void placeDelete(int id, int xPx, int yPx, int wPx, boolean visible, float density) {
        try {
            View b = delBtns.get(id);
            if (b == null) {
                android.widget.TextView t = new android.widget.TextView(getContext());
                t.setText("\u2715");
                t.setTextSize(9.5f);
                t.setTextColor(0xCCD2F0FF);
                t.setGravity(Gravity.CENTER);
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                bg.setColor(0xB3061018);
                bg.setStroke(Math.max(1, Math.round(density)), 0x66A0C8E6);
                t.setBackground(bg);
                t.setOnClickListener(v -> {
                    int wid = id;
                    removeId(wid);
                    try {
                        JSObject o = new JSObject();
                        o.put("id", wid);
                        notifyListeners("removed", o);      // 웹이 배치에서도 빼도록
                    } catch (Throwable ignored) { }
                });
                delBtns.put(id, t);
                b = t;
                layer.addView(b);
            }
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    Math.max(1, Math.round(18 * density)), Math.max(1, Math.round(18 * density)), Gravity.TOP | Gravity.LEFT);
            lp.leftMargin = Math.max(0, xPx + wPx - Math.round(21 * density));
            lp.topMargin = Math.max(0, yPx + Math.round(4 * density));
            b.setLayoutParams(lp);
            b.setVisibility(visible ? View.VISIBLE : View.GONE);
            b.bringToFront();
        } catch (Throwable ignored) { }
    }

    private void dropDelete(int id) {
        try {
            View b = delBtns.remove(id);
            if (b != null && layer != null) layer.removeView(b);
        } catch (Throwable ignored) { }
    }

    private AppWidgetHostView makeView(int id) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(getContext());
            AppWidgetProviderInfo info = m.getAppWidgetInfo(id);
            if (info == null) { Log.w(TAG, "no_info id=" + id); return null; }
            AppWidgetHostView v = host.createView(getContext(), id, info);
            v.setAppWidget(id, info);
            v.setId(id);
            v.setPadding(0, 0, 0, 0);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(1, 1, Gravity.TOP | Gravity.LEFT);
            layer.addView(v, lp);
            v.setVisibility(View.GONE);
            pokeWidget(id, info);
            // 호스트가 늦게 듣기 시작해 첫 그림을 놓쳤을 수 있어요 — 조금 뒤 한 번 더 찔러요
            final int fid = id;
            v.postDelayed(() -> { try { pokeWidget(fid, info); } catch (Throwable ignored) { } }, 700);
            return v;
        } catch (Throwable t) { note("create_view_failed id=" + id, t); return null; }
    }

    /**
     * 위젯에게 "지금 한 번 그려서 보내 줘"라고 콕 찌르기.
     * 호스트가 늦게 듣기 시작하면 첫 업데이트를 놓쳐 위젯이 투명인 채로 남을 수 있어요.
     * 제공자에게 업데이트 방송을 한 번 보내 바로 내용을 받아 와요.
     */
    private void pokeWidget(int id, AppWidgetProviderInfo info) {
        try {
            Intent u = new Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE);
            u.setComponent(info.provider);
            u.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, new int[]{ id });
            getContext().sendBroadcast(u);
        } catch (Throwable ignored) { }
    }

    /** 🩺 진단: 무엇이 막혔는지 한 번에 — 웹이 토스트로 그대로 보여 줘요 */
    @PluginMethod public void diagnose(PluginCall call) {
        ensureHost();
        ensureLayer(getActivity());
        JSArray a = new JSArray();
        try {
            if (layer != null) for (int i = 0; i < layer.getChildCount(); i++) {
                View c = layer.getChildAt(i);
                JSObject o = new JSObject();
                o.put("id", c.getId());
                o.put("cls", c.getClass().getSimpleName());
                o.put("visible", c.getVisibility() == View.VISIBLE);
                o.put("w", c.getWidth());
                o.put("h", c.getHeight());
                a.put(o);
            }
        } catch (Throwable ignored) { }
        JSObject r = new JSObject();
        r.put("host", host != null);
        r.put("layer", layer != null);
        r.put("attached", layer != null && layer.getParent() != null);
        r.put("parent", layer != null && layer.getParent() != null ? layer.getParent().getClass().getSimpleName() : "");
        r.put("visible", layer != null && layer.getVisibility() == View.VISIBLE);
        r.put("ids", ids.size());
        r.put("err", lastErr == null ? "" : lastErr);
        r.put("children", a);
        call.resolve(r);
    }

    @PluginMethod public void remove(PluginCall call) {
        try {
            int id = call.getInt("id", -1);
            if (id >= 0) removeId(id);
            call.resolve();
        } catch (Throwable t) { call.reject("remove_failed: " + t.getMessage()); }
    }

    private void removeId(int id) {
        dropDelete(id);
        try {
            AppWidgetHostView v = find(id);
            if (v != null && layer != null) layer.removeView(v);
        } catch (Throwable ignored) { }
        try { if (host != null) host.deleteAppWidgetId(id); } catch (Throwable ignored) { }
        ids.remove(Integer.valueOf(id));
        saveIds();
    }

    @Override protected void handleOnDestroy() {
        try { if (host != null) host.stopListening(); } catch (Throwable ignored) { }
        super.handleOnDestroy();
    }
}
