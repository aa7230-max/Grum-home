"""구름 홈 v1.0.14 점검 — 하단 정확도 · 주먹 클릭 · 초점 포인트 확대·투명화 · 자석 여유

확인하는 것
① 손 느낌 계산 시험 (test/java/HandFeelTest.java + FistGate.java 를 javac 로 실제로 돌려요)
   - 하단(독 근처)에서는 같은 손떨림에 화면 흔들림이 30% 이상 줄어요 (데드 밴드·붙잡기 강화)
   - 하단에서도 크게 옮기면 4프레임 안에 90% 따라와요 (따라잡기는 그대로)
   - 하단에서는 배운 조준 보정을 굳혀 둬요 (처음 한 번은 재요)
   - 주먹: 검지·중지(+약지/소지)가 손바닥으로 접히면 주먹 — 엄지가 감기든 튀어나오든 클릭
   - 펴짐 판정이 잘못 '편 손가락'으로 봐도(예전 규칙이 놓치던 경우) 클릭이 나가요
   - 👍/👎 는 엄지가 확실히 떨어져 곧게 서고 위/아래로 분명할 때만 (주먹 위 엄지로는 손이 안 꺼져요)
② 네이티브 소스 점검 — 하단 보강 배선 · 주먹 판정 배선 · 유령 보호(타자·그랩·브이) · 자석 반경 · 커서 크기/투명도 · 판 번호
③ 화면 점검 (Playwright) — 판 번호 1.0.14 · 콘솔 오류 0 (412×892 · 884×730) · 손가락 끌기 회귀 0
④ 스크린샷 → /workspace/downloads/grum114-*.png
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
    """① 손 느낌 계산 시험: 순수 자바 클래스 5개 + 시험 하네스를 컴파일해 돌려요."""
    javac = os.path.join(JAVA_HOME, "bin", "javac")
    java = os.path.join(JAVA_HOME, "bin", "java")
    if not os.path.exists(javac):
        return ["JAVA_HOME 에 javac 가 없어요: " + javac], []
    work = tempfile.mkdtemp(prefix="grum114-")
    srcs = [os.path.join(ANDROID, n) for n in ("HandMap.java", "CursorFilter.java", "PinchGate.java", "AimFix.java", "FistGate.java")]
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



def magnet_numbers(gas, notes, fails):
    """🧲 자석·히트 여유의 '실제 픽셀' 검증 — 폰 화면폭 412px 기준(아이콘 반지름 ≈ 28px).
    v1.0.13 은 웹 반경 0.066(=27px)이라 아이콘 가장자리에 겨우 닿았고, 여유(가장자리 밖)가 없었어요."""
    import re
    def grab(pat, default=None):
        m = re.search(pat, gas)
        return float(m.group(1)) if m else default
    def grab2(pat, default=None):
        m = re.search(pat, gas)
        return float(m.group(1)) if m else default
    web_new = grab2(r"snapBig \? [0-9.]+f : ([0-9.]+)f\)\s*;\s*// 아이콘 반경")
    node_new = grab2(r"snapBig \? [0-9.]+f : ([0-9.]+)f\)\s*;\s*// 요소가 작아도")
    pad_new = grab2(r"snapBig \? [0-9.]+f : ([0-9.]+)f\)\s*;\s*// 요소 가장자리")
    dock = grab(r"rad \*= ([0-9.]+)f;")
    vpad = grab(r"bottomBand \? pad \* ([0-9.]+)f")
    if None in (web_new, node_new, pad_new, dock, vpad):
        fails.append("자석 상수를 못 읽었어요 (웹 %s · 단추 %s · 여유 %s · 독 %s · 세로 %s)" % (web_new, node_new, pad_new, dock, vpad))
        return
    W = 412.0
    icon_half = 28.0                      # 독·홈 아이콘 반지름(약 56px 아이콘)
    rad = web_new * W
    rad_old = 0.066 * W
    ok = True
    ok &= rad > rad_old * 1.15
    ok &= rad >= icon_half + 4            # 아이콘 밖으로도 4px 넘게 붙어요
    notes.append("자석 계산 · 폰 412px: 웹 반경 %.1fpx (v1.0.13 %.1fpx) — 아이콘 반지름 28px + 여유 %.1fpx"
                 % (rad, rad_old, rad - icon_half))
    dock_rad = rad * dock
    okd = dock_rad >= icon_half + 12
    notes.append("자석 계산 · 하단 독: 세로 반경 %.1fpx (×%.2f) — 아이콘 반지름 + 여유 %.1fpx" % (dock_rad, dock, dock_rad - icon_half))
    base = node_new * W
    pad = pad_new * W
    okn = base > 0.102 * W * 1.15 and base >= icon_half + 4
    notes.append("자석 계산 · 접근성 단추: 기본 반경 %.1fpx (v1.0.13 %.1fpx) · 가장자리 여유 %.1fpx · 하단 세로 %.1fpx"
                 % (base, 0.102 * W, pad, pad * vpad))
    okp = pad * vpad >= pad * 2.0
    (notes if ok and okd and okn and okp else fails).append(
        ("자석 수치 OK · " if (ok and okd and okn and okp) else "자석 수치 실패 · ")
        + "웹 %.3f·단추 %.3f·여유 %.3f·독 ×%.2f·하단 세로 ×%.2f" % (web_new, node_new, pad_new, dock, vpad))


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
    port = int(os.environ.get("GRUM_TEST_PORT", "8814"))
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
            if st["ver"] != "1.0.14":
                fails.append(f"{tag}: 판 번호 {st['ver']} (1.0.14 이어야 함)")
            else:
                notes.append(f"화면 {tag}: 판 번호 1.0.14")
            if st["kids"] != st["n"]:
                fails.append(f"{tag}: 판({st['kids']}장)과 페이지 수({st['n']})가 달라요")

            # 손가락 끌기로 페이지 넘기기 (회귀 확인)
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

            page.screenshot(path=os.path.join(OUT, f"grum114-home-{tag}.png"))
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
    hm, cf, af, fg = read("HandMap.java"), read("CursorFilter.java"), read("AimFix.java"), read("FistGate.java")
    lj = open(os.path.join(WWW, "launcher.js"), encoding="utf-8").read()
    vj = open(os.path.join(ROOT, "version.json"), encoding="utf-8").read()
    bg = open(os.path.join(ROOT, "android", "app", "build.gradle"), encoding="utf-8").read()

    magnet_numbers(gas, notes, fails)

    checks = [
        # ① 하단 정확도 — HandMap / CursorFilter / AimFix 배선
        ("HandMap: 하단 보강 문턱 DEEP_TOP 0.62 · deepK()", "DEEP_TOP = 0.62f" in hm and "static float deepK(float screenY)" in hm),
        ("CursorFilter: 하단일수록 데드 밴드·붙잡기 강화(DEEP_DEAD/DEEP_CUT/DEEP_RELEASE)",
         "DEEP_DEAD = 1.20f" in cf and "DEEP_CUT = 0.45f" in cf and "DEEP_RELEASE = 0.40f" in cf),
        ("CursorFilter: 실제 계산에 쓰임(deadNow·releaseNow·cut)",
         "float deadNow()" in cf and "deadNow()" in cf and "releaseNow()" in cf
         and "minCut * (1f - DEEP_CUT * deep)" in cf),
        ("CursorFilter: 따라잡기(CATCH_CUT)는 그대로 — 하단에서도 안 답답해요",
         "CATCH_CUT = 18f" in cf and "d > CATCH" in cf and "cut = Math.max(cut, CATCH_CUT)" in cf),
        ("HandSwipe: 커서 자리로 하단 깊이를 재서 거르기에 넣어요",
         "float zoneY = tune(HandMap.aim(thY, aim.y()), false);" in hs and "float deepK = HandMap.deepK(zoneY);" in hs
         and "fx.setDeep(deepK); fy.setDeep(deepK);" in hs),
        ("AimFix: 하단에서는 배운 보정을 굳힘(처음 한 번은 재요)",
         "void update(float[] s, float thX, float thY, float di, boolean idxExt, boolean locked, boolean bottom)" in af
         and "if (bottom && on) return;" in af),
        ("HandSwipe: 하단이면 보정을 굳히도록 넘겨요", "deepK > 0.30f" in hs),
        # ② 주먹 클릭 — FistGate 판정 + 배선
        ("FistGate: 말림 비율 |MCP→TIP| ÷ 사슬 길이", "static float curlOf(float[] s, int tip)" in fg
         and "float chain = d3(s, mcp, pip) + d3(s, pip, dip) + d3(s, dip, tip);" in fg),
        ("FistGate: 접힘 문턱 0.72 · 유지 0.82 (히스테리시스)", "CURL_TIGHT = 0.72f" in fg and "CURL_LOOSE = 0.82f" in fg),
        ("FistGate: 주먹 뼈대 = 검지+중지+(약지 또는 소지)", "boolean fistCore() { return fold[0] && fold[1] && (fold[2] || fold[3]); }" in fg),
        ("HandSwipe: 주먹 판정을 FistGate 로 (펴짐 비율 아님)", "fistGate.update(sm63)" in hs
         and "boolean fistCore = fistGate.fistCore();" in hs),
        ("HandSwipe: 예전 규칙도 인정 + 엄지 위치와 무관하게 주먹",
         "boolean fistShape = fistCore || (fourFolded && open <= 1);" in hs
         and "boolean fistNow = fistShape && !idxDown && !vNow && !ilyNow && !midNow && !thumbDownNow && !thumbUpNow;" in hs),
        ("HandSwipe: 네 손가락이 다 접힌 진짜 주먹은 그랩보다 우선",
         "boolean deepFist = fistCore && fistGate.folded(2) && fistGate.folded(3);" in hs
         and "if (maybeGrab && !deepFist) fistNow = false;" in hs),
        ("HandSwipe: 그랩은 말린 주먹 위에서 시작하지 않아요", "&& !fistCore && ready) grabFrames" in hs),
        ("HandSwipe: 타자 보호가 아래쪽 주먹을 막지 않아요", "boolean typing = !lifted && !fistCore &&" in hs),
        ("HandSwipe: 브이·🤟·🖕 이 말린 주먹을 가로채지 않아요",
         "boolean vNow = iExt && mExt && !rExt && !iFold && !mFold;" in hs and "&& !mFold && extBy(" in hs
         and "boolean ilyNow = iExt && pExt && !mExt && !rExt && !iFold && !pFold;" in hs),
        ("HandSwipe: 👍/👎 는 확실히 선 엄지만(FistGate.thumbGesture)",
         "boolean thumbFree = FistGate.thumbGesture(sm63);" in hs and "boolean thumbFist = thumbFree && fistCore && !idxDown;" in hs),
        ("HandSwipe: 주먹 클릭 0.07초 · 0.17초 전 자리 잠금 유지",
         "FIST_CLICK_CONFIRM_MS = 70" in hs and "FIST_LOCK_AGO_MS = 170" in hs and "cb.onTap(fistX, fistY)" in hs),
        # ③ 초점 포인트 크기·투명도
        ("OverlayService: 초점 포인트 38dp 로 확대", "int size = dp(38);" in ov),
        ("OverlayService: 링·채움을 더 투명하게(알파 낮춤)",
         "0x0F5EF2FF" in ov and "0x73FFFFFF" in ov and "0x99FF8A3D" in ov and "0x5CFFB86B" in ov),
        ("OverlayService: 중심점·리플도 은은하게", "0xB3FF5A1F" in ov and "int ra = (int) (96 * (1f - k)" in ov),
        ("OverlayService: 상태별(자석·오른쪽 클릭·일시정지·잃음) 투명도 유지", "0x2A69F0AE" in ov and "0x1C2F80C0" in ov
         and "0x14999999" in ov),
        # ④ 자석·히트 여유
        ("자석: 접근성 단추 pad 0.060/0.050 · base 0.140/0.122",
         "snapBig ? 0.060f : 0.050f" in gas and "snapBig ? 0.140f : 0.122f" in gas),
        ("자석: 하단 띠 세로 여유 2.1배 · 점수 문턱 2.20", "pad * 2.1f" in gas and "score > 2.20f" in gas),
        ("자석: 웹(홈·독·궤도) 반경 0.094/0.080 · 독 1.35배",
         "snapBig ? 0.094f : 0.080f" in gas and "rad *= 1.35f" in gas),
        ("네이티브 히트 여유: clickNodeNear(12dp) 폴백", "private boolean clickNodeNear(float x, float y, float pad)" in gas
         and "s.clickNodeNear(ax, ay, Math.max(12f, dm.density * 12f))" in gas),
        # ⑤ 유지되어야 하는 v1.0.13 강점
        ("HandMap: 엄지 체크포인트·가로/세로 구간표 그대로",
         "THUMB_TIP_W = 0.65f, THUMB_IP_W = 0.35f" in hm and "X_IN" in hm and "0.60f, 0.72f" in hm),
        ("HandSwipe: 엄지+검지 왼쪽 클릭 · 엄지+중지 오른쪽 클릭 그대로",
         "private final PinchGate pinch = new PinchGate(4, 8);" in hs and "midGate = PinchGate.rightClick()" in hs),
        ("HandSwipe: 🤚↩️ 뒤로 · 👎 끄기 · 👍 최근 앱 그대로",
         "cb.onBack()" in hs and "cb.onHandOff();" in hs and "cb.onThumbDown()" in hs),
        ("CursorFilter: 기본 무게 1.05/10.0 유지", "new CursorFilter(1.05f, 10.0f)" in hs),
        # ⑥ 판 번호
        ("version.json 1.0.14", '"versionName": "1.0.14"' in vj and '"versionCode": 14' in vj),
        ("build.gradle 기본 빌드 14", "?: '14'" in bg),
        ("웹 버전 1.0.14", "GRUM_VERSION = '1.0.14'" in lj),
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
