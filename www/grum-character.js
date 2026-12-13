/* 🐱 GrumCharacter — 레이어 그림을 겹쳐 살아 움직이게 하는 캐릭터 엔진 (외부 라이브러리 없음)
   캐릭터 교체 = characters/<id>/ 폴더(manifest.json + PNG 레이어)만 바꾸면 돼요.

   const rig = await GrumCharacter.mount(el, { base: 'characters/jelly-cat/' });
   rig.setMood('happy' | 'sad' | 'joy' ...)   // 감정 → 표정 + 몸짓 (manifest.moods / aliases)
   rig.talk(true|false)  rig.say(text)         // 입 움직이기 (say 는 글자 수만큼)
   rig.wave(ms)  rig.jump()  rig.pat()  rig.look(x,y)   // x,y: -1~1
   rig.walk(true|false)  // 제자리 걸음(다리 번갈아 들기·통통 튀기)
   GrumCharacter.walker({ size, bottom, targets })  // 화면 위를 몇 걸음씩 걸어 다니는 작은 캐릭터
   rig.destroy()
   숨쉬기 · 둥실 · 눈 깜빡임 · 꼬리 흔들기 · 팔다리 흔들기는 저절로 움직여요.
   prefers-reduced-motion 이면 움직임을 줄여요. 화면 밖·숨김 탭에서는 쉬어요. */
