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
}
