package com.seacat.grumhome;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;

/**
 * 설치 결과: 확인이 필요하면 확인 창을 띄우고, 새 버전이 깔린 뒤에는 손 조작을 다시 켜요.
 *
 * ♿ v1.0.18: 덮어 설치하면 안드로이드는 접근성 **설정은 그대로 두고 바인딩만 끊어요**.
 *   시스템이 곧바로 다시 붙여 주지 않으면 '설정은 켜졌는데 클릭이 전혀 안 되는' 상태가 돼요.
 *   → 업데이트 직후 ① 손 조작을 켜 두었던 사람에게 "접근성을 한 번 껐다 켜 주세요"를 알림으로 알리고,
 *     ② 접근성이 실제로 붙어 있을 때만 손 조작을 자동으로 다시 켜요(안 붙었는데 켜면 커서만 돌고 클릭은 안 돼요).
 */
public class InstallResultReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) {
            boolean wanted = false;
            try {
                wanted = c.getSharedPreferences("grum_overlay", Context.MODE_PRIVATE).getBoolean("restartAfterUpdate", false);
                c.getSharedPreferences("grum_overlay", Context.MODE_PRIVATE).edit().putBoolean("restartAfterUpdate", false).apply();
            } catch (Throwable ignored) { }
            String pre = AccState.classify(GrumAgentService.settingsEnabled(c), GrumAgentService.isOn());
            if (AccState.OFF.equals(pre)) return;          // 아예 꺼져 있으면 알릴 것도, 켤 것도 없어요
            // ⏳ 덮어 설치 직후에는 시스템이 곧 다시 붙여 주는 경우가 많아요.
            //    6초까지 기다려 보고, **그때도** 안 붙었을 때만 '껐다 켜기'를 안내해요 (거짓 경보 방지).
            final boolean restart = wanted;
            final PendingResult pr = goAsync();
            final Context app = c.getApplicationContext();
            new Thread(() -> {
                try {
                    if (GrumAgentService.waitForBind(app, 6000L)) {
                        if (restart) {
                            try {
                                androidx.core.content.ContextCompat.startForegroundService(app,
                                        new Intent(app, OverlayService.class).setAction(OverlayService.ACTION_HAND).putExtra("on", true));
                            } catch (Throwable ignored) { /* 백그라운드 시작이 막히면 앱을 열 때 다시 켜요 */ }
                        }
                    } else {
                        tellStale(app);
                    }
                } finally { try { pr.finish(); } catch (Throwable ignored) { } }
            }, "grum-after-update").start();
            return;
        }
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (ask != null) { ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); try { c.startActivity(ask); } catch (Throwable e) {} }
            return;
        }
        // ❗ '앱이 설치되지 않음'으로 끝났을 때: 왜 안 됐는지 한 줄로 알려 줘요 (조용히 사라지면 원인을 알 수 없어요)
        if (st != PackageInstaller.STATUS_SUCCESS && st >= 0) {
            String why;
            if (st == PackageInstaller.STATUS_FAILURE_CONFLICT) why = "이미 깔린 앱과 서명이 달라 덮어쓸 수 없어요 · 예전 구름 홈을 지우고 새로 설치해 주세요";
            else if (st == PackageInstaller.STATUS_FAILURE_STORAGE) why = "저장 공간이 부족해요";
            else if (st == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE) why = "이 폰과 맞지 않는 파일이에요";
            else if (st == PackageInstaller.STATUS_FAILURE_BLOCKED) why = "폰 설정이 이 설치를 막았어요 (출처를 알 수 없는 앱 허용 필요)";
            else if (st == PackageInstaller.STATUS_FAILURE_ABORTED) why = "설치가 중간에 취소됐어요";
            else why = "설치하지 못했어요 (" + st + ")";
            try { android.widget.Toast.makeText(c, "구름 홈 설치 실패 · " + why, android.widget.Toast.LENGTH_LONG).show(); } catch (Throwable ignored) { }
        }
    }

    /** ♿ 업데이트로 접근성 연결만 끊긴 상태: 알림(없으면 토스트)으로 '껐다 켜기'를 안내해요 */
    private void tellStale(Context c) {
        final String msg = "업데이트로 접근성 연결이 끊겼어요 — 손으로 누르기를 쓰려면 접근성에서 구름 홈을 한 번 껐다 켜 주세요";
        try {
            Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_IMMUTABLE : 0);
            PendingIntent pi = PendingIntent.getActivity(c, 0, i, fl);
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = new NotificationChannel("grum_acc", "접근성 연결", NotificationManager.IMPORTANCE_DEFAULT);
                nm.createNotificationChannel(ch);
                Notification n = new Notification.Builder(c, "grum_acc")
                        .setSmallIcon(android.R.drawable.ic_dialog_alert)
                        .setContentTitle("♿ 구름 홈 접근성 연결이 끊겼어요")
                        .setContentText(msg).setStyle(new Notification.BigTextStyle().bigText(msg))
                        .setAutoCancel(true).setContentIntent(pi).build();
                nm.notify(4202, n);
                return;
            }
        } catch (Throwable ignored) { }
        try { android.widget.Toast.makeText(c, "♿ " + msg, android.widget.Toast.LENGTH_LONG).show(); } catch (Throwable ignored) { }
    }
}
