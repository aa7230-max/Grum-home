/* 🪐 구름 홈 — 앱 아이콘을 코드로 그려요 (그림 파일 0)
 *
 * 폰에서는 GrumLauncher 가 진짜 아이콘 PNG 를 줘요. 하지만
 *   · 웹 미리보기                      · 아이콘을 아직 받기 전
 *   · 아이콘을 못 읽은 앱              · 새로 깐 앱
 * 에서는 회색 원·점 하나로 뭉개져서 어떤 앱인지 알 수 없었어요.
 * 그래서 실제 앱과 같은 배경색·글자·심볼을 여기서 직접 그립니다.
 *
 * BRANDS 항목: { p:[패키지…], l:[이름…], bg, bg2, fg, sym|mark, acc }
 *   sym  = 아래 SYM 의 그림 이름 (벡터로 그려요)
 *   mark = 짧은 글자 (은행·페이 앱처럼 글자 로고인 앱)
 *   l 의 이름은 '정규화'(공백·기호 제거, 소문자)해서 비교해요.
 */
(function () {
  'use strict';

  /* ── 작은 도우미 ── */
  const R = (g, x, y, w, h, r) => {
    r = Math.min(r, w / 2, h / 2);
    g.beginPath();
    if (g.roundRect) { g.roundRect(x, y, w, h, r); return; }
    g.moveTo(x + r, y); g.arcTo(x + w, y, x + w, y + h, r); g.arcTo(x + w, y + h, x, y + h, r);
    g.arcTo(x, y + h, x, y, r); g.arcTo(x, y, x + w, y, r); g.closePath();
  };
  const circle = (g, x, y, r) => { g.beginPath(); g.arc(x, y, r, 0, 6.2832); g.fill(); };
  const ring = (g, x, y, r, w) => { g.beginPath(); g.arc(x, y, r, 0, 6.2832); g.lineWidth = w; g.stroke(); };
  const norm = s => String(s || '').toLowerCase().replace(/[^0-9a-z가-힣]/g, '');
  const hash = s => {
    let h = 2166136261 >>> 0;
    for (let i = 0; i < s.length; i++) { h ^= (s.codePointAt ? s.codePointAt(i) : 0) || 0; h = Math.imul(h, 16777619) >>> 0; }
    return h >>> 0;
  };
  const FONT = '"Pretendard", "Noto Sans KR", -apple-system, "Apple SD Gothic Neo", system-ui, sans-serif';

  /* ── 심볼 그리기 (가운데 기준, 반지름 h) ── */
  const SYM = {
    /* 카카오톡: 말풍선 + 꼬리 */
    talk(g, n, b) {
      const x = n / 2, y = n * 0.47, w = n * 0.50, h = n * 0.38;
      R(g, x - w / 2, y - h / 2, w, h, h * 0.46); g.fillStyle = b.fg; g.fill();
      g.beginPath(); g.moveTo(x - w * 0.16, y + h * 0.42); g.lineTo(x - w * 0.02, y + h * 0.42 + n * 0.09); g.lineTo(x + w * 0.10, y + h * 0.40);
      g.closePath(); g.fill();
    },
    /* 네이버 N */
    naver(g, n, b) {
      const h = n * 0.30, x = n / 2 - n * 0.16, y = n / 2 - h;
      g.fillStyle = b.fg;
      g.fillRect(x, y, n * 0.10, h * 2);
      g.beginPath(); g.moveTo(x + n * 0.10, y); g.lineTo(x + n * 0.30, y + h * 2); g.lineTo(x + n * 0.20, y + h * 2); g.lineTo(x, y); g.closePath(); g.fill();
      g.fillRect(x + n * 0.20, y, n * 0.10, h * 2);
    },
    /* 지도 핀 */
    pin(g, n, b) {
      const cx = n / 2, cy = n * 0.42, r = n * 0.185;
      g.fillStyle = b.fg;
      g.beginPath(); g.arc(cx, cy, r, 0, Math.PI * 2); g.fill();
      g.beginPath(); g.moveTo(cx - r * 0.74, cy + r * 0.62); g.lineTo(cx + r * 0.74, cy + r * 0.62); g.lineTo(cx, cy + r * 1.95);
      g.closePath(); g.fill();
      g.fillStyle = b.bg; circle(g, cx, cy, r * 0.42);
    },
    /* 봉투 */
    envelope(g, n, b) {
      const w = n * 0.52, h = n * 0.36, x = (n - w) / 2, y = (n - h) / 2;
      R(g, x, y, w, h, n * 0.045); g.fillStyle = b.fg; g.fill();
      g.beginPath(); g.moveTo(x + w * 0.04, y + h * 0.12); g.lineTo(x + w / 2, y + h * 0.58); g.lineTo(x + w * 0.96, y + h * 0.12);
      g.lineWidth = n * 0.038; g.strokeStyle = b.bg; g.lineJoin = 'round'; g.stroke();
    },
    /* 유튜브 */
    yt(g, n, b) {
      const w = n * 0.56, h = n * 0.40, x = (n - w) / 2, y = (n - h) / 2;
      R(g, x, y, w, h, h * 0.28); g.fillStyle = b.fg; g.fill();
      g.beginPath(); g.moveTo(n * 0.45, n * 0.40); g.lineTo(n * 0.45, n * 0.60); g.lineTo(n * 0.60, n * 0.50);
      g.closePath(); g.fillStyle = b.bg; g.fill();
    },
    /* 유튜브 뮤직 */
    ytmusic(g, n, b) {
      circle(g, n / 2, n / 2, n * 0.25); g.fillStyle = b.fg; g.fill();
      ring(g, n / 2, n / 2, n * 0.15, n * 0.028); g.strokeStyle = b.bg; g.stroke();
      g.beginPath(); g.moveTo(n * 0.46, n * 0.43); g.lineTo(n * 0.46, n * 0.57); g.lineTo(n * 0.57, n * 0.50);
      g.closePath(); g.fillStyle = b.bg; g.fill();
    },
    /* 스포티파이 음파 */
    wave(g, n, b) {
      g.strokeStyle = b.fg; g.lineCap = 'round';
      const w = n * 0.036;
      for (const [x, k] of [[-0.24, 0.10], [-0.12, 0.17], [0, 0.23], [0.12, 0.17], [0.24, 0.10]]) {
        g.beginPath(); g.moveTo(n / 2 + x * n, n / 2 - k * n); g.quadraticCurveTo(n / 2 + x * n + k * n * 0.9, n / 2, n / 2 + x * n, n / 2 + k * n);
        g.lineWidth = w; g.stroke();
      }
    },
    /* 넷플릭스 N */
    nflx(g, n, b) {
      const h = n * 0.30, x = n / 2 - n * 0.17;
      g.fillStyle = b.fg;
      g.fillRect(x, n / 2 - h, n * 0.095, h * 2);
      g.fillRect(x + n * 0.245, n / 2 - h, n * 0.095, h * 2);
      g.beginPath(); g.moveTo(x + n * 0.02, n / 2 - h); g.lineTo(x + n * 0.10, n / 2 - h);
      g.lineTo(x + n * 0.32, n / 2 + h); g.lineTo(x + n * 0.24, n / 2 + h); g.closePath(); g.fill();
    },
    /* 토스 두 방울 */
    toss(g, n, b) {
      g.fillStyle = b.fg;
      g.save(); g.translate(n / 2, n / 2); g.rotate(-0.62);
      R(g, -n * 0.28, -n * 0.09, n * 0.34, n * 0.18, n * 0.09); g.fill();
      R(g, -n * 0.05, -n * 0.20, n * 0.26, n * 0.18, n * 0.09); g.fill();
      g.restore();
    },
    /* 쿠팡 장바구니 */
    cart(g, n, b) {
      g.strokeStyle = b.fg; g.lineWidth = n * 0.055; g.lineCap = 'round'; g.lineJoin = 'round';
      g.beginPath(); g.moveTo(n * 0.24, n * 0.32); g.lineTo(n * 0.78, n * 0.32); g.lineTo(n * 0.70, n * 0.60); g.lineTo(n * 0.32, n * 0.60); g.closePath(); g.stroke();
      g.beginPath(); g.moveTo(n * 0.30, n * 0.40); g.lineTo(n * 0.34, n * 0.60); g.stroke();
      g.fillStyle = b.fg; circle(g, n * 0.38, n * 0.70, n * 0.045); circle(g, n * 0.64, n * 0.70, n * 0.045);
    },
    /* 당근 */
    carrot(g, n, b) {
      g.fillStyle = b.fg;
      g.beginPath(); g.moveTo(n * 0.34, n * 0.42); g.quadraticCurveTo(n * 0.70, n * 0.34, n * 0.66, n * 0.52);
      g.quadraticCurveTo(n * 0.60, n * 0.76, n * 0.40, n * 0.66); g.closePath(); g.fill();
      g.fillStyle = b.acc || '#2f9e44';
      g.beginPath(); g.moveTo(n * 0.40, n * 0.40); g.quadraticCurveTo(n * 0.44, n * 0.22, n * 0.58, n * 0.26);
      g.quadraticCurveTo(n * 0.50, n * 0.34, n * 0.46, n * 0.44); g.closePath(); g.fill();
    },
    /* 배민 그릇 */
    bowl(g, n, b) {
      g.fillStyle = b.fg;
      g.beginPath(); g.arc(n / 2, n * 0.52, n * 0.24, 0, Math.PI); g.fill();
      g.beginPath(); g.moveTo(n * 0.22, n * 0.52); g.lineTo(n * 0.78, n * 0.52); g.lineWidth = n * 0.05; g.strokeStyle = b.fg; g.stroke();
      g.fillStyle = b.acc || '#ffffff';
      g.beginPath(); g.arc(n / 2, n * 0.52, n * 0.13, 0, Math.PI); g.fill();
    },
    /* ChatGPT 매듭(꽃) */
    knot(g, n, b) {
      g.strokeStyle = b.fg; g.lineWidth = n * 0.042; g.lineJoin = 'round';
      for (let i = 0; i < 6; i++) {
        const a = i * Math.PI / 3;
        g.beginPath();
        g.ellipse(n / 2 + Math.cos(a) * n * 0.085, n / 2 + Math.sin(a) * n * 0.085, n * 0.135, n * 0.068, a, 0, 6.2832);
        g.stroke();
      }
    },
    /* Claude 별꽃 */
    flower(g, n, b) {
      g.fillStyle = b.fg; g.save(); g.translate(n / 2, n / 2);
      for (let i = 0; i < 8; i++) {
        g.rotate(Math.PI / 4);
        g.beginPath(); g.moveTo(0, -n * 0.03); g.lineTo(n * 0.055, -n * 0.24); g.lineTo(-n * 0.055, -n * 0.24); g.closePath(); g.fill();
      }
      g.restore(); g.fillStyle = b.fg; circle(g, n / 2, n / 2, n * 0.05);
    },
    /* GitHub 고양이 */
    cat(g, n, b) {
      g.fillStyle = b.fg;
      g.beginPath(); g.arc(n / 2, n * 0.52, n * 0.22, 0, 6.2832); g.fill();
      g.beginPath(); g.moveTo(n * 0.30, n * 0.42); g.lineTo(n * 0.28, n * 0.22); g.lineTo(n * 0.45, n * 0.32); g.closePath(); g.fill();
      g.beginPath(); g.moveTo(n * 0.70, n * 0.42); g.lineTo(n * 0.72, n * 0.22); g.lineTo(n * 0.55, n * 0.32); g.closePath(); g.fill();
      g.fillStyle = b.bg; circle(g, n * 0.43, n * 0.50, n * 0.032); circle(g, n * 0.57, n * 0.50, n * 0.032);
    },
    /* 구름 */
    cloud(g, n, b) {
      g.fillStyle = b.fg;
      const y = n * 0.54, w = n * 0.09;
      circle(g, n * 0.36, y, w * 1.55); circle(g, n * 0.5, y - w * 0.75, w * 1.9);
      circle(g, n * 0.66, y, w * 1.5);
      R(g, n * 0.36 - w * 1.55, y - w * 0.2, n * 0.62, w * 1.7, w * 0.8); g.fill();
    },
    /* 피클 ㅂ */
    pickle(g, n, b) {
      g.fillStyle = b.fg;
      R(g, n * 0.30, n * 0.26, n * 0.40, n * 0.48, n * 0.16); g.fill();
      g.fillStyle = b.bg;
      g.fillRect(n * 0.38, n * 0.40, n * 0.08, n * 0.20);
      g.fillRect(n * 0.54, n * 0.40, n * 0.08, n * 0.20);
      g.fillRect(n * 0.38, n * 0.54, n * 0.24, n * 0.07);
      g.fillRect(n * 0.38, n * 0.40, n * 0.24, n * 0.06);
    },
    /* 검 (소드 월드) */
    sword(g, n, b) {
      g.save(); g.translate(n / 2, n / 2); g.rotate(-0.78);
      g.fillStyle = b.fg;
      g.beginPath(); g.moveTo(-n * 0.035, -n * 0.30); g.lineTo(0, -n * 0.36); g.lineTo(n * 0.035, -n * 0.30); g.lineTo(n * 0.035, n * 0.10); g.lineTo(-n * 0.035, n * 0.10); g.closePath(); g.fill();
      R(g, -n * 0.15, n * 0.10, n * 0.30, n * 0.055, n * 0.026); g.fill();
      g.fillRect(-n * 0.028, n * 0.15, n * 0.056, n * 0.16);
      g.restore();
    },
    /* 마이크 (성대·발성 랩) */
    mic(g, n, b) {
      g.fillStyle = b.fg;
      R(g, n / 2 - n * 0.09, n * 0.22, n * 0.18, n * 0.28, n * 0.09); g.fill();
      g.strokeStyle = b.fg; g.lineWidth = n * 0.045; g.lineCap = 'round';
      g.beginPath(); g.arc(n / 2, n * 0.44, n * 0.20, 0.35, Math.PI - 0.35); g.stroke();
      g.beginPath(); g.moveTo(n / 2, n * 0.64); g.lineTo(n / 2, n * 0.76); g.stroke();
      g.beginPath(); g.moveTo(n / 2 - n * 0.10, n * 0.76); g.lineTo(n / 2 + n * 0.10, n * 0.76); g.stroke();
    },
    /* 달력 */
    cal(g, n, b) {
      R(g, n * 0.25, n * 0.26, n * 0.50, n * 0.48, n * 0.06); g.fillStyle = b.acc || '#ffffff'; g.fill();
      R(g, n * 0.25, n * 0.26, n * 0.50, n * 0.13, n * 0.06); g.fillStyle = b.fg; g.fill();
      g.fillStyle = b.fg; g.font = '800 ' + Math.round(n * 0.21) + 'px ' + FONT; g.textAlign = 'center'; g.textBaseline = 'middle';
      g.fillText('31', n / 2, n * 0.58);
    },
    /* 카메라 */
    camera(g, n, b) {
      R(g, n * 0.22, n * 0.32, n * 0.56, n * 0.38, n * 0.08); g.fillStyle = b.fg; g.fill();
      R(g, n * 0.40, n * 0.26, n * 0.20, n * 0.10, n * 0.03); g.fill();
      g.fillStyle = b.bg; circle(g, n / 2, n * 0.51, n * 0.115);
      g.fillStyle = b.fg; circle(g, n / 2, n * 0.51, n * 0.055);
    },
    /* 전화 수화기 */
    phone(g, n, b) {
      g.save(); g.translate(n / 2, n / 2); g.rotate(-0.5);
      const r = n * 0.155, a0 = -0.42, a1 = Math.PI * 1.38;
      g.strokeStyle = b.fg; g.lineWidth = n * 0.072; g.lineCap = 'butt';
      g.beginPath(); g.arc(0, 0, r, a0, a1); g.stroke();
      g.fillStyle = b.fg;
      for (const a of [a0, a1]) {
        g.save(); g.rotate(a);
        R(g, r - n * 0.015, -n * 0.072, n * 0.145, n * 0.145, n * 0.05); g.fill();
        g.restore();
      }
      g.restore();
    },
    /* 메시지 */
    msg(g, n, b) {
      R(g, n * 0.25, n * 0.28, n * 0.50, n * 0.34, n * 0.13); g.fillStyle = b.fg; g.fill();
      g.beginPath(); g.moveTo(n * 0.36, n * 0.58); g.lineTo(n * 0.32, n * 0.74); g.lineTo(n * 0.50, n * 0.61); g.closePath(); g.fill();
      g.fillStyle = b.bg;
      for (const x of [0.37, 0.5, 0.63]) circle(g, n * x, n * 0.45, n * 0.030);
    },
    /* 톱니 (설정) */
    gear(g, n, b) {
      g.fillStyle = b.fg; g.save(); g.translate(n / 2, n / 2);
      for (let i = 0; i < 8; i++) { g.rotate(Math.PI / 4); R(g, -n * 0.045, -n * 0.28, n * 0.09, n * 0.12, n * 0.03); g.fill(); }
      g.restore(); circle(g, n / 2, n / 2, n * 0.19);
      g.fillStyle = b.bg; circle(g, n / 2, n / 2, n * 0.085);
    },
    /* 사진 꽃 */
    gallery(g, n, b) {
      const cols = ['#f5b642', '#e8637a', '#5ac8fa', '#3ac47d'];
      for (let i = 0; i < 4; i++) {
        const a = i * Math.PI / 2 - Math.PI / 4;
        g.fillStyle = cols[i];
        circle(g, n / 2 + Math.cos(a) * n * 0.13, n / 2 + Math.sin(a) * n * 0.13, n * 0.135);
      }
      g.fillStyle = '#ffffff'; circle(g, n / 2, n / 2, n * 0.075);
    },
    /* 크롬 */
    chrome(g, n, b) {
      const cx = n / 2, cy = n / 2, r = n * 0.25;
      g.fillStyle = '#EA4335'; g.beginPath(); g.moveTo(cx, cy); g.arc(cx, cy, r, Math.PI, Math.PI * 2); g.closePath(); g.fill();
      g.fillStyle = '#FBBC05'; g.beginPath(); g.moveTo(cx, cy); g.arc(cx, cy, r, Math.PI * 0.33, Math.PI * 1.12); g.closePath(); g.fill();
      g.fillStyle = '#34A853'; g.beginPath(); g.moveTo(cx, cy); g.arc(cx, cy, r, Math.PI * 1.12, Math.PI * 1.33); g.closePath(); g.fill();
      g.fillStyle = '#4285F4'; circle(g, cx, cy, r * 0.44);
      g.strokeStyle = '#ffffff'; g.lineWidth = n * 0.018; ring(g, cx, cy, r * 0.44, n * 0.02); g.strokeStyle = '#fff'; g.stroke();
    },
    /* 시계 */
    clock(g, n, b) {
      circle(g, n / 2, n / 2, n * 0.25); g.fillStyle = b.fg; g.fill();
      g.strokeStyle = b.bg; g.lineWidth = n * 0.032; g.lineCap = 'round';
      g.beginPath(); g.moveTo(n / 2, n / 2); g.lineTo(n / 2, n * 0.34); g.stroke();
      g.beginPath(); g.moveTo(n / 2, n / 2); g.lineTo(n * 0.62, n * 0.56); g.stroke();
    },
    /* 계산기 */
    calc(g, n, b) {
      R(g, n * 0.26, n * 0.22, n * 0.48, n * 0.56, n * 0.07); g.fillStyle = b.acc || '#ffffff'; g.fill();
      g.fillStyle = b.fg;
      R(g, n * 0.32, n * 0.28, n * 0.36, n * 0.12, n * 0.03); g.fill();
      for (let r = 0; r < 3; r++) for (let c = 0; c < 3; c++) circle(g, n * (0.37 + c * 0.13), n * (0.50 + r * 0.10), n * 0.026);
    },
    /* 지구본 (인터넷) */
    globe(g, n, b) {
      circle(g, n / 2, n / 2, n * 0.24); g.fillStyle = b.fg; g.fill();
      g.strokeStyle = b.bg; g.lineWidth = n * 0.026;
      g.beginPath(); g.ellipse(n / 2, n / 2, n * 0.10, n * 0.24, 0, 0, 6.2832); g.stroke();
      g.beginPath(); g.moveTo(n * 0.26, n / 2); g.lineTo(n * 0.74, n / 2); g.stroke();
      g.beginPath(); g.ellipse(n / 2, n / 2, n * 0.24, n * 0.09, 0, 0, 6.2832); g.stroke();
    },
    /* 해 (날씨) */
    sun(g, n, b) {
      g.fillStyle = b.fg;
      circle(g, n / 2, n / 2, n * 0.155);
      g.strokeStyle = b.fg; g.lineCap = 'round'; g.lineWidth = n * 0.045;
      for (let i = 0; i < 8; i++) {
        const a = i * Math.PI / 4;
        g.beginPath();
        g.moveTo(n / 2 + Math.cos(a) * n * 0.215, n / 2 + Math.sin(a) * n * 0.215);
        g.lineTo(n / 2 + Math.cos(a) * n * 0.30, n / 2 + Math.sin(a) * n * 0.30);
        g.stroke();
      }
    },
    /* 달 */
    moon(g, n, b) {
      g.fillStyle = b.fg;
      g.beginPath(); g.arc(n / 2, n / 2, n * 0.24, 0, 6.2832); g.fill();
      g.fillStyle = b.bg; g.beginPath(); g.arc(n * 0.60, n * 0.40, n * 0.21, 0, 6.2832); g.fill();
    },
    /* 자물쇠 */
    lock(g, n, b) {
      g.strokeStyle = b.fg; g.lineWidth = n * 0.055;
      g.beginPath(); g.arc(n / 2, n * 0.44, n * 0.13, Math.PI, Math.PI * 2); g.stroke();
      R(g, n * 0.30, n * 0.44, n * 0.40, n * 0.30, n * 0.06); g.fillStyle = b.fg; g.fill();
      g.fillStyle = b.bg; circle(g, n / 2, n * 0.56, n * 0.038);
    },
    /* 집 */
    house(g, n, b) {
      g.fillStyle = b.fg;
      g.beginPath(); g.moveTo(n / 2, n * 0.24); g.lineTo(n * 0.78, n * 0.50); g.lineTo(n * 0.22, n * 0.50); g.closePath(); g.fill();
      R(g, n * 0.30, n * 0.48, n * 0.40, n * 0.28, n * 0.04); g.fill();
      g.fillStyle = b.bg; R(g, n * 0.44, n * 0.58, n * 0.12, n * 0.18, n * 0.02); g.fill();
    },
    /* 점 4개 (어시스턴트) */
    dots(g, n, b) {
      g.fillStyle = b.fg;
      const pts = [[0.44, 0.44, '#4285F4'], [0.58, 0.42, '#EA4335'], [0.44, 0.56, '#34A853'], [0.58, 0.58, '#FBBC05']];
      for (const [x, y, c] of pts) { g.fillStyle = c; circle(g, n * x, n * y, n * 0.075); }
    },
    /* 체크 (리마인더) */
    check(g, n, b) {
      g.strokeStyle = b.fg; g.lineWidth = n * 0.085; g.lineCap = 'round'; g.lineJoin = 'round';
      g.beginPath(); g.moveTo(n * 0.32, n * 0.52); g.lineTo(n * 0.45, n * 0.66); g.lineTo(n * 0.70, n * 0.36); g.stroke();
    },
    /* 버스 (다산패스) */
    bus(g, n, b) {
      R(g, n * 0.28, n * 0.24, n * 0.44, n * 0.44, n * 0.08); g.fillStyle = b.fg; g.fill();
      g.fillStyle = b.bg; R(g, n * 0.34, n * 0.30, n * 0.32, n * 0.18, n * 0.03); g.fill();
      g.fillStyle = b.fg; circle(g, n * 0.38, n * 0.72, n * 0.045); circle(g, n * 0.62, n * 0.72, n * 0.045);
    },
    /* 지폐 (페이) */
    money(g, n, b) {
      R(g, n * 0.24, n * 0.36, n * 0.52, n * 0.30, n * 0.05); g.fillStyle = b.fg; g.fill();
      g.fillStyle = b.bg; circle(g, n / 2, n * 0.51, n * 0.07);
    },
    /* 색종이 조각 (테마) */
    petal(g, n, b) {
      g.fillStyle = b.fg;
      for (let i = 0; i < 5; i++) {
        const a = i * 1.2566;
        g.beginPath(); g.ellipse(n / 2 + Math.cos(a) * n * 0.13, n / 2 + Math.sin(a) * n * 0.13, n * 0.10, n * 0.062, a, 0, 6.2832); g.fill();
      }
    },
    /* 손 (손 제스처) */
    hand(g, n, b) {
      g.fillStyle = b.fg;
      R(g, n * 0.34, n * 0.44, n * 0.32, n * 0.30, n * 0.10); g.fill();
      for (let i = 0; i < 4; i++) R(g, n * (0.34 + i * 0.077), n * (0.30 + (i === 0 || i === 3 ? 0.055 : 0)), n * 0.062, n * 0.22, n * 0.031), g.fill();
      R(g, n * 0.26, n * 0.48, n * 0.10, n * 0.14, n * 0.05); g.fill();
    }
  };

  /* ── 실제 앱과 같은 색·심볼 ───────────────────────────────────────
     (승룡님 폰 스크린샷 9장을 보고 고른 앱들이에요) */
  const BRANDS = [
    /* ─ 구름 안 앱 · 내 앱 ─ */
    { p: ['grum://chat'], l: ['구름'], bg: '#3aa9e0', bg2: '#67d7f5', fg: '#ffffff', sym: 'cloud' },
    { p: ['grum://sword'], l: ['소드 월드', '소드월드'], bg: '#2a1d55', bg2: '#4b2f8f', fg: '#ffd479', sym: 'sword' },
    { p: ['grum://note'], l: ['노트 스페이스', '노트'], bg: '#1f6f5c', bg2: '#2aa37f', fg: '#ffffff', sym: 'envelope' },
    { p: ['grum://ring'], l: ['커맨드 링'], bg: '#123a63', bg2: '#1d5f96', fg: '#8fe9ff', sym: 'dots' },
    { l: ['피클'], bg: '#2f9e5f', bg2: '#4bbd7a', fg: '#ffffff', sym: 'pickle' },
    { l: ['성대발성랩', '성대·발성랩', '발성랩', '성대랩'], bg: '#122a44', bg2: '#1d4a72', fg: '#9fe6ff', sym: 'mic' },
    { l: ['다산패스'], bg: '#1f6fe0', bg2: '#2f8dff', fg: '#ffffff', sym: 'bus' },

    /* ─ 메신저 · 포털 · 검색 ─ */
    { p: ['com.kakao.talk'], l: ['카카오톡', '카톡'], bg: '#FEE500', bg2: '#FFE94D', fg: '#3A2929', sym: 'talk' },
    { p: ['com.nhn.android.search'], l: ['네이버'], bg: '#03C75A', bg2: '#12D86A', fg: '#ffffff', sym: 'naver' },
    { p: ['com.nhn.android.nmap'], l: ['네이버 지도', '네이버지도'], bg: '#ffffff', bg2: '#f2f7ff', fg: '#1EC800', sym: 'pin', acc: '#2f6bff' },
    { p: ['com.nhn.android.mail'], l: ['네이버 메일', '네이버메일'], bg: '#03C75A', bg2: '#12D86A', fg: '#ffffff', sym: 'envelope' },
    { p: ['com.nhn.android.naverpay', 'com.nhn.android.pay'], l: ['네이버페이', '네이버 페이'], bg: '#111827', bg2: '#1f2937', fg: '#03C75A', mark: 'pay' },
    { p: ['net.daum.android.map'], l: ['카카오맵', '다음지도'], bg: '#ffffff', bg2: '#f5f9ff', fg: '#c8a415', sym: 'pin' },
    { p: ['com.skt.tmap.ku'], l: ['티맵', 'T map'], bg: '#ffffff', bg2: '#f4f7ff', fg: '#1a62d6', mark: 'T' },
    { p: ['com.instagram.android'], l: ['인스타그램'], bg: '#E1306C', bg2: '#F77737', fg: '#ffffff', sym: 'camera' },

    /* ─ 영상 · 음악 ─ */
    { p: ['com.google.android.youtube'], l: ['유튜브', 'YouTube'], bg: '#ffffff', bg2: '#f6f6f6', fg: '#FF0000', sym: 'yt' },
    { p: ['com.google.android.apps.youtube.music'], l: ['유튜브 뮤직', '유튜브뮤직', 'YouTube Music'], bg: '#ffffff', bg2: '#f6f6f6', fg: '#FF0000', sym: 'ytmusic' },
    { p: ['com.spotify.music'], l: ['Spotify', '스포티파이'], bg: '#121212', bg2: '#1f1f1f', fg: '#1ED760', sym: 'wave' },
    { p: ['com.netflix.mediaclient'], l: ['넷플릭스', 'Netflix'], bg: '#0b0b0b', bg2: '#1a1a1a', fg: '#E50914', sym: 'nflx' },
    { p: ['com.sec.android.app.music'], l: ['삼성 뮤직', '음악'], bg: '#ffffff', bg2: '#f7f7f7', fg: '#ff4b5c', sym: 'wave' },
    { l: ['CapCut', '캡컷'], bg: '#0d0d0f', bg2: '#26262b', fg: '#ffffff', mark: '✂' },
    { l: ['Canva', '캔바'], bg: '#00c4cc', bg2: '#7d2ae8', fg: '#ffffff', mark: 'Canva' },
    { l: ['PixVerse'], bg: '#15122a', bg2: '#2d2350', fg: '#a78bfa', sym: 'petal' },
    { l: ['Suno'], bg: '#ff6a00', bg2: '#ffa42b', fg: '#ffffff', mark: 'SUNO' },
    { l: ['Hailuo AI', '하일루'], bg: '#ffffff', bg2: '#f3f5ff', fg: '#7c5cff', sym: 'petal' },
    { l: ['B612'], bg: '#2aa7a0', bg2: '#39c9bd', fg: '#ffffff', mark: 'B612' },
    { l: ['Photoroom'], bg: '#101a3d', bg2: '#1d2c5c', fg: '#ff5c8a', mark: 'P' },
    { l: ['DJI Mimo', 'DJI'], bg: '#111111', bg2: '#242424', fg: '#ffffff', mark: 'dji' },

    /* ─ 금융 · 페이 · 정부 ─ */
    { p: ['viva.republica.toss'], l: ['토스'], bg: '#ffffff', bg2: '#f5f9ff', fg: '#3182F6', sym: 'toss' },
    { p: ['com.kakao.pay'], l: ['카카오페이'], bg: '#FEE500', bg2: '#FFE94D', fg: '#3A2929', mark: 'pay' },
    { l: ['KB스타뱅킹', 'KB 스타뱅킹'], bg: '#FFD700', bg2: '#FFE44D', fg: '#3a3320', mark: 'KB' },
    { l: ['신한 슈퍼SOL', '신한은행', '쏠편한', '신한 SOL'], bg: '#1a4fbf', bg2: '#2f6ae0', fg: '#ffffff', mark: 'SOL' },
    { l: ['NH pay', 'NH페이'], bg: '#0b5bd3', bg2: '#2f7ce8', fg: '#ffffff', mark: 'NH' },
    { l: ['NH스마트뱅킹', 'NH 농협', '농협'], bg: '#0b5bd3', bg2: '#2f7ce8', fg: '#ffffff', mark: 'NH' },
    { l: ['국세청 손택스', '손택스'], bg: '#ffffff', bg2: '#f2f7ff', fg: '#1B64DA', mark: 'HomeTax' },
    { l: ['정부24'], bg: '#ffffff', bg2: '#f4f7fc', fg: '#1c4b8f', sym: 'pin' },
    { l: ['모바일 신분증', '신분증'], bg: '#ffffff', bg2: '#f4f7fc', fg: '#2f7ce8', mark: 'ID' },
    { l: ['디지털온누리', '온누리상품권'], bg: '#f3f4f6', bg2: '#ffffff', fg: '#e8590c', mark: '온누리' },
    { l: ['삼성카드'], bg: '#8f9297', bg2: '#a7aab0', fg: '#ffffff', mark: 'S' },
    { l: ['모바일티머니', '티머니'], bg: '#ffffff', bg2: '#f7f7fa', fg: '#7b1fa2', mark: 'Tmoney' },
    { l: ['어카운트인포', '어카운트 인포'], bg: '#1b6fd6', bg2: '#2f8bf0', fg: '#ffffff', mark: 'ACCOUNT' },
    { l: ['monimo', '모니모'], bg: '#ffffff', bg2: '#f4f7ff', fg: '#0b5bd3', mark: 'M' },
    { l: ['U+one'], bg: '#f0407e', bg2: '#ff6aa2', fg: '#ffffff', mark: 'U+one' },
    { l: ['Wash&PAY', '워시앤페이'], bg: '#2f8bff', bg2: '#59a8ff', fg: '#ffffff', mark: 'Wash' },
    { l: ['아파트아이'], bg: '#2b6cf0', bg2: '#4f8bff', fg: '#ffffff', mark: '아파트' },
    { l: ['투썸하트', '투썸'], bg: '#3a3f46', bg2: '#585f68', fg: '#e8443a', mark: '투썸' },
    { l: ['내 결제 금융', '내결제금융'], bg: '#123a6b', bg2: '#1d5b9c', fg: '#ffffff', mark: 'NPS' },
    { l: ['교보문고', '교보'], bg: '#ffffff', bg2: '#f6f7f9', fg: '#2b6a3f', mark: 'KYOBO' },
    { l: ['bhc 치킨', 'bhc'], bg: '#2b1a12', bg2: '#43281b', fg: '#ffcf33', mark: 'bhc' },

    /* ─ 쇼핑 · 생활 ─ */
    { p: ['com.coupang.mobile'], l: ['쿠팡'], bg: '#ffffff', bg2: '#f7f7f7', fg: '#E52528', sym: 'cart' },
    { l: ['쿠팡이츠'], bg: '#ffffff', bg2: '#f2fbf5', fg: '#00a86b', mark: '이츠' },
    { p: ['com.towneers.www'], l: ['당근', '당근마켓'], bg: '#ffffff', bg2: '#fff7ef', fg: '#ff6f0f', sym: 'carrot', acc: '#2f9e44' },
    { p: ['com.baemin.order', 'com.woowa.woowahan'], l: ['배달의민족', '배민'], bg: '#2AC1BC', bg2: '#37d6d1', fg: '#ffffff', sym: 'bowl' },
    { l: ['Galaxy To Share', 'Galaxy To S'], bg: '#34c77b', bg2: '#57e69b', fg: '#ffffff', mark: 'GTS' },
    { l: ['Send Anywhere', 'Send Anywh'], bg: '#ffffff', bg2: '#f6f6f8', fg: '#e8443a', sym: 'msg' },
    { l: ['Dropship'], bg: '#1f6fe0', bg2: '#3b8cff', fg: '#ffffff', sym: 'house' },
    { l: ['통역'], bg: '#12a5b8', bg2: '#2fd0e0', fg: '#ffffff', mark: 'A' },
    { l: ['스튜디오'], bg: '#ff4d6d', bg2: '#ff7a92', fg: '#ffffff', sym: 'yt' },
    { l: ['Home', '홈'], bg: '#ffffff', bg2: '#f5f7ff', fg: '#2f6bff', sym: 'house' },

    /* ─ AI · 개발 ─ */
    { p: ['com.openai.chatgpt'], l: ['ChatGPT', '챗지피티'], bg: '#ffffff', bg2: '#f4f6f8', fg: '#111111', sym: 'knot' },
    { p: ['com.anthropic.claude'], l: ['Claude', '클로드'], bg: '#D97757', bg2: '#e89070', fg: '#ffffff', sym: 'flower' },
    { p: ['com.github.android'], l: ['GitHub', '깃허브'], bg: '#0d1117', bg2: '#262c36', fg: '#ffffff', sym: 'cat' },

    /* ─ 삼성 · 구글 기본 앱 ─ */
    { p: ['com.samsung.android.dialer', 'com.google.android.dialer'], l: ['전화'], bg: '#34c759', bg2: '#4ddc72', fg: '#ffffff', sym: 'phone' },
    { p: ['com.samsung.android.messaging', 'com.google.android.apps.messaging'], l: ['메시지', '문자'], bg: '#34c759', bg2: '#4ddc72', fg: '#ffffff', sym: 'msg' },
    { p: ['com.sec.android.app.camera', 'com.google.android.GoogleCamera'], l: ['카메라'], bg: '#4b5563', bg2: '#6b7280', fg: '#ffffff', sym: 'camera' },
    { p: ['com.sec.android.gallery3d', 'com.google.android.apps.photos'], l: ['갤러리', '사진', '사진첩'], bg: '#ffffff', bg2: '#f7f8fa', fg: '#3ac47d', sym: 'gallery' },
    { p: ['com.android.chrome'], l: ['크롬', 'Chrome'], bg: '#ffffff', bg2: '#f6f8fb', fg: '#4285F4', sym: 'chrome' },
    { p: ['com.sec.android.app.sbrowser'], l: ['인터넷', '삼성 인터넷'], bg: '#ffffff', bg2: '#f4f7ff', fg: '#5c6bc0', sym: 'globe' },
    { p: ['com.android.settings'], l: ['설정'], bg: '#6b7280', bg2: '#8b93a1', fg: '#ffffff', sym: 'gear' },
    { p: ['com.sec.android.app.clockpackage', 'com.google.android.deskclock'], l: ['시계', '알람'], bg: '#1f2937', bg2: '#374151', fg: '#8fe9ff', sym: 'clock' },
    { p: ['com.sec.android.app.popupcalculator', 'com.google.android.calculator'], l: ['계산기'], bg: '#374151', bg2: '#4b5563', fg: '#ffb020', sym: 'calc' },
    { p: ['com.samsung.android.calendar', 'com.google.android.calendar'], l: ['캘린더', '달력'], bg: '#ffffff', bg2: '#f7f7f9', fg: '#e8483f', sym: 'cal' },
    { p: ['com.google.android.gm'], l: ['지메일', 'Gmail'], bg: '#ffffff', bg2: '#f6f7f9', fg: '#d93025', sym: 'envelope' },
    { p: ['com.android.vending'], l: ['플레이스토어', 'Play 스토어', 'Play스토어'], bg: '#ffffff', bg2: '#f5f7fa', fg: '#00c853', sym: 'yt' },
    { p: ['com.google.android.apps.maps'], l: ['지도', 'Google 지도'], bg: '#ffffff', bg2: '#f4f9f4', fg: '#34a853', sym: 'pin' },
    { p: ['com.samsung.android.app.notes'], l: ['삼성 노트', 'Samsung Notes'], bg: '#ffffff', bg2: '#f7f7fa', fg: '#c9a227', sym: 'check' },
    { l: ['리마인더'], bg: '#7c3aed', bg2: '#9b5cf6', fg: '#ffffff', sym: 'check' },
    { l: ['Sound Assistant', 'Sound Assist'], bg: '#7c5cf6', bg2: '#9b83ff', fg: '#ffffff', sym: 'wave' },
    { l: ['Good Lock'], bg: '#ff5c8a', bg2: '#ff8fb0', fg: '#ffffff', sym: 'dots' },
    { l: ['Keys Cafe'], bg: '#4b4f58', bg2: '#636872', fg: '#ffd479', sym: 'dots' },
    { l: ['테마파크', '테마'], bg: '#ff7a3d', bg2: '#ffa06b', fg: '#ffffff', sym: 'petal' },
    { l: ['원더랜드'], bg: '#2f6bff', bg2: '#5a8bff', fg: '#ffffff', sym: 'petal' },
    { l: ['One Hand Operation', 'One Hand O'], bg: '#22b8a6', bg2: '#3fd6c3', fg: '#ffffff', sym: 'hand' },
    { l: ['카메라 어시스트', '카메라 어시스'], bg: '#2f8bff', bg2: '#59a8ff', fg: '#ffffff', sym: 'camera' },
    { l: ['Display Assistant', 'Display Assis'], bg: '#2aa7a0', bg2: '#46c7bf', fg: '#ffffff', sym: 'phone' },
    { l: ['게임 부스터'], bg: '#7c3aed', bg2: '#9b5cf6', fg: '#ffffff', mark: '+' },
    { l: ['보안 폴더'], bg: '#2f6bff', bg2: '#5a8bff', fg: '#ffffff', sym: 'lock' },
    { l: ['날씨알림', '날씨'], bg: '#2f8bff', bg2: '#7fc0ff', fg: '#fff6d6', sym: 'sun' },
    { l: ['NotiStar'], bg: '#ff6f91', bg2: '#ff9ab3', fg: '#ffffff', sym: 'msg' },
    { l: ['수면 트래커', '수면'], bg: '#3b5bdb', bg2: '#5c7cfa', fg: '#ffffff', sym: 'moon' },
    { l: ['슬립촉C', '슬립촉'], bg: '#bfe2f5', bg2: '#d9effb', fg: '#3b6ea8', sym: 'moon' },
    { l: ['클라우드', '삼성 클라우드'], bg: '#2f8bff', bg2: '#5aa8ff', fg: '#ffffff', sym: 'cloud' },
    { l: ['TV'], bg: '#111111', bg2: '#2b2b2b', fg: '#ff7043', sym: 'phone' },
    { l: ['내 기기 허브', '기기 허브'], bg: '#ffffff', bg2: '#f3f6fb', fg: '#2f8bff', sym: 'dots' },
    { l: ['V3 Mobile Plus', 'V3'], bg: '#1f8fff', bg2: '#4facff', fg: '#ffffff', mark: 'V3' },
    { l: ['게임'], bg: '#5b4b8a', bg2: '#7a66b3', fg: '#ffd479', mark: '게임' },
    { l: ['음성 녹음', '녹음'], bg: '#c0392b', bg2: '#e05a4a', fg: '#ffffff', sym: 'mic' }
  ];

  /* 이름으로 바로 찾을 수 있게 (긴 이름이 먼저 오도록 정렬) */
  const BY_LABEL = new Map();
  for (const b of BRANDS) for (const l of (b.l || [])) BY_LABEL.set(norm(l), b);
  const BY_PKG = new Map();
  for (const b of BRANDS) for (const p of (b.p || [])) BY_PKG.set(p, b);
  const LABEL_KEYS = [...BY_LABEL.keys()].sort((a, b) => b.length - a.length);

  const PALETTE = ['#3182F6', '#12B76A', '#F04452', '#7A5AF8', '#F79009', '#0BA5EC',
    '#EE46BC', '#0E9F8E', '#E85D3B', '#5B6BFF', '#2EA44F', '#8B5CF6',
    '#DC2626', '#0F766E', '#B45309', '#1D4ED8', '#DB2777', '#0891B2'];

  function labelOf(a) { return String((a && (a.label || a.pkg)) || ''); }

  /* 처음 글자 → 로고 글자 (한글은 그 글자 그대로, 라틴은 대문자) */
  function markChar(label) {
    const s = String(label || '').replace(/^[\s\[\(\{'"“”‘’·•\-–—_]+/, '');
    const m = s.match(/[가-힣]|[A-Za-z]|[0-9]/);
    if (!m) return '·';
    const ch = m[0];
    return /[a-z]/.test(ch) ? ch.toUpperCase() : ch;
  }

  /* 이름으로 대충: 색은 이름 해시, 글자는 이름의 앞 두 글자 (같은 글자라도 색이 달라 구분돼요) */
  function genericBrand(a) {
    const key = (a && a.pkg && !/^demo\./.test(a.pkg) ? a.pkg : '') + labelOf(a);
    const h = hash(key || 'app');
    const bg = PALETTE[h % PALETTE.length];
    const bg2 = PALETTE[(h >>> 5) % PALETTE.length];
    const lab = labelOf(a).replace(/^[\s\[\(\{'"“”‘’·•\-–—_]+/, '');
    const words = lab.split(/[\s·•\-–_\/]+/).filter(w => /[가-힣A-Za-z0-9]/.test(w));
    let mark;
    if (words.length >= 2) mark = (markChar(words[0]) + markChar(words[1])).slice(0, 2);
    else mark = [...lab].slice(0, 2).join('');
    mark = mark.replace(/[^0-9a-zA-Z가-힣]/g, '') || markChar(lab);
    return { bg, bg2, fg: '#ffffff', mark, generic: true };
  }

  function brandOf(a) {
    if (!a) return genericBrand({ label: '앱' });
    const p = a.pkg || '';
    if (BY_PKG.has(p)) return BY_PKG.get(p);
    // 패키지 계열이 조금 다른 판(예: com.kakao.talk.lite)도 잡아요
    for (const [bp, b] of BY_PKG) { if (p.startsWith(bp + '.') || bp.startsWith(p + '.')) return b; }
    const n = norm(labelOf(a));
    if (n) {
      if (BY_LABEL.has(n)) return BY_LABEL.get(n);
      for (const k of LABEL_KEYS) { if (k.length >= 2 && n.includes(k)) return BY_LABEL.get(k); }
    }
    return genericBrand(a);
  }

  /* ── 그리기 ── */
  function drawMark(g, n, b) {
    const txt = String(b.mark || '·');
    const maxW = n * 0.74;
    let size = txt.length >= 6 ? n * 0.20 : txt.length >= 4 ? n * 0.25 : txt.length === 3 ? n * 0.30 : txt.length === 2 ? n * 0.34 : n * 0.42;
    g.textAlign = 'center'; g.textBaseline = 'middle';
    g.font = '800 ' + Math.round(size) + 'px ' + FONT;
    let w = g.measureText(txt).width;
    while (w > maxW && size > 7) { size *= 0.94; g.font = '800 ' + Math.round(size) + 'px ' + FONT; w = g.measureText(txt).width; }
    g.fillStyle = b.fg;
    g.fillText(txt, n / 2, n * 0.52);
  }

  function paint(g, n, a) {
    const b = brandOf(a);
    g.clearRect(0, 0, n, n);
    g.save();
    R(g, 0, 0, n, n, n * 0.225);
    g.clip();
    const gr = g.createLinearGradient(0, 0, n * 0.35, n);
    gr.addColorStop(0, b.bg2 || b.bg);
    gr.addColorStop(1, b.bg);
    g.fillStyle = gr; g.fillRect(0, 0, n, n);
    // 위쪽 은은한 빛 (실제 앱 아이콘처럼 살짝 입체로)
    const gl = g.createLinearGradient(0, 0, 0, n * 0.62);
    gl.addColorStop(0, 'rgba(255,255,255,.16)'); gl.addColorStop(1, 'rgba(255,255,255,0)');
    g.fillStyle = gl; g.fillRect(0, 0, n, n);
    g.restore();

    const sym = b.sym && SYM[b.sym];
    if (sym) {
      g.save();
      // 심볼이 아이콘 밖으로 나가지 않게
      R(g, n * 0.06, n * 0.06, n * 0.88, n * 0.88, n * 0.18);
      g.clip();
      try { sym(g, n, b); } catch (e) { drawMark(g, n, b); }
      g.restore();
    } else {
      drawMark(g, n, b);
    }
    // 아주 얇은 안쪽 테두리 (다크 아이콘이 배경에 묻히지 않게)
    R(g, 0.5, 0.5, n - 1, n - 1, n * 0.222);
    g.strokeStyle = 'rgba(255,255,255,.10)'; g.lineWidth = Math.max(1, n * 0.012); g.stroke();
    // 이름으로 그린 아이콘은 점 개수(1~3)를 이름 해시로 달리해 같은 글자·색이어도 구분되게
    if (b.generic) {
      const k = 1 + (hash(labelOf(a)) % 3);
      g.fillStyle = 'rgba(255,255,255,.62)';
      for (let i = 0; i < k; i++) circle(g, n / 2 + (i - (k - 1) / 2) * n * 0.075, n * 0.86, n * 0.024);
    }
    return b;
  }

  /* ── 캐시 (앱·크기마다 한 번만 그려요) ── */
  const CACHE = new Map();
  function canvasFor(a, n) {
    n = Math.max(24, Math.round(n || 96));
    const key = (a && a.pkg ? a.pkg : '') + '|' + labelOf(a) + '|' + n;
    let cv = CACHE.get(key);
    if (cv) return cv;
    cv = document.createElement('canvas'); cv.width = cv.height = n;
    paint(cv.getContext('2d'), n, a || {});
    if (CACHE.size > 320) { const k0 = CACHE.keys().next().value; CACHE.delete(k0); }
    CACHE.set(key, cv);
    return cv;
  }
  const URL_CACHE = new Map();
  function dataURL(a, n) {
    n = Math.max(24, Math.round(n || 96));
    const key = (a && a.pkg ? a.pkg : '') + '|' + labelOf(a) + '|' + n;
    let u = URL_CACHE.get(key);
    if (u) return u;
    u = canvasFor(a, n).toDataURL('image/png');
    // 글자 그림은 base64 가 canvas 보다 가볍게 (앱 150개 기준 메모리↓)
    if (n >= 90) CACHE.delete(key);
    if (URL_CACHE.size > 320) { const k0 = URL_CACHE.keys().next().value; URL_CACHE.delete(k0); }
    URL_CACHE.set(key, u);
    return u;
  }

  window.GrumIcons = {
    paint, canvasFor, dataURL, brandOf, markChar, SYM,
    brands: BRANDS, symNames: Object.keys(SYM)
  };
})();
