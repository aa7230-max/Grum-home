package com.seacat.grumhome;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.ContextCompat;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * ✋ 구름 홈의 손 시뮬레이션(앱 밖 전 화면) 다리.
 *
 * 예전 구름 앱의 GrumOverlayPlugin 에서 **손 관련 네 가지만** 남겼어요
 * (펫 말풍선·화면 공유·음성 대화는 구름 앱이 맡아요).
 *
 * JS(window.Capacitor.registerPlugin('GrumOverlay')):
 *   handSwipe({ on })   켜기/끄기 -> { ok, why?, accessibility, overlay }
 *   handState()         -> { on, rear, accessibility }
 *   handCam({ rear })   셀카(전면) / 바깥(후면) 카메라
 *   handTune({ flipX, flipY, speed })  좌우·상하 반전, 커서 속도
 */
@CapacitorPlugin(name = "GrumOverlay")
public class GrumOverlayPlugin extends Plugin {

    @PluginMethod
    public void handSwipe(PluginCall call) {
        Context c = getContext();
        boolean on = Boolean.TRUE.equals(call.getBoolean("on", true));
        JSObject o = new JSObject();
        o.put("accessibility", GrumAgentService.isOn());
        o.put("overlay", Settings.canDrawOverlays(c));
        if (on && !Settings.canDrawOverlays(c)) { o.put("ok", false); o.put("why", "overlay"); call.resolve(o); return; }
        if (on && !GrumAgentService.isOn()) {
            o.put("ok", false); o.put("why", "accessibility");
            try { getActivity().startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Exception e) { }
            call.resolve(o); return;
        }
        if (on && ContextCompat.checkSelfPermission(c, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            try { androidx.core.app.ActivityCompat.requestPermissions(getActivity(), new String[]{Manifest.permission.CAMERA}, 9002); } catch (Exception e) { }
            o.put("ok", false); o.put("why", "camera"); call.resolve(o); return;
        }
        try {
            if (on) MainActivity.askNotifForHand(getActivity());   // 카메라 도는 동안 뜨는 알림을 보이게
            ContextCompat.startForegroundService(c, new Intent(c, OverlayService.class).setAction(OverlayService.ACTION_HAND).putExtra("on", on));
            o.put("ok", true); call.resolve(o);
        } catch (Exception e) { call.reject("start failed: " + e.getMessage()); }
    }

    @PluginMethod
    public void handState(PluginCall call) {
        JSObject o = new JSObject();
        o.put("on", OverlayService.handOn());
        o.put("rear", getContext().getSharedPreferences("grum_overlay", Context.MODE_PRIVATE).getBoolean("hand_cam_rear", false));
        o.put("accessibility", GrumAgentService.isOn());
        call.resolve(o);
    }

    /** 📷 손을 보는 카메라 바꾸기: rear = true 면 바깥(후면) 카메라 */
    @PluginMethod
    public void handCam(PluginCall call) {
        boolean rear = Boolean.TRUE.equals(call.getBoolean("rear", false));
        getContext().getSharedPreferences("grum_overlay", Context.MODE_PRIVATE).edit().putBoolean("hand_cam_rear", rear).apply();
        OverlayService.applyHandCamera(rear);
        JSObject o = new JSObject(); o.put("ok", true); o.put("rear", rear);
        call.resolve(o);
    }

    /** 🎯 손 방향·속도: 접거나 돌렸는데 손이 반대로 가면 여기서 바로 맞춰요 */
    @PluginMethod
    public void handTune(PluginCall call) {
        android.content.SharedPreferences sp = getContext().getSharedPreferences("grum_overlay", Context.MODE_PRIVATE);
        android.content.SharedPreferences.Editor e = sp.edit();
        if (call.hasOption("flipX")) e.putBoolean("hand_flip_x", Boolean.TRUE.equals(call.getBoolean("flipX", false)));
        if (call.hasOption("flipY")) e.putBoolean("hand_flip_y", Boolean.TRUE.equals(call.getBoolean("flipY", false)));
        if (call.hasOption("speed")) e.putFloat("hand_speed", Math.max(0.3f, Math.min(3f, call.getFloat("speed", 1f))));
        e.apply();
        OverlayService.applyHandTuning();
        JSObject o = new JSObject();
        o.put("flipX", sp.getBoolean("hand_flip_x", false));
        o.put("flipY", sp.getBoolean("hand_flip_y", false));
        o.put("speed", sp.getFloat("hand_speed", 1f));
        call.resolve(o);
    }

    @PluginMethod
    public void stop(PluginCall call) {
        getContext().stopService(new Intent(getContext(), OverlayService.class));
        call.resolve();
    }
}
