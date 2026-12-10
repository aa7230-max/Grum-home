"""구름 홈 v1.0.21 — 🗑️ 앱 삭제가 정말 되는지 · 📦 설치/삭제 자동 반영 점검

왜 만들었나 (2026-12-10 승룡님 제보)
  · "구름 홈에서 앱 삭제해도 삭제가 안 됨"
  · "새 앱을 설치하거나 삭제해도 수동 새로고침해야만 반영됨"

① 네이티브(자바) — 실제로 고친 값이 들어갔는지 소스와 APK 매니페스트로 확인
   - AndroidManifest.xml: REQUEST_DELETE_PACKAGES 권한 · PACKAGE_ADDED/REMOVED/REPLACED/CHANGED + scheme=package 리시버
   - GrumLauncherPlugin: uninstallApp 이 startActivityForResult + @ActivityCallback, appsCheck·appsChanged 존재
   - MainActivity.onResume 이 window.grumAppsCheck 를 부름
② 화면(Playwright) — 네이티브를 흉내 내고 **새로고침을 한 번도 누르지 않은 채**
   - 앱을 깔면(appsChanged) 서랍·최신 다운 앱·검색에 저절로 뜨는지
   - 앱을 지우면(appsChanged) 목록·독·궤도에서 저절로 빠지는지
   - 삭제 확인 창에서 '삭제'를 누른 경우 → '앱을 지웠어요' · '취소'를 누른 경우 → '그대로 있어요'
   - 화면으로 돌아왔을 때(grumAppsCheck) 그사이 바뀐 앱을 잡아내는지
③ 회귀 — 폰 412×892 · 패드 884×730 · 콘솔 오류 0 · 가로 넘침 0

실행:
  python3 -m http.server 8781 -d www &
  python3 test/v121_check.py
"""
import json
import os
import subprocess
import sys
import tempfile
import shutil

from playwright.sync_api import sync_playwright

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ANDROID = os.path.join(ROOT, "android", "app", "src", "main", "java", "com", "seacat", "grumhome")
MANIFEST = os.path.join(ROOT, "android", "app", "src", "main", "AndroidManifest.xml")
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


# ──────────────────────────────────────────────────────────────
# ① 자바 소스 · 매니페스트 (실제로 고친 자리가 들어갔나)
# ──────────────────────────────────────────────────────────────
def native_sources():
    man = open(MANIFEST, encoding="utf-8").read()
    check("매니페스트: REQUEST_DELETE_PACKAGES 권한", "android.permission.REQUEST_DELETE_PACKAGES" in man)
    check("매니페스트: PackageChangeReceiver 등록 · scheme=package",
          "PackageChangeReceiver" in man and 'android:scheme="package"' in man)
    for act in ("PACKAGE_ADDED", "PACKAGE_REMOVED", "PACKAGE_REPLACED", "PACKAGE_CHANGED"):
        check("매니페스트: %s 방송 받기" % act, ("android.intent.action." + act) in man)
    check("매니페스트: 삭제 확인 창(DELETE) 조회 추가",
          'android.intent.action.DELETE' in man)

    rec = open(os.path.join(ANDROID, "PackageChangeReceiver.java"), encoding="utf-8").read()
    check("PackageChangeReceiver: 방송 → 아이콘 기억 지우기 · notePackageChange",
          "forgetIcon" in rec and "notePackageChange" in rec)

    plug = open(os.path.join(ANDROID, "GrumLauncherPlugin.java"), encoding="utf-8").read()
    check("플러그인: 삭제 창을 startActivityForResult 로 (결과를 받아요)",
          "startActivityForResult(call, i, \"uninstallFinished\")" in plug)
    check("플러그인: @ActivityCallback uninstallFinished → 진짜 지워졌는지 확인",
          "@ActivityCallback" in plug and "uninstallFinished" in plug and "isInstalled(ctx, pkg)" in plug)
    check("플러그인: 권한 없을 때 조용히 넘어가지 않고 no_permission 으로 알림",
          "REQUEST_DELETE_PACKAGES" in plug and "no_permission" in plug)
    check("플러그인: notifyListeners(\"appsChanged\") · 0.35초 모아 보내기",
          'notifyListeners("appsChanged"' in plug and "postDelayed" in plug)
    check("플러그인: appsCheck(지문 비교) · apps() 가 fp 를 돌려줌",
          "public void appsCheck" in plug and 'out.put("fp"' in plug)
    check("플러그인: isInstalled 메서드(돌아왔을 때 직접 확인)",
          "public void isInstalled" in plug)

    main = open(os.path.join(ANDROID, "MainActivity.java"), encoding="utf-8").read()
    check("MainActivity: onResume 이 window.grumAppsCheck 호출",
          "grumAppsCheck" in main)

    js = open(os.path.join(ROOT, "www", "launcher.js"), encoding="utf-8").read()
    check("launcher.js: GRUM_VERSION 1.0.21", "GRUM_VERSION = '1.0.21'" in js)
    check("launcher.js: appsChanged 듣기 · grumAppsCheck · 아이콘 기억 지우기",
          "addListener('appsChanged'" in js and "window.grumAppsCheck" in js and "function iconsDel" in js)