(function (root) {
  'use strict';
  const reduce = () => { try { return matchMedia('(prefers-reduced-motion: reduce)').matches; } catch (e) { return false; } };
  const cache = {};
  async function loadPack(base, file) {
    base = base.replace(/\/?$/, '/'); const key = base + (file || 'manifest.json');
    if (!cache[key]) cache[key] = fetch(key).then(r => { if (!r.ok) throw new Error('manifest ' + r.status); return r.json(); });
    return cache[key];
  }
  const img = (src, cls) => { const i = new Image(); i.src = src; i.alt = ''; i.draggable = false; i.className = 'gc-l' + (cls ? ' ' + cls : ''); return i; };
  const div = (cls) => { const d = document.createElement('div'); d.className = cls; return d; };
  let styled = false;
  function style() {
    if (styled) return; styled = true;
    const s = document.createElement('style');
    s.textContent = '.gc-root{position:relative;width:100%;height:100%;user-select:none;-webkit-user-select:none;touch-action:manipulation}' +
      '.gc-stage{position:absolute;left:50%;top:50%;transform:translate(-50%,-50%)}' +
      '.gc-g,.gc-l{position:absolute;left:0;top:0;width:100%;height:100%;pointer-events:none;will-change:transform}' +
      '.gc-l{-webkit-user-drag:none;object-fit:fill}.gc-hide{visibility:hidden}';
    document.head.appendChild(s);
  }

  async function mount(el, opt) {
    opt = opt || {};
    const base = (opt.base || 'characters/jelly-cat/').replace(/\/?$/, '/');
    const M = await loadPack(base, opt.manifest);
    style();
    const [CW, CH] = M.canvas;
    const pct = (p) => (p[0] / CW * 100).toFixed(2) + '% ' + (p[1] / CH * 100).toFixed(2) + '%';
    const rootEl = div('gc-root'); const stage = div('gc-stage'); rootEl.appendChild(stage);
    const pet = div('gc-g gc-pet'); const head = div('gc-g gc-head'); const face = div('gc-g gc-face');
    head.style.transformOrigin = pct(M.headPivot); head.style.zIndex = '2';
    const L = {};
    for (const l of M.layers) {
      const i = img(base + l.src); if (l.pivot) i.style.transformOrigin = pct(l.pivot); L[l.id] = i;
      if (l.group === 'root') { if (opt.glow !== false) stage.appendChild(i); }
      else if (l.group === 'head') head.appendChild(i); else pet.appendChild(i);
    }
    // 얼굴: 기본(눈·코·수염) + 입 + 표정 한 장
    const baseFace = M.face.base.map(s => img(base + s)); baseFace.forEach(i => face.appendChild(i));
    const mouths = {}; for (const k in M.face.mouths) { mouths[k] = img(base + M.face.mouths[k], 'gc-hide'); face.appendChild(mouths[k]); }
    const exprImg = img('', 'gc-hide'); face.appendChild(exprImg);
    const preload = []; for (const k in M.expressions) if (M.expressions[k]) { const p = new Image(); p.src = base + M.expressions[k]; preload.push(p); }
    head.appendChild(face); pet.appendChild(head); stage.appendChild(pet);
    if (opt.glowFx !== false) pet.style.filter = 'drop-shadow(0 0 ' + (opt.glowPx || 5) + 'px ' + M.glow.color + ') drop-shadow(0 0 ' + ((opt.glowPx || 5) * 3) + 'px ' + M.glow.outer + ')';
    el.appendChild(rootEl);

    function fit() {
      const w = el.clientWidth || CW, h = el.clientHeight || CH, k = Math.min(w / CW, h / CH) * (opt.scale || 1);
      stage.style.width = CW * k + 'px'; stage.style.height = CH * k + 'px';
    }
    fit();
    const ro = root.ResizeObserver ? new ResizeObserver(fit) : null; if (ro) ro.observe(el);

    const st = { walking: false, mood: 'neutral', moodUntil: 0, moodBase: 'neutral', face: 'neutral', talkUntil: 0, talking: false, mouth: '', mouthT: 0,
      blinkAt: performance.now() + 1500, blinkUntil: 0, waveUntil: 0, jumpV: 0, jumpY: 0, patUntil: 0, lx: 0, ly: 0, tx: 0, ty: 0, t0: performance.now(), last: 0, alive: true, vis: true };
    const moodOf = (k) => { k = M.aliases[k] || k; return M.moods[k] ? k : 'neutral'; };
    function showFace() {
      const blink = performance.now() < st.blinkUntil;
      let key = st.face;
      if (st.talking && !/^(sad|pout|sleepy)$/.test(key)) key = 'neutral';
      let src = '';
      if (blink && key !== 'closed' && key !== 'happy' && key !== 'sleepy' && key !== 'bigsmile' && key !== 'excited') src = M.face.blink;
      else if (key !== 'neutral' && M.expressions[key]) src = M.expressions[key];
      const useExpr = !!src;
      if (useExpr) { const full = base + src; if (exprImg.dataset.s !== full) { exprImg.src = full; exprImg.dataset.s = full; } exprImg.classList.remove('gc-hide'); }
      else exprImg.classList.add('gc-hide');
      baseFace.forEach(i => i.classList.toggle('gc-hide', useExpr));
      for (const k in mouths) mouths[k].classList.toggle('gc-hide', useExpr || st.mouth !== k);
    }
    function setMood(k, ms) {
      k = moodOf(k); st.mood = k; st.moodUntil = ms ? performance.now() + ms : 0; if (!ms) st.moodBase = k;
      const m = M.moods[k]; st.face = m.face || 'neutral';
      if (m.jump) jump(); if (m.kick) st.jumpV = Math.max(st.jumpV, 0.25);
      showFace();
    }
    function jump(p) { if (st.jumpY <= 0.01) st.jumpV = p || 1; }
    function talk(on, ms) { st.talking = !!on; st.talkUntil = on ? performance.now() + (ms || 60000) : 0; if (!on) { st.mouth = ''; showFace(); } }
    const say = (text) => talk(true, Math.min(12000, 700 + String(text || '').length * 85));
    const wave = (ms) => { st.waveUntil = performance.now() + (ms || 1600); if (!L.arm_r) { setMood('happy', ms || 1600); jump(0.6); } };   // 팔 레이어가 없는 정면 그림은 기쁘게 통 튀어요
    const pat = () => { st.patUntil = performance.now() + 1200; setMood('happy', 2200); };
    const walk = (on) => { st.walking = !!on; };
    const look = (x, y) => { st.tx = Math.max(-1, Math.min(1, x || 0)); st.ty = Math.max(-1, Math.min(1, y || 0)); };

    const R = (e, rot, tx, ty, sx, sy) => { e.style.transform = 'translate(' + (tx || 0).toFixed(2) + '%,' + (ty || 0).toFixed(2) + '%) rotate(' + (rot || 0).toFixed(2) + 'deg) scale(' + (sx || 1).toFixed(4) + ',' + (sy || sx || 1).toFixed(4) + ')'; };
    function frame(now) {
      if (!st.alive) return; requestAnimationFrame(frame);
      if (!st.vis || document.hidden) return;
      if (now - st.last < (opt.fpsMs || 33)) return;
      const dt = Math.min(0.06, (now - (st.last || now)) / 1000); st.last = now;
      const t = (now - st.t0) / 1000, calm = reduce() ? 0.3 : 1;
      if (st.moodUntil && now > st.moodUntil) { st.moodUntil = 0; setMood(st.moodBase); }
      const m = M.moods[st.mood] || M.moods.neutral, sp = m.speed || 1;
      // 눈 깜빡임 (가끔 두 번)
      if (now > st.blinkAt) { st.blinkUntil = now + 130; st.blinkAt = now + (Math.random() < 0.2 ? 260 : 2200 + Math.random() * 3200); }
      // 입
      if (st.talking && now > st.talkUntil) talk(false);
      if (st.talking && now > st.mouthT) { st.mouth = ['ah', 'oh', '', 'ah', 'smile'][Math.floor(Math.random() * 5)]; st.mouthT = now + 90 + Math.random() * 110; }
      showFace();
      // 점프(스프링)
      st.jumpY += st.jumpV * dt * 9; st.jumpV -= dt * 9; if (st.jumpY < 0) { st.jumpY = 0; st.jumpV = 0; }
      st.lx += (st.tx - st.lx) * Math.min(1, dt * 4); st.ly += (st.ty - st.ly) * Math.min(1, dt * 4);
      const W = st.walking, ph = t * 9.5;   // 걸음: 1초에 약 3걸음
      const bob = W ? -Math.abs(Math.sin(ph)) * 3.2 * calm : Math.sin(t * 1.6 * sp) * 1.6 * (m.bob || 1) * calm;
      const breath = 1 + Math.sin(t * 2.1 * sp) * 0.018 * calm;
      const patting = now < st.patUntil ? Math.sin(t * 18) * 0.03 : 0;
      const sway = W ? Math.sin(ph) * 3.5 : Math.sin(t * 0.9 * sp) * 1.5;
      R(pet, sway * calm + st.lx * 3, st.lx * 2, bob - st.jumpY * 9 + (m.sink || 0) * 0.3, 1 + patting, 1 - patting);
      if (L.body) R(L.body, 0, 0, 0, 2 - breath, breath);
      if (M.headMotion !== false) R(head, (m.tilt || 0) + Math.sin(t * 1.1 * sp + 1) * 2.2 * calm + st.lx * 6, st.lx * 1.5, st.ly * 1.2 + (breath - 1) * -30);
      R(face, 0, st.lx * (M.headMotion === false ? 1.2 : 2.2), st.ly * 0.8 + (M.headMotion === false ? (1 - breath) * 20 : 0));
      if (L.tail) R(L.tail, Math.sin(t * (W ? 6 : 3.2) * sp) * 12 * (m.tail || 1) * calm);
      if (W) { const a = Math.sin(ph); if (L.leg_l) R(L.leg_l, 0, 0, -Math.max(0, a) * 4.5); if (L.leg_r) R(L.leg_r, 0, 0, -Math.max(0, -a) * 4.5); }
      else { const kick = m.kick ? Math.sin(t * 7) * 10 : Math.sin(t * 2 * sp) * 3; if (L.leg_l) R(L.leg_l, kick * calm); if (L.leg_r) R(L.leg_r, -kick * calm); }
      const sw = Math.sin(t * 2.4 * sp) * 9 * (m.arms || 0.4) * calm;
      if (L.arm_l) R(L.arm_l, -sw);
      if (L.arm_r) { const waving = now < st.waveUntil; L.arm_r.style.zIndex = waving ? '3' : '';
        if (waving) R(L.arm_r, -55 + Math.sin(t * 14) * 18); else R(L.arm_r, sw + (st.mood === 'surprised' ? -35 : 0)); }
    }
    requestAnimationFrame(frame);
    let io = null; if (root.IntersectionObserver) { io = new IntersectionObserver(es => { st.vis = es[0].isIntersecting; }); io.observe(rootEl); }
    setMood(opt.mood || 'neutral');
    const destroy = () => { st.alive = false; if (ro) ro.disconnect(); if (io) io.disconnect(); rootEl.remove(); };
    return { manifest: M, el: rootEl, setMood, talk, say, wave, jump, pat, look, walk, destroy, state: () => ({ mood: st.mood, face: st.face, talking: st.talking }) };
  }
  /* 🐾 walker: 화면 위 작은 캐릭터가 가끔 몇 걸음씩 걷고, targets 를 누르면 그 근처까지 걸어와요.
     opt: base, size(px, 기본 56), bottom(px, 처음 높이), targets(CSS 선택자), roam(true), speed(px/초), zIndex */
  async function walker(opt) {
    opt = opt || {};
    const size = opt.size || 56, speed = opt.speed || 70;
    const box = document.createElement('div');
    box.className = 'gc-walker';
    box.style.cssText = 'position:fixed;left:0;top:0;width:' + size + 'px;height:' + Math.round(size * 1.6) + 'px;z-index:' + (opt.zIndex || 40) + ';pointer-events:auto;touch-action:none;will-change:transform';
    document.body.appendChild(box);
    const rig = await mount(box, { base: opt.base || 'characters/jelly-cat/', glowPx: 2, fpsMs: 40 });
    const H = Math.round(size * 1.6), vw = () => innerWidth, vh = () => innerHeight;
    let x = opt.x != null ? opt.x : vw() * (0.25 + Math.random() * 0.5) - size / 2;
    let y = vh() - H - (opt.bottom != null ? opt.bottom : 96);
    let tx = x, ty = y, roamAt = performance.now() + 4000, alive = true, last = 0;
    const place = () => { box.style.transform = 'translate(' + x.toFixed(1) + 'px,' + y.toFixed(1) + 'px)'; };
    const clampX = v => Math.max(4, Math.min(vw() - size - 4, v)), clampY = v => Math.max(40, Math.min(vh() - H - 8, v));
    function goTo(px, py, why) { tx = clampX(px - size / 2); ty = clampY(py - H * 0.85); if (why === 'call') rig.setMood('happy', 2500); }
    function tick(now) {
      if (!alive) return; requestAnimationFrame(tick);
      const dt = Math.min(0.05, (now - (last || now)) / 1000); last = now;
      if (document.hidden) return;
      const dx = tx - x, dy = ty - y, d = Math.hypot(dx, dy);
      if (d > 1.5) {
        const k = Math.min(1, speed * dt / d); x += dx * k; y += dy * k; rig.walk(true);
        rig.el.style.transform = dx < -1 ? 'scaleX(-1)' : '';   // 걷는 쪽으로 몸을 살짝 기울여요
      } else {
        rig.walk(false);
        if (opt.roam !== false && now > roamAt && !reduce()) {   // 가끔 몇 걸음만
          const steps = (Math.random() < 0.5 ? -1 : 1) * (size * (0.5 + Math.random() * 1.1));
          tx = clampX(x + steps); roamAt = now + 7000 + Math.random() * 9000;
        }
      }
      place();
    }
    place(); requestAnimationFrame(tick);
    const onDown = (e) => {
      if (!opt.targets) return;
      const t = e.target && e.target.closest && e.target.closest(opt.targets);
      if (!t || box.contains(t)) return;
      const r = t.getBoundingClientRect(); const side = r.left + r.width / 2 > vw() / 2 ? -1 : 1;
      goTo(r.left + r.width / 2 + side * (r.width / 2 + size * 0.4), r.top + r.height, 'call'); roamAt = performance.now() + 12000;
    };
    document.addEventListener('pointerdown', onDown, true);
    box.addEventListener('click', () => rig.pat());
    addEventListener('resize', () => { x = clampX(x); y = clampY(y); tx = clampX(tx); ty = clampY(ty); });
    return { rig, el: box, goTo, destroy: () => { alive = false; document.removeEventListener('pointerdown', onDown, true); rig.destroy(); box.remove(); } };
  }
  // 저장된 선택: localStorage['grum.character'] = 'jelly-cat' | 'classic'
  const current = () => { try { return localStorage.getItem('grum.character') || 'jelly-cat'; } catch (e) { return 'jelly-cat'; } };
  root.GrumCharacter = { mount, walker, loadPack, current, set: (id) => { try { localStorage.setItem('grum.character', id); } catch (e) {} } };
})(typeof window !== 'undefined' ? window : globalThis);

