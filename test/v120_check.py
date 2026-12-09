"""구름 홈 v1.0.20 '세로 흔들림·멈춤 떨림 제거 · 하단 정밀 감속' 점검
(자바 단위 시험 + Playwright 화면)

① 🧪 자바 단위 시험 4종을 실제로 컴파일·실행해 전부 통과하는지
   - test/java/V119Test.java   (v1.0.19 회귀: 정지 잠금 0 이동·실제 이동 추종·음성 제스처 문턱·클릭 우선)
   - test/java/V118Test.java   (v1.0.18 회귀: 손바닥 중심·첫 1초 자동 맞춤·하단 떨림·🖕 다음 장·접근성 상태)
   - test/java/V117Test.java   (v1.0.17 회귀: 손인가 판정·시간 기준 평활·전환 구간·추론 크기·주 손 락)
   - test/java/V116Test.java   (v1.0.16 회귀: 스크롤 상한·가속·기울기·예측·저조도·맞춤·조그/줌·ROI)
   - test/java/HandFeelTest.java (커서 무게·도달·핀치·엄지 회귀)
② ✊ 손 탭이 웹에서 직접 눌리는지 (독 아이콘·자석 12/20px·아이콘 중심·빈 곳)
③ 🖕 다음 장(grumFlip) · 좌우 휠/휘젓기로는 안 넘어가는지
④ ⚙ 설정: v1.0.20 표기 · 하단 정밀 감속 안내 · 접근성 안내 줄 · 새 안내(정지 잠금·음성은 입력칸이 있을 때만)
⑤ 🖥 화면 회귀 (Playwright): 폰 412×892 · 패드 884×730 · 콘솔 오류 0 · 가로 넘침 0 · 스크린샷

실행: python3 -m http.server 8781 -d www &  python3 test/v119_check.py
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
    """① 순수 자바 클래스 + 시험 4종을 컴파일해 실제로 돌려요."""
    javac = os.path.join(JAVA_HOME, "bin", "javac")
    java = os.path.join(JAVA_HOME, "bin", "java")
    if not os.path.exists(javac):
        check("자바 시험: javac 있음", False, javac)
        return
    srcs = PURE + [os.path.join(ROOT, "test", "java", n) for n in ("V120Test.java", "V119Test.java", "V118Test.java", "V117Test.java", "V116Test.java", "HandFeelTest.java")]
    work = tempfile.mkdtemp(prefix="grum118-")
    try:
        cp = subprocess.run([javac, "-d", work] + srcs, capture_output=True, text=True)
        check("자바 시험 컴파일", cp.returncode == 0, (cp.stderr or cp.stdout)[-600:] if cp.returncode else "%d개 소스" % len(srcs))
        if cp.returncode != 0:
            return
        for cls, label, min_items in (("V120Test", "v1.0.20 새 장치", 45),
                                      ("V119Test", "v1.0.19 회귀", 30),
                                      ("V118Test", "v1.0.18 회귀", 45),
                                      ("V117Test", "v1.0.17 회귀", 70),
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
            check("🧪 %s (%s) 통과 · %d항목" % (cls, label, items),
                  rp.returncode == 0 and not bad and items >= min_items,
                  "; ".join(bad[:3]) if bad else "")
    finally:
        shutil.rmtree(work, ignore_errors=True)


CASES = [("v120-412", 412, 892), ("v120-pad", 884, 730)]


def run():
    os.makedirs(OUT, exist_ok=True)
    java_suites()
    with sync_playwright() as p:
        browser = p.chromium.launch(args=["--no-sandbox"], **({"executable_path": EXE} if os.path.exists(EXE) else {}))
        for name, w, h in CASES:
            ctx = browser.new_context(viewport={"width": w, "height": h}, device_scale_factor=2,
                                      is_mobile=w < 500, has_touch=True, locale="ko-KR")
            page = ctx.new_page()
            errors = []
            page.on("console", lambda m: errors.append(m.text) if m.type == "error" else None)
            page.on("pageerror", lambda e: errors.append("pageerror: " + str(e)))
            page.goto(BASE, wait_until="load")
            page.wait_for_timeout(2600)

            # ② ✊ 손 탭: 웹이 직접 눌러요 (설정 ⚙)
            tap_gear = page.evaluate("""() => {
              const b = document.querySelector('#setbtn'); const r = b.getBoundingClientRect();
              const ok = window.grumClickAt((r.left + r.width/2) / innerWidth, (r.top + r.height/2) / innerHeight);
              const open = !document.querySelector('#sheet').classList.contains('hidden');
              if (open) document.querySelector('#sheet').classList.add('hidden');
              return { ok, open };
            }""")
            check(f"[{name}] grumClickAt 이 ⚙ 설정을 직접 눌러요", tap_gear.get("ok") and tap_gear.get("open"), json.dumps(tap_gear))
            page.wait_for_timeout(300)

            # ② 독 아이콘: 중심 · 12px · 20px 빗나간 자리를 눌러도 그 아이콘이 열려요 (자석 = v1.0.19 독은 세기 1.0)
            for off in (0, 12, 20):
                dock = page.evaluate("""(off) => {
                  const el = document.querySelector('#dock .app'); if (!el) return {no: true};
                  const r = el.getBoundingClientRect(), pkg = el.dataset.pkg, label = el.getAttribute('aria-label');
                  const ok = window.grumClickAt((r.left + r.width/2) / innerWidth, (r.top + r.height/2 + off) / innerHeight);
                  const t = document.querySelector('#toast');
                  return { ok, pkg, label, toast: t ? t.textContent : '', opening: el.classList.contains('opening') };
                }""", off)
                page.wait_for_timeout(200)
                where = "중심" if off == 0 else f"{off}px 빗나간 자리"
                check(f"[{name}] 독 아이콘 손 탭 ({where} → 자석으로 그 아이콘)",
                      dock.get("ok") and (dock.get("opening") or dock.get("toast")), json.dumps(dock, ensure_ascii=False))
                page.wait_for_timeout(120)
                page.evaluate("() => { const t = document.querySelector('#toast'); if (t) t.classList.remove('on'); }")

            # ② 빈 곳은 웹이 못 누르고 폰으로 넘겨요 (false)
            empty = page.evaluate("""() => window.grumClickAt(0.02, 0.52)""")
            check(f"[{name}] 빈 바닥은 폰(접근성)으로 넘겨요", empty is False, "")

            # 🖕 다음 장
            flip = page.evaluate("""() => {
              const G = window.GrumHome; const p0 = G.P.i;
              const a = window.grumFlip(1); const p1 = G.P.i;
              const b = window.grumFlip(-1); const p2 = G.P.i;
              return { a, b, p0, p1, p2 };
            }""")
            check(f"[{name}] 🖕 grumFlip(1) 로 다음 장, (-1) 로 이전 장",
                  flip.get("a") and flip.get("b") and flip.get("p1") != flip.get("p0") and flip.get("p2") == flip.get("p0"),
                  json.dumps(flip))

            # 좌우 휠로는 페이지가 넘어가지 않아요 (민감한 넘김 제거)
            wheel = page.evaluate("""() => {
              const G = window.GrumHome; const p0 = G.P.i;
              window.dispatchEvent(new WheelEvent('wheel', { deltaX: 220, deltaY: 4, bubbles: true }));
              return { p0, p1: G.P.i };
            }""")
            page.wait_for_timeout(400)
            check(f"[{name}] 가로 휠로는 페이지가 안 넘어가요", wheel.get("p0") == wheel.get("p1"), json.dumps(wheel))

            # ④ 설정: v1.0.18 · 접근성 줄 · 새 제스처 안내
            sheet = page.evaluate("""() => {
              const b = document.querySelector('#setbtn'); if (b) b.click();
              const html = (document.querySelector('#sheet') || document.body).innerText;
              const all = (document.querySelector('#sheet') || document.body).textContent;
              const seg = document.querySelector('#calseg');
              const acc = document.querySelector('#accdesc');
              return { ver: window.GrumHome.GRUM_VERSION, verShown: html.indexOf('v1.0.20') >= 0,
                       acc: !!acc, accText: acc ? acc.textContent : '', fix: !!document.querySelector('#accfix'),
                       cal: !!seg && seg.querySelectorAll('button').length === 2,
                       palm: html.indexOf('손바닥') >= 0, pinky: html.indexOf('새끼손가락') >= 0,
                       guide: html.indexOf('양손') >= 0 && html.indexOf('조그') >= 0 && html.indexOf('🤙') >= 0,
                       still: all.indexOf('제자리에 딱 멈춰요') >= 0, focusOnly: all.indexOf('입력칸에 커서가 있을 때만') >= 0,
                       slow: all.indexOf('아래 바 근처는 절반 속도로 정밀하게') >= 0 };
            }""")
            check(f"[{name}] 설정에 v1.0.20 표기", sheet.get("ver") == "1.0.20" and sheet.get("verShown"), json.dumps(sheet.get("ver")))
            check(f"[{name}] 안내에 '손을 가만히 들면 제자리에 딱 멈춰요' · '음성은 입력칸에 커서가 있을 때만'",
                  sheet.get("still") and sheet.get("focusOnly"), "")
            check(f"[{name}] 안내에 '아래 바 근처는 절반 속도로 정밀하게' (하단 정밀 감속)", sheet.get("slow"), "")
            check(f"[{name}] ♿ 접근성 안내 줄 + 설정 열기 단추", sheet.get("acc") and sheet.get("fix") and sheet.get("accText"), sheet.get("accText"))
            check(f"[{name}] 손바닥·새끼손가락 안내 · 기존 안내(양손·조그·🤙) 유지",
                  sheet.get("palm") and sheet.get("pinky") and sheet.get("guide") and sheet.get("cal"), "")
            page.evaluate("() => { const s = document.querySelector('#sheet'); if (s) s.classList.add('hidden'); }")
            page.wait_for_timeout(400)

            # 🔒 v1.0.15 회귀
            lock = page.evaluate("""() => {
              const b = document.querySelector('#lockbtn'); if (!b) return {no: true};
              b.click(); const on = document.body.classList.contains('lockmode');
              const fl = window.grumFlip(1);                // 고정 중엔 넘어가지 않아요
              b.click(); const off = document.body.classList.contains('lockmode');
              return {on, off, fl};
            }""")
            check(f"[{name}] 🔒 화면 고정 켜기/끄기 · 고정 중 페이지 안 넘어감",
                  lock.get("on") and not lock.get("off") and lock.get("fl") is False, json.dumps(lock))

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
