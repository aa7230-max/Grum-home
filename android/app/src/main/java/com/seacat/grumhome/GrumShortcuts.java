package com.seacat.grumhome;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.graphics.drawable.Drawable;
import android.os.Process;
import android.os.UserHandle;
import android.os.UserManager;

import com.getcapacitor.JSObject;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 📌 (v1.0.22) 다른 앱이 보내는 '홈 화면에 바로가기 추가'를 받아 기억해요.
 *
 * 왜 필요한가요: 아이콘 꾸미기 앱처럼 ShortcutManager.requestPinShortcut 을 부르는 앱은
 * 기본 홈 앱이 ACTION_CONFIRM_PIN_SHORTCUT 을 받아 줘야 해요. v1.0.21 까지 구름 홈에는 그 길이
 * 없어서 isRequestPinShortcutSupported() 가 false 였고, "이 홈 화면 앱은 바로가기 추가를 지원하지 않아요"가 떴어요.
 *
 * 바로가기는 앱 목록에 '가짜 앱'처럼 끼워 넣어요. 키는 "sc:" 로 시작해요.
 *   · 홈·서랍·독·궤도·검색은 기존 앱 그대로 쓰고
 *   · 실행(launchApp)·아이콘(icons)·제거(uninstallApp)만 플러그인이 "sc:" 를 보고 따로 처리해요.
 *
 * 두 종류:
 *   pin    — Android 8+ 표준 (LauncherApps.startShortcut 으로 열어요)
 *   legacy — 옛 INSTALL_SHORTCUT 방송 (담겨 온 Intent 를 그대로 열어요)
 */
final class GrumShortcuts {
    private GrumShortcuts() { }

    static final String PREFIX = "sc:";
    private static final String PREFS = "grum_shortcuts";
    private static final String K_LIST = "list";
    private static final String K_NEW = "new";      // 아직 홈에 놓지 않은 새 바로가기 키
    static final int ICON_PX = 192;