/* ── 앱에 붙이기 ────────────────────────────────────────────────────
   ACTIVE: 지금 쓰는 캐릭터. app/scripts/apply-character.mjs 가 이 줄을 바꿔요.
   - 'classic' 이 아니면: 예전 파란 색 입히기(hue-rotate·#rpTint)를 끄고 캐릭터 본래 색을 보여 줘요.
   - 구름이 방(room.js)이 열리면 3D 몸은 숨기고 이 레이어 캐릭터를 그 자리에 띄워요(감정·손 흔들기·점프·말하기 연동).
     room.js 는 건드리지 않고 window.GrumRoom 이 내주는 상태만 읽어요. */
(function () {
  'use strict';
  const ACTIVE = 'jelly-cat'; // @grum-character-active
  if (typeof document === 'undefined') return;
  const html = document.documentElement;
  if (ACTIVE === 'classic') return;
  html.setAttribute('data-char', ACTIVE);
  const css = document.createElement('style');
  css.textContent = 'html[data-char] .petav,html[data-char] .petav img,html[data-char] #redpet .rp-body,html[data-char] .acctav img,html[data-char] .rp-body img{filter:none!important}' +
    'html[data-char] .petav{filter:drop-shadow(0 4px 10px rgba(255,160,120,.28))!important}' +
    '.gc-room{position:absolute;left:30%;right:30%;top:16%;bottom:30%;pointer-events:none;z-index:2}';
  (document.head || html).appendChild(css);

  const base = 'characters/' + ACTIVE + '/';
  let rig = null, mounting = false, last = { mood: '', wave: 0, jump: 0 };
  const talking = () => {
    try { if (window.speechSynthesis && speechSynthesis.speaking) return true; } catch (e) {}
    try { for (const a of document.querySelectorAll('audio')) if (!a.paused && !a.ended) return true; } catch (e) {}
    return false;
  };
  async function roomTick() {
    const R = window.GrumRoom, host = document.getElementById('roomStage');
    if (!R || !host || !window.GrumCharacter) return;
    let s = null; try { s = R._st && R._st(); } catch (e) {}
    const state = (() => { try { return R.state(); } catch (e) { return {}; } })();
    if (!s || !state.inited) return;
    if (s.pet && s.pet.visible) s.pet.visible = false;   // 3D 몸은 숨겨요(받침·빛 기둥은 그대로)
    if (!rig && !mounting) {
      mounting = true;
      try { const box = document.createElement('div'); box.className = 'gc-room'; host.appendChild(box); rig = await GrumCharacter.mount(box, { base, glowPx: 6 }); }
      catch (e) { console.warn('[GrumCharacter] room', e); }
      mounting = false;
    }
    if (!rig) return;
    if (state.mood && state.mood !== last.mood) { last.mood = state.mood; rig.setMood(state.mood); }
    if (s.wave > 0 && !last.wave) rig.wave(1600); last.wave = s.wave > 0 ? 1 : 0;
    if (s.jump > 0.5 && !last.jump) rig.jump(); last.jump = s.jump > 0.5 ? 1 : 0;
    const on = talking(); if (on !== rig.state().talking) rig.talk(on);
    if (s.lookT) rig.look(s.lookT.x || 0, -(s.lookT.y || 0));
  }
  setInterval(() => { if (document.getElementById('roomStage')) roomTick(); }, 200);

  // 🐾 홈 화면(런처): 작은 구름이가 가끔 몇 걸음씩 걷고, 앱을 누르면 그 근처로 걸어와요.
  //    끄기: localStorage['grum.walker'] = 'off' · 위젯 태양계 창(?solar=1)에서는 안 나와요.
  function startWalker() {
    try { if (localStorage.getItem('grum.walker') === 'off') return; } catch (e) {}
    if (/[?&]solar=1/.test(location.search) || !document.getElementById('dock') || !window.GrumCharacter) return;
    GrumCharacter.walker({ base, size: 46, bottom: 118, targets: 'button.app, #dock .app', zIndex: 30 })
      .then(w => { w.el.style.pointerEvents = 'none'; window.GrumWalker = w; })
      .catch(e => console.warn('[GrumCharacter] walker', e));
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', () => setTimeout(startWalker, 800)); else setTimeout(startWalker, 800);
  window.GrumCharacterActive = ACTIVE;
})();
