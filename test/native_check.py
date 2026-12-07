"""구름 홈 1.0.4 — 실기기(네이티브) 흉내 점검

앱(Capacitor)이 여는 www/index.html 을 그대로 열고, window.Capacitor 를 진짜처럼 흉내 내요.
  1) native   : 플러그인이 모두 정상 응답 → 별·성운·독·페이지 점·홈이 다 그려지고 콘솔 오류 0
  2) hostile  : 앱 목록·위젯·손 제스처가 throw/reject → 그래도 화면은 그려져야 함
  3) bind-fail: 초기화 한 단계(bindSheet)가 예외를 던져도 나머지가 살아야 함
"""
import json
import os
import sys
from playwright.sync_api import sync_playwright

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
URL = "file://" + os.path.join(ROOT, "www", "index.html")
OUT = os.environ.get("GRUM_SHOT_DIR", "/workspace/downloads")
MOCK_JS = r"""
(function () {
  const APPS = [
    ['com.samsung.android.dialer','전화','phone'], ['com.samsung.android.messaging','메시지','sms'],
    ['com.sec.android.app.camera','카메라','camera'], ['com.sec.android.gallery3d','갤러리','gallery'],
    ['com.kakao.talk','카카오톡','sms'], ['com.android.chrome','크롬','browser'],
    ['com.nhn.android.search','네이버','browser'], ['com.nhn.android.nmap','네이버 지도','map'],
    ['com.google.android.youtube','유튜브','video'], ['com.google.android.apps.youtube.music','유튜브 뮤직','music'],
    ['com.netflix.mediaclient','넷플릭스','video'], ['viva.republica.toss','토스','app'],
    ['com.coupang.mobile','쿠팡','app'], ['com.towneers.www','당근','app'], ['com.baemin.order','배달의민족','app'],
    ['com.google.android.gm','지메일','mail'], ['com.google.android.calendar','캘린더','calendar'],
    ['com.sec.android.app.clockpackage','시계','clock'], ['com.sec.android.app.popupcalculator','계산기','calc'],
    ['com.android.settings','설정','settings'], ['com.android.vending','플레이스토어','store'],
    ['com.instagram.android','인스타그램','app'], ['com.spotify.music','Spotify','music'],
    ['com.slack','Slack','app'], ['notion.id','Notion','app'], ['com.github.android','GitHub','app']
  ].map(([pkg, label, kind]) => ({ pkg, label, kind }));

  const base = {
    apps: () => ({ apps: APPS }),
    icons: () => ({}),
    launchApp: () => ({ ok: true }),
    openUrl: () => ({ ok: true }),
    search: () => ({ ok: true }),
    homeState: () => ({ default: true }),
    homeSettings: () => ({ ok: true }),
    launcherActive: () => ({ ok: true }),
    launchMode: () => ({ mode: 'home' }),
    openLauncher: () => ({ ok: true }),
    openInApp: () => ({ ok: true }),
    openClover: () => ({ ok: true }),
    appInstalled: () => ({ installed: true, version: '1.0.0' }),
    calendar: () => ({ events: [] }),
    weatherPlace: () => ({ place: '시흥', label: '맑음', temp: 3 }),
    expandNotifications: () => ({ ok: true }),
    appInfo: () => ({ ok: true }),
    // GrumLauncherPlugin.java 에 없는 메서드(notifCounts)는 일부러 빼요 — 실기기와 같게
    sync: () => ({ ok: true }),
    state: () => ({ list: [] }),
    remove: () => ({ ok: true }),
    pick: () => ({ id: 1 }),
    refresh: () => ({ ok: true }),
    diagnose: () => ({ ok: true }),
    handState: () => ({ on: false, rear: false }),
    handSwipe: () => ({ ok: true }),
    handTune: () => ({ flipX: false, flipY: false, speed: 1, rear: false }),
    handCam: () => ({ ok: true }),
    handTargets: () => ({ ok: true, n: 0 }),
    info: () => ({ versionCode: 6, versionName: '1.0.6' }),
    check: () => ({ versionCode: 6 }),
    speak: () => ({ ok: true }),
    stop: () => ({ ok: true }),
    listenOnce: () => ({ text: '' })
  };

  const MODE = window.__GRUM_MOCK_MODE || 'native';
  function impl(name) {
    const rows = Object.assign({}, base);
    if (MODE === 'hostile') {
      if (name === 'GrumLauncher') {
        rows.apps = () => { throw new Error('apps 폭발'); };
        rows.homeState = () => Promise.reject(new Error('homeState 거절'));
      }
      if (name === 'GrumWidgets') rows.addListener = () => { throw new Error('위젯 리스너 폭발'); };
      if (name === 'GrumOverlay') rows.handTune = () => { throw new Error('손 조정 폭발'); };
    }
    return rows;
  }
  function makePlugin(name) {
    const rows = impl(name);
    return new Proxy({}, {
      get(_, k) {
        if (k === 'addListener') {
          if (rows.addListener) return (...a) => rows.addListener(...a);
          return () => ({ remove: async () => {} });
        }
        if (k === 'removeAllListeners') return async () => {};
        if (typeof k !== 'string') return undefined;
        return (...args) => {
          if (!rows[k]) return Promise.reject(new Error('not implemented: ' + name + '.' + k));
          try {
            const r = rows[k](...args);
            return (r && typeof r.then === 'function') ? r : Promise.resolve(r);
          } catch (e) { return Promise.reject(e); }
        };
      }
    });
  }
  /* 실기기 Capacitor 8 Android WebView 의 native-bridge.js 와 똑같은 모양:
     registerPlugin · isPluginAvailable 은 **아예 없고** Plugins.<이름> 만 있어요. */
  if (MODE === 'bridge') {
    window.Capacitor = {
      isNativePlatform: () => true,
      getPlatform: () => 'android',
      Plugins: {
        GrumLauncher: makePlugin('GrumLauncher'),
        GrumOverlay: makePlugin('GrumOverlay'),
        GrumWidgets: makePlugin('GrumWidgets'),
        GrumUpdate: makePlugin('GrumUpdate'),
        GrumNative: makePlugin('GrumNative')
      }
    };
    return;
  }
  window.Capacitor = {
    isNativePlatform: () => true,
    getPlatform: () => 'android',
    isPluginAvailable: () => true,
    registerPlugin: (name) => {
      if (MODE === 'register-throw' && name === 'GrumLauncher') throw new Error('플러그인 연결 폭발');
      return makePlugin(name);
    }
  };
})();
"""


