"""구름 홈 v1.0.13 점검 — 엄지 체크포인트 포인터 전환 · 엄지↔화면 위치 일치 · 손 인식 유지/래그 감소

확인하는 것
① 손 느낌 계산 시험 (test/java/HandFeelTest.java 를 javac 로 컴파일해 실제로 돌려요)
   - 엄지 체크포인트(0.65×#4 + 0.35×#3) 가 검지를 굽혀도 안 움직여요
   - '가리키는 자리' 보정: 편한 자세에서 엄지 = 화면 한가운데 · 보정 전에는 아래로 처짐
   - 검지를 굽혀 엄지에 붙이는 동안 커서 이탈 0.5% 이하 (예전 검지 기준점은 30% 넘게 밀렸어요)
   - 주먹을 쥐는 동안 커서 이탈 5% 이하 · 보정은 얼어 있음
   - 가만히 대고 떨기만 하면 보정이 흐르지 않음 (화면 흐름 0)
   - 보정이 달라져도 화면 네 끝에 모두 닿고, 그때 엄지는 카메라 안에 있음
   - 래그: 잠금에서 풀린 첫 프레임에 51%/79% 따라옴 · 계속 옮길 때 뒤처짐 4.03→2.30프레임
   - 가만히 있을 땐 여전히 떨리지 않음
② 네이티브 소스 점검 — 엄지 체크포인트 · AimFix 게이트 · CursorFilter 튜닝 · 손 인식 문턱(0.50/0.40/0.40) ·
   한두 프레임 놓쳐도 이어서 잡기 · 30fps 고정 · 판 번호
③ 화면 점검 (Playwright)
   - 판 번호 1.0.13 · 콘솔 오류 0 (412×892 · 884×730)
   - 손가락(터치) 끌기로 페이지가 그대로 넘어가요 (v1.0.12 동작 회귀 0)
④ 스크린샷 → /workspace/downloads/grum113-*.png
"""
import os
import shutil
import subprocess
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
for _lib in ("/workspace/work/browser-libs", "/workspace/work/pwlibs"):
    if os.path.isdir(_lib):
        os.environ["LD_LIBRARY_PATH"] = _lib + ":" + os.environ.get("LD_LIBRARY_PATH", "")


def java_harness():
    """① 손 느낌 계산 시험: 순수 자바 클래스 4개 + 시험 하네스를 컴파일해 돌려요."""
    javac = os.path.join(JAVA_HOME, "bin", "javac")
    java = os.path.join(JAVA_HOME, "bin", "java")
    if not os.path.exists(javac):
        return ["JAVA_HOME 에 javac 가 없어요: " + javac], []
    work = tempfile.mkdtemp(prefix="grum113-")
    srcs = [os.path.join(ANDROID, n) for n in ("HandMap.java", "CursorFilter.java", "PinchGate.java", "AimFix.java")]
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


PAGE_PROBE = """() => {
  const pager = document.getElementById('pager');
  const st = window.GrumHome;
  return {
    ver: st && st.GRUM_VERSION,
    n: st.P.n, i: st.P.i,
    kids: pager.children.length,
    rects: [...pager.children].map(c => { const r = c.getBoundingClientRect(); return [Math.round(r.left), Math.round(r.width)]; }),
    zero: (() => { const r = document.getElementById('stage').getBoundingClientRect(); return Math.round(r.left); })(),
    inline: [...pager.children].map(c => c.style.transform || ''),
    w: innerWidth
  };
}"""


