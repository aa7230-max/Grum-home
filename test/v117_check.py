"""구름 홈 v1.0.17 '소드 월드급 손 정밀화' 점검 (자바 단위 시험 + Playwright 화면)

① 🧪 자바 단위 시험 3종을 실제로 컴파일·실행해 전부 통과하는지
   - test/java/V117Test.java   (v1.0.17 새 장치: 손인가 판정·시간 기준 평활·전환 구간·추론 크기·주 손 락·손바닥 중심)
   - test/java/V116Test.java   (v1.0.16 회귀: 스크롤 상한·가속·기울기·예측·저조도·맞춤·조그/줌·ROI)
   - test/java/HandFeelTest.java (커서 무게·도달·핀치·엄지 체크포인트)
② 🖥 화면 회귀 (Playwright): 폰 412×892 · 패드 884×730
   - v1.0.16 기능 유지: 블랙홀 잔상 0(flush) · 🔒 화면 고정 · ⚙ 설정(✋ 내 손 3초 맞춤·아케이드 안내)
   - 콘솔 오류 0 · 가로 넘침 0 · 스크린샷 저장
③ 📸 스크린샷은 downloads/ 에 저장

실행: python3 -m http.server 8781 -d www &  python3 test/v117_check.py
"""
import json
import os
import shutil
import subprocess
import sys
import tempfile

from playwright.sync_api import sync_playwright

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ANDROID = os.path.join(ROOT, "android", "app", "src", "main", "java", "com", "seacat", "grumhome")
BASE = os.environ.get("GRUM_TEST_URL", "http://127.0.0.1:8781/launcher.html")
OUT = os.environ.get("GRUM_SHOT_DIR", "/workspace/downloads")
JAVA_HOME = os.environ.get("JAVA_HOME") or "/workspace/.buildtools/jdk"
EXE = os.environ.get(
    "GRUM_CHROME",
    "/workspace/.cache/ms-playwright/chromium_headless_shell-1255/chrome-headless-shell-linux64/chrome-headless-shell",
)
for _lib in ("/workspace/work/browser-libs", "/workspace/work/pwlibs"):
    if os.path.isdir(_lib):
        os.environ["LD_LIBRARY_PATH"] = _lib + ":" + os.environ.get("LD_LIBRARY_PATH", "")

results = []
PURE = []
for name in sorted(os.listdir(ANDROID)):
    if not name.endswith(".java"):
        continue
    text = open(os.path.join(ANDROID, name), encoding="utf-8").read()
    if text.startswith("package") and "import android" not in text and "import org.json" not in text:
        PURE.append(os.path.join(ANDROID, name))


def check(name, ok, detail=""):
    results.append((name, bool(ok), detail))
    print(("  OK   " if ok else "  BAD  ") + name + ((" — " + str(detail)) if detail else ""))


def java_suites():
    """① 순수 자바 클래스 + 시험 3종을 컴파일해 실제로 돌려요."""
    javac = os.path.join(JAVA_HOME, "bin", "javac")
    java = os.path.join(JAVA_HOME, "bin", "java")
    if not os.path.exists(javac):
        check("자바 시험: javac 있음", False, javac)
        return
    srcs = PURE + [os.path.join(ROOT, "test", "java", n) for n in ("V117Test.java", "V116Test.java", "HandFeelTest.java")]
    work = tempfile.mkdtemp(prefix="grum117-")
    try:
        cp = subprocess.run([javac, "-d", work] + srcs, capture_output=True, text=True)
        check("자바 시험 컴파일", cp.returncode == 0, (cp.stderr or cp.stdout)[-600:] if cp.returncode else "%d개 소스" % len(srcs))
        if cp.returncode != 0:
            return
        for cls, label, min_items in (("V117Test", "v1.0.17 새 장치", 70),
                                      ("V116Test", "v1.0.16 회귀", 90),
                                      ("HandFeelTest", "커서·핀치 회귀", 100)):
            rp = subprocess.run([java, "-cp", work, "com.seacat.grumhome." + cls], capture_output=True, text=True)
            text = (rp.stdout or "") + (rp.stderr or "")
            bad = [ln for ln in text.splitlines() if "✗" in ln or "FAIL" in ln]
            items = 0
            for ln in text.splitlines():
                s2 = ln.strip()
                if s2.startswith("✓") or s2.startswith("· OK"):
                    items += 1
            check("🧪 %s (%s) 통과 · %d항목" % (cls, label, items), rp.returncode == 0 and not bad,
                  "; ".join(bad[:3]) if bad else "")
    finally:
        shutil.rmtree(work, ignore_errors=True)


