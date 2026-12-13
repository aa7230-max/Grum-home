package com.seacat.grumhome;

import android.app.Activity;

import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * 🪐 (v1.0.23) 태양계 위젯 창(SolarActivity)의 다리.
 *   close()  접히는 연출이 끝난 뒤 창을 닫아요 (닫는 애니메이션 없이 — 웹이 이미 작아지며 사라졌어요)
 */
@CapacitorPlugin(name = "GrumSolar")
public class GrumSolarPlugin extends Plugin {
    @PluginMethod
    public void close(PluginCall call) {
        call.resolve();
        final Activity a = getActivity();
        if (a instanceof SolarActivity) a.runOnUiThread(((SolarActivity) a)::finishNow);
    }
}
