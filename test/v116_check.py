"""구름 홈 v1.0.16 점검 (Playwright, 파이썬)

- 🕳 블랙홀 잔상 0: 블랙홀이 사라진 뒤 공전 입자(dust)가 0이고, FX 캔버스에 주황·청록 입자가 안 남는지
  (블랙홀이 도는 동안 입자 수도 예전 78 + 150 상한에서 대폭 줄었는지)
- 🧹 잠금 해제·FX 끄기에서 PHY.flush 가 실제로 비우는지
- ✋ 내 손 3초 맞춤 단추가 ⚙ 설정에 있는지
- 🤏 손 제스처 안내에 새 동작(양손 확대·조그·🤙)이 들어갔는지
- 콘솔 오류·페이지 예외 0건 · 가로 넘침 0 · 스크린샷 저장

실행: python3 test/v116_check.py  (기본 http://127.0.0.1:8781/launcher.html, `python3 -m http.server 8781 -d www`)
"""
import json
import os
import sys
from playwright.sync_api import sync_playwright

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BASE = os.environ.get("GRUM_TEST_URL", "http://127.0.0.1:8781/launcher.html")
OUT = os.environ.get("GRUM_SHOT_DIR", "/workspace/downloads")

CASES = [("v116-412", 412, 892), ("v116-pad", 884, 730)]

results = []


def check(name, ok, detail=""):
    results.append((name, bool(ok), detail))
    print(("  OK   " if ok else "  BAD  ") + name + ((" — " + str(detail)) if detail else ""))


