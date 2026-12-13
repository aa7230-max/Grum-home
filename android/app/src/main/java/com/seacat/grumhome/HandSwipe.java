package com.seacat.grumhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.hardware.Camera;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Surface;
import android.view.WindowManager;

import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.components.containers.Category;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.core.Delegate;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayDeque;
import java.util.List;

/**
 * ✋ 앱 밖에서도 손으로 조작: 카메라로 손을 보고 화면에 손 커서를 띄워요.
 *
 * 승룡님이 정한 제스처 (v1.0.18에서 커서 기준점을 **손바닥 중심**으로 바꿨어요)
 * - 🖐️ **손바닥 중심 = 커서**. 손목(#0) + 네 MCP(#5·#9·#13·#17)의 평균이라 주먹을 쥐거나 엄지·검지를
 *   붙여도 좌표가 거의 안 움직여요 — 겨냥한 자리에서 그대로 클릭돼요(엄지 기준은 손을 돌리면 흔들렸어요).
 *   켜면 첫 1초 동안 손바닥 크기·기준 각도·편한 중앙을 조용히 배워(첫 1초 자동 맞춤) 커서 없이 기다리지 않아요.
 *   천천히 조준할 땐 묵직하게 잠기고, 움직일 때는 문턱을 확 열어 곧바로 따라와요(적응형 감쇠 + 따라잡기).
 * - 👆 **엄지 + 검지** 붙이기 = **왼쪽 클릭**. 붙인 채 끌면 손가락에 1:1로 붙어 스크롤·끌기·
 *   잡아끌어 페이지 넘기기가 되고, 떼는 순간 손끝의 속도를 그대로 실어 관성이 이어져요.
 *   붙인 채 가만히 = 길게 누르기.
 * - 🖕 **새끼손가락만 세우기**(나머지 접고 엄지도 감춤) 0.38초 = **다음 장**.
 *   (v1.0.18) 예전의 '편 손을 좌우로 휘젓기 = 페이지 넘김'은 너무 민감해서 없앴어요.
 * - 🖱 **엄지 + 중지** 붙이기 = **오른쪽 클릭**(길게 누르기 메뉴·컨텍스트 메뉴).
 *   검지가 함께 붙어 있으면(엄지-검지 거리 0.42 안) 검지 클릭이 우선이라 서로 섞이지 않아요.
 *   (v1.0.6 의 '엄지+중지 클러치(멈춤)'는 이 오른쪽 클릭에게 자리를 비켜 줬어요)
 * - ✊ 주먹을 쥐면 = 0.09초 안에 그 자리 바로 클릭(선택). 손을 펴기를 기다리지 않아요. 쥐는 순간 커서를 잠그고 진동·눌림 링.
 *   (v1.0.12: 검지·중지·약지가 모두 접히면 소지가 살짝 펴져도 주먹으로 봐요 — 주먹 클릭이 안 듣던 문제)
 * - ✊ 입력창에 보낼 글이 있으면(✌️ 받아쓰기 직후 등) = 0.4초만 쥐어도 게이지가 차며 바로 전송. 보낸 뒤 펴도 클릭은 나가지 않아요.
 * - 🤟 엄지·검지·새끼를 펴고 중지·약지를 접은 채 0.45초 유지하면 손으로 조작을 꺼요(진동·배지·토스트로 알려 줘요).
 *   (예전 🖕 중지 손버릇도 계속 받아요: 안내는 🤟로만 해요)
 * - 손가락 펴짐은 프레임마다 조금씩 섞어(스무딩) 펴짐/접힘 문턱을 다르게 봐요(히스테리시스): 손 각도가 애매해도 깜빡이지 않아요.
 * - 어두운 곳: 화면 평균 밝기를 재서 노출을 올리고, 아주 어두우면 손 윤곽이 살도록 밝기를 보정해요(🌙).
 * - ✌️ 브이를 0.15초 들면 음성인식. 입력창에 커서가 있으면 구름 앱 안에서도 그 칸에 받아써요. 받아쓴 뒤 ✊을 쥐면 전송.
 * - 손바닥 → 손등으로 뒤집으면 **이전(뒤로 가기)**. 편 손을 옆으로 휘저으면 다음/이전 장, 위아래로 휘저으면 스크롤.
 * - 👎 엄지 아래로 = **손으로 조작 끄기**(커서·미니맵·잔상까지 즉시 0). 👍 엄지 위로 = 최근 앱.
 * - 버튼·앱 아이콘 근처에서는 커서가 중심으로 자석처럼 달라붙어요(🧲).
 * - 엄지와 네 손가락을 모두 모아 쥐고(🤏🤚 그랩) 오른쪽으로 돌리면 오른쪽(이전) 화면, 왼쪽으로 돌리면 왼쪽(다음) 화면 가로 스크롤.
 * - 오른쪽 끝(화면 폭 90% 이상)에서 엄지·검지를 붙여 위아래로 끌면 볼륨 조절(🔊).
 * - 카메라는 셀카(전면) / 바깥(후면)을 🎯 설정이나 구름 설정에서 골라요(hand_cam_rear).
 *
 * - 구름펫(OverlayService)이 켜고 끄고, 실제로 화면을 넘기는 일은 구름 비서 접근성 서비스(GrumAgentService)가 해요.
 * - 손이 보이면 바로 조작돼요. 1초 일시정지·타이핑 대기는 없앴어요(v7). 타자 치는 자세(손목이 카메라 아래 끝에
 *   걸치고 손끝이 위로 들리지 않음)에서만 누르기를 잠깐 막아요(⌨️ 타이핑 보호, 아주 좁게).
 * - (v1.0.12) 손끝·마디를 프레임마다 섞어(스무딩) 순간 튐을 줄였어요: PIP/DIP/TIP 가 덜 떨려
 *   클릭·오른쪽 클릭·주먹 판정이 안정적이에요. 커서는 그 위에 CursorFilter 가 한 번 더 묵직하게 담아요.
 * - (v1.0.13) 손 인식 유지: MediaPipe 검출/존재/추적 문턱을 조금 낮춰(0.50/0.40/0.40) 손이 기울거나 빠르게 움직여도
 *   끊기지 않게 했고, 이미 잡고 있던 손은 왼손/오른손 확신이 흔들려도(0.34) 모양이 손이면 이어서 잡아요.
 *   한두 프레임 놓쳐도 '연속 3프레임'과 스무딩을 초기화하지 않아 클릭이 잠기지 않아요. 카메라는 30fps 고정을 요청해요.
 * - (v10) 얼굴·배경이 손으로 찍히지 않게 왼손/오른손 확신을 다시 올리고(밝을 때 0.62 · 어두울 때 0.50),
 *   21개 점의 손바닥 폭·마디 길이·퍼짐이 손 모양인지 확인해요. 진짜 손이 3프레임 연속 보인 뒤에만 클릭·제스처를 허용해요.
 * - (v10) 주인이 손가락으로 화면을 직접 만지거나 키보드를 치는 동안(2초)은 카메라 제스처 클릭·입력을 멈춰요.
 *   키보드가 올라와 있으면 ✊ 주먹 클릭은 자판을 누르지 않아요(전송·받아쓰기는 그대로). 커서에 ⏸️ 로 보여 줘요.
 * - 손 인식은 MediaPipe 손 모델(약 8MB). 처음 켤 때 한 번 받아서 앱 안에 저장해요.
 * - 카메라 영상은 폰 밖으로 보내지 않아요. 저장하지도 않아요. 손 위치만 계산하고 버려요.
 * - 배터리: 손이 움직이거나 핀치 중일 때만 1초에 약 30번 보고, 손이 멈추면 15번, 안 보이면 6번으로 줄여요.
 *   5분 동안 손이 안 보이면 스스로 꺼져요.
 * - 화면 모양(펼친 Z 폴드 / 접힌 바)에 따라 커서 감도와 자석 반경을 스스로 맞춰요.
 * - 카메라 화면 가운데만(좌우 22% 여백) 폰 화면 0~100%로 매핑해요. 손을 조금만 움직여도 화면 양 끝에 닿아요.
 *   (v1.0.11) 세로는 HandMap 의 구간표로 매핑해요 — 카메라 세로 54%에서 화면 0.88(독), 56%에서 0.97, 60%에서 바닥.
 *   팔을 편하게 든 자세에서 손끝을 조금만 내려도 고정 바(독)가 있는 앱의 맨 아랫줄까지 100% 닿고, 위쪽은 예전과 같아요.
 *   (v1.0.12) 가로도 구간표: 카메라 x 0.22 → 화면 0.00, 0.78 → 화면 1.00 (양옆 끝까지 여유롭게 닿아요).
 *   (v1.0.13) 커서 체크포인트 = **엄지**(#4 0.65 + #3 0.35) + '가리키는 자리' 보정. 검지를 붙이거나 주먹을 쥐어도
 *   커서 이탈이 0.2% 안쪽이에요(계산 시험). 보정은 손이 움직일 때만 아주 느리게 따라가 가만히 있으면 흐르지 않아요.
 *   (v1.0.13) 커서 거르기는 화면 좌표가 아니라 손 좌표에서(CursorFilter: minCut 0.85 · beta 9.0 · 0.75% 데드 밴드 · 정지 잠금 ·
 *   크게 옮기면 문을 확 여는 따라잡기). 가만히 대고 있으면 한 점에 잠겨 떨지 않고, 손을 옮길 때는 뒤늦게 끌려오지 않아요
 *   (자석 틱/클릭 진동 · 클릭 리플은 OverlayService 가 그려요).
 * - (v1.0.6) ⏸ 엄지+중지 클러치는 v1.0.12 에서 **오른쪽 클릭**에게 자리를 비켜 줬어요.
 * - (v1.0.6) ✊ 클릭은 주먹을 쥐기 0.17초 전에 가리키던 자리에 잠가요(손끝이 말려도 아래로 밀리지 않아요).
 *   엄지+검지 두 번 톡톡(더블 핀치)도 클릭이에요. 🎯 설정에서 주먹만 / 핀치만 / 둘 다 고를 수 있어요.
 *
 * 방향: 카메라 원본은 센서 방향으로 누워 있어요. 안드로이드 표준 공식
 *   전면 = (센서각 + 화면회전) % 360 을 돌린 뒤 좌우만 거울(postScale(-1,1))
 *   후면 = (센서각 - 화면회전 + 360) % 360
 * 으로 세우면, Z 폴드처럼 접었다 펴거나 화면을 돌려도 영상이 똑바로 서고
 * 미니맵에 보이는 손과 실제 커서·클릭 위치가 같은 방향이 돼요.
 */
public class HandSwipe {
    public interface Listener {
        void onSwipe(String dir);          // "next" | "prev" | "down" | "up"
        void onState(String msg);           // 상태 한 줄 (켜짐, 모델 받는 중, 꺼짐 이유 등)
        /** 손 커서: x,y = 화면 0~1, state 0 = 손 없음(숨김), 1 = 가리키기, 2 = 누르는 중(잡기·주먹), 3 = 방금 클릭, 4 = 손 놓침, 5 = 일시정지 */
        default void onCursor(float x, float y, int state) { onCursor(x, y, state, false); }
        /** magnet = 버튼·아이콘에 자석처럼 달라붙은 상태 (링이 살짝 바뀌어요) */
        default void onCursor(float x, float y, int state, boolean magnet) { }
        /** ✊ 주먹을 짧게 쥐었다 폈다 = 그 자리 한 번 누르기 (0~1 좌표) */
        default void onTap(float x, float y) { }
        /** 엄지·검지를 붙인 채 옮겼다 뗐다 = 끌기 (0~1 좌표, 걸린 시간) / 거의 안 움직이고 오래 = 길게 누르기 */
        default void onDrag(float x0, float y0, float x1, float y1, long ms) { }
        default void onLongPress(float x, float y) { }
        /** 실시간 끌기: phase 0 = 손가락 대기, 1 = 옮기기, 2 = 떼기 (0~1 좌표) */
        default void onDragLive(int phase, float x, float y) { onDragLive(phase, x, y, 0f, 0f); }
        /** vx, vy = 최근 손 이동 속도(화면 비율/초). 떼는 순간 이 속도로 관성을 넘겨 줘요 */
        default void onDragLive(int phase, float x, float y, float vx, float vy) { }
        /** 미니맵: 카메라가 본 손 점 21개(x,y 0~1) + [42] = 집기 중이면 1. 손이 없으면 길이 0 */
        default void onHand(float[] pts) { }
        /** 진동: 1 = 살짝(끌기 시작), 2 = 톡(클릭), 3 = 꾹(길게 누르기) */
        default void onBuzz(int kind) { }
        /** 손바닥 → 손등으로 뒤집음 = 뒤로 가기 */
        default void onBack() { }
        /** ✌️ 브이를 들고 있음 = 음성인식(또는 입력창 받아쓰기) */
        default void onVoice() { }
        /** ✊ 주먹 게이지 0~1 (1이 되면 보내기). 주먹을 펴면 0이 와요 */
        default void onFistProgress(float progress) { }
        /** ✊ 주먹을 다 채움 = 보내기 */
        default void onSend() { }
        /** 🖕 (v1.0.18) 새끼손가락만 세우기 = 다음 장 (dir = +1). 기본은 기존 넘기기로 흘려보내요 */
        default void onPage(int dir) { onSwipe(dir > 0 ? "next" : "prev"); }
        /** 🤟(엄지·검지·새끼) 또는 🖕을 유지함 = 손으로 조작 끄기 */
        default void onHandOff() { }
        /** 👍 엄지를 위로 = 최근 앱(사용 중인 앱 목록) */
        default void onThumbDown() { }
        /** 🖱 엄지+중지 = 오른쪽 클릭(그 자리의 길게 누르기 메뉴). 0~1 좌표 */
        default void onRightClick(float x, float y) { }
        /** 🔊 오른쪽 끝 볼륨 존에서 위아래 끌기: steps > 0 = 키우기, < 0 = 줄이기 */
        default void onVolume(int steps) { }
        /** 🏷 지금 인식 중인 제스처 ("🖐️ 이동", "🤏 클릭/끌기", "⏸️ 일시정지" …). 빈 문자열이면 숨겨요 */
        default void onGesture(String tag) { }

        /** 🔍 (v1.0.16) 공중 조그 스크롤: +1 = 아래로, -1 = 위로 (한 걸음씩 부드럽게) */
        default void onScroll(int dir) { }

        /** 🔍 (v1.0.16) 양손 핀치 줌: +1 = 확대, -1 = 축소 */
        default void onZoom(int dir) { }
        /** ✋ 손 조작이 스스로 꺼졌어요(10초 미사용·모델 실패·🤟·👎). 커서·미니맵·안내 문구를 즉시 지워 주세요 */
        default void onClosed() { }
    }

    static final String MODEL_URL = "https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task";
    private static final long IDLE_OFF_MS = 10000L;        // 10초 동안 손을 안 쓰면 스스로 꺼져요 (배터리·오인 방지)
    private static final long THUMB_DOWN_MS = 180;         // 👍/👎 엄지 = 최근 앱 (0.42 → 0.18초: 세우자마자 빠릿하게)
    private static final long THUMB_DOWN_COOLDOWN_MS = 900;
    private static final long WINDOW_MS = 380;             // 휘젓기를 재는 시간
    private static final long COOLDOWN_MS = 600;            // 넘기기 사이 쉬는 시간 (800 → 600: 연달아 넘기기 답답하지 않게)
    // 집기: 엄지·검지가 '확실히' 붙을 때만 잡아요.
    //   v1.0.11: 문턱은 PinchGate 가 손바닥 크기로 나눈 3D 거리에 이중 문턱(ON 0.25 / OFF 0.40 / SURE 0.55)으로 판단해요.
    //   손을 기울이거나 멀어져도 같은 '손 기준' 거리라 헛클릭·헛해제가 줄어요.
    private static final long PINCH_LOCK_AGO_MS = 170;     // 접촉 순간 커서를 0.17초 전 자리에 잠그기 (오므리며 밀리는 문제)
    private static final long BACK_COOLDOWN_MS = 900;      // 손등 뒤집기 뒤 쉬는 시간 (550 → 900: 전환 구간에서 두 번 가지 않게)
    private static final long VOICE_HOLD_MS = 150;         // ✌️ 브이 유지 = 음성인식 (180 → 150: 카톡·구름 앱에서 바로)
    private static final long VOICE_COOLDOWN_MS = 700;
    private static final long VOICE_GRACE_MS = 170;        // 약지가 한두 프레임 펴져도 브이 유지를 끊지 않아요
    private static final long FIST_SEND_MS = 300;          // ✊ 보낼 글이 있는 입력창: 0.3초만 쥐면 바로 전송 (v1.0.24 0.4 → 0.3초)
    /** (v1.0.24) 세로 잡아끌기 스크롤 배율: 손이 움직인 거리의 1.5배 */
    static final float SCROLL_GAIN = 1.5f;
    private static final long FIST_COOLDOWN_MS = 800;      // 전송이 두 번 나가지 않게
    static final long FIST_CLICK_CONFIRM_MS = 34;  // ✊ (v1.0.16) 70 → 34ms: 한 프레임(30fps)만 확실해지면 바로 클릭 = '누르면 즉시'
    static final long SHAKA_HOLD_MS = 350;         // 🤙 (엄지·새끼만 편 전화 모양) = 공중 음성 입력
    private static final long FIST_CLICK_COOLDOWN_MS = 400; // 연달아 클릭할 때 이만큼만 쉬어요
    private static final long OFF_HOLD_MS = 450;          // 🤟(엄지·검지·새끼)을 이만큼 유지하면 손으로 조작 끄기
    private static final long OFF_HOLD_EXTRA_MS = 220;     // 엄지가 안 잡히는 각도면 이만큼 더 기다렸다가 꺼요(오인식 방지)
    private static final long OFF_GRACE_MS = 200;         // 한두 프레임(가려짐·흔들림)은 유지로 봐요
    private static final long OFF_COOLDOWN_MS = 1400;     // 끄기 뒤 다시 켰을 때 바로 또 꺼지지 않게
    // 🖐️ 손바닥/손등 판정 문턱: 이미 아는 쪽은 더 낮은 확신에서도 유지하고(히스테리시스),
    //    옆으로 선 구간에서는 '모름'으로 두어 전환 중 방향이 튀지 않게 해요.
    private static final float PALM_SOLID = 0.30f;         // 이만큼 확신해야 새 방향으로 인정 (이전 0.18)
    private static final float PALM_HOLD = 0.20f;          // 이미 그 방향일 때는 이만큼만 보여도 유지
    private static final long PALM_SETTLE_MS = 110;        // 옆으로 선 구간을 벗어난 뒤 이만큼 지나야 인정
    private static final long PALM_MIN_HOLD_MS = 120;      // 한 방향을 보여 준 최소 시간 (전환 중 깜빡임 방지)
    private static final int PALM_SOLID_FRAMES = 3;        // 같은 방향이 3프레임(약 0.09초) 연속
    private static final float PALM_SMOOTH = 0.34f;        // 법선 스무딩 (손이 돌 때 천천히 따라가요)
    private static final int REARM_FRAMES = 3;             // 자세를 푼 것이 이만큼 연속 확인돼야 다음 발동
    // ✋ v10: 얼굴·배경 오인 차단 · 직접 만지는 동안 일시정지
    private static final int STABLE_FRAMES = 3;            // 진짜 손이 이만큼(약 0.1초) 연속 보여야 클릭·제스처를 허용
    // 🖱 오른쪽 클릭 = 엄지 + 중지 접촉 (v1.0.12). v1.0.6 의 '엄지+중지 클러치(멈춤)'는 여기로 대신해요.
    private static final long RIGHT_CLICK_COOLDOWN_MS = 700;  // 오른쪽 클릭이 연달아 나가지 않게
    private static final float RIGHT_INDEX_SEP = PinchGate.INDEX_SEP;  // 엄지-검지가 이보다 가까우면 '검지 클릭'이 우선
    // 🤙 손끝·마디 스무딩 (v1.0.12): 마디(PIP/DIP)와 손끝(TIP)을 프레임마다 조금씩 섞어 순간 튐을 줄여요.
    //    1.0 = 손이 보이는 그대로, 0 = 완전히 붙잡음. 손바닥(0·5·9·13·17)은 크게 움직이므로 가볍게만 섞어요.
    //    (v1.0.13) 커서 체크포인트가 된 **엄지**는 조금 더 빨리 따라오게 했어요(0.55 → 0.62): 무게는 CursorFilter 가 잡아요.
    private static final float SMOOTH_WRIST = 0.86f, SMOOTH_PALM = 0.80f, SMOOTH_THUMB = 0.62f;
    private static final float SMOOTH_PIP = 0.50f, SMOOTH_DIP = 0.46f, SMOOTH_TIP = 0.45f;
    // ✊ 클릭은 쥐기 직전(150~200ms)에 가리키던 자리에 잠가요 (손끝이 말려 아래로 밀리는 문제)
    private static final long FIST_LOCK_AGO_MS = 170;    // 👆 클릭 방식: 0 = 주먹+엄지·검지(둘 다), 1 = 주먹만, 2 = 엄지·검지만 (🎯 설정에서 바꿔요)
    private static final long DPINCH_MS = 500;             // 엄지·검지 두 번 톡톡 = 더블 클릭으로 봐요
    private static final float HANDED_MIN = 0.62f;         // 왼손/오른손을 가릴 만한 확신 (얼굴·그림자를 손으로 보지 않게)
    private static final float HANDED_MIN_DARK = 0.50f;    // 어두운 곳에서도 최소 이만큼은 돼야 손이에요
    // 🖐️ (v1.0.13) 이미 잡고 있던 손은 확신이 흔들려도 이어서 잡아요: 손을 기울이거나 빨리 움직이면
    //   왼손/오른손 점수가 잠깐 떨어지는데, 그때 손을 '놓친 것'으로 보면 커서가 끊겨요. 모양이 손이면 유지해요.
    private static final float HANDED_KEEP = 0.34f, HANDED_KEEP_DARK = 0.28f;
    private static final long HAND_KEEP_MS = 400;          // 이 안에 손을 봤으면 '잡고 있던 손'이에요
    private static final float KEY_TOP_FALLBACK = 0.72f;   // 키보드 위치를 못 재도 입력칸에 커서가 있으면 이 아래는 자판으로 봐요
    // 손가락 펴짐 판정: 마디(PIP)보다 손끝(TIP)이 손목에서 이만큼 더 멀면 '편 것'. 위/아래 문턱을 다르게(히스테리시스)
    private static final float EXT_UP = 1.055f, EXT_HYST = 0.06f;   // 검지·중지·약지: 1.055 넘으면 펴짐, 0.995 아래면 접힘
    // ✊ (v1.0.14) 주먹 판정은 '펴짐 비율'이 아니라 **손끝이 손가락 사슬을 따라 얼마나 말렸나**로 봐요(FistGate).
    //   카메라 쪽으로 뻗은 손가락은 짧게 보여 '편 것'으로 잘못 잡히고(그래서 주먹이 ✌️·그랩에 가로채였어요),
    //   주먹은 손끝이 손바닥 안으로 말려 사슬 길이에 비해 아주 가까워져요.
    //   👍/👎 는 엄지가 확실히 떨어져 곧게 선 경우에만 — 주먹 위에 엄지가 감긴 모양은 클릭이에요.
    private static final int[] FTIPS = {8, 12, 16, 20};    // 검지·중지·약지·소지 끝
    private static final float DRAG_LIVE_MOVE = 0.008f;    // 끌기 시작: 화면의 0.8%만 움직여도 바로 손가락에 붙여요
    private static final long DRAG_LIVE_MS = 24;            // 끌기 시작: 이만큼만 지나면 붙여요 (45 → 24: 잡자마자 따라와요)
    private static final float GRAB_TIP = 0.42f;           // 엄지 끝에서 이만큼(손 크기 기준) 안에 손가락 끝이 모이면 그랩
    private static final float GRAB_KEEP = 0.55f;          // 그랩을 잡은 뒤엔 이만큼까지 벌어져도 유지 (한 프레임 흔들림에 안 풀리게)
    private static final float GRAB_DX = 0.04f;            // 그랩한 채 화면의 4%만큼만 좌우로 옮겨도 가로 스크롤 한 칸 (7% → 4%)
    private static final float GRAB_TURN = 0.18f;          // 그랩한 채 손목을 약 10°만 돌려도 한 칸 (23° → 10°)
    private static final float PINCH_SURE_OFF = 0.36f;     // 이만큼 벌리면 바로 뗀 것 (그 전엔 2프레임 연속 벌어져야 뗀 것)
    private static final long GRAB_HOLD_MS = 60;           // 그랩을 잡은 뒤 이만큼만 지나면 돌리기를 봐요 (90 → 60)
    private static final int[] TIPS = {8, 12, 16, 20};     // 검지·중지·약지·소지 끝
    private static final float EDGE_X = 0.90f;             // 화면 오른쪽 끝 = 볼륨 존
    private static final float VOL_STEP = 0.022f;          // 화면 높이의 2.2%마다 볼륨 1칸
    // 적응형 프레임: 움직이거나 핀치 중 30ms · 손이 멈춤 70ms · 손이 안 보임 1.5초 뒤 160ms (배터리)
    private static final long GAP_ACTIVE = 33, GAP_STILL = 70, GAP_IDLE = 160, GAP_LOST = 80;