def check(page):
    return page.evaluate("""() => {
      const q = s => document.querySelector(s);
      const vis = el => !!el && el.getBoundingClientRect().width > 0 && el.getBoundingClientRect().height > 0;
      const painted = id => {
        const c = document.getElementById(id);
        if (!c || !c.width || !c.height) return 0;
        try {
          const g = c.getContext('2d');
          const d = g.getImageData(0, 0, c.width, c.height).data;
          let n = 0;
          for (let i = 3; i < d.length; i += 4 * 97) if (d[i] > 8) n++;
          return n;
        } catch (e) { return -2; }   // 다른 출처 그림이 그려져 읽기만 막힌 경우 = 그려졌다는 뜻
      };
      return {
        url: location.href,
        bootOk: !!window.GRUM_BOOT_OK,
        hasGrumHome: !!window.GrumHome,
        view: window.GrumHome ? window.GrumHome.S.view : null,
        apps: window.GrumHome ? window.GrumHome.S.apps.length : -1,
        starsVisible: vis(q('#stars')), starsPainted: painted('stars'),
        nebulaVisible: vis(q('#nebula')), nebulaPainted: painted('nebula'),
        orbitPainted: painted('orbit'),
        dots: q('#dots') ? q('#dots').children.length : -1,
        dockApps: q('#dock') ? q('#dock').querySelectorAll('.app').length : -1,
        homeApps: q('#home') ? q('#home').querySelectorAll('.app').length : -1,
        emptyNote: !!q('.pempty'),
        booterr: q('#booterr') ? q('#booterr').textContent : '',
        toast: q('#toast') ? q('#toast').textContent : ''
      };
    }""")


