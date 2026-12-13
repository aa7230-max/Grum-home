package com.seacat.grumhome;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;

/**
 * 🪐 (v1.0.23) 「구름이 태양계」 홈 화면 위젯.
 *
 * 안드로이드 위젯은 정해진 그림과 버튼만 보여 줄 수 있어서(움직임·손짓 불가), 위젯 자체는
 * 구름이와 작은 태양계 그림이에요. 누르면 SolarActivity 가 위젯 자리에서 커지며 진짜 태양계를 펼쳐요.
 *
 * PendingIntent 를 MUTABLE 로 만드는 이유: 홈 화면이 '누른 위젯의 자리(source bounds)'를
 * 인텐트에 채워 넣어 주는데, IMMUTABLE 이면 그 값이 버려져서 커지는 출발점을 알 수 없어요.
 * (명시적 컴포넌트 인텐트라 MUTABLE 이어도 안전해요)
 */
public class SolarWidgetProvider extends AppWidgetProvider {

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) {
            try { m.updateAppWidget(id, views(c)); } catch (Throwable ignored) { }
        }
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle opts) {
        try { m.updateAppWidget(id, views(c)); } catch (Throwable ignored) { }
    }

    /**
     * (v1.0.25) 태양계가 펼쳐진 동안 위젯 그림을 숨겨요 — 위젯과 펼친 태양계가 두 개로 보이지 않게.
     * 창이 닫히면 다시 보여요. (위젯이 새로 그려질 때(onUpdate)도 늘 보이는 상태로 돌아와요)
     */
    static void setHidden(Context c, boolean hidden) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            int[] ids = m.getAppWidgetIds(new ComponentName(c, SolarWidgetProvider.class));
            if (ids == null || ids.length == 0) return;
            RemoteViews v = views(c);
            v.setViewVisibility(R.id.solar_img, hidden ? View.INVISIBLE : View.VISIBLE);
            for (int id : ids) m.updateAppWidget(id, v);
        } catch (Throwable ignored) { }
    }

    static RemoteViews views(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_solar);
        v.setViewVisibility(R.id.solar_img, View.VISIBLE);
        Intent i = new Intent(c, SolarActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        int fl = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 31) fl |= PendingIntent.FLAG_MUTABLE;
        PendingIntent pi = PendingIntent.getActivity(c, 7123, i, fl);
        v.setOnClickPendingIntent(R.id.solar_root, pi);
        return v;
    }
}
