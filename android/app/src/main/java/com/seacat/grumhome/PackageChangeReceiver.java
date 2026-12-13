package com.seacat.grumhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

/**
 * 📦 앱 설치·삭제·업데이트를 런처에 바로 알려 줘요. (v1.0.21)
 *
 * 왜 필요한가요: v1.0.20 까지는 사용자가 앱을 깔거나 지워도 런처가 몰라서
 * ⚙ 설정 → 「새로고침」을 눌러야만 목록이 바뀌었어요. 이제 폰이 보내는 방송을 받아
 * 화면이 살아 있으면 그 자리에서 JS 로 알리고, 꺼져 있으면 다음에 열 때 지문으로 확인해요.
 *
 * · PACKAGE_ADDED / PACKAGE_FULLY_REMOVED / PACKAGE_REMOVED / PACKAGE_REPLACED / PACKAGE_CHANGED
 *   (설치·삭제를 하면 여러 개가 잇달아 와서, 플러그인이 0.35초 모아 한 번만 알려요)
 * · 이 방송은 시스템이 보내므로 앱이 꺼져 있어도 이 리시버를 깨워서 전해 줘요(exported="false" 여도 OK).
 */
public class PackageChangeReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent i) {
        if (c == null || i == null) return;
        String action = i.getAction();
        if (action == null) return;
        String pkg = "";
        try {
            Uri d = i.getData();
            if (d != null && d.getSchemeSpecificPart() != null) pkg = d.getSchemeSpecificPart();
        } catch (Throwable ignored) { }
        // 아이콘은 한 번 구운 것을 기억해 두므로, 지우거나 업데이트한 앱은 기억을 비워요
        if (!pkg.isEmpty()) GrumLauncherPlugin.forgetIcon(pkg);
        // 📌 (v1.0.22) 앱이 완전히 지워지면 그 앱이 보낸 바로가기도 함께 지워요 (업데이트 중엔 그대로)
        if (Intent.ACTION_PACKAGE_FULLY_REMOVED.equals(action)
            || (Intent.ACTION_PACKAGE_REMOVED.equals(action) && !i.getBooleanExtra(Intent.EXTRA_REPLACING, false))) {
            GrumShortcuts.dropPackage(c, pkg);
        }
        GrumLauncherPlugin.notePackageChange(c, action, pkg);
    }
}
