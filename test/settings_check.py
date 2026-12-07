"""구름 홈 동작 점검 — 설정 시트·앱 열기·서랍 검색 (브라우저 미리보기)
콘솔 오류 0 인지 확인하고 설정 화면 스크린샷을 남겨요.
"""
import json
import os
from playwright.sync_api import sync_playwright

BASE = os.environ.get("GRUM_TEST_URL", "http://127.0.0.1:8781/launcher.html")
OUT = "/workspace/downloads"

with sync_playwright() as p:
    b = p.chromium.launch(args=["--no-sandbox"], **({"executable_path": os.environ["GRUM_CHROME"]} if os.environ.get("GRUM_CHROME") else {}))
    ctx = b.new_context(viewport={"width": 412, "height": 892}, device_scale_factor=2,
                        is_mobile=True, has_touch=True, locale="ko-KR")
    page = ctx.new_page()
    errors = []
    page.on("console", lambda m: errors.append(m.text) if m.type == "error" else None)
    page.on("pageerror", lambda e: errors.append("pageerror: " + str(e)))
    page.goto(BASE, wait_until="load")
    page.wait_for_timeout(2200)

    # 1) 홈 설정 열기
    page.click("#setbtn")
    page.wait_for_timeout(700)
    sheet = page.evaluate("""() => ({
        open: !document.querySelector('#sheet').classList.contains('hidden'),
        clover: (document.querySelector('#cloverstate')||{}).textContent,
        update: (document.querySelector('#updesc')||{}).textContent,
        rows: document.querySelectorAll('#sheet .row').length,
        scroll: document.querySelector('#sheet .card').scrollHeight,
    })""")
    page.screenshot(path=os.path.join(OUT, "grum-home-settings-412.png"))

    # 2) 업데이트 확인 누르기 (지금이 최신이어야 함)
    page.click("#upcheck")
    page.wait_for_timeout(1500)
    after = page.evaluate("""() => ({
        update: (document.querySelector('#updesc')||{}).textContent,
        btn: (document.querySelector('#upcheck')||{}).textContent,
    })""")

    # 3) 닫고 앱 하나 눌러 보기 (미리보기 안내가 떠야 함)
    page.evaluate("document.querySelector('#sheet').classList.add('hidden')")
    page.wait_for_timeout(500)
    page.evaluate("window.GrumHome.launch(window.GrumHome.S.apps[0])")
    page.wait_for_timeout(600)
    toast = page.evaluate("() => { const t=document.querySelector('#toast'); return t ? t.textContent : ''; }")

    # 4) 서랍 검색
    page.evaluate("window.GrumHome.showView('drawer')")
    page.wait_for_timeout(600)
    page.fill("#q2", "카카오")
    page.wait_for_timeout(900)
    search = page.evaluate("() => document.querySelectorAll('#drawer .app').length")

    # 5) 구름 아이콘 = 구름 앱 열기 (브라우저에선 안내)
    page.evaluate("window.GrumHome.showView('home')")
    page.wait_for_timeout(600)
    page.evaluate("() => { const b=document.querySelector('#dock .app[data-pkg=\"grum://chat\"]'); if (b) b.click(); }")
    page.wait_for_timeout(800)
    chatToast = page.evaluate("() => { const t=document.querySelector('#toast'); return t ? t.textContent : ''; }")

    print(json.dumps({"sheet": sheet, "after_update": after, "launch_toast": toast,
                      "search_rows": search, "chat_toast": chatToast,
                      "console_errors": errors}, ensure_ascii=False, indent=1))
    b.close()
