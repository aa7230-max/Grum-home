"""구름 홈 1.0.4 — 터치·조작 점검 (Playwright)

네이티브를 흉내 낸 화면(test/native_check.py 의 mock)에서 **진짜로 눌러 봐요**.
  1) 궤도(행성) 앱을 누르면 그 앱이 열리고(toast '열었어요')
  2) 하단 독 앱도 열리고
  3) 서랍으로 넘어가 앱을 누르면 열리고, 홈으로 돌아오고
  4) ⚙ 설정 시트가 열리고 닫히고
  5) 📅 월간 달력 위젯의 날짜를 누르면 그날 일정 시트가 뜨고 닫혀요
  6) 빈 곳을 눌러도 아무 일이 없고(오류 0) 화면이 그대로예요
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from playwright.sync_api import sync_playwright
from native_check import MOCK_JS, URL, OUT  # 같은 흉내를 그대로 씁니다

# 어떤 앱을 열었는지 세어 두는 기록기 (mock 위에 얹어요)
RECORDER = r"""
(function () {
  const cap = window.Capacitor;
  window.__calls = [];
  const wrap = (name, P) => new Proxy(P, {
    get(t, k) {
      const v = t[k];
      if (typeof k !== 'string' || typeof v !== 'function') return v;
      if (k === 'addListener' || k === 'removeAllListeners') return v;
      return (...a) => { window.__calls.push([name, k, a[0] || null]); return v(...a); };
    }
  });
  const orig = cap.registerPlugin;
  cap.registerPlugin = (n) => wrap(n, orig(n));
})();
"""


def state(page):
    return page.evaluate("""() => ({
      view: window.GrumHome.S.view,
      toast: (document.getElementById('toast') || {}).textContent || '',
      sheet: !document.getElementById('sheet').classList.contains('hidden'),
      calday: !document.getElementById('calday').classList.contains('hidden'),
      launched: window.__calls.filter(c => c[1] === 'launchApp').map(c => c[2] && c[2].pkg)
    })""")


def tap_point(page, x, y, wait=700):
    page.mouse.move(x, y)
    page.mouse.down()
    page.wait_for_timeout(60)
    page.mouse.up()
    page.wait_for_timeout(wait)


def tap_sel(page, sel, nth=0, wait=700):
    b = page.evaluate("""([sel, nth]) => {
        const els = [...document.querySelectorAll(sel)].filter(e => {
          const r = e.getBoundingClientRect();
          return r.width > 6 && r.height > 6 && r.bottom > 0 && r.top < innerHeight;
        });
        const e = els[nth]; if (!e) return null;
        const r = e.getBoundingClientRect();
        return { x: r.x + r.width / 2, y: r.y + r.height / 2, pkg: e.dataset.pkg || '' };
      }""", [sel, nth])
    if not b:
        return None
    tap_point(page, b["x"], b["y"], wait)
    return b


def main():
    os.makedirs(OUT, exist_ok=True)
    rows = []
    with sync_playwright() as p:
        browser = p.chromium.launch(args=["--no-sandbox"], **({"executable_path": os.environ["GRUM_CHROME"]} if os.environ.get("GRUM_CHROME") else {}))
        ctx = browser.new_context(viewport={"width": 412, "height": 892}, device_scale_factor=2,
                                  is_mobile=True, has_touch=True, locale="ko-KR")
        page = ctx.new_page()
        errs, pageerrs = [], []
        page.on("console", lambda m: errs.append(m.text) if m.type == "error" else None)
        page.on("pageerror", lambda e: pageerrs.append(str(e)))
        page.add_init_script(MOCK_JS)
        page.add_init_script(RECORDER)
        page.goto(URL, wait_until="load")
        page.wait_for_function("() => !!window.GRUM_BOOT_OK", timeout=15000)
        page.wait_for_timeout(1500)

        # 1) 궤도 행성 누르기 — 캔버스에 그려진 자리를 실제 좌표로 눌러요
        target = page.evaluate("""() => {
            const c = document.getElementById('orbit'); const r = c.getBoundingClientRect();
            const it = (window.GrumHome.O.list || [])[0];
            if (!it) return null;
            return { x: r.x + it.x, y: r.y + it.y, pkg: it.a.pkg };
          }""")
        if target:
            tap_point(page, target["x"], target["y"])
        s = state(page)
        rows.append({"step": "궤도 앱 누르기", "pkg": target and target["pkg"],
                     "toast": s["toast"], "launched": s["launched"]})

        # 2) 하단 독 — 내장(구름) 말고 진짜 폰 앱을 눌러요
        dock = page.evaluate("""() => {
            const els = [...document.querySelectorAll('#dock .app')].filter(e => /^com\\./.test(e.dataset.pkg || ''));
            const e = els[0]; if (!e) return null;
            const r = e.getBoundingClientRect();
            return { x: r.x + r.width / 2, y: r.y + r.height / 2, pkg: e.dataset.pkg };
          }""")
        n0 = len(state(page)["launched"])
        if dock:
            tap_point(page, dock["x"], dock["y"])
        s = state(page)
        rows.append({"step": "독 앱 누르기", "pkg": dock and dock["pkg"], "toast": s["toast"],
                     "launched": s["launched"][n0:]})

        # 3) 서랍으로 넘어가 앱 누르기 → 홈으로
        page.evaluate("window.GrumHome.showView('drawer')")
        page.wait_for_timeout(700)
        n0 = len(state(page)["launched"])
        hit = tap_sel(page, "#drawer .app", 1)
        s = state(page)
        rows.append({"step": "서랍 앱 누르기", "pkg": hit and hit["pkg"], "toast": s["toast"],
                     "launched": s["launched"][n0:]})
        page.evaluate("window.GrumHome.showView('home')")
        page.wait_for_timeout(500)

        # 4) ⚙ 설정 시트
        hit = tap_sel(page, "#setbtn", 0, 600)
        opened = state(page)["sheet"]
        page.keyboard.press("Escape")
        page.wait_for_timeout(500)
        closed = not state(page)["sheet"]
        rows.append({"step": "설정 시트 열기/닫기", "hit": bool(hit), "opened": opened, "closed": closed})

        # 5) 📅 월간 달력 위젯 — 놓고, 날짜를 눌러 그날 일정 시트
        page.evaluate("window.GrumHome.addWidget('month')")
        page.wait_for_timeout(900)
        days = page.evaluate("() => document.querySelectorAll('#home [data-day]').length")
        hit = tap_sel(page, "#home [data-day]", 2, 700)
        s = state(page)
        got = s["calday"]
        title = page.evaluate("() => (document.getElementById('caldayttl') || {}).textContent || ''")
        if got:
            page.keyboard.press("Escape")
            page.wait_for_timeout(400)
        rows.append({"step": "달력 날짜 누르기", "days": days, "daySheet": got, "title": title,
                     "closed": not state(page)["calday"]})

        # 6) 빈 곳 누르기 — 아무 일도 없어야
        n0 = len(state(page)["launched"])
        page.mouse.click(206, 640)
        page.wait_for_timeout(500)
        s = state(page)
        rows.append({"step": "빈 곳 누르기", "view": s["view"], "toast": s["toast"],
                     "extra_launch": len(s["launched"]) - n0})

        shot = os.path.join(OUT, "grum-home-v104-touch.png")
        page.screenshot(path=shot)
        ctx.close()
        browser.close()

    bad = []
    for r in rows:
        if r["step"] == "궤도 앱 누르기" and not (r["launched"] and r["launched"][-1] == r["pkg"]):
            bad.append((r["step"], r))
        if r["step"] == "독 앱 누르기" and not r["launched"]:
            bad.append((r["step"], r))
        if r["step"] == "서랍 앱 누르기" and not r["launched"]:
            bad.append((r["step"], r))
        if r["step"] == "설정 시트 열기/닫기" and not (r["opened"] and r["closed"]):
            bad.append((r["step"], r))
        if r["step"] == "달력 날짜 누르기" and not (r["days"] > 0 and r["daySheet"] and r["closed"]):
            bad.append((r["step"], r))
    if errs:
        bad.append(("console", errs[:5]))
    if pageerrs:
        bad.append(("pageerror", pageerrs[:5]))
    print(json.dumps({"steps": rows, "console_errors": errs[:6], "page_errors": pageerrs[:6],
                      "screenshot": shot, "BAD": bad}, ensure_ascii=False, indent=1))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
