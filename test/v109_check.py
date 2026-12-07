"""구름 홈 v1.0.9 화면 점검 (Playwright, 파이썬)

확인하는 것
- 판 번호 1.0.9 · 콘솔 오류 0
- 무게감 모션: 페이지 넘김 480ms · 서랍 440ms · 시트 360ms, 감속 곡선(cubic-bezier) 적용
- ⚠ filter / backdrop-filter / width·left·top 은 전환에 쓰지 않는다 (transform·opacity 만)
- ⬅️➡️ 손가락으로 쓸어 넘기면 페이지가 묵직하게 따라오다 한 장 넘어간다 (프레임마다 갱신)
- ⬆️ 위로 밀면 서랍이 손가락을 따라 올라오고(중간값), 손을 떼면 감속하며 안착한다
- 닫으면 서랍이 내려가고 클래스가 정리된다 (다시 열 수 있음)
- 스크린샷 → /workspace/downloads/grum109-*.png
"""
import http.server
import os
import socketserver
import threading

from playwright.sync_api import sync_playwright

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WWW = os.path.join(ROOT, "www")
OUT = os.environ.get("GRUM_SHOT_DIR", "/workspace/downloads")
PORT = int(os.environ.get("GRUM_TEST_PORT", "8799"))
EXE = os.environ.get("GRUM_CHROME", "/workspace/.cache/ms-playwright/chromium_headless_shell-1255/chrome-headless-shell-linux64/chrome-headless-shell")


def serve():
    os.chdir(WWW)

    class H(http.server.SimpleHTTPRequestHandler):
        def log_message(self, *a):
            pass

    socketserver.ThreadingTCPServer.allow_reuse_address = True
    httpd = socketserver.ThreadingTCPServer(("127.0.0.1", PORT), H)
    httpd.daemon_threads = True
    threading.Thread(target=httpd.serve_forever, daemon=True).start()
    return httpd


SAMPLE_JS = """() => {
  window.__s = [];
  window.__sOn = true;
  const el = document.getElementById('pager');
  const tick = () => {
    if (!window.__sOn) return;
    window.__s.push([Math.round(performance.now()), el.style.transform || '']);
    requestAnimationFrame(tick);
  };
  requestAnimationFrame(tick);
}"""