    static boolean isKey(String k) { return k != null && k.startsWith(PREFIX); }

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    static synchronized List<JSONObject> all(Context c) {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString(K_LIST, "[]"));
            for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null) out.add(o); }
        } catch (Throwable ignored) { }
        return out;
    }

    private static void save(Context c, List<JSONObject> list) {
        JSONArray a = new JSONArray();
        for (JSONObject o : list) a.put(o);
        sp(c).edit().putString(K_LIST, a.toString()).apply();
    }

    static synchronized JSONObject find(Context c, String key) {
        for (JSONObject o : all(c)) if (key.equals(o.optString("key"))) return o;
        return null;
    }

    static String keyFor(String pkg, String id, long user) {
        return PREFIX + pkg + "/" + id + (user != 0 ? "@" + user : "");
    }

    /** 새 바로가기를 기억하고(같은 키면 덮어써요) 런처에 알려요. 키를 돌려줘요. */
    static synchronized String add(Context c, String kind, String pkg, String id, long user,
                                   String label, Drawable icon, String intentUri) {
        String key = kind.equals("pin") ? keyFor(pkg, id, user)
            : PREFIX + "legacy/" + Integer.toHexString((pkg + "|" + intentUri).hashCode());
        String iconData = null;
        try { if (icon != null) iconData = GrumLauncherPlugin.bake(icon, ICON_PX); } catch (Throwable ignored) { }
        try {
            JSONObject o = new JSONObject();
            o.put("key", key);
            o.put("kind", kind);
            o.put("pkg", pkg == null ? "" : pkg);
            o.put("id", id == null ? "" : id);
            o.put("user", user);
            o.put("label", label == null || label.isEmpty() ? "바로가기" : label);
            if (iconData != null) o.put("icon", iconData);
            if (intentUri != null) o.put("intent", intentUri);
            o.put("at", System.currentTimeMillis());
            List<JSONObject> list = all(c);
            boolean replaced = false;
            for (int i = 0; i < list.size(); i++) {
                if (key.equals(list.get(i).optString("key"))) { list.set(i, o); replaced = true; break; }
            }
            if (!replaced) list.add(o);
            save(c, list);
            // 홈에 아직 안 놓은 목록에 넣어요 (JS 가 takeNewShortcuts 로 가져가 빈칸에 놓아요)
            JSONArray nw = new JSONArray(sp(c).getString(K_NEW, "[]"));
            boolean has = false;
            for (int i = 0; i < nw.length(); i++) if (key.equals(nw.optString(i))) has = true;
            if (!has) nw.put(key);
            sp(c).edit().putString(K_NEW, nw.toString()).apply();
        } catch (Throwable ignored) { }
        GrumLauncherPlugin.forgetIcon(key);
        GrumLauncherPlugin.notePackageChange(c, "SHORTCUT_ADDED", key);
        return key;
    }

    /** 홈에 놓을 새 바로가기 키들을 넘기고 비워요 */
    static synchronized JSONArray takeNew(Context c) {
        JSONArray nw;
        try { nw = new JSONArray(sp(c).getString(K_NEW, "[]")); } catch (Throwable e) { nw = new JSONArray(); }
        sp(c).edit().putString(K_NEW, "[]").apply();
        return nw;
    }

    /** 바로가기 하나를 지워요 (표준 바로가기는 보낸 앱 쪽 고정도 풀어요) */
    static synchronized boolean remove(Context c, String key) {
        List<JSONObject> list = all(c);
        JSONObject hit = null;
        for (JSONObject o : list) if (key.equals(o.optString("key"))) { hit = o; break; }
        if (hit == null) return false;
        list.remove(hit);
        save(c, list);
        if ("pin".equals(hit.optString("kind"))) unpin(c, hit, list);
        GrumLauncherPlugin.forgetIcon(key);
        GrumLauncherPlugin.notePackageChange(c, "SHORTCUT_REMOVED", key);
        return true;
    }

    /** 그 앱이 지워지면 그 앱이 만든 바로가기도 함께 지워요 */
    static synchronized void dropPackage(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        List<JSONObject> list = all(c);
        boolean any = false;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (pkg.equals(list.get(i).optString("pkg"))) {
                GrumLauncherPlugin.forgetIcon(list.get(i).optString("key"));
                list.remove(i); any = true;
            }
        }
        if (any) save(c, list);
    }

    /** 남은 바로가기만 고정해 두라고 시스템에 알려요 (지운 건 고정이 풀려요) */
    private static void unpin(Context c, JSONObject gone, List<JSONObject> remaining) {
        try {
            LauncherApps la = c.getSystemService(LauncherApps.class);
            UserHandle uh = userOf(c, gone.optLong("user"));
            if (la == null || uh == null || !la.hasShortcutHostPermission()) return;
            String pkg = gone.optString("pkg");
            List<String> keep = new ArrayList<>();
            for (JSONObject o : remaining) {
                if ("pin".equals(o.optString("kind")) && pkg.equals(o.optString("pkg"))
                    && o.optLong("user") == gone.optLong("user")) keep.add(o.optString("id"));
            }
            la.pinShortcuts(pkg, keep, uh);
        } catch (Throwable ignored) { }
    }

    static UserHandle userOf(Context c, long serial) {
        try {
            if (serial == 0) return Process.myUserHandle();
            UserManager um = c.getSystemService(UserManager.class);
            return um == null ? null : um.getUserForSerialNumber(serial);
        } catch (Throwable e) { return null; }
    }

    static long serialOf(Context c, UserHandle uh) {
        try {
            if (uh == null || uh.equals(Process.myUserHandle())) return 0;
            UserManager um = c.getSystemService(UserManager.class);
            return um == null ? 0 : um.getSerialNumberForUser(uh);
        } catch (Throwable e) { return 0; }
    }

    /** 앱 목록에 끼워 넣을 줄 (label·pkg·kind·icon …) */
    static List<JSObject> rows(Context c, boolean icons, List<String> fpKeys) {
        List<JSObject> out = new ArrayList<>();
        PackageManager pm = c.getPackageManager();
        for (JSONObject o : all(c)) {
            String key = o.optString("key");
            String src = o.optString("pkg");
            JSObject r = new JSObject();
            r.put("label", o.optString("label", "바로가기"));
            r.put("pkg", key);
            r.put("act", "");
            r.put("kind", GrumLauncherPlugin.kindOf(src, o.optString("label")));
            r.put("sys", false);
            r.put("sc", true);
            r.put("src", src);
            long at = o.optLong("at", -1);
            r.put("installedAt", at);
            r.put("updatedAt", at);
            if (fpKeys != null) fpKeys.add(key + ':' + at);
            if (icons) { String ic = icon(c, key); if (ic != null) r.put("icon", ic); }
            out.add(r);
        }
        return out;
    }

    static void fpKeys(Context c, List<String> keys) {
        for (JSONObject o : all(c)) keys.add(o.optString("key") + ':' + o.optLong("at", -1));
    }

    /** 기억해 둔 아이콘 (없으면 보낸 앱 아이콘) */
    static String icon(Context c, String key) {
        JSONObject o = find(c, key);
        if (o == null) return null;
        String ic = o.optString("icon", "");
        if (!ic.isEmpty()) return ic;
        try {
            PackageManager pm = c.getPackageManager();
            return GrumLauncherPlugin.iconData(pm, o.optString("pkg"), null, ICON_PX);
        } catch (Throwable e) { return null; }
    }

    /** 바로가기 열기. 성공하면 null, 실패하면 까닭 */
    static String launch(Context c, String key) {
        JSONObject o = find(c, key);
        if (o == null) return "missing";
        try {
            if ("pin".equals(o.optString("kind"))) {
                LauncherApps la = c.getSystemService(LauncherApps.class);
                UserHandle uh = userOf(c, o.optLong("user"));
                if (la == null || uh == null) return "앱을 열지 못했어요";
                if (!la.hasShortcutHostPermission()) return "not_default_home";
                la.startShortcut(o.optString("pkg"), o.optString("id"), null, null, uh);
                return null;
            }
            Intent i = Intent.parseUri(o.optString("intent"), 0);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return null;
        } catch (IllegalStateException e) {
            return "not_default_home";
        } catch (Throwable e) {
            return "앱을 열지 못했어요";
        }
    }

    /** 보낸 앱의 설정 화면을 열 때 쓰는 원래 패키지 */
    static String sourcePkg(Context c, String key) {
        JSONObject o = find(c, key);
        return o == null ? "" : o.optString("pkg");
    }

    /** 표준 바로가기의 이름 (긴 이름보다 짧은 이름을 먼저) */
    static String labelOf(ShortcutInfo si) {
        CharSequence s = si.getShortLabel();
        if (s == null || s.length() == 0) s = si.getLongLabel();
        return s == null ? "" : s.toString();
    }
}
