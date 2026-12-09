/* 구름 홈 — 인사 연습 (TSK-0004)
 * 말을 걸면 바로 본론으로 들어가지 않고, 인사부터 단계별로 받아주는 작은 상태 머신이에요.
 * 단계: idle -> greeted -> asked -> chatting
 *   idle     : 아직 아무 말도 안 받음
 *   greeted  : 인사를 받아줌 (인사말 한 번만)
 *   asked    : 안부를 한 번 물어봄
 *   chatting : 인사 단계 끝. 이후 말은 본 대화로 넘김(handoff)
 * 사용법:
 *   var g = GrumGreeting.create({ now: Date.now });
 *   var r = g.handle('안녕');  // { step:'greeted', reply:'안녕하세요, 구름이에요.', handoff:false }
 * 아직 화면(index.html)에는 연결하지 않은 독립 모듈이에요.
 */
(function (root) {
  'use strict';

  var GREET_RE = /안녕|하이|헬로|구름아|구름아~|hello|^hi$/i;
  var RESET_MS = 30000; // 30초 말이 없으면 처음부터 다시 인사

  var LINES = {
    greeted: ['안녕하세요, 구름이에요.', '안녕하세요! 불러 주셔서 반가워요.'],
    asked: ['오늘 하루는 어떠셨어요?', '지금 기분은 어떠세요?'],
    chatting: ['네, 말씀해 주세요.']
  };

  function pick(list, n) {
    return list[n % list.length];
  }

  function create(opts) {
    opts = opts || {};
    var now = typeof opts.now === 'function' ? opts.now : Date.now;
    var step = 'idle';
    var last = 0;
    var turn = 0;

    function result(reply, handoff) {
      return { step: step, reply: reply, handoff: !!handoff };
    }

    function handle(text) {
      var t = String(text == null ? '' : text).trim();
      var ts = now();
      if (!t) return result('', false);
      if (step !== 'idle' && ts - last > RESET_MS) step = 'idle';
      last = ts;
      turn += 1;

      if (step === 'idle') {
        if (GREET_RE.test(t)) {
          step = 'greeted';
          return result(pick(LINES.greeted, turn), false);
        }
        // 인사 없이 바로 본론이면 인사 단계를 건너뛰고 본 대화로 넘김
        step = 'chatting';
        return result('', true);
      }
      if (step === 'greeted') {
        step = 'asked';
        return result(pick(LINES.asked, turn), false);
      }
      if (step === 'asked') {
        step = 'chatting';
        return result(pick(LINES.chatting, turn), false);
      }
      return result('', true);
    }

    function reset() {
      step = 'idle';
      last = 0;
      turn = 0;
    }

    return {
      handle: handle,
      reset: reset,
      get step() { return step; }
    };
  }

  root.GrumGreeting = { create: create };
})(typeof window !== 'undefined' ? window : this);
