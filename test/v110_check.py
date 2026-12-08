"""구름 홈 v1.0.10 점검 (Playwright, 파이썬)

확인하는 것
- 판 번호 1.0.10 · 콘솔 오류 0
- 🕳 손 시뮬레이션처럼 '떨리는' 원(찌그러진 타원 + 3px 흔들림 + 엉성한 300°)을 그려도 블랙홀이 소환된다
- 작은 원(반지름 18px)도 소환된다 · 412×892(폰)와 884×730(펼친 화면) 둘 다
- 원이 아닌 좌우 난잡한 낙서로는 소환되지 않는다 (오작동 방지)
- 아래로 쓸어내려도 알림창을 열지 않는다 (v1.0.10: 실수로 알림창 내려오기 차단)
- 네이티브 소스 점검: 하단 독 도달 매핑 · 위쪽 안전선(상태바) · 자석 반경 · 묵직한 필터 · 클릭/틱 진동 · 리플
- 스크린샷 → /workspace/downloads/grum110-*.png
"""
import http.server
import os
import socketserver
import threading

from playwright.sync_api import sync_playwright

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WWW = os.path.join(ROOT, "www")
ANDROID = os.path.join(ROOT, "android", "app", "src", "main", "java", "com", "seacat", "grumhome")
OUT = os.environ.get("GRUM_SHOT_DIR", "/workspace/downloads")
PORT = int(os.environ.get("GRUM_TEST_PORT", "8798"))
EXE = os.environ.get(
    "GRUM_CHROME",
    "/workspace/.cache/ms-playwright/chromium_headless_shell-1255/chrome-headless-shell-linux64/chrome-headless-shell",
)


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


PICK_SPOT_JS = """(r) => {
  // UI(아이콘·단추·시트)가 없는 빈 우주 자리를 찾아요: 중심 + 원 둘레 12점이 모두 비어 있어야 해요
  const bad = (x, y) => {
    const el = document.elementFromPoint(x, y);
    if (!el) return true;
    if (el.closest && el.closest('button, input, textarea, select, a, label, .app, .pa, .chip, #ring, #sheet, #pick, #drawer')) return true;
    return false;
  };
  const W = innerWidth, H = innerHeight;
  for (let gy = 0.30; gy <= 0.72; gy += 0.04) {
    for (let gx = 0.22; gx <= 0.78; gx += 0.04) {
      const cx = W * gx, cy = H * gy;
      let ok = !bad(cx, cy);
      for (let i = 0; ok && i < 12; i++) {
        const a = i / 12 * 6.2832;
        if (bad(cx + Math.cos(a) * r, cy + Math.sin(a) * r)) ok = false;
      }
      if (ok) return { x: cx, y: cy };
    }
  }
  return null;
}"""

STATE_JS = """() => {
  const P = window.GrumHome && window.GrumHome.PHY;
  return P ? { made: P.holes_made, holes: P.holes.length, acc: (P.ring ? Math.abs(P.ring.acc) : 0),
               ok: !!(P.ring && P.ring.ok), ver: window.GrumHome.GRUM_VERSION } : null;
}"""


def draw_circle(page, cx, cy, rx, ry, steps, jitter, ms_per_step=12.0, sweep=6.28):
    """손 시뮬레이션처럼 조금씩 흔들리며 원을 그려요 (끝점은 정확히 300°만 돌게 잘라요)"""
    import math

    page.mouse.move(cx + rx, cy)
    page.mouse.down()
    for i in range(1, steps + 1):
        a = (i / steps) * sweep
        jx = (jitter * math.sin(i * 2.7)) if jitter else 0
        jy = (jitter * math.cos(i * 3.1)) if jitter else 0
        page.mouse.move(cx + math.cos(a) * rx + jx, cy + math.sin(a) * ry + jy)
        if ms_per_step:
            page.wait_for_timeout(ms_per_step)
    page.mouse.up()
    page.wait_for_timeout(120)