# ──────────────────────────────────────────────────────────────
# ② 자바 단위 시험 회귀 (손 제스처 쪽이 안 깨졌나)
# ──────────────────────────────────────────────────────────────
def java_suites():
    javac = os.path.join(JAVA_HOME, "bin", "javac")
    java = os.path.join(JAVA_HOME, "bin", "java")
    if not os.path.exists(javac):
        check("자바 시험: javac 있음", False, javac)
        return
    srcs = PURE + [os.path.join(ROOT, "test", "java", n) for n in ("V120Test.java", "V119Test.java", "V118Test.java", "HandFeelTest.java")]
    work = tempfile.mkdtemp(prefix="grum121-")
    try:
        cp = subprocess.run([javac, "-d", work] + srcs, capture_output=True, text=True)
        check("자바 시험 컴파일", cp.returncode == 0, (cp.stderr or cp.stdout)[-500:] if cp.returncode else "%d개 소스" % len(srcs))
        if cp.returncode != 0:
            return
        for cls, label, min_items in (("V120Test", "v1.0.20 손 회귀", 45), ("V119Test", "v1.0.19 손 회귀", 30),
                                      ("V118Test", "v1.0.18 손 회귀", 45), ("HandFeelTest", "커서·핀치 회귀", 100)):
            rp = subprocess.run([java, "-cp", work, "com.seacat.grumhome." + cls], capture_output=True, text=True)
            text = (rp.stdout or "") + (rp.stderr or "")
            bad = [ln for ln in text.splitlines() if "✗" in ln or "FAIL" in ln]
            items = sum(1 for ln in text.splitlines() if ln.strip().startswith("✓") or ln.strip().startswith("· OK"))
            check("🧪 %s (%s) %d항목" % (cls, label, items), rp.returncode == 0 and not bad and items >= min_items,
                  "; ".join(bad[:3]) if bad else "")
    finally:
        shutil.rmtree(work, ignore_errors=True)


