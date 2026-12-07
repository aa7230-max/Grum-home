"""구름 홈 v1.0.6 화면 점검 (Playwright, 파이썬)

브라우저와 웹 서버를 이 스크립트 안에서 함께 띄워요(샌드박스에서 백그라운드 서버가 죽어서).

확인하는 것
- 폰 412×892 에서 콘솔 오류 0
- 서랍을 아래→위로 열면 앱 목록만 (검색칸에 커서/키보드 없음)
- 설정: ☄️ 운석 속도 · 🪐 행성 투명도 슬라이더, 👆 클릭 방식 단추
- 운석 개수(소수 정예)·속도, 행성 투명도 반영
- 블랙홀 소용돌이 → 블랙홀 2개 초신성(화면 흔들림)
- 🌊 중력파 링 (구름펫 톡)
- 페이지 넘김에 원근(.page.cur) 적용
- 스크린샷 → /workspace/downloads
"""
import http.server
import os
import socketserver
import threading
import sys

from playwright.sync_api import sync_playwright

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WWW = os.path.join(ROOT, "www")
OUT = os.environ.get("GRUM_SHOT_DIR", "/workspace/downloads")
PORT = int(os.environ.get("GRUM_TEST_PORT", "8793"))
EXE = os.environ.get("GRUM_CHROME", "/workspace/.cache/ms-playwright/chromium-1255/chrome-linux64/chrome")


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
        page.wait_for_timeout(2600)

        if errors:
            fails.append("콘솔 오류: " + " | ".join(errors[:4]))
        print("errors:", errors[:6])

        # 1) 홈 · 궤도
        info = page.evaluate("""() => {
          const q = s => document.querySelector(s);
          const S = window.GrumHome && window.GrumHome.S;
          return {
            boot: !!window.GRUM_BOOT_OK, apps: S ? S.apps.length : -1,
            icons: document.querySelectorAll('#home .app').length,
            dock: document.querySelectorAll('#dock .app').length,
            cur: document.querySelectorAll('.page.cur').length,
            fx: (() => { const c = document.getElementById('fx'); return !!c && c.width > 0; })(),
            meteor: (window.GrumHome && window.GrumHome.FX) ? window.GrumHome.FX.rocks.length : -1
          };
        }""")
        print("home:", info)
        if not info["boot"]:
            fails.append("boot 실패")
        if info["cur"] != 1:
            fails.append("페이지 원근(.cur) 표시 이상: " + str(info["cur"]))
        page.screenshot(path=os.path.join(OUT, "grum106-home-412.png"))

        # 2) 설정: 슬라이더·클릭 방식
        page.click("#setbtn")
        page.wait_for_timeout(420)
        page.screenshot(path=os.path.join(OUT, "grum106-settings-412.png"))
        # ☄️ 운석 속도 · 🪐 행성 투명도 · 👆 클릭 방식 줄이 보이게 올려서 찍어요
        page.evaluate("""() => {
          const card = document.querySelector('#sheet .card');
          const row = document.getElementById('meteorsld');
          if (card && row) card.scrollTop = row.closest('.row').offsetTop - 120;
        }""")
        page.wait_for_timeout(320)
        page.screenshot(path=os.path.join(OUT, "grum106-settings-meteor-412.png"))
        has = page.evaluate("""() => ({
          meteor: !!document.getElementById('meteorsld'),
          planet: !!document.getElementById('planetsld'),
          clicks: document.querySelectorAll('#clickseg button').length
        })""")
        print("settings:", has)
        if not (has["meteor"] and has["planet"] and has["clicks"] == 3):
            fails.append("설정 항목 누락: " + str(has))

        # 슬라이더를 움직여 값이 실제로 먹는지
        page.eval_on_selector("#meteorsld", "el => { el.value = '200'; el.dispatchEvent(new Event('input')); }")
        page.eval_on_selector("#planetsld", "el => { el.value = '80'; el.dispatchEvent(new Event('input')); }")
        page.wait_for_timeout(300)
        ad = page.evaluate("""() => {
          const F = window.GrumHome.FX, S = window.GrumHome.S;
          return { spd: F.spd, alpha: F.planetAlpha, s: S.meteorSpd, pa: S.planetAlpha };
        }""")
        print("after sliders:", ad)
        if abs(ad["spd"] - 2.0) > 0.01 or abs(ad["alpha"] - 0.8) > 0.01:
            fails.append("슬라이더 반영 실패: " + str(ad))
        # 기본값으로 되돌리기
        page.eval_on_selector("#meteorsld", "el => { el.value = '125'; el.dispatchEvent(new Event('input')); }")
        page.eval_on_selector("#planetsld", "el => { el.value = '55'; el.dispatchEvent(new Event('input')); }")
        page.evaluate("() => document.getElementById('sheet').classList.add('hidden')")
        page.wait_for_timeout(320)

        # 3) 서랍: 아래→위로 열면 목록만 (검색칸 focus 없음)
        page.mouse.move(210, 640)
        page.mouse.wheel(0, -160)
        page.wait_for_timeout(600)
        drawer = page.evaluate("""() => ({
          view: window.GrumHome.S.view,
          focused: (document.activeElement || {}).id || '',
          all: document.querySelectorAll('#allgrid .pa').length,
          q2: (document.getElementById('q2') || {}).value || ''
        })""")
        print("drawer:", drawer)
        if drawer["view"] != "drawer":
            fails.append("서랍이 열리지 않음")
        if drawer["focused"] != "":
            fails.append("서랍을 열자 검색칸에 커서가 감: " + drawer["focused"])
        page.screenshot(path=os.path.join(OUT, "grum106-drawer-412.png"))
        page.evaluate("() => window.GrumHome.backHome()")
        page.wait_for_timeout(420)

        # 4) 블랙홀 소용돌이 + 블랙홀 2개 초신성 + 화면 흔들림
        bh = page.evaluate("""() => {
          const P = window.GrumHome.PHY, F = window.GrumHome.FX;
          F.planets.length = 0; F.addPlanet();
          const pl = F.planets[0];
          if (pl) { pl.x = F.w * 0.30; pl.y = F.h * 0.36; pl.vx = 5; pl.vy = 3; pl.fade = 1; }
          P.hole(F.w * 0.72, F.h * 0.56, 40);
          for (let i = 0; i < 26; i++) { P.step(0.016); F.step(0.016, performance.now()); }
          return { holes: P.holes.length, planets: F.planets.length, rocks: F.rocks.length };
        }""")
        print("planet+hole:", bh)
        if bh["planets"] < 1 or bh["holes"] < 1:
            fails.append("행성·블랙홀 렌더 준비 실패: " + str(bh))
        page.wait_for_timeout(200)
        page.screenshot(path=os.path.join(OUT, "grum106-planet-hole-412.png"))

        cosmic = page.evaluate("""() => {
          const P = window.GrumHome.PHY, F = window.GrumHome.FX;
          const a = P.hole(F.w * 0.34, F.h * 0.40, 46);
          const b = P.hole(F.w * 0.36, F.h * 0.41, 46);
          P.step(0.016);
          return { holes: P.holes.length, supernovae: P.supernovae || 0, shake: F.shakeAmt };
        }""")
        print("supernova:", cosmic)
        if cosmic["supernovae"] < 1:
            fails.append("블랙홀 2개 초신성이 나가지 않음: " + str(cosmic))
        if cosmic["shake"] <= 0:
            fails.append("초신성 화면 흔들림 없음")
        page.wait_for_timeout(260)
        page.screenshot(path=os.path.join(OUT, "grum106-supernova-412.png"))
        page.wait_for_timeout(1200)

        # 5) 🌊 중력파 링 (구름펫 톡)
        gw = page.evaluate("""() => {
          const P = window.GrumHome.PHY;
          P.gwave();
          return { n: (P.gw || []).length };
        }""")
        print("gwave:", gw)
        if gw["n"] < 1:
            fails.append("중력파 링이 생기지 않음")
        page.wait_for_timeout(240)
        page.screenshot(path=os.path.join(OUT, "grum106-gwave-412.png"))

        # 6) 페이지 넘김 (원근 · .cur 이동)
        page.evaluate("() => window.GrumHome.setPage(1)")
        page.wait_for_timeout(700)
        pg = page.evaluate("""() => ({
          i: window.GrumHome.P.i,
          cur: [...document.querySelectorAll('.page')].findIndex(p => p.classList.contains('cur')),
          tf: getComputedStyle(document.getElementById('pager')).transform
        })""")
        print("page:", pg)
        if pg["i"] != 1 or pg["cur"] != 1:
            fails.append("페이지 넘김 표시 이상: " + str(pg))
        page.screenshot(path=os.path.join(OUT, "grum106-page2-412.png"))

        # 7) 검색: 앱 이름 → 실행 / '~ 검색해줘' → 구글 (구름 앱으로 넘기지 않음)
        search = page.evaluate("""() => {
          const H = window.GrumHome;
          const calls = [];
          const orig = window.open;
          window.open = (u) => { calls.push(u); return null; };
          H.handle('유튜브');
          H.handle('전력공학 공식 검색해줘');
          window.open = orig;
          return { calls };
        }""")
        print("search:", search)
        if not any("google.com/search" in (u or "") for u in search["calls"]):
            fails.append("'~ 검색해줘'가 구글 검색으로 가지 않음: " + str(search))

        if errors:
            fails.append("콘솔 오류(나중): " + " | ".join(errors[:4]))
        browser.close()

    print("\n=== 결과 ===")
    if fails:
        for f in fails:
            print("FAIL:", f)
        return 1
    print("OK — 콘솔 오류 0 · 설정·서랍·초신성·중력파·페이지·검색 확인")
    return 0


if __name__ == "__main__":
    sys.exit(main())