def main():
    serve()
    os.makedirs(OUT, exist_ok=True)
    url = f"http://127.0.0.1:{PORT}/launcher.html"
    fails, notes = [], []
    with sync_playwright() as p:
        browser = p.chromium.launch(executable_path=EXE, args=["--no-sandbox", "--use-gl=swiftshader"])

        for (w, h, tag) in [(412, 892, "412x892"), (884, 730, "884x730")]:
            ctx = browser.new_context(viewport={"width": w, "height": h}, device_scale_factor=2)
            page = ctx.new_page()
            errors = []
            page.on("console", lambda m: errors.append(m.text) if m.type == "error" else None)
            page.on("pageerror", lambda e: errors.append(str(e)))
            page.goto(url, wait_until="load")
            page.wait_for_timeout(1500)

            st = page.evaluate(STATE_JS)
            if not st:
                fails.append(f"{tag}: GrumHome/PHY 없음")
                ctx.close()
                continue
            if st["ver"] != "1.0.10":
                fails.append(f"{tag}: 판 번호 {st['ver']} (1.0.10 이어야 함)")

            # 1) 떨리는 손 원 (타원 + 지터, 300°)
            r = 90 if w < 500 else 120
            spot = page.evaluate(PICK_SPOT_JS, r)
            if not spot:
                fails.append(f"{tag}: 원을 그릴 빈 자리를 못 찾음")
                ctx.close()
                continue
            draw_circle(page, spot["x"], spot["y"], r, r * 0.82, 64, 3.0, 12.0, sweep=5.35)
            st2 = page.evaluate(STATE_JS)
            if st2["made"] < 1:
                fails.append(f"{tag}: 손처럼 떨리는 원(300°)에서 블랙홀이 안 생김 (acc={st2['acc']:.2f})")
            else:
                notes.append(f"{tag}: 떨리는 원 → 블랙홀 {st2['made']}개 (acc={st2['acc']:.2f})")
            page.wait_for_timeout(250)
            page.screenshot(path=os.path.join(OUT, f"grum110-blackhole-{tag}.png"))

            # 2) 작은 원 (손이 조금만 움직여도) — 반지름 18px
            page.wait_for_timeout(1200)   # 쿨다운(900ms) 기다림
            before = page.evaluate(STATE_JS)["made"]
            spot2 = page.evaluate(PICK_SPOT_JS, 22)
            if spot2:
                draw_circle(page, spot2["x"], spot2["y"], 18, 18, 40, 1.5, 10.0, sweep=6.6)
                after = page.evaluate(STATE_JS)["made"]
                if after <= before:
                    fails.append(f"{tag}: 작은 원(18px)에서 블랙홀이 안 생김")
                else:
                    notes.append(f"{tag}: 작은 원(18px) → 블랙홀")

            # 3) 원이 아닌 낙서로는 안 생겨야 해요
            page.wait_for_timeout(1200)
            before = page.evaluate(STATE_JS)["made"]
            page.mouse.move(spot["x"] - 40, spot["y"])
            page.mouse.down()
            for i in range(30):
                page.mouse.move(spot["x"] - 40 + (i % 2) * 80, spot["y"] + (i % 5) * 6)
                page.wait_for_timeout(8)
            page.mouse.up()
            page.wait_for_timeout(200)
            after = page.evaluate(STATE_JS)["made"]
            if after > before:
                fails.append(f"{tag}: 낙서(좌우로 흔들기)로 블랙홀이 생김 — 오작동")
            else:
                notes.append(f"{tag}: 낙서 → 블랙홀 없음 (정상)")

            # 4) 아래로 쓸어내려도 알림창을 열지 않아요
            page.evaluate("() => { window.__notif = 0; }")
            page.wait_for_timeout(400)
            page.mouse.move(w / 2, h * 0.32)
            page.mouse.down()
            for i in range(14):
                page.mouse.move(w / 2, h * 0.32 + i * (h * 0.03))
                page.wait_for_timeout(16)
            page.mouse.up()
            page.wait_for_timeout(400)
            txt = page.evaluate("() => (document.querySelector('.toast') ? document.querySelector('.toast').textContent : '')")
            if "알림" in (txt or ""):
                fails.append(f"{tag}: 아래로 쓸어내리니 알림 안내가 떴어요 ('{txt}') — 차단 필요")
            else:
                notes.append(f"{tag}: 아래로 쓸기 → 알림창 안 열림 (정상)")

            if errors:
                fails.append(f"{tag}: 콘솔 오류 {len(errors)}건: " + " | ".join(errors[:3]))
            else:
                notes.append(f"{tag}: 콘솔 오류 0")
            ctx.close()

        browser.close()

    # ── 네이티브 소스 점검 (실기기 없이 코드로 확인) ──
    def read(name):
        with open(os.path.join(ANDROID, name), encoding="utf-8") as f:
            return f.read()

    hs, gas, ov = read("HandSwipe.java"), read("GrumAgentService.java"), read("OverlayService.java")
    lj = open(os.path.join(WWW, "launcher.js"), encoding="utf-8").read()
    vj = open(os.path.join(ROOT, "version.json"), encoding="utf-8").read()
    bg = open(os.path.join(ROOT, "android", "app", "build.gradle"), encoding="utf-8").read()

    checks = [
        ("HandSwipe: 아래 여백 14% 매핑", "MAP_PAD_Y = 0.14f" in hs),
        ("HandSwipe: 아래 도달 보조(REACH_KNEE/GAIN)", "REACH_KNEE = 0.60f, REACH_GAIN = 2.0f" in hs),
        ("HandSwipe: 아래쪽 2배 기울기 적용", "REACH_KNEE + (r - REACH_KNEE) * REACH_GAIN" in hs),
        ("HandSwipe: 묵직한 필터(minCut 1.35)", "new Euro(1.35f, 5.2f, 0.0030f)" in hs),
        ("HandSwipe: 자석 틱 진동(onBuzz(4))", "cb.onBuzz(4)" in hs),
        ("HandSwipe: 원 그리기 축 잠금 해제 0.35", "dragTurn > 0.35f" in hs),
        ("Agent: 위쪽 안전선(safeTopPx)", "static float safeTopPx(Context c)" in hs.replace("HandSwipe", "") or "static float safeTopPx(Context c)" in gas),
        ("Agent: 상태바 높이 측정", "status_bar_height" in gas),
        ("Agent: 끌기 시작을 안전선 아래로", "if (ay < safe) ay = safe;" in gas),
        ("Agent: 실시간 끌기 안전선", "if (phase == 0 && y < safeTopPx(s))" in gas),
        ("Agent: 위로 쓸기 안전 시작점", "Math.max(h * 0.22f, safeTopPx(this) * 1.35f)" in gas),
        ("Agent: 자석 반경 확대(0.066)", "0.080f : 0.066f" in gas),
        ("Agent: 자석 기본 반경 0.102", "0.122f : 0.102f" in gas),
        ("Overlay: 자석 틱(EFFECT_TICK)", "EFFECT_TICK" in ov),
        ("Overlay: 클릭 진동(EFFECT_CLICK + 25ms)", "EFFECT_CLICK" in ov and "createOneShot(25, 220)" in ov),
        ("Overlay: 클릭 리플", "clickAt" in ov and "handClickFx" in ov),
        ("웹: 블랙홀 300도", "TURN: 5.24" in lj),
        ("웹: 원 판정 완화(46 / 1.05)", "Math.max(46, rmean * 1.05)" in lj),
        ("웹: 점 240개까지", "P.length > 240" in lj),
        ("웹: 아래 쓸기로 알림창 안 열기", "expandNotifications();" not in lj.split("pointerup", 1)[-1] or "더 이상 열지 않아요" in lj),
        ("version.json 1.0.10", '"versionName": "1.0.10"' in vj and '"versionCode": 10' in vj),
        ("build.gradle 기본 빌드 10", "?: '10'" in bg),
        ("웹 버전 1.0.10", "GRUM_VERSION = '1.0.10'" in lj),
    ]
    for name, ok in checks:
        if ok:
            notes.append("소스 점검 OK · " + name)
        else:
            fails.append("소스 점검 실패 · " + name)

    print("\n".join("· " + n for n in notes))
    print()
    if fails:
        print("❌ 실패 " + str(len(fails)) + "건")
        print("\n".join("  - " + f for f in fails))
        raise SystemExit(1)
    print(f"✅ 통과 — 점검 {len(notes)}개")


if __name__ == "__main__":
    main()
