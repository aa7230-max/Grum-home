package com.seacat.grumhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

/** 설치 결과: 확인이 필요하면 확인 창을 띄우고, 새 버전이 깔린 뒤에는 구름펫이 꺼져 있었다면 다시 켜요. */
public class InstallResultReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) {
            try {
                if (c.getSharedPreferences("grum_overlay", Context.MODE_PRIVATE).getBoolean("restartAfterUpdate", false)) {
                    c.getSharedPreferences("grum_overlay", Context.MODE_PRIVATE).edit().putBoolean("restartAfterUpdate", false).apply();
                    androidx.core.content.ContextCompat.startForegroundService(c, new Intent(c, OverlayService.class));
                }
            } catch (Throwable e) { /* 백그라운드 시작이 막히면 다음에 직접 켜요 */ }
            return;
        }
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (ask != null) { ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); try { c.startActivity(ask); } catch (Throwable e) {} }
        }
    }
}