CASES = [("v117-412", 412, 892), ("v117-pad", 884, 730)]


def run():
    os.makedirs(OUT, exist_ok=True)
    java_suites()
    with sync_playwright() as p:
        browser = p.chromium.launch(args=["--no-sandbox"], **( {"executable_path": EXE} if os.path.exists(EXE) else {}))
        for name, w, h in CASES:
            ctx = browser.new_context(viewport={"width": w, "height": h}, device_scale_factor=2,
                                      is_mobile=w < 500, has_touch=True, locale="ko-KR")
            page = ctx.new_page()
            errors = []
            page.on("console", lambda m: errors.append(m.text) if m.type == "error" else None)
            page.on("pageerror", lambda e: errors.append("pageerror: " + str(e)))
            page.goto(BASE, wait_until="load")
            page.wait_for_timeout(2400)

            # 🕳 v1.0.16 회귀: 블랙홀·공전 입자를 한 번에 비울 수 있어야 해요 (잔상 0)
            phy = page.evaluate("""() => {
              const G = window.GrumHome; if (!G || !G.PHY) return {err: 'no PHY'};
              const P = G.PHY;
              const spawned = (P.hole(200, 320, 32), P.dust.length);
              P.flush();
              return { spawned, dust: P.dust.length, holes: P.holes.length };
            }""")
            check(f"[{name}] 블랙홀 잔상 0 (flush 뒤 입자·블랙홀 0)",
                  phy.get("dust") == 0 and phy.get("holes") == 0 and phy.get("spawned", 0) > 0, json.dumps(phy, ensure_ascii=False))

            # 🔒 v1.0.15 회귀: 화면 고정 단추
            lock = page.evaluate("""() => {
              const b = document.querySelector('#lockbtn'); if (!b) return {no: true};
              b.click(); const on = document.body.classList.contains('lockmode');
              b.click(); const off = document.body.classList.contains('lockmode');
              return {on, off};
            }""")
            check(f"[{name}] 🔒 화면 고정 켜기/끄기", lock.get("on") and not lock.get("off"), json.dumps(lock))

            # ⚙ 설정: 손 맞춤·손 제스처 안내가 그대로 있어야 해요
            sheet = page.evaluate("""() => {
              const b = document.querySelector('#setbtn'); if (b) b.click();
              const seg = document.querySelector('#calseg');
              const html = (document.querySelector('#sheet') || document.body).innerText;
              const btns = seg ? [...seg.querySelectorAll('button')].map(x => x.textContent.trim()) : [];
              return { cal: !!seg, btns, guide: html.indexOf('양손') >= 0 && html.indexOf('조그') >= 0 && html.indexOf('🤙') >= 0,
                       arcade: html.indexOf('아케이드') >= 0 || html.indexOf('핑퐁') >= 0, hand: html.indexOf('손') >= 0 };
            }""")
            check(f"[{name}] ⚙ 설정에 「✋ 내 손 3초 맞춤」 유지", sheet.get("cal") and len(sheet.get("btns", [])) == 2,
                  json.dumps(sheet, ensure_ascii=False))
            check(f"[{name}] 손 제스처 안내(양손·조그·🤙) 유지", sheet.get("guide"), "")
            page.evaluate("() => { const s = document.querySelector('#sheet'); if (s) s.classList.add('hidden'); }")
            page.wait_for_timeout(500)

            view = page.evaluate("""() => ({ overflow: document.documentElement.scrollWidth - window.innerWidth,
                                            view: window.GrumHome && window.GrumHome.S ? window.GrumHome.S.view : null,
                                            ver: window.GrumHome && window.GrumHome.GRUM_VERSION })""")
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
