"""구름 홈 v1.0.7 화면 점검 (Playwright, 파이썬)

확인하는 것
- 폰 412×892 에서 콘솔 오류 0
- 서랍을 아래→위로 열면 앱 목록만 (검색칸에 커서/키보드 없음)
- 분류 줄 맨 앞에 🆕 최신 다운 앱 단추
- 누르면 최근 설치·업데이트 순(내림차순) · 시스템 기본 앱 제외 · 30개까지
- 시스템 기본 앱(전화·설정…)이 최신 목록에 없음, 구름 홈(자기 자신)은 목록에 있음
- 한 번 더 누르면 전체로 돌아옴
- 스크린샷 → /workspace/downloads/grum107-recent-apps-412.png
"""
import http.server
import json
import os
import socketserver
import threading

from playwright.sync_api import sync_playwright

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WWW = os.path.join(ROOT, "www")
OUT = os.environ.get("GRUM_SHOT_DIR", "/workspace/downloads")
PORT = int(os.environ.get("GRUM_TEST_PORT", "8797"))
EXPECT_VER = json.load(open(os.path.join(ROOT, "version.json"), encoding="utf-8"))["versionName"]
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

        print("errors:", errors[:6])
        if errors:
            fails.append("콘솔 오류: " + " | ".join(errors[:4]))

        # 0) 판 번호
        ver = page.evaluate("() => (window.GrumHome && window.GrumHome.S) ? document.documentElement.innerHTML.indexOf('1.0.8') >= 0 : false")
        print("version 1.0.8 in page:", ver)

        # 1) 서랍 열기 (아래 → 위). 검색칸에 커서가 가면 안 돼요
        page.mouse.move(210, 640)
        page.mouse.wheel(0, -160)
        page.wait_for_timeout(650)
        drawer = page.evaluate("""() => ({
          view: window.GrumHome.S.view,
          focused: (document.activeElement || {}).id || '',
          apps: document.querySelectorAll('#allgrid .app').length,
          firstCat: (document.querySelector('#cats button') || {}).textContent || '',
          cats: [...document.querySelectorAll('#cats button')].map(b => b.textContent)
        })""")
        print("drawer:", drawer)
        if drawer["view"] != "drawer":
            fails.append("서랍이 열리지 않음")
        if drawer["focused"] != "":
            fails.append("서랍을 열자 검색칸에 커서가 감: " + drawer["focused"])
        if drawer["firstCat"] != "🆕 최신 다운 앱":
            fails.append("분류 줄 맨 앞에 🆕 최신 다운 앱 단추가 없음: " + str(drawer["cats"][:3]))
        if drawer["apps"] < 5:
            fails.append("서랍 앱이 너무 적음: " + str(drawer["apps"]))
        page.screenshot(path=os.path.join(OUT, "grum107-drawer-412.png"))

        # 2) 🆕 최신 다운 앱 누르기
        page.click("#cats button.recent")
        page.wait_for_timeout(420)
        recent = page.evaluate("""() => {
          const S = window.GrumHome.S;
          const rec = a => Math.max(a.installedAt || 0, a.updatedAt || 0);
          const pool = S.apps.filter(a => !a.sys && String(a.pkg).indexOf('grum://') !== 0);
          const exp = pool.filter(a => rec(a) > 0).sort((a, b) => rec(b) - rec(a) || a.label.localeCompare(b.label)).slice(0, 30);
          const shown = [...document.querySelectorAll('#allgrid .app')].map(b => b.querySelector('.lb').textContent);
          return {
            cat: S.cat,
            count: document.getElementById('appcount').textContent,
            note: document.getElementById('wrapnote').textContent,
            focused: (document.activeElement || {}).id || '',
            shown: shown,
            exp: exp.map(a => a.label),
            groups: document.querySelectorAll('#allgrid .gh').length,
            names: shown.slice(0, 8),
            hasSysCount: S.apps.filter(a => a.sys).length,
            sysShown: S.apps.filter(a => a.sys).map(a => a.label).filter(l => shown.includes(l)).slice(0, 6),
            selfShown: shown.includes('구름 홈'),
            stamps: S.apps.filter(a => a.installedAt || a.updatedAt).length,
            appTotal: S.apps.length
          };
        }""")
        print("recent:", {k: recent[k] for k in ("cat", "count", "note", "focused", "groups", "hasSysCount", "sysShown", "selfShown", "stamps", "appTotal")})
        print("shown:", recent["shown"])
        print("exp  :", recent["exp"])
        if recent["cat"] != "@recent":
            fails.append("🆕 최신 다운 앱을 눌러도 최신 모드가 아님: " + str(recent["cat"]))
        if recent["shown"] != recent["exp"]:
            fails.append("최신순 정렬이 기대와 다름")
        if recent["groups"]:
            fails.append("최신 목록에 분류 묶음 머리(gh)가 섞임")
        if recent["sysShown"]:
            fails.append("시스템 기본 앱이 최신 목록에 나옴: " + str(recent["sysShown"]))
        if len(recent["shown"]) > 30:
            fails.append("최신 목록이 30개를 넘음: " + str(len(recent["shown"])))
        if "최신 다운" not in recent["count"]:
            fails.append("앱 수 표시에 최신 안내가 없음: " + recent["count"])
        if recent["focused"] != "":
            fails.append("🆕 단추를 누르자 검색칸에 커서가 감: " + recent["focused"])
        if recent["hasSysCount"] == 0:
            fails.append("시스템 앱 구분(sys)이 비어 있어 필터를 확인할 수 없음")
        if not recent["selfShown"]:
            fails.append("구름 홈(자기 자신)이 최신 목록에 없음")
        page.wait_for_timeout(260)
        page.screenshot(path=os.path.join(OUT, "grum107-recent-apps-412.png"))

        # 3) 한 번 더 누르면 전체로
        page.click("#cats button.recent")
        page.wait_for_timeout(360)
        back = page.evaluate("""() => ({
          cat: window.GrumHome.S.cat,
          apps: document.querySelectorAll('#allgrid .app').length,
          groups: document.querySelectorAll('#allgrid .gh').length,
          note: document.getElementById('wrapnote').textContent
        })""")
        print("back to all:", back)
        if back["cat"] != "":
            fails.append("🆕 단추를 다시 눌러도 전체로 안 돌아감: " + str(back["cat"]))
        if back["groups"] < 1:
            fails.append("전체(묶음) 목록이 분류 머리를 잃음")
        if "길게 눌러" not in back["note"]:
            fails.append("안내 문구가 원래대로 안 돌아옴: " + back["note"])

        # 3-1) 서랍에서 길게 누르기 → 🗑️ 제거하기 메뉴
        def icon_box(name):
            return page.evaluate("""(nm) => {
              const b = [...document.querySelectorAll('#allgrid .app')]
                .find(x => ((x.querySelector('.lb') || {}).textContent || '') === nm);
              if (!b) return null;
              b.scrollIntoView({ block: 'center' });
              const r = b.getBoundingClientRect();
              return { x: r.left + r.width / 2, y: r.top + r.height / 2, pkg: b.dataset.pkg };
            }""", name)

        def long_press(name, hold=520):
            pos = icon_box(name)
            if not pos:
                return None, None
            page.mouse.move(pos["x"], pos["y"])
            page.mouse.down()
            page.wait_for_timeout(hold)
            page.mouse.up()
            page.wait_for_timeout(340)
            menu = page.evaluate("""() => {
              const box = document.querySelector('.appmenu');
              if (!box) return { menu: false, items: [] };
              return { menu: true, items: [...box.querySelectorAll('button')].map(b => b.textContent) };
            }""")
            return menu, pos

        m_canva, _ = long_press("Canva")
        print("menu(Canva):", m_canva)
        if not m_canva or not m_canva["menu"]:
            fails.append("서랍에서 길게 눌러도 메뉴가 뜨지 않음")
        elif not any("제거하기" in t for t in m_canva["items"]):
            fails.append("메뉴에 🗑️ 제거하기가 없음: " + str(m_canva["items"]))
        page.screenshot(path=os.path.join(OUT, "grum107-uninstall-menu-412.png"))
        page.evaluate("""() => {
          const b = [...document.querySelectorAll('.appmenu button')].find(x => (x.textContent || '').indexOf('제거하기') >= 0);
          if (b) b.click();
        }""")
        page.wait_for_timeout(320)
        tip = page.evaluate("() => (document.getElementById('toast') || {}).textContent || ''")
        print("uninstall toast:", tip)
        if "폰 앱에서만" not in tip:
            fails.append("제거하기를 눌렀을 때 안내가 없음(브라우저): " + tip)
        page.evaluate("() => document.querySelectorAll('.appmenu').forEach(n => n.remove())")

        # 시스템 기본 앱·구름 홈 자신에게는 제거하기가 없어야 해요
        for nm in ("전화", "구름 홈"):
            m, _ = long_press(nm)
            print("menu(" + nm + "):", m)
            if not m or not m["menu"]:
                fails.append(nm + " 길게 눌러도 메뉴가 안 뜸")
            elif any("제거하기" in t for t in m["items"]):
                fails.append(nm + " 메뉴에 제거하기가 나옴 (지우면 안 되는 앱)")
            page.evaluate("() => document.querySelectorAll('.appmenu').forEach(n => n.remove())")
            page.wait_for_timeout(160)

        # 3-2) 길게 눌러 끌어 홈에 놓기 (예전 동작 그대로)
        pos = icon_box("GitHub")
        page.mouse.move(pos["x"], pos["y"])
        page.mouse.down()
        page.wait_for_timeout(480)
        page.mouse.move(pos["x"], pos["y"] - 34, steps=4)
        page.wait_for_timeout(340)
        cell = page.evaluate("""() => {
          const c = [...document.querySelectorAll('.pgrid .cell')].find(n => n.offsetParent !== null && !n.querySelector('.app'));
          if (!c) return null;
          const r = c.getBoundingClientRect();
          return { x: r.left + r.width / 2, y: r.top + r.height / 2 };
        }""")
        if not cell:
            fails.append("끌어 놓을 빈 칸을 찾지 못함")
            page.mouse.up()
        else:
            page.mouse.move(cell["x"], cell["y"], steps=8)
            page.wait_for_timeout(240)
            page.mouse.up()
            page.wait_for_timeout(520)
        dropped = page.evaluate("""() => {
          const G = window.GrumHome, p = G.P.i;
          const list = (G.S.layout && G.S.layout.map && G.S.layout.map[p]) || [];
          return { page: p, view: G.S.view, n: list.length, items: list.map(e => e.pkg || e.t) };
        }""")
        print("drag drop:", dropped)
        if dropped["n"] < 1:
            fails.append("서랍에서 끌어다 홈에 놓기가 안 됨: " + str(dropped))
        page.screenshot(path=os.path.join(OUT, "grum107-drag-home-412.png"))
        page.evaluate("() => window.GrumHome.backHome()")
        page.wait_for_timeout(300)
        page.evaluate("() => window.GrumHome.showView('drawer')")
        page.wait_for_timeout(320)

        # 3-3) ⚙️ 검색창에 설정 낱말 → 시스템 설정 바로가기 칩
        def search_q(term):
            page.evaluate("""(t) => {
              const q = document.getElementById('q2');
              q.value = t; q.dispatchEvent(new Event('input'));
            }""", term)
            page.wait_for_timeout(280)
            return page.evaluate("""() => ({
              chips: [...document.querySelectorAll('.setchips button')].map(b => b.textContent),
              apps: document.querySelectorAll('#allgrid .app').length,
              focused: (document.activeElement || {}).id || ''
            })""")

        for term, want in (("보안", "보안"), ("자동차단", "보안"), ("와이파이", "Wi-Fi"), ("블루투스", "블루투스"), ("배터리", "배터리"), ("저장공간", "저장공간")):
            got = search_q(term)
            print("search", term, "->", got)
            if not got["chips"]:
                fails.append("검색 '" + term + "' 에 설정 칩이 없음")
            elif not any(want in c for c in got["chips"]):
                fails.append("검색 '" + term + "' 결과에 '" + want + "' 칩이 없음: " + str(got["chips"]))
            if len(got["chips"]) > 4:
                fails.append("설정 칩이 4개를 넘음: " + str(got["chips"]))

        page.screenshot(path=os.path.join(OUT, "grum107-search-settings-412.png"))

        # 칩을 눌러도 오류 없이 사라져야 해요(브라우저에는 폰 플러그인이 없어 안내만 떠요)
        page.evaluate("() => { const b = document.querySelector('.setchips button'); if (b) b.click(); }")
        page.wait_for_timeout(320)
        tip = page.evaluate("() => (document.getElementById('toast') || {}).textContent || ''")
        print("chip click toast:", tip)
        page.evaluate("() => { const q = document.getElementById('q2'); q.value = ''; q.dispatchEvent(new Event('input')); }")
        page.wait_for_timeout(260)
        cleared = page.evaluate("""() => ({
          chips: document.querySelectorAll('.setchips').length,
          apps: document.querySelectorAll('#allgrid .app').length
        })""")
        print("cleared:", cleared)
        if cleared["chips"]:
            fails.append("검색을 지워도 설정 칩이 남아 있음")
        if cleared["apps"] < 5:
            fails.append("검색을 지우면 앱 목록이 돌아와야 함: " + str(cleared))

        # 4) 구름 홈(자기 자신)이 전체 목록에 있는지
        whole = page.evaluate("""() => {
          const S = window.GrumHome.S;
          const row = S.apps.find(a => a.label === '구름 홈');
          return { self: !!row, sys: row ? !!row.sys : null, stamps: row ? [row.installedAt, row.updatedAt] : null };
        }""")
        print("self in list:", whole)
        if not whole["self"]:
            fails.append("구름 홈이 앱 목록에 없음")
        elif whole["sys"]:
            fails.append("구름 홈이 시스템 앱으로 잘못 잡힘")
        elif not (whole["stamps"] and all(isinstance(v, (int, float)) and v > 0 for v in whole["stamps"])):
            fails.append("구름 홈에 설치/업데이트 시각이 없음: " + str(whole["stamps"]))

        # 5) 설정 판 번호 표시
        page.evaluate("() => window.GrumHome.backHome()")
        page.wait_for_timeout(300)
        page.click("#setbtn")
        page.wait_for_timeout(420)
        vtxt = page.evaluate("() => { const h = document.querySelector('#sheet .card h3'); return h ? h.textContent : ''; }")
        print("settings header:", vtxt)
        if EXPECT_VER not in vtxt:
            fails.append("설정에 판 번호 " + EXPECT_VER + " 이 없음: " + vtxt)
        page.evaluate("() => document.getElementById('sheet').classList.add('hidden')")
        page.wait_for_timeout(200)
        page.screenshot(path=os.path.join(OUT, "grum107-home-412.png"))

        print("errors after:", errors[:6])
        browser.close()

    print("\n" + ("실패:\n- " + "\n- ".join(fails) if fails else "모두 통과 ✅"))
    return 1 if fails else 0


if __name__ == "__main__":
    raise SystemExit(main())
