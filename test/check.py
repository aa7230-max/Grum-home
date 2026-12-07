"""구름 홈 화면 점검 (Playwright, 파이썬)
- 폰 412×892 · 패드 884×1104 · 패드 1280×800 에서 런처가 그려지는지
- 콘솔 오류·페이지 예외가 0건인지
- 홈(태양계) 아이콘·독·시계가 보이는지, 서랍으로 넘어가는지
- 스크린샷 저장 (downloads/)
"""
import json
import os
import sys
from playwright.sync_api import sync_playwright

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BASE = os.environ.get("GRUM_TEST_URL", "http://127.0.0.1:8781/launcher.html")
OUT = os.environ.get("GRUM_SHOT_DIR", "/workspace/downloads")

CASES = [
    ("grum-home-412", 412, 892),
    ("grum-home-pad", 884, 1104),
    ("grum-home-pad-land", 1280, 800),
]


def run():
    results = []
    os.makedirs(OUT, exist_ok=True)
    with sync_playwright() as p:
        browser = p.chromium.launch(args=["--no-sandbox"], **({"executable_path": os.environ["GRUM_CHROME"]} if os.environ.get("GRUM_CHROME") else {}))
        for name, w, h in CASES:
            ctx = browser.new_context(viewport={"width": w, "height": h},
                                      device_scale_factor=2 if w < 500 else 1.5,
                                      is_mobile=w < 500, has_touch=True, locale="ko-KR")
            page = ctx.new_page()
            errors, warnings = [], []
            page.on("console", lambda m: (errors if m.type == "error" else warnings).append(m.text) if m.type in ("error", "warning") else None)
            page.on("pageerror", lambda e: errors.append("pageerror: " + str(e)))
            failed = []
            page.on("response", lambda r: failed.append(f"{r.status} {r.url}") if r.status >= 400 else None)
            page.on("requestfailed", lambda r: failed.append(f"FAILED {r.url}"))
            page.goto(BASE, wait_until="load")
            page.wait_for_timeout(2500)

            info = page.evaluate("""() => {
              const q = s => document.querySelector(s);
              const vis = el => !!el && el.getBoundingClientRect().width > 0 && el.getBoundingClientRect().height > 0;
              const home = q('#home'), dock = q('#dock');
              return {
                title: document.title,
                view: window.GrumHome && window.GrumHome.S ? window.GrumHome.S.view : null,
                apps: window.GrumHome && window.GrumHome.S ? window.GrumHome.S.apps.length : -1,
                clock: q('#h1') ? q('#h1').textContent : (q('#clock') ? q('#clock').textContent : ''),
                homeVisible: vis(home),
                dockCount: dock ? dock.querySelectorAll('.app').length : -1,
                icons: document.querySelectorAll('#home .app').length,
                orbit: document.querySelectorAll('#orbit .app, #ring .app').length,
                overflowX: document.documentElement.scrollWidth - window.innerWidth,
                bodyH: document.body.scrollHeight, winH: window.innerHeight,
              };
            }""")

            # 앱 서랍으로 넘겨 보기 (아래로 넘기기 = 페이지 전환)
            page.evaluate("window.GrumHome && window.GrumHome.showView('drawer')")
            page.wait_for_timeout(900)
            drawer = page.evaluate("""() => {
              const d = document.querySelector('#drawer');
              return { visible: !!d && !d.classList.contains('away'),
                       rows: document.querySelectorAll('#drawer .app').length };
            }""")
            page.evaluate("window.GrumHome && window.GrumHome.showView('home')")
            page.wait_for_timeout(700)

            shot = os.path.join(OUT, name + ".png")
            page.screenshot(path=shot)
            results.append({
                "case": name, "size": f"{w}x{h}", "info": info, "drawer": drawer,
                "console_errors": errors[:8], "console_warnings": warnings[:5], "bad_requests": failed[:8],
                "screenshot": shot,
            })
            ctx.close()
        browser.close()
    print(json.dumps(results, ensure_ascii=False, indent=1))
    bad = [r for r in results if r["console_errors"]]
    print("CONSOLE_ERROR_CASES", len(bad))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(run())
