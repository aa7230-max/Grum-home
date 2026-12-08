package com.seacat.grumhome;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.FileProvider;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Updates the app body itself (native code can't arrive by live update): download the new APK, then hand it to Android's installer. */
@CapacitorPlugin(name = "GrumUpdate")
public class GrumUpdatePlugin extends Plugin {
    private volatile boolean busy = false;
    /** 📲 이 앱만 업데이트해요. 다른 저장소(구름 앱 aa7230-max/clover 등) 파일은 절대 받지 않아요. */
    static final String REPO = "aa7230-max/Grum-home";
    static final String PKG = "com.seacat.grumhome";

    /** 받아도 되는 주소인가: 오직 구름 홈(Grum-home) 릴리스의 파일만 */
    static boolean allowedUrl(String url) {
        if (url == null) return false;
        String u = url.trim();
        if (!u.startsWith("https://")) return false;
        if (u.contains("aa7230-max/clover")) return false;                 // 구름 앱 주소는 거부
        if (u.startsWith("https://github.com/" + REPO + "/")) return true; // 이 저장소의 릴리스
        return u.startsWith("https://objects.githubusercontent.com/");        // 릴리스 파일의 실제 저장 주소(리다이렉트)
    }

    @PluginMethod
    public void info(PluginCall call) {
        try {
            Context c = getContext();
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            JSObject o = new JSObject();
            o.put("versionCode", Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode);
            o.put("versionName", pi.versionName);
            o.put("canInstall", Build.VERSION.SDK_INT < 26 || c.getPackageManager().canRequestPackageInstalls());
            call.resolve(o);
        } catch (Exception e) { call.reject("info failed"); }
    }

    @PluginMethod
    public void install(final PluginCall call) {
        final String url = call.getString("url", "");
        if (!allowedUrl(url)) { call.reject("bad url"); return; }
        final Context c = getContext();
        if (Build.VERSION.SDK_INT >= 26 && !c.getPackageManager().canRequestPackageInstalls()) {
            // one-time switch: "allow installs from this app"
            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + c.getPackageName()));
            getActivity().startActivity(i);
            call.reject("permission"); return;
        }
        if (busy) { call.reject("busy"); return; }
        busy = true;
        new Thread(() -> {
            try {
                File dir = new File(c.getCacheDir(), "update"); dir.mkdirs();
                File apk = new File(dir, "grum-home.apk");
                HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
                h.setConnectTimeout(15000); h.setReadTimeout(30000); h.setInstanceFollowRedirects(true);
                if (h.getResponseCode() != 200) throw new Exception("HTTP " + h.getResponseCode());
                long total = h.getContentLengthLong(), got = 0; int last = -1;
                try (InputStream in = h.getInputStream(); FileOutputStream out = new FileOutputStream(apk)) {
                    byte[] buf = new byte[65536]; int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n); got += n;
                        int pct = total > 0 ? (int) (got * 100 / total) : 0;
                        if (pct != last) { last = pct; JSObject p = new JSObject(); p.put("pct", pct); notifyListeners("progress", p); }
                    }
                }
                if (total > 0 && got != total) throw new Exception("incomplete");
                // 🔒 받은 파일이 정말 '구름 홈'인지 확인해요: 다른 앱(구름 등)의 APK 를 설치해 버리는 일을 막아요
                android.content.pm.PackageInfo ai = c.getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(), 0);
                if (ai == null || !PKG.equals(ai.packageName)) {
                    apk.delete();
                    throw new Exception("구름 홈 파일이 아니라서 설치하지 않았어요" + (ai == null ? "" : " (" + ai.packageName + ")"));
                }
                // 🔎 v1.0.10: '앱이 설치되지 않음'의 흔한 두 까닭을 미리 걸러요 (설치 화면까지 가서 실패하지 않게)
                //   ① 지금 깔린 판보다 낮은 versionCode → 안드로이드가 덮어쓰기를 거부해요
                //   ② 서명(열쇠)이 다른 APK → 덮어쓸 수 없어요 (예전 앱을 지워야 해요)
                android.content.pm.PackageInfo cur = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
                long curCode = Build.VERSION.SDK_INT >= 28 ? cur.getLongVersionCode() : cur.versionCode;
                long newCode = Build.VERSION.SDK_INT >= 28 ? ai.getLongVersionCode() : ai.versionCode;
                if (newCode < curCode) {
                    apk.delete();
                    throw new Exception("받은 판(" + newCode + ")이 지금 판(" + curCode + ")보다 낮아 설치할 수 없어요");
                }
                if (!sameSigner(c, cur, ai)) {
                    apk.delete();
                    throw new Exception("지금 깔린 구름 홈과 서명이 달라 덮어쓸 수 없어요 · 예전 앱을 지우고 새로 설치해 주세요");
                }
                try { c.getSharedPreferences("grum_overlay", Context.MODE_PRIVATE).edit().putBoolean("restartAfterUpdate", OverlayService.running).apply(); } catch (Exception e) {}
                if (sessionInstall(c, apk)) { call.resolve(); return; }
                Uri u = FileProvider.getUriForFile(c, c.getPackageName() + ".fileprovider", apk);
                Intent inst = new Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(inst);
                call.resolve();
            } catch (Exception e) { call.reject("download failed: " + e.getMessage()); }
            finally { busy = false; }
        }).start();
    }

    /** 🔎 깔린 앱과 받은 APK 의 서명이 같은가 (다르면 덮어쓰기 설치가 거부돼요: INSTALL_FAILED_UPDATE_INCOMPATIBLE) */
    private static boolean sameSigner(Context c, android.content.pm.PackageInfo cur, android.content.pm.PackageInfo next) {
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                android.content.pm.PackageInfo a = c.getPackageManager().getPackageInfo(c.getPackageName(), android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES);
                android.content.pm.PackageInfo b = c.getPackageManager().getPackageArchiveInfo(
                    new File(new File(c.getCacheDir(), "update"), "grum-home.apk").getAbsolutePath(),
                    android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES);
                if (a == null || b == null || a.signingInfo == null || b.signingInfo == null) return true;
                android.content.pm.Signature[] sa = a.signingInfo.hasMultipleSigners()
                    ? a.signingInfo.getApkContentsSigners() : a.signingInfo.getSigningCertificateHistory();
                android.content.pm.Signature[] sb = b.signingInfo.hasMultipleSigners()
                    ? b.signingInfo.getApkContentsSigners() : b.signingInfo.getSigningCertificateHistory();
                if (sa == null || sb == null || sa.length == 0 || sb.length == 0) return true;
                return sa[0].hashCode() == sb[0].hashCode();
            }
            return true;
        } catch (Throwable e) { return true; }   // 못 견줘 봤으면 그냥 설치해 보게 둬요 (설치 결과가 알려 줘요)
    }

    /** PackageInstaller 방식: 안드로이드 12 이상에서 이 앱이 설치해 온 앱이면 확인 창 없이 조용히 덮어써요. 안 되면 확인 창을 띄워요. */
    private boolean sessionInstall(Context c, File apk) {
        try {
            android.content.pm.PackageInstaller pi = c.getPackageManager().getPackageInstaller();
            android.content.pm.PackageInstaller.SessionParams sp = new android.content.pm.PackageInstaller.SessionParams(android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            if (Build.VERSION.SDK_INT >= 31) sp.setRequireUserAction(android.content.pm.PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
            int id = pi.createSession(sp);
            try (android.content.pm.PackageInstaller.Session ss = pi.openSession(id)) {
                try (InputStream in = new java.io.FileInputStream(apk); java.io.OutputStream out = ss.openWrite("grum-home.apk", 0, apk.length())) {
                    byte[] buf = new byte[65536]; int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    ss.fsync(out);
                }
                Intent ri = new Intent(c, InstallResultReceiver.class).setAction("com.seacat.grumhome.INSTALL_RESULT");
                int fl = android.app.PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? android.app.PendingIntent.FLAG_MUTABLE : 0);
                ss.commit(android.app.PendingIntent.getBroadcast(c, id, ri, fl).getIntentSender());
            }
            return true;
        } catch (Throwable e) { return false; }
    }

    /** Safe cleanup: only the app's cache folder (old downloaded APKs, temp files) + the WebView disk cache. Memories/settings/downloaded models live elsewhere and are never touched. */
    @PluginMethod
    public void cleanCache(final PluginCall call) {
        final Context c = getContext();
        new Thread(() -> {
            long freed = 0;
            try { if (!busy) freed += wipe(c.getCacheDir(), false); } catch (Exception e) { /* keep going */ }
            try { File ext = c.getExternalCacheDir(); if (ext != null) freed += wipe(ext, false); } catch (Exception e) { /* keep going */ }
            try { getActivity().runOnUiThread(() -> { try { getBridge().getWebView().clearCache(false); } catch (Exception e) { /* ignore */ } }); } catch (Exception e) { /* ignore */ }
            JSObject o = new JSObject(); o.put("freed", freed); call.resolve(o);
        }).start();
    }

    private static long wipe(File f, boolean selfToo) {
        long n = 0;
        if (f == null || !f.exists()) return 0;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) n += wipe(k, true);
        if (f.isFile()) n += f.length();
        if (selfToo) f.delete();
        return n;
    }
}
