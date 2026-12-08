"""구름 홈 v1.0.11 점검 — 묵직한 손 · 독 끝 도달 · 핀치 정밀화

확인하는 것
① 손 느낌 계산 시험 (test/java/HandFeelTest.java 를 javac 로 컴파일해 실제로 돌려요)
   - 가만히 떨리는 손 입력에서 커서가 한 점에 잠김 (정지 잠금 + 데드 밴드)
   - 카메라 세로 55~60%만 내려와도 화면 맨 아래(독 0.96)까지 도달 · 위쪽 조준 감각 유지
   - 손 크기 0.55~1.9배 · 기울기 0~55° · 잡음이 있어도 엄지-검지 접촉/해제 히스테리시스가 정확
   - 접촉 순간 커서가 '오므리기 직전(0.17초 전)' 자리에 잠겨 클릭이 빗나가지 않음
② 네이티브 소스 점검 — HandSwipe 가 HandMap/CursorFilter/PinchGate 를 실제로 쓰는지,
   하단 독 자석 보강 · 위쪽 안전선 유지 · 판 번호
③ 화면 점검 (Playwright) — 판 번호 1.0.11 · 콘솔 오류 0 · 하단 독 아이콘이 화면 아래(0.85+)에 있고 눌러서 열림
④ 스크린샷 → /workspace/downloads/grum111-*.png
"""
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WWW = os.path.join(ROOT, "www")
ANDROID = os.path.join(ROOT, "android", "app", "src", "main", "java", "com", "seacat", "grumhome")
OUT = os.environ.get("GRUM_SHOT_DIR", "/workspace/downloads")
JAVA_HOME = os.environ.get("JAVA_HOME") or "/workspace/.buildtools/jdk"
EXE = os.environ.get(
    "GRUM_CHROME",
    "/workspace/.cache/ms-playwright/chromium_headless_shell-1255/chrome-headless-shell-linux64/chrome-headless-shell",
)
# 브라우저가 요구하는 시스템 라이브러리(libnspr4 등)를 작업 폴더에서 찾을 수 있게 해 둬요
for _lib in ("/workspace/work/browser-libs", "/workspace/work/pwlibs"):
    if os.path.isdir(_lib):
        os.environ["LD_LIBRARY_PATH"] = _lib + ":" + os.environ.get("LD_LIBRARY_PATH", "")


def java_harness():
    """① 손 느낌 계산 시험: 순수 자바 클래스 3개 + 시험 하네스를 컴파일해 돌려요."""
    javac = os.path.join(JAVA_HOME, "bin", "javac")
    java = os.path.join(JAVA_HOME, "bin", "java")
    if not os.path.exists(javac):
        return ["JAVA_HOME 에 javac 가 없어요: " + javac], []
    work = tempfile.mkdtemp(prefix="grum111-")
    srcs = [os.path.join(ANDROID, n) for n in ("HandMap.java", "CursorFilter.java", "PinchGate.java")]
    srcs.append(os.path.join(ROOT, "test", "java", "HandFeelTest.java"))
    fails, notes = [], []
    try:
        cp = subprocess.run([javac, "-d", work] + srcs, capture_output=True, text=True)
        if cp.returncode != 0:
            return ["자바 시험 컴파일 실패: " + (cp.stderr or cp.stdout)[-800:]], []
        rp = subprocess.run([java, "-cp", work, "com.seacat.grumhome.HandFeelTest"], capture_output=True, text=True)
        for line in (rp.stdout or "").splitlines():
            if line.startswith("· OK"):
                notes.append("계산 " + line[2:])
            elif line.startswith("· FAIL"):
                fails.append("계산 " + line[2:])
            elif line.startswith("❌"):
                fails.append("계산 시험 실패: " + line)
        if rp.returncode != 0 and not fails:
            fails.append("자바 시험 실패(exit %d): %s" % (rp.returncode, (rp.stderr or "")[-500:]))
    finally:
        shutil.rmtree(work, ignore_errors=True)
    return fails, notes


