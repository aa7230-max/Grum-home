package com.seacat.grumhome;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

import java.util.ArrayList;

/**
 * ✋ 구름 홈의 손 시뮬레이션 오버레이 — **손 커서 하나만** 띄워요.
 *
 * 예전 구름 앱의 OverlayService(구름펫 말풍선·대화·화면 공유·승인 카드, 2,800줄)에서
 * 손 조작에 필요한 부분만 그대로 옮겨 왔어요. 대화·목록·서버 요청은 하나도 없어요.
 *
 * 하는 일
 * - 카메라로 손을 보는 HandSwipe 를 켜고 끄고,
 * - 손끝 커서(동그라미·주먹 게이지·누름 링), 왼쪽 위 손 미니맵, 제스처 배지를 화면 위에 띄우고,
 * - 실제 누르기·끌기·뒤로·최근 앱·볼륨은 접근성 서비스(GrumAgentService)에 부탁해요.
 * - ✌️ 브이를 들면 지금 입력창에 받아써요(폰 안 음성 인식).
 */
public class OverlayService extends Service {

    static final String ACTION_HAND = "com.seacat.grumhome.OVERLAY_HAND";   // ✋ 켜기/끄기 (extra "on")
    static final String ACTION_STOP = "com.seacat.grumhome.OVERLAY_STOP";
    private static final String CH = "grum_hand";
    private static final int NOTE_ID = 4201;

    private static OverlayService inst;
    static boolean running = false;

    private final Handler h = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private SharedPreferences sp;
    private float density = 1f;

    private HandSwipe hand;

    static boolean handOn() {
        OverlayService s = inst;
        return s != null && s.hand != null && s.hand.isOn();
    }
    /** JS(🎯 손 설정)에서 카메라를 바꿀 때 */
    static void applyHandCamera(boolean rear) {
        OverlayService s = inst;
        if (s != null && s.hand != null) s.hand.setCamera(rear);
    }
    /** JS(🎯 손 설정)에서 좌우·상하 반전, 커서 속도를 바꿀 때 */
    static void applyHandTuning() {
        OverlayService s = inst;
        if (s == null || s.sp == null) return;
        if (s.hand != null) {
            s.hand.setTuning(s.sp.getBoolean("hand_flip_x", false), s.sp.getBoolean("hand_flip_y", false), s.sp.getFloat("hand_speed", 1f));
            s.hand.setClickMode(s.sp.getInt("hand_click", 0));
            s.hand.reloadCal();
        }
        if (s.mapPts != null) s.handMap(s.mapPts);
    }
    /** ✋ (v1.0.16) ⚙ 설정의 「내 손 3초 맞춤」: 편 손 → 주먹 → 엄지·검지 */
    static boolean startHandCalibration() {
        OverlayService s = inst;
        if (s == null || s.hand == null || !s.hand.isOn()) return false;
        s.hand.startCalibration();
        return true;
    }

    static boolean handCalibrating() {
        OverlayService s = inst;
        return s != null && s.hand != null && s.hand.isCalibrating();
    }

    static String handCalSummary() {
        OverlayService s = inst;
        if (s == null || s.hand == null) return "";
        return s.hand.calSummary();
    }