    private final Context ctx;
    private final Listener cb;
    private HandlerThread camThread, workThread;
    private Handler camH, workH;
    private Camera cam;
    private SurfaceTexture tex;
    private HandLandmarker lm;
    private int pw, ph, orient;
    private volatile boolean front = true;
    private volatile boolean on = false, busy = false;
    private volatile long frameGap = GAP_ACTIVE;           // 적응형 프레임 간격
    private long lastFrame = 0, lastHand = 0, lastSwipe = 0, startedAt = 0;
    /** ⚡ (v1.0.18) 카메라가 열린 뒤 · 손을 처음 잡은 때 — GPU 가 '손을 하나도 못 잡는' 경우를 가려내요 */
    private long camStartAt = 0, firstHandAt = 0;
    // 구름펫을 켜자마자 자동으로 켜진 경우: 첫 화면이 들어온 뒤 6초 동안 손을 못 보면 스스로 꺼져요
    private static final long AUTO_QUIT_MS = 6000L;
    private volatile boolean autoStart = false;
    private boolean autoSawHand = false; private long autoFirstFrame = 0;
    private final ArrayDeque<float[]> hist = new ArrayDeque<>(); // {t, x, y}
    private int[] argb;
    private Bitmap rawBm, rotBm;
    private Canvas rotCanvas;
    private final Matrix rotM = new Matrix();              // 매 프레임 새로 만들지 않아요(메모리 할당 0)
    private final RectF rotBox = new RectF();

    // 손 방향·속도 (구름펫 🎯 설정에서 바꿔요)
    private volatile boolean flipX = false, flipY = false;
    private volatile float speed = 1f;
    private volatile boolean rearCam = false;              // 📷 바깥(후면) 카메라로 손을 봐요

    // 👎 엄지 아래로 → 최근 앱 / 🕐 마지막으로 '뭔가 한' 시각 (10초 테스트)
    private long thumbDownAt = 0, thumbDownLast = 0, lastAct = 0;
    private boolean idledOut = false;
    private long lastMoveAt = 0;

    public HandSwipe(Context c, Listener l) { ctx = c.getApplicationContext(); cb = l; loadTuning(); }

    public boolean isOn() { return on; }

    /** 📷 지금 손을 보는 카메라가 바깥(후면)인가 */
    public boolean isRear() { return rearCam; }

    /** 📷 셀카(전면) ↔ 바깥(후면) 카메라를 바꿔요. 켜져 있으면 카메라를 잠깐 닫았다 다시 열어요. */
    public void setCamera(boolean rearIn) {
        rearCam = rearIn;
        try { ctx.getSharedPreferences("grum_overlay", Context.MODE_PRIVATE).edit().putBoolean("hand_cam_rear", rearIn).apply(); } catch (Throwable ignored) { }
        final Handler ch = camH;
        if (ch != null && on) ch.post(() -> { try { if (!on) return; closeCamera(); openCamera(); } catch (Throwable ignored) { } });
    }

    /** 🎯 손 방향·속도: 좌우/상하 반전과 커서 속도를 바로 반영해요. */
    public void setTuning(boolean flipXin, boolean flipYin, float sp) {
        flipX = flipXin; flipY = flipYin;
        speed = (sp < 0.5f || sp > 2.5f) ? 1f : sp;
        fx.reset(); fy.reset();
    }
    /** 👆 클릭 방식: 0 = 주먹+엄지·검지(둘 다), 1 = 주먹만, 2 = 엄지·검지만 */
    public void setClickMode(int m) { clickMode = (m < 0 || m > 2) ? 0 : m; }
    private void loadTuning() {
        try {
            SharedPreferences p = ctx.getSharedPreferences("grum_overlay", Context.MODE_PRIVATE);
            flipX = p.getBoolean("hand_flip_x", false);
            flipY = p.getBoolean("hand_flip_y", false);
            float sp = p.getFloat("hand_speed", 1f);
            speed = (sp < 0.5f || sp > 2.5f) ? 1f : sp;
            rearCam = p.getBoolean("hand_cam_rear", false);
            int cm = p.getInt("hand_click", 0);
            clickMode = (cm < 0 || cm > 2) ? 0 : cm;
            cal = HandCal.load(p.getString("hand_cal", ""));
            applyCal();
        } catch (Throwable ignored) { }
    }

    /** ✋ 내 손 3초 맞춤 결과를 두 판정기(FistGate·PinchGate)에 반영해요 (미설정이면 기본값 그대로) */
    private void applyCal() {
        fistGate.setPersonal(cal.fistTight(), cal.fistLoose());
        pinch.setPersonal(cal.pinchOn(), cal.pinchOff(), cal.pinchSure());
    }

    /** 저장된 맞춤 값을 다시 읽어요 (설정에서 기본값으로 돌리거나 다시 맞출 때) */
    public void reloadCal() {
        try {
            cal = HandCal.load(ctx.getSharedPreferences("grum_overlay", Context.MODE_PRIVATE).getString("hand_cal", ""));
            applyCal();
        } catch (Throwable ignored) { }
    }

    /** ⚙ 설정의 「✋ 내 손 3초 맞춤」: 편 손 1초 → 주먹 1초 → 엄지·검지 1초 */
    public void startCalibration() {
        calibrating = true; calPhase = 0; calPhaseAt = SystemClock.uptimeMillis();
        calOpen = calFist = calPinch = 0; calN = 0;
        try { cb.onState("✋ 내 손 3초 맞춤 · ①편 손을 1초 보여 주세요"); } catch (Throwable ignored) { }
    }

    /** 지금 맞춤 중인가 (설정 화면 안내·시험용) */
    public boolean isCalibrating() { return calibrating; }

    /** 맞춤 결과를 한 줄로 (설정 화면에 보여 줘요) */
    public String calSummary() {
        if (!cal.valid()) return "✋ 아직 맞춤하지 않았어요 (기본값으로 쓰는 중)";
        return String.format(java.util.Locale.ROOT, "✋ 내 손 맞춤됨 · 편 손 %.2f · 주먹 %.2f · 핀치 %.2f", cal.open, cal.fist, cal.pinch);
    }

    public synchronized void start() { start(false); }

    /** auto = true: 구름펫이 켜질 때 자동으로 켠 것 → 2초 동안 손을 안 쓰면 스스로 꺼져요 */
    public synchronized void start(boolean auto) {
        if (on) return;
        loadTuning();
        autoStart = auto; autoSawHand = false; autoFirstFrame = 0;
        on = true; startedAt = SystemClock.uptimeMillis(); lastHand = startedAt; noHandHinted = false;
        lastAct = startedAt; lastMoveAt = startedAt; thumbDownAt = 0; idledOut = false;
        // (v1.0.16) 새 세션: 정확도 장치를 모두 초기 상태로
        accel.reset(); tiltFix.reset(); coast.reset(); joints.reset(); occlusion.reset();
        glock.clear(); primary.reset(); jog.reset(); zoom2.reset(); zero.reset(); clickMed.reset();
        palmAim.reset(); pinkyGate.reset(); still.reset(); vgate.reset(); zone.reset(); voiceFocus = false; voiceFocusAt = 0;
        // (v1.0.17) 손이 옆으로 서는 구간 동결·추론 크기 고정·시간 기준 평활도 새 세션으로
        palmTurn.reset(); inferScale.reset(); lastSmoothAt = 0; smoothDt = LandSmooth.DEFAULT_MS;
        lastAccAt = startedAt; lastDetectAt = 0; shakaAt = 0; shakaArmed = true;
        updateScreenMode(startedAt, true);
        workThread = new HandlerThread("grum-hand-work"); workThread.start(); workH = new Handler(workThread.getLooper());
        camThread = new HandlerThread("grum-hand-cam"); camThread.start(); camH = new Handler(camThread.getLooper());
        workH.post(() -> {
            try {
                File f = modelFile();
                if (!f.exists() || f.length() < 1_000_000) { cb.onState("손 모델 받는 중… (처음 한 번, 약 8MB)"); download(f); }
                try {
                    lm = createLm(f);
                } catch (Throwable broken) {
                    // 모델 파일이 깨져 있으면(중간에 꺼져 반쯤 받은 파일 등) 한 번 지우고 다시 받아 봐요
                    try { f.delete(); } catch (Throwable ignored) { }
                    cb.onState("손 모델을 다시 받는 중… (약 8MB)");
                    download(f);
                    lm = createLm(f);
                }
                camH.post(this::openCamera);
                camH.postDelayed(watchdog, 900);
            } catch (Throwable e) { fail("손 모델을 못 불러왔어요: " + e.getMessage()); }
        });
    }

    private HandLandmarker createLm(File f) throws Exception {
        long now = SystemClock.uptimeMillis();
        // ⚡ (v1.0.16) GPU 먼저 시도 → 실패하면 즉시 CPU. GPU는 발열이 적고 빠르지만 기기·드라이버에 따라
        //   초기화가 실패하거나 **아무 결과도 안 주는(손을 한 번도 못 잡는) 경우**가 있어요.
        //   (v1.0.18) 그래서 ① 한 번이라도 GPU가 2.5초 동안 손을 하나도 못 잡으면 CPU 로 바꿔 다시 만들고,
        //   ② 그 사실을 기억해(hand_cpu_first) 다음부터는 CPU 로 시작해요 — ⚔️ 소드 월드도 안드로이드에서 CPU로 돌아요.
        boolean cpuFirst = cpuFirst();
        if (cpuFirst) {
            gpuWatch.begin(false, now);
            HandLandmarker c = tryCreate(f, false);
            if (c != null) {
                try { cb.onState("⚡ 손 인식 CPU 모드 (이 폰에 맞춰 기억해 둔 설정)"); } catch (Throwable ignored) { }
                return c;
            }
            gpuWatch.begin(true, now);
            return tryCreate(f, true);
        }
        gpuWatch.begin(true, now);
        HandLandmarker g = tryCreate(f, true);
        if (g != null) {
            try { cb.onState("⚡ 손 인식 GPU 가속"); } catch (Throwable ignored) { }
            return g;
        }
        gpuWatch.begin(false, now);
        try { cb.onState("손 인식 CPU 모드 (GPU 미지원 기기)"); } catch (Throwable ignored) { }
        return tryCreate(f, false);
    }

    /** 이 폰에서 GPU 가 손을 못 잡아 CPU 로 고정해 둔 적이 있나 */
    private boolean cpuFirst() {
        try { return ctx.getSharedPreferences("grum_overlay", Context.MODE_PRIVATE).getBoolean("hand_cpu_first", false); }
        catch (Throwable e) { return false; }
    }

    private void rememberCpuFirst() {
        try { ctx.getSharedPreferences("grum_overlay", Context.MODE_PRIVATE).edit().putBoolean("hand_cpu_first", true).apply(); }
        catch (Throwable ignored) { }
    }

    /** GPU/CPU 로 실제 손 인식기를 만들어요. 실패하면 null (상위에서 CPU로 다시 시도) */
    private HandLandmarker tryCreate(File f, boolean gpu) {        try {
            BaseOptions.Builder b = BaseOptions.builder().setModelAssetBuffer(map(f));
            if (gpu) b.setDelegate(Delegate.GPU);
            return HandLandmarker.createFromOptions(ctx, HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(b.build())
                .setRunningMode(RunningMode.VIDEO).setNumHands(2)   // 🖐️🖐️ 양손 줌을 위해 2손까지 봐요(주 손 락이 커서를 잡아요)
                // v10: 문턱을 너무 낮추면(0.26) 얼굴 턱·배경이 손으로 잡혀 주먹 클릭이 저절로 나갔어요.
                //   검출은 안정권으로 올리고(0.55), 추적은 조금 낮게(0.50) 둬서 진짜 손은 이어서 잡아요. 모양 검사(plausibleHand)가 한 번 더 걸러요.
                // (v1.0.13) 손 인식이 끊기지 않게: 검출 0.50 · 존재 0.40 · 추적 0.40.
                // (v1.0.16) ⚔️ 소드 월드(0.45/0.45/0.40)와 비교해 검출을 0.45로 낮추고 추적을 0.35까지 풀었어요 —
                //   손이 기울거나 빠르게 움직여도 이어서 잡아요. 얼굴·그림자는 ghost()·plausibleHand()가 두 겹으로 걸러요.
                // ⚔️ (v1.0.18) 존재·추적을 소드 월드와 같은 값으로 맞췄어요(0.45 / 0.40): 추적 문턱이 너무 낮으면
                //   배경·얼굴이 '이어지는 손'으로 남아 커서가 엉뚱한 곳에 붙고, 진짜 손은 흔들려 보였어요.
                .setMinHandDetectionConfidence(0.45f).setMinHandPresenceConfidence(0.45f).setMinTrackingConfidence(0.40f)
                .build());
        } catch (Throwable e) {
            return null;
        }
    }

    /* ═══════════ (v1.0.16) ⚡ 와치독 · GPU 폴백 ═══════════ */

    /** 0.5초마다: 인식 루프가 멈췄나 · GPU가 도중에 실패했나 (앱이 애먹지 않게 조용히 복구) */
    private final Runnable watchdog = new Runnable() {
        @Override public void run() {
            if (!on) return;
            long now = SystemClock.uptimeMillis();
            try {
                if (lastDetectAt > 0 && now - lastDetectAt > 1400) {
                    // 결과가 오래 안 와요: 카메라를 닫았다 열고 인식기를 새로 만들어요
                    lastDetectAt = now;
                    camH.post(() -> { try { if (on) { closeCamera(); openCamera(); } } catch (Throwable ignored) { } });
                    workH.post(HandSwipe.this::reinitLm);
                } else if (gpuWatch.gpu() && camStartAt > 0 && firstHandAt == 0 && now - camStartAt > 2500) {
                    // ⚡ (v1.0.18) GPU 가 2.5초 동안 손을 **하나도** 못 잡았어요 = 결과를 안 주는 드라이버일 수 있어요.
                    //   이번에는 CPU 로 다시 만들고, 다음부터 이 폰은 CPU 로 시작해요.
                    camStartAt = now;
                    rememberCpuFirst();
                    workH.post(HandSwipe.this::reinitLm);
                } else if (gpuWatch.stalled(now)) {
                    workH.post(HandSwipe.this::reinitLm);
                }
            } catch (Throwable ignored) { }
            camH.postDelayed(this, 500);
        }
    };

    /** 인식기를 다시 만들어요 (와치독·GPU 폴백). work 스레드에서만 불러요 */
    private void reinitLm() {
        if (!on || reinitPending) return;
        reinitPending = true;
        try {
            HandLandmarker old = lm;
            lm = createLm(modelFile());
            if (old != null) { try { old.close(); } catch (Throwable ignored) { } }
            gpuWatch.touch(SystemClock.uptimeMillis());
            armsReset();
        } catch (Throwable e) {
            try { cb.onState("손 인식을 다시 준비했어요"); } catch (Throwable ignored) { }
        } finally { reinitPending = false; }
    }

    /** GPU 실행 중 예외가 나면 즉시 CPU로 내려가요 (한 번 내려가면 세션 동안 CPU) */
    private void gpuFallback(long now) {
        gpuWatch.fail(now);
        if (gpuWatch.gpu() || reinitPending) return;
        reinitPending = true;
        try {
            HandLandmarker old = lm;
            lm = tryCreate(modelFile(), false);
            if (old != null && lm != null) { try { old.close(); } catch (Throwable ignored) { } }
            armsReset();
            try { cb.onState("⚡ GPU를 쓸 수 없어 CPU로 안전하게 바꿨어요"); } catch (Throwable ignored) { }
        } catch (Throwable ignored) { } finally { reinitPending = false; }
    }

    /** 인식기를 새로 만들면 잡고 있던 손 상태를 풀어요 (없는 손으로 누르지 않게) */
    private void armsReset() {
        stableFrames = 0; smReady = false; joints.reset(); occlusion.reset(); coast.reset();
        primary.reset(); glock.clear(); pinch.reset(); palmAim.reset(); pinkyGate.reset();
        palmTurn.reset(); lastSmoothAt = 0;   // 🔄 (v1.0.17) 전환 구간 동결·평활 간격도 처음부터
    }

    public synchronized void stop() {
        if (!on) return;
        on = false;
        // ✋ 커서·미니맵·안내 문구까지 같이 치우라고 알려 줘요 (10초 미사용·모델 실패로 스스로 꺼질 때 잔상이 남지 않게)
        try { cb.onClosed(); } catch (Throwable ignored) { }
        final Handler ch = camH, wh = workH;
        if (ch != null) { ch.removeCallbacks(watchdog); ch.post(() -> { closeCamera(); camThread.quitSafely(); }); }
        if (wh != null) wh.post(() -> {
            try { if (lm != null) lm.close(); } catch (Throwable e) {}
            lm = null;
            recycleBitmaps();
            workThread.quitSafely();
        });
    }

