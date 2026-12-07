package com.seacat.grumhome;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;

import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

// 폰 캘린더에서 앞으로 45일 일정을 읽는다. 삼성 캘린더처럼 폰에 동기화된 일정이 모두 포함된다.
// (📅 월간 달력 위젯이 이번 달 날짜마다 점을 찍을 수 있게 넉넉히 읽어요)
final class CalendarReader {
    private CalendarReader() {}

    static boolean granted(Context ctx) {
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }

    static JSONArray next14Days(Context ctx) throws Exception { return nextDays(ctx, 14); }

    static JSONArray next45Days(Context ctx) throws Exception { return nextDays(ctx, 45); }

    static JSONArray nextDays(Context ctx, int days) throws Exception {
        JSONArray out = new JSONArray();
        if (!granted(ctx)) return out;
        long now = System.currentTimeMillis();
        long until = now + Math.max(1, days) * 86400000L;
        Uri uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
                .appendPath(String.valueOf(now)).appendPath(String.valueOf(until)).build();
        String[] proj = {
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.ALL_DAY,
                CalendarContract.Instances.EVENT_LOCATION
        };
        try (Cursor c = ctx.getContentResolver().query(uri, proj, null, null,
                CalendarContract.Instances.BEGIN + " ASC")) {
            if (c == null) return out;
            while (c.moveToNext() && out.length() < 500) {
                JSONObject o = new JSONObject();
                o.put("at", c.getLong(0));
                o.put("end", c.getLong(1));
                o.put("title", c.getString(2) == null ? "" : c.getString(2));
                o.put("allDay", c.getInt(3) == 1);
                o.put("place", c.getString(4) == null ? "" : c.getString(4));
                out.put(o);
            }
        }
        return out;
    }
}
