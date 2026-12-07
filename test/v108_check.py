"""구름 홈 v1.0.8 화면 점검 (Playwright, 파이썬)

확인하는 것
- 폰 412×892 에서 콘솔 오류 0
- 앱 서랍 검색: 영어 이름 앱을 한글로 쳐도 걸린다
  (유튜브→YouTube, 스포티파이→Spotify, 클로드→Claude, 캔바→Canva, 캡컷→CapCut …)
- 사전에 없는 이름도 한글 발음으로 걸린다 (티머니→모바일티머니, Sol→솔, Tmoney→티머니)
- 상단 검색: '유튜브 열어줘'·'스포티파이'·'클로드' → 그 앱 실행
- '~ 검색해줘' 는 예전처럼 구글·유튜브 검색으로 (앱 실행과 섞이지 않음)
- 스크린샷 → /workspace/downloads/grum108-ko-search-412.png
"""
import http.server
import os
import socketserver
import threading

from playwright.sync_api import sync_playwright

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WWW = os.path.join(ROOT, "www")
OUT = os.environ.get("GRUM_SHOT_DIR", "/workspace/downloads")
PORT = int(os.environ.get("GRUM_TEST_PORT", "8798"))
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
        page.wait_for_timeout(2400)
        print("errors:", errors[:6])
        if errors:
            fails.append("콘솔 오류: " + " | ".join(errors[:4]))

        # 0) 판 번호
        ver = page.evaluate("() => window.GrumHome.GRUM_VERSION")
        print("version:", ver)
        if ver != "1.0.8":
            fails.append("판 번호가 1.0.8 이 아님: " + str(ver))

        # 1) 서랍 검색: 한글 이름 → 영어 이름 앱
        page.evaluate("() => window.GrumHome.showView('drawer')")
        page.wait_for_timeout(420)

        def search(term):
            page.evaluate("""(t) => {
              const q = document.getElementById('q2');
              q.value = t; q.dispatchEvent(new Event('input'));
            }""", term)
            page.wait_for_timeout(280)
            return page.evaluate("""() => ({
              names: [...document.querySelectorAll('#allgrid .app .lb')].map(n => n.textContent),
              count: document.getElementById('appcount').textContent,
              chips: [...document.querySelectorAll('.setchips button')].map(b => b.textContent)
            })""")

        cases = [
            ("유튜브", "YouTube"), ("스포티파이", "Spotify"), ("클로드", "Claude"), ("캔바", "Canva"),
            ("캡컷", "CapCut"), ("포토룸", "Photoroom"), ("챗지피티", "ChatGPT"), ("깃허브", "GitHub"),
            ("넷플릭스", "Netflix"), ("크롬", "Chrome"), ("인스타", "Instagram"), ("지메일", "Gmail"),
            ("드라이브", "Drive"), ("구글", "Google"), ("슬랙", "Slack"), ("디스코드", "Discord"),
            ("노션", "Notion"), ("유튭", "YouTube"), ("스포티", "Spotify"), ("지피티", "ChatGPT"),
            ("깃헙", "GitHub"), ("넷플", "Netflix"), ("페북", "Facebook"), ("엑스", "X"), ("트위터", "X"),
        ]
        for ko, en in cases:
            got = search(ko)
            ok = en in got["names"]
            print(f"search {ko:6s} -> {got['names'][:4]}  {'OK' if ok else 'MISSING ' + en}")
            if not ok:
                fails.append(f"'{ko}' 검색에 {en} 이(가) 없음: {got['names'][:6]}")
            if got["names"] and got["names"][0] != en and ko in ("스포티파이", "클로드", "캔바", "캡컷"):
                fails.append(f"'{ko}' 첫 결과가 {en} 이 아님: {got['names'][:4]}")

        # 2) 사전에 없는 이름도 발음으로
        extra = [
            ("티머니", "모바일티머니"),
        ]
        for ko, en in extra:
            got = search(ko)
            ok = en in got["names"]
            print(f"phonetic {ko} -> {got['names'][:4]}  {'OK' if ok else 'MISSING ' + en}")
            if not ok:
                fails.append(f"발음 매칭 '{ko}' 에 {en} 이(가) 없음: {got['names'][:6]}")

        # 사전에도 라벨에도 없는 영어 이름: 점검용 앱을 넣어 발음 점수만 본다
        phon = page.evaluate("""() => {
          const G = window.GrumHome;
          const S = G.S;
          const before = S.apps.slice();
          S.apps = before.concat([{ pkg: 'test.tmoney', label: 'Tmoney', kind: 'app' },
                                  { pkg: 'test.sol', label: 'Sol', kind: 'app' }]);
          const hit = G.rankApps(S.apps, '티머니').map(a => a.label);
          const sol = G.rankApps(S.apps, '솔').map(a => a.label);
          const noise = G.rankApps(S.apps, '전력공학').map(a => a.label);
          S.apps = before;
          return { tmoney: hit.slice(0, 3), sol: sol.slice(0, 3), noise };
        }""")

        def _top_resolve(text):
            return page.evaluate("(t) => { const a = window.GrumHome.resolveApp(t); return a ? a.label : null; }", text)
        print("phonetic(Tmoney/Sol):", phon)
        if "Tmoney" not in phon["tmoney"]:
            fails.append("'티머니' 로 Tmoney(사전에 없는 이름)가 안 걸림: " + str(phon["tmoney"]))
        if "Sol" not in phon["sol"]:
            fails.append("'솔' 로 Sol(사전에 없는 이름)이 안 걸림: " + str(phon["sol"]))
        if phon["noise"]:
            fails.append("'전력공학' 이 엉뚱한 앱에 걸림: " + str(phon["noise"][:4]))

        # 스크린샷 (요청: 유튜브 검색 결과)
        search("유튜브")
        page.wait_for_timeout(320)
        page.screenshot(path=os.path.join(OUT, "grum108-ko-search-412.png"))

        # 3) 상단 검색: 앱 실행 · 검색 분리
        page.evaluate("() => window.GrumHome.backHome()")
        page.wait_for_timeout(260)

        def top(text):
            return page.evaluate("""(t) => {
              const G = window.GrumHome;
              const calls = [];
              const orig = window.open;
              window.open = (u) => { calls.push(u); return null; };
              G.handle(t);
              window.open = orig;
              return { toast: (document.getElementById('toast') || {}).textContent || '', calls };
            }""", text)

        def resolve(text):
            return page.evaluate("(t) => { const a = window.GrumHome.resolveApp(t); return a ? a.label : null; }", text)

        for text, en in (("유튜브", "YouTube"), ("스포티파이", "Spotify"), ("클로드", "Claude"),
                         ("캔바", "Canva"), ("캡컷", "CapCut"), ("챗지피티", "ChatGPT"),
                         ("깃허브", "GitHub"), ("넷플릭스", "Netflix"), ("포토룸", "Photoroom"),
                         ("인스타", "Instagram"), ("페북", "Facebook"), ("노션", "Notion"),
                         ("슬랙", "Slack"), ("디스코드", "Discord"), ("트위터", "X"),
                         ("지메일", "Gmail"), ("드라이브", "Drive"), ("구글", "Google")):
            got = resolve(text)
            print(f"resolve {text:10s} -> {got}")
            if got != en:
                fails.append(f"상단 검색 '{text}' 이 {en} 로 풀리지 않음: {got}")

        for text, en in (("스포티파이", "Spotify"), ("유튜브 열어줘", "YouTube"),
                         ("클로드", "Claude"), ("캔바 열어줘", "Canva"), ("캡컷", "CapCut")):
            r = top(text)
            print(f"handle {text:10s} -> toast={r['toast']!r} calls={r['calls']}")
            if en not in r["toast"]:
                fails.append(f"'{text}' 를 넣어도 {en} 이 열리지 않음: {r['toast']!r}")
            if r["calls"]:
                fails.append(f"'{text}' 가 검색으로 새어 나감: {r['calls']}")
            page.wait_for_timeout(520)

        for text, where in (("전력공학 공식 검색해줘", "google.com/search"),
                            ("유튜브에서 아이유 검색해줘", "youtube.com/results")):
            r = top(text)
            print(f"handle {text} -> calls={r['calls']}")
            if not any(where in (u or "") for u in r["calls"]):
                fails.append(f"'{text}' 가 {where} 로 가지 않음: {r['calls']}")

        # 4) 서랍을 열어 검색어를 지우면 전체가 돌아오는지
        page.evaluate("() => window.GrumHome.showView('drawer')")
        page.wait_for_timeout(260)
        cleared = search("")
        print("cleared:", cleared["count"], len(cleared["names"]))
        if len(cleared["names"]) < 40:
            fails.append("검색을 지우면 전체 앱이 돌아와야 함: " + str(len(cleared["names"])))

        # 5) 설정에 판 번호
        page.evaluate("() => window.GrumHome.backHome()")
        page.wait_for_timeout(240)
        page.click("#setbtn")
        page.wait_for_timeout(380)
        vtxt = page.evaluate("() => { const h = document.querySelector('#sheet .card h3'); return h ? h.textContent : ''; }")
        print("settings header:", vtxt)
        if "1.0.8" not in vtxt:
            fails.append("설정에 판 번호 1.0.8 이 없음: " + vtxt)

        print("errors after:", errors[:6])
        browser.close()

    print("\n" + ("실패:\n- " + "\n- ".join(fails) if fails else "모두 통과 ✅"))
    return 1 if fails else 0


if __name__ == "__main__":
    raise SystemExit(main())
