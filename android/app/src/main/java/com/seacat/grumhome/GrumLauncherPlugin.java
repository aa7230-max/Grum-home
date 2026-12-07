package com.seacat.grumhome;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.util.LruCache;
import android.net.Uri;
import android.provider.Settings;
import android.util.Base64;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 🪐 홀로그램 런처의 폰 쪽 문.
 *
 * 앱 목록·아이콘은 폰 안에서만 읽고 어디로도 보내지 않아요. 주인이 런처에서 아이콘을 누를 때만 앱을 엽니다.
 *
 * JS(window.Capacitor.registerPlugin('GrumLauncher')):
 *   apps({ icons:true, size:96 })  -> { apps:[{label,pkg,act,icon,kind,sys,self,installedAt,updatedAt}] }
 *                                    installedAt/updatedAt = 처음 깐 시각·마지막 업데이트 시각(ms, 못 읽으면 -1)
 *   icons({ pkgs:[…], size:96 })   -> { icons:{ pkg: PNG data URL } }  (아이콘만 따로, 작게 나눠 받기)
 *   launchApp({ pkg, act })        그 앱의 첫 화면 열기
 *   openUrl({ url })               http/https 주소를 브라우저로 (검색)
 *   search({ q, where })           where = web | youtube | naver | daum | store
 *   homeState()                    -> { default: 지금 이 앱이 기본 홈인지 }
 *   homeSettings()                 폰의 \"홈 앱\" 설정 화면
 *   launchMode()                   -> { home: 홈 버튼으로 열렸는지, open: \"magic\" 같은 요청 }
 *   openLauncher()                 구름을 홈 화면(런처)으로 열기
 *   openInApp({ open })            구름 앱 안의 화면( magic = 소드 월드, notespace = 노트 스페이스, chat = 대화 )
 *   ring() / ringClose()           다른 앱 위의 홀로그램 커맨드 링 켜기/끄기
 *   appInfo({ pkg })               그 앱의 설정 화면
 *   uninstallApp({ pkg })          그 앱의 안드로이드 삭제 확인 창 (자기 자신은 거부: self)
 *   openSystemSetting({action,pkg}) 검색한 낱말의 폰 설정 화면 (security·wifi·battery …)
 */
@CapacitorPlugin(name = "GrumLauncher")
public class GrumLauncherPlugin extends Plugin {

    static final String PREFS = "grum_launcher";
    static final String KEY_HOME = "home";   // 이번에 홈 버튼으로 열렸는지
    static final String KEY_OPEN = "open";   // 열어 달라는 화면 (magic, notespace, chat …)

    /** MainActivity 가 부를 때 쓰는 이름들 (홈/앱 어느 쪽으로 열렸는지 기억해요) */
    static void rememberLaunch(Context c, Intent intent) {
        if (c == null || intent == null) return;
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> cats = intent.getCategories();
        boolean home = cats != null && cats.contains(Intent.CATEGORY_HOME);
        String open = intent.getStringExtra("grum_open");
        SharedPreferences.Editor e = sp.edit().putBoolean(KEY_HOME, home);
        if (open != null) e.putString(KEY_OPEN, open);
        e.apply();
        // 같은 요청이 다시 들어오지 않게 지워요
        try { intent.removeExtra("grum_open"); } catch (Exception ignored) { }
    }

    /** 아이콘 PNG 는 한 번 구운 것을 기억해 둬요 (홈 화면을 다시 열 때 수백 장을 또 굽지 않게). */
    static final LruCache<String, String> ICON_CACHE = new LruCache<>(320);

    @PluginMethod
    public void apps(final PluginCall call) {
        final boolean icons = call.getBoolean("icons", true);
        final int size = Math.max(32, Math.min(256, call.getInt("size", 96)));
        final Context ctx = getContext();
        new Thread(() -> {
            try {
                JSObject out = new JSObject();
                out.put("apps", listApps(ctx, icons, size));
                call.resolve(out);
            } catch (Exception e) {
                call.reject("앱 목록을 읽지 못했어요");
            }
        }).start();
    }

    /**
     * 아이콘만 따로 받아요. 런처는 앱 목록을 먼저 그리고(빠름) 아이콘은 이걸로 조금씩 채워요.
     * 한 번에 수백 장을 넘기면 다리(브리지)가 무거워지므로 10~20개씩 나눠 부릅니다.
     */
    @PluginMethod
    public void icons(final PluginCall call) {
        final JSArray pkgs = call.getArray("pkgs");
        final int size = Math.max(32, Math.min(256, call.getInt("size", 96)));
        final Context ctx = getContext();
        new Thread(() -> {
            try {
                PackageManager pm = ctx.getPackageManager();
                JSObject map = new JSObject();
                if (pkgs != null) {
                    for (int i = 0; i < pkgs.length(); i++) {
                        String p = pkgs.getString(i);
                        if (p == null || p.isEmpty()) continue;
                        String ic = null;
                        try { ic = iconData(pm, p, activityIcon(pm, p), size); } catch (Exception ignored) { }
                        map.put(p, ic == null ? "" : ic);
                    }
                }
                JSObject out = new JSObject();
                out.put("icons", map);
                call.resolve(out);
            } catch (Exception e) {
                call.reject("아이콘을 읽지 못했어요");
            }
        }).start();
    }

    /** 그 앱의 첫 화면 아이콘 (런처에 보이는 그 그림). 없으면 앱 아이콘. */
    static Drawable activityIcon(PackageManager pm, String pkg) {
        try {
            Intent i = pm.getLaunchIntentForPackage(pkg);
            if (i != null && i.getComponent() != null) return pm.getActivityIcon(i.getComponent());
        } catch (Exception ignored) { }
        try { return pm.getApplicationIcon(pkg); } catch (Exception e) { return null; }
    }

    /**
     * 홈 화면에 세울 앱 목록: 라벨·패키지·첫 화면·아이콘(PNG data URL)·종류·설치/업데이트 시각.
     *
     * 🪐 구름 홈 자기 자신(com.seacat.grumhome)도 목록에 넣어요 — 서랍에서 구름 홈 아이콘을 찾을 수 있게.
     * (자기 자신을 빼면 "내가 쓰는 홈 앱"이 앱 목록에서 사라져요. self=true 로 표시해 둡니다.)
     */
    static JSArray listApps(Context ctx, boolean icons, int size) {
        PackageManager pm = ctx.getPackageManager();
        Intent m = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> rs = pm.queryIntentActivities(m, 0);
        List<JSObject> rows = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String me = ctx.getPackageName();
        for (ResolveInfo r : rs) {
            if (r.activityInfo == null) continue;
            String p = r.activityInfo.packageName;
            if (!seen.add(p)) continue;               // 한 앱이 화면을 여럿 열어도 한 번만
            JSObject o = new JSObject();
            String label = String.valueOf(r.loadLabel(pm));
            o.put("label", label);
            o.put("pkg", p);
            o.put("act", r.activityInfo.name);
            o.put("kind", kindOf(p, label));
            o.put("sys", isSystem(pm, p));
            if (p.equals(me)) o.put("self", true);
            // 🆕 최신 다운 앱: 처음 깐 시각·마지막 업데이트 시각(ms). 읽지 못하면 -1
            long ins = -1, upd = -1;
            try {
                PackageInfo pi = pm.getPackageInfo(p, 0);
                ins = pi.firstInstallTime;
                upd = pi.lastUpdateTime;
            } catch (Exception ignored) { }
            o.put("installedAt", ins);
            o.put("updatedAt", upd);
            if (icons) { String ic = iconData(pm, p, r.loadIcon(pm), size); if (ic != null && !ic.isEmpty()) o.put("icon", ic); }
            rows.add(o);
        }
        Collections.sort(rows, (a, b) -> a.getString("label", "").compareToIgnoreCase(b.getString("label", "")));
        JSArray arr = new JSArray();
        for (JSObject o : rows) arr.put(o);
        return arr;
    }

    @PluginMethod
    public void launchApp(PluginCall call) {
        String pkg = call.getString("pkg", "");
        String act = call.getString("act", "");
        if (pkg == null || pkg.isEmpty()) { call.reject("pkg 가 필요해요"); return; }
        Intent launch = null;
        if (act != null && !act.isEmpty()) {
            launch = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(new ComponentName(pkg, act));
        }
        if (launch == null) launch = getContext().getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch == null) { call.reject("not_installed"); return; }
        try {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            getContext().startActivity(launch);
            call.resolve();
        } catch (Exception e) {
            // 콤포넌트로 못 열면(런처에 없는 화면 등) 그 앱의 기본 실행 화면으로 한 번 더 시도해요
            Intent fallback = null;
            try { fallback = getContext().getPackageManager().getLaunchIntentForPackage(pkg); } catch (Exception ignored) { }
            if (fallback != null && fallback != launch) {
                try {
                    fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                    getContext().startActivity(fallback);
                    call.resolve();
                    return;
                } catch (Exception ignored) { }
            }
            call.reject("앱을 열지 못했어요");
        }
    }

    @PluginMethod
    public void openUrl(PluginCall call) {
        String url = call.getString("url", "");
        if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) { call.reject("bad_url"); return; }
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { getContext().startActivity(i); call.resolve(); }
        catch (Exception e) { call.reject("브라우저를 열지 못했어요"); }
    }

    /** 검색: where 를 주면 그 사이트에서, 없으면 구글에서 찾아요. */
    @PluginMethod
    public void search(PluginCall call) {
        String q = call.getString("q", "");
        String where = call.getString("where", "web");
        if (q == null || q.trim().isEmpty()) { call.reject("q 가 필요해요"); return; }
        String e = Uri.encode(q.trim());
        String url;
        switch (where == null ? "web" : where) {
            case "youtube": url = "https://www.youtube.com/results?search_query=" + e; break;
            case "naver": url = "https://m.search.naver.com/search.naver?query=" + e; break;
            case "daum": url = "https://m.search.daum.net/search?q=" + e; break;
            case "store": url = "https://play.google.com/store/search?q=" + e + "&c=apps"; break;
            case "map": url = "https://map.naver.com/p/search/" + e; break;
            default: url = "https://www.google.com/search?q=" + e;
        }
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { getContext().startActivity(i); call.resolve(); }
        catch (Exception ex) { call.reject("검색 화면을 열지 못했어요"); }
    }

    @PluginMethod
    public void homeState(PluginCall call) {
        PackageManager pm = getContext().getPackageManager();
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo r = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        boolean mine = r != null && r.activityInfo != null && getContext().getPackageName().equals(r.activityInfo.packageName);
        JSObject o = new JSObject();
        o.put("default", mine);
        call.resolve(o);
    }

    @PluginMethod
    public void homeSettings(PluginCall call) {
        Intent i = new Intent(Settings.ACTION_HOME_SETTINGS);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { getContext().startActivity(i); call.resolve(); }
        catch (Exception e) {
            try { startSettings(); call.resolve(); }
            catch (Exception e2) { call.reject("설정을 열지 못했어요"); }
        }
    }

    private void startSettings() {
        Intent i = new Intent(Settings.ACTION_SETTINGS);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(i);
    }

    /**
     * 🧭 런처 화면이 살아 있는지 알려 줘요 (launcher.html 이 켜면서/떠나면서 부릅니다).
     * true 인 동안에는 MainActivity 가 뒤로가기를 런처 안에서만 처리해 **대화창(index.html)을 꺼내지 않아요.**
     */
    @PluginMethod
    public void launcherActive(PluginCall call) {
        MainActivity.launcherActive = call.getBoolean("on", false);
        call.resolve();
    }

    @PluginMethod
    public void launchMode(PluginCall call) {
        SharedPreferences sp = getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSObject o = new JSObject();
        o.put("home", sp.getBoolean(KEY_HOME, false));
        o.put("open", sp.getString(KEY_OPEN, ""));
        if (!sp.getString(KEY_OPEN, "").isEmpty()) sp.edit().remove(KEY_OPEN).apply();
        call.resolve(o);
    }

    @PluginMethod
    public void openLauncher(PluginCall call) {
        Intent i = new Intent(getContext(), MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.putExtra("grum_launcher", true);
        getContext().startActivity(i);
        call.resolve();
    }

    @PluginMethod
    public void openInApp(PluginCall call) {
        String open = call.getString("open", "chat");
        Intent i = new Intent(getContext(), MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.putExtra("grum_open", open == null ? "chat" : open);
        getContext().startActivity(i);
        call.resolve();
    }

    /**
     * ☁️ 설치된 구름 앱(com.seacat.clover)을 그 화면으로 열어요. 이 앱에는 대화창이 없어요.
     * open = chat | note | magic, ask = 물어볼 말(있으면 클립보드에 복사해 두고 그렇다고 알려 줘요).
     */
    @PluginMethod
    public void openClover(PluginCall call) {
        Context c = getContext();
        String open = call.getString("open", "chat");
        String ask = String.valueOf(call.getString("ask", ""));
        String pkg = CLOVER;
        PackageManager pm = c.getPackageManager();
        Intent i = null;
        try { i = pm.getLaunchIntentForPackage(pkg); } catch (Exception ignored) { }
        if (i == null) { call.reject("not_installed"); return; }
        if (open != null && !open.isEmpty()) i.putExtra("grum_open", open);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        boolean clip = false;
        if (ask != null && !ask.trim().isEmpty()) {
            try {
                android.content.ClipboardManager cb = (android.content.ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cb != null) { cb.setPrimaryClip(android.content.ClipData.newPlainText("구름에게", ask.trim())); clip = true; }
            } catch (Exception ignored) { }
        }
        try {
            c.startActivity(i);
            JSObject o = new JSObject(); o.put("ok", true); o.put("clip", clip);
            call.resolve(o);
        } catch (Exception e) { call.reject("open_failed"); }
    }

    /** ☁️ 구름 앱이 깔려 있는지 + 판 번호 */
    @PluginMethod
    public void appInstalled(PluginCall call) {
        Context c = getContext();
        String pkg = call.getString("pkg", CLOVER);
        JSObject o = new JSObject();
        try {
            android.content.pm.PackageInfo pi = c.getPackageManager().getPackageInfo(pkg, 0);
            o.put("installed", true);
            o.put("version", String.valueOf(pi.versionName));
        } catch (Exception e) { o.put("installed", false); o.put("version", ""); }
        call.resolve(o);
    }

    /** 📅 폰 캘린더(삼성·구글)의 앞으로 N일 일정을 그대로 돌려줘요. 서버를 거치지 않아요. */
    @PluginMethod
    public void calendar(PluginCall call) {
        int days = Math.max(1, Math.min(90, call.getInt("days", 45)));
        try {
            JSObject o = new JSObject();
            o.put("granted", CalendarReader.granted(getContext()));
            o.put("events", CalendarReader.nextDays(getContext(), days));
            call.resolve(o);
        } catch (Exception e) { call.reject("calendar_failed"); }
    }

    /** 🌤 날씨를 물어볼 자리: 마지막으로 알려진 위치(대략). 없으면 사는 곳(시흥) 기준. */
    @PluginMethod
    public void weatherPlace(PluginCall call) {
        Context c = getContext();
        JSObject o = new JSObject();
        double lat = 37.3793, lon = 126.8570;
        String place = "시흥";
        try {
            if (androidx.core.content.ContextCompat.checkSelfPermission(c, android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                android.location.LocationManager lm = (android.location.LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
                android.location.Location l = null;
                if (lm != null) {
                    for (String p : new String[]{android.location.LocationManager.NETWORK_PROVIDER, android.location.LocationManager.GPS_PROVIDER}) {
                        try { l = lm.getLastKnownLocation(p); } catch (Exception ignored) { }
                        if (l != null) break;
                    }
                }
                if (l != null) { lat = l.getLatitude(); lon = l.getLongitude(); place = "지금 있는 곳"; }
            }
        } catch (Exception ignored) { }
        o.put("lat", lat); o.put("lon", lon); o.put("place", place);
        call.resolve(o);
    }

    /** 🔔 알림 창 내리기 (접근성 서비스를 켜 두면 동작해요) */
    @PluginMethod
    public void expandNotifications(PluginCall call) {
        String r = GrumAgentService.performGlobalNotifications();
        JSObject o = new JSObject();
        o.put("ok", r == null || r.isEmpty());
        o.put("why", r == null ? "" : r);
        call.resolve(o);
    }

    /** ☁️ 구름 앱(AI·대화·목소리)의 패키지 이름. 이 앱은 대화창이 없어 늘 이 앱으로 넘겨 줘요. */
    static final String CLOVER = "com.seacat.clover";

    @PluginMethod
    public void appInfo(PluginCall call) {
        String pkg = call.getString("pkg", "");
        if (pkg == null || pkg.isEmpty()) { call.reject("pkg 가 필요해요"); return; }
        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { getContext().startActivity(i); call.resolve(); }
        catch (Exception e) { call.reject("설정 화면을 열지 못했어요"); }
    }

    /**
     * 🗑️ 앱 제거: 안드로이드 표준 삭제 확인 창(ACTION_DELETE)을 띄워요.
     * 실제로 지우는 건 주인이 그 창에서 한 번 더 눌러야 해요 — 런처가 대신 지우지 않아요.
     * 런처 자기 자신은 지우지 못하게 막아요 (기본 홈으로 쓰는 중이면 홈이 사라져요).
     */
    @PluginMethod
    public void uninstallApp(PluginCall call) {
        String pkg = call.getString("pkg", "");
        if (pkg == null || pkg.isEmpty()) { call.reject("pkg 가 필요해요"); return; }
        if (pkg.equals(getContext().getPackageName())) { call.reject("self"); return; }
        Intent i = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { getContext().startActivity(i); call.resolve(); }
        catch (Exception e) { call.reject("삭제 화면을 열지 못했어요"); }
    }

    // ── ⚙️ 시스템 설정 바로가기 ──

    /**
     * 검색창에서 "보안"·"와이파이" 같은 낱말을 넣었을 때 바로 그 설정 화면을 열어요.
     * 기기에 그 화면이 없으면 비슷한 상위 화면 → 설정 첫 화면 순서로 안전하게 내려가요.
     */
    @PluginMethod
    public void openSystemSetting(PluginCall call) {
        String key = call.getString("action", "settings");
        String pkg = call.getString("pkg", "");
        Context ctx = getContext();
        PackageManager pm = ctx.getPackageManager();
        for (String k : settingChain(key)) {
            Intent i = settingIntent(k, pkg);
            if (i == null) continue;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { if (i.resolveActivity(pm) == null) continue; } catch (Exception ignored) { continue; }
            try { ctx.startActivity(i); call.resolve(); return; }
            catch (Exception ignored) { }
        }
        // 마지막 그물: 설정 첫 화면
        try {
            ctx.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            call.resolve();
        } catch (Exception e) { call.reject("설정 화면을 열지 못했어요"); }
    }

    /** 설정 키 → 그 화면이 없을 때 내려갈 차례 (마지막은 늘 설정 첫 화면) */
    static String[] settingChain(String key) {
        String k = key == null ? "settings" : key;
        switch (k) {
            case "unknown_apps": return new String[] { "unknown_apps", "security", "settings" };
            case "overlay": return new String[] { "overlay", "apps", "settings" };
            case "default_apps": return new String[] { "default_apps", "home", "apps", "settings" };
            case "home": return new String[] { "home", "settings" };
            case "battery": return new String[] { "battery", "battery_opt", "apps", "settings" };
            case "battery_opt": return new String[] { "battery_opt", "battery", "settings" };
            case "storage": return new String[] { "storage", "apps", "settings" };
            case "notification": return new String[] { "notification", "sound", "settings" };
            case "location": return new String[] { "location", "settings" };
            case "display": return new String[] { "display", "settings" };
            case "sound": return new String[] { "sound", "settings" };
            case "wifi": return new String[] { "wifi", "settings" };
            case "bluetooth": return new String[] { "bluetooth", "settings" };
            case "accessibility": return new String[] { "accessibility", "settings" };
            case "security": return new String[] { "security", "settings" };
            case "apps": return new String[] { "apps", "settings" };
            default: return new String[] { "settings" };
        }
    }

    /** 설정 키 → 인텐트. 모르는 키면 null */
    static Intent settingIntent(String key, String pkg) {
        if (key == null) return null;
        boolean hasPkg = pkg != null && !pkg.isEmpty();
        switch (key) {
            case "security": return new Intent(Settings.ACTION_SECURITY_SETTINGS);
            case "unknown_apps": {
                Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);
                if (hasPkg) i.setData(Uri.parse("package:" + pkg));
                return i;
            }
            case "overlay": {
                Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
                if (hasPkg) i.setData(Uri.parse("package:" + pkg));
                return i;
            }
            case "wifi": return new Intent(Settings.ACTION_WIFI_SETTINGS);
            case "bluetooth": return new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
            case "accessibility": return new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            case "home": return new Intent(Settings.ACTION_HOME_SETTINGS);
            case "default_apps": return new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS);
            case "display": return new Intent(Settings.ACTION_DISPLAY_SETTINGS);
            case "sound": return new Intent(Settings.ACTION_SOUND_SETTINGS);
            // API 30+ '모든 앱 알림' 화면. 없는 기기면 아래 차례에 따라 소리 설정 → 설정 첫 화면으로 내려가요
            case "notification": return new Intent("android.settings.ALL_APPS_NOTIFICATION_SETTINGS");
            case "battery": return new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS);
            case "battery_opt": return new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
            case "location": return new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
            case "apps": return new Intent(Settings.ACTION_APPLICATION_SETTINGS);
            case "storage": return new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS);
            case "settings": return new Intent(Settings.ACTION_SETTINGS);
            default: return null;
        }
    }

    // ── 작은 도우미들 ──

    private static boolean isSystem(PackageManager pm, String pkg) {
        try {
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        } catch (Exception e) { return true; }
    }

    /** 홈 화면이 독·분류에 쓸 수 있게 앱 종류를 대충 나눠요 (틀려도 그냥 아이콘으로 보여요). */
    static String kindOf(String pkg, String label) {
        String p = pkg == null ? "" : pkg;
        String l = label == null ? "" : label;
        if (p.equals("com.kakao.talk") || p.contains("messaging") || p.contains("mms") || l.contains("메시지") || l.contains("문자")) return "sms";
        if (p.contains("dialer") || p.contains("phone") && !p.contains("headset") || l.equals("전화")) return "phone";
        if (p.contains("camera") || l.contains("카메라")) return "camera";
        if (p.contains("chrome") || p.contains("sbrowser") || p.contains("browser") || p.contains("firefox")) return "browser";
        if (p.equals("com.android.vending")) return "store";
        if (p.contains("youtube")) return "video";
        if (p.contains("music") || p.contains("spotify") || p.contains("melon")) return "music";
        if (p.contains("gallery") || p.contains("photos") || l.contains("갤러리")) return "gallery";
        if (p.contains("gm") && p.endsWith(".gm") || p.contains("mail") || l.contains("메일")) return "mail";
        if (p.contains("map") || l.contains("지도")) return "map";
        if (p.contains("calendar") || l.contains("캘린더") || l.contains("달력")) return "calendar";
        if (p.equals("com.android.settings")) return "settings";
        if (p.contains("clock") || l.contains("시계") || l.contains("알람")) return "clock";
        if (p.contains("calculator") || l.contains("계산기")) return "calc";
        return "app";
    }

    /**
     * 아이콘을 size×size PNG data URL 로 (적응형 아이콘도 실제 홈 화면처럼 담아요).
     *
     * 적응형 아이콘(Android 8+)은 108×108dp 캔버스 중 가운데 72×72dp 만 홈 화면에 보여요.
     * 그냥 108 전체를 그리면 그림이 작아지고 색 배경만 넓게 남아서, 홈 화면의 그 아이콘과
     * 달라 보입니다. 그래서 72dp 가 꽉 차게 키워 그리고 가운데만 담아요.
     */
    static String iconData(PackageManager pm, String pkg, Drawable d, int s) {
        String key = (pkg == null ? "?" : pkg) + "@" + s;
        String hit = ICON_CACHE.get(key);
        if (hit != null) return hit.isEmpty() ? null : hit;
        String out = null;
        try {
            Drawable dd = d;
            if (dd == null && pm != null && pkg != null) dd = activityIcon(pm, pkg);
            if (dd != null) out = bake(dd, s);
        } catch (Throwable t) {
            out = null;
        }
        ICON_CACHE.put(key, out == null ? "" : out);
        return out;
    }

    /** 예전 이름 (다른 곳에서 부를 수 있어요) */
    static String iconData(Drawable d, int s) {
        return iconData(null, null, d, s);
    }

    static String bake(Drawable d, int s) {
        Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        try {
            if (d instanceof AdaptiveIconDrawable) {
                // 108dp 중 보이는 72dp 를 s 에 꽉 채워요
                int full = Math.round(s * 1.5f);
                int off = (full - s) / 2;
                d.setBounds(-off, -off, full - off, full - off);
            } else {
                d.setBounds(0, 0, s, s);
            }
            d.draw(c);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            return "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        } finally {
            bmp.recycle();
        }
    }
}
