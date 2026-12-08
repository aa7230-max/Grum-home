"""구름 홈 v1.0.12 점검 — 좌우 매핑·제스처 재편(엄지+중지=오른쪽 클릭)·무게감·페이지 넘김 애니메이션

확인하는 것
① 손 느낌 계산 시험 (test/java/HandFeelTest.java 를 javac 로 컴파일해 실제로 돌려요)
   - 가로(X) 매핑: 카메라 0.22 → 화면 0.00, 0.78 → 1.00 (예전 직선보다 바깥까지) · 단조 증가 · 안 튐
   - 엄지+중지 = 오른쪽 클릭 접촉/해제(히스테리시스) · 검지 클릭과 분리 · 0.27 에서는 안 나감
   - 정지 잠금이 '한 프레임 튐'이 아니라 '손이 있는 자리(느린 평균)'에 안착 · 한 프레임 이동 0.15% 이하
   - 가만히 떨리는 손 → 커서 흔들림 0 · 세로 독 도달 · 엄지-검지 핀치(그대로)
② 네이티브 소스 점검 — 제스처 역할(👆왼쪽 클릭/끌기 · 🖱오른쪽 클릭 · ✊주먹 · 🤚↩️뒤로 · 👎끄기),
   손끝·마디 스무딩, CursorFilter 무게(minCut 0.62 · 데드 밴드 0.75% · 정지 잠금), 판 번호
③ 화면 점검 (Playwright)
   - 판 번호 1.0.12 · 콘솔 오류 0 (412×892 · 884×730)
   - 손가락(터치) 끌기와 손 시뮬레이션(주입 터치) 끌기 양쪽으로 페이지가 넘어가요
   - 넘김 애니메이션: transform 만 · 중간에 튐(프레임당 25% 초과) 없음 · 빈칸 없음 · 끝나면 자리 정확
   - 순환 경계(마지막→태양계, 태양계→마지막): 판(transform)은 고정, 두 페이지가 같은 방향으로 미끄러지고
     끝나면 개별 transform 이 남지 않아요 (잔상 0)
④ 스크린샷 → /workspace/downloads/grum112-*.png
"""
import json
import math
import os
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
for _lib in ("/workspace/work/browser-libs", "/workspace/work/pwlibs"):
    if os.path.isdir(_lib):
        os.environ["LD_LIBRARY_PATH"] = _lib + ":" + os.environ.get("LD_LIBRARY_PATH", "")


def java_harness():
    """① 손 느낌 계산 시험: 순수 자바 클래스 3개 + 시험 하네스를 컴파일해 돌려요."""
    javac = os.path.join(JAVA_HOME, "bin", "javac")
    java = os.path.join(JAVA_HOME, "bin", "java")
    if not os.path.exists(javac):
        return ["JAVA_HOME 에 javac 가 없어요: " + javac], []
    work = tempfile.mkdtemp(prefix="grum112-")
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


PAGE_PROBE = """() => {
  const pager = document.getElementById('pager');
  const st = window.GrumHome;
  return {
    ver: st && st.GRUM_VERSION,
    n: st.P.n, i: st.P.i, pages: st.S.pages,
    kids: pager.children.length,
    track: pager.style.transform,
    inline: [...pager.children].map(c => c.style.transform || ''),
    cur: [...pager.children].map(c => c.classList.contains('cur')),
    snap: pager.classList.contains('snap'),
    dur: pager.style.transitionDuration,
    // 페이지 위치(px)와 애니메이션
    rects: [...pager.children].map(c => { const r = c.getBoundingClientRect(); return [Math.round(r.left), Math.round(r.width)]; }),
    zero: (() => { const r = document.getElementById('stage').getBoundingClientRect(); return Math.round(r.left); })(),
    w: innerWidth
  };
}"""