def run_case(browser, name, w=412, h=892, mode="native", break_bind=False):
    ctx = browser.new_context(viewport={"width": w, "height": h}, device_scale_factor=2,
                              is_mobile=w < 500, has_touch=True, locale="ko-KR")
    page = ctx.new_page()
    errs, warns, pageerrs = [], [], []
    page.on("console", lambda m: (errs if m.type == "error" else warns).append(m.text) if m.type in ("error", "warning") else None)
    page.on("pageerror", lambda e: pageerrs.append(str(e)))
    page.add_init_script("window.__GRUM_MOCK_MODE = " + json.dumps(mode) + ";\n" + MOCK_JS)
    if break_bind:
        page.add_init_script("""
          (() => {
            const orig = Document.prototype.getElementById;
            let once = true;
            Document.prototype.getElementById = function (id) {
              if (once && id === 'setbtn') { once = false; throw new Error('bindSheet 폭발(일부러)'); }
              return orig.call(this, id);
            };
          })();
        """)
    page.goto(URL, wait_until="load")
    page.wait_for_timeout(3000)
    info = check(page)
    shot = os.path.join(OUT, "grum-home-v104-" + name + ".png")
    page.screenshot(path=shot)
    ctx.close()
    return {"case": name, "size": f"{w}x{h}", "mode": mode, "info": info,
            "console_errors": errs[:10], "console_warnings": warns[:6],
            "page_errors": pageerrs[:10], "screenshot": shot}


def run_bridge(browser, w=412, h=892):
    """실기기 native-bridge.js 모양(registerPlugin 없음 · Plugins 만)에서 설정 화면·앱 수·터치·달력 확인."""
    ctx = browser.new_context(viewport={"width": w, "height": h}, device_scale_factor=2,
                              is_mobile=w < 500, has_touch=True, locale="ko-KR")
    page = ctx.new_page()
    errs, pageerrs = [], []
    page.on("console", lambda m: errs.append(m.text) if m.type == "error" else None)
    page.on("pageerror", lambda e: pageerrs.append(str(e)))
    page.add_init_script("window.__GRUM_MOCK_MODE = 'bridge';")
    page.add_init_script(MOCK_JS)
    page.route("**/version.json*", lambda r: r.fulfill(
        status=200, content_type="application/json",
        body=json.dumps({"versionCode": 6, "versionName": "1.0.6",
                         "apk": "https://github.com/aa7230-max/Grum-home/releases/latest/download/grum-home.apk"})))
    page.goto(URL, wait_until="load")
    page.wait_for_function("() => !!window.GRUM_BOOT_OK", timeout=15000)
    page.wait_for_timeout(1500)

    apps = page.evaluate("() => window.GrumHome.S.apps.length")

    # ⚙ 설정 시트 — 구름 앱 연결 · 앱 목록 · 지금 판
    page.click("#setbtn")
    page.wait_for_timeout(900)
    page.click("#upcheck")
    page.wait_for_timeout(1200)
    sheet = page.evaluate("""() => ({
        open: !document.querySelector('#sheet').classList.contains('hidden'),
        clover: (document.querySelector('#cloverstate')||{}).textContent || '',
        update: (document.querySelector('#updesc')||{}).textContent || '',
        appdesc: (document.querySelector('#appdesc')||{}).textContent || '',
        upbtn: (document.querySelector('#upcheck')||{}).textContent || ''
      })""")
    page.screenshot(path=os.path.join(OUT, "grum-home-v105-bridge-settings.png"))
    page.keyboard.press("Escape")
    page.wait_for_timeout(500)

    # 👆 하단 독 앱을 실제로 눌러 열기
    dock = page.evaluate("""() => {
        const e = [...document.querySelectorAll('#dock .app')].find(x => /^com\\./.test(x.dataset.pkg || ''));
        if (!e) return null;
        const r = e.getBoundingClientRect();
        return { x: r.x + r.width / 2, y: r.y + r.height / 2, pkg: e.dataset.pkg };
      }""")
    if dock:
        page.mouse.move(dock["x"], dock["y"]); page.mouse.down(); page.wait_for_timeout(60); page.mouse.up()
        page.wait_for_timeout(800)
    toast = page.evaluate("() => (document.getElementById('toast') || {}).textContent || ''")

    # 📅 월간 달력 위젯 → 날짜 누르면 그날 일정 시트
    page.evaluate("window.GrumHome.addWidget('month')")
    page.wait_for_timeout(900)
    days = page.evaluate("() => document.querySelectorAll('#home [data-day]').length")
    cell = page.evaluate("""() => {
        const e = [...document.querySelectorAll('#home [data-day]')][2];
        if (!e) return null;
        const r = e.getBoundingClientRect();
        return { x: r.x + r.width / 2, y: r.y + r.height / 2, day: e.dataset.day };
      }""")
    if cell:
        page.mouse.move(cell["x"], cell["y"]); page.mouse.down(); page.wait_for_timeout(60); page.mouse.up()
        page.wait_for_timeout(800)
    cal = page.evaluate("""() => ({
        open: !document.getElementById('calday').classList.contains('hidden'),
        title: (document.getElementById('caldayttl')||{}).textContent || ''
      })""")
    page.screenshot(path=os.path.join(OUT, "grum-home-v105-bridge-home.png"))
    ctx.close()
    return {"case": "bridge-" + str(w), "size": f"{w}x{h}", "mode": "bridge", "apps": apps,
            "sheet": sheet, "dock_pkg": dock and dock["pkg"], "toast": toast,
            "cal": cal, "cal_days": days,
            "console_errors": errs[:10], "page_errors": pageerrs[:10]}


