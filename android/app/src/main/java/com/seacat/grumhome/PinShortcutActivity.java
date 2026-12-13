package com.seacat.grumhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.widget.Toast;

/**
 * 📌 (v1.0.22) "홈 화면에 추가할까요?" 창.
 *
 * 다른 앱이 ShortcutManager.requestPinShortcut 을 부르면 시스템이 기본 홈 앱의
 * ACTION_CONFIRM_PIN_SHORTCUT 화면을 열어요. 여기서 그림·이름을 보여 주고
 * 「추가」를 누르면 PinItemRequest.accept() 로 받아 GrumShortcuts 에 기억해요.
 * (투명한 화면이라 런처를 앞으로 끌어오지 않고, 보낸 앱 위에 창만 떠요.
 *  보낸 앱은 이 창이 닫히면 다시 이어서 다음 아이콘을 보낼 수 있어요.)
 */
public class PinShortcutActivity extends Activity {
    private LauncherApps.PinItemRequest req;
    private boolean done = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LauncherApps la = getSystemService(LauncherApps.class);
        try { req = la == null ? null : la.getPinItemRequest(getIntent()); } catch (Throwable e) { req = null; }
        if (req == null || !req.isValid() || req.getRequestType() != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT
            || req.getShortcutInfo() == null) {
            finish();
            return;
        }
        final ShortcutInfo si = req.getShortcutInfo();
        final String label = GrumShortcuts.labelOf(si);
        final Drawable icon = iconOf(la, si);
        String from = si.getPackage();
        try {
            PackageManager pm = getPackageManager();
            from = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(si.getPackage(), 0)));
        } catch (Throwable ignored) { }

        AlertDialog.Builder d = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
            .setTitle("구름 홈에 추가할까요?")
            .setMessage("「" + (label.isEmpty() ? "바로가기" : label) + "」\n" + from + "에서 보낸 바로가기예요.")
            .setPositiveButton("추가", (x, w) -> accept(si, label, icon))
            .setNegativeButton("취소", (x, w) -> finish())
            .setOnCancelListener(x -> finish());
        if (icon != null) d.setIcon(icon);
        d.show().setOnDismissListener(x -> finish());
    }

    private Drawable iconOf(LauncherApps la, ShortcutInfo si) {
        try {
            int dpi = getResources().getDisplayMetrics().densityDpi;
            Drawable d = la.getShortcutIconDrawable(si, Math.max(dpi, DisplayMetrics.DENSITY_XHIGH));
            if (d != null) return d;
        } catch (Throwable ignored) { }
        try { return getPackageManager().getApplicationIcon(si.getPackage()); } catch (Throwable e) { return null; }
    }

    private void accept(ShortcutInfo si, String label, Drawable icon) {
        if (done) return;
        done = true;
        boolean ok = false;
        try { ok = req.isValid() && req.accept(); } catch (Throwable ignored) { }
        if (ok) {
            long user = GrumShortcuts.serialOf(this, si.getUserHandle());
            GrumShortcuts.add(this, "pin", si.getPackage(), si.getId(), user, label, icon, null);
            Toast.makeText(this, "구름 홈에 「" + label + "」을(를) 놓았어요", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "바로가기를 받지 못했어요", Toast.LENGTH_SHORT).show();
        }
        finish();
    }
}