# ──────────────────────────────────────────────────────────────
# ② 네이티브 흉내 — 앱 목록을 실제로 바꿔 가며 자동 반영을 확인
# ──────────────────────────────────────────────────────────────
MOCK_JS = r"""
(function () {
  const start = [
    ['com.samsung.android.dialer','전화','phone'], ['com.samsung.android.messaging','메시지','sms'],
    ['com.sec.android.app.camera','카메라','camera'], ['com.sec.android.gallery3d','갤러리','gallery'],
    ['com.kakao.talk','카카오톡','sms'], ['com.android.chrome','크롬','browser'],
    ['com.nhn.android.search','네이버','browser'], ['com.google.android.youtube','유튜브','video'],
    ['viva.republica.toss','토스','app'], ['com.coupang.mobile','쿠팡','app'],
    ['com.google.android.gm','지메일','mail'], ['com.android.settings','설정','settings'],
    ['com.android.vending','플레이스토어','store'], ['com.instagram.android','인스타그램','app'],
    ['com.spotify.music','Spotify','music'], ['com.slack','Slack','app'], ['notion.id','Notion','app']
  ].map(([pkg,label,kind], i) => ({ pkg, label, kind, installedAt: 1700000000000 + i * 1000, updatedAt: 1700000000000 + i * 1000 }));

  const G = { apps: start.slice(), listeners: [], t: 1700000100000, log: [] };
  window.__GRUM = G;
  const fp = () => G.apps.map(a => a.pkg + ':' + a.updatedAt).sort().join('|') + '#' + G.apps.length;
  window.__grumFp = fp;
  // 폰이 방송을 보낸 것과 똑같이 (PackageChangeReceiver → notifyListeners)
  window.__emit = (action, pkg) => { G.log.push(action + ':' + pkg); G.listeners.slice().forEach(cb => cb({ action, pkg, at: Date.now() })); };
  window.__install = (pkg, label, kind) => { G.apps.push({ pkg, label, kind: kind || 'app', installedAt: G.t += 1000, updatedAt: G.t }); window.__emit('android.intent.action.PACKAGE_ADDED', pkg); };
  window.__remove = (pkg, advertise) => { G.apps = G.apps.filter(a => a.pkg !== pkg); if (advertise) window.__emit('android.intent.action.PACKAGE_REMOVED', pkg); };
  window.__uninstallMode = 'remove';      // 'remove' = 지워짐 · 'cancel' = 취소

  const base = {
    apps: () => ({ apps: G.apps.slice(), fp: fp() }),
    icons: () => ({ icons: {} }),
    appsCheck: ({ fp: old }) => ({ changed: String(old) !== fp(), fp: fp() }),
    isInstalled: ({ pkg }) => ({ installed: G.apps.some(a => a.pkg === pkg) }),
    uninstallApp: ({ pkg }) => {
      if (window.__uninstallMode === 'cancel') return { pkg, removed: false };
      window.__remove(pkg, true);          // 진짜 지워지면 PACKAGE_REMOVED 방송도 와요
      return { pkg, removed: true };
    },
    launchApp: () => ({ ok: true }), openUrl: () => ({ ok: true }), search: () => ({ ok: true }),
    homeState: () => ({ default: true }), homeSettings: () => ({ ok: true }), launcherActive: () => ({ ok: true }),
    launchMode: () => ({ mode: 'home' }), openLauncher: () => ({ ok: true }), openInApp: () => ({ ok: true }),
    openClover: () => ({ ok: true }), appInstalled: () => ({ installed: true, version: '1.0.0' }),
    calendar: () => ({ events: [] }), weatherPlace: () => ({ place: '시흥', label: '맑음', temp: 3 }),
    expandNotifications: () => ({ ok: true }), appInfo: () => ({ ok: true }),
    handState: () => ({ on: false, rear: false }), handSwipe: () => ({ ok: true }),
    handTune: () => ({ flipX: false, flipY: false, speed: 1, rear: false }), handCam: () => ({ ok: true }),
    handTargets: () => ({ ok: true, n: 0 }), info: () => ({ versionCode: 21, versionName: '1.0.21' }),
    check: () => ({ versionCode: 21 }), speak: () => ({ ok: true }), stop: () => ({ ok: true }),
    listenOnce: () => ({ text: '' }),
    sync: () => ({ ok: true }), state: () => ({ list: [] }), remove: () => ({ ok: true }), pick: () => ({ id: 1 }),
    refresh: () => ({ ok: true }), diagnose: () => ({ ok: true })
  };

  function makePlugin(name) {
    return new Proxy({}, {
      get(_, k) {
        if (k === 'addListener') return (ev, cb) => { G.listeners.push(cb); return { remove: async () => {} }; };
        if (k === 'removeAllListeners') return async () => {};
        if (typeof k !== 'string') return undefined;
        return (...args) => {
          if (!base[k]) return Promise.reject(new Error('not implemented: ' + name + '.' + k));
          try { const r = base[k](...args); return (r && typeof r.then === 'function') ? r : Promise.resolve(r); }
          catch (e) { return Promise.reject(e); }
        };
      }
    });
  }
  /* 실기기 Capacitor 8 WebView 처럼 Plugins.<이름> 만 (registerPlugin 없음) */
  window.Capacitor = {
    isNativePlatform: () => true,
    getPlatform: () => 'android',
    Plugins: {
      GrumLauncher: makePlugin('GrumLauncher'), GrumOverlay: makePlugin('GrumOverlay'),
      GrumWidgets: makePlugin('GrumWidgets'), GrumUpdate: makePlugin('GrumUpdate'),
      GrumNative: makePlugin('GrumNative')
    }
  };
})();
"""

CASES = [("v121-412", 412, 892), ("v121-pad", 884, 730)]