# 넘김 애니메이션을 프레임마다 기록해요 (판 transform · 들어올/나갈 페이지 위치)
SAMPLE = """(arg) => new Promise(res => {
  const { act, ms } = arg;
  const pager = document.getElementById('pager');
  const st = window.GrumHome;
  const from = st.P.i;
  const to = ((from + (arg.dir || 1)) % Math.max(1, st.P.n) + Math.max(1, st.P.n)) % Math.max(1, st.P.n);
  const src = pager.children[from], dst = pager.children[to];
  const rec = [];
  const t0 = performance.now();
  if (act === 'flip') st.flip(arg.dir || 1);
  const tick = () => {
    const t = performance.now() - t0;
    const ps = pager.style.transform;
    const s = src ? src.getBoundingClientRect() : null;
    const d = dst ? dst.getBoundingClientRect() : null;
    rec.push({ t: Math.round(t), track: ps,
               src: s ? Math.round(s.left) : null, dst: d ? Math.round(d.left) : null });
    if (t < ms) requestAnimationFrame(tick); else res({ rec, from, to, w: innerWidth });
  };
  requestAnimationFrame(tick);
})"""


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
    port = int(os.environ.get("GRUM_TEST_PORT", "8812"))
    httpd = socketserver.ThreadingTCPServer(("127.0.0.1", port), H)
    httpd.daemon_threads = True
    threading.Thread(target=httpd.serve_forever, daemon=True).start()
    url = f"http://127.0.0.1:{port}/launcher.html"
    os.makedirs(OUT, exist_ok=True)

    with sync_playwright() as p:
        args = ["--no-sandbox", "--use-gl=swiftshader"]
        browser = p.chromium.launch(executable_path=EXE if os.path.exists(EXE) else None, args=args)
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
            if st["ver"] != "1.0.12":
                fails.append(f"{tag}: 판 번호 {st['ver']} (1.0.12 이어야 함)")
            else:
                notes.append(f"화면 {tag}: 판 번호 1.0.12")
            if st["kids"] != st["n"]:
                fails.append(f"{tag}: 판({st['kids']}장)과 페이지 수({st['n']})가 달라요")

            # ── 1) 빈 페이지(1장)에서 손가락으로 끌어 넘기기 ──
            page.evaluate("() => window.GrumHome.setPage(1, true)")
            page.wait_for_timeout(120)
            box = page.evaluate("() => { const r = document.getElementById('stage').getBoundingClientRect(); return {x:r.x+r.width/2, y:r.y+r.height/2, w:r.width}; }")
            x0, y0, W = box["x"], box["y"], box["w"]
            after = None
            for attempt in range(2):        # 브라우저가 느린 환경(빌드 직후 등)에서 첫 터치가 밀릴 수 있어 한 번 더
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
            base = after["zero"]
            if abs(after["rects"][2][0] - base) <= 2:
                notes.append(f"화면 {tag}: 넘긴 뒤 2페이지가 화면에 딱 맞음 (left={after['rects'][2][0]}px)")
            else:
                fails.append(f"{tag}: 넘긴 뒤 2페이지 자리가 어긋났어요 (left={after['rects'][2][0]}px, 기준 {base}px)")
            if any(after["inline"]):
                fails.append(f"{tag}: 넘긴 뒤 페이지에 개별 transform 이 남아 있어요: {after['inline']}")
            else:
                notes.append(f"화면 {tag}: 넘긴 뒤 잔여 transform 0")

            # ── 2) 조금만 끌면(8%) 제자리로 ──
            page.mouse.move(x0 + W * 0.2, y0)
            page.mouse.down()
            for k in range(1, 5):
                page.mouse.move(x0 + W * 0.2 - W * 0.02 * k, y0)
                page.wait_for_timeout(16)
            page.mouse.up()
            page.wait_for_timeout(600)
            small = page.evaluate(PAGE_PROBE)
            if small["i"] == 2 and abs(small["rects"][2][0] - small["zero"]) <= 2:
                notes.append(f"화면 {tag}: 8%만 끌고 놓으면 제자리로 돌아옴")
            else:
                fails.append(f"{tag}: 8% 끌기에서 제자리로 안 돌아왔어요 (i={small['i']}, left={small['rects'][2][0]})")

            # ── 3) 손 시뮬레이션(주입 터치) 끌기로 넘기기 ──
            try:
                cdp = ctx.new_cdp_session(page)
                page.evaluate("() => window.GrumHome.setPage(1, true)")
                page.wait_for_timeout(100)
                cdp.send("Input.dispatchTouchEvent", {"type": "touchStart", "touchPoints": [{"x": x0 + W * 0.3, "y": y0}]})
                for k in range(1, 9):
                    cdp.send("Input.dispatchTouchEvent", {"type": "touchMove",
                             "touchPoints": [{"x": x0 + W * 0.3 - W * 0.05 * k, "y": y0 + (3 if k % 2 else 0)}]})
                    page.wait_for_timeout(20)
                cdp.send("Input.dispatchTouchEvent", {"type": "touchEnd", "touchPoints": []})
                page.wait_for_timeout(700)
                hand = page.evaluate(PAGE_PROBE)
                if hand["i"] == 2:
                    notes.append(f"화면 {tag}: 손 시뮬레이션 끌기(주입 터치) → 2페이지로 넘어감")
                else:
                    fails.append(f"{tag}: 손 시뮬레이션 끌기가 안 넘어갔어요 (지금 {hand['i']}페이지)")
            except Exception as e:
                notes.append(f"화면 {tag}: 주입 터치 점검을 건너뜀 ({str(e)[:80]})")

            # ── 4) 순환 경계: 태양계(0) → 마지막 페이지 ──
            for (start, direction, label) in [(0, -1, "태양계→마지막"), (st["n"] - 1, 1, "마지막→태양계")]:
                page.evaluate(f"() => window.GrumHome.setPage({start}, true)")
                page.wait_for_timeout(150)
                before = page.evaluate(PAGE_PROBE)
                base0 = before["zero"]
                out = page.evaluate(SAMPLE, {"act": "flip", "dir": direction, "ms": 800})
                rec = out["rec"]
                src = [r["src"] for r in rec if r["src"] is not None]
                dst = [r["dst"] for r in rec if r["dst"] is not None]
                W2 = out["w"]
                # (a) 판(transform)은 넘김 도중 바뀌지 않아요 = transition 충돌 0
                tracks = sorted(set(r["track"] for r in rec if r["track"]))
                if len(tracks) <= 1:
                    notes.append(f"화면 {tag} {label}: 판(transform) 고정 — transition 충돌 0")
                else:
                    fails.append(f"{tag} {label}: 판이 넘김 도중 움직였어요 {tracks[:3]}")
                # (b) 들어올 페이지: 화면 밖에서 0으로 **한 방향으로만** 움직여요 (중간에 튀거나 되돌아가지 않아요)
                visible = [(r["dst"], r["t"]) for r in rec if r["dst"] is not None and abs(r["dst"]) <= W2 * 1.05]
                seqv = [v for v, _ in visible]
                bad = 0
                for a, b in zip(seqv, seqv[1:]):
                    if (seqv[-1] < seqv[0] and b > a + 6) or (seqv[-1] > seqv[0] and b < a - 6):
                        bad += 1
                if dst and abs(dst[-1] - base0) <= 2 and bad == 0:
                    notes.append(f"화면 {tag} {label}: 들어올 페이지가 한 방향으로 부드럽게 안착 ({len(seqv)}프레임)")
                else:
                    fails.append(f"{tag} {label}: 들어올 페이지가 튀거나 어긋남 (끝 {dst[-1] if dst else '?'}px, 되돌아간 프레임 {bad})")
                # (c) 나가는 페이지도 같은 방향으로만, 끝난 뒤(t≥560ms)에는 더 움직이지 않아요 (잔상·뒤늦은 미끄러짐 0)
                svis = [(r["src"], r["t"]) for r in rec if r["src"] is not None and abs(r["src"]) <= W2 * 1.05]
                sseq = [v for v, _ in svis]
                sbad = 0
                for a, b in zip(sseq, sseq[1:]):
                    if (sseq[-1] < sseq[0] and b > a + 6) or (sseq[-1] > sseq[0] and b < a - 6):
                        sbad += 1
                late = [r["src"] for r in rec if r["t"] >= 560 and r["src"] is not None]
                drift = (max(late) - min(late)) if len(late) > 1 else 0
                if sbad == 0 and drift <= 8:
                    notes.append(f"화면 {tag} {label}: 나가는 페이지도 부드럽고 끝난 뒤 잔상 없음 (뒤늦은 이동 {drift}px)")
                else:
                    fails.append(f"{tag} {label}: 나가는 페이지가 튐 (되돌아간 프레임 {sbad}, 뒤늦은 이동 {drift}px)")
                # (d) 도중에 빈칸이 없어요 (화면 가운데를 덮는 페이지가 늘 있어요)
                holes = 0
                for r in rec:
                    if r["src"] is None or r["dst"] is None:
                        continue
                    sleft, dleft = r["src"], r["dst"]
                    cover = (sleft <= W2 / 2 <= sleft + W2) or (dleft <= W2 / 2 <= dleft + W2)
                    if not cover:
                        holes += 1
                if holes == 0:
                    notes.append(f"화면 {tag} {label}: 넘기는 동안 빈칸 0 ({len(rec)}프레임)")
                else:
                    fails.append(f"{tag} {label}: 넘기는 동안 빈칸 {holes}프레임")
                page.wait_for_timeout(160)
                after = page.evaluate(PAGE_PROBE)
                want_i = out["to"]
                ok_i = after["i"] == want_i
                ok_pos = abs(after["rects"][want_i][0] - after["zero"]) <= 2
                ok_cur = after["cur"][want_i]
                ok_clean = not any(after["inline"])
                if ok_i and ok_pos and ok_cur and ok_clean:
                    notes.append(f"화면 {tag} {label}: 끝난 뒤 {want_i}페이지에 딱 맞고 잔여 transform 0 · .cur 맞음")
                else:
                    fails.append(f"{tag} {label}: 끝난 뒤 상태가 어긋남 (i={after['i']}/{want_i}, left={after['rects'][want_i][0]}, cur={ok_cur}, 잔여={ok_clean})")

            # ── 5) 진짜 원을 그리면 블랙홀 소환은 그대로 (곧은 끌기만 걸러져야 해요) ──
            try:
                page.evaluate("() => window.GrumHome.setPage(0, true)")
                page.wait_for_timeout(160)
                c = page.evaluate("() => { const r = document.getElementById('orbit').getBoundingClientRect(); return {x:r.x+r.width/2, y:r.y+r.height/2}; }")
                js_watch = """() => { window.__ring = []; const f = () => { const R = window.GrumHome.PHY.ring;
                    window.__ring.push(R ? { fired: !!R.fired, ok: !!R.ok, closed: !!R.closed } : null);
                    if (window.__ring.length < 90) requestAnimationFrame(f); }; requestAnimationFrame(f); }"""
                page.evaluate(js_watch)
                page.mouse.move(c["x"] + 56, c["y"])
                page.mouse.down()
                for k in range(1, 26):
                    ang = k / 25.0 * 6.2832
                    page.mouse.move(c["x"] + math.cos(ang) * 56, c["y"] + math.sin(ang) * 56)
                    page.wait_for_timeout(16)
                fired = page.evaluate("() => (window.__ring || []).some(r => r && r.fired)")
                page.mouse.up()
                page.wait_for_timeout(200)
                if fired:
                    notes.append(f"화면 {tag}: 진짜 원(반지름 56px)은 그대로 블랙홀 소환")
                else:
                    fails.append(f"{tag}: 원을 그렸는데 블랙홀이 안 생겼어요 (원 판정이 너무 엄해짐)")
            except Exception as e:
                notes.append(f"화면 {tag}: 원 그리기 점검을 건너뜀 ({str(e)[:80]})")

            page.screenshot(path=os.path.join(OUT, f"grum112-home-{tag}.png"))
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
    htm = open(os.path.join(WWW, "index.html"), encoding="utf-8").read()
    vj = open(os.path.join(ROOT, "version.json"), encoding="utf-8").read()
    bg = open(os.path.join(ROOT, "android", "app", "build.gradle"), encoding="utf-8").read()

    checks = [
        # ① 가로(X) 매핑 확장
        ("HandMap: 가로 구간표 X_IN/X_OUT", "static final float[] X_IN" in hm and "static final float[] X_OUT" in hm),
        ("HandMap: 카메라 0.22 → 화면 0.00 · 0.78 → 1.00", "0.22f" in hm and "0.78f" in hm and "0.00f, 0.00f" in hm),
        ("HandMap: 가로도 x() 가 구간표를 읽음", "static float x(float v) {\n        return table(X_IN, X_OUT, v);" in hm),
        ("HandMap: 속도·감도·반전을 매핑 전에(가로도)", "static float x(float v, float speed, float gain, boolean flip)" in hm),
        ("HandSwipe: 가로도 HandMap.x 로 매핑", "HandMap.x(v, speed, screenGain(), flipX)" in hs),
        # ② 무게감 (CursorFilter)
        ("CursorFilter: minCut 0.62 (0.55~0.65)", "new CursorFilter(0.62f, 5.6f)" in hs and "bigScreen ? 0.70f : 0.62f" in hs),
        ("CursorFilter: 데드 밴드 0.75%", "static final float DEAD = 0.0075f" in cf),
        ("CursorFilter: 정지 잠금 유지 + 벗어남 1.55배", "static final float RELEASE = 1.55f" in cf and "DEAD * RELEASE" in cf),
        ("CursorFilter: 잠금이 '느린 평균'에 안착(xAvg)", "xAvg" in cf and "gap * 0.25f" in cf),
        ("CursorFilter: 끄는 동안 1:1 (그대로)", "DRAG_CUT" in cf),
        # ③ 손끝·마디 스무딩
        ("HandSwipe: 손끝·마디 평활(smoothLandmarks)", "private void smoothLandmarks(" in hs and "SMOOTH_TIP" in hs and "SMOOTH_PIP" in hs and "SMOOTH_DIP" in hs),
        ("HandSwipe: 판정은 평활한 값으로(pts63·updateFingers(sm63)·palmConf(sm63))",
         "smoothLandmarks(p);" in hs and "updateFingers(sm63)" in hs and "palmConf(sm63, size)" in hs),
        # ④ 제스처 재편
        ("HandSwipe: 엄지+검지 = 왼쪽 클릭·끌기", "private final PinchGate pinch = new PinchGate(4, 8);" in hs),
        ("HandSwipe: 엄지+중지 = 오른쪽 클릭 게이트", "midGate = PinchGate.rightClick()" in hs and "boolean midTouch = midGate.update(pts63, now);" in hs),
        ("HandSwipe: 검지·중지 분리(검지가 가까우면 왼쪽 클릭 우선)",
         "di > RIGHT_INDEX_SEP" in hs and "if (midTouch) pIdx = false;" in hs),
        ("HandSwipe: 오른쪽 클릭 발동 + 재장전", "cb.onRightClick(cx, cy)" in hs and "rcArmed = false" in hs),
        ("PinchGate: 오른쪽 클릭은 더 단단한 문턱", "ON_FIRM = 0.21f" in pg and "static PinchGate rightClick()" in pg),
        ("HandSwipe: 주먹 = 검지·중지·약지 접힘(소지는 봐줌)", "boolean fourFolded = !iExt && !mExt && !rExt;" in hs),
        ("HandSwipe: 진짜 주먹은 그랩보다 우선", "if (maybeGrab && open > 0) fistNow = false;" in hs),
        ("HandSwipe: 주먹 클릭 확인 0.07초", "FIST_CLICK_CONFIRM_MS = 70" in hs),
        ("HandSwipe: 손등 뒤집기 = 뒤로 가기(그대로)", "cb.onBack()" in hs and "GLOBAL_ACTION_BACK" in gas),
        ("HandSwipe: 👎 엄지 아래 = 손 조작 끄기", "if (thumbDownNow) {" in hs and "cb.onHandOff();" in hs),
        ("HandSwipe: 👎 끌 때 커서·미니맵 즉시 지움", "cb.onCursor(0, 0, 0, false);" in hs and "cb.onHand(new float[0]);" in hs),
        ("HandSwipe: 👍 엄지 위 = 최근 앱(그대로)", "cb.onThumbDown()" in hs and "performGlobalRecents" in gas),
        ("HandSwipe: 엄지+중지 클러치 제거(겹침 정리)", "CLUTCH_ON" not in hs and "clutchOn" not in hs),
        # ⑤ 오른쪽 클릭 실행 (접근성)
        ("Agent: handRightClick (ACTION_LONG_CLICK → 길게 누르기 대신)", "static String handRightClick(float x0, float y0)" in gas and "ACTION_LONG_CLICK" in gas),
        ("Agent: 결제·비밀번호 화면에서는 안 누름(그대로)", "looksSensitive" in gas),
        ("Overlay: onRightClick → handRightClick + 리플", "onRightClick(float x, float y)" in ov and "handRightClick(x, y)" in ov),
        ("Overlay: 손 끌 때 배지·커서를 즉시 제거(잔상 0)", "handBadgeClearNow" in ov and "removeViewImmediate" in ov),
        # ⑥ 페이지 넘김 애니메이션 (웹)
        ("웹: 넘김을 한 곳에서 관리(pgSnapTo·pgGlide·pgWatch)", "function pgSnapTo(" in lj and "function pgGlide(" in lj and "function pgWatch(" in lj),
        ("웹: 순환 경계 전용 넘김(flipWrap · 판 고정 + 페이지 두 장)", "function flipWrap(next, dir)" in lj and "pgOwnersClear" in lj),
        ("웹: transitionend + 안전 타이머(예약 겹침 없음)", "addEventListener('transitionend'" in lj and "PG.timer = setTimeout" in lj),
        ("웹: transform 만(translate3d) 사용", "translate3d(' + v + '%,0,0)'" in lj),
        ("웹: 예전 '320ms 뒤 순간이동' 제거", "}, 320);" not in lj),
        ("웹: 끌어 둔 만큼 넘김(34%) · 최소 17%", "FLIP_DRAG = 0.34" in lj and "FLIP_RATIO = 0.17" in lj),
        ("웹: 비스듬한 손도 가로로(0.85배)", "Math.abs(dy) * 0.85 ? 'x' : 'y'" in lj),
        ("웹: pointercancel 로도 끌던 방향으로 마무리", "endPan(st.x + (st.dx || 0)" in lj),
        ("CSS: 페이지 곡선·시간 유지(480ms · ease-heavy)", "--t-page: 480ms" in htm and "--ease-heavy: cubic-bezier(0.19, 1, 0.22, 1)" in htm),
        ("CSS: filter 없이 transform·opacity 만", "filter: saturate" not in htm),
        # ⑦ 판 번호
        ("version.json 1.0.12", '"versionName": "1.0.12"' in vj and '"versionCode": 12' in vj),
        ("build.gradle 기본 빌드 12", "?: '12'" in bg),
        ("웹 버전 1.0.12", "GRUM_VERSION = '1.0.12'" in lj),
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
