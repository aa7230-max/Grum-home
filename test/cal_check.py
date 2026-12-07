"""📅 월간 달력 위젯(삼성 캘린더 스타일) 점검
- 날짜 칸 안에 일정 제목 띠가 보이는지
- 날짜를 누르면 그날 일정 시트가 열리는지
- 콘솔 오류 0
"""
import json
import os
from playwright.sync_api import sync_playwright

BASE = os.environ.get("GRUM_TEST_URL", "http://127.0.0.1:8781/launcher.html")
OUT = "/workspace/downloads"
SHOT = os.environ.get("GRUM_SHOT", "grum-home-cal-412")

SEED = """
() => {
  const now = new Date();
  const y = now.getFullYear(), m = now.getMonth();
  const day = (d, h, mi, title, durH, allDay, place) => {
    const at = new Date(y, m, d, allDay ? 0 : h, allDay ? 0 : mi).getTime();
    return { at, end: at + (allDay ? 864e5 : (durH || 1) * 3600e3), title, allDay: !!allDay, place: place || '' };
  };
  const evs = [
    day(1, 9, 0, '전기기사 시험', 3),
    day(3, 10, 0, '코웨이 침대', 1),
    day(4, 0, 0, 'Kec 기말', 0, true),
    day(7, 8, 0, 'Kec 기말', 4),
    day(8, 14, 0, '윤주,집사님', 2),
    day(9, 11, 0, '서담형 전례', 1),
    day(10, 13, 0, '코웨이 5시 갑', 1),
    day(10, 18, 0, '이스트폴 장', 2),
    day(11, 9, 30, '상동역 수질', 1),
    day(12, 10, 0, '시흥고 청소', 3),
    day(13, 0, 0, 'Lh신청 집빼', 2, true, '시흥'),
    day(14, 11, 0, '집 축청 11시', 1),
    day(19, 16, 0, '6시 전대 명', 1),
    day(21, 0, 0, '엔진오일 점검', 1),
    day(24, 0, 0, '크리스마스 이브', 0, true),
    day(25, 0, 0, '크리스마스', 0, true),
    day(31, 0, 0, '성달 그믐날', 0, true),
  ];
  // 여러 날 일정 (12/7~12/9)
  const s = new Date(y, m, 7, 0, 0).getTime();
  evs.push({ at: s, end: s + 3 * 864e5, title: '겨울 집중 연습', allDay: true, place: '' });
  const H = window.GrumHome;
  H.S.cal = evs;
  H.addWidget('month');
  H.S.cal = evs;
  const items = document.querySelectorAll('.widget.w-month');
  if (items.length) items[items.length - 1].__e && H.paintWidget ? 0 : 0;
  return { widgets: items.length, cal: evs.length };
}
"""


def run():
    res = {}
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

        page.evaluate(SEED)
        page.wait_for_timeout(600)
        page.evaluate("() => { const H = window.GrumHome; H.S.cal = H.S.cal; window.dispatchEvent(new Event('resize')); }")
        page.wait_for_timeout(300)

        # 위젯 격자 다시 그리기 (일정이 늦게 온 상황과 같게)
        page.evaluate("() => { const H = window.GrumHome; document.querySelectorAll('.widget.w-month').forEach(d => { if (d.__e) H.paintWidget ? H.paintWidget(d, d.__e) : 0; }); }")
        page.wait_for_timeout(900)

        info = page.evaluate("""() => {
          const w = document.querySelector('.widget.w-month');
          if (!w) return { found: false };
          const cells = w.querySelectorAll('.wcgrid span.dc:not(.off)');
          const pills = w.querySelectorAll('.wcgrid .ev:not(.more)');
          const r = w.getBoundingClientRect();
          const pr = pills.length ? pills[0].getBoundingClientRect() : null;
          return {
            found: true,
            w: Math.round(r.width), h: Math.round(r.height),
            cells: cells.length, pills: pills.length,
            firstPill: pills.length ? pills[0].textContent : '',
            pillW: pr ? Math.round(pr.width) : 0, pillH: pr ? Math.round(pr.height) : 0,
            ellipsis: pills.length ? getComputedStyle(pills[0]).textOverflow : '',
            cellOverflow: [...cells].some(c => c.scrollHeight > c.clientHeight + 1),
            now: !!w.querySelector('.wcgrid span.dc.now'),
          };
        }""")

        # 날짜 칸(7일)을 눌러 그날 일정 시트 열기
        page.evaluate("""() => {
          const c = document.querySelector('.widget.w-month .wcgrid span.dc[data-day]');
          const target = [...document.querySelectorAll('.widget.w-month .wcgrid span.dc[data-day]')]
            .find(el => el.querySelectorAll('.ev:not(.more)').length >= 2) || c;
          if (target) target.click();
        }""")
        page.wait_for_timeout(700)
        sheet = page.evaluate("""() => {
          const box = document.querySelector('#calday');
          return {
            open: box && !box.classList.contains('hidden'),
            title: (document.querySelector('#caldayttl') || {}).textContent,
            rows: document.querySelectorAll('#calday .cdrow').length,
            first: (document.querySelector('#calday .cdrow span') || {}).textContent,
          };
        }""")
        page.wait_for_timeout(300)
        page.screenshot(path=os.path.join(OUT, "grum-home-calday-412.png"))
        page.evaluate("document.querySelector('#calday').classList.add('hidden')")
        page.wait_for_timeout(400)

        page.screenshot(path=os.path.join(OUT, SHOT + ".png"))

        # 패드에서도
        page.set_viewport_size({"width": 884, "height": 1104})
        page.wait_for_timeout(1200)
        page.evaluate(SEED.replace("H.S.cal = evs;", "H.S.cal = evs; H.S.cal = evs;"))
        page.wait_for_timeout(900)
        pad = page.evaluate("""() => {
          const w = document.querySelector('.widget.w-month');
          return w ? { w: Math.round(w.getBoundingClientRect().width), h: Math.round(w.getBoundingClientRect().height),
                       pills: w.querySelectorAll('.wcgrid .ev:not(.more)').length } : null;
        }""")
        page.screenshot(path=os.path.join(OUT, "grum-home-cal-884.png"))

        res = {"phone": info, "sheet": sheet, "pad": pad, "console_errors": errors}
        print(json.dumps(res, ensure_ascii=False, indent=1))
        b.close()


if __name__ == "__main__":
    run()