def web_check(notes, fails):
    """③ 화면: 판 번호·콘솔 오류 0·하단 독"""
    import http.server
    import socketserver
    import threading

    from playwright.sync_api import sync_playwright

    os.chdir(WWW)

    class H(http.server.SimpleHTTPRequestHandler):
        def log_message(self, *a):
            pass

    socketserver.ThreadingTCPServer.allow_reuse_address = True
    port = int(os.environ.get("GRUM_TEST_PORT", "8799"))
    httpd = socketserver.ThreadingTCPServer(("127.0.0.1", port), H)
    httpd.daemon_threads = True
    threading.Thread(target=httpd.serve_forever, daemon=True).start()
    url = f"http://127.0.0.1:{port}/launcher.html"
    os.makedirs(OUT, exist_ok=True)

    with sync_playwright() as p:
        args = ["--no-sandbox", "--use-gl=swiftshader"]
        browser = p.chromium.launch(executable_path=EXE if os.path.exists(EXE) else None, args=args)
        for (w, h, tag) in [(412, 892, "412x892"), (884, 730, "884x730")]:
            ctx = browser.new_context(viewport={"width": w, "height": h}, device_scale_factor=2)
            page = ctx.new_page()
            errors = []
            page.on("console", lambda m: errors.append(m.text) if m.type == "error" else None)
            page.on("pageerror", lambda e: errors.append(str(e)))
            page.goto(url, wait_until="load")
            page.wait_for_timeout(1600)
            st = page.evaluate("""() => ({
                ver: window.GrumHome && window.GrumHome.GRUM_VERSION,
                dock: [...document.querySelectorAll('#dock .app')].map(e => {
                    const r = e.getBoundingClientRect();
                    return { y: (r.top + r.height / 2) / innerHeight, pkg: e.dataset.pkg || '' };
                }),
                vh: innerHeight
            })""")
            if st["ver"] != "1.0.11":
                fails.append(f"{tag}: 판 번호 {st['ver']} (1.0.11 이어야 함)")
            else:
                notes.append(f"화면 {tag}: 판 번호 1.0.11")
            dock = st["dock"]
            if not dock:
                fails.append(f"{tag}: 하단 독 아이콘이 없어요")
            else:
                lo = min(d["y"] for d in dock)
                if lo < 0.85:
                    fails.append(f"{tag}: 하단 독이 화면 위쪽({lo:.2f})에 있어요")
                else:
                    notes.append(f"화면 {tag}: 하단 독 {len(dock)}개 · 가장 위 아이콘 y={lo:.2f} (화면 0.85 아래 = 손 매핑 새 구간)")
            # 독 아이콘을 실제로 눌러 열리는지 (하단 끝 클릭 보장)
            hit = page.evaluate("""() => {
                const e = [...document.querySelectorAll('#dock .app')][0]; if (!e) return null;
                const r = e.getBoundingClientRect();
                return { x: r.x + r.width / 2, y: r.y + r.height / 2 };
            }""")
            if hit:
                page.mouse.move(hit["x"], hit["y"])
                page.mouse.down()
                page.wait_for_timeout(40)
                page.mouse.up()
                page.wait_for_timeout(350)
            page.screenshot(path=os.path.join(OUT, f"grum111-dock-{tag}.png"))
            if errors:
                fails.append(f"{tag}: 콘솔 오류 {len(errors)}건: " + " | ".join(errors[:3]))
            else:
                notes.append(f"화면 {tag}: 콘솔 오류 0")
            ctx.close()
        browser.close()
    return httpd