def web_check(notes, fails):
    import http.server
    import socketserver
    import threading

    from playwright.sync_api import sync_playwright

    os.chdir(WWW)

    class H(http.server.SimpleHTTPRequestHandler):
        def log_message(self, *a):
            pass

    socketserver.ThreadingTCPServer.allow_reuse_address = True
    port = int(os.environ.get("GRUM_TEST_PORT", "8813"))
    httpd = socketserver.ThreadingTCPServer(("127.0.0.1", port), H)
    httpd.daemon_threads = True
    threading.Thread(target=httpd.serve_forever, daemon=True).start()
    url = f"http://127.0.0.1:{port}/launcher.html"
    os.makedirs(OUT, exist_ok=True)

    with sync_playwright() as p:
        browser = p.chromium.launch(executable_path=EXE if os.path.exists(EXE) else None,
                                    args=["--no-sandbox", "--use-gl=swiftshader"])
        for (w, h, tag) in [(412, 892, "412x892"), (884, 730, "884x730")]:
            ctx = browser.new_context(viewport={"width": w, "height": h}, device_scale_factor=2,
                                      has_touch=True, is_mobile=(w < 600))
            page = ctx.new_page()
            errors = []
            page.on("console", lambda m: errors.append(m.text) if m.type == "error" else None)
            page.on("pageerror", lambda e: errors.append(str(e)))
            page.goto(url, wait_until="load")
            page.wait_for_timeout(1500)
            st = page.evaluate(PAGE_PROBE)
            if st["ver"] != "1.0.13":
                fails.append(f"{tag}: 판 번호 {st['ver']} (1.0.13 이어야 함)")
            else:
                notes.append(f"화면 {tag}: 판 번호 1.0.13")
            if st["kids"] != st["n"]:
                fails.append(f"{tag}: 판({st['kids']}장)과 페이지 수({st['n']})가 달라요")

            # 손가락 끌기로 페이지 넘기기 (v1.0.12 동작이 그대로인지)
            after = None
            box = page.evaluate("() => { const r = document.getElementById('stage').getBoundingClientRect();"
                                " return {x:r.x+r.width/2, y:r.y+r.height/2, w:r.width}; }")
            x0, y0, W = box["x"], box["y"], box["w"]
            for attempt in range(2):
                page.evaluate("() => window.GrumHome.setPage(1, true)")
                page.wait_for_timeout(150)
                page.mouse.move(x0 + W * 0.25, y0)
                page.mouse.down()
                for k in range(1, 9):
                    page.mouse.move(x0 + W * 0.25 - W * 0.045 * k, y0 + (2 if k % 2 else 0))
                    page.wait_for_timeout(20)
                page.mouse.up()
                page.wait_for_timeout(700)
                after = page.evaluate(PAGE_PROBE)
                if after["i"] == 2:
                    break
            if after and after["i"] == 2:
                notes.append(f"화면 {tag}: 손가락 끌기(36% 왼쪽) → 2페이지로 넘어감")
            else:
                fails.append(f"{tag}: 손가락 끌기가 안 넘어갔어요 (지금 {after['i']}페이지)")
            if after and abs(after["rects"][2][0] - after["zero"]) <= 2 and not any(after["inline"]):
                notes.append(f"화면 {tag}: 넘긴 뒤 2페이지가 화면에 딱 맞고 잔여 transform 0")
            elif after:
                fails.append(f"{tag}: 넘긴 뒤 자리가 어긋남 (left={after['rects'][2][0]}, 잔여={any(after['inline'])})")

            page.screenshot(path=os.path.join(OUT, f"grum113-home-{tag}.png"))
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
    af = read("AimFix.java")
    lj = open(os.path.join(WWW, "launcher.js"), encoding="utf-8").read()
    vj = open(os.path.join(ROOT, "version.json"), encoding="utf-8").read()
    bg = open(os.path.join(ROOT, "android", "app", "build.gradle"), encoding="utf-8").read()

    checks = [
        # ① 엄지 체크포인트 (HandMap · HandSwipe)
        ("HandMap: 엄지 체크포인트 = 0.65×#4 + 0.35×#3", "THUMB_TIP_W = 0.65f, THUMB_IP_W = 0.35f" in hm
         and "static float thumbX(float[] s)" in hm and "s[4 * 3] * THUMB_TIP_W + s[3 * 3] * THUMB_IP_W" in hm),
        ("HandMap: 가리키던 검지 자리(indexX/indexY) 보존", "static float indexX(float[] s)" in hm
         and "s[8 * 3] * 0.85f + s[7 * 3] * 0.15f" in hm),
        ("HandMap: 보정 상한·한도·조준점 함수", "AIM_FIX_MAX" in hm and "static float clampFix(" in hm
         and "static float stepFix(" in hm and "static float aim(float p, float fix)" in hm),
        ("HandSwipe: 커서 = 엄지 체크포인트 + 보정", "float thX = HandMap.thumbX(pts63), thY = HandMap.thumbY(pts63);" in hs
         and "float rawX = aim.aimX(thX), rawY = aim.aimY(thY);" in hs),
        ("HandSwipe: 예전 '검지 끝 커서' 제거", "private float ix =" not in hs and "pinOffX" not in hs),
        # ② 목표: 엄지 중앙 = 화면 중앙, 끝까지 도달
        ("AimFix: 가리키는 자세에서만 재기(di ≥ 0.70 · 처음만 0.55)",
         "di < (on ? HandMap.AIM_MIN_SEP : HandMap.AIM_MIN_SEP_FIRST)" in af
         and "AIM_MIN_SEP = 0.70f" in hm and "AIM_MIN_SEP_FIRST = 0.55f" in hm),
        ("AimFix: 클릭·끌기 중엔 얼림(locked)", "if (locked || !idxExt) return;" in af and "if (di < (on ? HandMap.AIM_MIN_SEP" in af),
        ("AimFix: 가만히 있으면 얼림(MOVE_GATE 1.2%)", "MOVE_GATE = 0.012f" in af and "<= MOVE_GATE) return;" in af),
        ("AimFix: 처음엔 바로 적용", "if (!on) { fixX = wantX; fixY = wantY; on = true; return; }" in af),
        ("AimFix: 손을 놓치면 다시 재기(reset)", "void reset() { fixX = 0; fixY = 0; on = false;" in af and "aim.reset();" in hs),
        # ③ 래그 감소 (CursorFilter)
        ("CursorFilter: minCut 1.05 · beta 10.0", "new CursorFilter(1.05f, 10.0f)" in hs and "bigScreen ? 1.15f : 1.05f" in hs),
        ("CursorFilter: 따라잡기(크게 옮기면 문을 확 열기)", "CATCH = 0.025f" in cf and "CATCH_CUT = 18f" in cf and "d > CATCH" in cf),
        ("CursorFilter: 잠금에서 풀리면 곧바로(RELEASE_CUT 5Hz)", "RELEASE_CUT = 5.0f" in cf and "RELEASE_MS = 100L" in cf),
        ("CursorFilter: 정지 잠금·데드 밴드는 그대로", "DEAD = 0.0075f" in cf and "REST_MS = 150L" in cf and "xAvg" in cf),
        ("CursorFilter: 앞그리기는 v1.0.12 그대로(0.4% 상한)", "Math.abs(dx) < 0.25f" in cf and "0.004f ? 0.004f" in cf),
        # ④ 손 인식 유지
        ("MediaPipe: 검출 0.50 · 존재 0.40 · 추적 0.40", "setMinHandDetectionConfidence(0.50f).setMinHandPresenceConfidence(0.40f)"
         ".setMinTrackingConfidence(0.40f)" in hs),
        ("유령 손: 잡고 있던 손은 확신 문턱 0.34로 이어 잡기", "HANDED_KEEP = 0.34f" in hs and "boolean holding = now - lastHand < HAND_KEEP_MS" in hs
         and "ghost(r, size, luma, holding)" in hs),
        ("손을 한두 프레임 놓쳐도 연속 3프레임·스무딩 초기화 안 함", "boolean brief = now - lastHand <= 120;" in hs
         and "if (!brief) stableFrames = 0;" in hs and "if (brief) { hist.clear(); return; }" in hs),
        ("카메라: 30fps 고정 요청", "setPreviewFpsRange(pick[0], pick[1])" in hs and "r[1] >= 30000" in hs),
        ("카메라: 연속 초점·노출 보정 유지", "FOCUS_MODE_CONTINUOUS_VIDEO" in hs and "tuneExposure" in hs),
        ("엄지 스무딩 0.62 (더 빨리 따라오게)", "SMOOTH_THUMB = 0.62f" in hs),
        # ⑤ 유지되어야 하는 v1.0.12 강점
        ("HandMap: 가로 구간표(0.22→0.00 · 0.78→1.00) 유지", "0.22f" in hm and "0.78f" in hm and "X_IN" in hm),
        ("HandMap: 세로 구간표(0.54→0.88 · 0.60→바닥) 유지", "0.60f, 0.72f" in hm and "0.965f" in hm),
        ("HandSwipe: 엄지+검지 = 왼쪽 클릭·끌기 유지", "private final PinchGate pinch = new PinchGate(4, 8);" in hs),
        ("HandSwipe: 엄지+중지 = 오른쪽 클릭 유지", "midGate = PinchGate.rightClick()" in hs and "cb.onRightClick(cx, cy)" in hs),
        ("HandSwipe: 주먹 클릭·🤚↩️ 뒤로·👎 끄기 유지", "boolean fourFolded = !iExt && !mExt && !rExt;" in hs
         and "cb.onBack()" in hs and "cb.onHandOff();" in hs),
        ("Agent/Overlay: 오른쪽 클릭 실행·잔상 제거 유지", "static String handRightClick(float x0, float y0)" in gas
         and "handBadgeClearNow" in ov),
        # ⑥ 판 번호
        ("version.json 1.0.13", '"versionName": "1.0.13"' in vj and '"versionCode": 13' in vj),
        ("build.gradle 기본 빌드 13", "?: '13'" in bg),
        ("웹 버전 1.0.13", "GRUM_VERSION = '1.0.13'" in lj),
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