def run():
    os.makedirs(OUT, exist_ok=True)
    with sync_playwright() as p:
        browser = p.chromium.launch(args=["--no-sandbox"],
                                   **({"executable_path": os.environ["GRUM_CHROME"]} if os.environ.get("GRUM_CHROME") else {}))
        for name, w, h in CASES:
            ctx = browser.new_context(viewport={"width": w, "height": h}, device_scale_factor=2,
                                      is_mobile=w < 500, has_touch=True, locale="ko-KR")
            page = ctx.new_page()
            errors = []
            page.on("console", lambda m: errors.append(m.text) if m.type == "error" else None)
            page.on("pageerror", lambda e: errors.append("pageerror: " + str(e)))
            page.goto(BASE, wait_until="load")
            page.wait_for_timeout(2200)

            # ── 🕳 블랙홀: 소환 → 즉시 비우기 → 캔버스에 아무 입자도 남지 않아야 ──
            info = page.evaluate("""() => {
              const G = window.GrumHome; if (!G || !G.PHY) return {err:'no PHY'};
              const P = G.PHY;
              const h = P.hole(200, 320, 32);
              const spawned = P.dust.length;
              P.flush();
              return { spawned, dust: P.dust.length, holes: P.holes.length, hasFlush: typeof P.flush === 'function', hasClear: typeof G.FX.clear === 'function' };
            }""")
            check(f"[{name}] 블랙홀이 만드는 공전 입자가 예전(78)의 1/3 이하", 0 < info.get("spawned", 99) <= 26,
                  "spawn " + str(info.get("spawned")))
            check(f"[{name}] PHY.flush() 가 공전 입자·블랙홀을 즉시 비움",
                  info.get("dust") == 0 and info.get("holes") == 0 and info.get("hasFlush"), json.dumps(info, ensure_ascii=False))

            # ── 자연 소멸: 5초 뒤 블랙홀·입자가 모두 0, 캔버스에 따뜻한 입자 픽셀 0 ──
            base = page.evaluate("""() => {
              const G = window.GrumHome; G.FX.setEnabled(true);
              return 0;
            }""")
            # 블랙홀 자리 둘레(가로 240·세로 240 논리px)의 '주황 입자' 픽셀을 블랙홀 전후로 비교해요
            page.wait_for_timeout(300)
            # 배경 별빛·행성(따뜻한 색)은 빼고 '블랙홀 입자'만 보기 위해, 잠깐 행성·운석·불꽃을 비우고 잰다
            before_warm = page.evaluate("""() => new Promise(res => {
              const G = window.GrumHome, F = G.FX;
              F.rocks.length = 0; F.planets.length = 0; F.sparks.length = 0; F.streaks.length = 0; F.flashes.length = 0;
              requestAnimationFrame(() => requestAnimationFrame(() => {
                const cv = document.getElementById('fx'), g = cv.getContext('2d');
                const k = cv.width / window.innerWidth;
                const d = g.getImageData(Math.round(80 * k), Math.round(200 * k), Math.round(240 * k), Math.round(240 * k)).data;
                let warm = 0;
                for (let i = 0; i < d.length; i += 4) if (d[i + 3] > 40 && d[i] > 120 && d[i] > d[i + 2] + 55) warm++;
                res(warm);
              }));
            })""")
            page.evaluate("""() => {
              const G = window.GrumHome; G.PHY.flush(); G.PHY.hole(200, 320, 30);
            }""")
            page.wait_for_timeout(5600)
            after = page.evaluate("""() => new Promise(res => {
              const G = window.GrumHome, P = G.PHY, F = G.FX;
              F.rocks.length = 0; F.planets.length = 0; F.sparks.length = 0; F.streaks.length = 0; F.flashes.length = 0;
              requestAnimationFrame(() => requestAnimationFrame(() => {
                const cv = document.getElementById('fx'), g = cv.getContext('2d');
                const k = cv.width / window.innerWidth;
                const d = g.getImageData(Math.round(80 * k), Math.round(200 * k), Math.round(240 * k), Math.round(240 * k)).data;
                let warm = 0;
                for (let i = 0; i < d.length; i += 4) if (d[i + 3] > 40 && d[i] > 120 && d[i] > d[i + 2] + 55) warm++;
                res({ holes: P.holes.length, dust: P.dust.length, warm });
              }));
            })""")
            check(f"[{name}] 블랙홀이 소멸하면 공전 입자 0 (잔상 없음)",
                  after["holes"] == 0 and after["dust"] == 0, json.dumps({k: after[k] for k in ("holes", "dust")}))
            check(f"[{name}] 소멸 뒤 블랙홀 둘레에 주황 입자 픽셀이 늘지 않음 (잔상 0)",
                  after["warm"] <= before_warm + 30, "전 " + str(before_warm) + " → 후 " + str(after["warm"]))

            # ── 잠금 해제에서도 즉시 비움 (lockToggle(false)) ──
            bools = page.evaluate("""() => {
              const G = window.GrumHome;
              const b = document.querySelector('#lockbtn');
              if (!b) return {no: true};
              b.click();                       // 잠금 켜기
              G.PHY.hole(200, 320, 30);
              const before = G.PHY.dust.length;
              b.click();                       // 잠금 끄기 → flush
              return { before, dust: G.PHY.dust.length, holes: G.PHY.holes.length, lock: document.body.classList.contains('lockmode') };
            }""")
            check(f"[{name}] 🔒 해제 순간 블랙홀·입자 즉시 0",
                  (not bools.get("no")) and bools.get("before", 0) > 0 and bools.get("dust") == 0 and bools.get("holes") == 0,
                  json.dumps(bools, ensure_ascii=False))

            # ── ⚙ 설정: ✋ 내 손 3초 맞춤 + 새 제스처 안내 ──
            sheet = page.evaluate("""() => {
              const b = document.querySelector('#setbtn'); if (b) b.click();
              const seg = document.querySelector('#calseg');
              const html = (document.querySelector('#sheet') || document.body).innerText;
              const btns = seg ? [...seg.querySelectorAll('button')].map(x => x.textContent.trim()) : [];
              return { cal: !!seg, btns, guide: html.indexOf('양손') >= 0 && html.indexOf('조그') >= 0 && html.indexOf('🤙') >= 0 };
            }""")
            check(f"[{name}] ⚙ 설정에 「✋ 내 손 3초 맞춤」 단추가 있어요", sheet.get("cal") and len(sheet.get("btns", [])) == 2,
                  json.dumps(sheet, ensure_ascii=False))
            check(f"[{name}] 손 제스처 안내에 양손 확대·조그·🤙 음성이 들어 있어요", sheet.get("guide"), "")

            # ── 레이아웃·콘솔 ──
            view = page.evaluate("""() => ({ overflow: document.documentElement.scrollWidth - window.innerWidth,
                                            view: window.GrumHome && window.GrumHome.S ? window.GrumHome.S.view : null })""")
            check(f"[{name}] 가로 넘침 0", view["overflow"] <= 0, view["overflow"])
            check(f"[{name}] 콘솔 오류·페이지 예외 0건", len(errors) == 0, "; ".join(errors[:3]))
            page.screenshot(path=os.path.join(OUT, name + ".png"))
            ctx.close()
        browser.close()

    bad = [r for r in results if not r[1]]
    print("\n" + ("✅ 통과 %d항목" % len(results) if not bad else "❌ 실패 %d / %d" % (len(bad), len(results))))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(run())