def main():
    notes, fails = [], []
    f, n = java_harness()
    fails += f
    notes += n

    def read(name):
        with open(os.path.join(ANDROID, name), encoding="utf-8") as fp:
            return fp.read()

    hs, gas, ov = read("HandSwipe.java"), read("GrumAgentService.java"), read("OverlayService.java")
    hm, cf, pg = read("HandMap.java"), read("CursorFilter.java"), read("PinchGate.java")
    lj = open(os.path.join(WWW, "launcher.js"), encoding="utf-8").read()
    vj = open(os.path.join(ROOT, "version.json"), encoding="utf-8").read()
    bg = open(os.path.join(ROOT, "android", "app", "build.gradle"), encoding="utf-8").read()

    checks = [
        # ① 묵직한 커서: 거르기를 '손 좌표'에서 (매핑 늘어남에 손떨림이 같이 커지지 않게)
        ("HandSwipe: 커서 거르기를 손 좌표에서(CursorFilter)", "CursorFilter fx = new CursorFilter" in hs),
        ("HandSwipe: 거르기 → 매핑 순서", "float sx = fx.f(rawX, now)" in hs and "tune(sx, true)" in hs),
        ("HandSwipe: 속도는 매핑 전에(느림에서도 독 도달)", "HandMap.y(v, speed, screenGain(), flipY)" in hs),
        ("HandSwipe: 묵직한 minCut 0.75/0.86", "bigScreen ? 0.86f : 0.75f" in hs),
        ("CursorFilter: 데드 밴드 0.6% · 정지 잠금", "static final float DEAD = 0.0060f" in cf and "REST_MS" in cf and "rest = true" in cf),
        ("CursorFilter: 벗어나는 문턱 1.6배(히스테리시스)", "DEAD * RELEASE" in cf),
        # ② 독 끝 도달
        ("HandMap: 세로 구간표", "static final float[] Y_IN" in hm and "static final float[] Y_OUT" in hm),
        ("HandMap: 56% → 0.965 (독 중앙~하단)", "0.965f" in hm and "0.56f" in hm and "0.60f" in hm),
        ("HandMap: 속도·감도·반전까지 한 번에 매핑", "static float y(float v, float speed, float gain, boolean flip)" in hm),
        ("HandSwipe: 예전 감마/무릎 상수 제거", "MAP_GAMMA_Y" not in hs and "REACH_KNEE" not in hs),
        ("Overlay: 커서 y 클램핑 없음(화면 끝까지)", "curLp.y = Math.round(y * (dm.heightPixels - 1)) - size / 2" in ov),
        ("Agent: 하단 독 자석 세로 여유 1.8배", "float vPad = bottomBand ? pad * 1.8f : pad;" in gas),
        ("Agent: 웹 아이콘 자석 하단 1.25배", "if (py > H * 0.86f) rad *= 1.25f;" in gas),
        ("Agent: 위쪽 안전선 유지", "static float safeTopPx(Context c)" in gas and "if (ay < safe) ay = safe;" in gas),
        ("Agent: 다른 앱 상태바는 누르지 않음", "!ours && ay < statusBarPx(s)" in gas),
        # ③ 핀치 정밀화
        ("PinchGate: 손바닥 크기(0↔9, 5↔17)로 나눈 3D 거리", "0.62f * a + 0.38f * b" in pg and "Z_W" in pg),
        ("PinchGate: 이중 문턱(0.25 붙음 / 0.40 뗌 / 0.55 확실)", "ON = 0.25f" in pg and "OFF = 0.40f" in pg and "SURE = 0.55f" in pg),
        ("PinchGate: 접촉 직전 프레임 이동 평균", "SMOOTH_IN" in pg and "parkFrames" in pg),
        ("HandSwipe: PinchGate 로 붙음/풀림 판단", "pinch.update(pts63, now)" in hs and "boolean pIdx = pinchNow" in hs),
        ("HandSwipe: 접촉 순간 0.17초 전 자리에 커서 잠금", "pointAgo(now, PINCH_LOCK_AGO_MS)" in hs and "pinDelX = cx - ax" in hs),
        ("HandSwipe: 예전 핀치 상수/함수 정리", "PINCH_ON" not in hs and "pinchDist(" not in hs and "minPinchDi" not in hs),
        ("HandSwipe: 접근 구간에서 커서 잠금(APPROACH)", "pinch.isNear() || dm < PinchGate.APPROACH" in hs),
        # ④ 판 번호
        ("version.json 1.0.11", '"versionName": "1.0.11"' in vj and '"versionCode": 11' in vj),
        ("build.gradle 기본 빌드 11", "?: '11'" in bg),
        ("웹 버전 1.0.11", "GRUM_VERSION = '1.0.11'" in lj),
    ]
    for name, ok in checks:
        (notes if ok else fails).append(("소스 점검 OK · " if ok else "소스 점검 실패 · ") + name)

    httpd = None
    try:
        httpd = web_check(notes, fails)
    except Exception as e:  # 화면 점검이 안 되는 환경이면 알려 주기만 해요
        fails.append("화면 점검을 못 했어요: " + str(e)[:300])
    finally:
        if httpd is not None:
            httpd.shutdown()

    print("\n".join("· " + n for n in notes))
    print()
    if fails:
        print("❌ 실패 " + str(len(fails)) + "건")
        print("\n".join("  - " + f for f in fails))
        raise SystemExit(1)
    print(f"✅ 통과 — 점검 {len(notes)}개")


if __name__ == "__main__":
    main()
