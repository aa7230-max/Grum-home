"""구름 홈 v1.0.15 점검 — 🔒 화면 고정(놀이 잠금) · 🏓 우주 아케이드 · 🔢 타격 숫자 · ☄️ 속도 슬라이더 확장

확인하는 것
① 🔒 화면 고정 (Playwright, 412×892 · 884×730)
   - 상단 🔒 단추로 켜면 body.lockmode · 🔓 로 바뀌고 점수판이 뜬다
   - 좌우로 끌어도 페이지가 안 넘어가고, 위로 쓸어도 서랍이 안 열린다
   - 홈 아이콘 클릭이 막힌다 (클릭 이벤트가 아이콘까지 가지 않아요)
   - ⚙ 설정 시트는 열린다 / 🔓 를 다시 누르면 즉시 풀리고 페이지 넘김·서랍이 살아난다
② 🏓 아케이드
   - 가만히 두면 점수가 저절로 오르지 않는다 (내가 친 운석만 점수)
   - 패들이 내려오는 운석을 위로 받아친다 (+10)
   - 표적(소행성)을 맞히면 점수·콤보, 두 번 맞히면 깨진다
   - 블랙홀에 넣으면 GOAL 점수
③ ☄️ 속도 슬라이더: 최대 3.5 (×2.8) · 체감 배율 11배 이상 · 최고 속도 상한 300px/s 이상 · 라벨
④ 소스 점검: 판 번호 1.0.15 · 잠금 배선(포인터·키보드·휠·클릭 차단) · 아케이드 배선
⑤ 스크린샷 → /workspace/downloads/grum115-*.png
"""
import os
import re

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WWW = os.path.join(ROOT, "www")
ANDROID = os.path.join(ROOT, "android", "app", "src", "main", "java", "com", "seacat", "grumhome")
OUT = os.environ.get("GRUM_SHOT_DIR", "/workspace/downloads")
EXE = os.environ.get(
    "GRUM_CHROME",
    "/workspace/.cache/ms-playwright/chromium_headless_shell-1255/chrome-headless-shell-linux64/chrome-headless-shell",
)
for _lib in ("/workspace/work/browser-libs", "/workspace/work/pwlibs"):
    if os.path.isdir(_lib):
        os.environ["LD_LIBRARY_PATH"] = _lib + ":" + os.environ.get("LD_LIBRARY_PATH", "")

PROBE = """() => {
  const A = window.GrumHome.ARC, F = window.GrumHome.FX, P = window.GrumHome.PH;
  const el = document.getElementById('arcade');
  return {
    ver: window.GrumHome.GRUM_VERSION,
    lock: window.GrumHome.LOCK.on,
    cls: document.body.classList.contains('lockmode'),
    ltxt: document.getElementById('lockbtn').textContent,
    lbox: (() => { const r = document.getElementById('lockbtn').getBoundingClientRect(); return [Math.round(r.width), Math.round(r.height)]; })(),
    arc: el ? getComputedStyle(el).display : 'none',
    arcText: el ? el.textContent.replace(/\\s+/g, ' ').trim() : '',
    ping: A.ping, hole: A.hole, combo: A.combo, hits: A.hits, goals: A.goals, breaks: A.breaks,
    targets: A.targets.length,
    pad: [Math.round(A.pad.x), Math.round(A.pad.y), A.pad.w],
    padActive: A.active(),
    pops: A.pops.map(p => p.txt),
    page: window.GrumHome.P.i, view: window.GrumHome.S.view,
    drawerAway: document.getElementById('drawer').classList.contains('away'),
    rocks: F.rocks.length
  };
}"""