def run():
    os.makedirs(OUT, exist_ok=True)
    native_sources()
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
            page.add_init_script(MOCK_JS)
            page.goto(BASE, wait_until="load")
            page.wait_for_function("() => !!window.GRUM_BOOT_OK", timeout=15000)
            page.wait_for_timeout(1500)

            boot = page.evaluate("() => ({ apps: window.GrumHome.S.apps.length, fp: !!window.GrumHome.S.appsFp, ver: window.GrumHome.GRUM_VERSION })")
            check(f"[{name}] 시작: 앱 {boot['apps']}개 · v{boot['ver']}", boot["apps"] >= 15 and boot["fp"] and boot["ver"] == "1.0.21", json.dumps(boot, ensure_ascii=False))

            # ── ① 새 앱을 깔면 (새로고침 안 눌러도) 저절로 들어와요 ──
            page.evaluate("() => window.__install('com.tossbank.newapp', '새로깐앱', 'app')")
            page.wait_for_timeout(1200)
            after = page.evaluate("""() => ({
              inApps: window.GrumHome.S.apps.some(a => a.pkg === 'com.tossbank.newapp'),
              inMap: window.GrumHome.S.byPkg.has('com.tossbank.newapp'),
              toast: (document.getElementById('toast') || {}).textContent || '',
              log: window.__GRUM.log.slice()
            })""")
            check(f"[{name}] 📦 새 앱 설치 → 새로고침 없이 목록에 들어와요", after["inApps"] and after["inMap"], json.dumps(after, ensure_ascii=False))
            check(f"[{name}] 📦 설치 알림이 '새 앱 … 등록했어요'로 알려 줘요", "등록했어요" in after["toast"], after["toast"])

            # 서랍(앱 전체) · 🆕 최신 다운 앱 · 검색에도 보여야 해요 (화면을 실제로 눌러 확인)
            page.evaluate("() => window.GrumHome.showView('drawer')")
            page.wait_for_timeout(700)
            drawer = page.evaluate("""() => {
              const all = [...document.querySelectorAll('#allgrid .app')].map(e => e.dataset.pkg);
              const rb = [...document.querySelectorAll('#cats button')].find(b => (b.textContent || '').indexOf('최신 다운 앱') >= 0);
              if (rb) rb.click();
              return { all, recentChip: !!rb };
            }""")
            page.wait_for_timeout(400)
            recent = page.evaluate("""() => {
              const first = document.querySelector('#allgrid .app');
              return { first: first ? first.dataset.pkg : '',
                       list: [...document.querySelectorAll('#allgrid .app')].map(e => e.dataset.pkg) };
            }""")
            page.fill("#q2", "새로깐") if page.query_selector("#q2") else None
            page.wait_for_timeout(700)
            searched = page.evaluate("() => [...document.querySelectorAll('#allgrid .app')].map(e => e.dataset.pkg)")
            page.evaluate("() => { const q = document.querySelector('#q2'); if (q) { q.value = ''; q.dispatchEvent(new Event('input', { bubbles: true })); } }")
            page.wait_for_timeout(300)
            check(f"[{name}] 📦 앱 서랍 목록에 자동으로 들어와요", "com.tossbank.newapp" in drawer["all"], len(drawer["all"]))
            check(f"[{name}] 🆕 최신 다운 앱 맨 앞에 자동으로 떠요", drawer["recentChip"] and recent["first"] == "com.tossbank.newapp",
                  json.dumps(recent, ensure_ascii=False))
            check(f"[{name}] 🔎 검색에서도 바로 찾아져요", "com.tossbank.newapp" in searched, searched[:3])
            page.evaluate("() => window.GrumHome.showView('home')")
            page.wait_for_timeout(500)

            # ── ② 앱을 지우면 (방송만 와도) 목록·독·궤도에서 저절로 빠져요 ──
            page.evaluate("""() => {
              const pkg = 'com.spotify.music';
              window.GrumHome.S.dockPin = [pkg, 'com.android.chrome']; window.GrumHome.renderDock();
              if ((window.GrumHome.S.orb || []).indexOf(pkg) < 0) window.GrumHome.toggleOrb(pkg);   // 궤도에 올려요
              window.__remove(pkg, true);       // 폰에서 지워짐 + PACKAGE_REMOVED 방송
            }""")
            page.wait_for_timeout(1400)
            gone = page.evaluate("""() => ({
              inApps: window.GrumHome.S.apps.some(a => a.pkg === 'com.spotify.music'),
              inMap: window.GrumHome.S.byPkg.has('com.spotify.music'),
              dock: (window.GrumHome.S.dockPin || []).slice(),
              orb: (window.GrumHome.S.orb || []).slice(),
              homeLeft: [...document.querySelectorAll('#home .app, #dock .app')].map(e => e.dataset.pkg).filter(p => p === 'com.spotify.music').length
            })""")
            check(f"[{name}] 🗑 앱 삭제 → 새로고침 없이 목록에서 빠져요", not gone["inApps"] and not gone["inMap"], json.dumps(gone, ensure_ascii=False))
            check(f"[{name}] 🗑 독·궤도에 박혀 있던 앱도 저절로 정리돼요",
                  "com.spotify.music" not in gone["dock"] and "com.spotify.music" not in gone["orb"] and gone["homeLeft"] == 0,
                  json.dumps(gone, ensure_ascii=False))

            # ── ③ 삭제 확인 창: '삭제'를 누른 경우 ──
            page.evaluate("() => { window.__uninstallMode = 'remove'; }")
            del1 = page.evaluate("""async () => {
              const a = window.GrumHome.S.byPkg.get('com.coupang.mobile');
              await window.GrumHome.uninstallApp(a);          // 런처 메뉴의 '🗑️ 제거하기'
              await new Promise(r => setTimeout(r, 1200));
              return { toast: (document.getElementById('toast') || {}).textContent || '',
                       inApps: window.GrumHome.S.apps.some(x => x.pkg === 'com.coupang.mobile') };
            }""")
            check(f"[{name}] 🗑 '제거하기' → 지워지고 '앱을 지웠어요'",
                  (not del1["inApps"]) and "앱을 지웠어요" in del1["toast"], json.dumps(del1, ensure_ascii=False))

            # ── ④ 삭제 확인 창에서 '취소'를 누른 경우 ──
            page.evaluate("() => { window.__uninstallMode = 'cancel'; }")
            del2 = page.evaluate("""async () => {
              const a = window.GrumHome.S.byPkg.get('com.instagram.android');
              await window.GrumHome.uninstallApp(a);
              await new Promise(r => setTimeout(r, 800));
              return { toast: (document.getElementById('toast') || {}).textContent || '',
                       inApps: window.GrumHome.S.apps.some(x => x.pkg === 'com.instagram.android') };
            }""")
            check(f"[{name}] 🗑 '취소'를 누르면 그대로 두고 알려 줘요",
                  del2["inApps"] and "그대로 있어요" in del2["toast"], json.dumps(del2, ensure_ascii=False))

            # ── ⑤ 런처로 돌아왔을 때 (방송을 놓쳤어도) 지문으로 잡아요 ──
            back = page.evaluate("""async () => {
              window.__GRUM.apps.push({ pkg: 'com.nhn.android.nmap', label: '네이버 지도', kind: 'map',
                                       installedAt: Date.now(), updatedAt: Date.now() });   // 방송 없이 바뀜(놓친 경우)
              const changed = await window.grumAppsCheck();     // MainActivity.onResume 이 부르는 길
              await new Promise(r => setTimeout(r, 1200));
              return { changed, inApps: window.GrumHome.S.apps.some(a => a.pkg === 'com.nhn.android.nmap') };
            }""")
            check(f"[{name}] 📲 돌아왔을 때(grumAppsCheck) 놓친 변경도 잡아요", back["changed"] and back["inApps"], json.dumps(back, ensure_ascii=False))

            # 바뀐 것이 없으면 조용히 넘어가요 (불필요한 새로고침 0)
            quiet = page.evaluate("() => window.grumAppsCheck()")
            check(f"[{name}] 📲 바뀐 것이 없으면 아무 일도 안 해요", quiet is False, str(quiet))

            view = page.evaluate("() => ({ overflow: document.documentElement.scrollWidth - window.innerWidth })")
            check(f"[{name}] 가로 넘침 0", view["overflow"] <= 0, view["overflow"])
            check(f"[{name}] 콘솔 오류·페이지 예외 0건", len(errors) == 0, "; ".join(errors[:3]))
            page.screenshot(path=os.path.join(OUT, name + ".png"))
            ctx.close()
        browser.close()

    ok = sum(1 for _, o, _ in results if o)
    print("\n%d/%d 통과" % (ok, len(results)))
    if ok != len(results):
        print("실패:", [n for n, o, _ in results if not o])
        sys.exit(1)


if __name__ == "__main__":
    run()