def main():
    os.makedirs(OUT, exist_ok=True)
    with sync_playwright() as p:
        browser = p.chromium.launch(args=["--no-sandbox"], **({"executable_path": os.environ["GRUM_CHROME"]} if os.environ.get("GRUM_CHROME") else {}))
        cases = [
            run_case(browser, "native-412"),
            run_case(browser, "native-pad", 884, 1104),
            run_case(browser, "hostile-412", mode="hostile"),
            run_case(browser, "bindfail-412", break_bind=True),
            run_case(browser, "regthrow-412", mode="register-throw"),
        ]
        bridges = [run_bridge(browser), run_bridge(browser, 884, 1104)]
        browser.close()
    print(json.dumps(cases, ensure_ascii=False, indent=1))
    bad = []
    for c in cases:
        i = c["info"]
        if not i["bootOk"] or not i["hasGrumHome"]:
            bad.append((c["case"], "boot"))
        if not (i["starsPainted"] > 5 and i["nebulaPainted"] > 20):
            bad.append((c["case"], "canvas"))
        if i["orbitPainted"] == 0:
            bad.append((c["case"], "pet"))
        if i["dots"] < 2 or i["dockApps"] < 1:
            bad.append((c["case"], "home"))
        if c["page_errors"]:
            bad.append((c["case"], "pageerror"))
        if c["case"].startswith("native-") and c["console_errors"]:
            bad.append((c["case"], "console"))
        if i["booterr"]:
            bad.append((c["case"], "booterr"))
    # 🎯 실기기(native-bridge) 모양 점검 — 여기가 이번 수정의 핵심
    for b in bridges:
        s = b["sheet"]
        if b["apps"] != 26:
            bad.append((b["case"], "apps=%s" % b["apps"]))
        if "설치됨" not in s["clover"]:
            bad.append((b["case"], "clover=" + s["clover"]))
        if "1.0.6" not in s["update"] or "빌드 6" not in s["update"]:
            bad.append((b["case"], "update=" + s["update"]))
        if "개 앱" not in s["appdesc"] or "새로고칩" in s["appdesc"] or s["appdesc"].startswith("새로 깐"):
            bad.append((b["case"], "appdesc=" + s["appdesc"]))
        if not s["open"]:
            bad.append((b["case"], "sheet 닫힘"))
        if b["console_errors"] or b["page_errors"]:
            bad.append((b["case"], "errors"))
        if b["cal"]["open"] is not True or b["cal_days"] < 28:
            bad.append((b["case"], "달력"))
    print(json.dumps({"bridge": bridges}, ensure_ascii=False, indent=1))
    print("BAD", bad)
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