SWIPE = """([x0, y, dx, dy, n]) => {
  const r = document.getElementById('stage').getBoundingClientRect();
  return {x: r.x + r.width / 2, y: r.y + r.height / 2, w: r.width, h: r.height};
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
    port = int(os.environ.get("GRUM_TEST_PORT", "8815"))
    httpd = socketserver.ThreadingTCPServer(("127.0.0.1", port), H)
    httpd.daemon_threads = True
    threading.Thread(target=httpd.serve_forever, daemon=True).start()
    url = f"http://127.0.0.1:{port}/launcher.html"
    os.makedirs(OUT, exist_ok=True)

    def drag(page, x0, y0, dx, dy, steps=9, hold=18):
        page.mouse.move(x0, y0)
        page.mouse.down()
        for k in range(1, steps + 1):
            page.mouse.move(x0 + dx * k / steps, y0 + dy * k / steps)
            page.wait_for_timeout(hold)
        page.mouse.up()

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
            page.wait_for_timeout(1600)
            page.evaluate("() => window.GrumHome.setPage(1, true)")
            page.wait_for_timeout(250)
            box = page.evaluate("() => { const r = document.getElementById('stage').getBoundingClientRect();"
                                " return {x: r.x + r.width/2, y: r.y + r.height/2, w: r.width, h: r.height, top: r.y}; }")

            # ── ① 화면 고정 켜기 ──
            page.click("#lockbtn")
            page.wait_for_timeout(320)
            s = page.evaluate(PROBE)
            (notes if s["ver"] == "1.0.15" else fails).append(f"화면 {tag}: 판 번호 {s['ver']}")
            if s["lock"] and s["cls"] and s["ltxt"] == "🔓":
                notes.append(f"화면 {tag}: 🔒 → 🔓 · lockmode 켜짐")
            else:
                fails.append(f"{tag}: 고정이 안 켜졌어요 ({s['lock']}·{s['cls']}·{s['ltxt']})")
            if s["arc"] == "flex" and "🏓" in s["arcText"] and "🕳" in s["arcText"]:
                notes.append(f"화면 {tag}: 점수판 표시 「{s['arcText']}」")
            else:
                fails.append(f"{tag}: 점수판이 안 떠요 ({s['arc']} · {s['arcText']})")
            if s["lbox"][0] <= 30 and s["lbox"][1] <= 30:
                notes.append(f"화면 {tag}: 🔒 단추 {s['lbox'][0]}×{s['lbox'][1]}px (아주 작게)")
            else:
                fails.append(f"{tag}: 🔒 단추가 커요 {s['lbox']}")
            if s["targets"] >= 3:
                notes.append(f"화면 {tag}: 위쪽 표적 {s['targets']}개 · 패들 {s['pad'][1]}px 자리")
            else:
                fails.append(f"{tag}: 표적이 없어요 ({s['targets']})")

            page.screenshot(path=os.path.join(OUT, f"grum115-lock-{tag}.png"))

            # ── ①-1 좌우 넘김·위로 쓸기 잠금 ──
            drag(page, box["x"] + box["w"] * 0.25, box["y"], -box["w"] * 0.45, 0)
            page.wait_for_timeout(620)
            s = page.evaluate(PROBE)
            (notes if s["page"] == 1 else fails).append(
                ("화면 %s: 고정 중 좌우 끌기 → 페이지 그대로(%d)" % (tag, s["page"])) if s["page"] == 1
                else f"{tag}: 고정 중인데 페이지가 넘어갔어요 ({s['page']})")
            drag(page, box["x"], box["y"] + box["h"] * 0.30, 0, -box["h"] * 0.55)
            page.wait_for_timeout(620)
            s = page.evaluate(PROBE)
            (notes if s["view"] == "home" and s["drawerAway"] else fails).append(
                ("화면 %s: 고정 중 위로 쓸기 → 서랍 안 열림" % tag) if s["view"] == "home"
                else f"{tag}: 고정 중인데 서랍이 열렸어요 ({s['view']})")

            # ── ①-2 홈 아이콘 클릭 차단 (클릭이 아이콘까지 가지 않아요) ──
            r = page.evaluate("""() => {
              window.__appClicked = 0;
              const a = document.querySelector('#home .app');
              if (!a) return null;
              a.addEventListener('click', () => { window.__appClicked++; });
              const b = a.getBoundingClientRect();
              return {x: b.x + b.width / 2, y: b.y + b.height / 2};
            }""")
            if r:
                page.mouse.move(r["x"], r["y"])
                page.mouse.down()
                page.wait_for_timeout(70)
                page.mouse.up()
                page.wait_for_timeout(320)
                clicked = page.evaluate("() => window.__appClicked")
                (notes if clicked == 0 else fails).append(
                    ("화면 %s: 고정 중 아이콘 클릭 차단" % tag) if clicked == 0
                    else f"{tag}: 고정 중인데 아이콘이 눌렸어요")

            # ── ①-3 ⚙ 설정은 열려요 ──
            page.evaluate("() => document.getElementById('setbtn').click()")
            page.wait_for_timeout(260)
            opened = page.evaluate("() => !document.getElementById('sheet').classList.contains('hidden')")
            page.evaluate("() => document.getElementById('sheet').classList.add('hidden')")
            (notes if opened else fails).append(("화면 %s: 고정 중에도 ⚙ 설정 열림" % tag) if opened
                                                else f"{tag}: 고정 중 ⚙ 가 안 열려요")

            # ── ② 아케이드: 가만히 두면 점수가 안 올라요 (내가 친 운석만 점수) ──
            page.mouse.move(w / 2, h * 0.12)      # 손을 위로 (패들이 잠들 자리)
            page.wait_for_timeout(3300)           # 마지막 손길 +3초 → 패들 쉼
            page.evaluate("""() => {
              window.GrumHome.FX.rocks.forEach(r => { r.live = 0; });
              window.GrumHome.ARC.ping = 0; window.GrumHome.ARC.hole = 0; window.GrumHome.ARC.paint();
            }""")
            page.wait_for_timeout(120)
            base = page.evaluate("() => ({p: window.GrumHome.ARC.ping, h: window.GrumHome.ARC.hole, a: window.GrumHome.ARC.active()})")
            page.wait_for_timeout(2500)
            s = page.evaluate(PROBE)
            if s["ping"] == base["p"] and s["hole"] == base["h"] and not base["a"]:
                notes.append(f"화면 {tag}: 가만히 2.5초 → 점수 그대로 (저절로 안 올라요)")
            else:
                fails.append(f"{tag}: 가만히 있어도 점수가 올라요 (🏓{base['p']}→{s['ping']} · 패들 active {base['a']})")

            # ── ②-1 패들이 운석을 받아쳐요 ──
            page.mouse.move(w / 2, h * 0.55)
            page.mouse.down()
            page.wait_for_timeout(120)
            page.evaluate("""() => {
              const A = window.GrumHome.ARC, F = window.GrumHome.FX;
              A.pad.x = A.pad.tx = window.innerWidth / 2; A.pad.vx = 0;
              if (!F.rocks.length) F.addRock(true);
              const rk = F.rocks[0];
              rk.x = A.pad.x; rk.y = A.pad.y - 26; rk.vx = 0; rk.vy = 260; rk.dead = false; rk.live = 0;
              window.__padY = A.pad.y;
            }""")
            page.wait_for_timeout(420)
            s = page.evaluate(PROBE)
            page.mouse.up()
            if s["ping"] >= 10 and s["hits"] >= 1:
                notes.append(f"화면 {tag}: 패들 받아치기 → 🏓 {s['ping']} · 숫자 {s['pops'][:2]}")
            else:
                fails.append(f"{tag}: 패들이 운석을 못 받아쳤어요 (🏓{s['ping']}·hits {s['hits']})")

            # ── ②-2 표적 맞히기 → 깨지기 ──
            before = page.evaluate("() => window.GrumHome.ARC.ping")
            for _ in range(3):
                page.evaluate("""() => {
                  const A = window.GrumHome.ARC, F = window.GrumHome.FX;
                  const tg = A.targets.find(t => !t.dead);
                  if (!tg) return;
                  if (!F.rocks.length) F.addRock(true);
                  const rk = F.rocks[0];
                  rk.x = tg.x; rk.y = tg.y + tg.r + 8; rk.vx = 0; rk.vy = -340; rk.dead = false;
                  rk.live = performance.now(); tg.hitT = 0;
                }""")
                page.wait_for_timeout(260)
            s = page.evaluate(PROBE)
            if s["breaks"] >= 1 and s["ping"] > before:
                notes.append(f"화면 {tag}: 표적 파괴 {s['breaks']}개 · 🏓 {s['ping']} · 콤보 ×{s['combo']}")
            else:
                fails.append(f"{tag}: 표적이 안 깨져요 (breaks {s['breaks']} · 🏓{s['ping']})")

            # ── ②-3 블랙홀 골인 ──
            page.evaluate("""() => {
              const A = window.GrumHome.ARC, F = window.GrumHome.FX, H = window.GrumHome.PHY;
              H.holes.length = 0;
              const gh = H.hole(window.innerWidth / 2, window.innerHeight * 0.46, 30);
              gh.goal = true; gh.life = 9;
              if (!F.rocks.length) F.addRock(true);
              const rk = F.rocks[0];
              rk.x = gh.x; rk.y = gh.y - 4; rk.vx = 0; rk.vy = 0; rk.dead = false; rk.live = performance.now();
            }""")
            page.wait_for_timeout(420)
            s = page.evaluate(PROBE)
            if s["goals"] >= 1 and s["hole"] >= 50:
                notes.append(f"화면 {tag}: 🕳️ 골인 {s['goals']}회 · 🕳 {s['hole']} · 숫자 {s['pops'][:2]}")
            else:
                fails.append(f"{tag}: 골인이 안 됐어요 (goals {s['goals']} · 🕳{s['hole']})")
            page.screenshot(path=os.path.join(OUT, f"grum115-play-{tag}.png"))

            # ── ①-4 고정 풀기 → 바로 원래 런처 ──
            page.evaluate("() => document.getElementById('lockbtn').click()")
            page.wait_for_timeout(320)
            s = page.evaluate(PROBE)
            okun = (not s["lock"]) and (not s["cls"]) and s["ltxt"] == "🔒" and s["targets"] == 0 and s["arc"] == "none"
            (notes if okun else fails).append(("화면 %s: 🔓 → 🔒 · 아케이드 정리 완료" % tag) if okun
                                              else f"{tag}: 풀기가 덜 됐어요 ({s['lock']}·{s['arc']}·표적 {s['targets']})")
            page.evaluate("() => window.GrumHome.setPage(1, true)")
            page.wait_for_timeout(260)
            s = page.evaluate(PROBE)
            for _try in range(3):
                drag(page, box["x"] + box["w"] * 0.25, box["y"], -box["w"] * 0.40, 0)
                page.wait_for_timeout(700)
                s = page.evaluate(PROBE)
                if s["page"] == 2:
                    break
                page.evaluate("() => window.GrumHome.setPage(1, true)")
                page.wait_for_timeout(260)
            (notes if s["page"] == 2 else fails).append(("화면 %s: 풀린 뒤 좌우 넘김 정상(%d→2)" % (tag, s["page"]))
                                                       if s["page"] == 2 else f"{tag}: 풀린 뒤에도 안 넘어가요 ({s['page']})")
            for _try in range(3):
                drag(page, box["x"], box["y"] + box["h"] * 0.34, 0, -box["h"] * 0.52)
                page.wait_for_timeout(780)
                s = page.evaluate(PROBE)
                if s["view"] == "drawer":
                    break
                page.evaluate("() => window.GrumHome.backHome()")
                page.wait_for_timeout(200)
            (notes if s["view"] == "drawer" else fails).append(("화면 %s: 풀린 뒤 서랍 정상" % tag)
                                                              if s["view"] == "drawer" else f"{tag}: 풀린 뒤 서랍이 안 열려요")
            page.evaluate("() => window.GrumHome.backHome()")
            page.wait_for_timeout(200)

            # ── ③ 속도 슬라이더 (고정이 풀렸으니 상한이 슬라이더를 따라요) ──
            page.evaluate("() => { document.getElementById('setbtn').click(); }")
            page.wait_for_timeout(200)
            sp = page.evaluate("""() => {
              const F = window.GrumHome.FX, out = {};
              F.setSpeed(1.25); out.base = {k: F.spdK(), vmax: F.vmax()};
              F.setSpeed(2.0); out.mid = {k: F.spdK(), vmax: F.vmax()};
              F.setSpeed(3.5); out.max = {k: F.spdK(), vmax: F.vmax()};
              const rk = F.rocks[0] || F.addRock(true);
              F.setSpeed(1.25); const slow = Math.hypot(rk.vx, rk.vy);
              F.setSpeed(3.5); const fast = Math.hypot(rk.vx, rk.vy);
              out.jump = slow > 0.2 ? fast / slow : 0;
              out.label = document.getElementById('meteorn').textContent;
              out.spd = F.spd;
              return out;
            }""")
            if sp["max"]["k"] > 10 and 300 < sp["max"]["vmax"] < 400:
                notes.append("화면 %s: 속도 최대 ×2.8 → 운석 체감 %.1f배 · 상한 %.0fpx/s (기본 %.0f)"
                             % (tag, sp["max"]["k"], sp["max"]["vmax"], sp["base"]["vmax"]))
            else:
                fails.append(f"{tag}: 속도 상한이 안 늘었어요 {sp['max']}")
            if sp["jump"] >= 5:
                notes.append(f"화면 {tag}: 슬라이더 1.25→3.5 로 올리면 떠 있던 운석이 {sp['jump']:.1f}배 빨라져요")
            else:
                fails.append(f"{tag}: 슬라이더를 올려도 떠 있는 운석이 안 빨라져요 ({sp['jump']:.2f}배)")
            if sp["label"].strip() == "×2.8":
                notes.append(f"화면 {tag}: 슬라이더 옆 체감 배율 「{sp['label']}」")
            else:
                fails.append(f"{tag}: 배율 라벨이 이상해요 「{sp['label']}」")
            page.screenshot(path=os.path.join(OUT, f"grum115-speed-{tag}.png"))
            page.evaluate("() => { document.getElementById('sheet').classList.add('hidden'); window.GrumHome.FX.setSpeed(1.25); }")
            page.wait_for_timeout(150)

            if errors:
                fails.append(f"{tag}: 콘솔 오류 {len(errors)}건: " + " | ".join(errors[:3]))
            else:
                notes.append(f"화면 {tag}: 콘솔 오류 0")
            ctx.close()
        browser.close()
    return httpd


def main():
    notes, fails = [], []
    lj = open(os.path.join(WWW, "launcher.js"), encoding="utf-8").read()
    lh = open(os.path.join(WWW, "launcher.html"), encoding="utf-8").read()
    vj = open(os.path.join(ROOT, "version.json"), encoding="utf-8").read()
    bg = open(os.path.join(ROOT, "android", "app", "build.gradle"), encoding="utf-8").read()

    def grab(pat, default=None):
        m = re.search(pat, lj)
        return float(m.group(1)) if m else default

    # ③ 속도 공식 수치 (코드에서 읽어 계산)
    vmax_k = grab(r"return 55 \* Math\.pow\(Math\.max\(\.3, this\.spd \|\| 1\) / 1\.25, ([0-9.]+)\);")
    spd_k = grab(r"spdK\(v\) \{ return Math\.pow\(Math\.max\(\.3, v == null \? \(this\.spd \|\| 1\) : v\) / 1\.25, ([0-9.]+)\); \},")
    if vmax_k and spd_k:
        cap = 55 * (3.5 / 1.25) ** vmax_k
        feel = (3.5 / 1.25) ** spd_k
        ok = cap > 300 and feel > 10 and (1.25 / 1.25) ** spd_k == 1
        (notes if ok else fails).append(
            ("소스 점검 OK · " if ok else "소스 점검 실패 · ")
            + "속도 공식: 최대 상한 %.0fpx/s (기본 55) · 체감 %.1f배 · 기본 1.0" % (cap, feel))
    else:
        fails.append("속도 공식 상수를 못 읽었어요 (vmax %s · spdK %s)" % (vmax_k, spd_k))

    checks = [
        # ① 🔒 화면 고정
        ("HTML: 상단 작은 🔒 단추 + 점수판", 'id="lockbtn"' in lh and 'id="arcade"' in lh and "🏓" in lh and "🕳" in lh),
        ("CSS: 고정 중 홈 전체 pointer-events none · 🔒·⚙ 만 auto",
         "body.lockmode #home { pointer-events: none; }" in lh
         and "body.lockmode #lockbtn, body.lockmode #setbtn { pointer-events: auto; }" in lh),
        ("CSS: 점수판은 상단 바 아래 작은 반투명 알약", "#arcade { display: none; position: fixed; z-index: 9;" in lh),
        ("JS: LOCK 상태 · lockToggle · bindLock", "const LOCK = { on: false };" in lj and "function lockToggle(on)" in lj
         and "function bindLock()" in lj and "await step('bindLock', bindLock);" in lj),
        ("JS: 페이지 넘기기 손짓 잠금(bindPager)", lj.count("if (LOCK.on) return;") >= 1
         and "if (LOCK.on) { st = null; return; }" in lj),
        ("JS: 서랍 열기 잠금(showView)", "if (v === 'drawer' && LOCK.on) return;" in lj),
        ("JS: 키보드·휠 화면 전환 잠금", "if (LOCK.on) return;               // 🔒 화면 고정 중엔 키보드로도" in lj
         and "if (S.view !== 'home' || DR.on || LOCK.on) return;" in lj),
        ("JS: 클릭 차단(🔒·⚙ 밖)", "if (LOCK.on) {" in lj and "t.closest('#lockbtn')" in lj and "t.closest('#sheet')" in lj),
        # ② 🏓 아케이드
        ("JS: 패들(손가락 따라오기 · 받아치기)", "aim(x) { if (this.on && isFinite(x))" in lj
         and "rk.vy = -sp * (0.90 + 0.12 * Math.abs(off));" in lj),
        ("JS: 가만히 두면 안 받아쳐요(패들 active 3초)", "active() { return !!(this.pad.down || (performance.now() - (this.pad.last || 0) < 3000)); }" in lj),
        ("JS: 내가 친 운석만 점수(live 9초)", "live(rk) {\n      if (!rk || !rk.live) return false;\n      return (performance.now() - rk.live) < 9000;" in lj),
        ("JS: 위쪽 표적(소행성) · 두 번 맞히면 파괴", "spawnTargets()" in lj and "hitTarget(tg, x, y)" in lj
         and "if (tg.hp > 0) {" in lj and "tg.dead = true; this.breaks++;" in lj),
        ("JS: 블랙홀 골인 GOAL", "goal(h, rk)" in lj and "this.addPts('hole', 50" in lj),
        ("JS: 고정 중 운석이 터지지 않고 튕겨요", "if (rel > (LOCK.on ? 460 : 24)) {" in lj),
        ("JS: 고정 중에만 아케이드(끄면 정리)", "this.targets.length = 0;" in lj and "PHY.holes.filter(h => !h.goal)" in lj),
        # 🔢 타격 숫자
        ("JS: 아주 작은 타격 숫자 + 가는 링", "this.pop(x, y, (goal ? 'GOAL +' : '+') + pts" in lj
         and "g.font = '600 ' + p.size + 'px" in lj and "this.ring(x, y," in lj),
        ("JS: 행성·손 타격에도 숫자(내가 친 것만 점수)", "ARC.dmg(x, y - pl.r * .3, 10, !!byPlayer)" in lj
         and "ARC.dmg(px, py - rk.r, 10, true)" in lj and "if (this.on) { if (scored) this.addPts" in lj),
        ("HTML: 속도 슬라이더 50~350 · 배율 라벨", 'id="meteorsld" min="50" max="350"' in lh and 'id="meteorn"' in lh),
        ("JS: 속도 클램프 0.5~3.5", "Math.max(0.5, Math.min(3.5, Number(S.opt.meteor) || 1.25))" in lj
         and "Math.max(0.5, Math.min(3.5, (+ms.value || 125) / 100))" in lj),
        # ④ 판 번호
        ("version.json 1.0.15", '"versionName": "1.0.15"' in vj and '"versionCode": 15' in vj),
        ("build.gradle 기본 빌드 15", "?: '15'" in bg),
        ("웹 버전 1.0.15", "GRUM_VERSION = '1.0.15'" in lj),
    ]
    for name, ok in checks:
        (notes if ok else fails).append(("소스 점검 OK · " if ok else "소스 점검 실패 · ") + name)

    httpd = None
    try:
        httpd = web_check(notes, fails)
    except Exception as e:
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
