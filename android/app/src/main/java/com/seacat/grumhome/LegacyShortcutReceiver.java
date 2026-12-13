package com.seacat.grumhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Parcelable;

/**
 * 📌 (v1.0.22) 옛 방식 바로가기(com.android.launcher.action.INSTALL_SHORTCUT).
 * 요즘 앱은 대부분 requestPinShortcut 을 쓰지만, 옛 앱이 보내는 것도 받아 둬요.
 * 담겨 온 Intent 가 구름 홈 자신을 가리키거나 파일 권한을 넘기려 하면 받지 않아요.
 */
public class LegacyShortcutReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent in) {
        if (c == null || in == null) return;
        try {
            Intent target = in.getParcelableExtra(Intent.EXTRA_SHORTCUT_INTENT);
            String name = in.getStringExtra(Intent.EXTRA_SHORTCUT_NAME);
            if (target == null) return;
            if (target.getComponent() != null && c.getPackageName().equals(target.getComponent().getPackageName())) return;
            if (c.getPackageName().equals(target.getPackage())) return;
            target.setFlags(target.getFlags() & ~(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION));
            String pkg = target.getComponent() != null ? target.getComponent().getPackageName()
                : (target.getPackage() != null ? target.getPackage() : "");
            Drawable icon = null;
            Parcelable bmp = in.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON);
            if (bmp instanceof Bitmap) icon = new BitmapDrawable(c.getResources(), (Bitmap) bmp);
            if (icon == null) {
                Parcelable res = in.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON_RESOURCE);
                if (res instanceof Intent.ShortcutIconResource) {
                    Intent.ShortcutIconResource r = (Intent.ShortcutIconResource) res;
                    try {
                        Resources rs = c.getPackageManager().getResourcesForApplication(r.packageName);
                        icon = rs.getDrawable(rs.getIdentifier(r.resourceName, null, null), null);
                    } catch (Throwable ignored) { }
                }
            }
            if (icon == null && !pkg.isEmpty()) {
                try { icon = c.getPackageManager().getApplicationIcon(pkg); } catch (PackageManager.NameNotFoundException ignored) { }
            }
            GrumShortcuts.add(c, "legacy", pkg, "", 0, name, icon, target.toUri(Intent.URI_INTENT_SCHEME));
        } catch (Throwable ignored) { }
    }
}