    /** HandSwipe 가 볼 때: 지금 받아쓰는 중인가 (✊ 주먹을 클릭 대신 '기다리기'로 넘겨요) */
    static boolean handDictating() {
        OverlayService s = inst;
        return s != null && s.dictating;
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        inst = this; running = true;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        sp = getSharedPreferences("grum_overlay", MODE_PRIVATE);
        density = getResources().getDisplayMetrics().density;
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String a = intent.getAction();
            if (ACTION_STOP.equals(a)) { handSet(false); stopSelf(); return START_NOT_STICKY; }
            if (ACTION_HAND.equals(a)) {
                boolean on = intent.getBooleanExtra("on", true);
                if (on) foreground(); else stopForegroundCompat();
                handSet(on, intent.getBooleanExtra("auto", false));
                if (!on) stopSelf();
                return START_NOT_STICKY;
            }
        }
        if (!handOn()) { stopSelf(); return START_NOT_STICKY; }
        return START_STICKY;
    }

    @Override public void onDestroy() {
        try { handSet(false); } catch (Exception ignored) { }
        inst = null; running = false;
        super.onDestroy();
    }

    /* ───────── 포그라운드(카메라를 쓰는 동안 안드로이드가 요구해요) ───────── */
    private void foreground() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26 && nm != null) {
                NotificationChannel ch = new NotificationChannel(CH, "손으로 조작", NotificationManager.IMPORTANCE_LOW);
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
            Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_IMMUTABLE : 0);
            PendingIntent pi = PendingIntent.getActivity(this, 0, i, fl);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH) : new Notification.Builder(this);
            b.setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle("✋ 손으로 조작 중")
                .setContentText("카메라로 손을 보고 화면을 움직여요. 눌러서 구름 홈으로 돌아가요.")
                .setOngoing(true).setContentIntent(pi);
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTE_ID, b.build(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);
            else startForeground(NOTE_ID, b.build());
        } catch (Exception ignored) { }
    }

    private void stopForegroundCompat() {
        try {
            if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE);
            else stopForeground(true);
        } catch (Exception ignored) { }
    }

    /* ───────── 켜기 / 끄기 ───────── */
    private void handSet(boolean on) { handSet(on, false); }

    private void handSet(boolean on, boolean auto) {
        try {
            if (on) {
                if (hand == null) hand = new HandSwipe(this, handListener());
                hand.start(auto);
            } else {
                if (hand != null) hand.stop();
                handHideAll();
            }
        } catch (Exception e) { handBadge("✋ 손 조작을 켜지 못했어요"); }
    }

    private HandSwipe.Listener handListener() {
        return new HandSwipe.Listener() {
            @Override public void onPage(int dir) {
                // 🖕 (v1.0.18) 새끼손가락 = 다음 장. 구름 홈 화면이면 웹이 페이지를 넘기고,
                //   다른 앱이면 접근성으로 그 앱의 넘길 영역을 넘겨요.
                h.post(() -> {
                    String r = GrumAgentService.handPage(dir);
                    if (r != null && !r.isEmpty()) toast(r);
                });
            }
            @Override public void onSwipe(String dir) {
                // (v1.0.18) 좌우 휘젓기 페이지 넘김은 없앴어요 — 남은 넘기기는 다른 앱의 스크롤뿐이에요.
                String r = GrumAgentService.handSwipe(dir);
                if (r != null && !r.isEmpty()) toast(r);
            }
            @Override public void onState(String msg) {
                h.post(() -> {
                    handBadge(msg);
                    h.removeCallbacks(badgeClear);
                    h.postDelayed(badgeClear, 3200);
                });
                if (msg != null && msg.startsWith("손 모델을 못")) h.postDelayed(() -> handSet(false), 900);
                // ⏱ 10초 미사용·카메라 오류로 스스로 꺼졌어요: 안내를 잠깐만 보여 주고 커서·미니맵·문구를 모두 치워요
                if (msg != null && (msg.contains("자동으로 껐어요") || msg.contains("자동으로 손으로 조작을 껐"))) {
                    h.postDelayed(this::allOff, 1400);
                }
            }
            /** 스스로 꺼진 뒤의 청소: 오버레이를 모두 지우고 서비스를 정리해요 */
            private void allOff() {
                try {
                    handHideAll();
                    h.removeCallbacks(badgeClear);
                    handBadge("");
                    h.postDelayed(() -> { try { stopForegroundCompat(); stopSelf(); } catch (Exception ignored) { } }, 60);
                } catch (Exception ignored) { }
            }
            @Override public void onClosed() { h.post(this::allOff); }
            @Override public void onCursor(float x, float y, int st) { h.post(() -> handCursor(x, y, st, false)); }
            @Override public void onCursor(float x, float y, int st, boolean magnet) { h.post(() -> handCursor(x, y, st, magnet)); }
            @Override public void onTap(float x, float y) { h.post(() -> handTap(x, y)); }
            @Override public void onLongPress(float x, float y) { h.post(() -> handTouch("long", x, y, x, y, 0)); }
            @Override public void onDrag(float x0, float y0, float x1, float y1, long ms) { h.post(() -> handTouch("drag", x0, y0, x1, y1, ms)); }
            @Override public void onDragLive(int phase, float x, float y, float vx, float vy) {
                h.post(() -> {
                    String r = GrumAgentService.handDragLive(phase, x, y, vx, vy);
                    if (r != null && !r.isEmpty()) toast(r);
                });
            }
            @Override public void onVolume(int steps) { h.post(() -> handVolume(steps)); }
            @Override public void onGesture(String tag) { h.post(() -> handBadge(tag)); }
            @Override public void onHand(float[] pts) { h.post(() -> handMap(pts)); }
            @Override public void onBuzz(int kind) { h.post(() -> handBuzz(kind)); }
            @Override public void onBack() {
                String r = GrumAgentService.performGlobalBack();
                if (r != null && !r.isEmpty()) h.post(() -> toast(r));
            }
            @Override public void onVoice() { h.post(OverlayService.this::handVoiceOn); }
            @Override public void onFistProgress(float p) { h.post(() -> handFistProgress(p)); }
            @Override public void onSend() {
                h.post(() -> {
                    String r = GrumAgentService.handSend();
                    if (r != null && !r.isEmpty()) toast(r);
                });
            }
            @Override public void onHandOff() {
                // 🤟(또는 👎 엄지 아래) = 손으로 조작 끄기.
                //   v1.0.12: 커서·미니맵·배지·게이지를 **즉시** 지우고(잔상 0) 알림만 한 줄 띄워요.
                h.post(() -> {
                    handSet(false);
                    toast("✋ 손으로 조작을 껐어요");
                });
            }
            @Override public void onThumbDown() { h.post(OverlayService.this::handRecents); }
            @Override public void onRightClick(float x, float y) { h.post(() -> handRightClick(x, y)); }
            @Override public void onScroll(int dir) {
                // 🔍 공중 조그 스크롤 (한 걸음씩 부드럽게 · 2/3 상한)
                h.post(() -> { String r = GrumAgentService.handScrollJog(dir); if (r != null && !r.isEmpty()) toast(r); });
            }
            @Override public void onZoom(int dir) {
                // 🔍 양손 핀치 줌
                h.post(() -> { String r = GrumAgentService.handPinchZoom(dir); if (r != null && !r.isEmpty()) toast(r); });
            }
        };
    }

    private void toast(String t) {
        try { android.widget.Toast.makeText(this, t, android.widget.Toast.LENGTH_SHORT).show(); } catch (Exception ignored) { }
    }

    private int dp(float v) { return Math.round(v * density); }

    /* ───────── 👍 최근 앱 · 🔊 볼륨 ───────── */
    /** 🖱 엄지+중지 = 오른쪽 클릭: 그 자리에 길게 누르기 메뉴를 열고, 커서에 클릭 리플을 보여 줘요 */
    private void handRightClick(float x, float y) {
        try {
            handClickFx();
            String r = GrumAgentService.handRightClick(x, y);
            handBadge("🖱 오른쪽 클릭");
            h.removeCallbacks(badgeClear); h.postDelayed(badgeClear, 900);
            if (r != null && !r.isEmpty() && !"오른쪽 클릭".equals(r)) toast(r);
        } catch (Exception ignored) { }
    }

    private void handRecents() {
        try {
            String r = GrumAgentService.performGlobalRecents();
            handBadge("👍 최근 앱");
            h.removeCallbacks(badgeClear); h.postDelayed(badgeClear, 1200);
            if (r != null && !r.isEmpty()) toast(r);
        } catch (Exception ignored) { }
    }

    private void handVolume(int steps) {
        if (steps == 0) return;
        try {
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            if (am == null) return;
            int max = Math.max(1, am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC));
            int dir = steps > 0 ? android.media.AudioManager.ADJUST_RAISE : android.media.AudioManager.ADJUST_LOWER;
            int n = Math.min(5, Math.abs(steps));
            for (int i = 0; i < n; i++) am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, dir, 0);
            int cur = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC);
            int pct = Math.round(cur * 100f / max);
            handBadge((steps > 0 ? "🔊 " : "🔉 ") + pct + "%");
            h.removeCallbacks(badgeClear);
            h.postDelayed(badgeClear, 1200);
        } catch (Exception ignored) { }
    }

    private final Runnable badgeClear = () -> handBadge("");

    /* ───────── 🏷 제스처 배지 ───────── */
    private TextView handBadgeView;
    private void handBadge(String text) {
        try {
            if (text == null) text = "";
            if (text.isEmpty()) {
                final TextView v = handBadgeView;
                handBadgeView = null;
                if (v != null && v.getParent() != null) {
                    // 잔상이 남지 않게 아주 짧게 사라지고 바로 떼어내요 (보이지 않는 뷰를 남겨 두지 않아요)
                    v.animate().alpha(0f).setDuration(160).withEndAction(() -> {
                        try { if (v.getParent() != null) wm.removeViewImmediate(v); } catch (Exception ignored) { }
                    }).start();
                }
                return;
            }
            if (handBadgeView == null) {
                TextView t = new TextView(this);
                t.setTextSize(10f); t.setTextColor(0xE6FFFFFF); t.setGravity(Gravity.CENTER);
                t.setPadding(dp(8), dp(3), dp(8), dp(3));
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setColor(0x8C1A1F2B); g.setCornerRadius(dp(11)); g.setStroke(dp(1), 0x335EF2FF);
                t.setBackground(g);
                t.setSingleLine(true);
                int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
                WindowManager.LayoutParams bp = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
                bp.gravity = Gravity.TOP | Gravity.START; bp.x = dp(10); bp.y = dp(MAP_TOP + MAP_H + 4);
                t.setTag(bp);
                handBadgeView = t;
            }
            handBadgeView.setText(text);
            if (handBadgeView.getParent() == null) wm.addView(handBadgeView, (WindowManager.LayoutParams) handBadgeView.getTag());
        } catch (Exception ignored) { }
    }

    /* ───────── ✊ 주먹 게이지 ───────── */
    private float fistProg = 0f;
    private void handFistProgress(float p) {
        fistProg = (Float.isNaN(p) || p < 0f) ? 0f : (p > 1f ? 1f : p);
        try { if (curView != null && curAttached) curView.invalidate(); } catch (Exception ignored) { }
    }

    /* ───────── 🖱 손 커서 ───────── */
    private View curView; private WindowManager.LayoutParams curLp; private boolean curAttached = false;
    private final android.graphics.RectF ringBox = new android.graphics.RectF();
    private int curState = 1;
    private boolean curMagnet = false;
    private long pressAt = 0;
    private long clickAt = 0;              // 💥 마지막 클릭 시각 (안쪽으로 눌렸다가 퍼지는 리플)

    private void handCursor(float x, float y, int st, boolean magnet) {
        try {
            if (st != 0 && (hand == null || !hand.isOn())) return;   // 꺼진 뒤 늦게 온 커서는 그리지 않아요
            curMagnet = st != 0 && magnet;
            if (st == 0) {
                h.removeCallbacks(cursorFade); cursorDimmed = false;
                if (curView != null) { curView.setAlpha(1f); if (curAttached) wm.removeViewImmediate(curView); }
                curAttached = false;
                if (mapView != null) mapView.setAlpha(1f);
                return;
            }
            if (st == 4) {
                if (!cursorDimmed) { h.removeCallbacks(cursorFade); h.postDelayed(cursorFade, 2000); }
            } else {
                h.removeCallbacks(cursorFade);
                if (cursorDimmed) {
                    cursorDimmed = false;
                    if (curView != null) curView.animate().alpha(1f).setDuration(120).start();
                    if (mapView != null) mapView.animate().alpha(1f).setDuration(120).start();
                }
            }
            // 🎯 (v1.0.14) 초점 포인트를 한 단계 키우고(28 → 38dp) **훨씬 더 투명하게** 그려요:
            //    뒤에 있는 앱 아이콘·글자가 비쳐 보이고, 손 커서는 은은한 링으로만 자리를 알려 줘요.
            int size = dp(38);
            if (curView == null) {
                curView = new View(this) {
                    final Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
                    @Override protected void onDraw(Canvas c) {
                        float w = getWidth(), cc = w / 2f, r = w / 2f - dp(3);
                        int s0 = curState; boolean mag = curMagnet;
                        boolean down = s0 == 2;
                        long pNow = android.os.SystemClock.uptimeMillis();
                        long cAge = clickAt == 0 ? 99999L : pNow - clickAt;
                        // 💥 클릭 순간엔 커서가 안쪽으로 꾹 눌렸다가(0.08초) 탄력으로 돌아와요
                        float pressK = 1f;
                        if (cAge < 240) pressK = cAge < 80 ? 1f - 0.22f * (cAge / 80f) : 0.78f + 0.22f * ((cAge - 80f) / 160f);
                        float cr = (down ? r * 0.84f : r) * pressK;
                        pt.setStyle(Paint.Style.FILL);
                        pt.setColor(s0 == 5 ? 0x1C2F80C0 : mag ? 0x2A69F0AE : s0 == 3 ? 0x5CFF8A3D : down ? 0x5CFFB86B : s0 == 4 ? 0x14999999 : 0x0F5EF2FF);
                        c.drawCircle(cc, cc, cr, pt);
                        pt.setStyle(Paint.Style.STROKE); pt.setStrokeWidth(dp(s0 == 1 || s0 == 4 ? 1.6f : down ? 2.6f : 2.0f));
                        pt.setColor(s0 == 5 ? 0x59FFFFFF : mag ? 0x9969F0AE : s0 == 4 ? 0x66999999 : s0 == 1 ? 0x73FFFFFF : 0x99FF8A3D);
                        c.drawCircle(cc, cc, cr, pt);
                        long pNow2 = pNow;
                        float p01 = pressAt == 0 ? 1f : Math.min(1f, (pNow2 - pressAt) / 230f);
                        if (down && p01 < 1f) {
                            int a = (int) (70 * (1f - p01));
                            pt.setStyle(Paint.Style.STROKE); pt.setStrokeWidth(dp(2.4f * (1f - p01) + 0.6f));
                            pt.setColor((a << 24) | 0x00FFB86B);
                            c.drawCircle(cc, cc, cr + (r * 1.15f) * p01, pt);
                            postInvalidateDelayed(16);
                        }
                        if (s0 == 1) { pt.setStyle(Paint.Style.FILL); pt.setColor(0x66FFFFFF); c.drawCircle(cc, cc, dp(1.6f), pt); }
                        // 💥 클릭 리플: 커서가 꾹 눌린 뒤 두 겹의 물결이 바깥으로 퍼지며 사라져요 (0.34초)
                        if (cAge < 340) {
                            float k = cAge / 340f;
                            float rp = k < 0.24f ? 1f - 0.40f * (k / 0.24f) : 0.60f + 0.80f * ((k - 0.24f) / 0.76f);
                            int ra = (int) (96 * (1f - k) * (1f - k * 0.4f));
                            pt.setStyle(Paint.Style.STROKE);
                            pt.setStrokeWidth(dp(2.6f * (1f - k) + 0.6f));
                            pt.setColor((ra << 24) | 0x00FFD9A0);
                            c.drawCircle(cc, cc, r * rp, pt);
                            pt.setStrokeWidth(dp(1.3f * (1f - k) + 0.4f));
                            pt.setColor((((int) (ra * 0.7f)) << 24) | 0x00FFFFFF);
                            c.drawCircle(cc, cc, r * (0.55f + rp * 0.55f), pt);
                            postInvalidateDelayed(16);
                        }
                        if (mag) { pt.setStrokeWidth(dp(1.4f)); pt.setColor(0x7769F0AE); c.drawCircle(cc, cc, cr - dp(5), pt); }
                        if (s0 == 5) {
                            pt.setStyle(Paint.Style.FILL); pt.setColor(0x8CFFFFFF);
                            c.drawRect(cc - dp(3.6f), cc - dp(3.6f), cc - dp(1.2f), cc + dp(3.6f), pt);
                            c.drawRect(cc + dp(1.2f), cc - dp(3.6f), cc + dp(3.6f), cc + dp(3.6f), pt);
                        }
                        if (fistProg > 0.02f) {
                            ringBox.set(cc - cr, cc - cr, cc + cr, cc + cr);
                            pt.setStyle(Paint.Style.STROKE); pt.setStrokeWidth(dp(3.0f)); pt.setColor(0xB3FFC94D);
                            c.drawArc(ringBox, -90f, 360f * (fistProg > 1f ? 1f : fistProg), false, pt);
                        }
                        pt.setStyle(Paint.Style.FILL); pt.setColor(s0 == 4 ? 0x66999999 : 0xB3FF5A1F);
                        c.drawCircle(cc, cc, dp(down ? 3.6f : 2.6f), pt);
                    }
                };
                int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
                curLp = new WindowManager.LayoutParams(size, size, type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
                curLp.gravity = Gravity.TOP | Gravity.START;
                if (Build.VERSION.SDK_INT >= 28) curLp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
            android.util.DisplayMetrics dm = new android.util.DisplayMetrics(); wm.getDefaultDisplay().getRealMetrics(dm);
            if (st == 2 && curState != 2) pressAt = android.os.SystemClock.uptimeMillis();
            curState = st;
            if (st != 4) { curLp.x = Math.round(x * (dm.widthPixels - 1)) - size / 2; curLp.y = Math.round(y * (dm.heightPixels - 1)) - size / 2; }
            curView.invalidate();
            if (!curAttached) { wm.addView(curView, curLp); curAttached = true; } else wm.updateViewLayout(curView, curLp);
        } catch (Exception ignored) { }
    }
    private boolean cursorDimmed = false;
    private final Runnable cursorFade = () -> {
        cursorDimmed = true;
        try { if (this.curView != null && this.curAttached) this.curView.animate().alpha(0f).setDuration(400).start(); } catch (Exception ignored) { }
        try { if (this.mapView != null && this.mapAttached) this.mapView.animate().alpha(0.35f).setDuration(400).start(); } catch (Exception ignored) { }
    };

    private void handBuzz(int kind) {
        // 1 = 살짝(끌기 시작·클러치) · 2 = 톡(클릭) · 3 = 꾹(길게 누르기) · 4 = 틱(자석에 붙음)
        try {
            android.os.Vibrator v = (android.os.Vibrator) getSystemService(VIBRATOR_SERVICE); if (v == null || !v.hasVibrator()) return;
            if (Build.VERSION.SDK_INT < 26) { v.vibrate(kind == 3 ? 60 : kind == 2 ? 30 : 16); return; }
            if (kind == 4) {
                // 🧲 자석 틱: 실제 손가락이 아이콘에 '닿는' 느낌 — 아주 가볍게 한 번
                v.vibrate(Build.VERSION.SDK_INT >= 29
                    ? android.os.VibrationEffect.createPredefined(android.os.VibrationEffect.EFFECT_TICK)
                    : android.os.VibrationEffect.createOneShot(9, 90));
                return;
            }
            if (kind == 2) {
                // ✊ 톡: 단단하고 분명한 클릭 — 시스템 클릭 효과에 25ms 진동을 더해
                //   효과음·햅틱 설정이 약한 폰에서도 '눌린' 느낌이 남게 해요.
                if (Build.VERSION.SDK_INT >= 29) {
                    try { v.vibrate(android.os.VibrationEffect.createPredefined(android.os.VibrationEffect.EFFECT_CLICK)); } catch (Throwable ignored) { }
                }
                v.vibrate(android.os.VibrationEffect.createOneShot(25, 220));
                return;
            }
            long ms = kind == 3 ? 60 : 18; int amp = kind == 3 ? 255 : 140;
            v.vibrate(android.os.VibrationEffect.createOneShot(ms, amp));
        } catch (Exception ignored) { }
    }

    /* ───────── 🗺 손 미니맵 ───────── */
    private static final int MAP_TOP = 52, MAP_W = 66, MAP_H = 88;   // dp
    private View mapView; private boolean mapAttached = false; private float[] mapPts;
    private boolean mapFx = false, mapFy = false, mapRear = false;

    private void handMap(float[] pts) {
        try {
            if (pts != null && (hand == null || !hand.isOn())) return;
            if (pts == null) { if (mapAttached) { wm.removeViewImmediate(mapView); mapAttached = false; } mapPts = null; return; }
            mapPts = pts;
            mapFx = sp != null && sp.getBoolean("hand_flip_x", false);
            mapFy = sp != null && sp.getBoolean("hand_flip_y", false);
            mapRear = sp != null && sp.getBoolean("hand_cam_rear", false);
            if (mapView == null) {
                mapView = new View(this) {
                    final Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
                    @Override protected void onDraw(Canvas c) {
                        float w = getWidth(), hh = getHeight();
                        pt.setStyle(Paint.Style.FILL); pt.setColor(0x22101624); c.drawRoundRect(0, 0, w, hh, dp(8), dp(8), pt);
                        pt.setStyle(Paint.Style.STROKE); pt.setStrokeWidth(dp(0.8f)); pt.setColor(0x2E5EF2FF);
                        c.drawRect(w * 0.16f, hh * 0.16f, w * 0.84f, hh * 0.84f, pt);
                        float[] q = mapPts;
                        pt.setTextSize(dp(9));
                        if (q == null || q.length < 42) { pt.setStyle(Paint.Style.FILL); pt.setColor(0x66FFFFFF); c.drawText("손 안 보임", dp(6), hh / 2f, pt); return; }
                        pt.setStyle(Paint.Style.FILL);
                        for (int k = 0; k < 21; k++) {
                            float px = q[k * 2], py = q[k * 2 + 1];
                            if (mapFx) px = 1f - px;
                            if (mapFy) py = 1f - py;
                            pt.setColor(k == 8 ? 0x99FF5A1F : k == 4 ? 0x77FFB86B : 0x5CFFFFFF);
                            c.drawCircle(px * w, py * hh, dp(k == 8 ? 3 : 1.5f), pt);
                        }
                        boolean pinch = q.length > 42 && q[42] > 0;
                        if (pinch) { pt.setColor(0x99FF8A3D); c.drawText("🤏", dp(5), dp(12), pt); }
                        pt.setStyle(Paint.Style.FILL); pt.setColor(0x77FFFFFF); pt.setTextSize(dp(8));
                        c.drawText(mapRear ? "바깥" : "셀카", w - dp(21), hh - dp(4), pt);
                    }
                };
                int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
                WindowManager.LayoutParams ml = new WindowManager.LayoutParams(dp(MAP_W), dp(MAP_H), type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
                ml.gravity = Gravity.TOP | Gravity.START; ml.x = dp(10); ml.y = dp(MAP_TOP);
                mapView.setTag(ml);
            }
            mapView.invalidate();
            if (!mapAttached) { wm.addView(mapView, (WindowManager.LayoutParams) mapView.getTag()); mapAttached = true; }
        } catch (Exception ignored) { }
    }

    private void handTouch(String kind, float x0, float y0, float x1, float y1, long ms) {
        if ("tap".equals(kind)) handClickFx();
        String r = GrumAgentService.handTouch(kind, x0, y0, x1, y1, ms);
        if (r != null && !r.isEmpty()) toast(r);
    }

    /** ✊ 손 탭: 구름 홈 화면이면 **웹이 그 자리 요소를 찾아 직접 눌러요**(자석 포함) — 주입 좌표 오차가 없어요.
     *  웹이 못 누르면(다른 앱이 앞에 있거나 요소가 없을 때) 예전처럼 접근성 주입으로 눌러요. */
    private void handTap(float x, float y) {
        handClickFx();
        try { if (MainActivity.tapNorm(x, y)) return; } catch (Throwable ignored) { }
        handTouch("tap", x, y, x, y, 0);
    }

    /** 💥 클릭 리플: 커서가 안쪽으로 꾹 눌렸다가 퍼지는 모션을 시작해요 (보이는 위치는 그대로) */
    private void handClickFx() {
        clickAt = android.os.SystemClock.uptimeMillis();
        try { if (curView != null && curAttached) curView.invalidate(); } catch (Exception ignored) { }
    }

    /** ✋ 손 시뮬레이션이 꺼질 때: 커서·미니맵·배지·주먹 게이지를 즉시 지워요 (잔상 방지) */
    private void handHideAll() {
        try {
            h.removeCallbacks(cursorFade); cursorDimmed = false;
            if (curView != null) { curView.animate().cancel(); curView.setAlpha(1f); }
            if (curAttached && curView != null) wm.removeViewImmediate(curView);
        } catch (Exception ignored) { } finally { curAttached = false; curState = 0; }
        try { if (mapView != null && mapAttached) wm.removeViewImmediate(mapView); } catch (Exception ignored) { } finally { mapAttached = false; }
        h.removeCallbacks(badgeClear);
        handBadgeClearNow();      // 안내 문구도 깜빡임 없이 그 자리에서 바로 떼어내요 (잔상 0)
        handFistProgress(0);
        stopDictate();
    }

    /** 🏷 배지 뷰를 애니메이션 없이 바로 떼어내요 (손 조작을 끌 때 잔상이 남지 않게) */
    private void handBadgeClearNow() {
        final TextView v = handBadgeView;
        handBadgeView = null;
        try {
            if (v != null) { v.animate().cancel(); v.setAlpha(1f); }
            if (v != null && v.getParent() != null) wm.removeViewImmediate(v);
        } catch (Exception ignored) { }
    }

    /* ───────── ✌️ 받아쓰기 ───────── */
    private SpeechRecognizer dsr;
    private boolean dictating = false, dictateOffline = false;
    /** 🎙 (v1.0.24) 입력칸 없이 ✌️ = 음성 명령 (앱 열기·검색) */
    private boolean voiceCmd = false;

    private void handVoiceOn() {
        try {
            if (GrumAgentService.handFocusedInput()) { startDictate(); return; }
            if (GrumAgentService.handTapVisibleInput()) { handBadge("✌️ 받아쓰기…"); h.postDelayed(this::startDictate, 380); return; }
            // 🎙 (v1.0.24) 입력칸이 없으면 ✌️ = 음성 명령: 말한 앱을 열거나 검색해요
            voiceCmd = true;
            startDictate();
        } catch (Exception ignored) { }
    }

    private void startDictate() {
        if (dictating) { toast("이미 받아쓰고 있어요"); return; }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast("마이크 권한이 필요해요 · 구름 홈 설정에서 허용해 주세요");
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { toast("이 폰에서는 음성 인식을 쓸 수 없어요"); return; }
        stopDictate();
        try {
            boolean onDevice = dictateOffline && Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this);
            dsr = onDevice ? SpeechRecognizer.createOnDeviceSpeechRecognizer(this) : SpeechRecognizer.createSpeechRecognizer(this);
            dsr.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle b) { }
                @Override public void onBeginningOfSpeech() { }
                @Override public void onRmsChanged(float v) { }
                @Override public void onBufferReceived(byte[] b) { }
                @Override public void onEndOfSpeech() { }
                @Override public void onEvent(int t, Bundle b) { }
                @Override public void onPartialResults(Bundle b) {
                    String p = firstDict(b);
                    if (p != null && !p.trim().isEmpty()) {
                        String q = p.trim();
                        if (q.length() > 16) q = "…" + q.substring(q.length() - 16);
                        handBadge("✌️ " + q);
                    }
                }
                @Override public void onResults(Bundle b) {
                    releaseDictate(); dictateOffline = false;
                    String t = firstDict(b);
                    if (t == null || t.trim().isEmpty()) { voiceCmd = false; handBadge(""); return; }
                    if (voiceCmd) { voiceCmd = false; voiceCommand(t.trim()); return; }
                    String r = GrumAgentService.handDictate(t);
                    if (r != null && !r.isEmpty()) { toast(r); handBadge(""); return; }
                    toast("받아썼어요 · ✊ 주먹을 쥐면 보내요");
                    handBadge("✌️ 받아쓰기 완료");
                    h.postDelayed(() -> handBadge(""), 1400);
                }
                @Override public void onError(int e) {
                    releaseDictate();
                    if (!dictateOffline && Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(OverlayService.this)) {
                        dictateOffline = true;
                        h.postDelayed(OverlayService.this::startDictate, 240);
                        return;
                    }
                    dictateOffline = false; voiceCmd = false;
                    String msg = e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ? "잘 못 들었어요. 다시 브이 해 주세요"
                        : e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ? "음성 인식 서버에 연결하지 못했어요"
                        : e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ? "마이크 권한이 필요해요"
                        : "받아쓰기 오류(" + e + ")";
                    toast(msg);
                    handBadge("");
                }
                private String firstDict(Bundle b) {
                    ArrayList<String> l = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    return l == null || l.isEmpty() ? null : l.get(0);
                }
            });
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR");
            i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L);
            dictating = true;
            dsr.startListening(i);
            h.removeCallbacks(dictateTimeout);
            h.postDelayed(dictateTimeout, 15000L);
            if (voiceCmd) { handBadge("🎙 말해 주세요"); toast("🎙️ 듣고 있어요 · 앱 이름이나 찾을 말을 해 주세요"); }
            else { handBadge("✌️ 받아쓰기…"); toast("🎙️ 입력창에 받아쓰기…"); }
        } catch (Exception e) { dictating = false; voiceCmd = false; toast("마이크를 켜지 못했어요"); }
    }

    /**
     * 🎙 (v1.0.24) 음성 명령: 구름 홈 화면(런처·태양계 창)이 떠 있으면 그 화면의 말 처리로 넘기고,
     * 아니면 말한 이름의 앱을 찾아 열거나, 없으면 웹에서 찾아요.
     */
    private void voiceCommand(String t) {
        handBadge("🎙 “" + (t.length() > 14 ? t.substring(0, 14) + "…" : t) + "”");
        h.postDelayed(() -> handBadge(""), 1600);
        if (MainActivity.voiceText(t) || SolarActivity.voiceText(t)) return;
        try {
            String key = normVoice(t);
            if (!key.isEmpty()) {
                android.content.pm.PackageManager pm = getPackageManager();
                Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                java.util.List<android.content.pm.ResolveInfo> list = pm.queryIntentActivities(q, 0);
                android.content.pm.ResolveInfo best = null; int bestScore = 0;
                for (android.content.pm.ResolveInfo ri : list) {
                    String lb = normVoice(String.valueOf(ri.loadLabel(pm)));
                    if (lb.isEmpty()) continue;
                    int sc = lb.equals(key) ? 3 : (key.contains(lb) && lb.length() >= 2) ? 2 : (lb.contains(key) && key.length() >= 2) ? 1 : 0;
                    if (sc > bestScore) { bestScore = sc; best = ri; }
                }
                if (best != null) {
                    Intent go = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setClassName(best.activityInfo.packageName, best.activityInfo.name)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                    startActivity(go);
                    toast("🎙 " + best.loadLabel(pm) + " 열었어요");
                    return;
                }
            }
            Intent s = new Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, t)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { startActivity(s); }
            catch (Exception e) {
                startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/search?q=" + android.net.Uri.encode(t)))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            toast("🔎 “" + t + "” 검색");
        } catch (Exception e) { toast("“" + t + "” — 열지 못했어요"); }
    }

    /** 말에서 군더더기(열어 줘·켜 줘·앱·어플·띄어쓰기)를 빼요 */
    private static String normVoice(String s) {
        String t = s == null ? "" : s.toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", "");
        t = t.replaceAll("(을|를)?(좀)?(열어줘|열어주세요|열어|켜줘|켜주세요|켜|실행해줘|실행해|실행|틀어줘|틀어)$", "");
        t = t.replaceAll("(앱|어플)$", "");
        return t;
    }

    private final Runnable dictateTimeout = () -> {
        if (!dictating) return;
        voiceCmd = false;
        stopDictate();
        handBadge("");
        toast("받아쓰기가 끝나지 않아 멈췄어요 · 다시 브이 해 주세요");
    };

    private void releaseDictate() {
        h.removeCallbacks(dictateTimeout);
        final SpeechRecognizer d = dsr; dsr = null; dictating = false;
        if (d != null) h.post(() -> { try { d.destroy(); } catch (Exception e) { } });
    }

    private void stopDictate() {
        h.removeCallbacks(dictateTimeout);
        if (dsr != null) { try { dsr.cancel(); dsr.destroy(); } catch (Exception e) { } dsr = null; }
        dictating = false;
    }
}