def main():
    serve()
    os.makedirs(OUT, exist_ok=True)
    url = f"http://127.0.0.1:{PORT}/launcher.html"
    fails = []
    with sync_playwright() as p:
        browser = p.chromium.launch(executable_path=EXE, args=["--no-sandbox", "--use-gl=swiftshader"])
        ctx = browser.new_context(viewport={"width": 412, "height": 892}, device_scale_factor=2,
                                  is_mobile=True, has_touch=True, locale="ko-KR")
        page = ctx.new_page()
        errors = []
        page.on("console", lambda m: errors.append("console: " + m.text) if m.type == "error" else None)
        page.on("pageerror", lambda e: errors.append("pageerror: " + str(e)))
        page.goto(url, wait_until="load")
        page.wait_for_timeout(2400)
        print("errors:", errors[:6])
        if errors:
            fails.append("콘솔 오류: " + " | ".join(errors[:4]))

        ver = page.evaluate("() => window.GrumHome.GRUM_VERSION")
        print("version:", ver)
        if ver != "1.0.9":
            fails.append("판 번호가 1.0.9 가 아님: " + str(ver))

        # ── 1) 모션 판: 시간·곡선·속성 ────────────────────────────────
        css = page.evaluate("""() => {
          const g = (sel, prop) => getComputedStyle(document.querySelector(sel)).getPropertyValue(prop);
          const pg = document.getElementById('pager');
          pg.classList.add('snap');                       // 넘기는 동안의 판
          const out = {
            pagerT: g('#pager', 'transition-property'), pagerD: g('#pager', 'transition-duration'),
            pagerE: g('#pager', 'transition-timing-function'),
            pageT: g('.page', 'transition-property'), pageD: g('.page', 'transition-duration'),
            pageF: g('.page', 'filter'),
            drawerT: g('#drawer', 'transition-property'), drawerD: g('#drawer', 'transition-duration'),
            drawerE: g('#drawer', 'transition-timing-function'), drawerPos: g('#drawer', 'position'),
            homeT: g('#home', 'transition-property'), homeD: g('#home', 'transition-duration'),
            sheetA: g('#sheet .card', 'animation-duration'),
            dimT: g('#dim', 'transition-property'),
            dotT: g('#dots .dot', 'transition-property')
          };
          pg.classList.remove('snap');
          return out;
        }""")
        for k, v in css.items():
            print(f"  {k:9s} = {v}")
        if "transform" not in css["pagerT"] or "0.48s" not in css["pagerD"]:
            fails.append("페이지 전환이 transform·480ms 가 아님: " + css["pagerT"] + " / " + css["pagerD"])
        if "cubic-bezier(0.19, 1, 0.22, 1)" not in css["pagerE"]:
            fails.append("페이지 감속 곡선이 무게감 곡선이 아님: " + css["pagerE"])
        if "filter" in css["pageT"] or css["pageF"] != "none":
            fails.append("페이지가 아직 filter 를 씀: " + css["pageT"] + " / " + css["pageF"])
        if "opacity" not in css["pageT"]:
            fails.append("페이지 깊이감(opacity) 전환이 없음: " + css["pageT"])
        if css["drawerPos"] != "fixed" or "transform" not in css["drawerT"] or "0.44s" not in css["drawerD"]:
            fails.append("서랍이 fixed·transform·440ms 가 아님: " +
                         " / ".join([css["drawerPos"], css["drawerT"], css["drawerD"]]))
        if "width" in css["drawerT"] or "left" in css["drawerT"] or "top" in css["drawerT"]:
            fails.append("서랍 전환에 레이아웃 속성이 섞임: " + css["drawerT"])
        if "transform" not in css["homeT"]:
            fails.append("홈 물러남이 transform 이 아님: " + css["homeT"])
        if css["sheetA"] != "0.36s":
            fails.append("시트 애니메이션이 360ms 가 아님: " + css["sheetA"])
        if "width" in css["dotT"]:
            fails.append("페이지 점이 아직 width 를 움직임: " + css["dotT"])

        # ── 2) 좌우 쓸기: 프레임마다 따라오고 한 장 넘어감 ───────────────
        page.evaluate(SAMPLE_JS)
        page.mouse.move(340, 420)
        page.mouse.down()
        for i in range(1, 13):
            page.mouse.move(340 - i * 15, 420)
            page.wait_for_timeout(16)
        page.screenshot(path=os.path.join(OUT, "grum109-page-mid-412.png"))
        mid = page.evaluate("() => ({\n"
                            "  t: getComputedStyle(document.getElementById('pager')).transform,\n"
                            "  filter: getComputedStyle(document.querySelectorAll('.page')[1]).filter,\n"
                            "  op: getComputedStyle(document.querySelectorAll('.page')[1]).opacity\n"
                            "})")
        print("mid-swipe:", mid)
        if "matrix" not in mid["t"]:
            fails.append("쓸어 넘기는 중 페이지 판이 움직이지 않음: " + mid["t"])
        if mid["filter"] != "none":
            fails.append("넘기는 중 filter 가 걸림(끊김 원인): " + mid["filter"])
        page.mouse.up()
        page.wait_for_timeout(700)
        page.evaluate("() => { window.__sOn = false; }")
        samples = page.evaluate("() => window.__s")
        moves = []
        for _, t in samples:
            if t and (not moves or moves[-1] != t):
                moves.append(t)
        print("frames:", len(samples), "transform changes:", len(moves), moves[:4], "...", moves[-2:])
        if len(moves) < 4:
            fails.append("쓸어 넘기는 동안 판이 프레임마다 따라오지 않음(변화 %d회)" % len(moves))
        st = page.evaluate("() => ({ i: window.GrumHome.P.i, away: document.getElementById('drawer').classList.contains('away') })")
        print("after swipe:", st)
        if st["i"] != 1:
            fails.append("왼쪽으로 쓸었는데 다음 페이지로 안 넘어감: P.i=" + str(st["i"]))
        if not st["away"]:
            fails.append("홈에서 쓸었는데 서랍이 열려 있음")

        # 태양계로 되돌리기
        page.evaluate("() => window.GrumHome.GrumHome ? 0 : window.GrumHome.backHome()")
        page.evaluate("() => window.GrumHome.setPage(0)")
        page.wait_for_timeout(620)

        # ── 3) ⬆️ 서랍 끌어올리기: 중간값 → 손 떼면 안착 ─────────────
        page.mouse.move(206, 640)
        page.mouse.down()
        for i in range(1, 9):
            page.mouse.move(206, 640 - i * 18)
            page.wait_for_timeout(16)
        mid2 = page.evaluate("""() => {
          const d = document.getElementById('drawer');
          const h = document.getElementById('home');
          return { away: d.classList.contains('away'), dragging: d.classList.contains('dragging'),
                   t: d.style.transform, home: h.style.transform, dim: document.getElementById('dim').style.opacity,
                   dimOn: document.getElementById('dim').classList.contains('on') };
        }""")
        print("drawer mid:", mid2)
        page.screenshot(path=os.path.join(OUT, "grum109-drawer-mid-412.png"))
        if mid2["away"]:
            fails.append("위로 밀었는데 서랍이 아직 숨어 있음")
        if "translate3d(0" not in mid2["t"]:
            fails.append("서랍이 transform 으로 따라오지 않음: " + mid2["t"])
        pct = page.evaluate("""() => {
          const m = new DOMMatrix(getComputedStyle(document.getElementById('drawer')).transform);
          return Math.round((m.m42 / innerHeight) * 100);
        }""")
        print("drawer offset % of screen:", pct)
        if pct >= 100 or pct <= 0:
            fails.append("손가락을 따라오는 중간 위치가 아님: %s%%" % pct)
        if not mid2["home"]:
            fails.append("서랍이 올라오는데 홈이 물러나지 않음")

        page.mouse.up()
        page.wait_for_timeout(700)
        done = page.evaluate("""() => {
          const d = document.getElementById('drawer'), h = document.getElementById('home');
          const m = new DOMMatrix(getComputedStyle(d).transform);
          return { view: window.GrumHome.S.view, y: Math.round(m.m42), homeAway: h.classList.contains('away'),
                   dragging: d.classList.contains('dragging'), away: d.classList.contains('away'),
                   apps: document.querySelectorAll('#allgrid .app').length };
        }""")
        print("drawer after release:", done)
        page.screenshot(path=os.path.join(OUT, "grum109-drawer-open-412.png"))
        if done["view"] != "drawer" or done["away"]:
            fails.append("손을 뗐는데 서랍이 열리지 않음: " + str(done))
        if abs(done["y"]) > 1:
            fails.append("서랍이 제자리(0)에 안착하지 않음: y=" + str(done["y"]))
        if done["dragging"]:
            fails.append("서랍에 dragging 클래스가 남음")
        if done["apps"] < 5:
            fails.append("서랍에 앱이 없음: " + str(done["apps"]))

        # ── 4) 닫기: 내려가서 정리되고 다시 열림 ─────────────────────
        page.evaluate("() => window.GrumHome.backHome()")
        page.wait_for_timeout(120)
        closing = page.evaluate("""() => {
          const d = document.getElementById('drawer');
          const m = new DOMMatrix(getComputedStyle(d).transform);
          return { y: Math.round(m.m42), away: d.classList.contains('away') };
        }""")
        print("closing:", closing)
        if closing["away"]:
            fails.append("닫는 중인데 서랍이 바로 사라짐(미끄러지지 않음)")
        page.wait_for_timeout(620)
        closed = page.evaluate("""() => {
          const d = document.getElementById('drawer'), h = document.getElementById('home');
          return { view: window.GrumHome.S.view, away: d.classList.contains('away'), away2: h.classList.contains('away'),
                   homeT: h.style.transform };
        }""")
        print("closed:", closed)
        if not closed["away"] or closed["away2"]:
            fails.append("닫은 뒤 정리가 안 됨: " + str(closed))
        if closed["homeT"]:
            fails.append("닫은 뒤 홈 transform 이 남음: " + closed["homeT"])

        # 다시 열기 (버튼/키보드 경로)
        page.evaluate("() => window.GrumHome.showView('drawer')")
        page.wait_for_timeout(620)
        again = page.evaluate("() => ({ view: window.GrumHome.S.view, away: document.getElementById('drawer').classList.contains('away') })")
        print("reopen:", again)
        if again["away"]:
            fails.append("다시 열리지 않음: " + str(again))
        page.evaluate("() => window.GrumHome.backHome()")
        page.wait_for_timeout(600)
        page.screenshot(path=os.path.join(OUT, "grum109-home-412.png"))

        # ── 5) 닫는 도중에 다시 열기: 튀지 않고 이어서 올라옴 ──────────
        page.evaluate("() => window.GrumHome.showView('drawer')")
        page.wait_for_timeout(620)
        page.evaluate("() => window.GrumHome.backHome()")
        page.wait_for_timeout(150)
        y1 = page.evaluate("() => Math.round(new DOMMatrixReadOnly(getComputedStyle(document.getElementById('drawer')).transform).m42)")
        page.evaluate("() => window.GrumHome.showView('drawer')")
        page.wait_for_timeout(60)
        y2 = page.evaluate("() => Math.round(new DOMMatrixReadOnly(getComputedStyle(document.getElementById('drawer')).transform).m42)")
        print("interrupt:", y1, "->", y2)
        if y2 > y1 + 60:
            fails.append("닫는 도중 다시 열 때 서랍이 아래로 튐: %s -> %s" % (y1, y2))
        page.wait_for_timeout(620)
        back = page.evaluate("() => ({ view: window.GrumHome.S.view, away: document.getElementById('drawer').classList.contains('away') })")
        if back["view"] != "drawer" or back["away"]:
            fails.append("닫다 만 서랍을 다시 열지 못함: " + str(back))
        page.evaluate("() => window.GrumHome.backHome()")
        page.wait_for_timeout(620)

        # ── 6) 설정 시트도 묵직하게 (360ms) ────────────────────────
        page.click("#setbtn")
        page.wait_for_timeout(420)
        sh = page.evaluate("""() => {
          const c = document.querySelector('#sheet .card');
          return { open: !document.getElementById('sheet').classList.contains('hidden'),
                   anim: getComputedStyle(c).animationDuration, name: getComputedStyle(c).animationName };
        }""")
        print("sheet:", sh)
        if not sh["open"] or sh["anim"] != "0.36s":
            fails.append("설정 시트 애니메이션이 아님: " + str(sh))
        page.screenshot(path=os.path.join(OUT, "grum109-sheet-412.png"))
        page.keyboard.press("Escape")
        page.wait_for_timeout(200)

        print("errors after:", errors[:6])
        if errors:
            fails.append("끝까지 콘솔 오류: " + " | ".join(errors[:4]))
        browser.close()

    print("\n" + ("실패:\n- " + "\n- ".join(fails) if fails else "모두 통과 ✅"))
    return 1 if fails else 0


if __name__ == "__main__":
    raise SystemExit(main())