    private void fail(String why) { cb.onState(why); new Handler(Looper.getMainLooper()).post(this::stop); }

    // ───────── 모델 ─────────
    private File modelFile() { return new File(ctx.getFilesDir(), "hand_landmarker.task"); }

    private void download(File f) throws Exception {
        File tmp = new File(f.getPath() + ".part");
        HttpURLConnection c = (HttpURLConnection) new URL(MODEL_URL).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(30000);
        if (c.getResponseCode() != 200) throw new Exception("모델 받기 실패 " + c.getResponseCode());
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
            byte[] b = new byte[64 * 1024]; int n; long total = 0;
            while ((n = in.read(b)) > 0) { out.write(b, 0, n); total += n; if (total > 40_000_000) throw new Exception("모델이 너무 커요"); }
        } finally { c.disconnect(); }
        if (tmp.length() < 1_000_000 || !tmp.renameTo(f)) throw new Exception("모델 파일이 이상해요");
    }

    private static ByteBuffer map(File f) throws Exception {
        try (FileInputStream in = new FileInputStream(f); FileChannel ch = in.getChannel()) {
            MappedByteBuffer m = ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size());
            ByteBuffer d = ByteBuffer.allocateDirect((int) ch.size()); d.put(m); d.rewind();
            return d;
        }
    }

    // ───────── 카메라 (셀카/바깥, 작은 해상도) ─────────
    @SuppressWarnings("deprecation")
    private void openCamera() {
        if (!on) return;
        try {
            int want = rearCam ? Camera.CameraInfo.CAMERA_FACING_BACK : Camera.CameraInfo.CAMERA_FACING_FRONT;
            int id = -1; Camera.CameraInfo info = new Camera.CameraInfo();
            for (int i = 0; i < Camera.getNumberOfCameras(); i++) { Camera.getCameraInfo(i, info); if (info.facing == want) { id = i; break; } }
            // 고른 카메라가 없는 폰이면 반대쪽으로 넘어가요 (없다고 아무것도 안 되면 안 되니까)
            if (id < 0) {
                int alt = want == Camera.CameraInfo.CAMERA_FACING_BACK ? Camera.CameraInfo.CAMERA_FACING_FRONT : Camera.CameraInfo.CAMERA_FACING_BACK;
                for (int i = 0; i < Camera.getNumberOfCameras(); i++) { Camera.getCameraInfo(i, info); if (info.facing == alt) { id = i; break; } }
            }
            if (id < 0) { id = 0; Camera.getCameraInfo(0, info); }
            front = info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT; orient = info.orientation;
            cam = Camera.open(id);
            Camera.Parameters p = cam.getParameters();
            Camera.Size best = null; long bestScore = Long.MAX_VALUE;
            // 640×480 근처: 멀리 있는 손도 픽셀이 뭉개지지 않아요 (프레임은 적응형으로 줄여 배터리를 아껴요)
            for (Camera.Size s : p.getSupportedPreviewSizes()) {
                long area = (long) s.width * s.height;
                long score = Math.abs(area - 640L * 480L);
                if (area > 800L * 600L) score += 250_000;        // 너무 크면 버벅여요
                if (area < 480L * 360L) score += 200_000;        // 너무 작으면 먼 손을 놓쳐요
                if (Math.abs((long) s.width * 3 - (long) s.height * 4) > 8) score += 40_000; // 4:3 선호
                if (score < bestScore) { bestScore = score; best = s; }
            }
            if (best != null) p.setPreviewSize(best.width, best.height);
            try { if (p.isZoomSupported()) p.setZoom(0); } catch (Throwable ignored) { } // 가장 넓은 화각
            // 🎞 (v1.0.13) 30fps 고정을 요청해요: 프레임 간격이 들쭉날쭉하면 커서가 덜컥거리고 추적도 끊겨요.
            try {
                java.util.List<int[]> fps = p.getSupportedPreviewFpsRange();
                int[] pick = null;
                if (fps != null) {
                    for (int[] r : fps) {                       // 30fps 를 포함하면서 상·하한이 가장 좁은 것
                        if (r != null && r.length == 2 && r[1] >= 30000 && r[0] <= 30000
                                && (pick == null || (r[1] - r[0]) < (pick[1] - pick[0]))) pick = r;
                    }
                }
                if (pick != null) p.setPreviewFpsRange(pick[0], pick[1]);
            } catch (Throwable ignored) { }
            try { java.util.List<String> fm = p.getSupportedFocusModes(); if (fm != null && fm.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO)) p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO); } catch (Throwable ignored) { }
            cam.setParameters(p);
            Camera.Size sz = cam.getParameters().getPreviewSize(); pw = sz.width; ph = sz.height;
            tex = new SurfaceTexture(42);
            cam.setPreviewTexture(tex);
            final int len = pw * ph * 3 / 2;
            cam.addCallbackBuffer(new byte[len]); cam.addCallbackBuffer(new byte[len]);
            cam.setPreviewCallbackWithBuffer((data, c) -> {
                long now = SystemClock.uptimeMillis();
                if (!on) return;
                if (busy || now - lastFrame < frameGap) { c.addCallbackBuffer(data); return; }
                busy = true; lastFrame = now;
                final Bitmap bm = toBitmap(data, now);
                c.addCallbackBuffer(data);
                workH.post(() -> { try { detect(bm, now); } catch (Throwable e) { /* 한 프레임 실패는 무시 */ } finally { busy = false; } });
            });
            cam.startPreview();
            camStartAt = SystemClock.uptimeMillis(); firstHandAt = 0;   // ⚡ GPU 무반응 판정의 기준점
            try { fx.reset(); fy.reset(); zone.reset(); curHist.clear(); } catch (Throwable ignored) { }   // 카메라가 바뀌면 커서를 새로 맞춰요
            cb.onState(front ? "✋ 손으로 조작 켜짐 (셀카) · 손바닥으로 가리키고, 검지를 엄지에 붙여 클릭·끌기, 주먹은 클릭/보내기, 🖕는 다음 장, 🤟은 끄기"
                              : "✋ 손으로 조작 켜짐 (바깥 카메라) · 손을 폰 뒤쪽에 비춰 주세요. 손바닥으로 가리키고, 주먹은 클릭/보내기, 🖕는 다음 장, 🤟은 끄기");
        } catch (Throwable e) { fail("카메라를 못 켰어요: " + e.getMessage()); }
    }

    @SuppressWarnings("deprecation")
    private void closeCamera() {
        try { if (cam != null) { cam.setPreviewCallbackWithBuffer(null); cam.stopPreview(); cam.release(); } } catch (Throwable e) {}
        cam = null;
        try { if (tex != null) tex.release(); } catch (Throwable e) {}
        tex = null;
    }

    private void recycleBitmaps() {
        try { if (rawBm != null) rawBm.recycle(); } catch (Throwable ignored) { }
        try { if (rotBm != null) rotBm.recycle(); } catch (Throwable ignored) { }
        try { if (inferBm != null) inferBm.recycle(); } catch (Throwable ignored) { }
        rawBm = null; rotBm = null; rotCanvas = null; inferBm = null; inferCanvas = null;
    }

    /** 🌙 어두운 곳에서 노출을 올려요 (1.2초에 한 번, 값이 바뀔 때만 카메라 설정을 건드려요) */
    private void tuneExposure() {
        Camera c = cam;
        if (c == null) return;
        try {
            Camera.Parameters p = c.getParameters();
            int max = p.getMaxExposureCompensation(), min = p.getMinExposureCompensation();
            if (max == min) return;
            float l = luma;
            int want;
            if (l < 60f) want = max;                                        // 아주 어두움: 최대
            else if (l < 85f) want = Math.round(max * 0.75f);
            else if (l < 110f) want = Math.round(max * 0.45f);
            else if (l < 135f) want = Math.round(max * 0.15f);
            else if (l > 200f && min < 0) want = Math.round(min * 0.35f);    // 너무 밝으면 조금 줄여요
            else want = 0;
            if (want > max) want = max;
            if (want < min) want = min;
            if (want != p.getExposureCompensation()) {
                p.setExposureCompensation(want);
                c.setParameters(p);
                lastExpTune = SystemClock.uptimeMillis();
            }
        } catch (Throwable ignored) { }
    }

    // 화면이 지금 몇 도 돌아가 있나 (0/90/180/270)
    @SuppressWarnings("deprecation")
    private int displayDegrees() {
        try {
            WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
            int r = wm.getDefaultDisplay().getRotation();
            return r == Surface.ROTATION_90 ? 90 : r == Surface.ROTATION_180 ? 180 : r == Surface.ROTATION_270 ? 270 : 0;
        } catch (Throwable e) { return 0; }
    }
    // 안드로이드 표준 카메라 공식: 전면은 센서각+화면회전(그리고 좌우 거울), 후면은 센서각-화면회전
    private int uprightDegrees() {
        int d = displayDegrees();
        return front ? (orient + d) % 360 : (orient - d + 360) % 360;
    }

    // NV21 → 화면에 똑바로 선 비트맵. 매 프레임 새로 만들지 않고 두 장을 돌려 써요 (버벅임 줄이기)
    // 🌙 어두우면 밝기를 올려(감마) 손 윤곽이 살도록 하고, 화면 평균 밝기(luma)를 재서 노출을 맞춰요.
    private Bitmap toBitmap(byte[] yuv, long now) {
        int w = pw, h = ph;
        if (argb == null || argb.length != w * h) argb = new int[w * h];
        // 💡 (v1.0.16) 지난 프레임 평균 밝기로 게인·감마 표(LUT)를 갱신해요 — 밝은 곳은 1배 그대로,
        //   어두운 곳은 게인 + 감마로 손 윤곽(대비)을 살려요. 픽셀마다 표만 읽으면 돼서 비용이 거의 없어요.
        bright.update(luma);
        long sum = 0; int cnt = 0;
        for (int y = 0; y < h; y++) {
            int yRow = y * pw, uvRow = pw * ph + (y >> 1) * pw;
            boolean sampleRow = (y & 7) == 0;
            for (int x = 0; x < w; x++) {
                int Yraw = yuv[yRow + x] & 0xff;
                if (sampleRow && (x & 7) == 0) { sum += Yraw; cnt++; }
                int Y = bright.map(Yraw);
                int uvi = uvRow + (x & ~1);
                int V = (yuv[uvi] & 0xff) - 128, U = (yuv[uvi + 1] & 0xff) - 128;
                int y1 = 1192 * Y;
                int r = (y1 + 1634 * V) >> 10, g = (y1 - 833 * V - 400 * U) >> 10, b = (y1 + 2066 * U) >> 10;
                r = r < 0 ? 0 : (r > 255 ? 255 : r); g = g < 0 ? 0 : (g > 255 ? 255 : g); b = b < 0 ? 0 : (b > 255 ? 255 : b);
                argb[y * w + x] = 0xff000000 | (r << 16) | (g << 8) | b;
            }
        }
        if (rawBm == null || rawBm.isRecycled() || rawBm.getWidth() != w || rawBm.getHeight() != h)
            rawBm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        if (cnt > 0) luma += ((float) sum / cnt - luma) * 0.25f;   // 몇 프레임 섞어 급한 밝기 변화에 놀라지 않게
        rawBm.setPixels(argb, 0, w, 0, 0, w, h);

        int deg = uprightDegrees();
        boolean swap = deg == 90 || deg == 270;
        int ow = swap ? h : w, oh = swap ? w : h;
        if (rotBm == null || rotBm.isRecycled() || rotBm.getWidth() != ow || rotBm.getHeight() != oh) {
            if (rotBm != null) try { rotBm.recycle(); } catch (Throwable ignored) { }
            rotBm = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888);
            rotCanvas = new Canvas(rotBm);
        }
        if (rotCanvas == null) rotCanvas = new Canvas(rotBm);
        rotM.setRotate(deg);
        if (front) rotM.postScale(-1, 1);  // 셀카는 좌우만 거울 (상하를 뒤집지 않아요)
        rotBox.set(0, 0, w, h);
        rotM.mapRect(rotBox);
        rotM.postTranslate(-rotBox.left, -rotBox.top);   // 돌린 그림이 캔버스 안에 딱 맞게
        rotCanvas.drawBitmap(rawBm, rotM, null);
        return rotBm;
    }

    /** 🎞 (v1.0.17) 추론용 비트맵: 입력 크기는 InferScale 이 세션에 한두 번만 정해요.
     *  (예전엔 45ms 경계에서 몇 초마다 바뀌어 MediaPipe 추적이 매번 초기화되고 손을 놓쳤어요) */
    private Bitmap inferBitmap(Bitmap bm) {
        if (!inferScale.half()) return bm;
        int w = Math.max(64, bm.getWidth() / 2), h = Math.max(64, bm.getHeight() / 2);
        if (inferBm == null || inferBm.isRecycled() || inferBm.getWidth() != w || inferBm.getHeight() != h) {
            try { if (inferBm != null) inferBm.recycle(); } catch (Throwable ignored) { }
            inferBm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            inferCanvas = new Canvas(inferBm);
        }
        if (inferCanvas == null) inferCanvas = new Canvas(inferBm);
        inferCanvas.drawBitmap(bm, new android.graphics.Rect(0, 0, bm.getWidth(), bm.getHeight()),
            new android.graphics.Rect(0, 0, w, h), null);
        return inferBm;
    }

    /** 🎯 여러 후보 중 주 손 하나: 크기·확신으로 고르고, 고른 손에 락을 걸어요 */
    private int pickPrimary(HandLandmarkerResult r, List<List<NormalizedLandmark>> hands, long now, boolean two) {
        int n = hands.size();
        int k = 0;
        float[] sz = new float[n], sc = new float[n], cxs = new float[n], cys = new float[n];
        int[] idx = new int[n];
        for (int i = 0; i < n; i++) {
            List<NormalizedLandmark> q = hands.get(i);
            if (q == null || q.size() < 21) continue;
            float s = Math.max(1e-4f, dist(q.get(0), q.get(9)));
            if (!HandQuality.sizeOk(s) || !plausibleHand(q, s)) continue;
            sz[k] = s; sc[k] = handedScoreAt(r, i);
            cxs[k] = (q.get(0).x() + q.get(9).x()) * 0.5f;
            cys[k] = (q.get(0).y() + q.get(9).y()) * 0.5f;
            idx[k] = i; k++;
        }
        if (k == 0) return -1;
        float[] s2 = new float[k], c2 = new float[k], x2 = new float[k], y2 = new float[k];
        System.arraycopy(sz, 0, s2, 0, k); System.arraycopy(sc, 0, c2, 0, k);
        System.arraycopy(cxs, 0, x2, 0, k); System.arraycopy(cys, 0, y2, 0, k);
        int pick = primary.pick(s2, c2, x2, y2, now, false);
        return pick < 0 ? -1 : idx[pick];
    }

    /** 🖐️🖐️ 양손 줌: 두 손 사이 거리 변화로 2핑거 핀치를 주입해요 (두 손이 다 보일 때만) */
    private void feedTwoHandZoom(List<List<NormalizedLandmark>> hands, int main, long now) {
        int other = -1;
        for (int i = 0; i < hands.size(); i++) if (i != main && hands.get(i).size() >= 21) { other = i; break; }
        if (other < 0) { zoom2.feed(0, false, now); return; }
        List<NormalizedLandmark> a = hands.get(main), b = hands.get(other);
        float ax = (a.get(0).x() + a.get(9).x()) * 0.5f, ay = (a.get(0).y() + a.get(9).y()) * 0.5f;
        float bx = (b.get(0).x() + b.get(9).x()) * 0.5f, by = (b.get(0).y() + b.get(9).y()) * 0.5f;
        float d = (float) Math.hypot(ax - bx, ay - by);
        int z = zoom2.feed(d, true, now);
        if (z != 0 && glock.acquire(GestureLock.ZOOM, now)) {
            lastZoomAt = now; lastAct = now;
            cb.onBuzz(2); cb.onZoom(z);
            flashBadge(z > 0 ? "🔍 확대" : "🔍 축소", now, 700);
        }
        if (now - lastZoomAt > 400 && glock.owner() == GestureLock.ZOOM) glock.release(GestureLock.ZOOM, now);
    }

    // ───────── 손 → 커서 · 누르기 · 끌기 · 휘젓기 ─────────
    // 🖐️ 손떨림 거르기 = CursorFilter (원유로필터 + 데드 밴드 + 정지 잠금)
    //   v1.0.11: 화면 좌표가 아니라 **손(카메라) 좌표**에서 거른 뒤 매핑해요. 아래쪽 매핑이 2~4배 늘어나는데
    //   화면 좌표에서 거르면 손떨림도 같이 커져서, 같은 세기로 흔들려도 화면 아래(독)에서 더 크게 떨렸어요.
    //   정지 잠금 덕분에 가만히 대고 있으면 커서가 한 점에 '딱' 붙어 바들바들 떨지 않아요.
    //   minCut 낮음 = 느리게 조준할 때 강하게 붙잡아 묵직, beta 높음 = 빠를 때 지체 없이 따라옴
    private final CursorFilter fx = new CursorFilter(1.05f, 10.0f), fy = new CursorFilter(1.05f, 10.0f, true);
    /** 끄는 동안(손가락이 화면을 미는 동안)은 1:1로 즉시 따라오게, 놓거나 조준할 땐 묵직하게 */
    private void filterFor(boolean dragging) {
        if (dragging) { fx.set(CursorFilter.DRAG_CUT, 0.4f); fy.set(CursorFilter.DRAG_CUT, 0.4f); }
        // v1.0.13: minCut 0.62 → 1.05 · beta 5.6 → 10 (가만히 있을 땐 정지 잠금이 떨림을 잡고, 움직일 때는
        //   문턱이 빠르게 열려 손을 곧바로 따라가요. 크게 옮긴 프레임은 CursorFilter 가 더 확 열어 줘요)
        // (v1.0.24) 손을 더 자유롭게: minCut 1.05 → 1.8 · beta 10 → 16 (덜 묵직하고 곧바로 따라와요)
        else { float m = bigScreen ? 1.9f : 1.8f, b = bigScreen ? 17.0f : 16.0f; fx.set(m, b); fy.set(m, b); }
        fx.setDragging(dragging); fy.setDragging(dragging);
    }
    private boolean idxDown = false;
    private long dragT0 = 0;
    private boolean noHandHinted = false;   // '손이 안 보여요' 안내를 한 번만
    private float dragX0, dragY0, dragMoved;
    private float cx = 0.5f, cy = 0.5f, lastRx = 0.5f, lastRy = 0.5f;
    private final ArrayDeque<float[]> curHist = new ArrayDeque<>();   // {t, x, y} 최근 커서 자리 (주먹·핀치가 시작되기 직전 자리를 찾기 위해)
    private boolean liveDrag = false, pinchConsumed = false;
    // 🤏 엄지-검지 접촉 판정: 손바닥 크기로 나눈 3D 거리 + 이중 문턱 (PinchGate 가 계산해요)
    private final PinchGate pinch = new PinchGate(4, 8);      // 👆 왼쪽 클릭·끌기
    private final PinchGate midGate = PinchGate.rightClick(); // 🖱 오른쪽 클릭 (엄지+중지)
    private final float[] pts63 = new float[63];    // 이번 프레임 21개 랜드마크(x,y,z) — 스무딩한 값
    // 🤙 마디·손끝 평활 (v1.0.12): 21개 점을 종류별로 조금씩 섞어 순간 튐을 줄여요
    private final float[] sm63 = new float[63];
    private boolean smReady = false;
    private float pinDelX = 0, pinDelY = 0;         // 접촉 순간 커서를 잠근 자리와 지금 자리의 차 (끌 때 튀지 않게)
    private int dragAxis = 0;                      // 끌기 방향: 0 = 아직 모름, 1 = 세로, 2 = 가로, 3 = 자유(원 그리기)
    private float dragAng = Float.NaN, dragTurn = 0;   // 손이 돈 각도 누적 (원 그리기 감지)
    // 손등 뒤집기(뒤로 가기)
    private long backCooldown = 0;
    private int palmState = 0, palmPending = 0;    // 0 = 모름 · 1 = 손바닥 · 2 = 손등
    private long palmStateAt = 0, palmPendingAt = 0;
    // 🖐️↩️ 손바닥↔손등 전환 구간: 법선을 섞어(스무딩) 보고, 손이 옆으로 서는 동안은 '모름'으로 두어
    //   전환 중 엉뚱한 손가락 수·방향이 섞여 뒤로가기가 튀지 않게 해요.
    private float palmMix = Float.NaN;              // +손바닥 / -손등 (크기 = 확신)
    private int palmWant = 0, palmWantFrames = 0;   // 같은 방향이 몇 프레임 연속됐나
    private long palmTransitAt = 0;                 // 마지막으로 '손이 옆으로 서서 모름'이었던 때
    private boolean flipArmed = true;               // 한 번 뒤로 간 뒤엔 손바닥을 다시 보여야 다음 뒤로가기
    // ✋ 손바닥/손등 판정은 '이 손이 오른손인가'에 기대요. 뒤집는 동안 MediaPipe가 왼손/오른손을
    //    잠깐 바꿔 보면 방향이 통째로 뒤집혀 뒤로가기가 튀어요 → 확실히 바뀌기 전까지는 직전 값을 유지해요.
    private boolean handRight = false, handRightKnown = false;
    private int handRightFrames = 0;
    // ✌️ 브이 = 음성인식, ✊ 주먹 = 보내기/클릭, 🤟(또는 🖕) = 끄기
    private long voiceStart = 0, voiceReady = 0, voiceLastAt = 0;
    private boolean voiceFired = false;
    private long fistStart = 0, fistReady = 0;
    private float fistX = 0.5f, fistY = 0.5f;       // ✊ 클릭·전송은 주먹 쥐기 직전 커서 자리에 잠가요
    private boolean fistFired = false;
    private int fistModeLocked = 0;                 // 주먹을 쥔 순간의 모드(0 클릭 · 1 보내기 · 2 받아쓰기 중)를 유지해요
    // 🖱 엄지+중지 = 오른쪽 클릭 (v1.0.12: v1.0.6 의 엄지+중지 클러치를 대신해요)
    private long rightClickAt = 0;
    private boolean rcArmed = true; private int rcOpen = 0;   // 한 번 누르면 손을 떼야 다음 번에 또 나가요
    // 👆 클릭 방식 · 엄지+검지 두 번 톡톡
    private volatile int clickMode = 0;            // 0 = 주먹+핀치, 1 = 주먹만, 2 = 핀치만
    private long pinchTapAt = 0; private float pinchTapX = 0.5f, pinchTapY = 0.5f;
    private long offStart = 0, offLast = 0, offReady = 0;
    private boolean offFired = false, offThumb = false;
    // 🔁 중복 발동 방지(재장전): 한 번 발동한 동작은 '손을 폈다'가 확인돼야 다시 나가요.
    //    손이 떨려 주먹·브이·🤟·최근앱이 한두 프레임 깜빡여도 같은 동작이 2~3번 연달아 실행되지 않아요.
    private boolean fistArmed = true, voiceArmed = true, offArmed = true, thumbArmed = true;
    private int fistOpenFrames = 0, voiceOpenFrames = 0, offOpenFrames = 0;
    // 👍 엄지 위로 · 👎 엄지 아래로 = 최근 앱 (둘 다 같은 동작)
    private long thumbAt = 0, thumbLast = 0;
    // 손가락 펴짐 스무딩·히스테리시스 (프레임마다 갱신)
    private final float[] extMix = {Float.NaN, Float.NaN, Float.NaN, Float.NaN};
    private final boolean[] extOn = new boolean[4];
    // ✊ (v1.0.14) 손끝이 손바닥 쪽으로 말렸나 (FistGate 가 말림 비율·히스테리시스를 맡아요)
    private final FistGate fistGate = new FistGate();
    // 🌙 저조도: 카메라 화면 평균 밝기(luma)와 밝기 보정 배율
    private volatile float luma = 128f;
    private float gain = 1f;
    private long lastExpTune = 0;
    private float fistProg = 0;
    // 🧲 자석 · 🔊 볼륨 · 🏷 배지
    private boolean magOn = false, magHas = false, lastMagnet = false;
    private float magK = 0, lastMagX = 0, lastMagY = 0;
    private long magTickAt = 0; private float magTickX = 0, magTickY = 0;   // 자석에 '새로' 붙은 자리 (틱 진동)
    // 🤏🤚 5손가락 그랩 = 가로 스크롤 · ⌨️ 타이핑 보호
    private int grabFrames = 0;
    private boolean grabOn = false;
    private float grabX0, grabY0, grabA0; private long grabT0 = 0;
    private int relFrames = 0;                     // 엄지·검지가 몇 프레임 연속 벌어졌나 (끌기 끊김 방지)
    // 🖐️ (v1.0.18) 첫 1초 자동 맞춤 — 손바닥 크기·기준 각도·편한 중앙을 배워요 (수동 「내 손 3초 맞춤」과 별개)
    private final PalmAim palmAim = new PalmAim();
    // 🖕 (v1.0.18) 새끼손가락만 세우면 = 다음 장 (휘젓기 페이지 넘김을 이것으로 대신해요)
    private final PinkyGate pinkyGate = new PinkyGate();
    // 🧊 (v1.0.19) 정지 잠금: 손을 가만히 들면 커서 이동 0 (MediaPipe 떨림·가속 누적 흔들림 제거)
    private final StillLock still = new StillLock();
    // 🪜 (v1.0.20) 하단 정밀 감속: 화면 0.65 아래로 갈수록 커서 속도 0.52배 (아래 바 한 칸씩 조준)
    private final PrecisionZone zone = new PrecisionZone();
    // 🎙 (v1.0.19) ✌️·🤙 음성 제스처 문턱: 입력칸 포커스가 없거나 클릭 의도가 있으면 받지 않아요
    private final VoiceGate vgate = new VoiceGate();
    /** 🎙 음성 제스처를 받아도 되는지 볼 때의 '입력칸 있음' (느슨한 쪽 — 다른 앱 배려).
     *  클릭 보호에 쓰는 inputFocus(엄격)와 섞지 않으려고 따로 둬요. */
    private boolean voiceFocus = false;
    private long voiceFocusAt = 0;

    /* ═══════════ (v1.0.16) 손 추적·정확도 장치들 ═══════════ */
    /** ⚡ 속도 비례 가속 커서 (느리면 0.75배 정밀 · 빠르면 1.45배) */
    private final PointerAccel accel = new PointerAccel();
    /** 📐 손바닥 3D 기울기 보정 (2D 원근 단축 되돌리기) — v1.0.18 부터 손바닥 중심 포인터라 쓰지 않아요(기록용) */
    private final TiltFix tiltFix = new TiltFix();
    /** 🔮 0.2초 손 놓침 예측 이어주기 */
    private final LostCoast coast = new LostCoast();
    /** 💡 저조도 자동 밝기 보정 (게인 + 감마 LUT) */
    private final BrightnessFix bright = new BrightnessFix();
    /** 🦴 뼈 길이·각도 제한 + 🫥 가려진 마디 복원 */
    private final JointGuard joints = new JointGuard();
    private final OcclusionFix occlusion = new OcclusionFix();
    /** 🛡️ 제스처 충돌 방지 상태 머신 / ⚡ GPU 와치독 */
    private final GestureLock glock = new GestureLock();
    private final GpuWatchdog gpuWatch = new GpuWatchdog();
    /** 🎯 주 손 고정 락 / 📊 클릭 3프레임 중앙값 / 🔄 손 편 자세 영점 */
    private final PrimaryHand primary = new PrimaryHand();
    private final ClickMedian clickMed = new ClickMedian();
    private final ZeroDrift zero = new ZeroDrift();
    /** 🔍 양손 줌 · 공중 조그 스크롤 */
    private final TwoHandZoom zoom2 = new TwoHandZoom();
    private final AirJog jog = new AirJog();
    // 🔄 (v1.0.17) 손이 옆으로 서는 '전환 구간': 그동안 펴짐·주먹 판정을 얼려요 (⚔️ 소드 월드 edge)
    private final PalmTurn palmTurn = new PalmTurn();
    // 🎞 (v1.0.17) 추론 입력 크기는 한 번 정하면 흔들리지 않게 (MediaPipe 추적이 끊기지 않아요)
    private final InferScale inferScale = new InferScale();
    private long lastSmoothAt = 0;                  // 마디 평활의 프레임 간격을 재려고 (v1.0.17)
    private long smoothDt = LandSmooth.DEFAULT_MS;  // 이번 프레임 간격(ms) — fps 가 변해도 반응이 같게
    /** ✋ 내 손 3초 맞춤 */
    private HandCal cal = new HandCal();
    private volatile boolean calibrating = false;
    private int calPhase = 0;
    private long calPhaseAt = 0;
    private double calOpen, calFist, calPinch;
    private int calN = 0;
    /** 📱 화면 비율 ROI */
    private volatile float aspect = 0.46f;
    private HandMap.Roi roi = HandMap.roiFor(0.46f);
    private long lastAccAt = 0, lastDetectAt = 0, lastShaka = 0, shakaAt = 0;
    private boolean shakaArmed = true;
    private long lastJogAt = 0, lastZoomAt = 0;
    /** 🎞 추론 해상도(느리면 절반으로 줄여 30fps 유지) */
    private Bitmap inferBm; private Canvas inferCanvas;
    private float inferMs = 12f;
    private boolean reinitPending = false;
    private int occlFixed = 0;   // 이번 프레임에 복원한 마디 수
    private float lastThX = 0.5f, lastThY = 0.5f;  // (v1.0.13~17) 지난 프레임 엄지 체크포인트 — v1.0.18 부터 쓰지 않아요
    private boolean inputFocus = false, inputHasText = false; private long focusAt = 0;      // 입력창에 커서·보낼 글이 있나(0.5초마다 확인)
    private volatile float keyboardTop = 0f;           // ⌨️ 올라온 키보드의 위쪽 y(0~1). 없으면 0
    private int stableFrames = 0;                      // 진짜 손이 연속으로 보인 프레임 수 (얼굴·배경 1프레임 오인 차단)
    private float stillX = 0.5f, stillY = 0.5f; private long stillAt = 0;  // 손이 멈춰 있던 자리
    private boolean volMode = false, volEligible = false;
    private float volBaseY = 0; private int volSteps = 0;
    private String badge = ""; private long badgeHoldUntil = 0;
    private float prevNx = Float.NaN, prevNy = 0; private long prevNt = 0;
    private float curVX = 0, curVY = 0;
    // 화면 모양 (Z 폴드 펼침/접힘)
    private volatile boolean bigScreen = false;
    private long lastModeAt = 0;

    // 🗺️ 커서 매핑 = HandMap (카메라 0~1 → 화면 0~1)
    //   v1.0.11: 세로를 구간표로 바꿔, 팔을 편하게 든 자세에서 손끝이 카메라 세로 54~60%만 내려와도
    //   화면 맨 아랫단(독 중앙~하단, 화면 0.96)까지 닿아요. 위쪽은 예전과 비슷해 조준 감각이 그대로예요.
    private static float clamp01(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }
    /** 화면이 넓으면(펼친 폴드) 조금 더 크게, 좁으면(접힌 바) 조금 더 곱게 움직여요 */
    private float screenGain() { return bigScreen ? 1.10f : 1.03f; }   // 1.0보다 조금 커야 매핑한 끝까지 실제 화면 끝에 닿아요
    // 🎯 속도: 가운데(0.5)를 기준으로 움직인 거리를 늘리거나 줄여요 — **매핑 전에** 적용해 화면 끝·독 도달을 지켜요
    /** 🎯 속도: 가운데(0.5)를 기준으로 움직인 거리를 늘리거나 줄여요 — **매핑 전에** 적용해 화면 끝·독 도달을 지켜요.
     *  (v1.0.16) 기기 모양 ROI 까지 함께 적용해요 */
    private float tune(float v, boolean xAxis) {
        return xAxis ? HandMap.x(v, speed, screenGain(), flipX, roi) : HandMap.y(v, speed, screenGain(), flipY, roi);
    }

    /** 📱 화면 크기·종횡비로 펼침/접힘을 알아채 커서 감도와 자석 반경을 맞춰요 (1초에 한 번만 확인) */
    @SuppressWarnings("deprecation")
    private void updateScreenMode(long now, boolean force) {
        if (!force && now - lastModeAt < 1000) return;
        lastModeAt = now;
        try {
            WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
            DisplayMetrics dm = new DisplayMetrics();
            wm.getDefaultDisplay().getRealMetrics(dm);
            int w = Math.max(1, dm.widthPixels), h = Math.max(1, dm.heightPixels);
            float ratio = Math.min(w, h) / (float) Math.max(w, h);
            // 📱 (v1.0.16) 화면 비율로 쓸 카메라 범위(ROI)를 골라요 (좁고 긴 · 보통 · 펼침 · 가로)
            aspect = w / (float) h;
            roi = HandMap.roiFor(aspect);
            boolean big = ratio > 0.65f || (w / Math.max(1f, dm.density)) >= 600f;   // 펼친 폴드·태블릿 모드
            if (big != bigScreen || force) {
                bigScreen = big;
                // 펼친 화면은 손이 크게 움직여도 안 떨리게, 접힌 화면은 곱게 따라오게 (끄는 중이면 그대로)
                if (!idxDown) filterFor(false);
            }
            GrumAgentService.handSnapConfig(big);   // 자석 달라붙기 반경도 화면에 맞춰요
        } catch (Throwable ignored) { }
    }

    private static float[] handPoints(List<NormalizedLandmark> p, boolean pinch) {
        float[] mp = new float[43];
        for (int k = 0; k < 21; k++) { mp[k * 2] = p.get(k).x(); mp[k * 2 + 1] = p.get(k).y(); }
        mp[42] = pinch ? 1 : 0;
        return mp;
    }

    private void setBadge(String b, long now) {
        if (now < badgeHoldUntil) return;          // 잠깐 보여 주는 표시가 아직 남아 있어요
        if (b == null) b = "";
        if (b.equals(badge)) return;
        badge = b; cb.onGesture(b);
    }
    private void flashBadge(String b, long now, long ms) {
        if (b == null) b = "";
        badgeHoldUntil = now + ms;
        badge = b; cb.onGesture(b);
    }

    private void detect(Bitmap bm, long now) {
        if (lm == null || !on) return;   // bm은 돌려 쓰는 비트맵이라 여기서 지우지 않아요
        // ⏱️ 자동으로 켜진 거라면 '첫 화면이 들어온 뒤' 6초 안에 손을 보는지 봐요: 안 보이면 조용히 꺼요.
        //    (모델 받기·카메라 준비 시간을 세지 않아요: 예전엔 준비하다 2초가 지나 바로 꺼져 '먹통'처럼 보였어요)
        if (autoStart && !autoSawHand) {
            if (autoFirstFrame == 0) autoFirstFrame = now;
            else if (now - autoFirstFrame > AUTO_QUIT_MS) {
                fail("6초 동안 손이 안 보여서 손으로 조작을 자동으로 껐어요 · ✋ 버튼으로 켜면 계속 써요");
                return;
            }
        }
        long t0 = SystemClock.uptimeMillis();
        HandLandmarkerResult r;
        try {
            r = lm.detectForVideo(new BitmapImageBuilder(inferBitmap(bm)).build(), now);
        } catch (Throwable e) {
            gpuFallback(SystemClock.uptimeMillis());      // ⚡ GPU가 도중에 실패하면 즉시 CPU로 (앱은 계속 돌아요)
            lostHand(now);
            return;
        }
        long t1 = SystemClock.uptimeMillis();
        lastDetectAt = t1;
        gpuWatch.ok(t1, t1 - t0);
        inferMs += ((t1 - t0) - inferMs) * 0.20f;         // 🎞 느릴 때는 다음 프레임을 절반 해상도로
        // 🎞 (v1.0.17) 입력 크기는 한 번 정하면 흔들리지 않게 (예전엔 45ms 경계에서 몇 초마다 바뀌어
        //   MediaPipe 추적이 매번 초기화됐어요 — 손을 놓치던 큰 원인)
        if (inferScale.feed(t1 - t0, t1)) {
            try { cb.onState(inferScale.half() ? inferScale.describe() + " · 느린 기기라 추론만 가볍게 줄였어요"
                                               : inferScale.describe() + " · 추론을 다시 또렷하게 켰어요"); } catch (Throwable ignored) { }
        }
        idleCheck(now);                     // ⏱ 10초 조용하면 스스로 꺼요 (손이 보여도 아무 것도 안 하면)
        List<List<NormalizedLandmark>> hands = r.landmarks();
        if (hands == null || hands.isEmpty()) { lostHand(now); return; }
        updateScreenMode(now, false);
        // 🌙 어두우면 노출을 올려 손을 놓치지 않게 (카메라 스레드에서 1.2초에 한 번만)
        if (now - lastExpTune > 1200) {
            lastExpTune = now;
            final Handler ch = camH;
            if (ch != null) ch.post(this::tuneExposure);
        }
        // 🎯 (v1.0.16) 주 손 고정 락 + 배경 노이즈 차단: 여러 손·배경이 잡혀도 가장 크고 확신 높은
        //   손 하나만 커서로 써요. 커서가 엉뚱한 배경 손으로 튀지 않아요.
        boolean twoHands = hands.size() >= 2;
        int hi = pickPrimary(r, hands, now, twoHands);
        if (hi < 0) { lostHand(now); return; }
        List<NormalizedLandmark> p = hands.get(hi);
        float size = Math.max(1e-4f, dist(p.get(0), p.get(9)));
        // 👻 손인 척하는 그림자(책상·얼굴·타자 치는 손) 거르기: 확신이 낮거나 크기·모양이 손 모양이 아니면 없는 것으로 봐요
        //   (v1.0.13) 이미 잡고 있던 손이면 문턱을 낮춰 이어서 잡아요 — 손을 기울이거나 빨리 움직여 확신이 잠깐 떨어져도
        //   커서·클릭이 끊기지 않게. 모양 검사(plausibleHand)는 그대로라 얼굴·그림자는 계속 걸러져요.
        boolean holding = now - lastHand < HAND_KEEP_MS && stableFrames >= STABLE_FRAMES;
        float handScore = handedScoreAt(r, hi);
        // 👻 (v1.0.17) '왼손/오른손 확신'을 손 검출 확신처럼 쓰지 않아요(HandQuality). 주먹·손바닥 정면에서는
        //   그 점수가 0.5 근처로 떨어져 진짜 손이 계속 유령으로 버려졌어요. 이제는 아주 낮은 바닥만 보고,
        //   얼굴·그림자는 모양 검사(plausibleHand)가 걸러요 (⚔️ 소드 월드와 같은 방식).
        if (!HandQuality.sizeOk(size) || !HandQuality.accept(handScore, holding, luma) || !plausibleHand(p, size)) { lostHand(now); return; }
        stableFrames = Math.min(60, stableFrames + 1);
        lastHand = now;
        if (firstHandAt == 0) firstHandAt = now;   // ⚡ GPU 가 손을 잡았어요 (CPU 폴백 판정용)
        coast.reset();                     // 🔮 손을 다시 잡었어요: 예측은 끝
        primary.track(palmX(p), palmY(p), size, now);   // 🖐️ (v1.0.17) 손목+네 MCP 평균 중심 (소드 월드)
        boolean ready = stableFrames >= STABLE_FRAMES;   // 진짜 손이 3프레임쯤 연속 보였을 때만 클릭·제스처를 허용해요
        if (autoStart) autoSawHand = true;   // 손을 한 번이라도 봤으면 자동 꺼짐을 하지 않아요
        // 입력창 상태(0.5초에 한 번): 커서가 들어가 있나 / 보낼 글이 있나 / 키보드가 올라와 있나 (✌️ 받아쓰기·✊ 전송·클릭을 가르는 기준)
        if (now - focusAt > 500) {
            focusAt = now;
            inputFocus = GrumAgentService.handTypingFocus();   // 정말 커서가 든 입력칸만(화면에 보이는 입력칸 때문에 클릭이 막히지 않게)
            inputHasText = inputFocus && GrumAgentService.handFocusedText();
            keyboardTop = GrumAgentService.handKeyboardTop();  // ⌨️ 키보드가 차지한 화면 영역
        }
        // ✋ 주인이 직접 만지는 중이면: 카메라 제스처(클릭·끌기·보내기·받아쓰기)가 끼어들지 않게 2초 쉬어요.
        //    (터치·누르기·글자 입력 이벤트는 GrumAgentService 가 조용히 세요. 우리가 넣은 제스처는 세지 않아요)
        if (GrumAgentService.handUserTouched(2000)) {
            if (idxDown) endDrag(now, true);
            if (fistProg > 0) { fistProg = 0; cb.onFistProgress(0); }
            hist.clear(); resetHold(); resetFingers();
            grabOn = false; grabFrames = 0; pinchConsumed = false; volMode = false; volEligible = false;
            palmState = 0; palmPending = 0; palmMix = Float.NaN; palmWant = 0; palmWantFrames = 0;
            fadeFistReady(now);   // 만지고 있는 동안 다시 장전 (클릭이 막히지 않게)
            cb.onHand(handPoints(p, false));
            cb.onCursor(cx, cy, 5, false);                       // ⏸️ 일시정지 커서
            setBadge("✋ 직접 만지는 중 · 잠깐 쉼", now);
            frameGap = GAP_STILL;                               // 화면을 만지고 있을 땐 카메라도 천천히 (배터리)
            return;
        }
        // 🤙 마디·손끝 평활 (v1.0.12): 랜드마크 21개를 종류별 세기로 섞어요.
        //   손바닥(0·5·9·13·17)은 손 전체가 움직이므로 가볍게(0.80~0.86), 마디(PIP/DIP)와 손끝(TIP)은
        //   더 묵직하게(0.45~0.55) 섞어 순간 튐·떨림을 줄여요. 판정에 쓰는 pts63 은 이 평활한 값을 써요.
        smoothLandmarks(p, now);
        // 🔄 (v1.0.17) 손이 옆으로 서는 전환 구간(⚔️ 소드 월드 edge): 21점이 납작하게 뭉개져 손가락이 겹쳐 보여요.
        //   그동안은 펴짐·주먹 판정을 얼려(직전 자세 유지) 새 제스처가 튀어 나가지 않게 해요.
        boolean turning = palmTurn.update(pts63);
        // 🤏 엄지-검지(왼쪽 클릭) · 엄지-중지(오른쪽 클릭) 접촉: MediaPipe 21점 3D를 '손바닥 크기'로 나눈 거리로 봐요 (PinchGate).
        //   접촉 직전 프레임들을 조금씩 섞어(이동 평균) 한 프레임 튐에 클릭이 새지 않게 하고,
        //   붙는 문턱과 떼는 문턱을 따로 두어(히스테리시스) 손끝이 떨려도 깜빡이지 않아요.
        boolean pinchNow = pinch.update(pts63, now);
        boolean midTouch = midGate.update(pts63, now);
        float palmSize = pinch.palm();
        float di = PinchGate.pair(pts63, 4, 8, palmSize);    // 엄지·검지 (손 기준 거리)
        float dm = PinchGate.pair(pts63, 4, 12, palmSize);   // 엄지·중지

        // 손가락을 폈는지 접었는지 먼저 봐요: 주먹일 때 엄지가 검지·중지를 스쳐 클릭이 새는 걸 막아요
        // v9: 프레임마다 조금씩 섞어 스무딩하고, 펴짐/접힘 문턱을 다르게 둬요(히스테리시스): 손 각도가 애매해도 깜빡이지 않아요
        // 🔄 (v1.0.17) 손이 옆으로 서는 전환 구간에는 펴짐·주먹 판정을 **둘 다 얼려요** (직전 자세 유지).
        //   이때만 21점이 납작하게 뭉개져 손가락 수가 한 프레임씩 튀어요.
        if (!turning) {
            updateFingers(sm63, smoothDt);
            fistGate.update(sm63, LandSmooth.alpha(0.55f, smoothDt));   // 🤙 (v1.0.17) fps 가 변해도 같은 시간으로 섞어요
        }
        // ✋ (v1.0.16) 내 손 3초 맞춤: 편 손 → 주먹 → 엄지·검지를 재는 동안에는 클릭·제스처를 잠깐 멈춰요
        if (calibrating) {
            calibrateFrame(sm63, di, now);
            cb.onHand(handPoints(p, false));
            cb.onCursor(cx, cy, 1, false);
            frameGap = GAP_ACTIVE;
            return;
        }
        boolean iExt = extOn[0], mExt = extOn[1], rExt = extOn[2], pExt = extOn[3];
        int open = (iExt ? 1 : 0) + (mExt ? 1 : 0) + (rExt ? 1 : 0) + (pExt ? 1 : 0);
        // ✊ (v1.0.14) 손끝이 손바닥 안으로 단단히 말린 손가락 — 이걸로 주먹을 잡고,
        //   브이·🖕·🤟·그랩이 주먹을 가로채지 못하게 막아요 (카메라 쪽으로 뻗은 손가락을 '편 것'으로 잘못 보던 문제)
        boolean iFold = fistGate.folded(0), mFold = fistGate.folded(1), pFold = fistGate.folded(3);
        boolean fistCore = fistGate.fistCore();
        // 🤟 끄기 후보: 엄지·검지·새끼를 펴고 중지·약지를 접음 (✌️·☝·🖐·✊은 중지나 새끼가 달라서 겹치지 않아요)
        boolean ilyNow = iExt && pExt && !mExt && !rExt && !iFold && !pFold;
        boolean thumbOut = FistGate.thumbOut(sm63);
        // 👎 엄지 아래로 · 👍 엄지 위로: 엄지는 손가락에서 **확실히 떨어져 곧게** 서 있고, 네 손가락은 접힌 모양이에요.
        //    (v1.0.14) 주먹 위에 엄지가 감기거나 살짝 얹힌 모양은 엄지 제스처가 아니에요 → 주먹 클릭이 막히지 않아요.
        //    👍/👎 모두 '최근 앱' 또는 '손 조작 끄기' — 실수로 나가면 아프니 확실할 때만 인정해요.
        boolean thumbFree = FistGate.thumbGesture(sm63);
        boolean thumbFist = thumbFree && fistCore && !idxDown;
        boolean thumbDownNow = thumbFist && (p.get(4).y() - p.get(5).y() > 0.05f);
        boolean thumbUpNow = thumbFist && (p.get(5).y() - p.get(4).y() > 0.045f);
        // 브이도 관대하게: 검지·중지가 펴지고 약지가 접히면 소지가 조금 펴져도 브이 (단, 둘이 말려 있으면 주먹이에요)
        boolean vNow = iExt && mExt && !rExt && !iFold && !mFold;
        // 🖕(중지만 펴고 나머지 접기)도 예전 손버릇을 위해 계속 받아요 · 안내는 🤟로만 해요
        boolean midNow = !iExt && !rExt && !pExt && !mFold && extBy(p.get(12), p.get(10), p.get(0), 1.10f);
        // 🤏🤚 다섯 손가락 그랩: 엄지 끝에 손가락 끝 3개 이상이 모여 있으면 그랩이에요.
        // 주먹은 손끝이 손바닥 안으로 말려 소지 끝이 엄지에서 멀어서 이 조건에 안 걸려요(보내기와 안 섞임).
        // 손바닥 안으로 말린 손끝(주먹·집을 때 접힌 손가락)은 세지 않아요: 주먹·클릭을 그랩으로 오인해 막던 문제
        // 한 번 잡은 그랩은 더 넓은 범위(GRAB_KEEP)·손끝 2개만 모여도 유지해요: 모은 손끝이 서로 가려 흔들려도 안 풀리게
        boolean grabHeld = grabOn || grabFrames > 0;
        float gTip = grabHeld ? GRAB_KEEP : GRAB_TIP;
        int gathered = 0;
        for (int ti = 0; ti < TIPS.length; ti++) {
            NormalizedLandmark tip = p.get(TIPS[ti]), pip = p.get(TIPS[ti] - 2);
            boolean curled = dist(tip, p.get(0)) < dist(pip, p.get(0)) * 0.92f;
            if (!curled && dist(p.get(4), tip) / size < gTip) gathered++;
        }
        if (gathered >= (grabHeld ? 2 : 3) && (grabHeld || open >= 2) && !fistCore && ready) grabFrames = Math.min(6, grabFrames + 1);
        else grabFrames = Math.max(0, grabFrames - (gathered == 0 ? 3 : 1));
        boolean maybeGrab = grabFrames > 0, grabbing = grabFrames >= 2;
        // 대강 쥔 주먹도 주먹: 검지·중지가 말려 있으면 약지·소지 중 하나가 살짝 펴져도 돼요
        // (🤟·✌️·✋는 검지나 새끼가 펴져 있어서 주먹이 아니에요)
        // v1.0.12: 검지·중지·약지가 모두 접혀 있으면 주먹이에요 — 소지(새끼)는 짧아서 살짝 펴져도 봐줘요.
        //   (예전엔 '편 손가락 1개까지'라 소지가 펴지면 주먹이 아니게 됐고, 그랩이 주먹을 가로채 주먹 클릭이 안 들었어요)
        boolean fourFolded = !iExt && !mExt && !rExt;
        // ✊ (v1.0.14) 주먹: 검지·중지·약지 끝이 손바닥(MCP) 쪽으로 단단히 말렸으면 **엄지가 어디 있든** 주먹이에요.
        //   예전 규칙(fourFolded && open <= 1)도 그대로 인정해요 — 둘 중 하나면 주먹. 소지는 짧아 살짝 펴져도 봐줘요.
        boolean fistShape = fistCore || (fourFolded && open <= 1);
        boolean fistNow = fistShape && !idxDown && !vNow && !ilyNow && !midNow && !thumbDownNow && !thumbUpNow;
        // 그랩(다섯 손가락을 엄지 끝에 모음)을 주먹으로 오인하지 않아요.
        //   단 **네 손가락이 다 접힌 진짜 주먹**은 그랩보다 주먹이 우선이에요 (v1.0.12 결정 그대로).
        boolean deepFist = fistCore && fistGate.folded(2) && fistGate.folded(3);
        if (maybeGrab && !deepFist) fistNow = false;
        // 🔁 재장전: 한 번 발동한 동작(주먹·브이·🤟·👍/👎)은 **그 자세를 풀어야** 다음 번에 다시 나가요.
        //    손이 떨려 주먹·브이가 한두 프레임 깜빡여도 클릭·받아쓰기·최근앱이 2~3번 연속 실행되지 않아요.
        //    (손을 펴든 내리든 '주먹이 아닌' 자세가 3프레임(약 0.09초) 이어지면 다시 장전돼요)
        boolean thumbAny = thumbUpNow || thumbDownNow;
        if (!fistNow) {
            if (fistOpenFrames < 9) fistOpenFrames++;
            if (!fistArmed && fistOpenFrames >= REARM_FRAMES) fistArmed = true;
        } else fistOpenFrames = 0;
        if (!vNow) {
            if (voiceOpenFrames < 9) voiceOpenFrames++;
            if (!voiceArmed && voiceOpenFrames >= REARM_FRAMES) voiceArmed = true;
        } else voiceOpenFrames = 0;
        if (!(ilyNow || midNow)) {
            if (offOpenFrames < 9) offOpenFrames++;
            if (!offArmed && offOpenFrames >= REARM_FRAMES) offArmed = true;
        } else offOpenFrames = 0;
        if (!thumbAny) {
            if (thumbDownAt < 9) thumbDownAt++;
            if (!thumbArmed && thumbDownAt >= REARM_FRAMES) thumbArmed = true;   // thumbDownAt 은 재장전 카운터로만 써요
        } else thumbDownAt = 0;

        // 🖱 오른쪽 클릭(엄지+중지) 재장전: 손을 떼었다가 다시 붙여야 다음 번에 또 나가요.
        //    (v1.0.6 의 '엄지+중지 클러치 = 멈춤'은 v1.0.12 에서 이 오른쪽 클릭이 대신해요)
        if (!midTouch) { if (rcOpen < 9) rcOpen++; if (!rcArmed && rcOpen >= REARM_FRAMES) rcArmed = true; } else rcOpen = 0;
        // ✊ 주먹은 쥐는 순간에 입력창 상태를 새로 확인해요(0.5초 폴링이 낡아 받아쓴 글을 클릭으로 오인하지 않게)

        // ⌨️ 타자 치는 자세(손목이 카메라 맨 아래에 걸치고 손끝이 위로 들리지 않음)에서만 아주 좁게 막아요
        float palmY = (p.get(0).y() + p.get(9).y()) * 0.5f;
        float tipY = (p.get(8).y() + p.get(12).y() + p.get(16).y() + p.get(20).y()) * 0.25f;
        boolean lifted = tipY < palmY - 0.05f;                    // 손끝이 너클보다 위로 들린 '가리키는' 자세
        boolean typing = !lifted && !fistCore && (p.get(0).y() > 0.955f || tipY > 0.94f);   // 0.86/0.82 → 0.955/0.94: 일반 손 위치는 막지 않아요
        // (v1.0.14) 화면 아래를 겨냥하면 손이 카메라 아래쪽에 걸쳐 '타자 치는 자세'로 보이기 쉬워요.
        //   그때 주먹을 쥐면 클릭이 막혔어요 → 손가락이 단단히 말린 주먹은 타자 치는 자세가 아니에요.

        // 🖐️ (v1.0.13) 커서의 **체크포인트 = 엄지**예요. 검지 끝은 엄지에 대려고 굽히거나 주먹을 쥐면
        //   안쪽·아래로 말려 커서가 그쪽으로 쏠렸는데, 엄지는 그때도 거의 제자리예요.
        //   → 겨냥한 자리에서 검지를 붙여도 커서가 밀리지 않고 그 자리에서 클릭돼요.
        //   엄지는 검지보다 아래·안쪽이라, '가리키는 자세'에서 잰 보정(aimFix)을 더해 화면 자리를 맞춰요.
        //   보정은 검지가 펴져 있을 때만 재고, 굽히거나 붙이는 동안은 얼어 있어요(커서 이탈 0).
        boolean nearPinch = pinch.isNear();   // 엄지·검지가 가까워지면 커서를 잠가 두기도 해요 (중지 접근은 오른쪽 클릭 몫)
        // 🖐️ (v1.0.18) 커서 기준점 = **손바닥 중심** (손목 #0 + 네 MCP #5·#9·#13·#17 평균).
        //   엄지·검지 기준은 손가락을 오므릴 때마다 커서가 밀렸어요(실기기 제보). 손바닥은 주먹·핀치에서도
        //   거의 제자리이고, 다섯 점 평균이라 한 점의 떨림이 1/√5 로 줄어요.
        float pX = HandMap.palmX(pts63), pY = HandMap.palmY(pts63);
        float pRoll = HandMap.roll(pts63);
        float pSize = Math.max(1e-4f, dist(p.get(0), p.get(9)));
        // ✋ 첫 1초 자동 맞춤: 손바닥 크기·기준 각도·편한 중앙을 조용히 배워요 (커서는 그동안에도 그대로 움직여요)
        boolean calDone = palmAim.feed(pX, pY, pSize, pRoll, now);
        if (calDone) { try { cb.onState(palmAim.describe()); } catch (Throwable ignored) { } }
        float offX = palmAim.offsetX(now), offY = palmAim.offsetY(now);
        float pGain = palmAim.sizeGain(pSize);                      // 손이 멀어 보이면 조금 키워요
        float qvx = (pX - 0.5f + offX) * pGain, qvy = (pY - 0.5f + offY) * pGain;
        float rot = palmAim.rotFix(pRoll);                          // 손이 틀어진 만큼 오프셋을 돌려요
        if (rot != 0f) {
            float rc = (float) Math.cos(rot), rs = (float) Math.sin(rot);
            float rx = qvx * rc - qvy * rs, ry = qvx * rs + qvy * rc;
            qvx = rx; qvy = ry;
        }
        // 🪜 화면 하단(독 근처)일수록 커서를 더 묵직하게 담아요 (지난 프레임 커서 위치로 깊이를 재요)
        float deepK = HandMap.deepK(cy);
        fx.setDeep(deepK); fy.setDeep(deepK);
        // 🔄 손 편 자세 자동 영점: 1초 이상 가만히 있으면 미세한 드리프트를 천천히 흡수해요
        //   (하단·클릭 중에는 멈춰요 — 독을 겨냥해 오래 대고 있어도 자리가 밀리지 않게)
        zero.update(0.5f + qvx, 0.5f + qvy, deepK, idxDown || fistNow || nearPinch || still.locked(), now);
        float qx = 0.5f + qvx + (zero.offsetX());
        float qy = 0.5f + qvy + (zero.offsetY());
        // 🖐️ 손바닥은 손끝보다 덜 움직여요(회전 중심) → 화면 끝까지 닿도록 조금 펴서 매핑해요
        float aimCamX = HandMap.palmInputX(qx), aimCamY = HandMap.palmInputY(qy);
        // ⚡ (v1.0.16) 속도 비례 가속: 천천히는 0.75배 정밀, 빠르게는 1.45배로 크게 옮기기
        long dtAcc = Math.max(8, now - lastAccAt); lastAccAt = now;
        // 🪜 (v1.0.20) 화면 아래로 갈수록 가속 기어를 낮춰요 (독 근처에서 커서가 지나쳐 가지 않게)
        accel.setDeep(deepK);
        // 🧊 (v1.0.19) 정지 잠금: 손을 가만히 들고 있으면 **손 좌표 자체를 고정**해요.
        //   가속기는 프레임마다 움직인 만큼을 더해 가므로, 고정하지 않으면 작은 떨림이 몇 초 만에
        //   몇 %의 흘러감으로 쌓여요(실기기 '제자리에서 떨리거나 움직여' 제보의 원인).
        //   누르는 중(핀치·끌기·주먹)에는 잠그지 않고 1:1로 따라가요.
        float[] steady = still.step(aimCamX, aimCamY, now, deepK, idxDown || pinchNow || nearPinch || midTouch || fistNow);
        if (still.justLocked(now)) {
            // 🧊 (v1.0.20) 방금 멈췄어요: 가속기의 누적·속도와 커서 필터를 **이 자리에 딱 붙여요**.
            //   (가속기는 위치를 손 좌표로 맞추면 툭 튀므로 '지금 커서 자리'에 붙잡고 기준점만 옮겨요)
            accel.hold(steady[0], steady[1]);
            fx.hold(steady[0], now); fy.hold(steady[1], now);
        }
        if (still.releasedRecently(now)) { fx.wake(now); fy.wake(now); }   // 잠금이 풀리면 묵직함도 함께 풀어요
        float[] ac = accel.step(steady[0], steady[1], dtAcc / 1000f);
        // 🖐️ v1.0.11: 거르기는 화면 좌표가 아니라 **손 좌표**에서 (매핑이 아래쪽에서 2~4배 늘어나 손떨림도 같이 커지는 걸 막아요)
        float sx = fx.f(ac[0], now) + fx.lead(), sy = fy.f(ac[1], now) + fy.lead();
        // 붙잡은 자리와 지금 자리의 차(pinDel)를 더해, 끌 때 커서가 튀지 않고 그 자리에서 이어져요
        float nx = clamp01(tune(sx, true) + (idxDown ? pinDelX : 0f));
        // 🪜 (v1.0.20) 하단 정밀 감속: 화면 0.65 아래에서는 손이 움직인 만큼의 절반쯤만 움직여요
        //   (끌기 중에는 1:1 — 손가락에 붙어야 해요). 계속 밀면 감속이 풀려 화면 맨 아래까지 닿아요.
        float ny = clamp01(zone.step(tune(sy, false), idxDown) + (idxDown ? pinDelY : 0f));
        boolean moving = Math.hypot(ac[0] - lastRx, ac[1] - lastRy) > 0.0025f;
        lastRx = ac[0]; lastRy = ac[1];
        if (moving) lastMoveAt = now;

        // 손 속도 (자석 예측과 떼는 순간 관성에 써요)
        if (!Float.isNaN(prevNx)) {
            long dt = Math.max(8, now - prevNt);
            curVX = curVX * 0.4f + (nx - prevNx) * 1000f / dt * 0.6f;
            curVY = curVY * 0.4f + (ny - prevNy) * 1000f / dt * 0.6f;
        }
        prevNx = nx; prevNy = ny; prevNt = now;
        float cspeed = (float) Math.hypot(curVX, curVY);

        // 🧲 자석: 버튼·앱 아이콘 근처면 중심으로 빠르게 끌어다 '딱' 붙어요 (지나칠 때만 방해하지 않아요)
        float magX = Float.NaN, magY = 0, magStr = 0;
        if (!idxDown && cspeed < 2.6f) {
            float[] sn = GrumAgentService.handSnap(nx, ny, curVX * 0.10f, curVY * 0.10f);
            if (sn != null) { magX = sn[0]; magY = sn[1]; magStr = sn[2]; }
        }
        if (!Float.isNaN(magX)) { magOn = true; magHas = true; lastMagX = magX; lastMagY = magY; }
        else magOn = false;
        float targetMag = Float.isNaN(magX) ? 0f : magStr;
        magK += (targetMag - magK) * (targetMag > magK ? 0.75f : 0.09f);   // 붙을 땐 두 프레임 만에 딱, 뗄 땐 끈질기게
        if (magK < 0.03f) magK = 0f;
        boolean magnet = magK > 0.25f;
        // 🧲 자석에 새로 붙는 순간 아주 가벼운 틱(EFFECT_TICK) — 실제 손가락이 아이콘에 닿는 느낌.
        //    같은 아이콘에 머무는 동안은 울리지 않고, 다른 아이콘으로 옮겨 갈 때만 0.25초에 한 번 울려요.
        if (magnet && !Float.isNaN(magX)) {
            boolean other = !lastMagnet || Math.hypot(magX - magTickX, magY - magTickY) > 0.06f;
            if (other && now - magTickAt > 250) {
                magTickAt = now; magTickX = magX; magTickY = magY;
                cb.onBuzz(4);
            }
        }
        lastMagnet = magnet;
        float ax = nx, ay = ny;
        if (magK > 0f && magHas) { ax = nx + (lastMagX - nx) * magK; ay = ny + (lastMagY - ny) * magK; }
        // 누르는 중(끌기)에는 계속 따라가고, 손가락이 아직 가까워지는 중일 때만 잠가요
        if (idxDown || !nearPinch) { cx = ax; cy = ay; }
        clickMed.push(cx, cy);   // 📊 클릭 순간의 중앙값을 만들기 위해 최근 커서 자리를 쌓아요
        // 최근 커서 자리(0.4초): 주먹·핀치가 시작되기 '직전'에 가리키던 자리를 찾을 때 써요
        curHist.addLast(new float[]{now, cx, cy});
        while (!curHist.isEmpty() && now - curHist.peekFirst()[0] > 400) curHist.pollFirst();

        // 배터리: 손이 움직이거나 누르는 중일 때만 촘촘히 보고, 멈춰 있으면 절반으로 줄여요
        frameGap = (moving || idxDown || fistNow || vNow || grabbing) ? GAP_ACTIVE : GAP_STILL;

        // 🎙 (v1.0.19) ✌️·🤙 = 받아쓰기 — **입력칸이 없으면 아예 받지 않고, 클릭이 먼저예요**.
        //   실기기 제보: 독을 겨냥해 엄지·검지를 붙이면 검지가 살짝 굽은 채 '편 것'으로 세어져 ✌️로 읽혔고,
        //   그 프레임을 받아쓰기가 통째로 가져가 "입력칸이 없어요" 알림만 뜨고 클릭이 안 됐어요.
        //   → ① 입력칸 포커스가 없으면 후보에서 빼고 ② 핀치·주먹·끌기 의도가 있으면 빼고
        //     ③ 화면 맨 아래(독 띠)에서는 빼고 ④ 손 모양을 말림 비율로 '확실히' 요구해요(VoiceGate).
        boolean vPoseNow = VoiceGate.vPose(sm63), shakaPoseNow = VoiceGate.shakaPose(sm63);
        boolean clickIntent = idxDown || pinchNow || pinch.isNear() || midTouch || fistNow || maybeGrab;
        if ((vPoseNow || shakaPoseNow) && now - voiceFocusAt > 450) {
            voiceFocusAt = now;
            voiceFocus = GrumAgentService.handFocusedInput();   // 자세가 처음 보일 때 한 번만 새로 확인
        }
        boolean voiceOk = ready && voiceFocus && !clickIntent && cy < VoiceGate.DOCK_BAND_Y;
        int vFire = vgate.tick(sm63, voiceOk, now);
        if (vFire != VoiceGate.NONE) {
            lastAct = now;
            glock.acquire(GestureLock.VOICE, now);
            cb.onBuzz(2); cb.onVoice();
            flashBadge(vFire == VoiceGate.V ? "✌️ 받아쓰기" : "🤙 음성 입력", now, 900);
        } else if (voiceOk && (vPoseNow || shakaPoseNow)) {
            // 받아도 되는 상황에서만 '곧 발동' 힌트를 보여 줘요 (클릭 중엔 조용히)
            setBadge(vPoseNow ? "✌️ 받아쓰기…" : "🤙 음성 입력…", now);
        }
        if (vgate.mode(now)) {                 // 발동한 뒤 자세를 들고 있는 동안: 커서·클릭 쉼
            glock.acquire(GestureLock.VOICE, now);
            if (fistProg > 0) { fistProg = 0; cb.onFistProgress(0); }
            fistStart = 0; fistFired = false;
            hist.clear();
            cb.onHand(handPoints(p, false));
            cb.onCursor(cx, cy, 1, magnet);
            frameGap = GAP_ACTIVE;
            return;
        }
        if (glock.owner() == GestureLock.VOICE) glock.release(GestureLock.VOICE, now);

        // ⌨️ 타이핑 보호: **입력창에 커서가 있을 때만** 자판 위를 막아요.
        //   (v1.0.18) 예전에는 손이 카메라 아래쪽에 걸치면 '타자 치는 자세'로 보고 클릭을 통째로 막았어요.
        //   → 독·화면 아래를 겨냥할 때 손이 낮게 잡히면 클릭이 전혀 안 먹었어요(실기기 제보).
        if (typing && inputFocus && !grabbing) {
            if (idxDown) endDrag(now, true);
            pinchConsumed = false; volMode = false; volEligible = false; grabOn = false;
            hist.clear(); resetHold();
            cb.onHand(handPoints(p, false));
            cb.onCursor(cx, cy, 1, false);
            setBadge("⌨️ 타이핑 중", now);
            return;
        }

        // 🤏🤚 다섯 손가락 그랩 = 클릭·끌기·넘기기를 잠깐 쉬는 자세예요.
        //   (v1.0.18) 예전에는 조금만 옆으로 돌려도 페이지가 넘어갔어요 — 손을 흘리면 화면이 휙 넘어가는
        //   '너무 민감함'의 원인이라 그 동작은 없앴어요. 페이지는 ① 엄지+검지 잡아끌기 ② 🖕 새끼 들기로만.
        if (grabbing && ready) {
            if (idxDown) { idxDown = false; dragAxis = 0; liveDrag = false; filterFor(false); }   // 그랩 중엔 클릭·끌기가 없어요
            pinchConsumed = false;
            setBadge("🖐️ 다섯 손가락 · 잠깐 쉼", now);
            hist.clear(); resetHold();
            cb.onHand(handPoints(p, true));
            cb.onCursor(cx, cy, 1, magnet);
            frameGap = GAP_ACTIVE;
            return;
        }
        grabOn = false;

        // 입력창에 커서가 들어가 있으면(타자 치는 중) 화면 위쪽이나 분명히 멈춰서 가리킬 때만 누를 수 있어요
        if (Math.hypot(cx - stillX, cy - stillY) > 0.02f) { stillX = cx; stillY = cy; stillAt = now; }
        boolean allowTouch = !inputFocus || cy < 0.86f || now - stillAt > 650;

        // 🤏 잡기: 엄지·검지가 '확실히' 붙으면 왼쪽 클릭·끌기, 엄지·중지가 붙으면 오른쪽 클릭이에요.
        //    ⌨️ 키보드 위에서는 잡아끌기·클릭을 시작하지 않아요: 자판을 밀거나 누르지 않게
        boolean keyZone = onKeyboard(cy);
        // 붙음/풀림은 PinchGate 가 손바닥 크기로 나눈 3D 거리와 이중 문턱으로 판단해요 (여기서는 결과만 써요).
        //   중지가 엄지 쪽으로 다가오는 순간에는 엄지-검지 거리가 벌어져 보여도 놓지 않아요 (끌기 도중 끊김 방지)
        // (v1.0.24) 엄지·검지를 떼면 바로 놓아요: 중지가 엄지에 거의 닿은 경우만 잠깐 이어 줘요
        boolean pIdx = pinchNow || (idxDown && dm < 0.22f);
        if (fistNow) pIdx = false;
        if (maybeGrab) pIdx = false;   // 그랩은 엄지·검지가 붙어도 클릭이 아니에요
        if (midTouch) pIdx = false;    // 🖱 엄지·중지가 붙은 순간은 오른쪽 클릭이에요 (끌기로 새지 않게)

        cb.onHand(handPoints(p, idxDown || pIdx));

        // 🔍 (v1.0.16) 공중 조그 스크롤: **검지만 펴고** 작은 원을 그리면 한 걸음씩 스크롤해요.
        //   시계 방향 = 아래로, 반시계 = 위로. 핀치 끌기·오른쪽 클릭·주먹과는 모양이 달라 섞이지 않아요.
        //   (홈 화면 블랙홀 원은 핀치로 '끌어서' 그리는 원이라 이 동작과 겹치지 않아요)
        boolean jogPose = iExt && !mExt && !rExt && !pExt && !pIdx && !midTouch && !fistNow && !maybeGrab && !idxDown && ready;
        if (jogPose) {
            int js = jog.feed(cx, cy, now);
            if (js != 0 && glock.acquire(GestureLock.JOG, now)) {
                lastJogAt = now; lastAct = now;
                cb.onBuzz(1); cb.onScroll(js);
                flashBadge(js > 0 ? "🔍 조그 ↓" : "🔍 조그 ↑", now, 500);
                return;
            }
        } else jog.reset();
        if (glock.owner() == GestureLock.JOG && now - lastJogAt > 400) glock.release(GestureLock.JOG, now);

        if (!pIdx) pinchConsumed = false;
        // 🖱 오른쪽 클릭 (v1.0.12): 엄지·중지가 붙은 순간, 그 자리에서 길게 누르기 메뉴를 열어요.
        //    · 검지가 엄지에서 떨어져 있을 때만(0.42 넘게) — 검지까지 붙였으면 왼쪽 클릭이에요.
        //    · 한 번 눌렀으면 손을 떼었다가 다시 붙여야 다음 오른쪽 클릭이 나가요(연속 오작동 방지).
        if (!idxDown && midTouch && rcArmed && di > RIGHT_INDEX_SEP && allowTouch && ready && !keyZone && !fistNow && !maybeGrab && now >= rightClickAt) {
            rcArmed = false; rightClickAt = now + RIGHT_CLICK_COOLDOWN_MS; lastAct = now;
            cx = clamp01(cx); cy = clamp01(cy);
            float[] rmed = clickMed.blend(cx, cy);   // 📊 3프레임 중앙값으로 튐 제거
            cx = rmed[0]; cy = rmed[1];
            cb.onBuzz(2);
            cb.onRightClick(cx, cy);
            flashBadge("🖱 오른쪽 클릭", now, 700);
            cb.onCursor(cx, cy, 3, magnet);
            hist.clear();
            frameGap = GAP_ACTIVE;
            return;
        }
        if (midTouch && !idxDown) setBadge(di > RIGHT_INDEX_SEP ? "🖱 오른쪽 클릭" : "🤏 클릭", now);
        // 엄지·검지 붙임 = 잡기 (화면을 꾹 누른 느낌: 진동 + 미니맵 표시 + 커서 눌림 링)
        if (!idxDown && pIdx && !pinchConsumed && allowTouch && ready && !keyZone && glock.acquire(GestureLock.DRAG, now)) {
            // 👆 접촉이 확인된 순간, 커서를 '손끝을 오므리기 직전(0.17초 전)' 자리에 잠가요.
            //    엄지·검지가 서로 닿으며 검지가 안쪽·아래로 말려 클릭이 빗나가던 문제를 원천 차단해요.
            //    (0.17초 전 자리가 너무 멀면 지금 자리를 그대로 써요: 손을 크게 휘저은 직후의 튐 방지)
            float[] anchor = pointAgo(now, PINCH_LOCK_AGO_MS);
            if (anchor != null && Math.hypot(anchor[0] - cx, anchor[1] - cy) < 0.10f) { cx = anchor[0]; cy = anchor[1]; }
            // 📊 (v1.0.16) 클릭 직전 3프레임 중앙값: 손가락이 붙는 순간의 1프레임 튐을 지워요
            float[] med = clickMed.blend(cx, cy);
            cx = med[0]; cy = med[1];
            // 🧲 (v1.0.19) 자석에 붙어 있으면 아이콘 정중앙을 눌러요
            if (magOn && magK > 0.5f) { cx = lastMagX; cy = lastMagY; }
            idxDown = true; dragAxis = 0; dragAng = Float.NaN; dragTurn = 0; dragT0 = now; dragX0 = cx; dragY0 = cy; dragMoved = 0; liveDrag = false;
            // (v1.0.13) 커서가 엄지 위에 있어서, 검지를 붙여도 따라갈 자리가 달라지지 않아요(예전 pinOff 불필요).
            pinDelX = cx - ax; pinDelY = cy - ay;   // 잠근 자리에서 이어져요 (끌기 시작이 튀지 않게)
            volMode = false; volEligible = cx >= EDGE_X;   // 오른쪽 끝에서 시작하면 볼륨 존
            filterFor(true);                                // 끄는 동안은 1:1로 즉시 따라와요
            hist.clear(); hist.addLast(new float[]{now, cx, cy});
            cb.onBuzz(1);
            if (volEligible) flashBadge("🔊 볼륨 존", now, 700);
        }
        if (idxDown) {
            dragMoved = Math.max(dragMoved, (float) Math.hypot(cx - dragX0, cy - dragY0));
            hist.addLast(new float[]{now, cx, cy});
            while (!hist.isEmpty() && now - hist.peekFirst()[0] > 220) hist.pollFirst();
            cb.onCursor(cx, cy, 2, magnet);
            if (!pIdx) { endDrag(now, false); return; }   // 떼는 프레임에 바로 끝내요
            // 🔊 오른쪽 끝에서 위아래로 끌면 일반 스크롤 대신 볼륨 조절
            if (volEligible && !volMode && !liveDrag) {
                float ddx = cx - dragX0, ddy = cy - dragY0;
                if (Math.abs(ddy) > 0.025f && Math.abs(ddy) > Math.abs(ddx) * 1.2f) {
                    volMode = true; volBaseY = dragY0; volSteps = 0; cb.onBuzz(2);
                }
            }
            if (volMode) {
                int want = Math.round((volBaseY - cy) / VOL_STEP);   // 위로 끌면 커져요
                if (want != volSteps) { int delta = want - volSteps; volSteps = want; lastAct = now; cb.onVolume(delta); }
                setBadge("🔊 볼륨", now);
                return;
            }
            // 🌀 손이 '원을 그리듯' 돌아가면 축 잠금을 풀고 1:1로 붙여요 (블랙홀 원 그리기)
            float ddx0 = cx - dragX0, ddy0 = cy - dragY0;
            float ang = (float) Math.atan2(ddy0, ddx0);
            if (Float.isNaN(dragAng)) dragAng = ang;
            else {
                float turn = ang - dragAng;
                while (turn > Math.PI) turn -= 6.2832f;
                while (turn < -Math.PI) turn += 6.2832f;
                dragTurn += Math.abs(turn); dragAng = ang;
                if (dragTurn > 0.35f) dragAxis = 3;      // 약 20도만 휘어도 '그리기'로 봐요 (블랙홀 원이 더 잘 그려지게)
            }
            boolean drawing = dragAxis == 3;
            // 붙인 채 '짧고 빠르게' 튕기면 끌지 말고, 놓는 순간 그 방향으로 한 장 넘겨요 (그리기는 예외)
            float sp = speedOf(hist);
            boolean flicking = sp > 0.75f || (dragMoved > 0.05f && now - dragT0 < 280);
            // ✋ 잡고 끌기(v11): 조금만 움직여도 **바로** 손가락에 붙여 끌어요.
            //   예전엔 빠르게 끌면(flicking) 끝까지 화면이 안 따라와 '끄는 맛'이 없었어요 → 이제 항상 살아 있는 끌기로 보내요.
            if (!liveDrag && dragMoved > DRAG_LIVE_MOVE && now - dragT0 > (drawing ? 40 : DRAG_LIVE_MS)) {
                liveDrag = true; lastAct = now; cb.onBuzz(1); cb.onDragLive(0, dragX0, dragY0, curVX, curVY);
            }
            if (liveDrag) {
                // 끌기 방향을 한 번 정하면, 그 축과 직각인 흔들림만 줄여요 (세로 스크롤이 가로로 튀지 않게)
                // 단 원을 그리는 중(dragAxis == 3)에는 가로·세로 모두 손끝 그대로 따라가요
                if (dragAxis == 0) {
                    if (Math.abs(ddy0) > Math.abs(ddx0) * 1.35f && Math.abs(ddy0) > 0.02f) dragAxis = 1;
                    else if (Math.abs(ddx0) > Math.abs(ddy0) * 1.35f && Math.abs(ddx0) > 0.02f) dragAxis = 2;
                }
                // 잠근 축과 직각으로 분명히(화면의 6%) 벗어나면 잠금을 풀어요: 대각선·곡선으로 끌어도 손끝을 그대로 따라가요
                if ((dragAxis == 1 && Math.abs(ddx0) > 0.06f) || (dragAxis == 2 && Math.abs(ddy0) > 0.06f)) dragAxis = 3;
                float dxp = cx, dyp = cy;
                // (v1.0.24) 세로 스크롤은 손이 움직인 만큼보다 1.5배 크게 (스크롤 힘 강화)
                if (dragAxis == 1) { dxp = dragX0 + ddx0 * 0.85f; dyp = dragY0 + ddy0 * SCROLL_GAIN; }
                else if (dragAxis == 2) dyp = dragY0 + ddy0 * 0.85f;
                // 📏 (v1.0.16) 한 번의 끌기에서 스크롤은 **화면 높이의 2/3**까지만 (끝에서 부드럽게 잦아들어요)
                float ddxc = ScrollCap.soften(dxp - dragX0), ddyc = ScrollCap.soften(dyp - dragY0);
                dxp = clamp01(dragX0 + ddxc); dyp = clamp01(dragY0 + ddyc);
                // 상한에 닿으면 떼는 순간의 관성도 줄여요 (2/3를 넘지 않게)
                float vk = (Math.abs(ddyc) > ScrollCap.CAP * 0.985f || Math.abs(ddxc) > ScrollCap.CAP * 0.985f) ? 0.15f : 1f;
                cb.onDragLive(1, dxp, dyp, curVX * vk, curVY * vk);
            }
            setBadge(drawing ? "🌀 원 그리기" : "🤏 잡아끌기", now);
            return;
        }
        cb.onCursor(cx, cy, 1, magnet);

        // 🖐️↩️ 손바닥 → 손등으로 확실히 뒤집으면 뒤로 가기
        //    전환 구간(손이 옆으로 서서 손바닥 폭·법선이 좁아질 때)에서는 '모름'으로 두고 직전 상태를 그대로 유지해요.
        //    새 방향은 옆선 구간을 벗어난 뒤 3프레임(약 0.09초) · 최소 0.11초 이상 유지됐을 때만 인정해요.
        //    한 번 뒤로 가면 손바닥을 다시(0.25초) 보여야 다음 뒤로가기가 장전돼요(중복 방지).
        if (open >= 3 && ready) {
            boolean right = stableRight(r, hi);
            float conf = palmConf(sm63, size);  // +손바닥 / -손등 (크기 = 확신 · 마디 평활한 값)
            palmMix = Float.isNaN(palmMix) ? conf : palmMix + (conf - palmMix) * PALM_SMOOTH;
            float mag = Math.abs(palmMix);
            boolean known = palmState == 1 || palmState == 2;
            int want = 0;
            if (mag >= (known ? PALM_HOLD : PALM_SOLID)) {
                boolean palm = (palmMix > 0) == right;
                want = palm ? 1 : 2;
            }
            if (want == 0 || turning) {          // 손이 옆으로 섰어요(전환 구간): 직전 안정 상태 유지 + 새 방향은 아직 안 믿어요
                palmPending = 0; palmWantFrames = 0; palmWant = 0; palmTransitAt = now;
            } else if (want == palmState) {
                palmPending = 0; palmWantFrames = 0;
            } else {
                if (want == palmWant) palmWantFrames++;
                else { palmWant = want; palmWantFrames = 1; }
                boolean settled = palmWantFrames >= PALM_SOLID_FRAMES && now - palmTransitAt >= PALM_SETTLE_MS
                        && now - palmStateAt >= PALM_MIN_HOLD_MS;
                if (settled) {
                    int prev = palmState;
                    palmState = want; palmStateAt = now; palmPending = 0; palmWantFrames = 0;
                    if (prev == 1 && want == 2 && flipArmed && now >= backCooldown && now - startedAt > 600) {
                        flipArmed = false; backCooldown = now + BACK_COOLDOWN_MS; lastAct = now;
                        cb.onBuzz(2); cb.onBack();
                        flashBadge("🤚↩️ 뒤로", now, 700);
                        hist.clear(); return;
                    }
                }
            }
            // 손바닥을 0.25초 넘게 보여 주면 다음 '손등 뒤집기 = 뒤로'가 장전돼요
            if (palmState == 1 && now - palmStateAt > 250) flipArmed = true;
        } else { palmState = 0; palmPending = 0; palmWant = 0; palmWantFrames = 0; palmMix = Float.NaN; palmStateAt = now; palmTransitAt = now; }

        // 👍 엄지 위로 = 최근 앱 · 👎 엄지 아래로 = **손으로 조작 끄기** (v1.0.12 · 0.18초 유지).
        //    주먹(클릭)보다 먼저 봐서 클릭이 새지 않게 해요. 👎 로 끌 때는 커서·미니맵·잔상까지 즉시 지워요(onHandOff → onClosed).
        if (thumbAny && ready && !maybeGrab) {
            if (thumbAt == 0) thumbAt = now;
            if (now - thumbAt >= THUMB_DOWN_MS && thumbArmed && now >= thumbLast) {
                thumbLast = now + THUMB_DOWN_COOLDOWN_MS; thumbAt = 0; thumbArmed = false;
                lastAct = now;
                if (thumbDownNow) {
                    idledOut = true;                    // 스스로 꺼진 것과 같게 처리해 10초 감시가 다시 걸리지 않게
                    cb.onBuzz(3);
                    flashBadge("👎 손 조작 끄기", now, 900);
                    cb.onCursor(0, 0, 0, false);        // 커서 잔상 즉시 제거
                    cb.onHand(new float[0]);            // 미니맵 점도 즉시 지우기
                    cb.onHandOff();                     // OverlayService: 오버레이 정리 + 손 인식 끄기
                    return;
                }
                cb.onBuzz(2); cb.onThumbDown();
                flashBadge("👍 최근 앱", now, 900);
            } else setBadge(thumbDownNow ? "👎 손 조작 끄기" : "👍 최근 앱", now);
            if (fistProg > 0) { fistProg = 0; cb.onFistProgress(0); }
            fistStart = 0; fistFired = false;
            hist.clear();
            cb.onHand(handPoints(p, false));
            cb.onCursor(cx, cy, 3, magnet);
            frameGap = GAP_ACTIVE;
            return;
        }
        if (!thumbAny) thumbAt = 0;

        // ✊ 주먹(v8): 쥐는 순간 커서를 그 자리에 잠그고, 0.09초만 확실하면 손을 펴기 전에 '바로 클릭'해요.
        //   입력창에 보낼 글이 있으면 0.4초만 쥐어도 게이지가 차며 바로 전송하고, 받아쓰는 중(아직 글 없음)에는 클릭하지 않아요.
        //   한 번 나간 클릭·전송은 주먹을 펴도 다시 나가지 않아요(fistFired).
        if (fistNow && now - startedAt > 500 && ready) {
            if (fistStart == 0 && !glock.can(GestureLock.FIST, now)) {
                // 🛡️ 방금 끝난 다른 제스처의 쿨다운(0.25초) 중이면 이번 주먹은 쉬어요 (헛클릭 방지)
                cb.onCursor(cx, cy, 1, magnet);
                frameGap = GAP_ACTIVE;
                return;
            }
            if (fistStart == 0) {
                glock.acquire(GestureLock.FIST, now);
                fistStart = now; fistFired = false;
                // 쥐는 순간 입력창 상태를 새로 읽어요: ✌️로 받아쓴 글이 있으면 바로 전송 모드, 아직 받아쓰는 중이면 클릭하지 않아요
                inputFocus = GrumAgentService.handFocusedInput();
                inputHasText = inputFocus && GrumAgentService.handFocusedText();
                focusAt = now;
                fistModeLocked = (inputFocus && inputHasText) ? 1 : OverlayService.handDictating() ? 2 : 0;
                // ✊ 클릭 자리를 '쥐기 전(0.17초 전)'에 가리키던 곳으로 잠가요: 주먹을 쥐며 검지가 말려
                //    아래쪽이 눌리던 문제를 없애요. 그 자리가 없으면 손바닥 중심(9번 관절)을 써요.
                float[] past = pointAgo(now, FIST_LOCK_AGO_MS);
                if (past == null) {
                    past = new float[]{ tune((p.get(9).x() + p.get(0).x()) * 0.5f, true),
                                        tune((p.get(9).y() + p.get(0).y()) * 0.5f, false) };
                }
                fistX = past[0]; fistY = past[1];
                // 📊 (v1.0.16) 클릭은 최근 3프레임 중앙값으로: 쥐는 순간의 1프레임 튐을 지워요
                float[] fmed = clickMed.blend(fistX, fistY);
                fistX = fmed[0]; fistY = fmed[1];
                // 🧲 (v1.0.19) 자석에 붙어 있으면 **아이콘 정중앙**을 눌러요 (독처럼 작은 아이콘도 100%)
                if (magOn && magK > 0.5f) { fistX = lastMagX; fistY = lastMagY; }
                cx = fistX; cy = fistY;
                cb.onBuzz(1);                               // 쥐는 순간 살짝 눌리는 느낌
                cb.onCursor(cx, cy, 2, magnet);             // 눌림 링
            }
            long held = now - fistStart;
            cx = fistX; cy = fistY;                         // 커서 잠금 (바뀌지 않게)
            cb.onCursor(cx, cy, 2, magnet);
            if (fistModeLocked == 1) {
                float pr = Math.min(1f, held / (float) FIST_SEND_MS);
                if (pr < fistProg || pr - fistProg > 0.01f) { fistProg = pr; cb.onFistProgress(pr); }
                if (!fistFired && fistArmed && held >= FIST_SEND_MS && now >= fistReady) {
                    fistFired = true; fistArmed = false; fistReady = now + FIST_COOLDOWN_MS; lastAct = now;
                    cb.onBuzz(3); cb.onSend();
                    flashBadge("✊ 보냈어요", now, 900);
                } else setBadge("✊ 보내기", now);
            } else if (fistModeLocked == 2) {
                setBadge("✌️ 받아쓰기…", now);
            } else {
                boolean keyBlocked = onKeyboard(fistY);   // ⌨️ 자판 위에서는 절대 누르지 않아요(보내기·받아쓰기는 위에서 처리)
                if (!fistFired && fistArmed && held >= FIST_CLICK_CONFIRM_MS && now >= fistReady && allowTouch && !keyBlocked && clickMode != 2) {
                    fistFired = true; fistArmed = false; fistReady = now + FIST_CLICK_COOLDOWN_MS; lastAct = now;
                    cb.onBuzz(2); cb.onTap(fistX, fistY);    // 손을 펴기 전에 그 자리 클릭
                    flashBadge("✊ 클릭", now, 450);
                } else setBadge(keyBlocked ? "⌨️ 자판은 안 눌러요" : "✊ 클릭", now);
            }
            hist.clear(); curHist.clear();
            cb.onHand(handPoints(p, false));
            frameGap = GAP_ACTIVE;
            return;
        }
        // 주먹을 폈어요: 클릭·전송은 이미 쥐는 동안 나갔으니 여기서는 잠금만 풀어요
        if (fistStart != 0) {
            long held = now - fistStart;
            // 프레임이 성겨 쥐는 동안 클릭이 못 나갔으면, 손을 펴는 순간이라도 그 자리를 눌러요 (주먹 클릭이 안 되던 문제)
            if (!fistFired && fistArmed && fistModeLocked == 0 && held >= 40 && allowTouch && now >= fistReady && !onKeyboard(fistY) && clickMode != 2) {
                fistFired = true; fistArmed = false; fistReady = now + FIST_CLICK_COOLDOWN_MS; lastAct = now;
                cb.onBuzz(2); cb.onTap(fistX, fistY); flashBadge("✊ 클릭", now, 450);
            }
            fistStart = 0; fistFired = false;
            glock.release(GestureLock.FIST, now);       // 🛡️ 주먹을 폈어요 → 0.25초 쿨다운
            if (fistProg > 0) { fistProg = 0; cb.onFistProgress(0); }
            cb.onCursor(cx, cy, 1, magnet);
            return;
        }

        // (v1.0.19) 🤙·✌️ 음성 제스처는 위에서 VoiceGate 가 판정해요 — 여기서 다시 보지 않아요.

        // 🤟 엄지·검지·새끼를 펴고 중지·약지를 접은 채 0.45초 유지하면 손으로 조작을 꺼요.
        //    엄지가 안 잡히는 각도(옆에서 비스듬히)면 0.22초 더 기다려요: 손이 스치듯 지나가면 안 꺼지게.
        //    ✌️ 브이(검지·중지)·☝ 가리키기(검지)·🖐 편 손(네 손가락)·✊ 주먹과는 중지·약지가 달라서 겹치지 않아요.
        //    🖕는 예전 손버릇을 위해 계속 받아지만, 안내는 🤟로만 해요.
        // (v1.0.19) 손 끄기는 말림 비율로 '확실한' 🤟·🖕만 받아요 — 편안히 든 손(검지·소지가 살짝 펴짐)이
        //   조작을 꺼 버리던 문제를 막아요.
        boolean ilyStrict = VoiceGate.ilyPose(sm63), midStrict = VoiceGate.midPose(sm63);
        boolean offNow = (ilyStrict || midStrict) && !idxDown && !vNow && ready;
        if (offNow) { if (offStart == 0) { offStart = now; offThumb = thumbOut; } offLast = now; }
        long offHold = offThumb ? OFF_HOLD_MS : OFF_HOLD_MS + OFF_HOLD_EXTRA_MS;
        if (offStart != 0 && now - offLast <= OFF_GRACE_MS && !vNow) {
            if (!offFired && offArmed && now - offStart >= offHold && now >= offReady) {
                offFired = true; offArmed = false; offReady = now + OFF_COOLDOWN_MS;
                cb.onBuzz(3); flashBadge("🤟 손 끄기", now, 900); cb.onHandOff();
            } else setBadge(ilyStrict ? "🤟 손 끄기" : "🖕 손 끄기", now);
            hist.clear();
            cb.onHand(handPoints(p, false));
            cb.onCursor(cx, cy, 1, magnet);
            frameGap = GAP_ACTIVE;
            return;
        }
        if (!offNow) { offStart = 0; offFired = false; }

        // 🖕 (v1.0.18) 새끼손가락만 세우면 = 다음 장.
        //   · 예전의 '편 손을 좌우로 휘젓기 = 페이지 넘김'은 없앴어요. 손이 조금만 옆으로 흔들려도
        //     화면이 휙휙 넘어가 '양옆을 쓰기가 어려웠다'는 제보(v1.0.18 이전).
        //   · 이제 페이지는 ① 엄지+검지로 잡아끌기(끌기) ② 이 자세 — 두 가지로만 넘어가요.
        //   · 다른 네 손가락은 접히고 엄지도 감춰진 자세라 ✊(주먹)·🤟·🤙·✌️ 와 겹치지 않아요.
        //   · 0.38초 유지하면 한 번, 자세를 풀었다 다시 세워야 다음 번(PinkyGate 의 쿨다운·재장전).
        //   (v1.0.19) 말림 비율로 '확실히' 새끼만 편 자세일 때만 — 편안히 든 손이 페이지를 넘기지 않게
        boolean pinkyOnly = VoiceGate.pinkyPose(sm63);
        boolean pinkyUsable = ready && !idxDown && !nearPinch && !midTouch && !fistNow && !maybeGrab
                && !turning && !offNow && allowTouch && glock.can(GestureLock.PINKY, now);
        boolean pageNext = pinkyGate.feed(pinkyOnly, pinkyUsable, now);
        if (pageNext) {
            lastAct = now; cb.onBuzz(2); cb.onPage(1);
            flashBadge("🖕 다음 장", now, 700);
            hist.clear();
            cb.onHand(handPoints(p, false));
            cb.onCursor(cx, cy, 1, magnet);
            frameGap = GAP_ACTIVE;
            return;
        }
        if (pinkyOnly && pinkyUsable) {
            float pk = pinkyGate.progress(now, pinkyOnly);
            setBadge(pk > 0.55f ? "🖕 다음 장 곧…" : "🖕 다음 장", now);
            hist.clear();
            cb.onHand(handPoints(p, false));
            cb.onCursor(cx, cy, 1, magnet);
            frameGap = GAP_ACTIVE;
            return;
        }

        // 그 밖에는 커서만 움직여요 (좌우·상하 휘젓기로 페이지를 넘기지 않아요)
        hoverBadge(magnet, now);
        hist.clear();
    }

    /** 🏷 가만히 있을 때 배지: 자석 > 오른쪽 끝 볼륨 힌트 > 이동 */
    private void hoverBadge(boolean magnet, long now) {
        setBadge(magnet ? "🧲 스냅" : cx >= EDGE_X ? "🔊 볼륨" : "🖐️ 이동", now);
    }
    private static String swipeLabel(String d) {
        return "next".equals(d) ? "▶ 다음" : "prev".equals(d) ? "◀ 이전" : "down".equals(d) ? "⬇ 아래로" : "⬆ 위로";
    }
    private static float b0(ArrayDeque<float[]> h, int i) { return h.peekFirst()[i]; }
    private static float b1(ArrayDeque<float[]> h, int i) { return h.peekLast()[i]; }

    private void endDrag(long now, boolean lost) {
        idxDown = false; dragAxis = 0; dragAng = Float.NaN; dragTurn = 0; relFrames = 0; pinDelX = 0; pinDelY = 0;
        glock.release(GestureLock.DRAG, now);   // 🛡️ 끌기 끝 → 0.25초 동안 다른 제스처를 잠가요
        filterFor(false);   // 놓은 뒤엔 다시 묵직하게
        long ms = now - dragT0;
        boolean wasLive = liveDrag; liveDrag = false;
        boolean wasVol = volMode; volMode = false; volEligible = false;
        hist.clear();
        if (wasVol) { cb.onCursor(cx, cy, lost ? 4 : 1, false); return; }   // 볼륨 존에서는 클릭·길게·튕김 없음
        if (wasLive) {
            // 📏 끝점도 2/3 상한 안으로 보정해요 (마지막 관성까지 합쳐도 넘지 않게)
            float ex = clamp01(dragX0 + ScrollCap.clamp(cx - dragX0));
            float ey = clamp01(dragY0 + ScrollCap.clamp(cy - dragY0));
            // 🛑 (v1.0.24) 놓는 순간 바로 멈춰요: 세로 스크롤은 관성(미끄러짐)을 싣지 않아요.
            //   가로로 확실히 튕긴 경우(페이지 넘기기)만 속도를 넘겨 페이지가 제자리로 돌아가지 않게 해요.
            boolean horiz = Math.abs(curVX) > Math.abs(curVY) * 1.4f && Math.abs(ex - dragX0) > Math.abs(ey - dragY0);
            cb.onDragLive(2, ex, ey, horiz ? curVX : 0f, horiz ? curVY : 0f); cb.onCursor(ex, ey, lost ? 4 : 1, false); return;
        }
        if (lost) { cb.onCursor(cx, cy, 4, false); return; }                 // 손을 놓친 건 클릭이 아니에요
        // ⌨️ 키보드 위에서 놓았으면 누르지 않아요 (자판 오입력 방지)
        if (onKeyboard(dragY0)) { setBadge("⌨️ 자판은 안 눌러요", now); cb.onCursor(cx, cy, 1, false); return; }
        // 📄 가로로 크게 끌었으면 페이지가 따라 움직였을 거예요(엄지+검지 끌기).
        //    (v1.0.18) 그런 끌기를 처음 누른 자리 '클릭'으로 오인해 엉뚱한 앱이 열리지 않게, 넘기지도 누르지도 않아요.
        float ddx = cx - dragX0, ddy = cy - dragY0;
        if (Math.abs(ddx) >= 0.10f && Math.abs(ddx) > Math.abs(ddy) * 1.05f) {
            cb.onCursor(cx, cy, 1, false); return;
        }
        if (ms > 700 && dragMoved < 0.03f) { lastAct = now; cb.onBuzz(3); cb.onLongPress(dragX0, dragY0); flashBadge("🤏 길게 누르기", now, 500); } // 붙인 채 가만히 = 길게 누르기
        else if (clickMode == 1) { /* 👆 주먹 클릭만 쓰기로 했어요: 핀치로는 누르지 않아요 */ }
        else { // 톡 붙였다 떼기 = 바로 클릭
            cb.onBuzz(2); cb.onTap(dragX0, dragY0); flashBadge("🤏 클릭", now, 450);
            // 👆 엄지+검지 두 번 톡톡(더블 핀치) = 더블 클릭: 0.38초 안에 같은 자리면 한 번 더 눌러요
            boolean quick = ms < 260 && dragMoved < 0.03f;
            if (quick) {
                if (now - pinchTapAt < 380 && Math.hypot(dragX0 - pinchTapX, dragY0 - pinchTapY) < 0.10f) {
                    pinchTapAt = 0;
                    final float tx = dragX0, ty = dragY0;
                    new Handler(Looper.getMainLooper()).postDelayed(() -> { try { cb.onTap(tx, ty); } catch (Throwable ignored) { } }, 110);
                    flashBadge("👆 더블 클릭", now, 520);
                } else { pinchTapAt = now; pinchTapX = dragX0; pinchTapY = dragY0; }
            }
        }
        cb.onCursor(cx, cy, 1, false);
    }

    // 손을 놓쳤을 때: 게이지와 대기 시간을 처음부터 다시
    private void resetHold() {
        voiceStart = 0; voiceFired = false;
        fistStart = 0; fistFired = false;
        offStart = 0; offFired = false;
        if (fistProg > 0) { fistProg = 0; cb.onFistProgress(0); }
    }

    /** 잠깐 쉬는 동안(주인이 직접 만지는 등) 모든 동작을 다시 장전해요: 손을 펐다는 확인 없이 다음 동작이 나가게 */
    private void fadeFistReady(long now) {
        fistArmed = true; voiceArmed = true; offArmed = true; thumbArmed = true; flipArmed = true;
        rcArmed = true;
        fistOpenFrames = 0; voiceOpenFrames = 0; offOpenFrames = 0;
        thumbAt = 0; thumbDownAt = 0;
    }

    /**
     * 🤙 마디·손끝 평활 (v1.0.12): 랜드마크 21개를 종류별 세기로 섞어 순간 튐(한 프레임 튐·손떨림)을 줄여요.
     *  · 손목·손바닥 뿌리(0·5·9·13·17)는 손 전체가 크게 움직이므로 가볍게(0.80~0.86) 섞어 지체가 없어요.
     *  · 마디(PIP 0.50 · DIP 0.46)와 손끝(TIP 0.45), 엄지(0.55)는 더 묵직하게 섞어요.
     *  · 깊이(z)는 잡음이 더 크니 20% 더 묵직하게.
     * 판정(펴짐/접힘·접촉·손바닥 방향)은 이 평활한 pts63 으로 보고, 커서는 CursorFilter 가 한 번 더 담아요.
     */
    private void smoothLandmarks(List<NormalizedLandmark> p, long now) {
        // 🤙 (v1.0.17) 섞는 세기를 **프레임 간격에 맞춰** 키워요(LandSmooth): 30fps 는 지금까지 그대로,
        //   추론이 느려 15~20fps 로 떨어지면 더 크게 열어 '뒤늦게 따라오는' 지연이 fps 와 무관하게 같아져요.
        long dt = lastSmoothAt == 0 ? LandSmooth.DEFAULT_MS : now - lastSmoothAt;
        if (dt < 8) dt = 8;
        else if (dt > 140) dt = 140;
        lastSmoothAt = now;
        smoothDt = dt;
        for (int k = 0; k < 21; k++) {
            NormalizedLandmark q = p.get(k);
            float x = q.x(), y = q.y(), z = q.z();
            if (!smReady) { sm63[k * 3] = x; sm63[k * 3 + 1] = y; sm63[k * 3 + 2] = z; continue; }
            float a = LandSmooth.alphaFor(k, dt);
            float az = LandSmooth.alphaZ(a);
            float ox = sm63[k * 3], oy = sm63[k * 3 + 1], oz = sm63[k * 3 + 2];
            sm63[k * 3] = ox + (x - ox) * a;
            sm63[k * 3 + 1] = oy + (y - oy) * a;
            sm63[k * 3 + 2] = oz + (z - oz) * az;
        }
        // 🦴 (v1.0.16) 뼈 길이·각도 제한 → 🫥 가려진 마디 추정 복원 (평활한 값 위에서)
        int[] badJoint = joints.filter(sm63);
        occlFixed = occlusion.repair(sm63, badJoint);
        for (int i = 0; i < 63; i++) pts63[i] = sm63[i];
        smReady = true;
    }

    /** 랜드마크마다 섞는 세기 (1 = 손이 보이는 그대로 · 작을수록 묵직) */
    private static float smoothAlpha(int k) {
        if (k == 0) return SMOOTH_WRIST;                       // 손목
        if (k <= 4) return SMOOTH_THUMB;                       // 엄지 1~4
        int r = k % 4;                                         // 1 = 손바닥 뿌리(MCP) · 2 = PIP · 3 = DIP · 0 = TIP
        if (r == 1) return SMOOTH_PALM;
        if (r == 2) return SMOOTH_PIP;
        if (r == 3) return SMOOTH_DIP;
        return SMOOTH_TIP;
    }

    private static float distS(float[] s, int i, int j) {
        float dx = s[i * 3] - s[j * 3], dy = s[i * 3 + 1] - s[j * 3 + 1];
        return (float) Math.sqrt(dx * dx + dy * dy);
    }
    private static float dist3S(float[] s, int i, int j) {
        float dx = s[i * 3] - s[j * 3], dy = s[i * 3 + 1] - s[j * 3 + 1], dz = s[i * 3 + 2] - s[j * 3 + 2];
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** 손가락 펴짐을 프레임마다 섞어(스무딩) 펴짐/접힘 문턱을 다르게 봐요: 애매한 각도에서 깜빡이지 않게
     *  (v1.0.17) 섞는 세기도 프레임 간격에 맞춰 키워요 — 느린 기기에서 손가락 판정이 뒤늦지 않게 */
    private void updateFingers(float[] s, long dtMs) {
        float mix = LandSmooth.alpha(0.62f, dtMs);
        for (int i = 0; i < 4; i++) {
            // 2D 비율 + 3D(z) 비율을 같이 봐요: 손을 기울이거나 뒤집었을 때 원근으로 짧아 보여도
            //   마디 비율이 살아 있어 펴짐/접힘이 덜 흔들려요 (v1.0.6)
            float tip2 = distS(s, FTIPS[i], 0);
            float pip2 = Math.max(1e-4f, distS(s, FTIPS[i] - 2, 0));
            float tip3 = dist3S(s, FTIPS[i], 0);
            float pip3 = Math.max(1e-4f, dist3S(s, FTIPS[i] - 2, 0));
            float r = (tip2 / pip2) * 0.62f + (tip3 / pip3) * 0.38f;
            extMix[i] = Float.isNaN(extMix[i]) ? r : extMix[i] + (r - extMix[i]) * mix;   // 마디 평활이 생겨 조금 더 빨리 반응
            float up = i == 3 ? EXT_UP - 0.02f : EXT_UP;        // 새끼는 짧아서 살짝 관대하게
            extOn[i] = extMix[i] > (extOn[i] ? up - EXT_HYST : up);
        }
    }
    private void resetFingers() {
        for (int i = 0; i < 4; i++) { extMix[i] = Float.NaN; extOn[i] = false; }
        fistGate.reset();
    }

    /* ═══════════ ✋ (v1.0.16) 내 손 3초 맞춤 ═══════════ */
    /** 편 손 1초 → 주먹 1초 → 엄지·검지 1초: 손가락 말림 비율과 핀치 거리의 평균을 재요 */
    private void calibrateFrame(float[] s, float di, long now) {
        long t = now - calPhaseAt;
        float c = (FistGate.curlOf(s, 8) + FistGate.curlOf(s, 12) + FistGate.curlOf(s, 16) + FistGate.curlOf(s, 20)) * 0.25f;
        if (calPhase == 0) calOpen += c;
        else if (calPhase == 1) calFist += c;
        else calPinch += di;
        calN++;
        if (t < 1000) return;
        if (calPhase == 0) {
            cal.open = calN > 0 ? (float) (calOpen / calN) : HandCal.NONE;
            calPhase = 1; calPhaseAt = now; calFist = 0; calN = 0;
            flashBadge("✋ ②주먹", now, 900);
            try { cb.onState("✋ ② 이제 주먹을 1초 보여 주세요"); } catch (Throwable ignored) { }
        } else if (calPhase == 1) {
            cal.fist = calN > 0 ? (float) (calFist / calN) : HandCal.NONE;
            calPhase = 2; calPhaseAt = now; calPinch = 0; calN = 0;
            flashBadge("✋ ③엄지·검지", now, 900);
            try { cb.onState("✋ ③ 마지막으로 엄지와 검지를 붙여 1초 보여 주세요"); } catch (Throwable ignored) { }
        } else {
            cal.pinch = calN > 0 ? (float) (calPinch / calN) : HandCal.NONE;
            finishCal(now);
        }
    }

    /** 맞춤 결과를 저장하고 두 판정기에 반영해요 (이상한 값이면 기본값을 지켜요) */
    private void finishCal(long now) {
        calibrating = false;
        cal.at = System.currentTimeMillis();
        if (!cal.valid()) {
            cal.clear();
            flashBadge("✋ 맞춤 실패", now, 1400);
            try { cb.onState("✋ 손을 못 알아봤어요 · 손바닥이 카메라를 보이게 하고 다시 해 주세요(기본값으로 써요)"); } catch (Throwable ignored) { }
            return;
        }
        applyCal();
        try {
            ctx.getSharedPreferences("grum_overlay", Context.MODE_PRIVATE).edit().putString("hand_cal", cal.save()).apply();
        } catch (Throwable ignored) { }
        cb.onBuzz(3);
        flashBadge("✋ 내 손 맞춤 완료", now, 1300);
        try { cb.onState(calSummary()); } catch (Throwable ignored) { }
    }

    /** 최근 커서 자리 중 ms 전(그 근처)에 가리킨 곳: 주먹·핀치가 시작되며 손끝이 말릴 때의 밀림을 피하려고 */
    private float[] pointAgo(long now, long ms) {
        float[] best = null; float bestGap = Float.MAX_VALUE;
        float want = (float) (now - ms);
        for (float[] q : curHist) {
            float gap = Math.abs(want - q[0]);
            if (gap < bestGap) { bestGap = gap; best = q; }
        }
        return best == null ? null : new float[]{best[1], best[2]};
    }

    /** 손을 놓쳤거나 손인 척하는 그림자만 보일 때: 잠깐 기다렸다가 상태를 정리해요 */
    private void lostHand(long now) {
        // 🖐️ (v1.0.13) 한두 프레임 놓친 것은 '놓친 것'으로 치지 않아요: 손을 빨리 움직이거나 기울이면
        //   검출이 한 프레임 비는데, 그때마다 '연속 3프레임'·스무딩을 처음부터 세면 클릭이 잠기고 커서가 튀어요.
        // 🔮 (v1.0.16) 0.2초까지는 직전 속도로 커서를 부드럽게 이어 가요 (뚝 끊김·툭 튐 방지).
        boolean brief = now - lastHand <= 200;
        if (!brief) stableFrames = 0;   // 진짜 놓쳤을 때만 '연속 3프레임'을 다시 세요 (얼굴·배경 1프레임 오인 차단)
        if (now - lastHand > 200) smReady = false;   // 손을 놓쳤다 보이면 마디 평활을 새로 시작해요
        if (brief && idxDown) { hist.clear(); return; }   // 🛑 (v1.0.24) 잡고 끄는 중엔 혼자 미끄러지지 않아요
        if (brief) {
            if (!coast.inUse()) coast.arm(curVX, curVY);
            float[] pr = coast.step(cx, cy, 0.033f);
            if (pr != null) {
                cx = pr[0]; cy = pr[1];
                if (idxDown) cb.onDragLive(1, cx, cy, coast.vx(), coast.vy());
                else cb.onCursor(cx, cy, 1, false);
            }
            hist.clear();
            return;
        }
        coast.reset();
        palmState = 0; palmPending = 0; palmStateAt = 0;
        palmMix = Float.NaN; palmWant = 0; palmWantFrames = 0; palmTransitAt = now;
        thumbAt = 0; thumbArmed = true;
        handRightKnown = false; handRightFrames = 0;
        if (now - lastHand > 350) { // 아주 잠깐 놓친 건 기다려요
            glock.clear();          // 🛡️ 손을 잃었으면 제스처 락도 비워요 (다시 잡으면 새로 시작)
            if (idxDown) endDrag(now, true);
            pinchConsumed = false; fx.reset(); fy.reset(); zone.reset(); filterFor(false); curHist.clear();
            pinch.reset(); pinDelX = 0; pinDelY = 0; still.reset(); vgate.reset(); voiceFocus = false; voiceFocusAt = 0;
            boolean longLost = now - lastHand > 2500;   // 오래 놓쳤으면 새 자세로 다시 배워요
            if (longLost) {
                palmAim.reset();
                pinkyGate.reset();
            }
            resetHold();
            resetFingers();
            voiceLastAt = 0; offLast = 0; volMode = false; volEligible = false;
            magK = 0; magOn = false; grabOn = false; grabFrames = 0; inputFocus = false;
            setBadge("", now);
            // 10초 넘게 손이 안 보이면 한 번만 알려 줘요: 카메라·자세가 문제인지 알 수 있게 (먹통으로 보이지 않게)
            if (!noHandHinted && now - startedAt > 10000 && now - lastHand > 6000) {
                noHandHinted = true;
                cb.onState(front ? "손이 안 보여요 · 미니맵(왼쪽 위)에 손이 보이게 카메라 앞에 비춰 줘. 더 멀거나 어두우면 🎯에서 카메라를 바꿔 봐"
                               : "손이 안 보여요 · 폰 뒤(바깥 카메라) 쪽에 손을 비춰 줘. 미니맵(왼쪽 위)에서 확인하고, 안 되면 🎯에서 셀카로 바꿔 봐");
            }
            cb.onCursor(cx, cy, 4, false); cb.onHand(new float[0]); // 점은 회색으로 남겨서 '켜져 있음'을 알려요
        }
        frameGap = now - lastHand > 1500 ? GAP_IDLE : GAP_LOST;   // 손이 안 보이면 천천히 (배터리)
        idleCheck(now);
    }

    /** ⏱ 10초 동안 손이 안 보이거나, 손은 보여도 아무 것도 하지 않으면 스스로 꺼요 (배터리·오인 방지) */
    private void idleCheck(long now) {
        if (!on || idledOut) return;
        long silent = now - Math.max(lastAct, lastMoveAt);     // 의미 있는 동작(클릭·끌기·넘기기·최근앱…)이나 움직임이 없던 시간
        long unseen = now - lastHand;                          // 손이 아예 안 보인 시간
        if (silent > IDLE_OFF_MS || unseen > IDLE_OFF_MS) {
            idledOut = true;
            fail("10초 동안 손을 쓰지 않아 손으로 조작을 자동으로 껐어요 · ✋ 버튼으로 켜면 다시 써요");
        }
    }

    /** 👻 유령 손인가: 손 크기가 비정상이거나 손 확신(HandQuality 문턱) 아래면 손이 아니에요
     *  · (v1.0.17) 판정은 {@link HandQuality} 가 해요. 예전엔 이 메서드가 '왼손/오른손 확신 0.62'로
     *    진짜 손을 버렸는데, 주먹·손바닥 정면에서는 그 점수가 0.5 근처로 떨어져 계속 버려졌어요.
     *  (v1.0.13) holding = 방금까지 잡고 있던 손: 그때는 확신 문턱을 낮춰 이어서 잡아요. */
    private static boolean ghost(HandLandmarkerResult r, float size, float luma, boolean holding) {
        return ghost(r, size, luma, holding, 0);
    }

    /** 👻 유령 손인가 (주 손 hi 의 확신 점수로 — v1.0.17: HandQuality 기준) */
    private static boolean ghost(HandLandmarkerResult r, float size, float luma, boolean holding, int hi) {
        if (!HandQuality.sizeOk(size)) return true;
        return !HandQuality.accept(handedScoreAt(r, hi), holding, luma);
    }

    /** i번째 손의 왼손/오른손 확신 (없으면 0) */
    private static float handedScoreAt(HandLandmarkerResult r, int i) {
        try {
            List<List<Category>> h = r.handednesses();
            if (h == null || i >= h.size() || h.get(i).isEmpty()) return 0f;
            Category c = h.get(i).get(0);
            return c == null ? 0f : c.score();
        } catch (Throwable e) { return 0f; }
    }

    /**
     * 🔎 정말 손 모양인가: MediaPipe가 얼굴(턱·눈·코)·배경을 손으로 볼 때는 21개 점이 손 뼈 비율과 다르게 찌그러져요.
     *  · 손목(0)~중지뿌리(9)를 '손 크기'로 두고 손바닥 폭(5↔17)을 봐요: 진짜 손은 0.5~1.4쯤, 얼굴·그림자는 한 점에 뭉치거나 너무 넓어요
     *  · 손가락 마디(MCP→PIP→DIP→TIP)가 0에 가깝게 붕괴하거나 손 크기보다 터무니없이 길면 걸러요
     *  · 손끝이 손목에서 손 크기의 3배 넘게 떨어져 있으면(얼굴 전체를 손으로 본 경우) 걸러요
     */
    private static boolean plausibleHand(List<NormalizedLandmark> p, float size) {
        float palm = dist(p.get(5), p.get(17)) / size;
        if (palm < 0.42f || palm > 1.60f) return false;
        float mid = dist(p.get(0), p.get(12)) / size;
        if (mid < 0.70f || mid > 2.90f) return false;
        for (int f = 0; f < 4; f++) {
            int mcp = 5 + f * 4;
            float a = dist(p.get(mcp), p.get(mcp + 1)) / size;
            float b = dist(p.get(mcp + 1), p.get(mcp + 2)) / size;
            float c = dist(p.get(mcp + 2), p.get(mcp + 3)) / size;
            if (a < 0.05f || b < 0.03f || c < 0.02f) return false;      // 마디가 한 점에 뭉쳐 있어요
            if (a > 0.75f || b > 0.60f || c > 0.55f) return false;      // 마디가 손 크기보다 터무니없이 길어요
        }
        // 엄지 마디(1→2→3→4)도 붕괴하지 않았는지
        if (dist(p.get(1), p.get(2)) / size < 0.04f || dist(p.get(2), p.get(3)) / size < 0.03f
                || dist(p.get(3), p.get(4)) / size < 0.02f) return false;
        // 손끝이 손목에서 너무 멀리(얼굴 크기만큼) 퍼져 있으면 손이 아니에요
        for (int tip : TIPS) if (dist(p.get(0), p.get(tip)) / size > 3.20f) return false;
        // 🧭 (v1.0.6) 깊이(z)가 터무니없이 튀거나, 마디가 제멋대로 꺾여 있으면(그림자·배경) 손이 아니에요
        for (int k = 0; k < 21; k++) { float z = p.get(k).z(); if (z < -1.4f || z > 1.4f) return false; }
        for (int f = 0; f < 4; f++) {
            int mcp = 5 + f * 4;
            float l1 = dist(p.get(mcp), p.get(mcp + 1)), l2 = dist(p.get(mcp + 1), p.get(mcp + 2)), l3 = dist(p.get(mcp + 2), p.get(mcp + 3));
            float reach = Math.max(1e-4f, dist(p.get(mcp), p.get(mcp + 3)));
            if ((l1 + l2 + l3) / reach > 2.9f) return false;   // 곧은 손가락 ≈ 1, 크게 접힌 손가락도 2.4 안쪽
        }
        return true;
    }

    /** ⌨️ 이 자리가 키보드 자판 위인가: 키보드가 차지한 높이를 재고, 못 재면 입력칸에 커서가 있을 때 아래쪽을 자판으로 봐요 */
    private boolean onKeyboard(float y) {
        float top = keyboardTop;
        if (top > 0.02f) return y >= top - 0.012f;
        return inputFocus && y >= KEY_TOP_FALLBACK;
    }

    /** 엄지·검지를 붙인 채 튕긴 방향 → 넘길 방향. 튕김이 아니면 null */
    private String flingDir(float x0, float y0, float x1, float y1, long ms) {
        if (ms <= 0 || ms > 700) return null;
        float dx = x1 - x0, dy = y1 - y0;
        if (flipX) dx = -dx; if (flipY) dy = -dy;   // 화면을 뒤집어 쓰면 넘기는 방향도 같이
        float ax = Math.abs(dx), ay = Math.abs(dy);
        if (ax < 0.045f && ay < 0.045f) return null;   // 화면의 4.5%만 튕겨도 넘겨요 (책장 넘기듯 가볍게)
        if (ms > 420 && ax < 0.10f && ay < 0.10f) return null;   // 천천히 조금 옮기다 뗀 건 클릭으로 봐요
        if (ax >= ay * 1.5f) return dx < 0 ? "next" : "prev";   // 왼쪽으로 튕기면 다음 장 (튕긴 방향 그대로)
        if (ay >= ax * 1.5f) return dy < 0 ? "down" : "up";     // 위로 튕기면 아래 내용
        return null;
    }

    /** 마지막 0.2초 동안 손이 화면을 얼마나 빨리 지나갔나 (화면 비율/초) */
    private static float speedOf(ArrayDeque<float[]> h) {
        if (h.size() < 2) return 0;
        float[] a = h.peekFirst(), b = h.peekLast();
        long dt = (long) (b[0] - a[0]);
        if (dt < 16) return 0;
        return (float) (Math.hypot(b[1] - a[1], b[2] - a[2]) / (dt / 1000f));
    }

    /** 뒤 카메라면 좌우를 뒤집고, 뒤집는 동안 잠깐 바뀌는 왼손/오른손 판정은 무시해요 (직전 값을 유지)
     *  v1.0.6: 확신(score)이 낮은 프레임은 '바뀜'으로 세지 않아요 — 손을 뒤집을 때 방향이 통째로 튀지 않게.
     *  (v1.0.17) hi = 주 손 인덱스: 예전엔 늘 0번 손의 왼손/오른손을 읽어서, 주 손이 1번일 때 다른 손의
     *    라벨로 손바닥/손등을 판정해 '뒤로 가기'가 엉뚱하게 나가는 일이 있었어요. */
    private boolean stableRight(HandLandmarkerResult r, int hi) {
        boolean raw = handedRight(r, hi);
        float conf = handedScore(r, hi);
        if (!front) raw = !raw;             // 뒤 카메라 영상은 거울이 아니라 좌우가 반대예요
        if (!handRightKnown) { handRightKnown = true; handRight = raw; handRightFrames = 0; return raw; }
        if (raw == handRight) { handRightFrames = 0; }
        else if (conf >= 0.55f && ++handRightFrames >= 8) { handRight = raw; handRightFrames = 0; }   // 8프레임(약 0.24초) 확실해야 바뀐 것으로
        else if (conf < 0.55f) handRightFrames = Math.max(0, handRightFrames - 1);                  // 확신 없는 프레임은 세지 않아요
        return handRight;
    }

    /** 손바닥 법선의 화면 쪽 성분 (+ = 손바닥, - = 손등, 크기 = 확신). 오른손·왼손·앞뒤 카메라에 맞춰 부호를 정해요 */
    private static float palmConf(float[] s, float size) {
        float ax = s[15] - s[0], ay = s[16] - s[1];      // 검지 뿌리(5) − 손목(0)
        float bx = s[51] - s[0], by = s[52] - s[1];      // 소지 뿌리(17) − 손목(0)
        float crz = ax * by - ay * bx;                    // 손바닥 평면 법선의 화면 쪽 성분
        float s2 = Math.max(1e-6f, size * size);
        return crz / s2;                                  // 크기가 작으면(손이 옆으로 섰으면) '모름'으로 가까워져요
    }

    /** 손바닥이 카메라를 향하면 1, 손등이면 2, 손이 옆으로 서서 애매하면 0 (예전 규칙 — 참고용) */
    private static int palmSide(List<NormalizedLandmark> p, boolean right, float size) {
        NormalizedLandmark w = p.get(0), a = p.get(5), b = p.get(17);
        float ax = a.x() - w.x(), ay = a.y() - w.y();
        float bx = b.x() - w.x(), by = b.y() - w.y();
        float crz = ax * by - ay * bx;                    // 손바닥 평면 법선의 화면 쪽 성분
        float s2 = Math.max(1e-6f, size * size);
        if (Math.abs(crz) / s2 < 0.18f) return 0;         // 손이 옆으로 서면 알 수 없어요 (비스듬히 뒤집어도 인식되게 살짝 완화)
        boolean palm = (crz > 0) == right;                // 거울 영상에서 오른손은 +, 왼손은 - 가 손바닥 (handplay.js와 같은 규칙)
        return palm ? 1 : 2;
    }

    /** 왼손/오른손 확신(0~1). 낮으면 뒤집는 중·비스듬한 각도라 방향을 믿지 않아요 */
    private static float handedScore(HandLandmarkerResult r) { return handedScore(r, 0); }

    /** 주 손(hi) 의 왼손/오른손 확신 (v1.0.17) */
    private static float handedScore(HandLandmarkerResult r, int hi) {
        try {
            List<List<Category>> h = r.handednesses();
            if (h == null || h.isEmpty() || hi < 0 || hi >= h.size() || h.get(hi).isEmpty()) return 0f;
            Category c = h.get(hi).get(0);
            return c == null ? 0f : c.score();
        } catch (Throwable e) { return 0f; }
    }
    /** MediaPipe가 본 손이 오른손인가 (거울 영상 기준) */
    private static boolean handedRight(HandLandmarkerResult r) { return handedRight(r, 0); }

    /** 주 손(hi) 이 오른손인가 (v1.0.17) */
    private static boolean handedRight(HandLandmarkerResult r, int hi) {        try {
            List<List<Category>> h = r.handednesses();
            if (h == null || h.isEmpty() || hi < 0 || hi >= h.size() || h.get(hi).isEmpty()) return false;
            String c = h.get(hi).get(0).categoryName();
            return c != null && c.toLowerCase(java.util.Locale.ROOT).startsWith("right");
        } catch (Throwable e) { return false; }
    }

    /** 확실히 폈나: 배율을 높여 '살짝 펴진'과 '꼿꼿이 편'을 구분해요 (🖕 판정용) */
    private static boolean extBy(NormalizedLandmark tip, NormalizedLandmark pip, NormalizedLandmark wrist, float k) {
        return dist(tip, wrist) > dist(pip, wrist) * k;
    }
    /** 🖐️ (v1.0.17) 손바닥 중심 x = 손목(0) + 네 MCP(5·9·13·17)의 평균 — ⚔️ 소드 월드 방식.
     *  엄지·검지를 오므려도 중심이 그쪽으로 끌려가지 않아 주 손 락·속도가 덜 흔들려요. */
    private static float palmX(List<NormalizedLandmark> p) {
        return (p.get(0).x() + p.get(5).x() + p.get(9).x() + p.get(13).x() + p.get(17).x()) / 5f;
    }

    private static float palmY(List<NormalizedLandmark> p) {
        return (p.get(0).y() + p.get(5).y() + p.get(9).y() + p.get(13).y() + p.get(17).y()) / 5f;
    }

    /** 손바닥 중심 (평활한 63칸 배열 — 시험·검산용) */
    static float palmX(float[] s) { return (s[0] + s[15] + s[27] + s[39] + s[51]) / 5f; }

    static float palmY(float[] s) { return (s[1] + s[16] + s[28] + s[40] + s[52]) / 5f; }

    private static float dist3(NormalizedLandmark a, NormalizedLandmark b) { float dx = a.x() - b.x(), dy = a.y() - b.y(), dz = a.z() - b.z(); return (float) Math.sqrt(dx * dx + dy * dy + dz * dz); }
    private static float dist(NormalizedLandmark a, NormalizedLandmark b) { float dx = a.x() - b.x(), dy = a.y() - b.y(); return (float) Math.sqrt(dx * dx + dy * dy); }
}
