/* 구름 홈의 폰 쪽 다리 (아주 작아요)
   런처 화면(launcher.js)이 쓰는 것만 있어요: 햅틱 · 짧게 읽어 주기 · 한 번 듣기.
   무거운 음성 모델·AI 대화는 구름 앱(com.seacat.clover)이 맡아요. */
(function () {
  'use strict';
  const cap = window.Capacitor;
  const isApp = !!(cap && cap.isNativePlatform && cap.isNativePlatform());
  /* 실기기 native-bridge.js 는 Capacitor.Plugins.GrumNative 로만 넣어 줘요(registerPlugin 없음). */
  const P = !isApp ? null
    : (cap.Plugins && cap.Plugins.GrumNative) || (typeof cap.registerPlugin === 'function' ? (() => { try { return cap.registerPlugin('GrumNative'); } catch (e) { return null; } })() : null);

  window.Native = {
    isApp,

    /* 짧은 진동: 1 = 살짝, 2 = 보통, 3 = 조금 세게 */
    haptic(level) {
      if (!level) return;
      try { if (navigator.vibrate) navigator.vibrate([0, 8, 18, 35][level] || 8); } catch (e) { }
    },

    /* 짧은 안내 읽기 (폰 기본 음성) */
    async speak(text, opt) {
      const t = String(text == null ? '' : text);
      if (!t) return;
      if (P) {
        try { await P.speak({ text: t, rate: (opt && opt.rate) || 1, pitch: (opt && opt.pitch) || 1 }); return; } catch (e) { }
      }
      try {
        if ('speechSynthesis' in window) {
          const u = new SpeechSynthesisUtterance(t.slice(0, 180));
          u.lang = 'ko-KR'; u.rate = (opt && opt.rate) || 1.02;
          speechSynthesis.speak(u);
        }
      } catch (e) { }
    },

    async stopSpeaking() {
      try { if (P) await P.stop(); } catch (e) { }
      try { if ('speechSynthesis' in window && speechSynthesis.cancel) speechSynthesis.cancel(); } catch (e) { }
    },

    /* 한 번 듣고 알아들은 말을 돌려줘요 (없으면 빈 글) */
    async listenOnce() {
      if (P) {
        try { const r = await P.listenOnce({ lang: 'ko-KR' }); return String((r && r.text) || '').trim(); } catch (e) { return ''; }
      }
      const R = window.SpeechRecognition || window.webkitSpeechRecognition;
      if (!R) return '';
      return new Promise(res => {
        try {
          const r = new R(); r.lang = 'ko-KR'; r.interimResults = false; r.continuous = false;
          r.onresult = ev => res(String([...ev.results].map(x => x[0].transcript).join(' ')).trim());
          r.onerror = () => res('');
          r.onend = () => res('');
          r.start();
        } catch (e) { res(''); }
      });
    }
  };
})();
