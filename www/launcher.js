/* 🪐 구름 홈 (홀로그램 런처)
   익숙한 안드로이드 홈 위에 홀로그램 빛 · 행성 궤도 앱 서랍 · 커맨드 링 · 음성/손 제스처를 얹었어요.
   그림·3D 파일 없이 CSS와 Canvas만 써서 앱 묶음(25.5MB 한도)에 부담을 주지 않아요. */
(function () {
  'use strict';
  const $ = id => document.getElementById(id);
  const cap = window.Capacitor;
  const isNative = !!(cap && cap.isNativePlatform && cap.isNativePlatform());
  /* 플러그인 연결도 하나가 실패해도 나머지 화면은 그대로 뜨게 따로 감싸요.
     (실기기 WebView 에서 registerPlugin 이 예외를 던져 화면이 통째로 비는 일 방지) */
  /* 플러그인 찾기: 실기기 WebView 의 native-bridge.js 는 `Capacitor.Plugins.<이름>` 만 넣어 주고
     `registerPlugin` 함수는 없어요. 그래서 두 길을 다 열어 둬요(있으면 Plugins 를 먼저).
     (isPluginAvailable 은 bridge 구현에 따라 false 일 수 있어서 쓰지 않아요.) */
  const plug = name => {
    if (!cap) return null;
    if (cap.Plugins && cap.Plugins[name]) return cap.Plugins[name];
    if (typeof cap.registerPlugin === 'function') {
      try { return cap.registerPlugin(name); } catch (e) { }
    }
    return null;
  };
  let L = null, OV = null, WPLUG = null, UP = null;
  try { L = isNative ? plug('GrumLauncher') : null; } catch (e) { console.error('[구름 홈] GrumLauncher 연결 실패', e); }
  try { OV = isNative ? plug('GrumOverlay') : null; } catch (e) { console.error('[구름 홈] GrumOverlay 연결 실패', e); }
  try { WPLUG = isNative ? plug('GrumWidgets') : null; } catch (e) { console.error('[구름 홈] GrumWidgets 연결 실패', e); }
  try { UP = isNative ? plug('GrumUpdate') : null; } catch (e) { console.error('[구름 홈] GrumUpdate 연결 실패', e); }
  /* 🪐 (v1.0.23) 태양계 위젯 모드: 아무 홈 화면(One UI 등)에 올린 「구름이」 위젯을 누르면
     투명 창(SolarActivity)이 이 화면을 ?solar=1 로 열어요. 태양계만 떠서 뒤의 홈 화면이 그대로 비쳐요. */
  const SOLAR_MODE = /[?&]solar=1(&|$)/.test(String(location.search || ''));
  let SP = null;
  try { SP = (isNative && SOLAR_MODE) ? plug('GrumSolar') : null; } catch (e) { }

  /* ── 버전 (설정·업데이트 표시에 써요) ── */
  const GRUM_VERSION = '1.0.25';   // (v1.0.25) 위젯 자리에서 그대로 펼쳐지는 태양계 하나 (위젯 그림은 펼친 동안 숨겨요)

  /* 🔒 화면 고정(놀이 잠금)
     켜져 있으면 좌우 페이지 넘기기·앱 서랍(아래→위)·쓸어내리기 같은 **모든 화면 전환 손짓**을 잠가요.
     그동안 우주에서만 놀 수 있고(🏓 핑퐁 · 🕳️ 블랙홀 골인), 🔒 단추와 ⚙ 설정만 눌려요. */
  const LOCK = { on: false };

  const S = {
    apps: [], byPkg: new Map(), use: {}, pin: [], dockPin: [], q: '', cat: '',
    view: 'home', dview: 'orbit', time24: true, spin: true, ready: false, demo: false,
    weather: null, brief: '', defaultHome: false, orbfilter: '', listening: false,
    orb: null, fxOn: true, sats: null, satCache: null, recent: [], fnames: {}, notif: {},
    // 🪐 순환 멀티 페이지: 자유 배치 홈
    pages: 3, page: 1, layout: null, grid: { cols: 4, rows: 5 }, size: 'narrow', layouts: {},
    icon: { shape: 'squircle', size: 1, alpha: 1 }, memo: '', cal: null
  };
  const K = { apps: 'holo.apps.v2', use: 'holo.use.v1', pin: 'holo.pin.v1', dock: 'holo.dock.v1', opt: 'holo.opt.v1', icoAt: 'holo.ico.at.v1', orb: 'holo.orb.v1', recent: 'holo.recent.v1', sats: 'holo.sats.v1', fname: 'holo.fname.v1', layout: 'holo.layout.v2', iconopt: 'holo.icon.v1', memo: 'holo.memo.v1', cal: 'holo.cal.v1' };
  /* 🔒 배치 보존: 앱/화면(OTA) 업데이트가 와도 이 키의 내용은 지우거나 기본값으로 덮지 않아요.
     · 'holo.layout.v2' 는 그대로 두고(기존 주인 배치를 살리려고), 안쪽 형식만 v4로 넓혀 읽어요.
     · 처음 설치처럼 저장된 배치가 '정말 없을 때'만 빈 배치를 만들어요. */
  const LAYOUT_VER = 4;
  const store = {
    get(k, d) { try { const v = localStorage.getItem(k); return v ? JSON.parse(v) : d; } catch (e) { return d; } },
    set(k, v) { try { localStorage.setItem(k, JSON.stringify(v)); } catch (e) { } },
    del(k) { try { localStorage.removeItem(k); } catch (e) { } }
  };

  /* ── 내장(구름 안) 앱 ── */
  const BUILT = [
    { pkg: 'grum://chat', label: '구름', kind: 'grum', glyph: '☁️', built: 'chat' },
    { pkg: 'grum://sword', label: '소드 월드', kind: 'grum', glyph: '⚔️', built: 'sword' },
    { pkg: 'grum://note', label: '노트 스페이스', kind: 'grum', glyph: '📝', built: 'note' },
    { pkg: 'grum://ring', label: '커맨드 링', kind: 'grum', glyph: '🪐', built: 'ring' }
  ];

  /* ── 이름 → 패키지 (말로 시킬 때) ── */
  const ALIAS = {
    '구름': ['grum://chat'], '구름아': ['grum://chat'], '소드월드': ['grum://sword'], '소드': ['grum://sword'],
    '노트': ['grum://note'], '노트스페이스': ['grum://note'],
    '유튜브': ['com.google.android.youtube'], '유튜브뮤직': ['com.google.android.apps.youtube.music'],
    '음악': ['com.google.android.apps.youtube.music', 'com.sec.android.app.music'], '노래': ['com.google.android.apps.youtube.music', 'com.sec.android.app.music'],
    '카톡': ['com.kakao.talk'], '카카오톡': ['com.kakao.talk'],
    '인스타': ['com.instagram.android'], '인스타그램': ['com.instagram.android'],
    '크롬': ['com.android.chrome'], '인터넷': ['com.sec.android.app.sbrowser', 'com.android.chrome'],
    '네이버': ['com.nhn.android.search'], '메일': ['com.nhn.android.mail', 'com.google.android.gm'],
    '네이버메일': ['com.nhn.android.mail'], '지메일': ['com.google.android.gm'],
    '네이버지도': ['com.nhn.android.nmap'], '카카오맵': ['net.daum.android.map'], '지도': ['com.nhn.android.nmap', 'com.google.android.apps.maps', 'net.daum.android.map'],
    '티맵': ['com.skt.tmap.ku'], '카메라': ['com.sec.android.app.camera'],
    '갤러리': ['com.sec.android.gallery3d'], '사진': ['com.sec.android.gallery3d'], '사진첩': ['com.sec.android.gallery3d'],
    '전화': ['com.samsung.android.dialer', 'com.google.android.dialer'],
    '문자': ['com.samsung.android.messaging', 'com.google.android.apps.messaging'], '메시지': ['com.samsung.android.messaging', 'com.google.android.apps.messaging'],
    '캘린더': ['com.samsung.android.calendar', 'com.google.android.calendar'], '달력': ['com.samsung.android.calendar', 'com.google.android.calendar'],
    '시계': ['com.sec.android.app.clockpackage', 'com.google.android.deskclock'], '알람': ['com.sec.android.app.clockpackage', 'com.google.android.deskclock'],
    '계산기': ['com.sec.android.app.popupcalculator', 'com.google.android.calculator'],
    '삼성노트': ['com.samsung.android.app.notes'], '설정': ['com.android.settings'], '플레이스토어': ['com.android.vending'],
    '넷플릭스': ['com.netflix.mediaclient'], '토스': ['viva.republica.toss'], '당근': ['com.towneers.www'], '당근마켓': ['com.towneers.www'],
    '쿠팡': ['com.coupang.mobile'], '배민': ['com.baemin.order'], '배달의민족': ['com.baemin.order'],
    '카카오페이': ['com.kakao.pay'], '유튜브뮤직': ['com.google.android.apps.youtube.music']
  };
  /* 한글↔영문 앱 별칭 — 라벨에 이 낱말이 들어 있으면 그 앱으로 봐요.
     (클로드→Claude, 피클→Pickle, 제미나이→Gemini … 처럼 이름이 달라도 찾아지게) */
  const ALIAS_LABEL = {
    '클로드': ['claude', '클로드'], 'claude': ['claude', '클로드'],
    '피클': ['pickle', '피클'], 'pickle': ['pickle', '피클'],
    '제미나이': ['gemini', '제미나이'], '제미니': ['gemini', '제미나이'], 'gemini': ['gemini', '제미나이'],
    '지피티': ['chatgpt', 'gpt', '지피티'], '챗지피티': ['chatgpt', 'gpt'], '챗gpt': ['chatgpt'], 'chatgpt': ['chatgpt'], 'gpt': ['gpt', 'chatgpt'],
    '카톡': ['카카오톡', 'kakaotalk'], '카카오톡': ['카카오톡', 'kakaotalk'], 'kakao': ['카카오톡', 'kakaotalk'],
    '유튜브': ['youtube', '유튜브'], 'youtube': ['youtube', '유튜브'],
    '유튜브뮤직': ['youtubemusic', '유튜브뮤직'], 'youtubemusic': ['youtubemusic', '유튜브뮤직'],
    '인스타': ['instagram', '인스타그램'], '인스타그램': ['instagram', '인스타그램'], 'instagram': ['instagram', '인스타그램'],
    '네이버': ['naver', '네이버'], '네이붜': ['naver', '네이버'], 'naver': ['naver', '네이버'],
    '넷플릭스': ['netflix'], 'netflix': ['netflix'],
    '토스': ['toss'], 'toss': ['toss'],
    '당근': ['당근', 'karrot', 'daangn'], '당근마켓': ['당근', 'karrot'],
    '쿠팡': ['coupang'], 'coupang': ['coupang'],
    '배민': ['배달의민족', 'baemin'], '배달의민족': ['배달의민족', 'baemin'],
    '슬랙': ['slack'], 'slack': ['slack'], '노션': ['notion'], 'notion': ['notion'],
    '깃허브': ['github'], 'github': ['github'],
    '지메일': ['지메일', 'gmail'], 'gmail': ['gmail', '지메일'],
    '캘린더': ['캘린더', 'calendar'], '달력': ['캘린더', 'calendar'],
    '설정': ['설정', 'settings'], '계산기': ['계산기', 'calculator'], '카메라': ['카메라', 'camera'],
    '전화': ['전화', 'phone', 'dialer'], '전화걸기': ['전화', 'phone', 'dialer'],
    '문자': ['메시지', 'messages', 'sms'], '메시지': ['메시지', 'messages'],
    '갤러리': ['갤러리', 'gallery'], '사진': ['갤러리', 'gallery', 'photo'],
    '크롬': ['크롬', 'chrome'], 'chrome': ['크롬', 'chrome'],
    '삼성인터넷': ['인터넷', 'browser'], '인터넷': ['인터넷', 'browser'],
    '지도': ['지도', 'maps'], '네이버지도': ['지도', 'maps', 'nmap'], '카카오맵': ['지도', 'maps', 'kakaomap'],
    '소드월드': ['소드월드', 'sword'], '스레드': ['threads'], '디스코드': ['discord'], '줌': ['zoom'],
    '스포티파이': ['spotify'], 'spotify': ['spotify'], '멜론': ['멜론', 'melon'], '웨이브': ['웨이브', 'wavve'],
    '무신사': ['무신사'], '번개장터': ['번개장터'], '리디': ['리디', 'ridi'], '교보': ['교보'],
    '알리': ['aliexpress', '알리'], '테무': ['temu'], '오늘의집': ['오늘의집'], '직방': ['직방'],
    '정부24': ['정부24', 'gov24'], '토스증권': ['증권', 'tosssec'], '성대발성랩': ['성대', '발성'],
    '구름핏': ['구름핏', '핏'], '핏': ['핏', '구름핏']
  };
  const KIND_EMOJI = { phone: '📞', sms: '💬', camera: '📷', browser: '🌐', store: '🛍', video: '▶️', music: '🎵', gallery: '🖼', mail: '✉️', map: '🗺', calendar: '📅', settings: '⚙️', clock: '⏰', calc: '🧮', grum: '☁️', app: '◈' };
  // 미리보기(웹)에서도 진짜 앱처럼 보이게 쓰는 색 (폰에서는 실제 아이콘이 와요)
  const DEMO_COLOR = { phone: '#3fcf5a', sms: '#34c759', camera: '#5b6b7c', gallery: '#ff9f0a', browser: '#2f8fff', settings: '#8a8f98', clock: '#2b2f36', calc: '#ff9f0a', calendar: '#ff453a', map: '#2ea44f', video: '#ff375f', music: '#fa2e46', mail: '#2f7cf6', store: '#34a853', app: '#5b6bff', grum: '#57c8e6' };
  const KIND_NAME = { phone: '전화', sms: '메시지', camera: '카메라', browser: '인터넷', store: '스토어', video: '영상', music: '음악', gallery: '사진', mail: '메일', map: '지도', calendar: '일정', settings: '설정', clock: '시계', calc: '계산', grum: '구름', app: '앱' };

  /* ── 작은 도우미 ── */
  const esc = s => String(s == null ? '' : s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const norm = s => String(s || '').toLowerCase().replace(/[^0-9a-z가-힣]/g, '');

  /* ── 🔤 한글↔영문 앱 이름 사전 (v1.0.8) ──
     폰에 깔린 앱 라벨은 영어인데("YouTube", "Spotify") 주인은 한글로 부르니까,
     한글 이름·줄임말을 영어 이름·패키지와 이어 두고 앱 서랍 검색과 상단 검색 양쪽에서 같이 써요.
     형식: '한글,줄임,별칭 | english,english | 패키지,패키지' (없는 칸은 비워요) */
  const KO_APPS = [
    // ── 소셜·메신저 ──
    '유튜브,유튭,유튜부,유튜버,유튜브앱|youtube|com.google.android.youtube',
    '유튜브뮤직,유튭뮤직,유뮤,유튜브뮤직앱|youtubemusic|com.google.android.apps.youtube.music',
    '유튜브키즈,유키즈|youtubekids|com.google.android.apps.youtube.kids',
    '유튜브스튜디오|youtubestudio|com.google.android.apps.youtube.creator',
    '인스타,인스타그램,인스타앱,인스타램|instagram|com.instagram.android',
    '페북,페이스북,페북앱|facebook|com.facebook.katana',
    '카톡,카카오톡,카톡톡,카카오|kakaotalk|com.kakao.talk',
    '카카오스토리,카스|kakaostory|com.kakao.story',
    '트위터,엑스,트윗,엑스앱|twitter,x|com.twitter.android',
    '스레드|threads|com.instagram.barcelona',
    '틱톡,틱톡앱|tiktok|com.zhiliaoapp.musically,com.ss.android.ugc.trill',
    '스냅챗,스냅|snapchat|com.snapchat.android',
    '텔레그램,텔레|telegram|org.telegram.messenger',
    '왓츠앱,왓츠,와츠앱|whatsapp|com.whatsapp',
    '라인|line|jp.naver.line.android',
    '디스코드,디코|discord|com.discord',
    '슬랙,슬랙앱|slack|com.Slack',
    '줌,줌앱|zoom|us.zoom.videomeetings',
    '링크드인,링크드|linkedin|com.linkedin.android',
    '핀터레스트,핀터|pinterest|com.pinterest',
    '레딧|reddit|com.reddit.frontpage',
    '텀블러|tumblr|com.tumblr',
    '위챗|wechat|com.tencent.mm',
    '바이버|viber|com.viber.voip',
    '밴드,네이버밴드|band|com.nhn.android.band',
    '트위치|twitch|tv.twitch.android.app',
    '블라인드,블라인드앱|blind|com.teamblind.blind',
    '마스토돈|mastodon|org.joinmastodon.android',
    // ── AI ──
    '챗지피티,지피티,챗gpt,챗GPT,gpt,지피티앱|chatgpt,gpt|com.openai.chatgpt',
    '클로드,클로드앱|claude|com.anthropic.claude',
    '제미나이,제미니,젬미니|gemini|com.google.android.apps.bard',
    '코파일럿,코파일럿앱|copilot|com.microsoft.copilot',
    '퍼플렉시티,퍼플렉|perplexity|ai.perplexity.app.android',
    '그록,그로크|grok|ai.x.grok',
    '피클,피클앱|pickle|',
    '미드저니|midjourney|',
    '허깅페이스|huggingface|',
    // ── 개발·생산성 ──
    '깃허브,깃헙,깃허브앱,깃헙앱|github|com.github.android',
    '깃랩|gitlab|',
    '스택오버플로,스택오버플로우|stackoverflow|',
    '리플릿|replit|',
    '터미널,터미널앱,텀ux|termux|com.termux',
    '피그마,피그마앱|figma|com.figma.mirror',
    '노션,노션앱|notion|notion.id',
    '에버노트|evernote|com.evernote',
    '트렐로|trello|com.trello',
    '아사나|asana|com.asana.app',
    '옵시디언|obsidian|md.obsidian',
    '미리캔버스|miricanvas|',
    '망고보드|mangoboard|',
    // ── 마이크로소프트 오피스 ──
    '워드,ms워드|word|com.microsoft.office.word',
    '엑셀|excel|com.microsoft.office.excel',
    '파워포인트,피피티,ppt|powerpoint|com.microsoft.office.powerpoint',
    '원노트|onenote|com.microsoft.office.onenote',
    '원드라이브,원드라이브앱|onedrive|com.microsoft.skydrive',
    '아웃룩,아웃룩앱|outlook|com.microsoft.office.outlook',
    '팀즈,ms팀즈,마이크로소프트팀즈|teams|com.microsoft.teams',
    '오피스,마이크로소프트오피스|office|com.microsoft.office.officehubrow',
    // ── 구글 ──
    '구글,구글앱|google|com.google.android.googlequicksearchbox',
    '지메일,gmail,구글메일|gmail|com.google.android.gm',
    '드라이브,구글드라이브|drive|com.google.android.apps.docs',
    '구글포토,포토,구글포토앱|photos,googlephotos|com.google.android.apps.photos',
    '구글맵,구글지도,맵|maps,googlemaps|com.google.android.apps.maps',
    '구글캘린더|googlecalendar|com.google.android.calendar',
    '구글번역,번역|translate|com.google.android.apps.translate',
    '구글킵,킵|keep|com.google.android.keep',
    '구글독스,독스,문서|docs|com.google.android.apps.docs.editors.docs',
    '구글시트,시트,스프레드시트|sheets|com.google.android.apps.docs.editors.sheets',
    '구글슬라이드,슬라이드|slides|com.google.android.apps.docs.editors.slides',
    '구글미트,미트,화상회의|meet|com.google.android.apps.meetings',
    '클래스룸,구글클래스룸|classroom|com.google.android.apps.classroom',
    '플레이스토어,구글플레이,플스토,플레이|playstore,play|com.android.vending',
    '어시스턴트,구글어시스턴트|assistant|com.google.android.apps.googleassistant',
    '구글홈|googlehome|com.google.android.apps.chromecast.app',
    '구글렌즈,렌즈|lens|com.google.ar.lens',
    '구글태스크,태스크,할일|tasks|com.google.android.apps.tasks',
    '구글파일,파일,파일관리자|files|com.google.android.apps.nbu.files',
    '구글월렛,구글페이|wallet|com.google.android.apps.walletnfcrel',
    '크롬,크롬앱,구글크롬|chrome|com.android.chrome',
    // ── 삼성·기본 앱 ──
    '삼성인터넷,인터넷,삼성브라우저|samsunginternet,browser|com.sec.android.app.sbrowser',
    '삼성노트,삼성노트앱,노트|samsungnotes,notes|com.samsung.android.app.notes',
    '삼성헬스,헬스,삼성핏|samsunghealth,health|com.sec.android.app.shealth',
    '삼성페이,삼성페이앱|samsungpay|com.samsung.android.spay',
    '삼성뮤직,뮤직|samsungmusic,music|com.sec.android.app.music',
    '삼성리마인더,리마인더,미리알림|reminder|com.samsung.android.app.reminder',
    '삼성캘린더|samsungcalendar|com.samsung.android.calendar',
    '삼성멤버스,멤버스|members|com.samsung.android.voc',
    '삼성패스,패스|samsungpass|com.samsung.android.samsungpass',
    '갤러리,사진,사진첩,삼성갤러리|gallery|com.sec.android.gallery3d',
    '내파일,마이파일,파일관리자|myfiles|com.sec.android.app.myfiles',
    '설정,세팅,폰설정|settings|com.android.settings',
    '계산기|calculator|com.sec.android.app.popupcalculator,com.google.android.calculator',
    '시계,알람,알람시계|clock|com.sec.android.app.clockpackage,com.google.android.deskclock',
    '카메라|camera|com.sec.android.app.camera',
    '전화,전화걸기,다이얼,키패드|phone,dialer|com.samsung.android.dialer,com.google.android.dialer',
    '메시지,문자,sms|messages|com.samsung.android.messaging,com.google.android.apps.messaging',
    '연락처,주소록,전화번호부|contacts|com.android.contacts,com.samsung.android.contacts',
    '캘린더,일정,달력|calendar|com.samsung.android.calendar,com.google.android.calendar',
    '날씨|weather|com.sec.android.daumweather',
    '보안폴더,시큐어폴더|securefolder|com.samsung.knox.securefolder',
    '빅스비,비스비|bixby|com.samsung.android.bixby.agent',
    // ── 영상·음악 ──
    '넷플릭스,넷플|netflix|com.netflix.mediaclient',
    '디즈니플러스,디즈니,디플|disneyplus,disney|com.disney.disneyplus',
    '웨이브,웨이브앱|wavve|kr.co.captv.pooq',
    '티빙|tving|kr.co.tving',
    '왓챠|watcha|com.frograms.watcha',
    '쿠팡플레이|coupangplay|com.coupang.mobile.play',
    '프라임비디오,프라임|primevideo|com.amazon.avod.thirdpartyclient',
    '애플티비,애플tv|appletv|com.apple.atve.androidtv.appletv',
    '스포티파이,스포티,스포티파이앱|spotify|com.spotify.music',
    '애플뮤직|applemusic|com.apple.android.music',
    '멜론,멜론앱|melon|com.iloen.melon',
    '지니뮤직,지니,지니뮤직앱|genie|com.ktmusic.geniemusic',
    '플로,플로앱|flo|',
    '벅스,벅스뮤직|bugs|com.neowiz.android.bugs',
    '사운드클라우드|soundcloud|com.soundcloud.android',
    '오디오클립|audioclip|com.naver.audioclip',
    '캡컷,캡컷앱,캡컷프로|capcut|com.lemon.lvoverseas',
    '포토룸,포토룸앱|photoroom|com.photoroom.app',
    '캔바,캔바앱|canva|com.canva.editor',
    '스냅시드|snapseed|com.niksoftware.snapseed',
    '라이트룸,어도비라이트룸|lightroom|com.adobe.lrmobile',
    '포토샵,어도비포토샵|photoshop|com.adobe.psmobile',
    '픽스아트|picsart|com.picsart.studio',
    '키네마스터|kinemaster|com.nexstreaming.app.kinemasterfree',
    // ── 쇼핑 ──
    '쿠팡|coupang|com.coupang.mobile',
    '알리익스프레스,알리,알리엑스프레스,알리익스프레스앱|aliexpress|com.alibaba.aliexpresshd',
    '테무|temu|com.einnovation.temu',
    '쉬인|shein|com.zzkko',
    '아마존|amazon|com.amazon.mShop.android.shopping',
    '이베이,이베이앱|ebay|com.ebay.mobile',
    '무신사,무신사앱|musinsa|com.musinsa.store',
    '지그재그|zigzag|com.croquis.zigzag',
    '에이블리|ably|com.a101t.ably',
    '오늘의집|ohouse|com.bucketplace',
    '당근,당근마켓,당근앱|karrot,daangn|com.towneers.www',
    '번개장터|bunjang|com.nsmobilehub.hellomarket',
    '11번가|11st|com.elevenst',
    '지마켓,g마켓|gmarket|com.ebay.kr.gmarket',
    '옥션|auction|com.ebay.kr.auction',
    'ssg,쓱,ssg닷컴|ssg|com.ssg.serviceapp.android.egartest',
    '네이버쇼핑,네쇼핑|navershopping|com.nhn.android.shopping',
    '네이버페이,네페이|naverpay|com.naverfin.paynow',
    // ── 금융 ──
    '토스,토스앱|toss|viva.republica.toss',
    '토스증권,토스증권앱|tosssec,tossinvest|com.tossinvest',
    '카카오페이,카페이|kakaopay|com.kakao.pay',
    '카카오뱅크,카뱅|kakaobank|com.kakaobank.channel',
    'kb스타뱅킹,kb,국민은행,스타뱅킹|kbstarbanking|com.kbstar.kbbank',
    '신한은행,신한,쏠,신한쏠,슈퍼쏠,신한슈퍼솔|shinhan,sol|com.shinhan.sbanking,com.shinhan.sol',
    '하나은행,하나,하나원큐,원큐|hana,hanaoneq|com.hanabank.haonebank',
    '우리은행,우리,우리원뱅킹,원뱅킹|woori|com.wooribank.smart.npib',
    '농협,nh농협,nh뱅킹,농협은행|nhbank|com.nh.smartbanking',
    '기업은행,ibk,ibk기업은행|ibk|',
    '삼성카드|samsungcard|com.samsungcard.mobile',
    '현대카드|hyundaicard|com.hyundaicard.appcard',
    '페이코|payco|com.nhnent.payco',
    '업비트|upbit|com.dunamu.exchange',
    '빗썸|bithumb|com.btckorea.bithumb',
    '코인원|coinone|com.coinone.coinone',
    '바이낸스|binance|com.binance.dev',
    '키움증권,키움,영웅문|kiwoom|',
    '미래에셋증권,미래에셋|miraeasset|',
    // ── 배달·먹거리 ──
    '배달의민족,배민|baemin|com.baemin.order',
    '요기요|yogiyo|com.fineapp.yogiyo',
    '스타벅스|starbucks|com.starbucks.co',
    '메가커피,메가엠지씨커피|megacoffee|',
    'bhc,bhc치킨,비에이치씨,비에치|bhc|',
    '교촌,교촌치킨|kyochon|',
    '도미노피자,도미노|dominos|',
    '세븐일레븐,세븐일레븐앱|7eleven,seveneleven|',
    'cu,씨유|cu|com.bgfretail.cuapp',
    'gs25,지에스25|gs25|',
    '이마트,emart|emart|',
    '홈플러스|homeplus|',
    '다이소|daiso|',
    // ── 지도·이동·여행 ──
    '카카오맵,카맵,카카오지도|kakaomap|net.daum.android.map',
    '네이버지도,네지도,네이버맵|navermap|com.nhn.android.nmap',
    '티맵,티맵앱|tmap|com.skt.tmap.ku',
    '카카오t,카카오택시,택시|kakaot|com.kakao.taxi',
    '우버|uber|com.ubercab',
    '쏘카|socar|',
    '그린카|greencar|',
    '카카오내비,내비,김기사|kakaonavi|com.locnall.KimGiSa',
    '야놀자|yanolja|',
    '여기어때|yeogiotte|com.goodchoice.android.ohle',
    '부킹닷컴,부킹|booking|com.booking',
    '에어비앤비,에어비엔비|airbnb|com.airbnb.android',
    '아고다|agoda|com.agoda.mobile.consumer',
    '코레일톡,코레일,기차|korail|com.korail.talk',
    '티머니,모바일티머니,tmoney|tmoney|com.lguplus.tsquare.tmoney,kr.co.tmoney.tma',
    '캐시비|cashbee|',
    // ── 게임 ──
    '로블록스,로블|roblox|com.roblox.client',
    '마인크래프트,마크|minecraft|com.mojang.minecraftpe',
    '브롤스타즈,브롤|brawlstars|com.supercell.brawlstars',
    '클래시오브클랜,클오클|clashofclans|com.supercell.clashofclans',
    '클래시로얄,클로얄|clashroyale|com.supercell.clashroyale',
    '리그오브레전드,롤,전략적팀전투,tft|lol,tft|com.riotgames.league.teamfighttactics',
    '배틀그라운드,배그,pubg|pubg|com.tencent.ig,com.pubg.krmobile',
    '원신|genshin|com.miHoYo.Yuanshen',
    '붕괴스타레일,스타레일|starrail|com.miHoYo.hkrpg',
    '명일방주|arknights|com.YoStarKR.Arknights',
    '피파,fc,fifa|fifa|com.ea.gp.fifamobile',
    '캔디크러시|candycrush|com.king.candycrushsaga',
    '포켓몬고,포고|pokemongo|com.nianticlabs.pokemongo',
    // ── 책·웹툰 ──
    '밀리의서재,밀리|millie|',
    '리디,리디북스|ridi|com.initialcoms.ridi',
    '교보문고,교보|kyobo|com.kyobobook.android',
    '예스24,yes24|yes24|',
    '알라딘|aladin|',
    '카카오페이지,카페지|kakaopage|com.kakao.page',
    '네이버시리즈,시리즈|series|com.nhn.android.series',
    '웹툰,네이버웹툰|webtoon|com.naver.linewebtoon',
    // ── 생활·정부 ──
    '정부24,정부이사|gov24|kr.go.gov24.mobile',
    '홈택스,국세청|hometax|',
    '모바일신분증,신분증|mobileid|',
    '패스,pass|pass|com.lguplus.pass',
    '건강보험,국민건강보험|nhis|',
    '캐시워크,캐시워크잠금화면|cashwalk|',
    '미세미세|misemise|',
    '에어코리아|airkorea|',
    '잡코리아|jobkorea|',
    '사람인|saramin|',
    '클래스101|class101|',
    '리멤버,리멤버앱|remember|',
    '네이버,네이버앱|naver|com.nhn.android.search',
    '네이버메일|navermail|com.nhn.android.mail',
    '다음,다음앱|daum|net.daum.android.daum',
    '성대발성랩,발성랩|vocal|',
    '구름,구름앱|grum|',
    '소드월드,소드|sword|'
  ];
  /* 사전을 빠르게 찾도록 색인해요: 한글 이름 → { en:[영어 이름], pkg:[패키지] } */
  const KO_INDEX = (() => {
    const m = new Map();
    for (const row of KO_APPS) {
      const p = String(row).split('|');
      const en = (p[1] || '').split(',').map(x => norm(x)).filter(Boolean);
      const pk = (p[2] || '').split(',').map(x => x.trim()).filter(Boolean);
      for (const ko of (p[0] || '').split(',')) {
        const k = norm(ko);
        if (!k) continue;
        let e = m.get(k);
        if (!e) m.set(k, e = { en: [], pkg: [] });
        for (const x of en) if (e.en.indexOf(x) < 0) e.en.push(x);
        for (const x of pk) if (e.pkg.indexOf(x) < 0) e.pkg.push(x);
      }
    }
    return m;
  })();
  /* 한글로 친 낱말에 딸린 영어 이름을 찾아요 (없으면 비슷한 한글 이름까지 훑어요: '유튜' → 유튜브) */
  const KO_HINT_CACHE = new Map();
  function koHints(raw) {
    const q = norm(raw);
    if (!q || !/[가-힣]/.test(q)) return null;
    if (KO_HINT_CACHE.has(q)) return KO_HINT_CACHE.get(q);
    const hit = KO_INDEX.get(q);
    let out = hit || null;
    if (!out && q.length >= 2) {
      let en = null, pk = null;
      for (const [k, v] of KO_INDEX) {
        if (!(k.length > q.length && k.indexOf(q) === 0)) continue;
        en = en || []; pk = pk || [];
        for (const x of v.en) if (en.indexOf(x) < 0) en.push(x);
        for (const x of v.pkg) if (pk.indexOf(x) < 0) pk.push(x);
      }
      if (en && en.length) out = { en, pkg: pk };
    }
    if (KO_HINT_CACHE.size < 400) KO_HINT_CACHE.set(q, out);
    return out;
  }
  /* ── 사전에 없는 영어 앱 이름도 한글 발음으로 견주기 (Tmoney·Sol 같은 이름) ── */
  const PH_CHO = ['g', 'kk', 'n', 'd', 'tt', 'r', 'm', 'b', 'pp', 's', 'ss', '', 'j', 'jj', 'ch', 'k', 't', 'p', 'h'];
  const PH_JUNG = ['a', 'ae', 'ya', 'yae', 'eo', 'e', 'yeo', 'ye', 'o', 'wa', 'wae', 'oe', 'yo', 'u', 'wo', 'we', 'wi', 'yu', 'eu', 'ui', 'i'];
  const PH_JONG = ['', 'k', 'k', 'ks', 'n', 'nj', 'nh', 't', 'l', 'lk', 'lm', 'lb', 'ls', 'lt', 'lp', 'lh', 'm', 'p', 'ps', 't', 't', 'ng', 't', 't', 'k', 't', 'p', 'h'];
  function romanizeKo(s) {
    let out = '';
    for (const ch of String(s || '')) {
      const c = ch.charCodeAt(0);
      if (c >= 0xAC00 && c <= 0xD7A3) {
        const i = c - 0xAC00;
        out += PH_CHO[Math.floor(i / 588)] + PH_JUNG[Math.floor((i % 588) / 28)] + PH_JONG[i % 28];
      } else out += ch;
    }
    return out;
  }
  const PH_CONS = { b: 'p', f: 'p', v: 'p', p: 'p', c: 'k', k: 'k', q: 'k', g: 'k', d: 't', t: 't', s: 's', z: 's', l: 'r', r: 'r', m: 'm', n: 'n', j: 'j', h: 'h', w: 'w' };
  const PH_VOW = { a: 'a', e: 'e', i: 'i', o: 'o', u: 'u', y: 'i' };
  function phParts(lat) {
    const s = String(lat || '').toLowerCase().replace(/[^a-z]/g, '')
      .replace(/ph/g, 'f').replace(/sh/g, 's').replace(/th/g, 't').replace(/ch/g, 'j')
      .replace(/ck/g, 'k').replace(/qu/g, 'kw').replace(/wh/g, 'w').replace(/ng/g, 'n').replace(/x/g, 'ks');
    let c = '', v = '';
    for (const ch of s) { if (PH_CONS[ch]) c += PH_CONS[ch]; else if (PH_VOW[ch]) v += PH_VOW[ch]; }
    return { c, v };
  }
  function lev(a, b) {
    const m = a.length, n = b.length;
    if (!m) return n; if (!n) return m;
    let prev = new Array(n + 1), cur = new Array(n + 1);
    for (let j = 0; j <= n; j++) prev[j] = j;
    for (let i = 1; i <= m; i++) {
      cur[0] = i;
      for (let j = 1; j <= n; j++) cur[j] = Math.min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1));
      const t = prev; prev = cur; cur = t;
    }
    return prev[n];
  }
  function sim(a, b) { const m = Math.max(a.length, b.length); return m ? 1 - lev(a, b) / m : 0; }
  /* 0.84 아래면 안 걸리게, 1.0이면 거의 같은 발음 — 자음 뼈대를 86%로 봐요(모음은 표기가 달라요) */
  function phScore(ko, en) {
    const A = phParts(romanizeKo(ko)), B = phParts(en);
    if (A.c.length < 2 || B.c.length < 2 || A.c[0] !== B.c[0]) return 0;
    const r = 0.86 * sim(A.c, B.c) + 0.14 * sim(A.v, B.v);
    return r >= 0.84 ? r : 0;
  }
  function labelScore(L, h) {
    if (!L || !h) return 0;
    if (L === h) return 100;
    if (h.length < 2) return 0;   // 한 글자 별칭('x')이 다른 이름 속 글자에 걸리지 않게
    if (L.indexOf(h) === 0) return 86 - Math.min(18, L.length - h.length);
    if (L.indexOf(h) > 0) return 62 - Math.min(18, L.length - h.length);
    if (L.length >= 3 && h.indexOf(L) === 0) return 30;
    return 0;
  }
  /* 앱 하나와 검색어가 얼마나 맞는지 (0이면 안 맞아요)
     실제 이름 · 패키지 · 한글 별칭 · 한글 발음 순서로 봐요. */
  function appScore(a, qRaw) {
    const q = norm(qRaw);
    if (!a || !q) return 0;
    const L = norm(labelOf(a)), P = String(a.pkg || '').toLowerCase();
    let s = labelScore(L, q);
    if (!s && q.length >= 2 && P.indexOf(q) >= 0) s = 44;
    const hints = koHints(q);
    if (hints) {
      for (const en of hints.en) { const v = labelScore(L, en); if (v > s) s = v; }
      for (const p of hints.pkg) {
        if (!p) continue;
        if (P && P.indexOf(p) >= 0) { if (s < 74) s = 74; }
        else { const np = norm(p); if (np && L.indexOf(np) >= 0 && s < 60) s = 60; }
      }
    }
    // 사전에 없는 이름 — 영어 라벨을 한글 발음과 견줘요 (점수를 낮게 줘서 진짜 이름이 늘 위로)
    if (!s && /[가-힣]/.test(q) && /^[a-z0-9]+$/.test(L) && L.length >= 3) {
      const r = phScore(q, L);
      if (r) s = 34 + Math.round(Math.max(0, r - 0.84) * 50);
    }
    return s;
  }
  /* 여러 앱을 점수 순으로 (서랍 검색·상단 검색이 같이 써요) */
  function rankApps(list, qRaw) {
    const out = [];
    for (const a of list) { const s = appScore(a, qRaw); if (s > 0) out.push({ a, s }); }
    out.sort((x, y) => y.s - x.s || (S.use[y.a.pkg] || 0) - (S.use[x.a.pkg] || 0) || labelOf(x.a).localeCompare(labelOf(y.a)));
    return out.map(x => x.a);
  }
  let toastT = 0;
  function toast(t, ms) { const el = $('toast'); if (!el) return; el.textContent = t; el.classList.add('on'); clearTimeout(toastT); toastT = setTimeout(() => el.classList.remove('on'), ms || 2400); }
  /* 🚨 실기기(안드로이드 WebView)에서 원인을 바로 알 수 있게: 잡히지 않은 오류를 짧게 띄워요.
     화면이 통째로 비는 사고는 대부분 여기서 원인이 보여요 (5초에 한 번만). */
  let lastErrAt = 0;
  function bootError(msg) {
    try {
      console.error('[구름 홈 오류]', msg);
      if (Date.now() - lastErrAt < 5000) return;
      lastErrAt = Date.now();
      toast('⚠ ' + String(msg || '화면 오류').slice(0, 90), 5200);
    } catch (e) { }
  }
  addEventListener('error', ev => {
    const m = (ev && (ev.message || (ev.error && ev.error.message))) || '스크립트 오류';
    bootError(m);
  });
  addEventListener('unhandledrejection', ev => {
    const r = ev && ev.reason;
    bootError((r && (r.message || String(r))) || '약속 오류');
  });
  /* 🌌 상단 성운에 에메랄드·시안 오로라가 잠시 이는 연출 (CSS 클래스만 — 매 프레임 비용 0) */
  let auroraT = 0;
  function aurora(ms) {
    const el = $('aurora'); if (!el) return;
    el.classList.add('on');
    clearTimeout(auroraT);
    auroraT = setTimeout(() => el.classList.remove('on'), ms || 4200);
  }
  function say(t) {
    toast(t, 3000);
    aurora(3200);
    try {
      if (window.Native && window.Native.isApp && window.Native.speak) window.Native.speak(t, { rate: 0.98, pitch: 1.06 }).catch(() => { });
      else if ('speechSynthesis' in window) { const u = new SpeechSynthesisUtterance(String(t).slice(0, 180)); u.lang = 'ko-KR'; u.rate = 1.02; speechSynthesis.speak(u); }
    } catch (e) { }
  }
  const appOf = pkg => S.byPkg.get(pkg) || null;  const labelOf = a => (a && (a.label || KIND_NAME[a.kind] || a.pkg)) || '앱';

  /* ── 앱 목록 ── */
  /* 미리보기(웹)에서도 승룡님 폰과 같은 앱들이 실제 모습으로 보이게 — 스크린샷에 있던 앱들이에요 */
  function demoApps() {
    const names = [['전화', 'phone'], ['메시지', 'sms'], ['카메라', 'camera'], ['갤러리', 'gallery'],
      ['카카오톡', 'sms'], ['네이버', 'browser'], ['네이버 지도', 'map'], ['네이버 메일', 'mail'], ['네이버페이', 'app'],
      ['YouTube', 'video'], ['YouTube Music', 'music'], ['Netflix', 'video'], ['Spotify', 'music'],
      ['토스', 'app'], ['카카오페이', 'app'], ['KB스타뱅킹', 'app'], ['신한 슈퍼SOL', 'app'], ['NH pay', 'app'], ['삼성카드', 'app'],
      ['쿠팡', 'app'], ['당근', 'app'], ['배달의민족', 'app'], ['모바일티머니', 'app'], ['디지털온누리', 'app'],
      ['ChatGPT', 'app'], ['Claude', 'app'], ['GitHub', 'app'], ['소드 월드', 'grum'], ['피클', 'grum'], ['성대·발성 랩', 'app'], ['다산패스', 'map'],
      ['정부24', 'app'], ['교보문고', 'app'], ['CapCut', 'video'], ['Canva', 'app'], ['Photoroom', 'app'],
      ['Instagram', 'app'], ['Facebook', 'app'], ['Notion', 'app'], ['Slack', 'app'], ['Discord', 'app'], ['X', 'app'],
      ['Google', 'app'], ['Drive', 'app'],
      ['Chrome', 'browser'], ['삼성 인터넷', 'browser'], ['Gmail', 'mail'], ['캘린더', 'calendar'], ['시계', 'clock'],
      ['계산기', 'calc'], ['설정', 'settings'], ['리마인더', 'app'], ['보안 폴더', 'app'], ['날씨알림', 'app'],
      ['수면 트래커', 'app'], ['bhc 치킨', 'app'], ['U+one', 'app'], ['플레이스토어', 'store'], ['구름 홈', 'app']];
    // 🆕 최신 다운 앱 확인용: 폰에 원래 깔려 있던 앱은 sys 로 두고, 새로 깐 앱에만 최근 시각을 줘요.
    // (진짜 폰에서는 이 시각을 PackageManager 의 firstInstallTime·lastUpdateTime 에서 읽어요)
    const now = Date.now(), DAY = 864e5;
    const SYS = new Set(['전화', '메시지', '카메라', '갤러리', 'Chrome', '삼성 인터넷', 'Gmail', '캘린더', '시계', '계산기', '설정', '플레이스토어', '리마인더', '보안 폴더']);
    const FRESH = { 'Canva': 1, '정부24': 2, 'Photoroom': 3, '구름 홈': 4, '다산패스': 5, 'CapCut': 6,
      '모바일티머니': 9, 'ChatGPT': 12, '당근': 16, '디지털온누리': 20, '수면 트래커': 24 };   // '며칠 전에 깔았나'
    return names.map(([label, kind], i) => ({
      pkg: 'demo.' + i + '.' + kind, label, kind, act: '', sys: SYS.has(label), demo: true,
      self: label === '구름 홈',
      installedAt: FRESH[label] ? now - FRESH[label] * DAY : now - (60 + i * 9) * DAY,
      updatedAt: FRESH[label] ? now - FRESH[label] * DAY : now - (30 + i * 7) * DAY
    }));
  }
  /* 그림은 launcher-icons.js 가 실제 앱과 같은 색·심볼로 그려요 (emoji 없이 → 어떤 기기에서도 똑같이) */
  const ICONLIB = window.GrumIcons;
  const paintURL = (a, n) => ICONLIB ? ICONLIB.dataURL(a, n) : '';
  const paintCV = (a, n) => ICONLIB ? ICONLIB.canvasFor(a, n) : null;
  /* 아이콘은 화면에 보이는 크기의 2~3배로 받아야 선명해요 (폰 해상도 2.75배 기준). */
  const ICON_PX = () => Math.min(128, Math.max(72, Math.round(52 * (window.devicePixelRatio || 1))));

  /* 아이콘은 IndexedDB 에 따로 담아 둬요 — 목록(라벨)은 작게, 그림은 필요할 때만. */
  let dbp = null;
  function idb() {
    if (dbp) return dbp;
    dbp = new Promise(res => {
      try {
        const rq = indexedDB.open('grum-launcher', 1);
        rq.onupgradeneeded = () => { try { rq.result.createObjectStore('icons'); } catch (e) { } };
        rq.onsuccess = () => res(rq.result);
        rq.onerror = () => res(null);
      } catch (e) { res(null); }
    });
    return dbp;
  }
  async function iconsGetAll() {
    const db = await idb(); if (!db) return null;
    return new Promise(res => {
      try {
        const tx = db.transaction('icons', 'readonly'), st = tx.objectStore('icons');
        const ks = st.getAllKeys(), vs = st.getAll();
        tx.oncomplete = () => {
          const o = {}, k = ks.result || [], v = vs.result || [];
          for (let i = 0; i < k.length; i++) if (v[i]) o[k[i]] = v[i];
          res(o);
        };
        tx.onerror = () => res(null);
      } catch (e) { res(null); }
    });
  }
  async function iconsPut(map) {
    const db = await idb(); if (!db || !map) return;
    try {
      const tx = db.transaction('icons', 'readwrite'), st = tx.objectStore('icons');
      for (const k in map) if (map[k]) st.put(map[k], k);
    } catch (e) { }
  }
  /* 지운·업데이트한 앱의 기억해 둔 아이콘을 버려요 (아이콘은 pkg 이름으로 저장해 둬요) */
  async function iconsDel(pkgs) {
    if (!pkgs || !pkgs.length) return;
    const db = await idb(); if (!db) return;
    try {
      const tx = db.transaction('icons', 'readwrite'), st = tx.objectStore('icons');
      for (const p of pkgs) st.delete(p);
    } catch (e) { }
  }

  /* 아이콘은 목록에 붙이고 화면을 고쳐요 */
  function mergeIcons(map) {
    if (!map) return 0;
    let n = 0;
    for (const a of S.apps) {
      const ic = map[a.pkg];
      if (ic && ic !== a.icon) { a.icon = ic; IMGS.delete(a.pkg); n++; }
    }
    if (n) { patchIcons(); renderAsideTop(); }
    return n;
  }
  /* 이미 그려 둔 칸의 그림만 바꿔요 (격자를 다시 그리지 않아 스크롤이 안 튀어요) */
  function patchIcons() {
    for (const b of document.querySelectorAll('.app')) {
      const a = appOf(b.dataset.pkg); if (!a || !a.icon) continue;
      const ic = b.querySelector('.ic'); if (!ic) continue;
      ic.classList.add('real');
      const img = ic.querySelector('img');
      if (img) { if (img.getAttribute('src') !== a.icon) img.src = a.icon; }
      else ic.insertAdjacentHTML('afterbegin', '<img src="' + a.icon + '" alt="">');
    }
    // 하단 최근 앱 독은 따로 그린 곳이라, 진짜 앱 그림이 늦게 도착해도 그대로 굳지 않게 함께 바꿔요
    const box = $('orbrecent');
    if (box) for (const b of box.children) {
      const a = appOf(b.dataset.pkg); if (!a || !a.icon) continue;
      const img = b.querySelector('img');
      if (img && img.getAttribute('src') !== a.icon) img.src = a.icon;
    }
  }

  /* 폰에서 아이콘을 12개씩 나눠 받아요 (한 번에 수백 장을 넘기면 느려지고 빠질 수 있어요)
     궤도 9개(화면에 바로 보이는 앱)를 가장 먼저 받아요 — 처음 몇 초에 눈에 띄는 자리부터 진짜 그림이 되도록. */
  let iconRun = 0;
  async function streamIcons(force) {
    if (!L || !L.icons) return false;
    const run = ++iconRun;
    const pri = new Map();
    let k = 0;
    for (const p of (S.orb || [])) if (!pri.has(p)) pri.set(p, k++);
    for (const p of (S.pin || []).concat(S.dockPin || [])) if (!pri.has(p)) pri.set(p, k++);
    for (const a of homePicks()) if (!pri.has(a.pkg)) pri.set(a.pkg, k++);
    const big = 1e6;
    const need = S.apps.filter(a => force || !a.icon).map(a => a.pkg)
      .sort((x, y) => (pri.has(x) ? pri.get(x) : big) - (pri.has(y) ? pri.get(y) : big));
    if (!need.length) return true;
    const CH = 12;
    let any = false;
    for (let i = 0; i < need.length; i += CH) {
      if (run !== iconRun) return true;
      const part = need.slice(i, i + CH);
      let got = null;
      try { got = await L.icons({ pkgs: part, size: ICON_PX() }); }
      catch (e) { return any; }
      const map = (got && got.icons) || {};
      const put = {};
      for (const p of part) { const ic = map[p]; if (ic && /^data:image\//.test(ic)) put[p] = ic; }
      if (Object.keys(put).length) { mergeIcons(put); iconsPut(put); any = true; }
    }
    if (any) store.set(K.icoAt, Date.now());
    return true;
  }
  /* 예전 폰 앱(아이콘을 한 번에 주는 방식)이거나 아이콘 메서드가 없을 때 */
  async function batchIcons() {
    if (!L || !L.apps) return;
    try {
      const r = await L.apps({ icons: true, size: ICON_PX() });
      const list = (r && r.apps) || [];
      if (!list.length) return;
      const map = {};
      for (const a of list) if (a.icon) map[a.pkg] = a.icon;
      if (mergeIcons(map)) { iconsPut(map); store.set(K.icoAt, Date.now()); }
    } catch (e) { }
  }
  async function ensureIcons(force) {
    if (!L) return;
    const missing = S.apps.filter(a => !a.icon).length;
    if (!force && !missing) return;
    const ok = await streamIcons(force);
    if (!ok) await batchIcons();
  }
  async function hydrateIcons() {
    const all = await iconsGetAll();
    if (all) mergeIcons(all);
    const stale = Date.now() - (store.get(K.icoAt, 0) || 0) > 7 * 864e5;
    ensureIcons(stale);
  }

  /* 앱 목록을 못 읽은 까닭 — 조용히 빈 화면으로 두지 않고 화면에 그대로 알려 줘요 */
  let lastAppsErr = '';
  /* 📦 (v1.0.21) 자동 반영: 지금 목록의 지문(S.appsFp)·모아서 한 번만 맞추는 타이머 */
  let autoSyncT = 0, syncing = false, syncAgain = false;
  async function fetchList() {
    if (!L || !L.apps) { lastAppsErr = '폰 쪽 앱 목록 연결이 없어요'; return null; }
    try {
      // 아이콘은 따로 받아요 (목록이 먼저 떠서 빨라요)
      const r = await L.apps({ icons: !L.icons, size: ICON_PX() });
      const list = (r && r.apps) || [];
      if (r && r.fp) S.appsFp = r.fp;        // 폰이 준 목록 지문 — 다음에 바뀌었는지 견줘요
      lastAppsErr = list.length ? '' : '폰이 앱을 하나도 돌려주지 않았어요';
      return list.length ? list : null;
    } catch (e) {
      lastAppsErr = String((e && (e.message || e.code)) || e || '알 수 없는 오류');
      return null;
    }
  }
  function saveList() {
    store.set(K.apps, { at: Date.now(), v: 2, list: S.apps.map(a => ({ pkg: a.pkg, label: a.label, kind: a.kind, act: a.act, sys: a.sys, self: a.self, installedAt: a.installedAt, updatedAt: a.updatedAt })) });
  }
  async function loadApps(force) {
    const cached = store.get(K.apps, null);
    const good = cached && cached.v === 2 && cached.list && cached.list.length;
    if (good && !force) {
      applyApps(cached.list, true);
      hydrateIcons();
      // 예전 판이 기억해 둔 목록에는 설치 시각이 없어요 → 🆕 최신 다운 앱을 채우려고 한 번 새로 읽어요
      const noTime = !cached.list.some(a => a.installedAt || a.updatedAt);
      if (noTime || Date.now() - (cached.at || 0) > 6 * 3600e3) refreshList(true);
      return;
    }
    const list = await fetchList();
    if (list) { applyApps(list, false); saveList(); hydrateIcons(); return; }
    if (good) { applyApps(cached.list, true); hydrateIcons(); toast('앱 목록을 새로 읽지 못해 기억해 둔 목록을 보여 줘요'); return; }
    if (!isNative) { S.demo = true; applyApps(demoApps(), false); return; }
    // 폰 앱인데 목록을 못 읽었어요: 빈 화면 대신 한 번 더 조용히 시도하고, 까닭은 화면에도 남겨요
    S.demo = false; applyApps([], false);
    toast('앱 목록을 불러오지 못했어요: ' + lastAppsErr, 4000);
    setTimeout(() => { if (!S.apps.length) refreshList(true); }, 1200);
  }
  async function refreshList(quiet) {
    if (!L || !L.apps) { if (!quiet) toast('폰 앱에서 새로고침할 수 있어요'); return; }
    if (!quiet) toast('앱 목록을 새로 읽는 중…');
    const list = await fetchList();
    if (!list) { if (!quiet) toast('앱 목록을 읽지 못했어요: ' + lastAppsErr, 3600); return; }
    applyApps(list, false); saveList();
    await ensureIcons(true);
    if (!quiet) toast('앱 ' + list.length + '개를 새로 읽었어요');
  }
  async function refreshApps() {
    if (!L || !L.apps) { toast('폰 앱에서 새로고침할 수 있어요'); return; }
    toast('앱 목록을 새로 읽는 중…');
    const list = await fetchList();
    if (list) { applyApps(list, false); saveList(); }
    // 아이콘은 이번에 한꺼번에 새로 구워요
    try { await streamIcons(true); } catch (e) { }
    if (list) toast('앱 ' + list.length + '개를 새로 읽었어요');
    else toast('앱 목록을 읽지 못했어요: ' + lastAppsErr, 3600);
  }
  /* ── 🗑️ 앱 제거 (안드로이드 삭제 확인 창) ──
     런처는 대신 지우지 않아요. 폰이 띄우는 '이 앱을 삭제할까요?' 창에서 주인이 누르면 지워지고,
     돌아오면 폰이 "정말 지워졌는지"를 알려 줘요 → 목록·홈·독·궤도에서 바로 정리해요.
     (v1.0.21: 예전에는 삭제 권한이 없어 **창 자체가 안 떴고**, 돌아와도 목록이 그대로였어요) */
  let uninstalling = '';                     // 지운다고 열어 둔 패키지
  function uninstallApp(a) {
    if (!a || a.built || a.self || String(a.pkg || '').indexOf('grum://') === 0) return;
    if (a.sys) return toast('폰에 원래 깔린 기본 앱은 지울 수 없어요');
    if (!L || !L.uninstallApp) return toast('폰 앱에서만 지울 수 있어요');
    uninstalling = a.pkg;
    const why = c => c === 'self' ? ' (구름 홈은 폰 설정에서 지워 주세요)'
      : c === 'no_permission' ? ' — 구름 홈을 새 판으로 올린 뒤 다시 해 보세요'
      : c === 'system' ? ' (폰에 원래 깔린 기본 앱이에요)'
      : c === 'missing' ? ' (이미 지워진 앱이에요)' : '';
    try {
      Promise.resolve(L.uninstallApp({ pkg: a.pkg })).then(r => {
        if (!r || typeof r.removed !== 'boolean') return;   // 결과가 없어요 — 돌아왔을 때 목록으로 확인해요
        if (r.pkg && r.pkg !== a.pkg) return;
        finishUninstall(a.pkg, !!r.removed);
      }).catch(err => {
        const code = String((err && (err.code || err.message)) || '');
        uninstalling = '';
        toast('삭제 화면을 열지 못했어요' + why(code));
        if (code === 'missing') autoSyncSoon(0);            // 이미 지워졌어요 — 목록을 맞춰요
      });
    } catch (e) { uninstalling = ''; toast('삭제 화면을 열지 못했어요'); }
  }
  /* 삭제 확인 창을 마치고 돌아왔어요 (폰이 알려 준 결과 그대로) */
  function finishUninstall(pkg, removed) {
    if (uninstalling === pkg) uninstalling = '';
    if (!removed) { toast('그대로 있어요 (삭제를 취소했어요)'); return; }
    const isSc = String(pkg || '').indexOf('sc:') === 0;
    const i = S.apps.findIndex(x => x.pkg === pkg);
    if (i >= 0) S.apps.splice(i, 1);
    S.byPkg.delete(pkg);
    forgetApp(pkg);
    if (isSc) iconsDel([pkg]).catch(() => { });
    toast(isSc ? '바로가기를 지웠어요' : '앱을 지웠어요');
    autoSyncSoon(0);            // 🆕 최신 다운 앱·아이콘까지 폰과 한 번 더 맞춰요
  }
  /* 돌아왔는데 결과가 안 왔으면 폰에 직접 물어봐요 (목록은 아직 예전 것일 수 있어요) */
  async function settleUninstall() {
    const pkg = uninstalling;
    if (!pkg) return;
    uninstalling = '';
    let there = true;
    try { if (L && L.isInstalled) { const r = await L.isInstalled({ pkg }); there = !!(r && r.installed); } } catch (e) { }
    if (there) { toast('그대로 있어요 (삭제를 취소했어요)'); return; }
    finishUninstall(pkg, true);
  }
  document.addEventListener('visibilitychange', () => { if (!document.hidden) appsCheckNow(); });

  /* ── 📦 앱 설치·삭제 자동 반영 (v1.0.21) ──
     폰이 설치·삭제를 알려 주면(홈 화면이 켜져 있을 때) 또는 런처로 돌아올 때(grumAppsCheck),
     새로고침 단추 없이 목록을 다시 읽어 홈·서랍(🆕 최신 다운 앱)·독·궤도·검색까지 한 번에 맞춰요. */
  function autoSyncSoon(ms) {
    if (!isNative || !L || !L.apps) return;
    clearTimeout(autoSyncT);
    autoSyncT = setTimeout(doAutoSync, ms == null ? 240 : ms);
  }
  async function doAutoSync(ev) {
    if (!isNative || !L || !L.apps) return;
    if (syncing) { syncAgain = true; return; }
    syncing = true;
    try {
      const before = new Map((S.apps || []).map(a => [a.pkg, a]));
      const list = await fetchList();
      if (!list) return;
      const have = new Set(list.map(a => a.pkg));
      // 지워진 앱: 홈 배치·모음·독·궤도에서 조용히 빼요 (보이지 않는 칸이 자리를 차지하지 않게)
      const gone = [...before.keys()].filter(p => !have.has(p) && String(p).indexOf('grum://') !== 0);
      // 업데이트된 앱: 그림이 바뀌었을 수 있어요 → 기억해 둔 아이콘을 버리고 새로 구워요
      const repainted = list.filter(a => { const old = before.get(a.pkg); return old && old.updatedAt > 0 && a.updatedAt > old.updatedAt; }).map(a => a.pkg);
      const eventPkg = ev && ev.pkg ? String(ev.pkg) : '';
      applyApps(list, false);
      saveList();
      gone.forEach(p => forgetApp(p, true));
      const redo = repainted.slice();
      if (eventPkg && have.has(eventPkg) && redo.indexOf(eventPkg) < 0 && !before.has(eventPkg)) redo.push(eventPkg);
      if (redo.length) {
        await iconsDel(redo);
        redo.forEach(p => { const a = S.byPkg.get(p); if (a) a.icon = ''; });
      }
      if (gone.length) { try { renderHome(); renderDock(); ensureOrb(); } catch (e) { } }
      await ensureIcons(false);          // 새로 깐·바뀐 앱의 아이콘만 채워요 (전부 다시 굽지 않아요)
      if (S.view === 'drawer') { renderCats(); renderAll(); gridDirty = false; }
      placeNewShortcuts();                // 📌 방금 받은 바로가기를 홈 빈칸에 놓아요
      const added = list.filter(a => !before.has(a.pkg) && !a.sc && String(a.pkg || '').indexOf('grum://') !== 0);
      if (added.length) toast((added.length > 1 ? '새 앱 ' + added.length + '개를' : '새 앱 ' + labelOf(added[0]) + '을') + ' 등록했어요');
    } catch (e) {
      console.warn('[구름 홈] 앱 목록 자동 반영 실패', e);
    } finally {
      syncing = false;
      if (syncAgain) { syncAgain = false; autoSyncSoon(120); }
    }
  }
  /* 폰이 설치·삭제를 알려 왔어요 (PackageChangeReceiver → notifyListeners) */
  function bindAppsEvents() {
    if (!L || !L.addListener) return;
    try {
      L.addListener('appsChanged', ev => {
        if (ev && ev.action === 'SHORTCUT_ADDED') { pullNewShortcuts(); return; }
        if (uninstalling) return;          // 삭제 창에서 돌아오는 중 — 그 흐름이 정리해요
        autoSyncSoon(ev && ev.at && Date.now() - ev.at > 3000 ? 0 : 180);
      });
    } catch (e) { }
  }
  /* 📲 런처로 돌아왔어요 (MainActivity.onResume 이 불러요): 그사이 바뀐 것이 있으면 목록을 맞춰요 */
  async function appsCheckNow() {
    if (!isNative || !L || !L.apps) return false;
    let changed = false;
    if (S.appsFp && L.appsCheck) {
      try { const r = await L.appsCheck({ fp: S.appsFp }); changed = !!(r && r.changed); } catch (e) { }
    }
    if (changed) autoSyncSoon(0);
    await pullNewShortcuts();              // 📌 런처가 꺼져 있는 사이 받은 바로가기도 놓아요
    await settleUninstall();               // 삭제 창에서 돌아왔는데 결과가 없으면 여기서 확인해요
    return changed;
  }
  window.grumAppsCheck = appsCheckNow;

  /* ── 📌 다른 앱이 보낸 바로가기 (v1.0.22) ──
     아이콘 꾸미기 앱 같은 앱이 '홈 화면에 추가'를 보내면 폰이 「구름 홈에 추가할까요?」 창을 띄우고,
     「추가」를 누르면 바로가기가 앱 목록에 "sc:…" 키로 끼어 들어와요. 여기서는 그걸 홈 빈칸에 놓아요.
     (지금 보는 페이지 → 다른 페이지 순서, 모두 차 있으면 페이지를 한 장 늘려요. 최대 6장) */
  let scPending = [];
  async function pullNewShortcuts() {
    if (!isNative || !L || !L.takeNewShortcuts) return;
    try {
      const r = await L.takeNewShortcuts();
      for (const k of ((r && r.keys) || [])) if (k && scPending.indexOf(k) < 0) scPending.push(String(k));
    } catch (e) { }
    if (!scPending.length) return;
    if (scPending.some(k => !(S.byPkg && S.byPkg.has(k)))) autoSyncSoon(0);   // 목록에 아직 없어요 — 읽고 나서 놓아요
    else placeNewShortcuts();
  }
  function onHomeAlready(pkg) {
    for (let p = 1; p <= (S.pages || 0); p++) {
      for (const e of pageList(p)) {
        if (e.t === 'app' && e.pkg === pkg) return true;
        if (e.t === 'folder' && (e.apps || []).indexOf(pkg) >= 0) return true;
      }
    }
    return false;
  }
  function placeNewShortcuts() {
    if (!scPending.length || !S.layout || !S.layout.map) return;
    const placed = [];
    const keep = [];
    for (const key of scPending) {
      const a = S.byPkg && S.byPkg.get(key);
      if (!a) continue;                                   // 목록을 읽었는데도 없으면(그새 지움) 버려요
      if (onHomeAlready(key)) continue;
      const order = [];
      const cur = Math.max(1, Math.min(S.pages || 1, (P && P.i >= 1 ? P.i : S.page) || 1));
      order.push(cur);
      for (let p = 1; p <= (S.pages || 0); p++) if (p !== cur) order.push(p);
      let done = false;
      for (const p of order) {
        if (!Array.isArray(S.layout.map[p])) S.layout.map[p] = [];
        const at = firstFreeIn(S.layout.map[p], 1, 1);
        if (at >= 0) { S.layout.map[p].push({ t: 'app', pkg: key, idx: at }); done = true; break; }
      }
      if (!done && (S.pages || 0) < 6) {
        S.pages = (S.pages || 0) + 1;
        S.layout.map[S.pages] = [{ t: 'app', pkg: key, idx: 0 }];
        done = true;
      }
      if (done) placed.push(a); else keep.push(key);
    }
    scPending = keep;
    if (!placed.length) return;
    saveLayout();
    try { renderHome(); markSegs && markSegs(); } catch (e) { }
    ensureIcons(false);
    toast(placed.length > 1 ? ('바로가기 ' + placed.length + '개를 홈에 놓았어요') : ('바로가기 「' + labelOf(placed[0]) + '」을(를) 홈에 놓았어요'));
  }
  /* 지운 앱의 흔적 정리: 홈 배치(모음 포함)·하단 독·궤도·최근 목록에서 빼요.
     남겨 두면 보이지 않는 칸이 자리를 차지해요. quiet 면 다시 그리는 일은 미뤄요. */
  function forgetApp(pkg, quiet) {
    let touched = false;
    const maps = [S.layout && S.layout.map];
    for (const k in (S.layouts || {})) maps.push((S.layouts[k] || {}).map);
    for (const map of maps) {
      if (!map) continue;
      for (const p in map) {
        const list = map[p] || [];
        for (let i = list.length - 1; i >= 0; i--) {
          const e = list[i];
          if (e.t === 'app' && e.pkg === pkg) { list.splice(i, 1); touched = true; }
          else if (e.t === 'folder' && (e.apps || []).indexOf(pkg) >= 0) { e.apps = e.apps.filter(x => x !== pkg); touched = true; }
        }
      }
    }
    if (touched && S.layout && S.layout.map) saveLayout();
    if (Array.isArray(S.dockPin) && S.dockPin.indexOf(pkg) >= 0) { S.dockPin = S.dockPin.filter(x => x !== pkg); store.set(K.dock, S.dockPin); }
    if (Array.isArray(S.orb) && S.orb.indexOf(pkg) >= 0) { S.orb = S.orb.filter(x => x !== pkg); store.set(K.orb, S.orb); }
    if (Array.isArray(S.recent) && S.recent.indexOf(pkg) >= 0) { S.recent = S.recent.filter(x => x !== pkg); store.set(K.recent, S.recent); }
    if (Array.isArray(S.pin) && S.pin.indexOf(pkg) >= 0) { S.pin = S.pin.filter(x => x !== pkg); store.set(K.pin, S.pin); }
    if (quiet) return;
    try { renderHome(); renderDock(); ensureOrb(); buildOrbit(); } catch (e) { }
  }
  function applyApps(list, cached) {
    S.booting = false;                       // 이제 진짜 앱 목록이에요
    S.apps = list.slice();
    if (S.apps.length) S.demo = false;
    S.byPkg = new Map(S.apps.map(a => [a.pkg, a]));
    for (const b of BUILT) S.byPkg.set(b.pkg, b);
    ensureSats();
    renderCats(); ensureOrb(); renderHome(); renderAll(); buildOrbit(); updateOrbDesc();
    if ($('appdesc')) $('appdesc').textContent = (cached ? '지금은 기억해 둔 목록이에요. ' : '') + S.apps.length + '개 앱';
  }

  /* 앱 목록을 읽기 전에도 홈·독이 비지 않게 내장 앱(구름·소드 월드·노트·커맨드 링)을 먼저 붙여 둬요.
     loadApps() 가 끝나면 applyApps() 가 진짜 목록으로 바꿔요. */
  function seedBuilt() {
    if (!(S.byPkg instanceof Map)) S.byPkg = new Map();
    for (const b of BUILT) S.byPkg.set(b.pkg, b);
    if (!S.apps.length) { S.booting = true; S.apps = BUILT.slice(); }
  }

  /* ── 사용 빈도 (자주 쓰는 앱 자동 앞배치) ── */
  function bumpUse(pkg) { S.use[pkg] = (S.use[pkg] || 0) + 1; store.set(K.use, S.use); }
  /* 최근 실행한 앱 — 궤도 화면 맨 아래 작은 독에 4개까지 올라와요 */
  function rememberRecent(pkg) {
    if (!pkg) return;
    const cur = Array.isArray(S.recent) ? S.recent : [];
    S.recent = [pkg].concat(cur.filter(p => p !== pkg)).slice(0, 12);
    store.set(K.recent, S.recent);
    renderRecent();
  }
  function recentPicks(n) {
    const out = [], seen = new Set();
    const add = a => { if (a && !seen.has(a.pkg) && out.length < n) { seen.add(a.pkg); out.push(a); } };
    for (const p of (S.recent || [])) add(appOf(p));            // 최근 실행한 순서가 먼저
    for (const a of topApps(n)) add(a);                          // 모자라면 자주 쓴 앱으로
    for (const a of orbPicks()) add(a);
    for (const a of S.apps) { if (out.length >= n) break; add(a); }
    return out.slice(0, n);
  }
  function renderRecent() {
    const box = $('orbrecent'); if (!box) return;
    const picks = recentPicks(4);
    box.classList.toggle('hidden', !picks.length);
    box.innerHTML = '';
    for (const a of picks) {
      const b = document.createElement('button');
      b.type = 'button'; b.dataset.pkg = a.pkg;
      b.setAttribute('aria-label', labelOf(a) + ' 열기');
      b.innerHTML = iconHTML(a);
      b.addEventListener('click', () => {
        const r = b.getBoundingClientRect();
        b.classList.add('opening'); setTimeout(() => b.classList.remove('opening'), 420);
        launch(a, { x: r.left + r.width / 2, y: r.top + r.height / 2 }, { icon: true });
      });
      box.appendChild(b);
    }
  }
  function topApps(n, skipGrum) {
    const rows = S.apps.concat(skipGrum ? [] : BUILT.slice(0, 1))
      .map(a => ({ a, n: S.use[a.pkg] || 0 }))
      .filter(x => x.n > 0)
      .sort((x, y) => y.n - x.n || labelOf(x.a).localeCompare(labelOf(y.a)));
    return rows.slice(0, n).map(x => x.a);
  }
  function byKind(kind) { return S.apps.filter(a => a.kind === kind); }
  function pickKind(kind, n) { return byKind(kind).slice(0, n || 1); }

  /* ── 궤도에 올린 앱 (최대 9개) ───────────────────────────────────
     궤도(공전)에는 수십 개 대신 내가 고른 앱만 떠요. 앱 서랍 격자에서 길게 누르거나
     궤도의 '✎ 궤도 앱' · ⚙ 설정에서 넣고 빼요. 처음에는 자주 쓰는 9개로 채워 둡니다. */
  const ORB_COUNT = 9;
  const ORB_DEFAULT = [
    ['grum://chat'],
    ['com.samsung.android.dialer', 'com.google.android.dialer'],
    ['com.samsung.android.messaging', 'com.google.android.apps.messaging'],
    ['com.sec.android.app.camera'],
    ['com.android.chrome', 'com.sec.android.app.sbrowser'],
    ['com.kakao.talk'],
    ['com.google.android.youtube'],
    ['com.nhn.android.nmap', 'com.google.android.apps.maps', 'net.daum.android.map'],
    ['com.android.settings']
  ];
  function defaultOrb() {
    const out = [], seen = new Set();
    const add = a => { if (a && !seen.has(a.pkg) && out.length < ORB_COUNT) { seen.add(a.pkg); out.push(a.pkg); } };
    for (const grp of ORB_DEFAULT) { for (const p of grp) { const a = appOf(p); if (a) { add(a); break; } } }
    // 패키지 이름이 다른 폰·미리보기에서는 이름으로 한 번 더 찾아요 (전화·카톡·유튜브·지도·설정)
    const NAMES = ['구름', '전화', '메시지', '카메라', '크롬', '카카오톡', '유튜브', '지도', '설정'];
    const pool = BUILT.concat(S.apps);   // 내장 '구름'(대화창)이 '구름 홈'(이 런처 자신)보다 먼저 잡히게
    const picked = () => out.map(p => appOf(p)).filter(Boolean);
    for (const nm of NAMES) {
      if (out.length >= ORB_COUNT) break;
      const want = norm(nm);
      if (picked().some(a => norm(a.label) === want)) continue;
      add(pool.find(a => norm(a.label) === want) || pool.find(a => norm(a.label).startsWith(want)));
    }
    for (const a of topApps(ORB_COUNT)) add(a);
    for (const k of ['phone', 'sms', 'camera', 'browser', 'video', 'music', 'gallery', 'mail', 'map', 'calendar', 'settings', 'clock', 'calc', 'store', 'app']) { if (out.length >= ORB_COUNT) break; pickKind(k, 1).forEach(add); }
    for (const a of S.apps) { if (out.length >= ORB_COUNT) break; add(a); }
    return out;
  }
  function ensureOrb() {
    if (!Array.isArray(S.orb)) S.orb = store.get(K.orb, null);
    // 지운 앱은 목록에서 조용히 빼요 (앱 목록을 못 읽은 때는 건드리지 않아요)
    if (Array.isArray(S.orb) && S.apps.length) {
      const live = S.orb.filter(p => S.byPkg.has(p));
      if (live.length !== S.orb.length) { S.orb = live; store.set(K.orb, live); }
    }
    if (!Array.isArray(S.orb) || !S.orb.length) { S.orb = defaultOrb(); store.set(K.orb, S.orb); }
    return S.orb;
  }
  function orbPicks() {
    const out = [], seen = new Set();
    for (const p of (S.orb || [])) { const a = appOf(p); if (a && !seen.has(a.pkg)) { seen.add(a.pkg); out.push(a); } }
    return out.slice(0, ORB_COUNT);
  }
  function setOrbPicks(list) {
    S.orb = list.filter(Boolean).slice(0, ORB_COUNT);
    store.set(K.orb, S.orb);
    buildOrbit(); updateOrbDesc();
    const n = $('pickn'); if (n) n.textContent = orbPicks().length + ' / ' + ORB_COUNT;
  }
  function toggleOrb(pkg) {
    ensureOrb();
    const cur = (S.orb || []).slice();
    const i = cur.indexOf(pkg);
    if (i >= 0) { cur.splice(i, 1); setOrbPicks(cur); return 'off'; }
    if (cur.length >= ORB_COUNT) { toast('궤도에는 9개까지 올릴 수 있어요. 하나 뺄 먼저 골라 주세요'); return 'full'; }
    cur.push(pkg); setOrbPicks(cur); return 'on';
  }
  function updateOrbDesc() {
    const d = $('orbdesc'); if (!d) return;
    d.textContent = '지금 ' + orbPicks().length + ' / ' + ORB_COUNT + '개 · 고른 앱만 궤도를 돌아요.';
  }

  /* ── 🛰️ 앱 안에 앱 품기 (행성 위성 폴더) ─────────────────────────
     궤도 위 행성 하나가 다른 앱들을 달처럼 품어요. 규칙은 두 가지만 지켜요.
     · 궤도에 오른 앱은 위성이 될 수 없어요 (위성이 되면 궤도에서 내려와요 — 같을 앱이 두 군데 보이지 않게)
     · 한 앱은 한 행성에만 들어가요 */
  const SAT_MAX = 6;
  function rebuildSatCache() {
    S.satCache = {};
    if (!S.sats) return;
    for (const p of Object.keys(S.sats)) {
      const list = (S.sats[p] || []).map(appOf).filter(Boolean);
      if (list.length) S.satCache[p] = list;
    }
  }
  function satApps(pkg) { return (S.satCache && S.satCache[pkg]) || []; }
  function saveSats() { store.set(K.sats, S.sats || {}); rebuildSatCache(); }
  function ensureSats() {
    if (!S.sats || typeof S.sats !== 'object') S.sats = store.get(K.sats, {}) || {};
    for (const p of Object.keys(S.sats)) {
      if (S.apps.length && !S.byPkg.has(p)) { delete S.sats[p]; continue; }
      const seen = new Set(), out = [];
      for (const c of (S.sats[p] || [])) {
        if (c === p || seen.has(c) || !S.byPkg.has(c)) continue;
        seen.add(c); out.push(c);
      }
      S.sats[p] = out.slice(0, SAT_MAX);
      if (!S.sats[p].length) delete S.sats[p];
    }
    rebuildSatCache();
  }
  function satCount(pkg) { return ((S.sats && S.sats[pkg]) || []).length; }
  function toggleSat(parent, child) {
    if (!parent || !child || parent === child) return 'no';
    ensureSats();
    // 한 앱은 한 행성에만 — 다른 행성에 들어 있으면 거기서 빼요
    for (const p of Object.keys(S.sats)) {
      if (p === parent) continue;
      const before = S.sats[p].length;
      S.sats[p] = S.sats[p].filter(c => c !== child);
      if (!S.sats[p].length && before) delete S.sats[p];
    }
    const cur = S.sats[parent] || (S.sats[parent] = []);
    const i = cur.indexOf(child);
    if (i >= 0) { cur.splice(i, 1); if (!cur.length) delete S.sats[parent]; saveSats(); return 'off'; }
    if (cur.length >= SAT_MAX) { toast('한 행성에는 ' + SAT_MAX + '개까지 품을 수 있어요'); return 'full'; }
    // 궤도를 돌던 앱을 위성으로 품으면 궤도에서는 내려요 (두 곳에 겹쳐 보이지 않게)
    if ((S.orb || []).includes(child)) {
      S.orb = S.orb.filter(p => p !== child);
      store.set(K.orb, S.orb);
      buildOrbit(); updateOrbDesc();
    }
    cur.push(child); saveSats();
    return 'on';
  }

  /* 폴더 행성 이름 (금융 · AI · 영상 · 공부 …) */
  function folderName(pkg) { return (S.fnames && S.fnames[pkg]) || ''; }
  function setFolderName(pkg, name) {
    if (!S.fnames) S.fnames = {};
    const v = String(name || '').trim().slice(0, 10);
    if (v) S.fnames[pkg] = v; else delete S.fnames[pkg];
    store.set(K.fname, S.fnames);
    buildOrbit();
  }
  /* 분류별 자동 묶기: 같은 종류 앱이 2개 이상이면 첫 앱이 폴더 행성이 되고 나머지가 위성이 돼요 */
  function autoGroup() {
    ensureOrb();
    const apps = orbPicks();
    if (!apps.length) { toast('궤도에 앱이 없어요'); return 0; }
    const byKind = new Map();
    for (const a of apps) {
      if (!byKind.has(a.kind)) byKind.set(a.kind, []);
      byKind.get(a.kind).push(a);
    }
    const orbit = [], sats = {};
    const onOrbit = new Set(apps.map(a => a.pkg));
    let made = 0;
    for (const [kind, list] of byKind) {
      // 내장 구름 앱은 묶지 않고 그대로 둬요
      if (kind === 'grum') { for (const a of list) orbit.push(a.pkg); continue; }
      const members = list.slice();
      // 궤도에 같은 분류 앱이 하나뿐이면, 설치된 앱에서 하나만 더 데려와 첫 폴더를 만들어요 (최대 4개)
      if (members.length < 2 && made < 4) {
        const sib = S.apps.find(a => a.kind === kind && !onOrbit.has(a.pkg) && !members.some(m => m.pkg === a.pkg));
        if (sib) members.push(sib);
      }
      if (members.length >= 2) {
        const head = members[0];
        orbit.push(head.pkg);
        sats[head.pkg] = members.slice(1, 1 + SAT_MAX).map(a => a.pkg);
        for (const extra of members.slice(1 + SAT_MAX)) orbit.push(extra.pkg);
        if (S.fnames) S.fnames[head.pkg] = KIND_NAME[kind] || head.label;
        made++;
      } else {
        for (const a of members) orbit.push(a.pkg);
      }
    }
    S.orb = orbit.slice(0, ORB_COUNT);
    store.set(K.orb, S.orb);
    S.sats = sats; saveSats();
    store.set(K.fname, S.fnames || {});
    buildOrbit(); updateOrbDesc();
    return Object.keys(sats).length;
  }
  /* 🔔 알림 빛방울: 네이티브 브릿지가 있으면 개수를, 없으면 조용히 비워 둬요 */
  async function refreshNotifs() {
    if (!L) return;
    try {
      const r = await L.notifCounts();
      if (r && r.counts && typeof r.counts === 'object') { S.notif = r.counts; return; }
    } catch (e) { }
  }
  function notifCount(pkg) { return (S.notif && S.notif[pkg]) || 0; }

  /* ── 아이콘 그리기 ──
     진짜 아이콘(PNG)이 오면 그것, 아직/못 받았으면 직접 그린 아이콘(같은 색·심볼)을 써요.
     어떤 경우에도 앱이 서로 똑같이 보이지 않아요. */
  function iconSrc(a) {
    if (!a) return '';
    return a.icon || paintURL(a, iconPx(a));
  }
  function iconHTML(a) {
    return '<img src="' + iconSrc(a) + '" alt="" draggable="false">';
  }
  /* 그림은 화면에 보이는 크기의 2~3배로 그려야 레티나 화면에서도 또렷해요 */
  function iconPx() { return Math.min(144, Math.max(96, Math.round(44 * (window.devicePixelRatio || 2) * 1.3))); }
  /* 홈 · 독 · 서랍이 함께 쓰는 앱 아이콘. opt.grid 면 홈 칸에 놓여 끌어 옮길 수 있고,
     opt.drawer 면 서랍에서 홈으로 끌어낼 수 있어요. 길게 누르면 끌기가 시작되고,
     끌지 않고 그대로 떼면 그 자리 메뉴가 열려요. */
  function appButton(a, opt) {
    opt = opt || {};
    const b = document.createElement('button');
    b.className = 'app' + (opt.grid ? ' onhome' : ''); b.dataset.pkg = a.pkg; b.type = 'button';
    if (opt.grid) b.dataset.idx = opt.grid.idx;
    if (opt.grid) b.dataset.page = opt.grid.page;
    const top = S.use[a.pkg] || 0;
    b.innerHTML = '<span class="ic real">' + iconHTML(a) + (opt.badge && top >= 3 ? '<i class="top">' + Math.min(99, top) + '</i>' : '') + '</span><span class="lb">' + esc(labelOf(a)) + '</span>';
    b.setAttribute('aria-label', labelOf(a));
    bindIcon(b, a, opt);
    return b;
  }
  function bindIcon(b, a, opt) {
    let hold = 0, st = null, long = false, moved = false, upSeen = false;
    const from = opt.grid ? 'grid' : opt.dock ? 'dock' : 'drawer';
    const TAP = 16;                 // 실기기 손가락은 누르는 동안 조금 흔들려요 — 16px까지는 '누르기'
    b.addEventListener('pointerdown', ev => {
      if (ev.button && ev.button !== 0) return;
      moved = false; long = false; upSeen = false;
      st = { x: ev.clientX, y: ev.clientY, t: Date.now() };
      try { b.setPointerCapture(ev.pointerId); } catch (e) { }
      clearTimeout(hold);
      hold = setTimeout(() => {
        if (moved || DR.on) return;
        long = true;
        // 📌 하단 독: 그 자리 앱을 바로 바꾸는 시트를 열어요 (끌기 대신)
        if (from === 'dock') { openDockPick(opt.slot || 0); return; }
        // 홈·서랍: 끌어 옮기기
        startDrag({ kind: 'app', pkg: a.pkg }, b, {
          from, page: opt.grid ? opt.grid.page : undefined,
          idx: opt.grid ? opt.grid.idx : undefined, entry: opt.entry || null
        }, st);
      }, from === 'dock' ? 500 : 350);
    });
    b.addEventListener('pointermove', ev => {
      if (!st) return;
      if (Math.hypot(ev.clientX - st.x, ev.clientY - st.y) > TAP) { moved = true; clearTimeout(hold); }
    });
    b.addEventListener('pointerup', ev => {
      clearTimeout(hold);
      upSeen = true;
      try { b.releasePointerCapture(ev.pointerId); } catch (e) { }
      const wasLong = long, wasMoved = moved; st = null; moved = false; long = false;
      // 끌기가 남아 있으면 여기서 반드시 끝내요 (포인터가 사라져도 잠기지 않게)
      if (DR.on) { drUp(ev); return; }
      if (wasMoved) return;
      if (wasLong) {
        if (from === 'grid') appMenu(a, b, { page: opt.grid.page, entry: opt.entry });
        else if (from === 'dock') { /* 시트가 이미 열렸어요 */ }
        else appMenu(a, b, {});
        return;
      }
      tapLaunch(a, b);
    });
    b.addEventListener('pointercancel', () => { clearTimeout(hold); st = null; moved = false; long = false; });
    b.addEventListener('pointerleave', () => clearTimeout(hold));
    // 혹시 손을 뗀 신호(pointerup)를 못 받은 기기에서도 눌리도록 마지막 안전망
    b.addEventListener('click', () => { if (!upSeen && !DR.on) tapLaunch(a, b); });
    b.addEventListener('contextmenu', ev => ev.preventDefault());
  }
  /* 앱을 여는 한 곳 — 열리는 연출 + launch (실패해도 다음 누르기는 그대로 돼요) */
  function tapLaunch(a, b) {
    if (tapBlocked()) return;          // 원·끌기 뒤에 손을 떼며 생긴 헛클릭은 앱을 열지 않아요
    try { if (b) { b.classList.add('opening'); setTimeout(() => { try { b.classList.remove('opening'); } catch (e) { } }, 420); } } catch (e) { }
    let at = null;
    try { const r = b && b.getBoundingClientRect(); if (r && r.width) at = { x: r.left + r.width / 2, y: r.top + r.height / 2 }; } catch (e) { }
    launch(a, at, { icon: true });
  }

  /* ═══════════ 🚫 헛클릭 막이 — 끌기·원 그리기 뒤에는 아무 것도 눌리지 않아요 ═══════════
     블랙홀 원을 그리다 손을 떼면 그 손끝이 「구름」 아이콘 위에 있어 대화창이 튀어나오는 일이 있었어요.
     · 화면 어디든 손가락이 16px 넘게 움직였거나
     · 블랙홀 원(ring) 후보·발동이 있었거나
     · 끌기·그리기가 끝난 지 0.32초 안이거나
     · 아주 길게(0.9초) 누르고 뗀 뒤라면
     클릭 단계에서 캡처로 한 번만 막아요 (앱 아이콘·독·위젯·시트 단추 전부). */
  const TAPG = { x: 0, y: 0, t: 0, moved: 0, ring: false, big: 0 };
  function tapBlocked() {
    const now = performance.now();
    if (!TAPG.t || now - TAPG.t > 1600) return false;   // 오래된 기록·프로그램이 부른 클릭은 그대로
    if (TAPG.moved > 16) return true;                    // 16px 넘게 끌었어요
    if (TAPG.ring) return true;                          // 원(블랙홀) 그리기
    try { if (PHY.ring && (PHY.ring.armed || PHY.ring.fired)) return true; } catch (e) { }
    if (now - TAPG.big < 320) return true;               // 끌기·그리기 직후
    if (now - TAPG.t > 900) return true;                 // 길게 누른 손가락
    return false;
  }
  function bindTapGate() {    addEventListener('pointerdown', e => {
      TAPG.x = e.clientX; TAPG.y = e.clientY; TAPG.t = performance.now(); TAPG.moved = 0; TAPG.ring = false;
    }, true);
    addEventListener('pointermove', e => {
      if (!TAPG.t) return;
      const d = Math.hypot(e.clientX - TAPG.x, e.clientY - TAPG.y);
      if (d > TAPG.moved) TAPG.moved = d;
      if (TAPG.moved > 16) TAPG.big = performance.now();
      try { if (PHY.ring && (PHY.ring.armed || PHY.ring.fired)) TAPG.ring = true; } catch (er) { }
    }, true);
    addEventListener('pointerup', () => {
      // 이 손가락이 만든 click 은 그대로 막고, 그 뒤에 오는 프로그램 클릭은 통과시켜요
      setTimeout(() => { TAPG.t = 0; TAPG.moved = 0; TAPG.ring = false; }, 0);
    }, true);
    addEventListener('click', e => {
      // 🔒 화면 고정 중엔 🔒 단추·⚙ 설정 시트 밖의 클릭은 통째로 막아요 (아이콘·궤도가 열리지 않게)
      if (LOCK.on) {
        const t = e.target;
        const ok = t && t.closest && (t.closest('#lockbtn') || t.closest('#setbtn') || t.closest('#sheet') || t.closest('#toast'));
        if (!ok) { e.stopPropagation(); e.preventDefault(); return; }
      }
      if (tapBlocked()) { e.stopPropagation(); e.preventDefault(); }
    }, true);
  }
  /* ── 🧭 "런처 화면이 살아 있다"를 폰(MainActivity)과 app.js에 알려요 ──
     뒤로가기(손등 뒤집기 포함)가 대화창(index.html)으로 넘어가지 않게 하는 마지막 그물이에요.
     · 폰: GrumLauncher.launcherActive({on}) → MainActivity 가 뒤로가기를 런처 안에서만 처리해요
     · 웹: sessionStorage['holoAt'] — 런처를 떠난 직후 대화창이 '뒤로가기로' 열렸다면 app.js 가 곧바로 런처로 돌려보내요 */
  function tellLauncherAlive(on, mark) {
    if (SOLAR_MODE) return;   // 🪐 위젯 창은 런처 화면이 아니에요 (손 탭·뒤로가기 길을 건드리지 않게)
    try { if (L && L.launcherActive) L.launcherActive({ on: !!on }).catch(() => { }); } catch (e) { }
    if (mark) { try { sessionStorage.setItem('holoAt', String(Date.now())); } catch (e) { } }
  }
  // 런처를 '떠날 때'만 시각을 남겨요 (홈 버튼으로 잠깐 나간 것과 구분하려고)
  addEventListener('pagehide', () => tellLauncherAlive(false, true));
  addEventListener('pageshow', () => tellLauncherAlive(true, false));
  document.addEventListener('visibilitychange', () => { if (!document.hidden) tellLauncherAlive(true, false); });

  /* ── 🧲 위젯도 길게 눌러(0.45초) 끌어 옮겨요 (앱·폴더와 같은 자유 배치) ── */
  function bindWidgetDrag(d, e, p) {
    let hold = 0, st = null, moved = false, long = false;
    d.addEventListener('pointerdown', ev => {
      if (ev.button && ev.button !== 0) return;
      if (ev.target.closest && ev.target.closest('.wx-del, textarea, input, button, a')) return;   // ✕·메모 입력은 그대로
      st = { x: ev.clientX, y: ev.clientY, t: Date.now() }; moved = false; long = false;
      clearTimeout(hold);
      hold = setTimeout(() => {
        if (moved || DR.on) return;
        long = true;
        startDrag({ kind: e.t, entry: e }, d, { from: 'grid', page: p, idx: e.idx, entry: e }, st);
      }, 450);
    });
    d.addEventListener('pointermove', ev => {
      if (!st) return;
      if (Math.hypot(ev.clientX - st.x, ev.clientY - st.y) > 12) { moved = true; clearTimeout(hold); }
    });
    const end = () => { clearTimeout(hold); st = null; };
    d.addEventListener('pointerup', end);
    d.addEventListener('pointercancel', end);
    d.addEventListener('contextmenu', ev => ev.preventDefault());
  }

  /* ── 홈 · 독 ── */
  function homePicks() {
    const out = [], seen = new Set();
    const add = a => { if (a && !seen.has(a.pkg)) { seen.add(a.pkg); out.push(a); } };
    for (let p = 1; p <= (S.pages || 0); p++) {
      for (const e of pageList(p)) {
        if (e.t === 'app') add(appOf(e.pkg));
        else if (e.t === 'folder') (e.apps || []).forEach(x => add(appOf(x)));
      }
    }
    for (const p of (S.orb || [])) add(appOf(p));
    for (const a of dockPicks()) add(a);
    return out;
  }
  /* ── 📌 하단 고정 독: 고정한 만큼만(최대 9개) 빈 칸 없이 한 줄에 ── */
  const DOCK_MAX = 9;
  function dockPicks() {
    const out = [], seen = new Set();
    const add = a => { if (a && !seen.has(a.pkg) && out.length < DOCK_MAX) { seen.add(a.pkg); out.push(a); } };
    // 고정해 둔 앱이 있으면 '넣은 만큼만' 그대로 (빈 칸·자동 채우기 없음)
    const pinned = (S.dockPin || []).filter(Boolean).slice(0, DOCK_MAX);
    if (pinned.length) { pinned.forEach(p => add(appOf(p))); return out; }
    // 처음(고정한 적 없음)에는 지금처럼 자주 쓰는 5개 + 구름
    const top = topApps(4, true);
    if (top.length >= 2) { add(top[0]); add(top[1]); add(appOf('grum://chat')); add(top[2]); add(top[3]); }
    else { top.forEach(add); }
    if (out.length < 5) add(appOf('grum://chat'));
    for (const k of ['phone', 'sms', 'camera', 'browser', 'gallery']) { if (out.length >= 5) break; pickKind(k).forEach(add); }
    // 앱 목록을 아직 못 읽었을 때도 독이 비지 않게 내장 앱(구름·소드 월드…)으로 채워요
    if (!S.apps.length || S.booting) for (const b of BUILT) { if (out.length >= 5) break; add(appOf(b.pkg)); }
    for (const a of S.apps) { if (out.length >= 5) break; add(a); }
    return out;
  }
  function renderDock() {
    const dock = $('dock'); if (!dock) return;
    const rows = dockPicks();
    const n = Math.max(1, rows.length);
    // 6~9개가 돼도 한 줄에 들어가게 칸·아이콘을 스스로 줄여요
    const gap = n >= 8 ? 2 : n >= 6 ? 3 : 4;
    const pad = 7;
    const wide = window.innerWidth >= 600;
    const avail = (dock.clientWidth || window.innerWidth - 32) - pad * 2;
    const cell = Math.max(18, (avail - gap * (n - 1)) / n);
    const ic = Math.round(Math.max(24, Math.min(wide ? 54 : 46, cell - 6)));
    dock.style.setProperty('--dock-n', n);
    dock.style.setProperty('--dock-gap', gap + 'px');
    dock.style.setProperty('--dock-ic', ic + 'px');
    dock.innerHTML = '';
    rows.forEach((a, i) => dock.appendChild(appButton(a, { dock: true, slot: i })));
    pushHandTargets(180);
  }

  /* ── 📌 하단 독: 꾸욱(0.5초) 누르면 그 자리 앱을 바꾸거나 더해요 (최대 9개) ── */
  let dockSlot = 0, dockOpenAt = 0, dockAdd = false;
  function openDockPick(slot, addMode) {
    dockAdd = !!addMode;
    dockSlot = Math.max(0, Math.min(DOCK_MAX - 1, slot | 0));
    dockOpenAt = Date.now();
    renderDockPick();
    $('dockpick').classList.remove('hidden');
    try { if (window.Native && Native.haptic) Native.haptic(2); } catch (e) { }
  }
  function closeDockPick() { $('dockpick').classList.add('hidden'); }
  function pinDock(slot, pkg) {
    const list = dockPicks().map(a => (a && a.pkg) || '');
    if (!list.length) list.push(pkg);
    else if (slot >= 0 && slot < list.length) {
      const dup = list.indexOf(pkg);
      if (dup >= 0 && dup !== slot) { const t = list[slot]; list[slot] = pkg; list[dup] = t; }   // 이미 있으면 자리를 바꿔요
      else list[slot] = pkg;
    } else list.push(pkg);
    S.dockPin = list.filter(Boolean).slice(0, DOCK_MAX);
    store.set(K.dock, S.dockPin);
    renderDock();
  }
  /* ＋ 추가: 고정한 만큼 뒤에 한 칸씩 더해요 (최대 9개) */
  function addDock(pkg) {
    if (!pkg) return 'none';
    const list = dockPicks().map(a => a.pkg);
    if (list.includes(pkg)) return 'dup';
    if (list.length >= DOCK_MAX) return 'full';
    list.push(pkg);
    S.dockPin = list.slice(0, DOCK_MAX);
    store.set(K.dock, S.dockPin);
    renderDock();
    return 'ok';
  }
  function removeDock(slot) {
    const list = dockPicks().map(a => a.pkg);
    if (list.length <= 1) return 'min';
    if (slot < 0 || slot >= list.length) return 'none';
    list.splice(slot, 1);
    S.dockPin = list.slice(0, DOCK_MAX);
    store.set(K.dock, S.dockPin);
    renderDock();
    return 'ok';
  }
  function renderDockPick() {
    const box = $('dockgrid'); if (!box) return;
    const cur = dockPicks();
    const curPkg = !dockAdd && cur[dockSlot] ? cur[dockSlot].pkg : '';
    const n = $('dockn'); if (n) n.textContent = cur.length + ' / ' + DOCK_MAX;
    const tip = $('docktip');
    if (tip) tip.textContent = dockAdd
      ? '고른 앱이 독 뒤에 한 칸씩 더해져요 — 넣는 만큼 칸이 늘고 아이콘은 저절로 작아져요 (최대 9개).'
      : (dockSlot + 1) + '번째 자리에 놓을 앱을 골라요. 고른 앱은 하단 독에 바로 놓이고 다음에도 그대로 남아요.';
    const addB = $('dockadd'), delB = $('dockdel');
    if (addB) { addB.disabled = cur.length >= DOCK_MAX; addB.classList.toggle('on', dockAdd); }
    if (delB) { delB.disabled = dockAdd || cur.length <= 1; }
    box.innerHTML = '';
    const rows = S.apps.concat(BUILT);
    for (const a of rows) {
      const b = document.createElement('button');
      b.type = 'button'; b.className = 'pa' + (a.pkg === curPkg ? ' on' : ''); b.dataset.pkg = a.pkg;
      b.innerHTML = iconHTML(a) + '<span>' + esc(labelOf(a)) + '</span><i class="ck">✓</i>';
      b.onclick = () => {
        if (dockAdd) {
          const r = addDock(a.pkg);
          if (r === 'full') return toast('독은 최대 9개까지예요');
          if (r === 'dup') return toast(labelOf(a) + '은(는) 이미 고정돼 있어요');
          try { if (window.Native && Native.haptic) Native.haptic(1); } catch (e) { }
          closeDockPick();
          toast(labelOf(a) + ' · 독에 더했어요 (' + dockPicks().length + '/' + DOCK_MAX + ')');
          return;
        }
        pinDock(dockSlot, a.pkg);
        try { if (window.Native && Native.haptic) Native.haptic(1); } catch (e) { }
        closeDockPick();
        toast(labelOf(a) + '을(를) 고정했어요');
      };
      box.appendChild(b);
    }
  }
  function renderHome() {
    ensureLayout();
    normalizeLayout();
    renderPages();
    renderDock();
    renderAsideTop();
    const pn = $('pagen'); if (pn) pn.textContent = S.pages;
    pushHandTargets(240);
  }

  /* 🧲 손 커서 자석: 홈 화면 아이콘·궤도 행성 자리를 네이티브(접근성 서비스)에 알려 줘요.
     좌표를 몰라도 누를 수 있게, 0.2~0.6초에 한 번만 모아 보내요 (렉·배터리 영향 거의 없음). */
  let htAt = 0, htTimer = 0;
  function pushHandTargets(delay) {
    if (!OV || !OV.handTargets) return;
    clearTimeout(htTimer);
    htTimer = setTimeout(() => {
      const now = performance.now();
      if (now - htAt < 400) return;
      htAt = now;
      try {
        const pts = [];
        const W = innerWidth || 1, H = innerHeight || 1;
        document.querySelectorAll('#home .app, #dock .app').forEach(el => {
          if (!el.offsetParent) return;                    // 숨은 페이지(display:none)는 빼요
          const r = el.getBoundingClientRect();
          if (r.width < 10 || r.height < 10) return;
          if (r.bottom < 0 || r.top > H || r.right < 0 || r.left > W) return;
          pts.push([(r.left + r.width / 2) / W, (r.top + r.height / 2) / H]);
        });
        // 궤도(캔버스) 위 행성은 캔버스 좌표를 화면 좌표로 바꿔 넣어요
        const c = cv();
        if (c && !O.hidden && O.list && O.list.length) {
          const cr = c.getBoundingClientRect();
          for (const it of O.list) {
            const x = cr.left + it.x, y = cr.top + it.y;
            if (x < 0 || x > W || y < 0 || y > H) continue;
            pts.push([x / W, y / H]);
          }
        }
        const r = OV.handTargets({ pts: pts.slice(0, 80) });
        if (r && r.catch) r.catch(() => { });   // 예전 판(메서드 없음)이면 조용히 넘어가요
      } catch (e) { }
    }, delay == null ? 120 : delay);
  }  function renderAsideTop() {
    const ol = $('asidetop'); if (!ol) return;
    const rows = (topApps(5, true).length ? topApps(5, true) : homePicks().slice(0, 5));
    ol.innerHTML = '';
    rows.forEach((a, i) => {
      const li = document.createElement('li');
      li.innerHTML = '<span class="n">' + (i + 1) + '</span>' + iconHTML(a) + '<span>' + esc(labelOf(a)) + '</span>';
      li.onclick = () => launch(a, null, { icon: true });
      ol.appendChild(li);
    });
    if (!rows.length) ol.innerHTML = '<li><span class="g">◈</span><span>앱을 열어 보면 여기에 쌓여요</span></li>';
  }

  /* ── 모든 앱 (격자 · 분류 묶음) ── */
  /* 🆕 최신 다운 앱: 최근에 깔거나 업데이트한 순서로 보여 줘요 (시스템 기본 앱은 빼고).
     S.cat 에 이 값을 담아 두면 분류 대신 '최신순' 목록이 돼요. */
  const RECENT_CAT = '@recent';
  const RECENT_MAX = 30;
  function recencyOf(a) { return Math.max(Number(a && a.installedAt) || 0, Number(a && a.updatedAt) || 0); }
  function recentApps() {
    const pool = S.apps.filter(a => !a.sys && String(a.pkg || '').indexOf('grum://') !== 0);
    const known = pool.filter(a => recencyOf(a) > 0)
      .sort((a, b) => recencyOf(b) - recencyOf(a) || labelOf(a).localeCompare(labelOf(b)));
    // 아직 설치 시각을 모르는 앱(예전에 기억해 둔 목록)은 뒤에 이름순으로 붙여요 — 빈 화면이 되지 않게
    const unknown = pool.filter(a => !(recencyOf(a) > 0))
      .sort((a, b) => labelOf(a).localeCompare(labelOf(b)));
    return known.slice(0, RECENT_MAX).concat(unknown.slice(0, Math.max(0, RECENT_MAX - known.length)));
  }
  /* ── ⚙️ 시스템 설정 바로가기 (서랍 검색 연관 검색) ──
     검색창에 '보안'·'와이파이'·'자동차단'처럼 폰 설정 낱말을 넣으면
     앱 목록 위에 그 설정 화면 칩이 같이 떠요. 누르면 폰 설정이 바로 열려요. */
  const SETTINGS_LINKS = [
    { act: 'security', label: '보안 및 개인정보 보호', icon: '🔒', keys: ['보안', '보안및개인정보', '자동차단', '자동차단설정', '차단', '잠금', '개인정보', 'security'] },
    { act: 'unknown_apps', label: '알 수 없는 앱 설치 허용', icon: '📦', keys: ['출처', '알수없는앱', '알수없음', '외부앱', '설치허용', '설치', 'unknown', 'sideload', 'apk'] },
    { act: 'wifi', label: 'Wi-Fi', icon: '📶', keys: ['와이파이', '와이파이설정', 'wifi', '무선', '공유기'] },
    { act: 'bluetooth', label: '블루투스', icon: '🔵', keys: ['블루투스', 'bluetooth', 'bt', '이어폰', '기기연결'] },
    { act: 'accessibility', label: '접근성', icon: '✋', keys: ['접근성', 'accessibility', '손으로', '손조작', '시뮬레이션'] },
    { act: 'home', label: '홈 앱', icon: '🏠', keys: ['홈', '홈앱', '기본홈', '런처', 'home', 'launcher'] },
    { act: 'default_apps', label: '기본 앱', icon: '📌', keys: ['기본앱', '기본', 'default', '기본브라우저'] },
    { act: 'display', label: '화면', icon: '🖥️', keys: ['화면', '밝기', '글자크기', 'display', '다크모드'] },
    { act: 'sound', label: '소리·진동', icon: '🔊', keys: ['소리', '볼륨', '진동', '무음', 'sound', 'volume'] },
    { act: 'notification', label: '알림', icon: '🔔', keys: ['알림', 'notification', '방해금지'] },
    { act: 'battery', label: '배터리 절전', icon: '🔋', keys: ['배터리', '절전', 'battery', '오래가기'] },
    { act: 'battery_opt', label: '배터리 최적화 제외', icon: '🔌', keys: ['배터리최적화', '최적화', '백그라운드', 'batteryoptimization'] },
    { act: 'location', label: '위치', icon: '📍', keys: ['위치', 'location', 'gps', '지도권한'] },
    { act: 'apps', label: '앱 관리', icon: '📱', keys: ['앱', '앱관리', '앱정보', '어플', 'apps'] },
    { act: 'storage', label: '저장공간', icon: '💾', keys: ['저장공간', '저장소', '용량', '메모리', 'storage'] },
    { act: 'overlay', label: '다른 앱 위에 표시', icon: '🪟', keys: ['다른앱위에', '오버레이', 'overlay', '위에표시'] },
    { act: 'settings', label: '폰 설정', icon: '⚙️', keys: ['설정', 'settings', '환경설정'] }
  ];
  function settingsHits() {
    const q = norm(S.q);
    if (!q) return [];
    const scored = [];
    for (const s of SETTINGS_LINKS) {
      let best = 0;
      for (const k of s.keys) {
        const nk = norm(k);
        if (!nk) continue;
        const sc = nk === q ? 3 : (nk.indexOf(q) === 0 || q.indexOf(nk) === 0) ? 2 :
          (nk.includes(q) || q.includes(nk)) ? 1 : 0;
        if (sc > best) best = sc;
      }
      if (best > 0) scored.push({ s, best });
    }
    scored.sort((a, b) => b.best - a.best);
    return scored.slice(0, 4).map(x => x.s);
  }
  function openSetting(act) {
    if (!L || !L.openSystemSetting) return toast('폰 앱에서만 설정을 열 수 있어요');
    try {
      Promise.resolve(L.openSystemSetting({ action: act, pkg: 'com.seacat.grumhome' }))
        .catch(() => toast('설정 화면을 열지 못했어요'));
    } catch (e) { toast('설정 화면을 열지 못했어요'); }
  }
  function renderSetChips(box) {
    const hits = settingsHits();
    if (!hits.length) return;
    const wrap = document.createElement('div');
    wrap.className = 'setchips';
    const em = document.createElement('em');
    em.textContent = '⚙️ 시스템 설정';
    wrap.appendChild(em);
    hits.forEach(s => {
      const b = document.createElement('button');
      b.type = 'button';
      b.textContent = s.icon + ' ' + s.label;
      b.onclick = () => openSetting(s.act);
      wrap.appendChild(b);
    });
    box.appendChild(wrap);
  }
  function cats() {
    const kinds = new Set(S.apps.map(a => a.kind));
    const order = ['phone', 'sms', 'camera', 'browser', 'video', 'music', 'gallery', 'mail', 'map', 'calendar', 'clock', 'calc', 'store', 'settings', 'app'];
    return order.filter(k => kinds.has(k));
  }
  function renderCats() {
    const box = $('cats'); if (!box) return;
    box.innerHTML = '';
    const mk = (key, label) => {
      const b = document.createElement('button'); b.textContent = label; b.className = S.cat === key ? 'on' : '';
      b.onclick = () => { S.cat = key; S.q = ''; $('q2').value = ''; renderCats(); renderAll(); };
      box.appendChild(b);
    };
    mk('', '전체');
    for (const k of cats()) mk(k, KIND_NAME[k] || k);
    // 🆕 최신 다운 앱은 맨 앞에 (분류 줄을 밀어도 늘 보이게). 한 번 더 누르면 전체로 돌아가요
    const rb = document.createElement('button');
    rb.textContent = '🆕 최신 다운 앱';
    rb.className = 'recent' + (S.cat === RECENT_CAT ? ' on' : '');
    rb.onclick = () => { S.cat = S.cat === RECENT_CAT ? '' : RECENT_CAT; S.q = ''; $('q2').value = ''; renderCats(); renderAll(); };
    box.insertBefore(rb, box.firstChild);
  }
  function filtered() {
    let rows = S.apps.slice().sort((a, b) => (S.use[b.pkg] || 0) - (S.use[a.pkg] || 0) || labelOf(a).localeCompare(labelOf(b)));
    if (S.cat === RECENT_CAT) rows = recentApps();
    else if (S.cat) rows = rows.filter(a => a.kind === S.cat);
    // 🔤 한글로 쳐도 영어 이름 앱이 걸리게: 실제 이름 + 패키지 + 한글 별칭 + 한글 발음
    if (String(S.q || '').trim()) rows = rankApps(rows, S.q);
    return rows;
  }
  function renderAll() {
    const box = $('allgrid'); if (!box) return;
    box.innerHTML = '';
    const rc = S.cat === RECENT_CAT;
    let rows = filtered();
    $('appcount').textContent = rows.length + '개 앱' + (rc ? ' · 최신 다운 순' : (S.cat ? ' · ' + (KIND_NAME[S.cat] || '') : ''));
    if ($('wrapnote')) $('wrapnote').textContent = rc ? '최근에 깔거나 업데이트한 순서예요 (기본 앱 빼고)' : '길게 눌러 홈 페이지로 끌어다 놓기';
    if (S.q) renderSetChips(box);          // ⚙️ 검색 낱말에 맞는 폰 설정 바로가기
    if (!rows.length) {
      const note = document.createElement('div');
      note.className = 'empty-note';
      note.innerHTML = rc ? '최근에 깔거나 업데이트한 앱이 없어요.<br>⚙️ 에서 앱 목록을 새로고침해 보세요.' : '맞는 앱이 없어요.<br>이름을 줄여 보거나 ⚙️ 에서 목록을 새로고침해 주세요.';
      box.appendChild(note);
      return;
    }
    const grouped = !S.q && !rc && !S.cat && window.innerWidth < 600;
    // 모아 보기: 같은 분류를 한 덩어리로 모아요 (앱 → 음악 → 사진 … 순서)
    if (grouped) {
      const order = ['phone', 'sms', 'camera', 'browser', 'video', 'music', 'gallery', 'mail', 'map', 'calendar', 'clock', 'calc', 'store', 'settings', 'app'];
      const idx = k => { const i = order.indexOf(k); return i < 0 ? order.length : i; };
      rows = rows.slice().sort((a, b) => idx(a.kind) - idx(b.kind) ||
        (S.use[b.pkg] || 0) - (S.use[a.pkg] || 0) || labelOf(a).localeCompare(labelOf(b)));
    }
    let lastKind = '';
    rows.forEach(a => {
      if (grouped && a.kind !== lastKind) { lastKind = a.kind; const h = document.createElement('div'); h.className = 'gh'; h.innerHTML = '<em>' + esc(KIND_NAME[a.kind] || '앱') + '</em>'; box.appendChild(h); }
      box.appendChild(appButton(a, { badge: true, drawer: true }));
    });
    if (!S.q && !S.cat) buildOrbit();
  }

  /* ═══════════ 🪐 홈 페이지: 순환 멀티 페이지 · 자유 배치 · 모음 폴더 · 위젯 ═══════════
     0번 페이지는 구름 태양계(행성 궤도), 1번부터는 앱을 손으로 놓는 자유 배치 페이지예요.
     · 마지막 페이지에서 더 넘기면 태양계로, 태양계에서 반대로 넘기면 마지막 페이지로 돌아와요
     · 앱 서랍에서 길게 눌러 홈 칸으로 끌어다 놓고, 아이콘 위에 포개면 모음 폴더가 돼요
     · 위젯(날씨·일정·메모·빠른 질문)을 빈 칸에 놓고, 설정에서 모양·크기·투명도·격자를 바꿔요 */
  const SHAPES = { circle: '50%', squircle: '34%', round: '22%' };
  const WNAME = { month: '📅 월간 달력', weather: '날씨', agenda: '오늘 일정', memo: '메모', ask: '빠른 질문' };
  // 📅 달력은 한 달(7칸 × 6줄)을 그려야 해서 넓게(4칸) 잡아요. 세로는 격자 3줄.
  const WDIM = { month: { w: 4, h: 4 }, weather: { w: 2, h: 1 }, agenda: { w: 2, h: 1 }, memo: { w: 2, h: 2 }, ask: { w: 2, h: 1 } };
  const P = { i: 0, n: 1, track: false };
  /* 🎞 페이지 판은 **transform 하나만**, 그리고 프레임에 한 번만 써요 (끊김 없는 60fps 추종).
     v1.0.12: 넘김 애니메이션을 이 한 곳(pgSnapTo·pgGlide·flipWrap)에서만 다뤄요 —
     예약이 겹치거나 transition 이 도중에 끊겨 '튐·잔상·깜빡임'이 생기지 않게 하려고요.
     · 끌 때: 판이 손가락을 1:1 로 따라와요 (snap 클래스를 빼면 전환이 없어요)
     · 놓을 때: pgGlide 가 지금 자리에서 목적지까지 묵직하게 감속하며 넘어가요 (거리에 따라 시간이 늘어나요)
     · 순환 경계(마지막↔처음): flipWrap 이 판을 목적지에 '딱' 놓고 보이던 페이지만 보정값으로 붙잡은 뒤,
       두 페이지를 같은 방향으로 한 장씩 미끄러뜨려요 → 화면이 튀지 않고 빈칸도 보이지 않아요 */
  let PGDRAW = 0, PGWANT = 0;
  const PG = { timer: 0, fin: null };
  // 뒤로 물러난 페이지의 모양 (index.html 의 .page 와 같은 값 · 시험이 견줘요)
  const depthAt = x => 'translate3d(' + x + '%,0,-56px) scale(.968)';

  function pagerApply(v) {
    PGDRAW = 0;
    const pg = $('pager');
    if (pg) pg.style.transform = 'translate3d(' + v + '%,0,0)';
  }
  function pagerTarget(v) {          // 손가락을 따라갈 때: 다음 프레임에 한 번만
    PGWANT = v;
    if (!PGDRAW) PGDRAW = requestAnimationFrame(() => pagerApply(PGWANT));
  }
  function pagerNow(v) {            // 확정·복귀: 밀린 프레임을 버리고 바로
    if (PGDRAW) { cancelAnimationFrame(PGDRAW); PGDRAW = 0; }
    PGWANT = v;
    pagerApply(v);
  }
  /** 진행 중인 넘김을 지금 끝내요 (transitionend·안전 타이머·개별 transform 을 모두 정리) */
  function pgFinish() {
    const fin = PG.fin;
    PG.fin = null;
    if (PG.timer) { clearTimeout(PG.timer); PG.timer = 0; }
    if (fin) { try { fin(); } catch (e) { } }
  }
  /** 페이지마다 남은 개별 transform 을 지워요 (다음 넘김에 흔적이 남지 않게).
      ⚠ 지울 때 .page 의 480ms 전환이 살아 있으면 '지운 자리까지 미끄러지는' 잔상이 생겨요 →
         전환을 0ms 로 잠깐 잠그고 지운 뒤, 한 번 리플로해 값을 확정하고 다시 풀어요. */
  function pgOwnersClear() {
    const pg = $('pager'); if (!pg) return;
    const kids = pg.children;
    for (let k = 0; k < kids.length; k++) kids[k].style.transitionDuration = '0ms';
    for (let k = 0; k < kids.length; k++) kids[k].style.transform = '';
    void pg.offsetWidth;                 // 지금 이 자리에서 '전환 없이' 확정
    for (let k = 0; k < kids.length; k++) kids[k].style.transitionDuration = '';
  }
  /** transition 없이 이 자리로 (끌기 시작·즉시 이동·되돌리기) */
  function pgSnapTo(v) {
    pgFinish();
    const pg = $('pager'); if (!pg) return;
    pg.classList.remove('snap');
    pg.style.transitionDuration = '0ms';
    pagerNow(v);
    void pg.offsetWidth;                // 리플로: 다음 전환이 '이 자리'에서 출발해요
  }
  /** 한 요소의 transform 전환이 끝나면 fin() — transitionend 가 안 와도 ms+200 뒤 반드시 끝내요 */
  function pgWatch(el, ms, fin) {
    let done = false;
    const end = () => {
      if (done) return; done = true;
      if (el) el.removeEventListener('transitionend', onEnd);
      if (PG.timer) { clearTimeout(PG.timer); PG.timer = 0; }
      PG.fin = null;
      if (fin) { try { fin(); } catch (e) { } }
    };
    const onEnd = ev => { if ((!el || ev.target === el) && (ev.propertyName === 'transform' || !ev.propertyName)) end(); };
    if (el) el.addEventListener('transitionend', onEnd);
    PG.fin = end;
    PG.timer = setTimeout(end, Math.max(120, Math.round(ms)) + 200);
    return end;
  }
  /** 묵직하게 감속하며 v 로 이동해요 (판 전체를 한 번에) */
  function pgGlide(v, ms, fin) {
    pgFinish();
    const pg = $('pager'); if (!pg) { if (fin) fin(); return; }
    pg.classList.add('snap');
    pg.style.transitionDuration = ms + 'ms';
    pagerNow(v);
    pgWatch(pg, ms, fin);
  }
  /** 지금 페이지에만 .cur (앞으로 나온 페이지) — 나머지는 뒤로 물러나요 */
  function markCur(i) {
    const pg = $('pager'); if (!pg) return;
    const kids = pg.children;
    for (let k = 0; k < kids.length; k++) kids[k].classList.toggle('cur', k === i);
  }
  /** 목적지까지 남은 거리에 맞춰 시간을 정해요 (한 장 = 480ms, 조금만 남았으면 짧게) */
  function pgMs(from, to) {
    const frac = Math.min(1.5, Math.abs(to - from) / 100);
    return Math.round(210 + 270 * frac);
  }
  const DR = { on: false, item: null, from: null, el: null, sx: 0, sy: 0, x: 0, y: 0, moved: 0, t0: 0, hot: null, ghost: null };
  let FD = { entry: null, page: 0 };
  let folderSeq = 1;

  /* 처음 켰을 때의 자유 배치: 비어 있어요 (0페이지 태양계 + 아래 독만 기본)
     예전 버전은 여기에 앱 16개·위젯 4개를 자동으로 깔았지만, 주인이 직접 놓은 배치만 남기도록 바꿨어요. */

  const perf = () => Math.max(4, (S.grid.cols | 0) * (S.grid.rows | 0));
  function cover(idx, w, h) {
    const cols = S.grid.cols, rows = S.grid.rows, out = [];
    const c0 = ((idx % cols) + cols) % cols, r0 = Math.floor(idx / cols);
    for (let r = r0; r < r0 + h && r < rows; r++) for (let c = c0; c < c0 + w && c < cols; c++) out.push(r * cols + c);
    return out;
  }
  function usedCells(list, skip) {
    const used = new Set();
    for (const e of list) {
      if (skip && e === skip) continue;
      for (const k of cover(e.idx | 0, e.w || 1, e.h || 1)) used.add(k);
    }
    return used;
  }
  function firstFreeIn(list, w, h, skip) {
    const used = usedCells(list, skip);
    const cols = S.grid.cols, rows = S.grid.rows;
    for (let idx = 0; idx < cols * rows; idx++) {
      const cells = cover(idx, w, h);
      if (cells.length < w * h) continue;
      if (cells.some(k => used.has(k))) continue;
      return idx;
    }
    return -1;
  }
  const pageList = p => (S.layout && S.layout.map && S.layout.map[p]) || [];

  function sizeKey() { return window.innerWidth >= 600 ? 'wide' : 'narrow'; }
  function defaultGridFor(sz) { return sz === 'wide' ? { cols: 6, rows: 5 } : { cols: 4, rows: 5 }; }
  /* 접었을 때·펼쳤을 때(태블릿) 배치를 따로 기억해요. 저장된 배치가 있으면 절대 새로 덮지 않아요. */
  function saveLayout() {
    if (!S.layout || !S.layout.map) return;          // 읽지 못한 상태로 덮어써서 배치를 잃지 않게
    if (!S.layouts) S.layouts = {};
    S.layouts[S.size] = { pages: S.pages, grid: { cols: S.grid.cols, rows: S.grid.rows }, map: (S.layout && S.layout.map) || {} };
    const rec = { v: LAYOUT_VER, size: S.size, all: S.layouts, at: Date.now() };
    store.set(K.layout, rec);
    // 🛟 한 벌 더 백업 (업데이트·손상 뒤에도 주인 배치를 되살릴 수 있게)
    let has = false;
    for (const k in S.layouts) { const m = S.layouts[k] && S.layouts[k].map; if (m) for (const p in m) if ((m[p] || []).length) { has = true; break; } if (has) break; }
    if (has) store.set(K.layout + '.bak', rec);
  }
  function applySizeSlot(sz, fresh) {
    S.size = sz;
    const slot = !fresh && S.layouts ? S.layouts[sz] : null;
    if (slot) {
      S.pages = Math.max(1, Math.min(6, (slot.pages | 0) || 3));
      S.grid = (slot.grid && slot.grid.cols) ? { cols: slot.grid.cols | 0, rows: (slot.grid.rows | 0) || 5 } : defaultGridFor(sz);
      S.layout = { map: slot.map || {} };
    } else {
      S.pages = 3;
      S.grid = defaultGridFor(sz);
      S.layout = null;                     // 이 크기에서는 처음 배치를 새로 만들어요
    }
  }
  function saveIconOpt() { store.set(K.iconopt, S.icon); }

  /* 저장된 배치를 읽고, 겹친 칸·범위 밖 칸만 조용히 바로잡아요.
     ⚠ 앱 목록을 아직 못 읽었거나(업데이트 직후·일시 오류) 앱이 잠깐 안 보여도 항목을 지우지 않아요.
       (예전엔 이때 앱·폴더를 지워 버려서 업데이트 후 배치가 사라졌어요. 이제는 자리만 비워 두고 돌아오면 다시 보여 줘요.) */
  function normalizeLayout() {
    if (!S.layout || typeof S.layout !== 'object' || !S.layout.map) S.layout = { map: {} };
    S.pages = Math.max(1, Math.min(6, (S.pages | 0) || 3));
    // ⚠ 시작 직후에는 내장 앱만 임시로 들어 있어요(S.booting) — 이때는 '없는 앱'을 가리지 않아요
    const known = S.apps.length > 0 && !S.booting;
    for (let p = 1; p <= S.pages; p++) {
      const src = Array.isArray(S.layout.map[p]) ? S.layout.map[p].slice() : [];
      const out = [], used = new Set();
      for (const raw of src) {
        if (!raw) continue;
        const e = raw;
        if (e.t === 'app') {
          if (!e.pkg) continue;
          if (known && !S.byPkg.has(e.pkg)) e.miss = 1; else delete e.miss;   // 지우지 않고 '자리만 지킴'
        }
        else if (e.t === 'folder') {
          e.apps = (e.apps || []).filter(x => x);
          e.id = e.id || ('f' + (folderSeq++) + Date.now().toString(36).slice(-3));
          // 폴더가 비어도 지우지 않아요 (앱 이름을 못 읽었을 뿐일 수 있어요)
        } else if (e.t === 'widget') {
          if (!WDIM[e.kind]) continue;
          e.w = e.w || WDIM[e.kind].w; e.h = e.h || WDIM[e.kind].h;
        } else if (e.t === 'syswidget') {
          if (!e.id) continue;
          e.w = e.w || 2; e.h = e.h || 2;
        } else continue;
        const w = e.w || 1, h = e.h || 1;
        let idx = Number.isFinite(e.idx) ? e.idx : 0;
        let cells = cover(idx, w, h);
        if (cells.length < w * h || cells.some(k => used.has(k))) {
          idx = firstFreeIn(out, w, h);
          if (idx < 0) continue;
          cells = cover(idx, w, h);
        }
        cells.forEach(k => used.add(k));
        e.idx = idx;
        out.push(e);
      }
      out.sort((a, b) => a.idx - b.idx);
      S.layout.map[p] = out;
    }
    for (const k of Object.keys(S.layout.map)) if ((+k) > S.pages) delete S.layout.map[k];
  }
  /* 처음 설치(저장된 배치가 정말 없을 때)에만: 빈 페이지들. 앱·위젯을 자동으로 깔지 않아요. */
  function ensureLayout() {
    if (S.layout && S.layout.map && Object.keys(S.layout.map).length) { normalizeLayout(); return; }
    const map = {};
    for (let p = 1; p <= S.pages; p++) map[p] = [];
    S.layout = { map };
    normalizeLayout();
  }

  /* ── 아이콘: 모양 · 크기 · 투명도 · 격자 (설정에서 바로) ── */
  function applyHomeStyle() {
    const home = $('home'); if (!home) return;
    home.style.setProperty('--icr', SHAPES[S.icon.shape] || SHAPES.squircle);
    home.style.setProperty('--icop', String(S.icon.alpha == null ? 1 : S.icon.alpha));
    const cols = S.grid.cols, rows = S.grid.rows;
    const stage = $('stage');
    const W = (stage && stage.clientWidth) || innerWidth;
    const H = (stage && stage.clientHeight) || Math.max(240, innerHeight * 0.6);
    const cw = (W - 4 - (cols - 1) * 3) / cols;
    const rh = (H - 12 - (rows - 1) * 7) / rows;
    let px = Math.round(Math.min(cw * 0.86, rh * 0.84) * (S.icon.size || 1));
    px = Math.max(20, Math.min(150, px));
    home.style.setProperty('--ic', px + 'px');
  }

  /* ── 페이지 그리기 ── */
  function renderDots() {
    const box = $('dots'); if (!box) return;
    box.innerHTML = '';
    for (let i = 0; i < P.n; i++) {
      const b = document.createElement('button');
      b.type = 'button'; b.className = 'dot' + (i === P.i ? ' on' : '');
      b.setAttribute('aria-label', i === 0 ? '태양계' : (i + ' 페이지'));
      b.onclick = ev => { ev.stopPropagation(); setPage(i); };
      box.appendChild(b);
    }
  }
  function setPage(i, instant) {
    if (!P.n) P.n = 1 + S.pages;
    if (SOLAR_MODE) i = 0;                 // 🪐 위젯 창에서는 태양계 한 장만
    const n = Math.max(1, P.n);
    i = ((Math.round(i) % n) + n) % n;
    const pager = $('pager'); if (!pager) return;
    const to = -i * 100;
    P.i = i;
    if (i > 0) S.page = i;
    // 태양계로 돌아오면 남아 있던 검색어·분류를 지워요 (궤도가 늘 '내가 고른 9개'로 보이게)
    if (i === 0) clearSearchState();
    // 🛝 지금 페이지는 앞으로, 나머지는 살짝 뒤로(원근) — 넘기는 느낌이 부드럽고 고급스러워요
    markCur(i);
    if (instant) { pgOwnersClear(); pgSnapTo(to); }
    else pgGlide(to, pgMs(PGWANT, to), pgOwnersClear);
    renderDots();
    O.hidden = i !== 0;
    if (!O.hidden) buildOrbit();
    applyHomeStyle();
    setTimeout(syncSysWidgets, 360);
    pushHandTargets(240);
  }
  function flip(dir) {
    if (SOLAR_MODE) return;                // 🪐 위젯 창에서는 페이지를 넘기지 않아요
    const n = Math.max(1, P.n);
    const next = ((P.i + dir) % n + n) % n;
    const wrapped = (P.i === n - 1 && dir > 0) || (P.i === 0 && dir < 0);
    if (!$('pager')) return;
    if (!wrapped) { setPage(next); return; }
    flipWrap(next, dir);
  }

  /* 🌀 순환 경계(마지막 페이지 → 태양계, 태양계 → 마지막 페이지) 넘김.
     판을 선형으로만 밀면 '끝 너머 빈칸'이 보이거나, 반대편으로 순간이동(Teleport)해 튀어 보여요.
     그래서 ① 판을 목적지 자리로 '딱' 옮기고 ② 보이던 페이지는 보정값으로 제자리에 붙잡아 **화면을 그대로** 둔 뒤
     ③ 보이던 페이지(밖으로)와 들어올 페이지(제자리로)를 같은 방향·같은 시간으로 미끄러뜨려요.
     판(transform)은 건드리지 않으니 transition 이 서로 부딪히지 않고, 끝나면 개별 transform 을 지워요. */
  function flipWrap(next, dir) {
    const pager = $('pager'); if (!pager) return;
    pgFinish();
    const i = P.i;
    const D = -next * 100;
    const V = PGWANT;                    // 지금 판이 놓인 자리 (끌던 자리 그대로)
    const sign = dir > 0 ? -1 : 1;       // 다음 장이면 왼쪽으로, 이전 장이면 오른쪽으로 흐르고
    const ownS = V - D;                  // 보이던 페이지를 지금 자리에 붙잡는 보정값
    const src = pager.children[i], dst = pager.children[next];
    // ① 판을 목적지로 옮기고 ② 보던 페이지를 보정값으로 붙잡아요 (전환 없이, 한 프레임에)
    pager.classList.remove('snap');
    pager.style.transitionDuration = '0ms';
    pagerNow(D);
    if (src) { src.style.transitionDuration = '0ms'; src.style.transform = 'translate3d(' + ownS + '%,0,0)'; }
    if (dst) { dst.style.transitionDuration = '0ms'; dst.style.transform = depthAt(-sign * 100); }
    void pager.offsetWidth;              // 리플로: 아래 전환이 이 자리에서 출발해요
    // ③ 같은 방향·같은 거리(한 장)만큼 미끄러져요
    P.i = next; if (next > 0) S.page = next;
    markCur(next);
    const ms = 470;
    pager.classList.add('snap');
    pager.style.transitionDuration = ms + 'ms';
    if (dst) { dst.style.transitionDuration = ms + 'ms'; dst.style.transform = 'translate3d(0,0,0)'; }
    if (src) { src.style.transitionDuration = ms + 'ms'; src.style.transform = depthAt(ownS + sign * 100); }
    pgWatch(dst || pager, ms, pgOwnersClear);
    renderDots();
    O.hidden = next !== 0;
    if (!O.hidden) buildOrbit();
    applyHomeStyle();
    setTimeout(syncSysWidgets, ms + 20);
    pushHandTargets(ms + 40);
  }

  function pageGrid(p) { return document.querySelector('.gridpage[data-page="' + p + '"] .pgrid'); }

  function renderPages() {
    if (DR.on) return;
    const pager = $('pager'); if (!pager) return;
    pager.querySelectorAll('.gridpage').forEach(n => n.remove());
    for (let p = 1; p <= S.pages; p++) {
      const sec = document.createElement('section');
      sec.className = 'page gridpage'; sec.dataset.page = p;
      sec.setAttribute('aria-label', '홈 ' + p + ' 페이지');
      const g = document.createElement('div');
      g.className = 'pgrid'; g.dataset.page = p;
      g.style.setProperty('--cols', S.grid.cols);
      g.style.setProperty('--rows', S.grid.rows);
      for (let i = 0; i < perf(); i++) {
        const c = document.createElement('div');
        c.className = 'cell'; c.dataset.cell = i; c.dataset.page = p;
        g.appendChild(c);
      }
      const list = S.layout.map[p] || [];
      for (const e of list) { const el = entryEl(e, p); if (el) g.appendChild(el); }
      if (!list.length) {
        const d = document.createElement('div');
        d.className = 'pempty';
        d.innerHTML = '<div>빈 페이지예요.<br>위로 쓸어 올려 <b>모든 앱</b>에서<br>아이콘을 끌어다 놓아 보세요.</div>';
        sec.appendChild(d);
      }
      sec.appendChild(g);
      bindGridGestures(g, p);
      pager.appendChild(sec);
    }
    P.n = 1 + S.pages;
    applyHomeStyle();
    setPage(P.i, true);
  }

  function place(el, e) {
    const cols = S.grid.cols;
    el.style.gridColumn = (e.idx % cols + 1) + ' / span ' + (e.w || 1);
    el.style.gridRow = (Math.floor(e.idx / cols) + 1) + ' / span ' + (e.h || 1);
  }
  function entryEl(e, p) {
    if (e.t === 'app') {
      const a = appOf(e.pkg); if (!a) return null;
      const b = appButton(a, { grid: { page: p, idx: e.idx }, entry: e });
      place(b, e);
      return b;
    }
    if (e.t === 'folder') return folderButton(e, p);
    if (e.t === 'widget') return widgetEl(e, p);
    if (e.t === 'syswidget') return sysEntryEl(e, p);
    return null;
  }

  function folderButton(e, p) {
    const b = document.createElement('button');
    b.type = 'button'; b.className = 'app folder';
    b.dataset.folder = e.id; b.dataset.idx = e.idx; b.dataset.page = p;
    const kids = (e.apps || []).slice(0, 4).map(appOf).filter(Boolean);
    const imgs = (kids.length ? kids : [{ pkg: 'grum://chat', label: '구름', kind: 'grum' }])
      .map(a => '<img src="' + iconSrc(a) + '" alt="" draggable="false">').join('');
    b.innerHTML = '<span class="ic foldic' + (kids.length <= 1 ? ' one' : '') + '">' + imgs + '</span>' +
      '<span class="lb">' + esc(e.name || '모음') + '</span>';
    b.setAttribute('aria-label', (e.name || '모음') + ' 폴더, 앱 ' + (e.apps || []).length + '개');
    place(b, e);
    bindFolderBtn(b, e, p);
    return b;
  }
  function bindFolderBtn(b, e, p) {
    let hold = 0, moved = false, st = null, long = false, upSeen = false;
    const TAP = 16;
    b.addEventListener('pointerdown', ev => {
      moved = false; long = false; upSeen = false;
      st = { x: ev.clientX, y: ev.clientY, t: Date.now() };
      try { b.setPointerCapture(ev.pointerId); } catch (er) { }
      clearTimeout(hold);
      hold = setTimeout(() => {
        if (moved || DR.on) return;
        long = true;
        startDrag({ kind: 'folder', entry: e }, b, { from: 'grid', page: p, idx: e.idx, entry: e }, st);
      }, 350);
    });
    b.addEventListener('pointermove', ev => {
      if (!st) return;
      if (Math.hypot(ev.clientX - st.x, ev.clientY - st.y) > TAP) { moved = true; clearTimeout(hold); }
    });
    b.addEventListener('pointerup', ev => {
      clearTimeout(hold);
      upSeen = true;
      try { b.releasePointerCapture(ev.pointerId); } catch (er) { }
      const wasLong = long, wasMoved = moved; st = null; moved = false; long = false;
      if (DR.on) { drUp(ev); return; }
      if (wasMoved) return;
      if (wasLong) { folderMenu(e, p, b); return; }
      openFolder(e, p);
    });
    b.addEventListener('click', () => { if (!upSeen && !DR.on) openFolder(e, p); });
    b.addEventListener('pointercancel', () => { clearTimeout(hold); st = null; moved = false; long = false; });
    b.addEventListener('contextmenu', ev => ev.preventDefault());
  }

  /* ── 위젯 ── */
  function widgetEl(e, p) {
    const d = document.createElement('div');
    d.className = 'widget w-' + e.kind;
    d.dataset.widget = e.kind; d.dataset.idx = e.idx; d.dataset.page = p;
    d.__e = e;
    const del = document.createElement('button');
    del.type = 'button'; del.className = 'wx-del'; del.textContent = '✕';
    del.setAttribute('aria-label', (WNAME[e.kind] || '위젯') + ' 위젯 삭제');
    del.onclick = ev => { ev.stopPropagation(); removeEntry(p, e); toast((WNAME[e.kind] || '위젯') + ' 위젯을 뺐어요'); };
    const body = document.createElement('div');
    body.className = 'wbody';
    d.appendChild(del); d.appendChild(body);
    paintWidget(d, e);
    place(d, e);
    bindWidgetDrag(d, e, p);
    return d;
  }
  function paintWidget(d, e) {
    const body = d.querySelector('.wbody'); if (!body) return;
    if (e.kind === 'weather') {
      const w = S.weather;
      body.innerHTML = '<div class="wttl">오늘 날씨</div>' +
        '<div class="wx-top"><span class="wx-em">' + (w ? wEmoji(w) : '☁️') + '</span>' +
        '<span class="wx-tp">' + (w ? Math.round(w.temp) + '°' : '—') + '</span></div>' +
        '<div class="wx-sub">' + esc(w ? (w.label + (w.place ? ' · ' + w.place : '')) : '날씨를 불러오는 중…') + '</div>';
      body.parentElement.onclick = () => {
        if (Date.now() - dropGuard < 350) return;
        if (!S.weather) return toast('날씨는 구름 앱을 한 번 열면 사는 곳 기준으로 받아 와요');
        say((S.weather.place ? S.weather.place + ' 날씨는 ' : '') + S.weather.label + ' ' + Math.round(S.weather.temp) + '도야.');
      };
    } else if (e.kind === 'agenda') {
      const lines = agendaLines();
      body.innerHTML = '<div class="wttl">오늘 일정</div><div class="wlist">' +
        (lines.length ? lines.map(l => '<span><i>' + esc(l.t) + '</i>' + esc(l.s) + '</span>').join('')
          : '<span><em>' + (S.cal == null ? '일정을 불러오는 중…' : '오늘은 일정이 없어요') + '</em></span>') +
        '</div>';
      body.parentElement.onclick = () => {
        if (Date.now() - dropGuard < 350) return;
        const cal = appOf('com.samsung.android.calendar') || appOf('com.google.android.calendar');
        if (cal) launch(cal); else loadCal(true, true);
      };
      if (S.cal == null && !calBusy) loadCal(false);
    } else if (e.kind === 'month') {
      // 격자는 언제나 100% 즉시 그려요 — 일정(S.cal)만 늦게 채워지고, 늦으면 '다시 불러오기'로 바뀌어요
      body.innerHTML = monthHTML();
      body.parentElement.onclick = ev => {
        if (Date.now() - dropGuard < 350) return;
        if (ev.target.closest('.wcalnext') && (calSlow || calErr)) { calSlow = false; calErr = false; loadCal(true); paintWidgets(); return; }
        // 📅 날짜 칸을 누르면 그날 전체 일정이 열려요 (빈 칸·바깥을 누르면 캘린더 앱)
        const cell = ev.target.closest('[data-day]');
        if (cell) { ev.stopPropagation(); openCalDay(cell.dataset.day); return; }
        openCalApp();
      };
      if (S.cal == null && !calBusy) loadCal(false);
    } else if (e.kind === 'memo') {
      body.innerHTML = '<div class="wttl">메모</div>';
      const ta = document.createElement('textarea');
      ta.value = S.memo || '';
      ta.placeholder = '떠오르는 생각, 할 일…';
      ta.setAttribute('aria-label', '홈 메모');
      let t = 0;
      ta.addEventListener('input', () => {
        clearTimeout(t);
        t = setTimeout(() => { S.memo = ta.value; store.set(K.memo, S.memo); }, 350);
      });
      ta.addEventListener('pointerdown', ev => ev.stopPropagation());
      body.appendChild(ta);
    } else if (e.kind === 'ask') {
      body.innerHTML = '<div class="wttl">구름에게</div><div class="wask">' +
        ['오늘 뭐 하지', '일정 정리해 줘', '노래 추천해 줘'].map(q => '<button type="button">' + q + '</button>').join('') + '</div>';
      body.querySelectorAll('.wask button').forEach((b, i) => {
        b.onclick = ev => {
          ev.stopPropagation();
          const q = ['오늘 뭐 하지', '일정 정리해 줘', '노래 추천해 줘'][i];
          askGrum(q);
        };
      });
    }
  }
  function wEmoji(w) {
    const m = { '맑음': '☀️', '구름 조금': '⛅', '흐림': '☁️', '안개': '🌫', '비': '🌧', '눈': '🌨', '소나기': '🌦', '천둥': '⛈' };
    return m[w.label] || '☁️';
  }
  function paintWidgets() {
    document.querySelectorAll('.widget').forEach(d => { if (d.__e) paintWidget(d, d.__e); });
  }
  /* ── 📅 월간 달력 위젯: 이번 달 격자 + 날짜별 일정 점 + 오늘·다가오는 일정 ──
     일정은 서버(/v1/calendar)에서 45일치를 받아 캐시(holo.cal.v1)에 두고,
     인터넷이 없거나 늦어도 달력 격자와 날짜는 그대로 보여 줘요(절대 '불러오는 중'에 멈추지 않아요). */
  const DOW_SUN = ['일', '월', '화', '수', '목', '금', '토'];
  function dayKey(d) { return d.getFullYear() + '-' + (d.getMonth() + 1) + '-' + d.getDate(); }
  function calNextAt() { return calSlow ? '천천히 불러오는 중…' : '일정을 불러오는 중…'; }
  function calByDay() {
    const map = new Map();
    for (const e of (S.cal || [])) {
      if (!e || !e.at) continue;
      const s = new Date(Number(e.at)); if (isNaN(s.getTime())) continue;
      const en = new Date(Number(e.end) || Number(e.at) + 3600000);
      let d = new Date(s.getFullYear(), s.getMonth(), s.getDate()), guard = 0;
      // 자정에 딱 끝나는 일정이 다음 날까지 걸치지 않게 1ms 앞까지만 봐요
      const last = (isNaN(en.getTime()) ? s.getTime() : en.getTime()) - 1;
      while (d.getTime() <= last && guard++ < 40) {
        const k = dayKey(d); const arr = map.get(k); if (arr) arr.push(e); else map.set(k, [e]);
        d = new Date(d.getFullYear(), d.getMonth(), d.getDate() + 1);
      }
    }
    return map;
  }
  function monthLines() {
    const now = new Date();
    const t0 = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
    const list = (S.cal || []).filter(e => e && e.at).map(e => ({ e, d: new Date(Number(e.at)) }))
      .filter(x => !isNaN(x.d.getTime())).sort((a, b) => a.d - b.d);
    const today = list.filter(x => x.d.getTime() >= t0 && x.d.getTime() < t0 + 864e5);
    const later = list.filter(x => x.d.getTime() >= t0 + 864e5);
    const pick = today.concat(later).slice(0, 3);
    return pick.map(x => {
      const same = x.d.getTime() >= t0 && x.d.getTime() < t0 + 864e5;
      const day = same ? '' : (x.d.getMonth() + 1) + '/' + x.d.getDate() + ' (' + DOW_SUN[x.d.getDay()] + ') ';
      const t = x.e.allDay ? '종일' : day + pad(x.d.getHours()) + ':' + pad(x.d.getMinutes());
      return { t: (day && x.e.allDay ? day + '종일' : t), s: String(x.e.title || '(제목 없음)').slice(0, 22) };
    });
  }
  function monthHTML() {
    const now = new Date();
    const y = now.getFullYear(), m = now.getMonth();
    const pad0 = new Date(y, m, 1).getDay();          // 일요일부터 시작
    const days = new Date(y, m + 1, 0).getDate();
    const map = calByDay();
    let cells = '';
    for (let i = 0; i < pad0; i++) cells += '<span class="dc off"></span>';
    for (let d = 1; d <= days; d++) {
      const key = y + '-' + (m + 1) + '-' + d;
      const list = map.get(key) || [];
      const dow = (pad0 + d - 1) % 7;
      // 삼성 캘린더처럼 날짜 칸 안에 일정 제목을 색깔 띠로 1~3줄 — 칸 높이를 넘으면 CSS가 잘라요
      const pills = list.slice(0, 3).map(evPill).join('');
      const more = list.length > 3 ? '<i class="ev more">+' + (list.length - 3) + '</i>' : '';
      cells += '<span class="dc' + (d === now.getDate() ? ' now' : dow === 0 ? ' sun' : '') + '" data-day="' + key + '">' +
        '<b>' + d + '</b>' + pills + more + '</span>';
    }
    const tail = (7 - ((pad0 + days) % 7)) % 7;
    for (let i = 0; i < tail; i++) cells += '<span class="dc off"></span>';
    // 일정을 못 불러왔을 때만 아래에 작은 안내를 남겨요 (평소에는 날짜 칸 안에 일정이 보여요)
    let foot = '';
    if (S.cal == null) {
      foot = '<div class="wcalnext"><em' + (calSlow ? ' class="warn"' : '') + '>' + (calSlow ? '일정을 못 불러왔어요 · 눌러서 다시' : calNextAt()) + '</em></div>';
    } else if (calErr && !(S.cal || []).length) {
      foot = '<div class="wcalnext"><em class="warn">일정을 못 불러왔어요 · 눌러서 다시</em></div>';
    }
    return '<div class="wcalhead"><b>' + (m + 1) + '월</b>' +
      '<em>' + now.getDate() + ' (' + DOW_SUN[now.getDay()] + ') 오늘</em></div>' +
      '<div class="wcalwk">' + DOW_SUN.map(d => '<i>' + d + '</i>').join('') + '</div>' +
      '<div class="wcgrid">' + cells + '</div>' + foot;
  }
  /* 같은 일정은 늘 같은 색 — 제목에서 색상(0~359)을 뽑아요 (서버에 색 정보가 없어도 구분되게) */
  function evHue(title) {
    const s = String(title || '(제목 없음)');
    let h = 0;
    for (let i = 0; i < s.length; i++) h = (h * 131 + s.charCodeAt(i)) % 360;
    return h;
  }
  function evPill(e) {
    const h = evHue(e.title);
    const t = String(e.title || '(제목 없음)').trim() || '(제목 없음)';
    return '<i class="ev" style="background:hsla(' + h + ',58%,52%,.34);color:hsl(' + h + ',88%,87%);' +
      'box-shadow:inset 2px 0 0 hsla(' + h + ',85%,64%,.95)" title="' + esc(t) + '">' + esc(t) + '</i>';
  }
  /* 그 일정이 그날에 걸리는지 (여러 날 일정은 걸친 날 모두) */
  function evOnDay(e, d) {
    if (!e || !e.at) return false;
    const s = new Date(Number(e.at)); if (isNaN(s.getTime())) return false;
    const en = new Date(Number(e.end) || Number(e.at) + 3600000);
    const dayStart = new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime();
    const dayEnd = dayStart + 864e5 - 1;
    return s.getTime() <= dayEnd && en.getTime() > dayStart;
  }
  function openCalApp() {
    const cal = appOf('com.samsung.android.calendar') || appOf('com.google.android.calendar');
    if (cal) { launch(cal); return; }
    if (L && L.openUrl) { L.openUrl({ url: 'https://calendar.google.com/calendar/r' }).catch(() => loadCal(true)); return; }
    loadCal(true);
  }
  /* 📅 날짜를 누르면 그날 일정 전체가 열려요 (삼성 캘린더의 '하루 보기'처럼) */
  function openCalDay(key) {
    try {
      const [y, m, d] = String(key).split('-').map(Number);
      const day = new Date(y, (m || 1) - 1, d || 1);
      const evs = (S.cal || []).filter(e => evOnDay(e, day)).sort((a, b) => Number(a.at) - Number(b.at));
      const ttl = $('caldayttl'), list = $('caldaylist');
      if (ttl) ttl.textContent = (m || 1) + '월 ' + (d || 1) + '일 (' + DOW_SUN[day.getDay()] + ')' + (evs.length ? ' · ' + evs.length + '개' : '');
      if (list) {
        list.innerHTML = evs.length ? evs.map(e => {
          const h = evHue(e.title);
          const s = new Date(Number(e.at));
          const time = e.allDay ? '종일' : pad(s.getHours()) + ':' + pad(s.getMinutes());
          return '<div class="cdrow"><b style="background:hsla(' + h + ',58%,52%,.34);color:hsl(' + h + ',88%,87%)">' + esc(time) + '</b>' +
            '<span>' + esc(String(e.title || '(제목 없음)')) + (e.place ? '<small>' + esc(String(e.place)) + '</small>' : '') + '</span></div>';
        }).join('') : '<div class="cdempty">이 날은 일정이 없어요</div>';
      }
      const box = $('calday'); if (box) box.classList.remove('hidden');
    } catch (err) { }
  }
  function agendaLines() {
    const now = new Date();
    const list = (S.cal || []).filter(e => e && e.at).map(e => ({ e, d: new Date(e.at) }))
      .filter(x => !isNaN(x.d.getTime())).sort((a, b) => a.d - b.d);
    const dayStart = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
    const dayEnd = dayStart + 864e5 - 1;
    const today = list.filter(x => x.d.getTime() >= dayStart && x.d.getTime() <= dayEnd);
    const src = today.length ? today : list.filter(x => x.d.getTime() > dayEnd).slice(0, 2);
    return src.slice(0, 3).map(x => ({
      t: x.e.allDay ? '종일' : pad(x.d.getHours()) + ':' + pad(x.d.getMinutes()),
      s: String(x.e.title || '').slice(0, 18)
    }));
  }
  let calRun = 0, calBusy = false, calSlow = false, calSlowT = 0, calErr = false;
  async function loadCal(force, speak) {
    const cached = store.get(K.cal, null);
    if (cached && Array.isArray(cached.list)) { S.cal = cached.list; paintWidgets(); }
    if (!force && cached && Date.now() - (cached.at || 0) < 15 * 60000) return;
    if (calBusy) return;
    calBusy = true; calErr = false;
    // 4.5초가 지나도 일정이 안 오면 '불러오는 중…'에 멈춰 두지 않고 다시 눌러 볼 수 있게 바꿔요.
    // (달력 격자·날짜는 이와 상관없이 이미 그려져 있어요)
    clearTimeout(calSlowT);
    calSlowT = setTimeout(() => {
      if (S.cal == null) { calSlow = true; paintWidgets(); }
    }, 4500);
    const run = ++calRun;
    try {
      // 🪐 구름 홈은 대화창·서버 토큰이 없어요. 폰 캘린더(삼성·구글)를 네이티브로 직접 읽고,
      //    그게 없을 때만(브라우저 미리보기) 예전처럼 서버 config 로 읽어요.
      let local = null;
      if (L && L.calendar) {
        try { const r = await L.calendar({ days: 45 }); if (r && Array.isArray(r.events)) local = r.events; } catch (e) { }
      }
      if (local) {
        if (run !== calRun) return;
        S.cal = local;
        store.set(K.cal, { at: Date.now(), list: S.cal });
        if (speak) say(S.cal.length ? '다가오는 일정은 ' + agendaLines().map(l => l.t + ' ' + l.s).join(', ') + '이야.' : '오늘은 일정이 없어.');
        return;
      }
      const cfg = await idbGet('config');
      if (!cfg || !cfg.token) { if (S.cal == null) S.cal = []; return; }
      const base = String(cfg.url || 'https://si-character-server.seacat.workers.dev').replace(/\/+$/, '').replace(/\/health$/, '');
      const r = await fetch(base + '/v1/calendar?days=45', { headers: { authorization: 'Bearer ' + String(cfg.token).trim() }, cache: 'no-store' });
      const j = await r.json();
      if (run !== calRun) return;
      S.cal = (j && j.on && Array.isArray(j.events)) ? j.events : [];
      store.set(K.cal, { at: Date.now(), list: S.cal });
      if (speak) say(S.cal.length ? '다가오는 일정은 ' + agendaLines().map(l => l.t + ' ' + l.s).join(', ') + '이야.' : '오늘은 일정이 없어.');
    } catch (e) {
      calErr = true;
      if (S.cal == null) S.cal = [];
    } finally {
      calBusy = false;
      clearTimeout(calSlowT);
      calSlow = false;
      if (run === calRun) paintWidgets();
    }
  }
  function addWidget(kind) {
    if (!WDIM[kind]) return;
    let p = P.i >= 1 ? P.i : 1;
    if (S.pages < p) { S.pages = p; }
    normalizeLayout();
    const dim = WDIM[kind];
    const list = pageList(p);
    const idx = firstFreeIn(list, dim.w, dim.h);
    if (idx < 0) return toast('이 페이지에는 빈자리가 없어요. 다른 페이지나 격자를 골라 주세요');
    list.push({ t: 'widget', kind, w: dim.w, h: dim.h, idx });
    saveLayout();
    renderHome();
    setPage(p, true);
    $('sheet').classList.add('hidden');
    toast((WNAME[kind] || '위젯') + ' 위젯을 놓았어요');
    if (kind === 'agenda' || kind === 'month') loadCal(true);
    if (kind === 'weather') initWeather();
  }

  /* ── 📱 폰에 설치된 진짜 안드로이드 위젯 (AppWidgetHost) ──
     웹은 네이티브 뷰를 못 그려서, 자리만 잡아 두고 그 위에 폰 쪽(GrumWidgets)이 위젯을 얹어요.
     페이지를 벗어나거나 시트가 열리면 폰 쪽에 '보이지 마'라고 알려 줘요. */
  function sysEntryEl(e, p) {
    const d = document.createElement('div');
    d.className = 'syswidget'; d.dataset.id = e.id; d.dataset.page = p; d.dataset.idx = e.idx;
    d.__e = e;
    const t = document.createElement('span');
    t.textContent = (e.label || '폰 위젯') + ' · 불러오는 중…';
    const del = document.createElement('button');
    del.type = 'button'; del.className = 'wx-del'; del.textContent = '✕';
    del.setAttribute('aria-label', (e.label || '위젯') + ' 지우기');
    del.onclick = ev => { ev.stopPropagation(); removeSysWidget(e.id, p); };
    d.appendChild(t); d.appendChild(del);
    place(d, e);
    bindWidgetDrag(d, e, p);
    return d;
  }
  function removeSysWidget(id, p) {
    const list = pageList(p);
    const i = list.findIndex(x => x.t === 'syswidget' && x.id === id);
    if (i >= 0) list.splice(i, 1);
    saveLayout();
    if (WPLUG && WPLUG.remove) WPLUG.remove({ id }).catch(() => { });
    renderHome();
    toast('위젯을 뺐어요');
  }
  function hasSysWidget() {
    if (!S.layout || !S.layout.map) return false;
    for (let p = 1; p <= (S.pages || 0); p++) if (pageList(p).some(e => e.t === 'syswidget')) return true;
    return false;
  }
  let sysT = 0, sysV = 0, sysTries = 0, sysLast = [], sysTold = false, lastWErr = '';
  /* 폰 쪽(네이티브) ✕ 로 위젯을 지웠을 때: 배치에서도 빼요 */
  function bindSysWidgetEvents() {
    if (!WPLUG || !WPLUG.addListener) return;
    try {
      WPLUG.addListener('removed', ev => {
        const id = ev && ev.id;
        if (id == null) return;
        let hit = false;
        for (let p = 1; p <= S.pages; p++) {
          const list = pageList(p);
          const i = list.findIndex(x => x.t === 'syswidget' && x.id === id);
          if (i >= 0) { list.splice(i, 1); hit = true; }
        }
        if (!hit) return;
        saveLayout(); renderHome(); toast('위젯을 뺐어요');
      });
    } catch (e) { }
  }
  function syncSysWidgets() {
    if (!WPLUG || !WPLUG.sync || !hasSysWidget()) return;
    clearTimeout(sysT);
    sysT = setTimeout(() => {
      const modal = ['sheet', 'pick', 'sat', 'ring', 'folder', 'orbpop', 'dockpick'].some(id => { const el = $(id); return el && !el.classList.contains('hidden'); });
      const list = [];
      for (let p = 1; p <= S.pages; p++) {
        for (const e of pageList(p)) {
          if (e.t !== 'syswidget') continue;
          const el = document.querySelector('.syswidget[data-id="' + e.id + '"]');
          if (!el || modal || DR.on || S.view !== 'home' || P.i !== p) { list.push({ id: e.id, x: 0, y: 0, w: 0, h: 0, visible: false }); continue; }
          const r = el.getBoundingClientRect();
          list.push({ id: e.id, x: Math.round(r.left), y: Math.round(r.top), w: Math.round(r.width), h: Math.round(r.height), visible: r.width > 1 });
        }
      }
      if (!list.length) return;
      sysLast = list;
      WPLUG.sync({ list }).then(() => verifySysWidgets()).catch(e => wErrToast('📱 위젯 위치 전달 실패', e));
    }, 60);
  }
  /* 📱 네이티브 위젯이 실제로 화면에 붙었는지 확인하고, 비어 있으면(투명·크기 0) 한 번 다시 붙여요.
     (위젯은 웹이 아니라 폰 쪽 뷰라서, 웹은 '내 자리에 진짜 뷰가 있나'를 폰에 물어봐야 알 수 있어요) */
  function verifySysWidgets() {
    if (!WPLUG || !WPLUG.state) return;
    // ⚠ 0.8초마다 도는 sync 가 이 타이머를 계속 '처음'으로 되돌리면 검사가 영영 안 돌아요.
    //    한 번 예약되면 그대로 두고, 검사가 끝난 뒤에만 다시 예약해요.
    if (sysV) return;
    sysV = setTimeout(async () => {
      sysV = 0;
      try {
        const st = await WPLUG.state();
        const rows = (st && st.list) || [];
        const want = sysLast.filter(e => e.visible);
        if (!want.length) { sysTries = 0; return; }
        const bad = want.filter(e => {
          const r = rows.find(x => x.id === e.id) || null;
          return !r || !r.view || (r.child | 0) < 1 || (r.w | 0) < 2 || (r.h | 0) < 2;
        });
        // 진짜 위젯이 붙은 자리는 '불러오는 중…' 글자를 지워요 (글자가 위젯 위에 남지 않게)
        for (const e of want) {
          if (bad.some(b => b.id === e.id)) continue;
          const el = document.querySelector('.syswidget[data-id="' + e.id + '"]');
          if (el) { el.classList.add('live'); const t = el.querySelector('span'); if (t) t.textContent = ''; }
        }
        if (!bad.length) { sysTries = 0; sysTold = false; lastWErr = ''; return; }
        if (sysTries >= 2) {                        // 두 번까지 다시 붙여 보고, 그래도 안 되면 원인을 화면에 알려요
          // 어느 위젯이 안 붙었든 그 자리 글자는 이유로 바꿔 둬요 (토스트는 한 번만)
          for (const b of bad) {
            const el = document.querySelector('.syswidget[data-id="' + b.id + '"] span');
            if (el && el.textContent.indexOf('안 붙음') < 0) {
              const nm = String(el.textContent || '').split(' · ')[0] || '폰 위젯';
              el.textContent = nm + ' · 안 붙음 (폰이 위젯을 못 그렸어요)';
            }
          }
          if (!sysTold) {
            sysTold = true;
            const b0 = bad[0], r0 = rows.find(x => x.id === b0.id) || null;
            let why = r0 ? ('뷰 ' + (r0.view ? '있음' : '없음') + ' · 크기 ' + (r0.w | 0) + '×' + (r0.h | 0) + ' · 내용 ' + (r0.child | 0))
              : '폰이 위젯 상태를 못 보냈어요';
            let more = '';
            try {
              if (WPLUG.diagnose) {
                const d = await WPLUG.diagnose();
                more = ' · 판 ' + (d && d.attached ? '붙음' : '없음') + '/' + (d && d.visible ? '보임' : '숨김')
                  + (d && d.err ? ' · ' + String(d.err).slice(0, 60) : '');
              }
            } catch (e) { more = ' · 진단 실패'; }
            lastWErr = why + more;
            const el = document.querySelector('.syswidget[data-id="' + b0.id + '"] span');
            if (el) el.textContent = (b0.label || '폰 위젯') + ' · 안 붙음 (' + (why || '') + ')';
            toast('📱 폰 위젯이 화면에 안 붙었어요 · ' + lastWErr, 6500);
          }
          return;
        }
        sysTries++;
        if (WPLUG.refresh) { try { await WPLUG.refresh(); } catch (e) { wErrToast('📱 위젯 다시 붙이기 실패', e); } }
        syncSysWidgets();
      } catch (e) { wErrToast('📱 위젯 상태 확인 실패', e); }
    }, 900);
  }
  /* 폰 위젯 오류를 조용히 삼키지 않고 화면에 짧게 알려 줘요 (실기기에서 원인을 바로 보게) */
  function wErrMsg(e) {
    const m = String((e && e.message) || e || '');
    if (m.indexOf('canceled') >= 0) return 'canceled';
    const map = {
      widget_host_unavailable: '폰 위젯 호스트가 없어요(구름 앱 빌드 확인)',
      widget_layer_unavailable: '위젯을 얹을 판이 없어요(구름 앱 빌드 확인)',
      no_provider: '폰이 이 위젯을 받아 주지 않았어요',
      no_info: '위젯 정보를 읽지 못했어요',
      bind_denied: '위젯 허용이 거부됐어요',
      bind_failed: '위젯 연결(bind)에 실패했어요',
      add_failed: '위젯 뷰를 만들지 못했어요',
      sync_failed: '위젯 위치를 폰에 전달하지 못했어요',
      pick_failed: '위젯 고르기 화면을 열지 못했어요',
      pick_result_failed: '위젯 선택 결과를 받지 못했어요',
      remove_failed: '위젯을 지우지 못했어요'
    };
    for (const k in map) if (m.indexOf(k) >= 0) return map[k] + ' [' + m.slice(0, 48) + ']';
    return (m || '알 수 없는 오류').slice(0, 84);
  }
  let sysErrT = 0;
  function wErrToast(prefix, e, ms) {
    const m = wErrMsg(e);
    if (m === 'canceled') return;
    clearTimeout(sysErrT);
    toast(prefix + ' · ' + m, ms || 4200);
  }
  async function addSystemWidget(forcePage, forceIdx) {
    if (!WPLUG || !WPLUG.pick) return toast('폰의 진짜 위젯은 새 구름 앱(APK)에서 쓸 수 있어요');
    try {
      $('sheet').classList.add('hidden');
      let w = null;
      try { w = await WPLUG.pick(); }
      catch (e) { wErrToast('📱 위젯 고르기 실패', e); return; }
      if (!w || !w.id) { toast('위젯을 고르지 않았어요'); return; }
      const p = forcePage >= 1 ? forcePage : (P.i >= 1 ? P.i : 1);
      normalizeLayout();
      // 길게 누른 칸에 먼저, 자리가 모자라면 2×2 → 2×1 → 1×1 로 차례로 맞춰 봐요
      let at = -1, dw = 2, dh = 2;
      const list0 = pageList(p);
      if (forceIdx >= 0) {
        const tryAt = (cw, ch) => { const cells = cover(forceIdx, cw, ch); const used = usedCells(list0); return (cells.length === cw * ch && !cells.some(k => used.has(k))) ? forceIdx : -1; };
        at = tryAt(2, 2); if (at >= 0) { dw = 2; dh = 2; } else { at = tryAt(2, 1); if (at >= 0) { dw = 2; dh = 1; } else { at = tryAt(1, 1); if (at >= 0) { dw = 1; dh = 1; } } }
      }
      if (at < 0) for (const [cw, ch] of [[2, 2], [2, 1], [1, 1]]) { at = firstFreeIn(pageList(p), cw, ch); if (at >= 0) { dw = cw; dh = ch; break; } }
      if (at < 0) { WPLUG.remove({ id: w.id }).catch(() => { }); return toast('이 페이지에 자리가 없어요. 페이지를 하나 더 만들어 주세요'); }
      pageList(p).push({ t: 'syswidget', id: w.id, pkg: w.pkg || '', label: w.label || '위젯', w: dw, h: dh, idx: at });
      saveLayout(); renderHome(); setPage(p, true);
      sysTold = false; sysTries = 0;
      toast((w.label || '위젯') + '을(를) ' + dw + '×' + dh + ' 칸에 놓았어요');
      setTimeout(syncSysWidgets, 380);
    } catch (e) {
      wErrToast('📱 위젯을 놓지 못했어요', e);
    }
  }

  /* ── 빈 칸 길게 누르기: 위젯 바로 놓기 ── */
  function bindGridGestures(g, p) {
    let hold = 0, st = null, moved = false;
    g.addEventListener('pointerdown', e => {
      const cell = e.target.closest('.cell'); if (!cell) return;
      st = { x: e.clientX, y: e.clientY }; moved = false;
      try { cell.setPointerCapture(e.pointerId); } catch (er) { }
      clearTimeout(hold);
      hold = setTimeout(() => { if (!moved && !DR.on) cellMenu(p, +cell.dataset.cell, cell); }, 520);
    });
    g.addEventListener('pointermove', e => {
      if (!st) return;
      if (Math.hypot(e.clientX - st.x, e.clientY - st.y) > 9) { moved = true; clearTimeout(hold); }
    });
    for (const ev of ['pointerup', 'pointercancel']) g.addEventListener(ev, () => clearTimeout(hold));
  }
  function floatingMenu(items, ref) {
    const box = document.createElement('div');
    box.className = 'appmenu';
    box.style.cssText = 'position:fixed;z-index:72;left:50%;bottom:calc(env(safe-area-inset-bottom,0px) + 24px);transform:translateX(-50%);display:flex;flex-wrap:wrap;justify-content:center;gap:8px;max-width:92vw;padding:10px 12px;border-radius:18px;background:rgba(10,26,44,.97);border:1px solid rgba(99,242,226,.4);box-shadow:0 14px 40px rgba(0,0,0,.6)';
    for (const it of items) {
      const b = document.createElement('button');
      b.textContent = it.t;
      b.style.cssText = 'padding:9px 13px;border-radius:12px;font-size:13px;background:rgba(99,242,226,.14);border:1px solid rgba(99,242,226,.3)';
      b.onclick = ev => { ev.stopPropagation(); box.remove(); it.fn(); };
      box.appendChild(b);
    }
    document.body.appendChild(box);
    setTimeout(() => {
      const close = ev => { if (!box.contains(ev.target)) { box.remove(); document.removeEventListener('pointerdown', close); } };
      document.addEventListener('pointerdown', close);
      setTimeout(() => box.remove(), 6500);
    }, 30);
    return box;
  }
  /* 빈 칸을 길게 누르면 곧바로 폰의 진짜 위젯 고르기가 열려요.
     (웹으로 그리는 날씨·메모·빠른 질문 위젯은 ⚙ 설정 → 위젯 추가에서 놓아요) */
  function cellMenu(p, idx, ref) {
    try { if (window.Native && Native.haptic) Native.haptic(1); } catch (e) { }
    addSystemWidget(p, idx);
  }
  function placeWidgetAt(kind, p, idx) {
    const dim = WDIM[kind] || { w: 1, h: 1 };
    normalizeLayout();
    const list = pageList(p);
    const used = usedCells(list);
    const cells = cover(idx, dim.w, dim.h);
    let at = idx;
    if (cells.length < dim.w * dim.h || cells.some(k => used.has(k))) at = firstFreeIn(list, dim.w, dim.h);
    if (at < 0) return toast('이 페이지에는 빈자리가 없어요');
    list.push({ t: 'widget', kind, w: dim.w, h: dim.h, idx: at });
    saveLayout(); renderHome(); setPage(p, true);
    toast((WNAME[kind] || '위젯') + ' 위젯을 놓았어요');
    if (kind === 'agenda' || kind === 'month') loadCal(true);
  }

  /* ── 모음 폴더 ── */
  function openFolder(e, p) {
    FD = { entry: e, page: p };
    paintFolder();
    $('folder').classList.remove('hidden');
    try { if (window.Native && Native.haptic) Native.haptic(1); } catch (err) { }
  }
  function closeFolder() { $('folder').classList.add('hidden'); FD = { entry: null, page: 0 }; }
  function paintFolder() {
    const e = FD.entry; if (!e) return;
    const name = e.name || '모음';
    $('foldname').textContent = name;
    $('foldn').textContent = (e.apps || []).length + '개';
    const lbl = $('foldlbl');
    if (lbl && document.activeElement !== lbl) lbl.value = e.name || '';
    const box = $('foldgrid'); box.innerHTML = '';
    for (const pkg of (e.apps || [])) {
      const a = appOf(pkg); if (!a) continue;
      const b = document.createElement('button');
      b.type = 'button'; b.className = 'pa'; b.dataset.pkg = pkg;
      b.innerHTML = iconHTML(a) + '<span>' + esc(labelOf(a)) + '</span>';
      b.onclick = ev => { ev.stopPropagation(); closeFolder(); launch(a, { x: ev.clientX, y: ev.clientY }, { icon: true }); };
      const x = document.createElement('i');
      x.className = 'x'; x.textContent = '−'; x.title = '폴더에서 꺼내기';
      x.onclick = ev => { ev.stopPropagation(); folderLift(pkg); };
      b.appendChild(x);
      box.appendChild(b);
    }
    if (!(e.apps || []).length) box.innerHTML = '<div class="empty-note">빈 폴더예요</div>';
  }
  function folderLift(pkg) {
    const e = FD.entry; if (!e) return;
    e.apps = (e.apps || []).filter(x => x !== pkg);
    const list = pageList(FD.page);
    if (e.apps.length <= 1) {
      // 하나만 남으면 폴더를 풀고 그 앱을 원래 자리에 놓아요
      const at0 = list.indexOf(e);
      if (at0 >= 0) list.splice(at0, 1);
      if (e.apps.length === 1) list.push({ t: 'app', pkg: e.apps[0], idx: e.idx });
    } else {
      const at = firstFreeIn(list, 1, 1);
      if (at >= 0) list.push({ t: 'app', pkg, idx: at });
    }
    saveLayout();
    if (!e.apps.length || e.apps.length <= 1) { closeFolder(); renderHome(); toast('폴더에서 꺼냈어요'); }
    else { paintFolder(); renderHome(); toast('폴더에서 꺼냈어요'); }
  }
  function folderDissolve() {
    const e = FD.entry; if (!e) return;
    const list = pageList(FD.page);
    const at0 = list.indexOf(e);
    if (at0 >= 0) list.splice(at0, 1);
    for (const pkg of (e.apps || [])) {
      const at = firstFreeIn(list, 1, 1);
      if (at >= 0) list.push({ t: 'app', pkg, idx: at });
    }
    saveLayout(); closeFolder(); renderHome();
    toast('폴더를 풀었어요');
  }
  function bindFolder() {
    const box = $('folder'); if (!box) return;
    box.addEventListener('click', e => { if (e.target.dataset.close) closeFolder(); });
    $('folddone').onclick = closeFolder;
    $('folddel').onclick = folderDissolve;
    const lbl = $('foldlbl');
    if (lbl) lbl.addEventListener('input', () => {
      if (!FD.entry) return;
      const v = lbl.value.trim().slice(0, 12);
      FD.entry.name = v || '모음';
      const n = $('foldname'); if (n) n.textContent = FD.entry.name;
      saveLayout(); renderPages();
    });
  }
  function folderMenu(e, p, el) {
    floatingMenu([
      { t: '열기', fn: () => openFolder(e, p) },
      { t: '이름 바꾸기', fn: () => openFolder(e, p) },
      { t: '폴더 풀기', fn: () => { FD = { entry: e, page: p }; folderDissolve(); } },
      { t: '홈에서 빼기', fn: () => { removeEntry(p, e); toast('홈에서 뺐어요'); } }
    ], el);
  }

  function removeEntry(p, e) {
    const list = pageList(p);
    const i = list.indexOf(e);
    if (i >= 0) list.splice(i, 1);
    saveLayout();
    renderHome();
  }

  /* ── 끌어 옮기기 (서랍 → 홈 · 홈 안에서 이동 · 포개서 폴더) ── */
  function mkGhost(item) {
    let g = $('ghost');
    if (!g) { g = document.createElement('div'); g.id = 'ghost'; document.body.appendChild(g); }
    const a = item.kind === 'app' ? appOf(item.pkg) : null;
    const isW = item.kind === 'widget' || item.kind === 'syswidget';
    g.classList.toggle('w', isW);
    g.innerHTML = a ? '<img src="' + iconSrc(a) + '" alt="">'
      : isW ? '<i class="wghost">' + esc((item.entry && (item.entry.label || WNAME[item.entry.kind])) || '위젯') + '</i>'
        : '<i class="foldghost"></i>';
    g.style.left = DR.sx + 'px'; g.style.top = DR.sy + 'px';
    DR.ghost = g;
  }
  function startDrag(item, el, from, pt) {
    if (DR.on) return;
    if (pt && pt.gen != null && pt.gen !== gestGen) return;
    DR.on = true; DR.item = item; DR.from = from; DR.el = el;
    DR.sx = DR.x = pt.x; DR.sy = DR.y = pt.y;
    DR.moved = 0; DR.t0 = pt.t || Date.now(); DR.hot = null; DR.lifted = false;
    mkGhost(item);
    // 서랍에서는 손가락이 실제로 움직였을 때(drMove) 서랍을 걷어요.
    // 그래야 '움직이지 않고 길게' 누른 것이 🗑️ 제거하기 메뉴로 이어질 수 있어요.
    const g = pageGrid(from.from === 'drawer' ? P.i : from.page);
    if (g) g.classList.add('dropping');
    try { if (window.Native && Native.haptic) Native.haptic(1); } catch (e) { }
    window.addEventListener('pointermove', drMove, { passive: false });
    window.addEventListener('pointerup', drUp);
    window.addEventListener('pointercancel', drCancel);
  }
  function drMove(e) {
    if (!DR.on) return;
    DR.x = e.clientX; DR.y = e.clientY;
    DR.lastT = performance.now();
    DR.moved = Math.max(DR.moved, Math.hypot(e.clientX - DR.sx, e.clientY - DR.sy));
    if (DR.ghost) { DR.ghost.style.left = e.clientX + 'px'; DR.ghost.style.top = e.clientY + 'px'; }
    // 서랍에서 끌어내면 서랍이 사라지고 홈이 드러나요 (안드로이드 홈과 같은 손맛)
    if (DR.from.from === 'drawer' && !DR.lifted && DR.moved > 14) {
      DR.lifted = true;
      showView('home');
      setPage(Math.max(1, Math.min(S.pages, S.page || 1)), true);
      const pg = pageGrid(P.i); if (pg) pg.classList.add('dropping');
    }
    const el = document.elementFromPoint(e.clientX, e.clientY);
    const cell = el && el.closest && el.closest('.cell');
    const onIcon = el && el.closest && el.closest('.app.onhome, .app.folder');
    if (DR.hot && DR.hot !== cell) DR.hot.classList.remove('hot');
    DR.hot = null;
    if (cell && !onIcon) { cell.classList.add('hot'); DR.hot = cell; }
    e.preventDefault();
  }
  function stopDragListeners() {
    window.removeEventListener('pointermove', drMove);
    window.removeEventListener('pointerup', drUp);
    window.removeEventListener('pointercancel', drCancel);
    document.querySelectorAll('.pgrid.dropping').forEach(n => n.classList.remove('dropping'));
    document.querySelectorAll('.cell.hot').forEach(n => n.classList.remove('hot'));
    if (DR.ghost) { DR.ghost.remove(); DR.ghost = null; }
  }
  function drCancel() { if (!DR.on) return; DR.on = false; stopDragListeners(); }
  let dropGuard = 0;
  function drUp(e) {
    if (!DR.on) return;
    const item = DR.item, from = DR.from, moved = DR.moved;
    DR.on = false;
    if (DR.ghost) { DR.ghost.style.opacity = '0'; }
    stopDragListeners();
    const el = document.elementFromPoint(e.clientX, e.clientY);
    const targetEl = el && el.closest && el.closest('.app.onhome, .app.folder');
    const cell = el && el.closest && el.closest('.cell');
    // 길게 눌렀다 그대로 뗀 경우: 끌지 않았으면 메뉴를 열어요
    if (from.from === 'drawer' && moved <= 14) {
      // 서랍: 앱을 길게 눌렀다 가만히 두면 🗑️ 제거하기·앱 정보 같은 메뉴가 떠요
      const a = appOf(item.pkg);
      if (S.view !== 'drawer') showView('drawer');
      if (a) appMenu(a, DR.el, { drawer: true });
      return;
    }
    if (moved < 10) {
      if (from.from === 'drawer') { showView('drawer'); return; }
      if (from.from === 'grid') {
        if (item.kind === 'app') { const a = appOf(item.pkg); if (a) appMenu(a, DR.el, { page: from.page, entry: from.entry }); }
        else if (item.kind === 'folder') folderMenu(item.entry, from.page, DR.el);
      }
      return;
    }
    if (targetEl) {
      const p = +targetEl.dataset.page;
      const target = findEntry(p, targetEl);
      if (target) { mergeInto(target, item, p, from); return; }
    }
    if (cell) {
      const p = +cell.dataset.page, idx = +cell.dataset.cell;
      const wasGrid = from.from === 'grid';
      dropTo(p, idx, item, from);
      if (wasGrid) dropGuard = Date.now();          // 끌어 놓은 손가락이 위젯을 '톡' 열지 않게
      return;
    }
    toast('놓을 자리를 찾지 못했어요');
  }
  function findEntry(p, el) {
    const list = pageList(p);
    if (el.dataset.folder) return list.find(e => e.t === 'folder' && e.id === el.dataset.folder) || null;
    const idx = +el.dataset.idx;
    const pkg = el.dataset.pkg;
    return list.find(e => (e.t === 'app' && pkg && e.pkg === pkg && e.idx === idx)) ||
      list.find(e => e.idx === idx && (e.t === 'app' || e.t === 'folder')) || null;
  }
  function dropTo(p, idx, item, from) {
    const list = pageList(p);
    const moving = from.from === 'grid' ? from.entry : null;
    const used = usedCells(list, moving);
    const isW = item.kind === 'widget' || item.kind === 'syswidget';
    const w = isW ? (item.entry.w || 1) : 1, h = isW ? (item.entry.h || 1) : 1;
    let at = idx;
    const cells = cover(idx, w, h);
    const fits = cells.length === w * h && !cells.some(k => used.has(k));
    if (!fits) {
      at = firstFreeIn(list, w, h, moving);
      if (at < 0) return toast(isW ? ('이 페이지에 ' + w + '×' + h + ' 자리가 없어요') : '이 페이지에는 빈자리가 없어요');
      if (isW) toast('그 자리는 좁아서 가까운 빈자리에 놓았어요');
    }
    if (from.from === 'grid' && from.page === p && from.idx === at) { renderPages(); return; }
    if (from.from === 'grid') { const i = list.indexOf(from.entry); if (i >= 0) list.splice(i, 1); }
    if (item.kind === 'app') {
      if (list.some(e => e.t === 'app' && e.pkg === item.pkg)) { renderPages(); return toast('이미 홈에 있어요'); }
      list.push({ t: 'app', pkg: item.pkg, idx: at });
    } else if (isW) {
      // 📱 위젯도 길게 눌러 끌어 옮겨요 — 크기(w×h)는 그대로 지켜요
      item.entry.idx = at; item.entry.w = w; item.entry.h = h;
      list.push(item.entry);
      dropGuard = Date.now();
      toast((item.entry.label || WNAME[item.entry.kind] || '위젯') + ' 위젯을 옮겼어요');
    } else {
      list.push({ t: 'folder', id: item.entry.id, name: item.entry.name || '모음', apps: (item.entry.apps || []).slice(), idx: at });
    }
    saveLayout();
    renderHome();
    if (isW) setTimeout(syncSysWidgets, 120);        // 📱 폰 위젯은 새 좌표를 바로 폰에 알려 줘요
    if (item.kind === 'app') toast((labelOf(appOf(item.pkg)) || '앱') + '을(를) 홈에 놓았어요');
  }
  function mergeInto(target, item, p, from) {
    const list = pageList(p);
    if (target.t === 'widget') return toast('위젯 위에는 놓을 수 없어요');
    if (target.t === 'app') {
      if (item.kind === 'app') {
        if (target.pkg === item.pkg) return renderPages();
        if (list.some(e => e.t === 'folder' && (e.apps || []).includes(item.pkg) && e !== target)) { /* 같은 앱이 다른 폴더에 있어도 그냥 둬요 */ }
        const f = { t: 'folder', id: 'f' + Date.now().toString(36), name: '모음 ' + (folderSeq++), apps: [target.pkg, item.pkg], idx: target.idx };
        list.splice(list.indexOf(target), 1, f);
        if (from.from === 'grid') { const i = list.indexOf(from.entry); if (i >= 0) list.splice(i, 1); }
        saveLayout(); renderHome(); toast('모음 폴더를 만들었어요');
        setTimeout(() => openFolder(f, p), 180);
        return;
      }
      // 폴더를 앱 위에 놓으면 그 앱을 폴더에 넣어요
      const apps = (item.entry.apps || []).slice();
      if (!apps.includes(target.pkg)) apps.push(target.pkg);
      const f = { t: 'folder', id: item.entry.id, name: item.entry.name || '모음', apps, idx: target.idx };
      list.splice(list.indexOf(target), 1, f);
      if (from.from === 'grid' && from.entry !== target) { const i = list.indexOf(from.entry); if (i >= 0) list.splice(i, 1); }
      saveLayout(); renderHome(); return toast('폴더에 넣었어요');
    }
    if (target.t === 'folder') {
      if (item.kind === 'app') {
        if ((target.apps || []).includes(item.pkg)) { renderPages(); return toast('이미 들어 있어요'); }
        target.apps = (target.apps || []).concat([item.pkg]);
        if (from.from === 'grid') { const i = list.indexOf(from.entry); if (i >= 0) list.splice(i, 1); }
        saveLayout(); renderHome(); return toast('폴더에 넣었어요');
      }
      target.apps = (target.apps || []).concat(item.entry.apps || []);
      if (from.from === 'grid' && from.entry !== target) { const i = list.indexOf(from.entry); if (i >= 0) list.splice(i, 1); }
      saveLayout(); renderHome(); return toast('폴더를 합쳤어요');
    }
  }

  /* ── 🧯 제스처 안전장치 ─────────────────────────────────────────
     끌기·쓸기 도중에 앱이 백그라운드로 가거나 시스템이 포인터를 가져가면
     손을 뗀 신호(pointerup)가 오지 않아 화면이 '잠긴' 것처럼 앱이 안 눌릴 수 있어요.
     그럴 때는 모든 제스처 상태를 처음으로 되돌리고, 화면 밖으로 나갔다 오면 한 번 더 청소해요. */
  let gestGen = 0;
  function resetGestures() {
    gestGen++;                       // 지금까지 들어오던 손 이벤트는 모두 낡은 것으로 봐요
    P.track = false;
    P.trackAt = 0;
    try { pgSnapTo(-P.i * 100); } catch (e) { }   // 전환 없이 곧바로 제자리 (잔상·튐 없이)
    try { if (DRW.peeking) { DRW.peeking = false; drwClose(); } } catch (e) { }
    if (DR.on) { DR.on = false; stopDragListeners(); }
    try { O.drag = false; O.holdRot = false; O.moved = 0; } catch (e) { }
    try {
      PHY.pdown = false; PHY.grab = null; PHY.ring = null; PHY.suppressTap = false;
      if (PHY.ptrs && PHY.ptrs.clear) PHY.ptrs.clear();
      PHY.pinch = null;
    } catch (e) { }
    try { FX.pt = 0; } catch (e) { }
    try { ARC.touch(false); } catch (e) { }
    try { hearing = false; setMic(false); } catch (e) { }
  }
  /* 손을 뗀 신호가 끝내 안 와도 스스로 풀리는 안전장치 (0.9초마다 확인) */
  function watchGestures() {
    setInterval(() => {
      const now = performance.now();
      if (DR.on && now - (DR.lastT || DR.t0 || now) > 1400) { DR.on = false; stopDragListeners(); }
      if (P.track && Date.now() - (P.trackAt || 0) > 1600) resetGestures();
    }, 900);
    window.addEventListener('blur', resetGestures);
    window.addEventListener('pagehide', resetGestures);
    document.addEventListener('visibilitychange', () => resetGestures());
    // 끌고 있는 중(페이지 넘김)에는 전역 청소가 판을 제자리로 튕기지 않게 해요 — bindPager 가 마무리해요
    window.addEventListener('pointercancel', () => { if (!P.track) resetGestures(); }, true);
  }
  /* 서랍 격자: 손가락으로 직접 굴려요 (브라우저 스크롤이 끌기를 가로채지 않게) */
  function bindDrawerScroll() {
    const g = $('allgrid'); if (!g) return;
    let st = null, moved = false;
    g.addEventListener('pointerdown', e => {
      if (DR.on) return;
      st = { y: e.clientY, top: g.scrollTop }; moved = false;
    });
    g.addEventListener('pointermove', e => {
      if (!st || DR.on) return;
      const dy = e.clientY - st.y;
      if (!moved && Math.abs(dy) < 5) return;
      moved = true;
      g.scrollTop = st.top - dy;
      if (e.cancelable) e.preventDefault();
    }, { passive: false });
    const end = () => { st = null; };
    for (const ev of ['pointerup', 'pointercancel']) g.addEventListener(ev, end);
  }

  /* ── 페이지 넘기기 손맛 (좌우 스와이프 · 위로 밀면 서랍) ──
     ⚠ 놀이(원 그리기·운석 잡기) 중에는 페이지가 넘어가면 안 돼요:
       · 원 후보가 '원'으로 잡히는 순간(또는 운석을 잡는 순간) 스와이프를 잠가요 (그리고 손을 떼도 안 넘어가요)
       · 보통 스와이프도 가로로 88px 넘게 곧게 그었을 때만 넘어가요 (수직·곡선이 많으면 제자리) */
  const FLIP_PX = 74;                     // 페이지가 넘어가는 최소 가로 이동(화면 너비의 비율과 함께 봐요)
  const FLIP_RATIO = 0.17;                // 화면 너비의 17%만 끌어도 다음 장으로 (손으로 잡고 끄는 감각 · 책장 넘기듯)
  const FLIP_DRAG = 0.34;                 // 한 장의 34% 넘게 끌어 두었으면 놓는 순간 그쪽 장으로 (튕김 없이도)
  const FLIP_STRAIGHT = 0.80;             // |dy| 가 |dx| 의 이 비율을 넘으면 '세로'로 봐요 (비스듬한 손도 넘어가게 넉넉히)
  function swing() {                      // 지금 화면에서 놀이(원·운석) 중인가
    try {
      if (PHY.grab) return 2;                                  // 운석을 손에 쥐었어요
      const R = PHY.ring;
      // 반지름이 말이 되고(ok) **시작점으로 돌아온 닫힌 원**이며 30도 넘게 돌았을 때만 '원'이에요
      // (곱게 그은 직선도 최소자승 원에서는 반바퀴(π)로 계산되어 acc 만 보면 늘 걸렸어요 — v1.0.12 에서 closed 추가)
      if (R && R.pts && R.pts.length > 5 && R.ok && R.closed && Math.abs(R.acc || 0) > 0.52) return 1;
    } catch (e) { }
    return 0;
  }
  function bindPager() {
    const stage = $('stage'); if (!stage) return;
    let st = null, axis = '', base = 0, lastX = 0, vx = 0, lastT = 0, played = 0, lastY = 0, vy = 0, vyT = 0;
    // 손 시뮬레이션(주입된 끌기)은 손끝이 비스듬히 흔들려도 넘어가야 해요: 화면 너비의 20% 또는 88px
    const flipPx = () => Math.max(FLIP_PX, Math.round((stage.clientWidth || window.innerWidth || 412) * FLIP_RATIO));
    // 놀이·잠금으로 넘김을 포기할 때: 전환 없이 곧바로 제자리 (남은 전환과 부딪히지 않게)
    const rest = () => { try { pgSnapTo(-P.i * 100); } catch (e) { } };
    stage.addEventListener('pointerdown', e => {
      if (DR.on) return;
      if (LOCK.on) return;                 // 🔒 화면 고정 중엔 페이지 넘기기를 시작하지 않아요
      if (e.target.closest('input, textarea')) return;
      st = { x: e.clientX, y: e.clientY, t: Date.now(), onCanvas: !!e.target.closest('#orbit'), gen: gestGen };
      axis = ''; vx = 0; lastX = e.clientX; lastT = Date.now();
      lastY = e.clientY; vy = 0; vyT = Date.now();
      played = (e.target.closest('#orbit') && O.drag) ? 2 : 0;   // 궤도를 직접 돌리는 중이면 넘기지 않아요
      st.dx = 0;
    }, true);
    window.addEventListener('pointermove', e => {
      if (!st || DR.on) return;
      if (LOCK.on) { st = null; return; }   // 고정이 켜지면 끌던 것도 그 자리에서 놓아요
      if (st.gen !== gestGen) { st = null; return; }
      const dx = e.clientX - st.x, dy = e.clientY - st.y;
      const sw = swing();
      if (sw) played = Math.max(played, sw);
      st.dx = dx; st.dy = dy;
      if (!axis) {
        if (Math.hypot(dx, dy) < 8) return;
        if (played) { axis = 'lock'; rest(); return; }
        // 비스듬히 시작해도 가로가 조금이라도 더 길면 페이지 끌기로 봐요 (손으로 끄는 감각)
        //   손 시뮬레이션은 손끝이 위아래로 흔들리며 시작해요: 0.85배까지는 가로로 봐요
        axis = Math.abs(dx) >= Math.abs(dy) * 0.85 ? 'x' : 'y';
        if (axis === 'x') { P.track = true; P.trackAt = Date.now(); base = -P.i * 100; pgFinish(); $('pager').classList.remove('snap'); }
      }
      if (axis === 'y') {
        // 처음엔 세로처럼 보였어도 가로로 충분히(14% 이상) 끌었으면 페이지 넘기기로 바꿔요
        if (Math.abs(dx) > Math.max(18, stage.clientWidth * 0.11) && Math.abs(dx) > Math.abs(dy)) {
          axis = 'x'; P.track = true; P.trackAt = Date.now(); base = -P.i * 100;
          pgFinish(); $('pager').classList.remove('snap'); lastX = e.clientX; lastT = performance.now();
          if (DRW.peeking) { DRW.peeking = false; drwClose(); }   // 올라오던 서랍은 다시 내려 둬요
        } else {
          // ⬆️ 위로 밀면 서랍이 손가락을 묵직하게 따라 올라와요 (프레임에 한 번만 써서 끊김 없이)
          if (!played && !DRW.peeking && dy < -10 && Math.abs(dx) < 44) { DRW.peeking = true; drwDrag(0); }
          if (DRW.peeking) {
            const nowY = performance.now();
            vy = (e.clientY - lastY) / Math.max(1, nowY - vyT); lastY = e.clientY; vyT = nowY;
            // 서랍은 화면 전체를 덮으니 '화면 높이'를 기준으로, 손가락에 거의 1:1로 붙어 따라와요
            const h = Math.max(360, window.innerHeight || stage.clientHeight || 720);
            const raw = Math.max(0, Math.min(0.95, (-dy / h) * 1.15));
            // 처음엔 묵직하게(저항), 끝으로 갈수록 부드럽게 따라와요
            drwPaintSoon(Math.pow(raw, 0.95));
          }
          return;
        }
      }
      if (axis === 'lock') { if (played) rest(); return; }
      if (axis !== 'x') return;
      if (played) { axis = 'lock'; rest(); P.track = false; return; }        // 놀이가 시작되면 페이지를 제자리로 돌려놓아요
      const now = performance.now();
      vx = (e.clientX - lastX) / Math.max(1, now - lastT);
      lastX = e.clientX; lastT = now;
      let pct = dx / Math.max(1, stage.clientWidth) * 100;
      // 순환 경계에서는 '판 끝 너머'가 비어 보이지 않게 고무줄처럼 조금만 따라와요 (놓으면 flipWrap 이 이어받아요)
      if ((P.i === 0 && dx > 0) || (P.i === P.n - 1 && dx < 0)) pct *= 0.40;
      const lo = -(P.n - 1) * 100 - 18, hi = 18;
      const v = Math.max(lo, Math.min(hi, base + pct));
      pagerTarget(v);
    }, { passive: true });
    /* 손을 뗐을 때(또는 시스템이 포인터를 가져갔을 때) 한 곳에서 마무리해요.
       · 끌어 둔 거리(한 장의 34%)나 '끌어 둔 자리'(17%)로 넘길지 정하고, 아니면 제자리로 감속해요
       · 넘김은 flip → setPage/flipWrap 이 맡아 **transition 하나만** 이어서 끝내요 (중간에 끼어들지 않아요)
       · pointercancel 로 끝나도 끌던 방향 그대로 마무리해서 손 시뮬레이션 끌기가 끊기지 않아요 */
    const endPan = (cx, cy, dt, cancelled) => {
      const dx = cx - st.x, dy = cy - st.y;
      const wasX = axis === 'x';
      const didPlay = played > 0;
      const w = Math.max(1, stage.clientWidth || window.innerWidth || 412);
      const frac = dx / w;
      st = null; P.track = false;
      // 올라오던 서랍: 충분히 올라왔거나 위로 튕겼으면 열고, 아니면 제자리로 내려요
      if (DRW.peeking) {
        DRW.peeking = false;
        const up = dy < -70 && Math.abs(dy) > Math.abs(dx) * 1.1 && dt < 1500;
        const flick = vy < -0.5 && dy < -24 && (performance.now() - vyT) < 140;   // 멈춰 있다 놓으면 튕김 아님
        if (!didPlay && (up || DRW.p > 0.13 || flick)) showView('drawer');
        else drwClose();
        return;
      }
      const far = Math.abs(dx) >= flipPx();
      const fast = Math.abs(vx) > 0.55 && (performance.now() - lastT) < 160;   // 마지막 손길이 살아 있을 때만
      const dragged = Math.abs(frac) >= FLIP_DRAG;                            // 한 장의 34% 넘게 끌어 뒀어요
      const sideways = Math.abs(dx) > Math.abs(dy) * FLIP_STRAIGHT;
      const dir = dx < 0 ? 1 : -1;
      if (wasX) {
        // (v1.0.18) '빠르게 조금만' 넘기던 규칙을 없앴어요 — 손이 조금 흔들려도 화면이 휙 넘어갔어요.
        //   이제 화면 너비의 20%(110px)나 한 장의 34%를 실제로 끌어야 넘어가요.
        if (!didPlay && (far || dragged) && sideways) {
          flip(dir); return;
        }
        setPage(P.i);
        return;
      }
      // 세로로 시작했어도 가로로 충분히 끌었으면 넘겨요 (손 시뮬레이션 끌기)
      if (!didPlay && (far || dragged) && Math.abs(dx) > Math.abs(dy)) { flip(dir); return; }
      if (axis === 'lock' || axis === '') return;
      if (dy < -70 && Math.abs(dy) > Math.abs(dx) * 1.1 && dt < 1500) { showView('drawer'); return; }   // 서랍은 목록만 (검색은 칸을 눌렀을 때만)
      // 🛡 v1.0.10: 아래로 쓸어내려도 알림창을 더 이상 열지 않아요 — 원 그리기·끌기가 알림창을 내리는 일이 없게.
      //    알림창은 폰 화면 맨 위에서 직접 내리거나 설정의 「알림」에서 여세요.
    };
    window.addEventListener('pointerup', e => {
      if (!st) return;
      if (st.gen !== gestGen) { st = null; return; }   // 초기화된 뒤 도착한 낡은 손은 무시
      endPan(e.clientX, e.clientY, Date.now() - st.t, false);
    }, { passive: true });
    // 시스템이 포인터를 가져가도(손 시뮬레이션 끌기 조각이 끊길 때) 끌던 방향으로 마무리해요
    window.addEventListener('pointercancel', e => {
      if (!st) return;
      if (st.gen !== gestGen) { st = null; return; }
      endPan(st.x + (st.dx || 0), st.y + (st.dy || 0), Date.now() - st.t, true);
    }, { passive: true });
  }

  /* ── 행성 궤도(태양계) 앱 서랍 ── */
  const O = { rot: 0, vel: 0, drag: false, lx: 0, ly: 0, tilt: 0.40, items: [], zoom: 1, t: 0, pressed: null, moved: 0, opening: null, ph: [], radii: [], slots: [], petH: 0 };
  const cv = () => $('orbit');
  function orbitSource() {
    // ⚠ 태양계 궤도는 검색어·분류로 절대 거르지 않아요 — 늘 '내가 고른 9개'가 그대로 떠야 해요.
    //   (예전엔 서랍에서 검색만 해도 궤도가 0개가 되어 '찾은 0개'로 보였어요)
    return orbPicks();
  }
  function buildOrbit() {
    const apps = orbitSource();
    O.items = apps;
    renderRecent();
    const el = $('orbcount');
    if (el) el.textContent = apps.length + ' / ' + ORB_COUNT + ' 앱';
    $('orbname').textContent = '';
  }
  // 궤도 아이콘 크기: 폰은 아담하게, 펼친 화면(넓은 화면)은 한 뼘 크게
  const IR = () => (window.innerWidth >= 600 ? 23 : 17);
  /* ── 태양계식 동심 궤도 ─────────────────────────────────────────
     가운데 구름펫이 해, 고른 앱은 수성→해왕성처럼 저마다 자기 궤도를 돌아요.
     · 안쪽 궤도일수록 조금 빠르고(r^-0.95) 바깥일수록 느긋하게 — 4분쯤에 한 바퀴, 차분하게
     · 처음 각도는 황금각(137.5°)으로 흩어 놓아 아이콘이 서로 겹치지 않아요
     · 끌거나 휠을 굴리면 모든 궤도가 같은 각도만큼 같이 돌아요(조작감 유지) */
  const SOLAR = { rings: 9, golden: 2.39996323, outerPeriod: 430, kepler: 0.95 };
  const slotOf = n => {
    if (n <= 1) return [Math.round((SOLAR.rings - 1) / 2)];
    const out = [];
    for (let i = 0; i < n; i++) out.push(Math.round(i * (SOLAR.rings - 1) / (n - 1)));
    return out;
  };
  function petSize(R) {
    const wide = window.innerWidth >= 600;
    return Math.round(wide ? Math.max(78, Math.min(104, R * 0.34)) : Math.max(58, Math.min(74, R * 0.34)));
  }
  function ringRadii(R, petH) {
    // 안쪽 궤도는 가운데 해(구름펫)를 비켜 지나가야 해요 — 타원 위·아래에서 특히
    const need = (petH * 0.55 + IR() * 1.15) / Math.max(0.32, O.tilt);
    const inner = Math.max(R * 0.24, Math.min(R * 0.46, need));
    const out = [];
    for (let i = 0; i < SOLAR.rings; i++) out.push(inner + (R - inner) * (i / (SOLAR.rings - 1)));
    return out;
  }
  function ringSpeed(rx, R) {
    const k = Math.max(0.2, rx / R);
    return (Math.PI * 2 / SOLAR.outerPeriod) * Math.pow(1 / k, SOLAR.kepler);
  }
  /* 궤도선 색: 안쪽 연청록 → 가운데 연보라 → 바깥 연금빛 (레퍼런스의 태양계처럼) */
  function ringTint(k) {
    const lerp = (a, b, t) => Math.round(a + (b - a) * t);
    const A = [126, 244, 238], B = [128, 206, 250], C = [186, 176, 250];
    const t = Math.max(0, Math.min(1, k));
    const [p, q, u] = t < 0.5 ? [A, B, t / 0.5] : [B, C, (t - 0.5) / 0.5];
    return [lerp(p[0], q[0], u), lerp(p[1], q[1], u), lerp(p[2], q[2], u)];
  }
  /* 소행성대: 궤도 사이 한 줄에 아주 작은 모래·돌 알갱이 띠.
     입자 모양은 한 번만 구워(각도·두께·크기·색) 매 프레임은 점만 얹어요 — 성능 부담 거의 0. */
  const BELT = { key: '', grains: [], buckets: [[], [], []] };
  const BELT_TONE = ['rgba(158,190,220,1)', 'rgba(198,222,242,1)', 'rgba(234,214,178,1)'];
  function bakeBelt() {
    const key = (innerWidth >= 600 ? 'w' : 'n') + Math.round(innerWidth) + 'x' + Math.round(innerHeight);
    if (BELT.key === key) return;
    BELT.key = key;
    const n = innerWidth >= 600 ? 900 : 620;
    BELT.grains = []; BELT.buckets = [[], [], []];
    for (let i = 0; i < n; i++) {
      const tone = Math.random();
      const gr = {
        a: Math.random() * Math.PI * 2,
        off: ((Math.random() + Math.random() + Math.random()) / 1.5 - 1) * 0.50,   // 띠 두께(궤도 간격 기준)
        s: 0.8 + Math.random() * 1.8,                                               // 알갱이 크기(0.8~2.6px)
        al: 0.26 + Math.random() * 0.42,
        tone
      };
      BELT.grains.push(gr);
      BELT.buckets[tone > 0.74 ? 2 : tone > 0.38 ? 1 : 0].push(gr);   // 색마다 묶어 두면 fillStyle을 세 번만 바꿔요
    }
  }
  function drawBelt(g, cx, cy, radii) {
    if (radii.length < 4) return;
    bakeBelt();
    // 궤도와 궤도 '사이'에 놓아 아이콘과 겹치지 않게 (가운데 부근의 한 줄)
    const i = Math.floor((SOLAR.rings - 1) / 2);
    const gap = radii[Math.min(radii.length - 1, i + 1)] - radii[i];
    const base = radii[i] + gap * 0.5, f = 0.5;
    const ph = O.ph[i] * (1 - f) + O.ph[Math.min(SOLAR.rings - 1, i + 1)] * f;
    g.save();
    // 띠 전체를 아주 옅게 이어 주는 선 — 알갱이가 흩어져 보이지 않게
    g.beginPath(); g.ellipse(cx, cy, base, base * O.tilt, 0, 0, Math.PI * 2);
    g.strokeStyle = 'rgba(222,204,176,0.05)'; g.lineWidth = 0.7; g.stroke();
    for (let t = 0; t < 3; t++) {
      const list = BELT.buckets[t];
      if (!list.length) continue;
      g.fillStyle = BELT_TONE[t];
      for (const b of list) {
        const ang = b.a + ph + O.rot;
        const rx = base + b.off * gap, sn = Math.sin(ang);
        const al = b.al * (0.42 + 0.58 * (sn + 1) / 2);
        if (al < 0.04) continue;
        g.globalAlpha = al;
        g.fillRect(cx + rx * Math.cos(ang), cy + rx * sn * O.tilt, b.s, b.s);
      }
    }
    g.restore();
  }
  // 궤도 하나에 앱 하나 — 고른 9개가 안쪽(수성)부터 바깥(해왕성)까지 각자 공전해요
  function orbitLayout(cx, cy, R, n) {
    if (O.ph.length !== SOLAR.rings) O.ph = Array.from({ length: SOLAR.rings }, (_, i) => i * SOLAR.golden);
    const petH = petSize(R);
    const radii = ringRadii(R, petH);
    const slots = slotOf(n);
    const ak = PHY.alignK();          // 🪐 정각 행성 직렬 (0 = 평소, 1 = 가로 일렬)
    const out = [];
    for (let i = 0; i < n && i < slots.length; i++) {
      const s = slots[i], rx = radii[s], ry = rx * O.tilt;
      const a = O.ph[s] + O.rot;
      out.push({
        a: O.items[i], x: cx + rx * Math.cos(a), y: cy + ry * Math.sin(a),
        depth: (Math.sin(a) + 1) / 2, ring: s, rx, i,
        size: IR() * (0.84 + 0.26 * (s / (SOLAR.rings - 1)))
      });
    }
    // 🪐 행성 직렬: 태양계 그림처럼 — 구름펫을 중심으로 왼·오른이 같은 반경에서 시작해
    //    바깥까지 고른 간격으로 퍼져요 (한쪽으로 뭉치지 않게 양끝을 맞춤)
    if (ak > 0.001) {
      const byRing = out.slice().sort((p, q) => p.ring - q.ring);
      const nR = Math.ceil(byRing.length / 2), nL = byRing.length - nR;
      const dIn = radii[1], dOut = radii[radii.length - 1];
      byRing.forEach((it, k) => {
        const right = (k % 2 === 0);
        const idx = Math.floor(k / 2);
        const cnt = right ? nR : nL;
        const d = cnt <= 1 ? dOut : dIn + (dOut - dIn) * (idx / (cnt - 1));
        const tx = cx + (right ? d : -d), ty = cy;
        it.x += (tx - it.x) * ak;
        it.y += (ty - it.y) * ak;
        it.depth = 0.5 + (it.y - cy) / Math.max(1, R) * 0.5;
      });
    }
    out.sort((p, q) => p.depth - q.depth);
    return { list: out, radii, slots, petH, ak };
  }
  /* ⏳ 정각 1분 전 예고: 59분이면 초/60 만큼 빛 호가 차오르고, 정각 0~5초에 사라져요 */
  function hourWarn(m, s) {
    if (m == null) { const d = new Date(); m = d.getMinutes(); s = d.getSeconds(); }
    if (m === 59) return Math.min(1, s / 60);
    if (m === 0 && s < 5) return Math.max(0, 1 - s / 5);
    return 0;
  }
  function drawOrbit(now) {
    const c = cv(); if (!c || !c.offsetWidth) return;
    const tDraw = performance.now();
    O.fps = O.fps || { n: 0, ms: 0 };
    O.fps.n++; O.fps.ms = O.fps.ms ? O.fps.ms * 0.9 + (performance.now() - tDraw) * 0.1 : 0;
    const dpr = Math.min(2, window.devicePixelRatio || 1);
    const W = c.offsetWidth, H = c.offsetHeight;
    if (c.width !== Math.round(W * dpr) || c.height !== Math.round(H * dpr)) { c.width = Math.round(W * dpr); c.height = Math.round(H * dpr); }
    const g = c.getContext('2d');
    g.setTransform(dpr, 0, 0, dpr, 0, 0);
    g.clearRect(0, 0, W, H);
    const dt = Math.min(50, now - (O.t || now)); O.t = now;
    O.rot += O.vel * dt * 0.06;
    O.vel += (0 - O.vel) * 0.03;            // 끌고 뗀 손맛은 잠깐 미끄러졌다 잦아들어요
    const cx = W / 2, cy = H * 0.46;
    // 9번째(가장 바깥) 궤도 아이콘이 화면 밖으로 잘리지 않도록 반경을 계산해요
    const R = Math.min(W * 0.56 - IR() * 1.0 - 2, W / 2 - IR() * 1.2 - 6, H * 0.62) * O.zoom;   // 양옆 아이콘이 화면 밖으로 잘리지 않게
    const n = O.items.length;
    const { list, radii, slots, petH, ak } = orbitLayout(cx, cy, R, n);
    // 케플러: 안쪽 궤도일수록 빨리 돈다 (끌기·휠은 O.rot로 모든 궤도를 같이 돌려요)
    if (S.spin) for (let s = 0; s < SOLAR.rings; s++) O.ph[s] += ringSpeed(radii[s], R) * dt / 1000;
    const onRing = new Set(slots);

    // 바깥 후광 (캔버스 밖으로 잘리지 않게 반경을 확인해요)
    const hr = Math.min(R * 1.18, Math.min(W, H) * 0.49);
    const halo = g.createRadialGradient(cx, cy, 0, cx, cy, hr);
    halo.addColorStop(0, 'rgba(99,242,226,.13)'); halo.addColorStop(.5, 'rgba(110,168,255,.06)'); halo.addColorStop(1, 'rgba(0,0,0,0)');
    g.fillStyle = halo; g.beginPath(); g.arc(cx, cy, hr, 0, Math.PI * 2); g.fill();

    // 궤도선: 수성→해왕성 9겹. 홀로그램처럼 시안 → 스카이블루 → 연보라로 은은하게 번지는
    // 아주 얇은 실선이에요. 주인공은 아이콘과 가운데 구름펫이고, 궤도는 배경에 거의 녹아들 만큼 옅어요.
    for (let s = 0; s < radii.length; s++) {
      const rx = radii[s], ry = rx * O.tilt, on = onRing.has(s), k = s / (SOLAR.rings - 1);
      const cl = ringTint(k), al = on ? 0.072 : 0.033;   // 앱이 선 궤도만 아주 살짝 더 보이게
      g.save(); g.translate(cx, cy);
      g.beginPath(); g.ellipse(0, 0, rx, ry, 0, 0, Math.PI * 2);
      const holo = g.createLinearGradient(-rx, 0, rx, 0);
      holo.addColorStop(0, 'rgba(' + cl[0] + ',' + cl[1] + ',' + cl[2] + ',' + (al * 0.55) + ')');
      holo.addColorStop(0.28, 'rgba(' + cl[0] + ',' + cl[1] + ',' + cl[2] + ',' + al + ')');
      holo.addColorStop(0.52, 'rgba(126,214,250,' + (al * 0.92) + ')');
      holo.addColorStop(0.76, 'rgba(186,176,250,' + (al * 0.84) + ')');
      holo.addColorStop(1, 'rgba(126,236,240,' + (al * 0.64) + ')');
      g.strokeStyle = holo; g.lineWidth = 0.7; g.stroke();
      g.restore();
    }

    // 소행성대: 궤도 사이 한 줄에 모래·돌 알갱이가 띠를 이뤄 천천히 같이 돌아요
    // (폰을 기울이면 배경보다는 조금 덜, 아주 살짝 시차로 흔들려요)
    drawBelt(g, cx + PHY.tilt.x * 4, cy + PHY.tilt.y * 3, radii);

    const cr = Math.round(petH * 0.48);

    // 앱 (뒤 → 앞). 뒤쪽 행성 → 해(구름펫) → 앞쪽 행성 순서로 그려요
    const circles = [];
    for (const it of list) circles.push({ x: it.x, y: it.y, r: it.size * (0.72 + 0.34 * it.depth), depth: it.depth });
    const drawIcon = it => {
      const rad = it.size * (0.72 + 0.34 * it.depth);
      const sz = rad * 1.94;
      const kids = satApps(it.a.pkg);
      const moons = kids.length ? moonSpots(it, rad, kids, now) : null;
      g.save(); g.globalAlpha = 0.70 + 0.30 * it.depth;
      // 🪐 앱을 품은 행성은 토성 고리 + 위성을 함께 (뒤쪽 고리 → 행성 → 앞쪽 고리 순서로 입체감)
      // 행성 직렬 때는 고리를 몸에 바짝 붙이고 위성은 잠시 숨겨요 (이웃 행성과 겹치지 않게)
      const tight = 1 - 0.34 * ak, moonA = Math.max(0, 1 - ak * 1.4);
      if (moons) {
        drawSaturnRing(g, it.x, it.y, rad, it.depth, false, tight);
        if (moonA > 0.02) for (const m of moons) if (m.back) drawMoon(g, m, rad, moonA);
      }
      const gl = g.createRadialGradient(it.x, it.y, 0, it.x, it.y, rad * 1.9);
      gl.addColorStop(0, 'rgba(121,216,210,' + (0.22 * it.depth + 0.04) + ')'); gl.addColorStop(1, 'rgba(121,216,210,0)');
      g.fillStyle = gl; g.beginPath(); g.arc(it.x, it.y, rad * 1.9, 0, Math.PI * 2); g.fill();
      // 빛은 좌상단에서 오니 그림자는 행성의 오른아래로 은은하게 드리워요 (스티커가 아닌 천체처럼)
      const shx = it.x + rad * 0.26, shy = it.y + rad * 0.40, shr = rad * 1.35;
      const sg = g.createRadialGradient(shx, shy, rad * 0.16, shx, shy, shr);
      const sa = 0.30 * (0.35 + 0.65 * it.depth);
      sg.addColorStop(0, 'rgba(2,7,15,' + sa.toFixed(3) + ')');
      sg.addColorStop(.55, 'rgba(2,7,15,' + (sa * 0.48).toFixed(3) + ')');
      sg.addColorStop(1, 'rgba(2,7,15,0)');
      g.fillStyle = sg; g.beginPath(); g.arc(shx, shy, shr, 0, 6.283); g.fill();
      // 누르는 순간 살짝 움츠러드는 탄성
      const push = (O.press && O.press.key === it.a.pkg && now - O.press.t < 260)
        ? 1 - 0.075 * Math.min(1, (now - O.press.t) / 110) : 1;
      const rec = imgFor(it.a);
      if (rec && rec.planet) {
        // 🪐 동그란 행성: 아이콘을 원으로 깎고 빛·그늘·림을 구워 둔 그림
        const szp = sz * push;
        g.drawImage(rec.planet, it.x - szp / 2, it.y - szp / 2, szp, szp);
      } else if (rec && rec.im && rec.im.complete && rec.im.naturalWidth) {
        g.drawImage(rec.im, it.x - sz / 2, it.y - sz / 2, sz, sz);
      } else {
        g.beginPath(); g.arc(it.x, it.y, rad, 0, Math.PI * 2);
        g.fillStyle = 'rgba(9,24,42,.94)'; g.fill();
        g.strokeStyle = 'rgba(120,235,230,' + (0.32 + 0.45 * it.depth) + ')'; g.lineWidth = 1.2; g.stroke();
        g.fillStyle = '#dff8ff'; g.font = Math.round(rad * 1.05) + 'px system-ui, sans-serif';
        g.textAlign = 'center'; g.textBaseline = 'middle';
        g.fillText(it.a.glyph || KIND_EMOJI[it.a.kind] || '◈', it.x, it.y + 1);
      }
      if (moons) {
        if (moonA > 0.02) for (const m of moons) if (!m.back) drawMoon(g, m, rad, moonA);
        drawSaturnRing(g, it.x, it.y, rad, it.depth, true, tight);
      }
      // 🔔 알림이 있으면 행성 테두리에 은은하게 숨 쉬는 빛방울 (빨간 원 대신)
      const nf = notifCount(it.a.pkg);
      if (nf > 0) {
        const pulse = 0.55 + 0.45 * Math.sin(now / 620 + (it.i || 0));
        const bx = it.x + rad * 0.64, by = it.y - rad * 0.88, br = Math.max(2.2, rad * 0.17);
        // 행성 테두리 위에서도 또렷하게: 살짝 어두운 테를 깔고 그 위에 빛방울
        g.fillStyle = 'rgba(4,12,22,.42)';
        g.beginPath(); g.arc(bx, by, br * 2.2, 0, 6.283); g.fill();
        const dg = g.createRadialGradient(bx, by, 0, bx, by, br * 3);
        dg.addColorStop(0, 'rgba(198,255,252,' + (0.85 * pulse) + ')');
        dg.addColorStop(.34, 'rgba(126,232,250,' + (0.42 * pulse) + ')');
        dg.addColorStop(.7, 'rgba(176,158,250,' + (0.16 * pulse) + ')');
        dg.addColorStop(1, 'rgba(176,158,250,0)');
        g.fillStyle = dg; g.beginPath(); g.arc(bx, by, br * 3, 0, 6.283); g.fill();
        g.fillStyle = 'rgba(232,255,255,' + (0.55 + 0.45 * pulse) + ')';
        g.beginPath(); g.arc(bx, by, br * 0.62, 0, 6.283); g.fill();
      }
      g.restore();
    };
    for (const it of list) if (it.depth < 0.5) drawIcon(it);

    // 🪐 정각 행성 직렬: 네모난 띠 대신 가로로 길게 늘인 부드러운 빛 타원(블러 글로우).
    //    원형 라디알 그라데이션을 가로로 늘이지면 모서리 경계가 어디에도 보이지 않아요.
    if (ak > 0.02) {
      const span = Math.max(120, R * 2.06);
      const glow = (hw, hh, stops) => {
        g.save(); g.translate(cx, cy); g.scale(hw, hh);
        const rg = g.createRadialGradient(0, 0, 0, 0, 0, 1);
        for (const st of stops) rg.addColorStop(st[0], st[1]);
        g.fillStyle = rg; g.beginPath(); g.arc(0, 0, 1, 0, Math.PI * 2); g.fill();
        g.restore();
      };
      g.save(); g.globalCompositeOperation = 'lighter';
      // 그림자는 캔버스 밖으로 나가면 가장자리에서 직선으로 잘려 보여요 — 안쪽에서 다 번지게 폭을 줄여요
      const hxMax = Math.max(40, Math.min(cx, g.canvas.width - cx) - 6);
      const hwOf = k => Math.min(span * k, hxMax);
      // 넓고 옅은 번짐 → 가운데로 갈수록 밝은 코어 (세 겹 모두 타원이라 경계가 없어요)
      glow(hwOf(0.60), 38, [[0, 'rgba(255,248,226,' + (.058 * ak) + ')'], [.42, 'rgba(150,238,246,' + (.044 * ak) + ')'], [.76, 'rgba(120,196,255,' + (.015 * ak) + ')'], [1, 'rgba(120,196,255,0)']]);
      glow(hwOf(0.42), 16, [[0, 'rgba(255,252,238,' + (.085 * ak) + ')'], [.5, 'rgba(176,244,246,' + (.05 * ak) + ')'], [1, 'rgba(140,210,255,0)']]);
      glow(hwOf(0.27), 6.5, [[0, 'rgba(255,255,250,' + (.125 * ak) + ')'], [1, 'rgba(190,246,252,0)']]);
      // 아이콘 발밑에 작은 빛무리
      for (const it of list) {
        const gr = g.createRadialGradient(it.x, it.y, 0, it.x, it.y, it.size * 2.4);
        gr.addColorStop(0, 'rgba(255,250,230,' + (.16 * ak) + ')');
        gr.addColorStop(.5, 'rgba(170,240,240,' + (.08 * ak) + ')');
        gr.addColorStop(1, 'rgba(120,200,255,0)');
        g.fillStyle = gr; g.beginPath(); g.arc(it.x, it.y, it.size * 2.4, 0, 6.283); g.fill();
      }
      // 한가운데 햇무리도 같이 밝아져요
      const hg = g.createRadialGradient(cx, cy, 0, cx, cy, R * 1.05);
      hg.addColorStop(0, 'rgba(255,246,214,' + (.12 * ak) + ')');
      hg.addColorStop(.55, 'rgba(150,244,238,' + (.07 * ak) + ')');
      hg.addColorStop(1, 'rgba(120,200,255,0)');
      g.fillStyle = hg; g.beginPath(); g.arc(cx, cy, R * 1.05, 0, 6.283); g.fill();
      g.restore();
    }

    // ⏳ 정각 1분 전 예고: 바깥 궤도를 따라 빛 호가 초/60 만큼 차올라요
    const wk = hourWarn();
    if (wk > 0.002 && radii.length) {
      const rr = radii[radii.length - 1] * 1.05;
      g.save(); g.globalCompositeOperation = 'lighter'; g.translate(cx, cy);
      g.strokeStyle = 'rgba(196,250,255,' + (.10 + .34 * wk) + ')'; g.lineWidth = 2.2;
      g.beginPath(); g.ellipse(0, 0, rr, rr * O.tilt, 0, -Math.PI / 2, -Math.PI / 2 + 6.2832 * wk); g.stroke();
      const a = -Math.PI / 2 + 6.2832 * wk;
      const hx = Math.cos(a) * rr, hy = Math.sin(a) * rr * O.tilt;
      const hgr = g.createRadialGradient(hx, hy, 0, hx, hy, 9);
      hgr.addColorStop(0, 'rgba(255,255,250,' + (.55 + .4 * wk) + ')');
      hgr.addColorStop(1, 'rgba(140,240,255,0)');
      g.fillStyle = hgr; g.beginPath(); g.arc(hx, hy, 9, 0, 6.283); g.fill();
      g.restore();
    }

    // 가운데: 큰 얼굴 구름펫 (두 뿔 · 홀로그램 고리) — 햇살 없이 깔끔하게
    drawPet(g, cx, cy, petH, now);
    for (const it of list) if (it.depth >= 0.5) drawIcon(it);

    // 앞쪽에 보이는 앱 이름표만, 아이콘과 겹치지 않는 자리에 (뒤에 깔린 흐린 아이콘은 피해 가지 않아요)
    const boxes = [];
    const named = list.filter(it => it.depth > 0.82).sort((a, b) => b.depth - a.depth).slice(0, 10);
    const nearCircles = circles.filter(c => c.depth >= 0.55);
    nearCircles.push({ x: cx, y: cy, r: cr + 8, depth: 1 });
    const limit = window.innerWidth >= 600 ? 4 : 3;
    g.font = (window.innerWidth >= 600 ? '12.5px' : '10.5px') + ' "Noto Sans KR", system-ui, sans-serif';
    g.textAlign = 'center'; g.textBaseline = 'top';
    for (const it of named) {
      if (boxes.length >= limit) break;
      const t = (folderName(it.a.pkg) || labelOf(it.a)).slice(0, 10);
      const tw = g.measureText(t).width, rad = it.size * (0.72 + 0.34 * it.depth);
      for (const dir of [1, -1]) {
        const ly = dir > 0 ? it.y + rad + 5 : it.y - rad - 18;
        const box = [it.x - tw / 2 - 5, ly - 2, tw + 10, 16];
        if (box[0] < 2 || box[0] + box[2] > W - 2 || box[1] < 2 || box[1] + box[3] > H - 2) continue;
        const hitIcon = nearCircles.some(c => !(box[0] > c.x + c.r + 3 || box[0] + box[2] < c.x - c.r - 3 ||
          box[1] > c.y + c.r + 2 || box[1] + box[3] < c.y - c.r - 2));
        const hitBox = boxes.some(b => !(box[0] > b[0] + b[2] || box[0] + box[2] < b[0] || box[1] > b[1] + b[3] || box[1] + box[3] < b[1]));
        if (hitIcon || hitBox) continue;
        boxes.push(box);
        g.fillStyle = 'rgba(224,246,255,' + Math.min(1, 0.62 + 0.38 * it.depth) + ')';
        g.fillText(t, it.x, ly + 1);
        break;
      }
    }

    // 손끝에서 번지는 은은한 광학 리플 (누른 자리)
    if (O.press) {
      const k = (now - O.press.t) / 460;
      if (k >= 1) O.press = null;
      else if (k > 0) {
        g.save(); g.globalCompositeOperation = 'lighter';
        const rr = 6 + k * 34, a = (1 - k) * 0.42;
        const rg = g.createRadialGradient(O.press.x, O.press.y, rr * 0.55, O.press.x, O.press.y, rr);
        rg.addColorStop(0, 'rgba(170,250,246,0)');
        rg.addColorStop(.7, 'rgba(150,238,246,' + (a * 0.5).toFixed(3) + ')');
        rg.addColorStop(1, 'rgba(170,150,250,0)');
        g.fillStyle = rg; g.beginPath(); g.arc(O.press.x, O.press.y, rr, 0, 6.283); g.fill();
        g.restore();
      }
    }
    O.cx = cx; O.cy = cy; O.cr = cr; O.R = R; O.list = list; O.radii = radii; O.slots = slots; O.petH = petH;
    O.fps.n++; O.fps.ms = O.fps.ms ? O.fps.ms * 0.85 + (performance.now() - tDraw) * 0.15 : (performance.now() - tDraw);
  }
  /* 둥근 네모 길 (안드로이드 아이콘 모양) */
  function rrPath(g, x, y, w, h, r) {
    r = Math.min(r, w / 2, h / 2);
    g.beginPath();
    if (g.roundRect) { g.roundRect(x, y, w, h, r); return; }
    g.moveTo(x + r, y); g.arcTo(x + w, y, x + w, y + h, r); g.arcTo(x + w, y + h, x, y + h, r);
    g.arcTo(x, y + h, x, y, r); g.arcTo(x, y, x + w, y, r); g.closePath();
  }
  /* ── 가운데 구름펫 ──────────────────────────────────────────────
     앱 위쪽에 사는 그 구름펫(img/red/idle_c_rest_open.webp)을 그대로 써요.
     앱에서는 CSS hue-rotate(195deg) + 색 덧씌우기로 파랗게 보여요 — 같은 색을 미리 입혀 둡니다.
     가볍게: 그림 두 장(뜬 눈/감은 눈)만 미리 색 입혀 두고, 매 프레임은 얹기만 해요. */
  const PET = {
    src: { open: 'img/red/idle_c_rest_open.webp', blink: 'img/red/idle_c_rest_blink.webp' },
    im: {}, bust: {}, tint: {}, next: 2.2, until: 0, failed: false
  };
  const PET_AR = 141 / 210;   // 기본 비율 (가로/세로) — 흉상 그림과 거의 같아요
  const PET_LIFT = 0.52;      // 그림을 위로 올려 얼굴이 궤도 정중앙(cy)에 오게 하는 비율
  /* 얼굴(SD)을 훨씬 크게, 몸은 목 바로 아래 어깨와 팔 끝만 살짝 — 다리·발은 잘라 내고 아래는 부드럽게 사라져요.
     (원본 그림 108×240: 뿔 0~46 · 머리 46~127 · 몸 127~178 · 다리 178~236) */
  const BUST = { headEnd: 127, bodyStart: 118, bodyEnd: 172, headScale: 1.62, headSX: 1.06, bodyScale: 0.45, overlap: 12, fade: 26 };
  function buildBust(img) {
    const sw = img.naturalWidth || img.width, sh = img.naturalHeight || img.height;
    if (!sw || !sh) return null;
    const kx = sw / 108, ky = sh / 240;
    const headH = BUST.headEnd * ky, bodyH = (BUST.bodyEnd - BUST.bodyStart) * ky;
    const headW = sw * BUST.headScale * BUST.headSX, bodyW = sw * BUST.bodyScale;
    const W = Math.ceil(Math.max(headW, bodyW)) + 2;
    const H = Math.ceil(headH * BUST.headScale + bodyH * BUST.bodyScale - BUST.overlap + 2);
    const cv = document.createElement('canvas'); cv.width = W; cv.height = H;
    const c = cv.getContext('2d');
    c.imageSmoothingQuality = 'high';
    const cx = W / 2;
    const headY = (H - (headH * BUST.headScale + bodyH * BUST.bodyScale - BUST.overlap)) / 2;
    const bodyY = headY + headH * BUST.headScale - BUST.overlap;
    // 몸(상체+팔)을 먼저 깔고 그 위에 큰 머리를 얹어요
    c.drawImage(img, 0, BUST.bodyStart * ky, sw, bodyH, cx - bodyW / 2, bodyY, bodyW, bodyH * BUST.bodyScale);
    c.drawImage(img, 0, 0, sw, headH, cx - headW / 2, headY, headW, headH * BUST.headScale);
    // 다리·발을 자른 자리: 아래쪽을 투명하게 흘려 보내요
    const keep = H - BUST.fade;
    c.globalCompositeOperation = 'destination-out';
    const gr = c.createLinearGradient(0, keep, 0, H);
    gr.addColorStop(0, 'rgba(0,0,0,0)'); gr.addColorStop(.55, 'rgba(0,0,0,.55)'); gr.addColorStop(1, 'rgba(0,0,0,1)');
    c.fillStyle = gr; c.fillRect(0, keep, W, H - keep);
    c.globalCompositeOperation = 'source-over';
    return cv;
  }
  function tintPet(src) {
    const w = src.naturalWidth || src.width, h = src.naturalHeight || src.height;
    if (!w || !h) return null;
    const cv = document.createElement('canvas'); cv.width = w; cv.height = h;
    const c = cv.getContext('2d');
    try {
      c.filter = document.documentElement.hasAttribute('data-char') ? 'none' : 'hue-rotate(200deg) saturate(1.5) brightness(1.45)';   // 🐱 새 캐릭터는 본래 색 그대로
      c.drawImage(src, 0, 0, w, h);
      c.filter = 'none';
      // 앱의 파란-보라 덧씌우기 (mix-blend-mode: color)
      const gr = c.createLinearGradient(0, 0, w, h);
      gr.addColorStop(0, 'rgba(59,130,246,.55)'); gr.addColorStop(.5, 'rgba(34,211,238,.45)'); gr.addColorStop(1, 'rgba(129,140,248,.5)');
      c.globalCompositeOperation = 'color';
      c.fillStyle = gr; c.fillRect(0, 0, w, h);
      c.globalCompositeOperation = 'screen';
      c.fillStyle = 'rgba(120,210,255,.25)'; c.fillRect(0, 0, w, h);
      // 그림 실루엣 밖은 다시 투명하게
      c.globalCompositeOperation = 'destination-in';
      c.drawImage(src, 0, 0, w, h);
      c.globalCompositeOperation = 'source-over';
    } catch (e) {
      const c2 = cv.getContext('2d'); c2.drawImage(src, 0, 0, w, h);
      c2.globalCompositeOperation = 'source-atop';
      c2.fillStyle = 'rgba(50,140,240,.55)'; c2.fillRect(0, 0, w, h);
    }
    return cv;
  }
  function loadPet() {
    for (const k in PET.src) {
      const im = new Image();
      im.onload = () => {
        const b = buildBust(im);
        if (!b) return;
        PET.bust[k] = b;
        const t = tintPet(b); if (t) PET.tint[k] = t;
      };
      im.src = PET.src[k];
      PET.im[k] = im;
    }
  }
  /* 앱의 petLive 와 같은 숨쉬기: 천천히 떠오르고 살짝 기울고 커졌다 작아져요 */
  function petPose(t) {
    const p = (t / 6.4) % 1;
    const bob = -Math.sin(p * Math.PI * 2) * 3.2 - Math.sin(p * Math.PI * 4) * 0.6;
    const rot = Math.sin(p * Math.PI * 2 + 0.4) * 0.022;
    const sc = 1 + Math.sin(p * Math.PI * 2) * 0.008;
    return { bob, rot, sc };
  }
  function drawPet(g, cx, cy, h, now) {
    const t = (now || 0) / 1000;
    const pose = petPose(t);
    // 가끔 두 번 깜빡여요
    if (t > PET.next) { PET.until = t + 0.12; PET.next = t + 2.1 + Math.random() * 4.2; }
    const blink = t < PET.until;
    const img = PET.tint[blink && PET.tint.blink ? 'blink' : 'open'];
    const w = h * (img ? img.width / img.height : PET_AR);
    // 🪐 구름이가 정렬선(궤도 중심)의 딱 한가운데 오도록 그림을 위로 올려요
    const y = cy - h * PET_LIFT + pose.bob;   // 전체 높이 h 의 위쪽 끝
    const headY = cy + pose.bob;              // 얼굴 한가운데 = 후광·고리·정렬선의 중심

    // 1) 개기일식 같은 동그란 테두리 빛 — 뾰족한 햇살 없이 부드러운 원형 코로나만
    const pulse = 0.7 + 0.3 * Math.sin(t * 0.9);
    const R0 = h * 0.44, R1 = h * 1.05;
    const ring = g.createRadialGradient(cx, headY, R0, cx, headY, R1);
    ring.addColorStop(0, 'rgba(226,250,255,0)');
    ring.addColorStop(0.22, 'rgba(236,252,255,' + (0.22 * pulse).toFixed(3) + ')');
    ring.addColorStop(0.42, 'rgba(168,232,252,' + (0.10 * pulse).toFixed(3) + ')');
    ring.addColorStop(0.70, 'rgba(110,180,240,' + (0.04 * pulse).toFixed(3) + ')');
    ring.addColorStop(1, 'rgba(96,160,235,0)');
    g.save(); g.fillStyle = ring; g.beginPath(); g.arc(cx, headY, R1, 0, Math.PI * 2); g.fill(); g.restore();
    // 그 안쪽은 아주 은은한 숨결만 — 배경과 어우러지는 청록 빛
    const gr = h * 0.92;
    const glow = g.createRadialGradient(cx, headY, 0, cx, headY, gr);
    glow.addColorStop(0, 'rgba(76,206,232,' + (0.075 * pulse).toFixed(3) + ')');
    glow.addColorStop(.55, 'rgba(96,178,245,' + (0.032 * pulse).toFixed(3) + ')');
    glow.addColorStop(1, 'rgba(96,178,245,0)');
    g.save(); g.fillStyle = glow; g.beginPath(); g.arc(cx, headY, gr, 0, Math.PI * 2); g.fill(); g.restore();

    // 2) 도는 홀로그램 고리 (시안→블루→바이올렛) — 골드 조각 없이 차분하게
    const rr = h * 0.46, rc = headY + h * 0.01;
    g.save(); g.translate(cx, rc); g.rotate(t * 0.55);
    // 옅은 전체 고리 — 조각들이 따로 떠 보이지 않게 이어 줘요
    g.globalAlpha = 0.16; g.beginPath(); g.arc(0, 0, rr, 0, 6.283);
    g.strokeStyle = '#7fe6ff'; g.lineWidth = 1; g.stroke();
    const segs = [[0, '#22d3ee'], [1.9, '#38bdf8'], [3.6, '#8b5cf6'], [5.2, '#2563eb']];
    g.lineCap = 'round';
    for (let i = 0; i < segs.length; i++) {
      const a0 = segs[i][0];
      g.beginPath(); g.arc(0, 0, rr, a0, a0 + 0.5);
      g.strokeStyle = segs[i][1]; g.globalAlpha = 0.62; g.lineWidth = Math.max(1.3, h * 0.015); g.stroke();
    }
    g.globalAlpha = 0.40; g.beginPath(); g.arc(0, 0, rr - h * 0.05, t * -0.9, t * -0.9 + 2.2);
    g.strokeStyle = '#bfe6ff'; g.lineWidth = 1; g.stroke();
    g.restore();

    // 3) 펫 (뜬 눈 / 감은 눈)
    let spin = 0, bump = 0;
    if (PET.pop) {
      const k = (performance.now() - PET.pop.t0) / 820;
      if (k >= 1) PET.pop = null;
      else {
        const e = 1 - Math.pow(1 - Math.min(1, k * 1.05), 2.2);
        spin = e * Math.PI * 2 * (PET.pop.dir || 1);
        bump = Math.sin(Math.PI * Math.min(1, k * 1.25)) * 0.22;
      }
    }
    g.save();
    g.translate(cx, y + h / 2 - bump * h * 0.45);
    g.rotate(pose.rot + spin);
    g.scale(pose.sc * (1 + bump), pose.sc * (1 + bump));
    if (img) {
      g.drawImage(img, -w / 2, -h / 2, w, h);
    } else {
      // 그림을 아직 못 읽었을 때: 파란 구름 실루엣
      g.fillStyle = 'rgba(96,178,245,.85)';
      g.beginPath();
      for (const [x0, y0, r0] of [[-0.4, -0.05, 0.38], [0, -0.28, 0.48], [0.4, -0.03, 0.36], [0, 0.18, 0.42]]) { g.moveTo(x0 * w + r0 * w, y0 * w); g.arc(x0 * w, y0 * w, r0 * w, 0, 6.283); }
      g.fill();
    }
    g.restore();
  }
  /* 아이콘은 한 번만 둥글게 깎아 두고, 매 프레임은 그림만 얹어요 (궤도가 가볍게 돌도록) */
  const IMGS = new Map();
  function imgFor(a) {
    // 진짜 PNG 가 없으면 직접 그린 아이콘을 그대로 써요 (궤도에서도 한눈에 구분되게)
    const want = a.icon || ('paint:' + labelOf(a));
    let rec = IMGS.get(a.pkg);
    if (rec && rec.src === want) return rec;
    if (!a.icon) {
      const base = paintCV(a, 128);
      rec = { src: want, im: null, cv: base, planet: planetize(base, 128) };
      IMGS.set(a.pkg, rec);
      return rec;
    }
    const im = new Image();
    rec = { src: want, im, cv: null, planet: null };
    im.onload = () => { try { rec.planet = planetize(im, 160); } catch (e) { } };
    im.src = a.icon;
    IMGS.set(a.pkg, rec);
    return rec;
  }
  /* 🪐 앱 아이콘 → 동그란 행성: 원형 클립 + 좌상단 빛 + 우하단 그늘 + 홀로그램 림 (한 번만 구워요) */
  function planetize(src, size) {
    const n = Math.max(48, Math.min(160, Math.round(size || src.naturalWidth || src.width || 96)));
    const cv = document.createElement('canvas'); cv.width = cv.height = n;
    const g = cv.getContext('2d');
    const c = n / 2, R = n / 2 - Math.max(0.8, n * 0.012);
    g.save();
    g.beginPath(); g.arc(c, c, R, 0, 6.283); g.clip();
    // 앱 그림은 원색 그대로 — 어떤 앱인지 한눈에 알아보는 게 먼저예요
    try { g.filter = 'saturate(1.02) brightness(1.03)'; } catch (e) { }
    g.drawImage(src, 0, 0, n, n);
    try { g.filter = 'none'; } catch (e) { }
    // 입체감은 '가장자리 림'에만 줘요: 가운데(로고·글자)는 손대지 않아 선명하게 남아요
    // 좌상단 빛은 테두리 안쪽에만 얇게 번지고
    const sheen = g.createRadialGradient(n * 0.34, n * 0.28, R * 0.68, n * 0.34, n * 0.28, R);
    sheen.addColorStop(0, 'rgba(255,255,255,0)');
    sheen.addColorStop(.72, 'rgba(255,255,255,.09)');
    sheen.addColorStop(1, 'rgba(255,255,255,.24)');
    g.fillStyle = sheen; g.fillRect(0, 0, n, n);
    // 우하단 밤 경계도 바깥 20%만 살짝 가라앉혀요
    const night = g.createLinearGradient(n * 0.18, n * 0.12, n * 1.02, n * 1.08);
    night.addColorStop(0, 'rgba(4,10,20,0)');
    night.addColorStop(.60, 'rgba(4,10,20,0)');
    night.addColorStop(1, 'rgba(4,10,20,.20)');
    g.fillStyle = night; g.fillRect(0, 0, n, n);
    // 가장자리 대기: 테두리 바로 안쪽만 아주 얇게 (림 다크닝)
    const limb = g.createRadialGradient(c, c, R * 0.82, c, c, R);
    limb.addColorStop(0, 'rgba(2,10,22,0)');
    limb.addColorStop(.55, 'rgba(2,10,22,.10)');
    limb.addColorStop(1, 'rgba(2,10,22,.30)');
    g.fillStyle = limb; g.fillRect(0, 0, n, n);
    g.restore();
    // 스페큘러: 빛이 닿는 좌상단 테두리를 따라 아주 얇게 미끄러지는 하이라이트
    const spec = g.createLinearGradient(0, n * 0.06, n * 0.78, n * 0.92);
    spec.addColorStop(0, 'rgba(236,255,255,.52)');
    spec.addColorStop(.42, 'rgba(206,242,255,.12)');
    spec.addColorStop(1, 'rgba(200,240,255,0)');
    g.beginPath(); g.arc(c, c, R - Math.max(1, n * 0.016), Math.PI * 0.98, Math.PI * 1.63);
    g.strokeStyle = spec; g.lineWidth = Math.max(1.1, n * 0.028); g.lineCap = 'round'; g.stroke();
    // 홀로그램 얇은 림 (시안 → 스카이 → 연보라)
    const rim = g.createLinearGradient(0, 0, n, n);
    rim.addColorStop(0, 'rgba(158,242,240,.60)');
    rim.addColorStop(.5, 'rgba(130,198,246,.40)');
    rim.addColorStop(1, 'rgba(184,176,244,.52)');
    g.beginPath(); g.arc(c, c, R, 0, 6.283);
    g.strokeStyle = rim; g.lineWidth = Math.max(1, n * 0.016); g.stroke();
    return cv;
  }
  /* 🛰️ 행성 둘레를 도는 위성 자리 — 뒤로 도는지(back)까지 함께 */
  function moonSpots(it, rad, kids, now) {
    const orbR = rad * 1.72, out = [];
    const turn = ((now || 0) / 1000) * 0.30 + (it.i || 0) * 1.7;
    for (let j = 0; j < kids.length; j++) {
      const a = turn + j * Math.PI * 2 / kids.length;
      out.push({
        kid: kids[j], r: Math.max(5, rad * 0.36),
        x: it.x + Math.cos(a) * orbR, y: it.y + Math.sin(a) * orbR * 0.62,
        back: Math.sin(a) < 0
      });
    }
    return out;
  }
  function drawMoon(g, m, rad, alpha) {
    const rec = imgFor(m.kid), d = m.r * 2;
    if (alpha != null) g.globalAlpha *= alpha;
    if (rec && rec.planet) { g.drawImage(rec.planet, m.x - m.r, m.y - m.r, d, d); return; }
    g.beginPath(); g.arc(m.x, m.y, m.r, 0, 6.283);
    g.fillStyle = 'rgba(120,190,230,.9)'; g.fill();
    g.strokeStyle = 'rgba(190,245,255,.5)'; g.lineWidth = 0.8; g.stroke();
  }
  /* 🪐 앱을 품은 행성의 홀로그램 토성 고리 — 얇고 비스듬한 두 겹 (앞/뒤로 나눠 그려 입체감) */
  function drawSaturnRing(g, x, y, rad, depth, front, scale) {
    const k = scale || 1;
    const rx = rad * 1.66 * k, ry = rx * 0.40, al = 0.20 + 0.26 * depth;
    g.save();
    g.translate(x, y); g.rotate(-0.27);
    const grd = g.createLinearGradient(-rx, 0, rx, 0);
    grd.addColorStop(0, 'rgba(150,250,246,' + (al * 0.20).toFixed(3) + ')');
    grd.addColorStop(.24, 'rgba(140,244,246,' + al.toFixed(3) + ')');
    grd.addColorStop(.52, 'rgba(126,206,252,' + (al * 0.92).toFixed(3) + ')');
    grd.addColorStop(.78, 'rgba(186,176,250,' + (al * 0.95).toFixed(3) + ')');
    grd.addColorStop(1, 'rgba(186,176,250,' + (al * 0.20).toFixed(3) + ')');
    g.strokeStyle = grd;
    g.lineWidth = Math.max(1.2, rad * 0.13);
    g.beginPath();
    if (front) g.ellipse(0, 0, rx, ry, 0, 0, Math.PI);
    else g.ellipse(0, 0, rx, ry, 0, Math.PI, Math.PI * 2);
    g.stroke();
    // 안쪽에 한 줄 더 — 유리처럼 얇게
    g.strokeStyle = 'rgba(206,242,255,' + (al * 0.42).toFixed(3) + ')';
    g.lineWidth = Math.max(0.8, rad * 0.05);
    g.beginPath();
    if (front) g.ellipse(0, 0, rx * 0.84, ry * 0.84, 0, 0, Math.PI);
    else g.ellipse(0, 0, rx * 0.84, ry * 0.84, 0, Math.PI, Math.PI * 2);
    g.stroke();
    g.restore();
  }
  function orbitLoop(now) { drawOrbit(now); requestAnimationFrame(orbitLoop); }
  function orbitHit(x, y) {
    if (!O.list) return null;
    const now = performance.now();
    for (let i = O.list.length - 1; i >= 0; i--) {
      const it = O.list[i];
      // 🛰️ 작은 위성(품은 앱)을 먼저 봀요 — 행성 원보다 바깥을 돌아서 따로 집을 수 있어요
      const kids = satApps(it.a.pkg);
      if (kids.length) {
        const rad = it.size * (0.72 + 0.34 * it.depth);
        for (const m of moonSpots(it, rad, kids, now)) {
          if (Math.hypot(x - m.x, y - m.y) < m.r + 13) {
            // moonSpots 의 kid 는 앱 객체예요 (그리기에서 아이콘을 그대로 쓰려고)
            const a = (m.kid && m.kid.pkg) ? (appOf(m.kid.pkg) || m.kid) : appOf(m.kid);
            if (a) return { moon: true, a, parent: it, r: m.r };
          }
        }
      }
      const s = 0.72 + 0.34 * it.depth, r = it.size * s * 1.15 + 6;
      if (Math.hypot(x - it.x, y - it.y) < r) return it;
    }
    return null;
  }
  function bindOrbit() {
    const c = cv(); if (!c) return;
    let p0 = null, lastTap = 0, rotT = 0;
    c.addEventListener('pointerdown', e => {
      O.drag = true; O.moved = 0; O.lx = e.clientX; O.ly = e.clientY; p0 = { x: e.clientX, y: e.clientY, t: Date.now() };
      try { c.setPointerCapture(e.pointerId); } catch (err) { }
      // 좌우로 쓸면 홈 페이지가 넘어가요. 태양계를 손으로 돌리려면 살짝 눌렀다가(0.26초) 끌어 주세요.
      O.holdRot = false; clearTimeout(rotT);
      rotT = setTimeout(() => { if (!O.moved) O.holdRot = true; }, 260);
      // 누른 자리에서 리플 + 행성 움츠림 + 가벼운 햅틱
      const rect = c.getBoundingClientRect(), px = e.clientX - rect.left, py = e.clientY - rect.top;
      const hit = orbitHit(px, py);
      O.press = { x: px, y: py, t: performance.now(), key: hit ? hit.a.pkg : '' };
      // 누른 순간 잡힌 행성을 기억해 둬요 — 손을 뗄 때 '다른 것'이 손끝 아래로 돌아와 있으면 열지 않아요
      O.downKey = hit ? hit.a.pkg : '';
      try { if (navigator.vibrate) navigator.vibrate(8); } catch (err) { }
    });
    c.addEventListener('pointermove', e => {
      if (!O.drag) return;
      const dx = e.clientX - O.lx, dy = e.clientY - O.ly;
      O.lx = e.clientX; O.ly = e.clientY; O.moved += Math.abs(dx) + Math.abs(dy);
      if (!O.holdRot) { if (O.moved > 10) clearTimeout(rotT); return; }
      // 원을 그리기 시작했으면 궤도를 돌리지 않아요 (블랙홀 제스처와 겹치지 않게)
      if (PHY.ring && PHY.ring.armed) return;
      O.rot += dx * 0.006; O.vel = dx * 0.006 * 0.35;
      O.tilt = Math.max(0.24, Math.min(0.56, O.tilt + dy * 0.0016));
    });
    const up = e => {
      clearTimeout(rotT); O.holdRot = false;
      if (!O.drag) return; O.drag = false;
      if (PHY.suppressTap) return;   // 운석을 잡았다 놓은 손가락으로 앱을 열지 않아요
      if (O.moved < 9 && p0) {
        const rect = c.getBoundingClientRect(), x = e.clientX - rect.left, y = e.clientY - rect.top;
        const hit = orbitHit(x, y);
        // 🖐 가운데 구름 = 손 시뮬레이션 켜기/끄기. v1.0.10: 손 커서로도 쉽게 반경을 8 → 22px 로 넓혔어요.
        //   단, 그 자리에 행성이 있으면 행성을 먼저 열어요 (넓힌 반경이 안쪽 궤도 앱을 가로쳀지 않게)
        if (!hit && Math.hypot(x - O.cx, y - O.cy) < O.cr + 22) { PHY.petPop(); handToggle(); return; }
        // 궤도는 계속 돌아서, 빈 곳을 누른 사이 행성이 손끝 아래로 지나갈 수 있어요.
        // '누를 때와 뗄 때 같은 행성'일 때만 열어요 (엉뚱한 앱·구름 대화가 갑자기 열리지 않게)
        if (hit && hit.a.pkg !== O.downKey) { p0 = null; return; }
        if (hit) {
          lastTap = Date.now();
          // 🛰️ 작은 위성을 톡 누르면 그 앱이 바로 열려요
          if (hit.moon) {
            try { if (window.Native && Native.haptic) Native.haptic(1); } catch (err2) { }
            launch(hit.a, { x: e.clientX, y: e.clientY }, { icon: true });
            return;
          }
          // 🛰️ 위성을 품은 행성은 바로 실행하지 않고 원형 위성 팝업을 펼쳐요
          if (satCount(hit.a.pkg)) { openOrbPop(hit.a, e.clientX, e.clientY); return; }
          launch(hit.a, { x: e.clientX, y: e.clientY }, { icon: true }); return;
        }
      }
      p0 = null;
    };
    c.addEventListener('pointerup', up); c.addEventListener('pointercancel', () => { O.drag = false; });
    /* ✊ (v1.0.18) 손 탭으로 궤도 위 행성을 누를 때 — 웹이 직접 판정해요 (좌표 오차 0) */
    function orbitTapAt(cx, cy) {
      try {
        const r = c.getBoundingClientRect();
        const x = cx - r.left, y = cy - r.top;
        if (x < 0 || y < 0 || x > r.width || y > r.height) return false;
        const hit = orbitHit(x, y);
        if (!hit && Math.hypot(x - O.cx, y - O.cy) < O.cr + 22) { PHY.petPop(); handToggle(); return true; }
        if (!hit) return false;
        try { if (window.Native && Native.haptic) Native.haptic(1); } catch (e) { }
        if (hit.moon) { launch(hit.a, { x: cx, y: cy }, { icon: true }); return true; }
        if (satCount(hit.a.pkg)) { openOrbPop(hit.a, cx, cy); return true; }
        launch(hit.a, { x: cx, y: cy }, { icon: true });
        return true;
      } catch (e) { return false; }
    }
    window.grumTapOrbit = orbitTapAt;
    c.addEventListener('wheel', e => {
      const d = Math.abs(e.deltaX) > Math.abs(e.deltaY) ? e.deltaX : e.deltaY;
      O.rot += d * 0.004; e.preventDefault();
    }, { passive: false });
    // 가운데 구름을 길게 누르면 커맨드 링 (손가락이든 손 제스처 클릭이든) — 짧게 누르면 손 시뮬레이션 토글
    let holdT = 0;
    c.addEventListener('pointerdown', e => {
      const rect = c.getBoundingClientRect(), x = e.clientX - rect.left, y = e.clientY - rect.top;
      clearTimeout(holdT);
      if (!orbitHit(x, y) && Math.hypot(x - O.cx, y - O.cy) < O.cr + 22) { holdT = setTimeout(() => { O.moved = 99; openRing(); }, 560); return; }   // v1.0.10: 반경 10 → 22px (행성 위는 제외)
      // ✎ 궤도 앱 교체: 행성을 2초 꾹 누르면 '궤도에 올릴 앱' 화면이 열려요
      const hit = orbitHit(x, y);
      // 🛰️ 달 위성을 길게(0.45초) 누르면 '이게 뭔지' 카드가 열려요 (짧게 톡 누르면 그대로 실행)
      if (hit && hit.moon) holdT = setTimeout(() => { if (O.moved < 10) { O.moved = 99; openMoonMenu(hit); } }, 450);
      else if (hit) holdT = setTimeout(() => {
        if (O.moved < 10) { O.moved = 99; try { if (window.Native && Native.haptic) Native.haptic(2); } catch (e) { } openPick(); }
      }, 2000);
    });
    for (const ev of ['pointerup', 'pointercancel']) c.addEventListener(ev, () => clearTimeout(holdT));
  }

  /* ── 궤도 앱 고르기 시트 ── */
  function renderPick() {
    const box = $('pickgrid'); if (!box) return;
    ensureOrb();
    const on = new Set(S.orb || []);
    const rows = S.apps.concat(BUILT);
    box.innerHTML = '';
    for (const a of rows) {
      const b = document.createElement('button');
      b.type = 'button'; b.className = 'pa' + (on.has(a.pkg) ? ' on' : ''); b.dataset.pkg = a.pkg;
      b.innerHTML = iconHTML(a) + '<span>' + esc(labelOf(a)) + '</span><i class="ck">✓</i>';
      b.onclick = () => {
        const r = toggleOrb(a.pkg);
        if (r === 'full') return;
        b.classList.toggle('on', (S.orb || []).includes(a.pkg));
        try { if (window.Native && Native.haptic) Native.haptic(1); } catch (e) { }
      };
      // 길게 누르면 그 앱에 품을 앱(위성)을 고르는 시트가 열려요
      let ht = 0;
      b.addEventListener('pointerdown', () => { clearTimeout(ht); ht = setTimeout(() => { ht = 0; closePick(); openSat(a); }, 700); });
      for (const ev of ['pointerup', 'pointercancel', 'pointerleave']) b.addEventListener(ev, () => clearTimeout(ht));
      box.appendChild(b);
    }
    const n = $('pickn'); if (n) n.textContent = orbPicks().length + ' / ' + ORB_COUNT;
  }
  function openPick() { ensureOrb(); renderPick(); $('pick').classList.remove('hidden'); }
  function closePick() { $('pick').classList.add('hidden'); buildOrbit(); }

  /* ── 🛰️ 행성에 품을 앱 고르기 시트 ── */
  let satParent = null, satSwap = null;
  function updateSatN() {
    const n = $('satn'); if (!n || !satParent) return;
    n.textContent = satCount(satParent.pkg) + ' / ' + SAT_MAX;
  }
  function renderSatPick() {
    const box = $('satgrid'); if (!box || !satParent) return;
    ensureSats();
    $('satname').textContent = folderName(satParent.pkg) || labelOf(satParent);
    const nl = $('satlbl'); if (nl && document.activeElement !== nl) nl.value = folderName(satParent.pkg);
    const on = new Set(S.sats[satParent.pkg] || []);
    const rows = S.apps.concat(BUILT).filter(a => a.pkg !== satParent.pkg);
    box.innerHTML = '';
    for (const a of rows) {
      const b = document.createElement('button');
      b.type = 'button'; b.className = 'pa' + (on.has(a.pkg) ? ' on' : ''); b.dataset.pkg = a.pkg;
      b.innerHTML = iconHTML(a) + '<span>' + esc(labelOf(a)) + '</span><i class="ck">✓</i>';
      b.onclick = () => {
        if (satSwap) {                        // 🔁 바꾸기: 지금 위성을 빼고 고른 앱을 넣어요
          if (a.pkg === satSwap) { closeSat(); return; }
          if (on.has(a.pkg)) { toggleSat(satParent.pkg, satSwap); toast(labelOf(a) + '은(는) 이미 이 행성의 위성이에요'); closeSat(); return; }
          toggleSat(satParent.pkg, satSwap);
          toggleSat(satParent.pkg, a.pkg);
          toast(labelOf(appOf(a.pkg)) + '(으)로 바꿨어요');
          closeSat();
          return;
        }
        const r = toggleSat(satParent.pkg, a.pkg);
        if (r === 'full') return;
        b.classList.toggle('on', satCount(satParent.pkg) && ((S.sats[satParent.pkg] || []).includes(a.pkg)));
        updateSatN();
        try { if (window.Native && Native.haptic) Native.haptic(1); } catch (e) { }
      };
      box.appendChild(b);
    }
    updateSatN();
  }
  function openSat(a, swapPkg) {
    if (!a) return;
    satParent = a; satSwap = swapPkg || null; ensureSats(); renderSatPick();
    const tp = $('sattip');
    if (tp) tp.textContent = satSwap
      ? '바꿀 앱을 고르면 「' + (labelOf(appOf(satSwap)) || '지금 위성') + '」 대신 그 앱이 이 행성 곁을 돌아요.'
      : '고른 앱은 이 행성 둘레를 작은 위성처럼 돌아요. 행성을 누르면 위성 팝업이 열려 원하는 앱을 바로 열 수 있어요.';
    $('sat').classList.remove('hidden');
    try { if (window.Native && Native.haptic) Native.haptic(1); } catch (e) { }
  }

  /* ── 🛰️ 달 위성 정보 카드 (길게 누르면): 큰 아이콘·이름 + 열기/바꾸기/빼기 ── */
  let moonSel = null, moonOpenAt = 0;
  function openMoonMenu(hit) {
    if (!hit || !hit.a || !hit.parent) return;
    moonSel = hit;
    const a = hit.a, par = hit.parent.a;
    const big = $('moonbig'); if (big) big.innerHTML = iconHTML(a);
    const nm = $('moonname'); if (nm) nm.textContent = labelOf(a);
    const n = satCount(par.pkg);
    const sb = $('moonsub');
    if (sb) sb.textContent = '「' + (folderName(par.pkg) || labelOf(par)) + '」 곁을 도는 위성' + (n ? ' · ' + n + '개 중 하나' : '');
    moonOpenAt = Date.now();
    $('moonmenu').classList.remove('hidden');
    try { if (window.Native && Native.haptic) Native.haptic(2); } catch (e) { }
  }
  function closeMoonMenu() { moonSel = null; const m = $('moonmenu'); if (m) m.classList.add('hidden'); }
  function bindMoonMenu() {
    const box = $('moonmenu'); if (!box) return;
    box.addEventListener('click', e => {
      if (!e.target.dataset.close) return;
      if (Date.now() - moonOpenAt < 380) return;   // 방금 길게 누른 손가락에 바로 닫히지 않게
      closeMoonMenu();
    });
    const done = $('moondone'); if (done) done.onclick = closeMoonMenu;
    const open = $('moonopen');
    if (open) open.onclick = () => { const s = moonSel; closeMoonMenu(); if (s) launch(s.a, null, { icon: true }); };
    const swap = $('moonswap');
    if (swap) swap.onclick = () => { const s = moonSel; closeMoonMenu(); if (s) openSat(s.parent.a, s.a.pkg); };
    const del = $('moondel');
    if (del) del.onclick = () => {
      const s = moonSel; closeMoonMenu();
      if (!s) return;
      const r = toggleSat(s.parent.a.pkg, s.a.pkg);
      if (r === 'off') toast(labelOf(s.a) + ' 위성을 뺐어요');
      buildOrbit();
    };
  }
  function closeSat() { satSwap = null; $('sat').classList.add('hidden'); buildOrbit(); }

  /* ── 🪐 원형 위성 팝업: 행성을 누르면 모체 + 품은 앱들이 동그랗게 펼쳐져요 ── */
  let popApp = null;
  function openOrbPop(app, cx, cy) {
    const kids = satApps(app.pkg);
    if (!kids.length) return false;
    popApp = app;
    const hub = $('orbpophub'), box = $('orbpopmoons'), cl = $('orbpopc');
    hub.innerHTML = iconHTML(app) + '<span class="lb">' + esc(folderName(app.pkg) || labelOf(app)) + '</span>';
    hub.setAttribute('aria-label', labelOf(app) + ' 열기');
    hub.onclick = e => { e.stopPropagation(); closeOrbPop(); launch(app, { x: e.clientX, y: e.clientY }, { icon: true }); };
    box.innerHTML = '';
    const n = kids.length, R = n <= 3 ? 82 : 94;
    kids.forEach((a, i) => {
      const b = document.createElement('button');
      b.type = 'button'; b.className = 'moon'; b.dataset.pkg = a.pkg;
      const ang = (-90 + i * 360 / n) * Math.PI / 180;
      b.style.left = Math.round(Math.cos(ang) * R) + 'px';
      b.style.top = Math.round(Math.sin(ang) * R) + 'px';
      b.style.animationDelay = (50 + i * 45) + 'ms';
      b.setAttribute('aria-label', labelOf(a) + ' 열기');
      b.innerHTML = iconHTML(a) + '<span>' + esc(labelOf(a)) + '</span>';
      b.onclick = e => { e.stopPropagation(); closeOrbPop(); launch(a, { x: e.clientX, y: e.clientY }, { icon: true }); };
      box.appendChild(b);
    });
    // 화면 밖으로 나가지 않게 자리를 잡아요
    const padX = 106, padTop = 120, padBot = 138;
    cl.style.left = Math.round(Math.max(padX, Math.min(window.innerWidth - padX, cx))) + 'px';
    cl.style.top = Math.round(Math.max(padTop, Math.min(window.innerHeight - padBot, cy))) + 'px';
    $('orbpop').classList.remove('hidden');
    try { if (window.Native && Native.haptic) Native.haptic(1); } catch (e) { }
    return true;
  }
  function closeOrbPop() {
    popApp = null;
    const p = $('orbpop'); if (p) p.classList.add('hidden');
  }

  /* ── 📌 하단 독 앱 바꾸기 시트 ── */
  function bindDockPick() {
    const box = $('dockpick'); if (!box) return;
    box.addEventListener('click', e => {
      if (!e.target.dataset.close) return;
      if (Date.now() - dockOpenAt < 260) return;   // 방금 연 손가락에 바로 닫히지 않게
      closeDockPick();
    });
    $('dockdone').onclick = closeDockPick;
    const addB = $('dockadd');
    if (addB) addB.onclick = () => {
      if (dockPicks().length >= DOCK_MAX) return toast('독은 최대 9개까지예요');
      dockAdd = true; dockOpenAt = Date.now(); renderDockPick();
      const t = $('docktip'); if (t) t.textContent = '고른 앱이 독 뒤에 한 칸씩 더해져요 — 넣는 만큼 칸이 늘고 아이콘은 저절로 작아져요 (최대 9개).';
    };
    const delB = $('dockdel');
    if (delB) delB.onclick = () => {
      if (dockAdd) { dockAdd = false; renderDockPick(); return; }
      const r = removeDock(dockSlot);
      if (r === 'min') return toast('독에는 앱이 최소 1개는 있어야 해요');
      if (r === 'ok') toast('이 자리를 뺐어요 (' + dockPicks().length + '/' + DOCK_MAX + ')');
      closeDockPick();
    };
    $('dockauto').onclick = () => {
      S.dockPin = []; store.set(K.dock, S.dockPin); dockAdd = false; renderDock(); closeDockPick();
      toast('하단 독을 기본값으로 돌렸어요');
    };
    const pick2 = $('dockpick2');
    if (pick2) pick2.onclick = () => { $('sheet').classList.add('hidden'); openDockPick(dockPicks().length, true); };
  }

  function bindPick() {
    const open = $('orbpick'); if (open) open.onclick = openPick;
    const ebtn = $('orbedit'); if (ebtn) ebtn.onclick = openPick;
    $('pick').addEventListener('click', e => { if (e.target.dataset.close) closePick(); });
    $('pickdone').onclick = closePick;
    $('pickreset').onclick = () => { setOrbPicks(defaultOrb()); renderPick(); toast('궤도를 기본 9개로 되돌렸어요'); };
    const sat = $('sat');
    if (sat) {
      sat.addEventListener('click', e => { if (e.target.dataset.close) closeSat(); });
      $('satdone').onclick = closeSat;
      $('satclear').onclick = () => {
        if (!satParent) return;
        delete S.sats[satParent.pkg]; saveSats(); renderSatPick(); buildOrbit();
        toast('이 행성의 위성을 모두 뺐어요');
      };
      const lbl = $('satlbl');
      if (lbl) lbl.addEventListener('input', () => {
        if (!satParent) return;
        setFolderName(satParent.pkg, lbl.value);
        const sn = $('satname'); if (sn) sn.textContent = folderName(satParent.pkg) || labelOf(satParent);
      });
      const auto = (closeAfter) => {
        const n = autoGroup();
        if (n) toast('같은 분류 앱을 ' + n + '개 행성에 모았어요');
        if (closeAfter) closeSat(); else renderSatPick();
      };
      if ($('pickauto')) $('pickauto').onclick = () => { auto(false); renderPick(); };
      if ($('satauto')) $('satauto').onclick = () => auto(true);
    }
    const pop = $('orbpop');
    if (pop) pop.addEventListener('click', e => { if (e.target.dataset.close) closeOrbPop(); });
  }

  /* ── 앱 열기 · 안쪽 화면 ──
     🪐 이 앱에는 대화창(index.html)이 없어요. 구름 대화는 설치된 구름 앱(com.seacat.clover)을
     불러서 열어요 — 두 앱은 패키지가 달라 나란히 설치되고, 서로 넘겨 주기만 해요. */
  const CLOVER = 'com.seacat.clover';
  const SWORD_URL = 'https://aa7230-max.github.io/Sward_world/';   // ⚔️ 소드 월드(따로 배포)
  function openClover(open, ask) {
    tellLauncherAlive(false, true);           // 폰에 '런처를 떠난다'고 먼저 알려 둬요
    if (L && L.openClover) {
      return L.openClover({ open: open || 'chat', ask: ask || '' })
        .then(r => { if (r && r.clip) toast('☁️ 구름을 열었어요 · 물어볼 말은 복사해 뒀어요'); })
        .catch(() => toast('구름 앱(com.seacat.clover)이 설치되어 있지 않아요'));
    }
    toast('폰 앱에서 구름을 열 수 있어요');
    return Promise.resolve();
  }
  /* ☁️ 구름 대화를 여는 유일한 길 — '구름' 앱 아이콘을 한 번 정확히 탭했을 때만 불러요.
     askGrum()으로 밀려 둔 물음이 있으면 그 말과 함께 구름 앱으로 넘겨요. */
  let chatAt = 0;
  function openChat() {
    if (tapBlocked()) return;                 // 원·끌기·길게 누르기 뒤에는 열지 않아요
    const now = Date.now();
    if (now - chatAt < 1200) return;          // 연타·더블탭으로 두 번 열리지 않게
    chatAt = now;
    let q = '';
    try { q = sessionStorage.getItem('holo.ask.pending') || ''; sessionStorage.removeItem('holo.ask.pending'); } catch (e) { }
    return openClover('chat', q);
  }
  function goApp(what) {
    if (!what || what === 'chat') { askGrum(''); return; }   // 대화는 아이콘으로만
    if (what === 'note') return openClover('note');          // 📝 노트 스페이스는 구름 앱 안 화면
    if (what === 'magic' || what === 'sword') {              // ⚔️ 소드 월드는 따로 배포되는 판
      if (L && L.openUrl) { L.openUrl({ url: SWORD_URL }).catch(() => toast('소드 월드를 열지 못했어요')); return; }
      try { window.open(SWORD_URL, '_blank'); } catch (e) { toast('주소: ' + SWORD_URL); }
      return;
    }
    openClover(what);
  }
  let launchAt = 0;
  async function launch(a, at, opt) {
    if (!a) return;
    if (opt && opt.icon && tapBlocked()) return;   // 그리기·끌기 뒤 헛클릭으로 앱(구름 포함)이 열리지 않게
    const now = Date.now();
    if (now - launchAt < 400) return;          // 꾹 누른 손가락이 두 번 눌러도 한 번만 열어요
    launchAt = now;
    setTimeout(() => { launchAt = 0; }, 450);  // 무슨 일이 있어도 0.45초 뒤엔 풀려요
    // 🕳 웜홀: 누른 자리에서 시안·보라 파동이 쫙 퍼지며 빨려 들어가는 연출 (실행은 그대로 바로)
    try {
      let x = at && at.x, y = at && at.y;
      if (x == null) { x = window.innerWidth / 2; y = window.innerHeight * 0.62; }
      PHY.wormhole(x, y);
    } catch (e) { }
    bumpUse(a.pkg); rememberRecent(a.pkg);
    renderDock(); renderAsideTop();   // 자주 쓰는 순서가 바뀌어요
    if (a.built) {
      if (a.built === 'ring') return openRing();
      // ☁️ 구름 대화: 아이콘을 직접 탭한 경우에만 — 말·링·메뉴·위젯 같은 다른 길은 대화를 열지 않아요
      if (a.built === 'chat') { if (opt && opt.icon) return openChat(); return askGrum(''); }
      return goApp(a.built === 'sword' ? 'magic' : 'note');
    }
    if (L && L.launchApp) {
      try { await L.launchApp({ pkg: a.pkg, act: a.act || '' }); toast(labelOf(a) + ' 열었어요'); return; }
      catch (e) {
        const code = String((e && (e.code || e.message)) || '');
        if (a.sc && code.indexOf('not_default_home') >= 0) { toast('바로가기는 구름 홈이 기본 홈 앱일 때 열려요'); return; }
        toast(labelOf(a) + '을(를) 열지 못했어요'); return;
      }
    }
    toast('미리보기예요 · 폰 앱에서는 ' + labelOf(a) + '이(가) 열려요');
  }

  /* ── 말로 시키기 ── */
  let hearing = false;
  function setMic(on) { S.listening = !!on; const b = $('mic'); if (b) b.classList.toggle('live', !!on); const vc = $('voicecard'); if (vc) vc.classList.toggle('listening', !!on); }
  async function hearOnce() {
    if (window.Native && window.Native.isApp && window.Native.listenOnce) { try { return String(await window.Native.listenOnce() || '').trim(); } catch (e) { return ''; } }
    const R = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!R) return '';
    return new Promise(res => {
      try {
        const r = new R(); r.lang = 'ko-KR'; r.interimResults = false; r.continuous = false;
        r.onresult = ev => res(String([...ev.results].map(x => x[0].transcript).join(' ')).trim());
        r.onerror = () => res(''); r.onend = () => res(''); r.start();
        setTimeout(() => { try { r.stop(); } catch (e) { } }, 12000);
      } catch (e) { res(''); }
    });
  }
  async function voice() {
    if (hearing) return;
    hearing = true; setMic(true); toast('듣고 있어요… 말해 주세요', 6000); aurora(5200);
    const t = await hearOnce();
    hearing = false; setMic(false);
    if (!t) { toast('잘 못 들었어요. 다시 눌러 주세요'); return; }
    toast('“' + t + '”', 1600);
    handle(t);
  }
  /* 말로 부른 앱 이름에서 군더더기를 벌거요 (앱·어플·을/를·좀·한번…) */
  function cleanAppName(name) {
    let t = String(name || '').trim();
    for (let i = 0; i < 3; i++) {
      // ⚠ '이/가/은/는' 같은 한 글자 조사는 떼지 않아요 — '제미나이'·'카카오톡이'처럼 앱 이름 끝과 겹칠 수 있어요
      const n = t.replace(/\s*(앱|어플|좀|한번|한\s*번|빨리|지금|다시|을|를)$/, '').trim();
      if (n === t || !n) break;
      t = n;
    }
    return t;
  }
  function resolveApp(name) {
    const raw = norm(cleanAppName(name)).replace(/(앱|어플)$/, '');
    if (!raw) return null;
    const al = ALIAS[raw];
    if (al) for (const p of al) { const a = appOf(p); if (a) return a; }
    const list = S.apps.concat(BUILT);
    // 1) 라벨이 똑같아요
    let hit = list.find(a => norm(a.label) === raw);
    if (hit) return hit;
    /* 2) 한글↔영문 별칭 사전 · 한글 발음 · 옛 별칭표(ALIAS_LABEL)를 모두 견줘요.
       (클로드→Claude, 스포티파이→Spotify, 캔바→Canva, 티머니→Tmoney …) */
    const old = ALIAS_LABEL[raw];
    let best = null, bestS = 0;
    for (const a of list) {
      let v = appScore(a, raw);
      if (old) for (const h of old) { const w = labelScore(norm(a.label), norm(h)); if (w > v) v = w; }
      if (v > bestS) { bestS = v; best = a; }
    }
    // 말로 시킬 때는 오인을 막게 점수가 꽤 높아야 해요(발음만 비슷한 엉뚱한 앱은 걸러요)
    if (best && bestS >= 40) return best;
    // 3) 앞부분·중간 부분 일치 (마지막 안전망)
    if (raw.length >= 2) hit = list.find(a => norm(a.label).startsWith(raw)) || list.find(a => norm(a.label).includes(raw));
    return hit || null;
  }
  /* 앱을 못 찾았을 때: 구름 대화로 넘기지 않고 이름만 알려 주고 앱 목록에서 찾아 줘요 */
  function appNotFound(name) {
    const nm = String(cleanAppName(name) || '').trim();
    toast((nm ? '‘' + nm + '’ ' : '') + '앱을 찾지 못했어요');
    S.q = nm; S.cat = '';
    const q2 = $('q2'); if (q2) q2.value = nm;
    showView('drawer');
    renderCats(); renderAll();
  }
  const SEARCH_SITES = [
    [/^(유튜브|youtube)$/, 'youtube', '유튜브'], [/^(네이버)$/, 'naver', '네이버'], [/^(다음|카카오)$/, 'daum', '다음'],
    [/^(플레이스토어|스토어|앱스토어)$/, 'store', '플레이 스토어'], [/^(지도|네이버지도|카카오맵)$/, 'map', '지도']
  ];
  function handle(text) {
    const s = String(text || '').trim().replace(/[.!?~]+$/g, '').replace(/^(구름아|구름|야)[,\s]+/, '').trim();
    const c = s.toLowerCase().replace(/\s+/g, '');
    if (!c) return;
    // 1) 시간·날씨는 바로 답해요 (서버를 안 부르고 즉답)
    if (/^(지금)?(몇시|시간)(야|이야|지|알려줘)?$/.test(c)) { const d = new Date(); return say('지금은 ' + clockText(d) + '이야.'); }
    if (/^(오늘)?(며칠|무슨요일|날짜)(이야|이지|야)?$/.test(c)) { const d = new Date(); return say('오늘은 ' + dateText(d) + '이야.'); }
    if (/^(오늘|지금)?(날씨|기온)(어때|알려줘|뭐야)?$/.test(c)) return say(S.weather ? ('지금 ' + (S.weather.place || '') + ' 날씨는 ' + S.weather.label + ' ' + Math.round(S.weather.temp) + '도야.') : '아직 날씨를 못 받았어. 잠시 뒤에 다시 물어봐 줘.');

    // 2) “유튜브에서 ○○ 검색해 줘”
    let m = s.match(/^(.+?)(?:에서|으로)\s*(.+?)\s*(?:검색해\s*줘|검색해|검색|찾아\s*줘|찾아|틀어\s*줘|틀어)$/);
    if (m) {
      const site = norm(m[1]), term = m[2].replace(/(을|를)$/, '').trim();
      const hit = SEARCH_SITES.find(x => x[0].test(site));
      if (hit && term) { doSearch(term, hit[1], hit[2]); return; }
      if (term) { doSearch(term, 'web', m[1] + '에서'); return; }
    }
    // 3) “○○ 검색해 줘”
    m = s.match(/^(.+?)\s*(?:검색해\s*줘|검색해|검색|찾아\s*줘|찾아)$/);
    if (m) { const term = m[1].replace(/(을|를)$/, '').trim(); if (term) { doSearch(term, 'web', '웹에서'); return; } }
    // 3-1) “검색 ○○” — 앞에 '검색'만 붙여도 바로 구글에서 찾아요
    m = s.match(/^검색\s*[:\-]?\s*(.+)$/);
    if (m) { const term = m[1].replace(/(을|를)$/, '').trim(); if (term) { doSearch(term, 'web', ''); return; } }
    // 4) “○○ 켜 줘 / 열어 줘” — 말로 대답하지 않고 조용히 바로 열어요 (TTS 소리가 앱을 가리지 않게)
    m = s.match(/^(.+?)\s*(?:켜\s*줘|켜|열어\s*줘|열어|실행해\s*줘|실행해|실행|띄워\s*줘|띄워|틀어\s*줘|틀어|오픈해\s*줘|오픈|시작해\s*줘|시작)$/);
    if (m) {
      const name = cleanAppName(m[1]) || String(m[1]).trim();
      const a = resolveApp(name);
      if (a) { silentLaunch(a); return; }
      // ⚠ 앱 실행을 부탁했는데 그 앱이 없으면, 구름 대화창을 열지 않고 이름만 알려 줘요
      return appNotFound(name);
    }
    // 5) 앱 이름만 말해도 (예: “유튜브”) — 시스템에서 그 앱을 바로 열어요
    const a = resolveApp(s);
    if (a) { silentLaunch(a); return; }
    // 6) 그 밖의 말은 구글에서 바로 찾아요 (구름 앱으로 넘기지 않아요 — 상단 검색은 검색·앱 실행만 해요)
    return doSearch(s, 'web', '');
  }
  /* ✋ 태양계 가운데 구름펫 얼굴 = 손 시뮬레이션 켜기/끄기 (말 걸기는 위 검색칸 🎙로) */
  async function handToggle() {
    if (!OV || !OV.handSwipe) return toast('앱 밖 손 조작은 새 구름 앱(APK)에서 돼요');
    try {
      const st = await OV.handState();
      if (st && st.on) { await OV.handSwipe({ on: false }); toast('✋ 손 시뮬레이션을 껐어요'); aurora(1600); return; }
      const r = await OV.handSwipe({ on: true });
      if (r && r.ok) { toast(r.recovered ? '✋ 접근성 연결을 다시 잡았어요 — 손 시뮬레이션을 켰어요' : '✋ 손 시뮬레이션을 켰어요 — 손을 카메라에 비춰 보세요', 2600); aurora(2600); return; }
      // ♿ (v1.0.18) 덮어 설치 뒤: 설정은 켜졌는데 연결만 끊긴 상태를 따로 안내해요
      if (r && r.why === 'accessibility_stale') { toast(r.message || '업데이트로 접근성 연결이 잠깐 끊겼어요 — 접근성에서 구름 홈을 껐다 켜 주세요', 5200); return; }
      toast(r && r.why === 'accessibility' ? '접근성에서 “구름이 대신 눌러 주기”를 켜 주세요'
        : r && r.why === 'camera' ? '카메라 권한을 허용하고 다시 눌러 주세요'
          : '“다른 앱 위에 표시”를 허용해 주세요');
    } catch (e) { toast('손 시뮬레이션을 바꾸지 못했어요'); }
  }

  /* 음성으로 앱을 열 때는 말하지 않고 바로 — “카카오톡 열었어요” 같은 TTS가 앱 전환을 가리지 않게 */
  function silentLaunch(a) {
    try { if (window.Native && Native.stopSpeaking) Native.stopSpeaking(); } catch (e) { }
    try { if ('speechSynthesis' in window && speechSynthesis.cancel) speechSynthesis.cancel(); } catch (e) { }
    launch(a);
  }
  async function expandNotifications() {
    if (L) {
      try { await L.expandNotifications(); return; } catch (e) { }
    }
    toast('알림은 폰 화면 맨 위에서 아래로 쓸어내리면 열려요');
    try { if (window.Native && Native.haptic) Native.haptic(1); } catch (e) { }
  }
  function doSearch(term, where, who) {
    // 🔎 말로 읽지 않고 바로 열어요: 구글(또는 고른 사이트)이 브라우저·그 앱으로 바로 켜져요
    toast('🔎 ' + (who ? who + ' ' : '') + '“' + term + '” 검색');
    if (L && L.search) { L.search({ q: term, where }).catch(() => toast('검색 화면을 열지 못했어요')); return; }
    const u = where === 'youtube' ? 'https://www.youtube.com/results?search_query=' + encodeURIComponent(term)
      : where === 'naver' ? 'https://m.search.naver.com/search.naver?query=' + encodeURIComponent(term)
        : 'https://www.google.com/search?q=' + encodeURIComponent(term);
    try { window.open(u, '_blank'); } catch (e) { toast('검색 주소: ' + u); }
  }
  function askGrum(t) {
    const q = String(t || '').trim();
    // ⚠ 여기서 대화창으로 넘어가면 '여러 번 클릭'에 대화창이 튀어나와요 — 대신 물음을 담아 두고
    //    독의 「구름」 아이콘을 반짝여, 아이콘을 눌러 대화를 열 때 그 말로 이어지게 해요.
    try { if (q) sessionStorage.setItem('holo.ask.pending', q); } catch (e) { }   // 빈 안내는 담아 둔 물음을 지우지 않아요
    const lit = pulseChatIcon();
    toast(q ? '☁️ ' + (lit ? '아래 「구름」 아이콘을 누르면 구름 앱에서 바로 물어볼게요' : '「구름」 아이콘을 누르면 구름 앱에서 물어볼 수 있어요') + ' · “' + q + '”'
      : '☁️ 구름 대화는 「구름」 아이콘을 눌렀을 때만 열려요', q ? 3600 : 3000);
  }
  /* 독의 「구름」 아이콘을 잠깐 반짝여 '여기로 들어와' 하고 알려 줘요 */
  let chatPulseT = 0;
  function pulseChatIcon() {
    const b = document.querySelector('#dock .app[data-pkg="grum://chat"]');
    if (!b) return false;
    b.classList.remove('askpulse');
    void b.offsetWidth;
    b.classList.add('askpulse');
    clearTimeout(chatPulseT);
    chatPulseT = setTimeout(() => { try { b.classList.remove('askpulse'); } catch (e) { } }, 2600);
    return true;
  }

  /* ── 누르는 맛: 손끝에서 번지는 리플 + 가벼운 햅틱 (모든 버튼 공통) ── */
  function rippleAt(el, x, y) {
    try {
      const r = el.getBoundingClientRect();
      if (!r.width || !r.height) return;
      const cs = getComputedStyle(el), roomy = !el.classList.contains('app') && !el.classList.contains('pa');
      if (cs.position === 'static') el.style.position = 'relative';
      if (roomy && cs.overflow !== 'hidden') el.style.overflow = 'hidden';
      const d = roomy ? Math.max(r.width, r.height) * 1.55 : Math.min(r.width, r.height) * 1.05;
      const sp = document.createElement('span');
      sp.className = 'rip';
      sp.style.width = sp.style.height = d + 'px';
      sp.style.left = (x - r.left) + 'px';
      sp.style.top = (y - r.top) + 'px';
      el.appendChild(sp);
      setTimeout(() => { try { sp.remove(); } catch (e) { } }, 620);
    } catch (e) { }
  }
  function bindTaps() {
    // 그림을 끌면 브라우저가 제 사진 끌기를 시작해 포인터를 가로채요 — 우리 끌기만 쓰게 막아요
    document.addEventListener('dragstart', e => { if (e.target && e.target.closest && e.target.closest('.app, #ghost')) e.preventDefault(); }, true);
    document.addEventListener('pointerdown', e => {
      const el = e.target.closest && e.target.closest('button, .app');
      if (!el || el.disabled) return;
      rippleAt(el, e.clientX, e.clientY);
      try { if (navigator.vibrate) navigator.vibrate(8); } catch (err) { }
    }, { passive: true });
  }

  /* ── 커맨드 링 ── */
  function openRing() { $('ring').classList.remove('hidden'); try { if (window.Native && Native.haptic) Native.haptic(1); } catch (e) { } }
  function closeRing() { $('ring').classList.add('hidden'); }
  async function ringAct(act) {
    closeRing();
    if (act === 'voice') return voice();
    if (act === 'search') { backHome(); $('q').focus(); return; }
    if (act === 'sword') return goApp('magic');
    if (act === 'note') return goApp('note');
    if (act === 'chat') return askGrum('');   // 대화는 「구름」 아이콘으로만
    if (act === 'hand') {
      if (!OV) return toast('폰 앱에서 손 제스처를 켤 수 있어요');
      try {
        const st = await OV.handState();
        if (st.on) { await OV.handSwipe({ on: false }); return toast('손 제스처를 껐어요'); }
        const r = await OV.handSwipe({ on: true });
        if (r && r.ok) return toast('손 제스처를 켰어요 ✋');
        if (r && r.why === 'accessibility_stale') return toast(r.message || '업데이트로 접근성 연결이 잠깐 끊겼어요 — 접근성에서 구름 홈을 껐다 켜 주세요', 5200);
        toast(r && r.why === 'accessibility' ? '접근성 설정에서 구름을 켜 주세요' : (r && r.why === 'camera' ? '카메라 권한을 허용해 주세요' : '다른 앱 위에 표시를 허용해 주세요'));
      } catch (e) { toast('손 제스처를 바꾸지 못했어요'); }
    }
  }

  /* ── 화면 전환 (홈 ↔ 서랍) ── */
  /* 검색어·분류를 확실히 비워요 (서랍을 닫거나 태양계로 돌아올 때) */
  function clearSearchState() {
    S.q = ''; S.cat = '';
    gridDirty = true;
    try { const q = $('q'); if (q) q.value = ''; } catch (e) { }
    try { const q2 = $('q2'); if (q2) q2.value = ''; } catch (e) { }
    try { renderCats(); } catch (e) { }
    try { if (S.view === 'drawer') renderAll(); } catch (e) { }
    try { buildOrbit(); } catch (e) { }
  }
  /* ── 서랍 슬라이딩 엔진 (v1.0.9) ─────────────────────────────
     무게감은 '질량'에서 와요: 손가락을 따라올 때는 1:1로 붙어 있다가
     손을 떼면 --ease-heavy 곡선으로 길게 감속하며 안착해요.
     ⚠ transform·opacity 만 씁니다 — filter·backdrop-filter·width/left/top 은 안 써요 (60fps). */
  const DRW = { p: 0, peeking: false, timer: 0, raf: 0, want: 0 };
  const DRW_MS = 440;
  let gridDirty = true;                       // 서랍 목록을 다시 그려야 하나 (열 때만)
  function drwLayers(on) {
    const dr = $('drawer'), home = $('home'), dim = $('dim');
    if (dr) dr.classList.toggle('moving', !!on);
    if (home) home.classList.toggle('moving', !!on);
    if (dim) dim.classList.toggle('moving', !!on);
  }
  function drwHold(on) {                      // 손가락이 직접 끄는 동안은 트랜지션 없음
    const dr = $('drawer'), home = $('home'), dim = $('dim');
    if (dr) dr.classList.toggle('dragging', !!on);
    if (home) home.classList.toggle('dragging', !!on);
    if (dim) dim.classList.toggle('dragging', !!on);
  }
  /* p: 0 = 완전히 내려간 서랍, 1 = 다 올라온 서랍 */
  function drwPaint(p) {
    const dr = $('drawer'), home = $('home'), dim = $('dim');
    p = Math.max(0, Math.min(1, p || 0));
    DRW.p = p;
    if (dr) dr.style.transform = 'translate3d(0,' + ((1 - p) * 100).toFixed(2) + '%,0)';
    // 홈은 아주 살짝 뒤로 물러나요 (0.04 = 4%만 — 은은하게)
    if (home) home.style.transform = p > 0.002 ? 'scale(' + (1 - 0.04 * p).toFixed(4) + ') translate3d(0,' + (-7 * p).toFixed(1) + 'px,0)' : '';
    if (dim) dim.style.opacity = (p * 0.55).toFixed(3);
  }
  function drwPaintSoon(p) {                  // 손가락 추종: 프레임에 한 번만 써요
    DRW.want = p;
    if (!DRW.raf) DRW.raf = requestAnimationFrame(() => { DRW.raf = 0; drwPaint(DRW.want); });
  }
  function drwCancelFrame() {
    if (DRW.raf) { cancelAnimationFrame(DRW.raf); DRW.raf = 0; }
  }
  /* 지금 화면에 보이는 서랍 위치(0~1) — 도중에 방향을 바꿔도 튀지 않게 */
  function drwProgress() {
    const dr = $('drawer');
    if (!dr || dr.classList.contains('away')) return 0;
    try {
      const m = new DOMMatrixReadOnly(getComputedStyle(dr).transform);
      const h = window.innerHeight || 1;
      return Math.max(0, Math.min(1, 1 - (m.m42 || 0) / h));
    } catch (e) { return DRW.p; }
  }
  /* p0 에서 출발해 to 까지 --ease-heavy 로 감속해요 (첫 프레임은 트랜지션 없이 자리만 잡아요) */
  function drwGlide(p0, to) {
    drwHold(true); drwPaint(p0);
    requestAnimationFrame(() => { drwHold(false); drwPaint(to); });
  }
  function drwDrag(p) {                       // 끌기 시작: 서랍을 손가락 밑에 붙여요
    const dr = $('drawer'); if (!dr) return;
    drwCancelFrame();
    clearTimeout(DRW.timer);
    if ($('home')) $('home').classList.remove('away');
    dr.classList.remove('away');
    drwLayers(true); drwHold(true);
    drwPaint(p || 0);
  }
  function drwOpen() {                        // 다 올려요
    const dr = $('drawer'), home = $('home'); if (!dr) return;
    clearTimeout(DRW.timer);
    drwCancelFrame();
    if (home) home.classList.remove('away');
    dr.classList.remove('away');
    drwLayers(true);
    drwGlide(drwProgress(), 1);
    DRW.timer = setTimeout(drwSettledOpen, DRW_MS + 70);
  }
  function drwSettledOpen() {                 // 다 열린 뒤: 홈은 화면 밑으로 내려 그리기 비용을 아껴요
    if (S.view !== 'drawer') return;
    const dr = $('drawer'), home = $('home'), dim = $('dim');
    drwLayers(false);
    if (home) { home.classList.add('away'); home.style.transform = ''; }
    if (dim) dim.style.opacity = '0';
    if (dr) dr.style.transform = 'translate3d(0,0,0)';
    DRW.p = 1;
  }
  function drwClose(ms) {                     // 내려요 (감속하며 안착)
    const dr = $('drawer'), home = $('home'), dim = $('dim'); if (!dr) return;
    if (dr.classList.contains('away')) { DRW.p = 0; return; }
    clearTimeout(DRW.timer);
    drwCancelFrame();
    if (home) home.classList.remove('away');
    drwLayers(true);
    drwGlide(drwProgress(), 0);
    DRW.timer = setTimeout(() => {
      if (S.view === 'drawer') return;        // 닫는 사이 다시 열었으면 그대로 둬요
      dr.classList.add('away');
      if (dr.style) dr.style.transform = '';
      if (home) { home.classList.remove('away'); home.style.transform = ''; }
      if (dim) dim.style.opacity = '0';
      drwLayers(false);
      DRW.p = 0;
    }, (ms || DRW_MS) + 70);
  }
  function showView(v, opt) {
    const home = $('home'), dr = $('drawer');
    if (v === 'drawer' && LOCK.on) return;    // 🔒 화면 고정 중엔 서랍이 열리지 않아요
    S.view = v;
    if (v === 'home') clearSearchState();
    closeOrbPop();
    $('ringbtn').classList.toggle('hidden', v !== 'home');
    if (v === 'drawer') {
      // 목록을 먼저 채운 뒤 올려요 (빈 시트가 미끄러져 올라오지 않게)
      if (gridDirty) { renderAll(); gridDirty = false; }
      drwOpen();
      // 쓸어 올려 들어오면 서랍이 안착한 뒤 검색창에 커서가 가요 (애니메이션 중 키보드가 끼어들지 않게)
      if (opt && opt.focus) setTimeout(() => { if (S.view === 'drawer') { try { $('q2').focus({ preventScroll: true }); } catch (e) { } } }, DRW_MS + 40);
      else { try { $('q2').blur(); } catch (e) { } }
    } else {
      if (home) home.classList.remove('away');
      drwClose();
      $('q').blur();
    }
    // 📱 폰 위젯은 웹 화면 위에 따로 그려져요 — 서랍이 올라오는 동안 위젯이 서랍 위에 떠 보이지 않게 바로 내려요
    if (v === 'drawer') setTimeout(syncSysWidgets, 0);
    // 홈으로 돌아올 땐 미끄러지는 동안 위치가 어긋나지 않도록 자리가 잡힌 뒤(약 520ms) 한 번 더 맞춰요
    else { setTimeout(syncSysWidgets, 120); setTimeout(syncSysWidgets, 520); }
    try { history.replaceState({ holo: v }, ''); } catch (e) { }
  }
  function backHome() { showView('home'); }
  /* 폰의 뒤로가기: 열린 것부터 하나씩 닫고, 홈에서는 대화창으로 넘어가거나 앱을 끝내지 않아요 */
  function grumBack() {
    if (DR.on) { drCancel(); return true; }
    if (!$('folder').classList.contains('hidden')) { closeFolder(); return true; }
    if (popApp) { closeOrbPop(); return true; }
    if (!$('sat').classList.contains('hidden')) { closeSat(); return true; }
    if (!$('dockpick').classList.contains('hidden')) { closeDockPick(); return true; }
    if (!$('pick').classList.contains('hidden')) { closePick(); return true; }
    // 📅 그날 일정 시트도 뒤로가기·Esc 로 닫혀야 해요 (닫기 단추를 찾지 않아도)
    if (!$('calday').classList.contains('hidden')) { $('calday').classList.add('hidden'); return true; }
    if (!$('ring').classList.contains('hidden')) { closeRing(); return true; }
    if (!$('sheet').classList.contains('hidden')) { $('sheet').classList.add('hidden'); return true; }
    if (S.view === 'drawer') { showView('home'); return true; }
    if (P.i !== 0) { setPage(0); return true; }
    return true;   // 태양계 페이지에서는 아무것도 하지 않아요
  }
  window.grumBack = grumBack;
  function bindNav() {
    // 서랍: 아래로 밀면 홈으로
    let dy2 = 0;
    const dr = $('drawer');
    dr.addEventListener('pointerdown', e => { dy2 = e.clientY; });
    dr.addEventListener('pointerup', e => {
      if (e.target.closest('canvas, input, textarea, .app')) return;
      if (e.clientY - dy2 > 70) backHome();
    });
    // 키보드·휠(손 제스처 넘김도 여기로 들어와요)
    window.addEventListener('keydown', e => {
      if (e.key === 'Escape') {
        if (DR.on) { drCancel(); return; }
        grumBack();
        return;
      }
      if (LOCK.on) return;               // 🔒 화면 고정 중엔 키보드로도 화면이 안 넘어가요
      if (e.key === 'ArrowUp' && S.view === 'home') showView('drawer');
      if (e.key === 'ArrowDown' && S.view === 'drawer') backHome();
      if (e.key === 'ArrowLeft' && S.view === 'home') flip(-1);
      if (e.key === 'ArrowRight' && S.view === 'home') flip(1);
    });
    window.addEventListener('wheel', e => {
      if (S.view !== 'home' || DR.on || LOCK.on) return;
      // (v1.0.18) 좌우 휠 넘김은 없앴어요 — 손이 조금만 옆으로 흔들려도 페이지가 휙 넘어가던 원인이었어요.
      //   위로 굴리면 앱 서랍만 열려요 (페이지는 엄지+검지 잡아끌기·🖕 새끼 들기로만).
      if (e.deltaY < -26) showView('drawer');
    }, { passive: true });
    // 홈 버튼처럼 뒤로 가도 홈에 머물러요 (팝업이 열려 있으면 그것부터 닫아요)
    window.addEventListener('popstate', () => {
      grumBack();
      try { sessionStorage.setItem('holoReturn', '1'); } catch (e) { }   // 뒤로가기로 대화창이 열리지 않게 app.js와 약속
    try { history.pushState({ holo: 'home' }, ''); } catch (e) { }
    });
    // 폰 ↔ 펼친 화면으로 바뀌면 아이콘 크기·격자를 다시 맞춰요
    let wasWide = window.innerWidth >= 600;
    const W = () => {
      const sz = sizeKey();
      const changed = sz !== S.size;
      wasWide = window.innerWidth >= 600;
      if (changed) {
        saveLayout();                 // 지금 크기의 배치를 먼저 저장하고
        applySizeSlot(sz);            // 그 크기의 배치를 불러와요
        renderHome(); markSegs();
      } else applyHomeStyle();
      syncSysWidgets();
    };
    window.addEventListener('resize', W);
    setInterval(() => { if (hasSysWidget()) syncSysWidgets(); }, 800);
  }

  /* ── 시계 · 브리핑 · 날씨 ── */
  function pad(n) { return String(n).padStart(2, '0'); }
  function clockText(d) {
    if (S.time24) return pad(d.getHours()) + ':' + pad(d.getMinutes());
    let h = d.getHours(), ap = h < 12 ? '오전' : '오후'; h = h % 12 || 12;
    return ap + ' ' + h + ':' + pad(d.getMinutes());
  }
  function dateText(d) {
    const wk = ['일', '월', '화', '수', '목', '금', '토'][d.getDay()];
    return (d.getMonth() + 1) + '월 ' + d.getDate() + '일 ' + wk + '요일';
  }
  function greet(d) {
    const h = d.getHours();
    return h < 5 ? '늦은 밤이야' : h < 11 ? '좋은 아침이야' : h < 17 ? '좋은 오후야' : h < 22 ? '좋은 저녁이야' : '늦은 밤이야';
  }
  let battery = null;
  function tickClock() {
    const d = new Date();
    // 큰 디지털 시계는 상태바와 겹쳐서 걷어냈어요 — 작은 날짜만 남깁니다
    const dt = $('date'); if (dt) dt.textContent = dateText(d);
    // 🛸 매시 정각(0~15초)에 행성 직렬 + 우주선이 한 번 (한 시간에 한 번만)
    try {
      const hk = d.getFullYear() + '-' + d.getMonth() + '-' + d.getDate() + ':' + d.getHours();
      if (d.getMinutes() === 0 && d.getSeconds() < 15 && PHY.hourKey !== hk) {
        PHY.hourKey = hk;
        PHY.align();
        PHY.shipPass();
      }
    } catch (e) { }
    // 상단은 이제 검색·날씨·설정 한 줄뿐이라 브리핑 띠를 쓰지 않아요 (인사·배터리·앱 수는 넣지 않아요)
  }
  async function initBattery() {
    try { const b = await navigator.getBattery(); const upd = () => { battery = Math.round(b.level * 100); tickClock(); }; upd(); b.addEventListener('levelchange', upd); } catch (e) { }
  }
  function wxKind(code) {
    if (code === 0) return ['☀️', '맑음']; if (code <= 2) return ['⛅', '구름 조금']; if (code === 3) return ['☁️', '흐림'];
    if (code <= 48) return ['🌫', '안개']; if (code <= 67) return ['🌧', '비']; if (code <= 77) return ['🌨', '눈'];
    if (code <= 82) return ['🌦', '소나기']; if (code <= 86) return ['🌨', '눈']; return ['⛈', '천둥'];
  }
  function idbGet(key) {
    return new Promise(res => {
      try {
        const rq = indexedDB.open('clover', 1);
        rq.onupgradeneeded = () => { try { rq.result.createObjectStore('kv'); } catch (e) { } };
        rq.onerror = () => res(null);
        rq.onsuccess = () => {
          try {
            const db = rq.result; if (!db.objectStoreNames.contains('kv')) return res(null);
            const tx = db.transaction('kv', 'readonly'), g = tx.objectStore('kv').get(key);
            g.onsuccess = () => res(g.result && g.result.v !== undefined ? g.result.v : g.result);
            g.onerror = () => res(null);
          } catch (e) { res(null); }
        };
      } catch (e) { res(null); }
    });
  }
  async function initWeather() {
    // 🌤 구름 홈은 구름 앱의 저장소(IndexedDB)를 볼 수 없어요. 폰의 마지막 위치를 네이티브에서 받아
    //    그 자리 날씨를 바로 물어봐요(위치를 거절하면 사는 곳 기준).
    const now = await idbGet('weatherNow');
    let w = null;
    if (L && L.weatherPlace) { try { w = await L.weatherPlace(); } catch (e) { } }
    if (!w || w.lat == null) w = await idbGet('weather');
    if (now && now.now && w && Date.now() - (now.at || 0) < 3 * 3600e3) { setWx(w.place, now.now); return; }
    if (!w || w.lat == null) return;
    try {
      const r = await fetch('https://api.open-meteo.com/v1/forecast?latitude=' + w.lat + '&longitude=' + w.lon + '&current=temperature_2m,weather_code&timezone=auto', { cache: 'no-store' });
      const j = await r.json(), c = j.current || {};
      setWx(w.place, { temp: c.temperature_2m, code: c.weather_code });
    } catch (e) { }
  }
  function setWx(place, now) {
    const [em, lb] = wxKind(Number(now.code) || 0);
    S.weather = { place: place || '', label: lb, temp: Number(now.temp) || 0 };
    const b = $('wx'); if (b) { b.querySelector('.em').textContent = em; b.querySelector('.tx').textContent = lb + ' ' + Math.round(S.weather.temp) + '°'; }
    tickClock();
    paintWidgets();
    if ($('wx')) $('wx').onclick = () => say(place ? place + ' 날씨는 ' + lb + ' ' + Math.round(S.weather.temp) + '도야.' : lb + ' ' + Math.round(S.weather.temp) + '도야.');
  }

  /* ═══════════ ✨ 별똥별 · ☄️ 작은 운석 ═══════════
     투명 캔버스 한 장(#fx, pointer-events:none)에 그려요 — 탭·스크롤·궤도 끌기를 전혀 가로막지 않아요.
     · 손가락이 지나간 자리를 따라 얇은 별똥별 꼬리가 반짝이며 사라져요
     · 작은 운석 4~6개가 천천히 떠다니고, 맞히면 충격 방향으로 튕겨 화면 가장자리에서 탄성 반사해요
     · 운석끼리 세게 부딪히면 불꽃이 터지고 둘 다 산산이 흩어져 사라져요 → 잠시 뒤 새 운석이 들어와요
     파티클은 풀에서 꺼내 쓰고 개수를 제한해 저사양에서도 가볍게(대부분 0.2ms/frame) 돌아요. */
  const fxRand = (a, b) => a + Math.random() * (b - a);
  function fxSeed(a) {
    return function () { a |= 0; a = a + 0x6D2B79F5 | 0; let t = Math.imul(a ^ a >>> 15, 1 | a); t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t; return ((t ^ t >>> 14) >>> 0) / 4294967296; };
  }
  /* 진짜 돌처럼: 불규칙한 각진 다각형 + 잔돌기 + 크레이터(위 왼쪽 그늘 · 아래 오른쪽 빛) + 균열 + 거친 알갱이 */
  function bakeRock(seed) {
    const N = 128, cv = document.createElement('canvas'); cv.width = cv.height = N;
    const g = cv.getContext('2d'), rnd = fxSeed(seed);
    const cx = N / 2, cy = N / 2, R = N * 0.43;
    const n = 8 + Math.floor(rnd() * 4);
    const pts = [];
    for (let i = 0; i < n; i++) {
      const a = (i / n) * Math.PI * 2 + (rnd() - 0.5) * 0.10;
      const r = R * (0.58 + 0.44 * rnd());
      pts.push([cx + Math.cos(a) * r, cy + Math.sin(a) * r]);
    }
    // 가장자리에 잔돌기를 넣은 둘레 (한 번만 만들어 두고 채우기·테두리에 같이 써요)
    const poly = [];
    for (let i = 0; i < n; i++) {
      const p = pts[i], q = pts[(i + 1) % n];
      poly.push([p[0], p[1]]);
      const t = 0.34 + rnd() * 0.3;
      poly.push([p[0] + (q[0] - p[0]) * t + (rnd() - 0.5) * R * 0.20, p[1] + (q[1] - p[1]) * t + (rnd() - 0.5) * R * 0.20]);
    }
    const path = () => { g.beginPath(); g.moveTo(poly[0][0], poly[0][1]); for (let i = 1; i < poly.length; i++) g.lineTo(poly[i][0], poly[i][1]); g.closePath(); };
    g.save();
    path();
    // 기본 바탕: 왼쪽 위에서 빛이 들어와요
    const base = g.createLinearGradient(cx - R, cy - R, cx + R * 0.9, cy + R);
    base.addColorStop(0, '#d9d3c8'); base.addColorStop(.30, '#a9a49a'); base.addColorStop(.62, '#736f68'); base.addColorStop(1, '#3a3835');
    g.fillStyle = base; g.fill();
    // 둥근 표면 음영 (입체감)
    const sh = g.createRadialGradient(cx - R * 0.46, cy - R * 0.52, R * 0.08, cx - R * 0.1, cy - R * 0.05, R * 1.45);
    sh.addColorStop(0, 'rgba(255,252,244,.34)'); sh.addColorStop(.42, 'rgba(255,255,255,0)'); sh.addColorStop(1, 'rgba(8,8,10,.62)');
    g.fillStyle = sh; g.fill();
    g.clip();
    // 크레이터 — 안쪽 위 왼쪽은 그늘, 안쪽 아래 오른쪽은 빛을 받아요
    const cr = 3 + Math.floor(rnd() * 3);
    for (let i = 0; i < cr; i++) {
      const a = rnd() * Math.PI * 2, d = R * (0.08 + rnd() * 0.46);
      const x = cx + Math.cos(a) * d, y = cy + Math.sin(a) * d;
      const r = R * (0.13 + rnd() * 0.16), ry = r * (0.72 + rnd() * 0.42);
      const cg = g.createRadialGradient(x - r * 0.3, y - ry * 0.35, r * 0.1, x, y, r);
      cg.addColorStop(0, 'rgba(14,15,18,.95)'); cg.addColorStop(.55, 'rgba(42,42,44,.85)'); cg.addColorStop(.92, 'rgba(150,145,135,.55)'); cg.addColorStop(1, 'rgba(190,186,175,.15)');
      g.fillStyle = cg; g.beginPath(); g.ellipse(x, y, r, ry, a, 0, 6.283); g.fill();
      // 안쪽 그늘 (빛 반대편 = 위 왼쪽)
      g.strokeStyle = 'rgba(10,10,12,.55)'; g.lineWidth = Math.max(1, r * 0.22);
      g.beginPath(); g.ellipse(x, y, r * 0.86, ry * 0.86, a, Math.PI * 1.03, Math.PI * 1.72); g.stroke();
      // 아래 오른쪽 밝은 테
      g.strokeStyle = 'rgba(255,250,238,.42)'; g.lineWidth = Math.max(1, r * 0.18);
      g.beginPath(); g.ellipse(x, y, r * 0.94, ry * 0.94, a, Math.PI * 0.06, Math.PI * 0.62); g.stroke();
    }
    // 균열
    const cracks = 1 + Math.floor(rnd() * 2);
    for (let i = 0; i < cracks; i++) {
      const a0 = rnd() * Math.PI * 2;
      let x = cx + Math.cos(a0) * R * 0.1, y = cy + Math.sin(a0) * R * 0.1;
      g.beginPath(); g.moveTo(x, y);
      const seg = 3 + Math.floor(rnd() * 3);
      for (let k = 0; k < seg; k++) {
        const a = a0 + (rnd() - 0.5) * 1.5;
        x += Math.cos(a) * R * (0.16 + rnd() * 0.18); y += Math.sin(a) * R * (0.16 + rnd() * 0.18);
        g.lineTo(x, y);
      }
      g.strokeStyle = 'rgba(12,12,14,.5)'; g.lineWidth = 1.2; g.stroke();
      g.strokeStyle = 'rgba(255,248,236,.16)'; g.lineWidth = .8; g.stroke();
    }
    // 거친 알갱이
    for (let i = 0; i < 190; i++) {
      const x = rnd() * N, y = rnd() * N;
      g.fillStyle = rnd() > .52 ? 'rgba(255,255,255,.09)' : 'rgba(0,0,0,.16)';
      g.fillRect(x, y, rnd() > .8 ? 2 : 1, 1);
    }
    // 아래 오른쪽 가장자리 그늘
    const sg = g.createRadialGradient(cx + R * 0.62, cy + R * 0.66, R * 0.1, cx + R * 0.24, cy + R * 0.3, R * 1.5);
    sg.addColorStop(0, 'rgba(0,0,0,.5)'); sg.addColorStop(1, 'rgba(0,0,0,0)');
    g.fillStyle = sg; g.fillRect(0, 0, N, N);
    g.restore();
    // 왼쪽 위 빛 테두리 (윤곽이 또렷하게)
    path();
    const rl = g.createLinearGradient(cx - R, cy - R, cx + R, cy + R);
    rl.addColorStop(0, 'rgba(255,252,246,.78)'); rl.addColorStop(.4, 'rgba(230,232,236,.22)'); rl.addColorStop(1, 'rgba(140,140,140,.06)');
    g.strokeStyle = rl; g.lineWidth = 1.5; g.stroke();
    return cv;
  }

  /* 🪐 떠다니는 작은 행성: 구름 띠·극지방 그늘·크레이터를 가진 구슬 (한 번만 그려 두고 돌려 써요) */
  function bakePlanet(seed, tone) {
    const N = 128, cv = document.createElement('canvas'); cv.width = cv.height = N;
    const g = cv.getContext('2d'), rnd = fxSeed(seed);
    const cx = N / 2, cy = N / 2, R = N * 0.44;
    const tones = [
      ['#b8f2ea', '#3f8fa8', '#0e2a3c'],
      ['#ffe6b0', '#c9883c', '#39200f'],
      ['#ddd2ff', '#8b73c8', '#221838']
    ][tone % 3];
    const base = g.createLinearGradient(cx - R, cy - R, cx + R * .9, cy + R);
    base.addColorStop(0, tones[0]); base.addColorStop(.45, tones[1]); base.addColorStop(1, tones[2]);
    g.fillStyle = base; g.beginPath(); g.arc(cx, cy, R, 0, 6.283); g.fill();
    g.save(); g.beginPath(); g.arc(cx, cy, R, 0, 6.283); g.clip();
    // 가로 구름 띠 (행성마다 다르게)
    const bands = 3 + Math.floor(rnd() * 3);
    for (let i = 0; i < bands; i++) {
      const y = cy - R + R * 2 * (i + .5) / bands + (rnd() - .5) * R * .18;
      const h = R * (.09 + rnd() * .13);
      g.fillStyle = 'rgba(255,255,255,' + (.05 + rnd() * .09).toFixed(3) + ')';
      g.beginPath(); g.ellipse(cx, y, R * 1.05, h, 0, 0, 6.283); g.fill();
      g.fillStyle = 'rgba(6,10,16,' + (.05 + rnd() * .07).toFixed(3) + ')';
      g.beginPath(); g.ellipse(cx, y + h * 1.15, R * 1.02, h * .7, 0, 0, 6.283); g.fill();
    }
    // 크레이터
    const cr = 2 + Math.floor(rnd() * 3);
    for (let i = 0; i < cr; i++) {
      const a = rnd() * 6.2832, d = R * (.12 + rnd() * .5);
      const x = cx + Math.cos(a) * d, y = cy + Math.sin(a) * d, r = R * (.09 + rnd() * .12);
      const cg = g.createRadialGradient(x - r * .3, y - r * .35, r * .1, x, y, r);
      cg.addColorStop(0, 'rgba(10,16,24,.55)'); cg.addColorStop(.8, 'rgba(16,24,34,.28)'); cg.addColorStop(1, 'rgba(255,255,255,.10)');
      g.fillStyle = cg; g.beginPath(); g.arc(x, y, r, 0, 6.283); g.fill();
    }
    // 극지방 그늘 (위·아래 끝을 살짝 어둡게)
    const pole = g.createLinearGradient(0, cy - R, 0, cy + R);
    pole.addColorStop(0, 'rgba(4,10,18,.42)'); pole.addColorStop(.28, 'rgba(4,10,18,0)');
    pole.addColorStop(.72, 'rgba(4,10,18,0)'); pole.addColorStop(1, 'rgba(4,10,18,.46)');
    g.fillStyle = pole; g.fillRect(cx - R, cy - R, R * 2, R * 2);
    // 왼쪽 위 빛 · 오른쪽 아래 그림자
    const sh = g.createRadialGradient(cx - R * .44, cy - R * .5, R * .06, cx - R * .05, cy - R * .02, R * 1.5);
    sh.addColorStop(0, 'rgba(255,255,255,.42)'); sh.addColorStop(.4, 'rgba(255,255,255,0)'); sh.addColorStop(1, 'rgba(2,6,12,.66)');
    g.fillStyle = sh; g.fillRect(cx - R, cy - R, R * 2, R * 2);
    g.restore();
    // 가장자리 빛 테
    const rim = g.createLinearGradient(cx - R, cy - R, cx + R, cy + R);
    rim.addColorStop(0, 'rgba(255,255,255,.55)'); rim.addColorStop(.5, 'rgba(220,240,255,.12)'); rim.addColorStop(1, 'rgba(140,170,200,.05)');
    g.strokeStyle = rim; g.lineWidth = 1.4; g.beginPath(); g.arc(cx, cy, R - .6, 0, 6.283); g.stroke();
    return cv;
  }

  /* ☄️ 운석 속도: 기본은 조금 빠릿하게, 어떤 충돌로 튀어도 이 속도를 넘지 않아요 (⚙️ 슬라이더로 조절) */
  const ROCK_VMAX = 55, ROCK_VMIN = 2.4;
  const FX = {
    cv: null, g: null, w: 0, h: 0, dpr: 1, running: false, on: true, inited: false,
    sprites: [], rocks: [], streaks: [], sparks: [], flashes: [],
    planets: [], planetSprites: [], nextPlanet: 0, exploded: 0,
    poolS: [], poolP: [], px: 0, py: 0, pt: 0, lastDraw: 0, lastStreak: 0, nextRock: 0,
    hits: 0, booms: 0, cost: 0,
    shakeAmt: 0,               // 🕳🕳 초신성 등으로 화면이 흔들리는 세기 (0이면 그대로)
    spd: 1.25,                 // ⚙️ 운석 기본 속도 배율 (설정 슬라이더)
    planetAlpha: 0.55,         // ⚙️ 행성 투명도 (앱을 가리지 않게 은은하게)
    haloSprite: null,

    init() {
      if (this.inited) return;
      const cv = $('fx'); if (!cv) return;
      this.inited = true;
      this.cv = cv; this.g = cv.getContext('2d');
      for (let i = 0; i < 4; i++) this.sprites.push(bakeRock(101 + i * 37));
      for (let i = 0; i < 3; i++) this.planetSprites.push(bakePlanet(211 + i * 53, i));
      this.nextPlanet = performance.now() + 9000;
      this.resize();
      addEventListener('resize', () => this.resize());
      const opt = { passive: true, capture: true };
      addEventListener('pointerdown', e => { this.track(e.clientX, e.clientY, true); PHY.down(e); try { ARC.touch(true); ARC.aim(e.clientX); } catch (x) { } }, opt);
      addEventListener('pointermove', e => { this.track(e.clientX, e.clientY, false); PHY.move(e); try { ARC.aim(e.clientX); } catch (x) { } }, opt);
      addEventListener('pointerup', e => { this.pt = 0; PHY.up(e); try { ARC.touch(false); } catch (x) { } }, opt);
      addEventListener('pointercancel', e => { this.pt = 0; PHY.cancel(e); try { ARC.touch(false); } catch (x) { } }, opt);
      document.addEventListener('visibilitychange', () => {
        if (document.hidden) this.stop(); else if (this.on) this.start();
      });
      this.on = S.fxOn !== false;
      this.seed();
      if (this.on) this.start();
    },
    resize() {
      const cv = this.cv; if (!cv) return;
      this.dpr = Math.min(1.4, window.devicePixelRatio || 1);   // 캔버스 픽셀을 조금 줄여 그리기 비용(오버드로우)을 낮춰요
      this.w = cv.clientWidth || innerWidth; this.h = cv.clientHeight || innerHeight;
      cv.width = Math.round(this.w * this.dpr); cv.height = Math.round(this.h * this.dpr);
      this.g.setTransform(this.dpr, 0, 0, this.dpr, 0, 0);
      this.clampRocks();
      try { ARC.resize(); } catch (e) { }
    },
    clear() { if (this.g) this.g.clearRect(0, 0, this.w, this.h); },
    stop() { this.running = false; if (this.raf) cancelAnimationFrame(this.raf); this.raf = 0; this.clear(); },
    start() {
      if (this.running || !this.inited) return;
      if (document.hidden) return;
      this.running = true; this.lastDraw = 0;
      this.raf = requestAnimationFrame(now => this.frame(now));
    },
    setEnabled(on) {
      this.on = !!on;
      if (!this.on) { this.rocks.length = 0; this.streaks.length = 0; this.sparks.length = 0; this.flashes.length = 0; this.planets.length = 0;
        try { PHY.flush(); } catch (e) { }            // 🧹 블랙홀·공전 입자까지 비워 잔상 0
        this.stop(); }
      else { this.clear(); this.seed(); this.start(); }
    },
    /* 차분한 우주 · 소수 정예: 폰 1개, 큰 화면 2개. 크고 또렷하게 떠다녀요.
       🔒 놀이 고정 중엔 핑퐁이 되도록 조금 더(폰 2 · 큰 화면 3) 떠 있어요 */
    target() {
      if (LOCK.on) return this.w * this.h > 620000 ? 3 : 2;
      return this.w * this.h > 620000 ? 2 : 1;
    },
    /* ⚙️ 운석 속도 슬라이더: 지금 떠 있는 운석에도 바로 반영해요 (체감 배율 그대로 — 올리면 눈에 띄게 빨라져요) */
    setSpeed(v) {
      const k = Math.max(0.5, Math.min(3.5, Number(v) || 1));
      const before = this.spdK();
      const ratio = Math.max(0.05, this.spdK(k) / (before || 1));
      this.spd = k;
      for (const rk of this.rocks) { rk.vx *= ratio; rk.vy *= ratio; }
      try { const n = $('meteorn'); if (n) n.textContent = '×' + (k / 1.25).toFixed(1); } catch (e) { }
    },
    /* ☄️ 속도 체감: 슬라이더 1.25(기본)=1 · 3.5(최대)≈12배 — 새로 들어오는 운석의 속도에 써요 */
    spdK(v) { return Math.pow(Math.max(.3, v == null ? (this.spd || 1) : v) / 1.25, 2.4); },
    /* 한 프레임에 허용하는 최고 속도: 기본 55px/s, 슬라이더를 올리면 같이 열려요 (놀이 고정 중엔 980) */
    vmax() {
      if (LOCK.on) return 980;
      return 55 * Math.pow(Math.max(.3, this.spd || 1) / 1.25, 1.7);
    },    /* ⚙️ 행성 투명도: 0.2(아주 은은) ~ 1(진하게) */
    setPlanetAlpha(v) { this.planetAlpha = Math.max(0.15, Math.min(1, Number(v) || 0.55)); },
    /* 💥 화면 흔들림 (초신성) */
    shake(a) { this.shakeAmt = Math.min(1.4, Math.max(this.shakeAmt || 0, a || 0.8)); },
    addRock(inside) {
      const big = this.w >= 600 ? 1.16 : 1;
      const r = fxRand(11, 17.5) * big, m = r + 14;
      let x, y;
      if (inside) { x = fxRand(m, Math.max(m + 1, this.w - m)); y = fxRand(m + 6, Math.max(m + 7, this.h - m)); }
      else {
        const side = Math.floor(Math.random() * 4);
        if (side === 0) { x = fxRand(m, this.w - m); y = -m; }
        else if (side === 1) { x = this.w + m; y = fxRand(m, this.h - m); }
        else if (side === 2) { x = fxRand(m, this.w - m); y = this.h + m; }
        else { x = -m; y = fxRand(m, this.h - m); }
      }
      const tx = this.w / 2 + fxRand(-this.w * .24, this.w * .24);
      const ty = this.h / 2 + fxRand(-this.h * .22, this.h * .22);
      const d = Math.hypot(tx - x, ty - y) || 1, sp = LOCK.on ? fxRand(150, 250) : fxRand(5.5, 10.5) * this.spdK();
      this.rocks.push({
        x, y, vx: (tx - x) / d * sp, vy: (ty - y) / d * sp, r,
        rot: fxRand(0, 6.28), vr: fxRand(-.06, .06), sp: Math.floor(Math.random() * this.sprites.length),
        fade: inside ? 1 : 0, hitT: 0, dead: false, hot: 0
      });
    },
    seed() { const n = this.target(); for (let i = 0; i < n; i++) this.addRock(true); },
    /* ── 🪐 가끔 떠다니는 작은 행성 (운석·손끝에 맞으면 금이 가고 쪼개지다 터져요) ── */
    addPlanet() {
      const big = this.w >= 600 ? 1.25 : 1;
      const r = fxRand(17, 26) * big;
      const side = Math.floor(Math.random() * 4);
      let x, y;
      if (side === 0) { x = fxRand(r * 2, this.w - r * 2); y = -r * 2; }
      else if (side === 1) { x = this.w + r * 2; y = fxRand(r * 2, this.h - r * 2); }
      else if (side === 2) { x = fxRand(r * 2, this.w - r * 2); y = this.h + r * 2; }
      else { x = -r * 2; y = fxRand(r * 2, this.h - r * 2); }
      const tx = this.w * (0.25 + Math.random() * 0.5), ty = this.h * (0.22 + Math.random() * 0.5);
      const d = Math.hypot(tx - x, ty - y) || 1, sp = fxRand(7, 13);
      this.planets = this.planets.filter(p => !p.dead).slice(0, 1);
      this.planets.push({
        x, y, vx: (tx - x) / d * sp, vy: (ty - y) / d * sp, r,
        rot: fxRand(0, 6.283), vr: fxRand(-.10, .10), sp: Math.floor(Math.random() * 3),
        hp: 6, maxHp: 6, fade: 0, hitT: 0, shake: 0, hot: 0, dead: false, cracks: []
      });
      this.nextPlanet = performance.now() + 60000;
    },
    /* 금 가는 선 하나 (행성 반지름 기준 -1..1 좌표) */
    crackLine() {
      const pts = []; let ang = Math.random() * 6.2832;
      let x = Math.cos(ang) * .12, y = Math.sin(ang) * .12;
      pts.push({ x, y });
      for (let i = 1; i <= 4; i++) {
        ang += fxRand(-.55, .55);
        x += Math.cos(ang) * .2; y += Math.sin(ang) * .2;
        pts.push({ x: Math.max(-.95, Math.min(.95, x)), y: Math.max(-.95, Math.min(.95, y)) });
      }
      return pts;
    },
    /* 행성 조각 (작은 운석으로 튀어 나가요) — 너무 많이 늘어나지 않게 마리 수를 묶어 둬요 */
    splitPlanet(pl, n) {
      const room = Math.max(0, (this.target() + 2) - this.rocks.length);
      n = Math.min(n, room);
      for (let i = 0; i < n; i++) {
        const a = Math.random() * 6.2832, sp = fxRand(0.4, 1.1);
        this.rocks.push({
          x: pl.x + Math.cos(a) * pl.r * .55, y: pl.y + Math.sin(a) * pl.r * .55,
          vx: pl.vx + Math.cos(a) * sp, vy: pl.vy + Math.sin(a) * sp,
          r: fxRand(3, 6.4), rot: fxRand(0, 6.28), vr: fxRand(-3, 3),
          sp: Math.floor(Math.random() * this.sprites.length), fade: 1, hitT: 0, dead: false, hot: .7
        });
      }
    },
    explodePlanet(pl) {
      if (!pl || pl.dead) return;
      pl.dead = true;
      this.boom(pl.x, pl.y, pl.r * 1.1);
      this.splitPlanet(pl, 3);
      this.planets = this.planets.filter(p => !p.dead);
      this.nextPlanet = performance.now() + 42000 + Math.random() * 30000;
      this.exploded++;
    },
    /* 운석·손끝이 행성에 닿았을 때: 금이 가고, 한 번 더 맞으면 쪼개지고, 마지막엔 펑! */
    hitPlanet(pl, x, y, dmg, byPlayer) {
      if (!pl || pl.dead) return false;
      const now = performance.now();
      if (now - (pl.hitT || 0) < 230) return false;
      pl.hitT = now; pl.hp -= (dmg || 1); pl.shake = 1; pl.hot = 1;
      pl.cracks.push(this.crackLine());
      for (let i = 0; i < 7; i++) this.spark(x + fxRand(-3, 3), y + fxRand(-3, 3), fxRand(-1, 1), fxRand(-1, 1), 'dust', 70 + Math.random() * 110);
      this.flashes.push({ x, y, t: 0, life: .22, r: pl.r * .7 });
      try { ARC.dmg(x, y - pl.r * .3, 10, !!byPlayer); } catch (e) { }      // 🔢 타격감 숫자 (아주 작게)
      try { if (window.Native && Native.haptic) Native.haptic(1); } catch (e) { }
      if (pl.hp <= 0) this.explodePlanet(pl);
      else if (pl.hp === 2) this.splitPlanet(pl, 2);   // 반 갈라져 작은 조각이 톡톡
      return true;
    },
    clampRocks() {
      for (const rk of this.rocks) {
        rk.x = Math.max(rk.r, Math.min(this.w - rk.r, rk.x));
        rk.y = Math.max(rk.r, Math.min(this.h - rk.r, rk.y));
      }
    },

    /* ── 손가락 이동: 별똥별 꼬리 + 운석 맞히기 ── */
    track(x, y, down) {
      const now = performance.now();
      const dx = x - this.px, dy = y - this.py;
      const dist = Math.hypot(dx, dy);
      if (down || !this.pt) {
        this.px = x; this.py = y; this.pt = now;
        if (down && this.on) {   // 톡 누르기만 해도 작은 별 반짝임
          for (let i = 0; i < 3; i++) this.streak(x + fxRand(-3, 3), y + fxRand(-3, 3), fxRand(-1, 1), fxRand(-1, 1), 240);
        }
        return;
      }
      const dt = Math.max(8, now - this.pt);
      const x0 = this.px, y0 = this.py;
      this.px = x; this.py = y; this.pt = now;
      if (!this.on || !this.running) return;
      if (dist < 1.2) return;
      const sp = dist / (dt / 1000);
      const nx = dx / dist, ny = dy / dist;
      if (now - this.lastStreak > 7) {
        this.lastStreak = now;
        const cnt = Math.min(7, 2 + Math.floor(dist / 13));
        for (let i = 0; i < cnt; i++) {
          const t = i / (cnt - 1 || 1);
          this.streak(x0 + dx * t + fxRand(-1.5, 1.5), y0 + dy * t + fxRand(-1.5, 1.5), nx, ny, sp);
        }
      }
      this.hitTest(x0, y0, x, y, nx, ny, sp);
    },
    /* 손끝 별똥별: 짧게 끊기지 않고 길고 부드럽게 — 태양계든 홈 페이지든 같은 좌표·같은 길이 */
    streak(x, y, nx, ny, sp) {
      if (this.streaks.length >= 96) return;
      const s = this.poolS.pop() || {};
      const ang = Math.atan2(ny, nx) + fxRand(-.14, .14);
      s.x = x; s.y = y;
      s.dx = Math.cos(ang); s.dy = Math.sin(ang);
      s.len = Math.min(160, Math.max(46, sp * 0.095)) * fxRand(.9, 1.12);
      s.w = fxRand(1.1, 2.4);
      s.life = s.max = fxRand(.34, .62) + Math.min(.22, sp / 7000);
      s.vx = s.dx * sp * 0.08; s.vy = s.dy * sp * 0.08;
      s.violet = Math.random() < 0.22;
      this.streaks.push(s);
    },
    hitTest(x0, y0, x1, y1, nx, ny, sp) {
      if (PHY.grab) return;   // 손으로 잡고 끄는 중에는 튕기지 않아요
      const now = performance.now();
      const dx = x1 - x0, dy = y1 - y0, L2 = dx * dx + dy * dy || 1;
      // 🪐 손끝이 행성에 닿으면 금이 가요 (몇 번 맞히면 쪼개지고 터져요)
      for (const pl of this.planets) {
        if (pl.dead) continue;
        let t = ((pl.x - x0) * dx + (pl.y - y0) * dy) / L2;
        t = Math.max(0, Math.min(1, t));
        const px = x0 + dx * t, py = y0 + dy * t;
        if (Math.hypot(pl.x - px, pl.y - py) > pl.r + 8) continue;
        this.hitPlanet(pl, px, py, sp < 70 ? 1 : 1, true);
      }
      for (const rk of this.rocks) {
        if (rk.dead || now - rk.hitT < 160) continue;
        let t = ((rk.x - x0) * dx + (rk.y - y0) * dy) / L2;
        t = Math.max(0, Math.min(1, t));
        const px = x0 + dx * t, py = y0 + dy * t;
        if (Math.hypot(rk.x - px, rk.y - py) > rk.r + 9) continue;
        let ux = nx, uy = ny;
        if (sp < 70) {   // 그냥 톡 친 경우: 누른 곳에서 바깥으로
          const ex = rk.x - x1, ey = rk.y - y1, ed = Math.hypot(ex, ey) || 1; ux = ex / ed; uy = ey / ed;
        }
        const kick = Math.min(760, 180 + sp * 0.9);
        rk.vx += ux * kick; rk.vy += uy * kick;
        rk.vr += fxRand(-6, 6);
        rk.hitT = now; rk.fade = Math.max(rk.fade, 1);
        if (LOCK.on) rk.live = now;                    // 🔒 놀이 중 손으로 친 운석
        this.hits++;
        for (let i = 0; i < 7; i++) this.spark(px, py, fxRand(-1, 1), fxRand(-1, 1), 'dust', 60 + Math.random() * 90);
        this.flashes.push({ x: px, y: py, t: 0, life: .22, r: rk.r * 0.9 });
        try { ARC.dmg(px, py - rk.r, 10, true); } catch (e) { }    // 🔢 손으로 쳤을 때도 타격감 숫자
        try { if (window.Native && Native.haptic) Native.haptic(1); } catch (e) { }
      }
    },
    dust(rk) {
      for (let i = 0; i < 3; i++) this.spark(rk.x, rk.y, fxRand(-1, 1), fxRand(-1, 1), 'dust', 26 + Math.random() * 40);
    },
    spark(x, y, dx, dy, kind, sp) {
      if (this.sparks.length >= 220) return;
      const s = this.poolP.pop() || {};
      s.x = x; s.y = y;
      s.vx = dx * sp; s.vy = dy * sp;
      s.g = kind === 'dust' ? 40 : kind === 'blob' ? 60 : 120;
      s.life = s.max = kind === 'dust' ? fxRand(.55, 1.15) : kind === 'blob' ? fxRand(.34, .62) : fxRand(.4, .95);
      s.size = kind === 'dust' ? fxRand(.7, 1.6) : kind === 'blob' ? fxRand(4, 7.5) : fxRand(1.2, 3);
      s.kind = kind;
      s.add = kind !== 'dust';
      this.sparks.push(s);
    },
    boom(x, y, r) {
      this.booms++;
      // 하얀 불덩이 → 주황 화염 → 연기가 퍼지는 폭발
      this.flashes.push({ x, y, t: 0, life: .66, r: Math.max(24, r * 2.8), core: true });
      this.flashes.push({ x, y, t: 0, life: .5, r: Math.max(18, r * 1.9) });
      for (let i = 0; i < 34; i++) {
        const a = Math.random() * Math.PI * 2, sp = fxRand(70, 380);
        this.spark(x + fxRand(-4, 4), y + fxRand(-4, 4), Math.cos(a), Math.sin(a), 'fire', sp);
      }
      for (let i = 0; i < 6; i++) {   // 큰 불똥
        const a = Math.random() * Math.PI * 2, sp = fxRand(20, 90);
        this.spark(x, y, Math.cos(a), Math.sin(a), 'blob', sp);
      }
      for (let i = 0; i < 12; i++) {
        const a = Math.random() * Math.PI * 2, sp = fxRand(30, 130);
        this.spark(x, y, Math.cos(a), Math.sin(a), 'dust', sp);
      }
      try { if (window.Native && Native.haptic) Native.haptic(2); } catch (e) { }
      this.nextRock = performance.now() + 1100;
    },

    frame(now) {
      if (!this.running) return;
      const dt = Math.min(.05, Math.max(.004, (now - (this.lastDraw || now - 16)) / 1000));
      this.lastDraw = now;
      const t0 = performance.now();
      this.step(dt, now);
      if (PHY) PHY.step(dt);
      try { ARC.step(dt); } catch (e) { }
      this.draw(now);
      this.cost = this.cost ? this.cost * 0.9 + (performance.now() - t0) * 0.1 : (performance.now() - t0);
      this.raf = requestAnimationFrame(t => this.frame(t));
    },
    step(dt, now) {
      // 운석 수 유지 (터지면 잠시 뒤 새로 들어와요)
      if (this.rocks.length < this.target() && now > this.nextRock) {
        this.addRock(false); this.nextRock = now + (LOCK.on ? 1300 : 2600);
      }
      const VMAX = this.vmax();                 // ⚙️ 속도 슬라이더·놀이 고정에 따라 열려요
      // 🪐 가끔 작은 행성이 천천히 떠돌아 들어와요
      if (this.on && !this.planets.length && now > this.nextPlanet) this.addPlanet();
      for (const pl of this.planets) {
        if (pl.dead) continue;
        pl.x += pl.vx * dt; pl.y += pl.vy * dt;
        pl.rot += pl.vr * dt;
        if (pl.fade < 1) pl.fade = Math.min(1, pl.fade + dt * 1.6);
        if (pl.shake > 0) pl.shake = Math.max(0, pl.shake - dt * 3.2);
        if (pl.hot > 0) pl.hot = Math.max(0, pl.hot - dt * 1.4);
        const m = pl.r + 6;
        if (pl.x < m) { pl.x = m; pl.vx = Math.abs(pl.vx) * .88; }
        else if (pl.x > this.w - m) { pl.x = this.w - m; pl.vx = -Math.abs(pl.vx) * .88; }
        if (pl.y < m) { pl.y = m; pl.vy = Math.abs(pl.vy) * .88; }
        else if (pl.y > this.h - m) { pl.y = this.h - m; pl.vy = -Math.abs(pl.vy) * .88; }
      }
      if (this.planets.some(p => p.dead)) this.planets = this.planets.filter(p => !p.dead);
      for (const rk of this.rocks) {
        if (rk.dead) continue;
        if (PHY.grab && PHY.grab.rk === rk) continue;   // 손으로 잡고 있는 운석은 손끝을 따라가요
        if (rk.hot > 0) rk.hot = Math.max(0, rk.hot - dt);
        rk.x += rk.vx * dt; rk.y += rk.vy * dt; rk.rot += rk.vr * dt;
        if (rk.fade < 1) rk.fade = Math.min(1, rk.fade + dt * 2.4);
        // 화면 가장자리에서 탄성 반사
        if (rk.x < rk.r) { rk.x = rk.r; rk.vx = Math.abs(rk.vx) * .93; this.dust(rk); }
        else if (rk.x > this.w - rk.r) { rk.x = this.w - rk.r; rk.vx = -Math.abs(rk.vx) * .93; this.dust(rk); }
        if (rk.y < rk.r) { rk.y = rk.r; rk.vy = Math.abs(rk.vy) * .93; this.dust(rk); }
        else if (rk.y > this.h - rk.r) { rk.y = this.h - rk.r; rk.vy = -Math.abs(rk.vy) * .93; this.dust(rk); }
        // 천천히 떠도는 최소 속도만 유지하고, 어떤 충돌로 튀어도 최고 속도는 아주 낮게 눌러요
        let sp = Math.hypot(rk.vx, rk.vy);
        if (sp > VMAX) { const k = VMAX / sp; rk.vx *= k; rk.vy *= k; sp = VMAX; }
        if (sp < ROCK_VMIN) {
          if (sp < .01) { rk.vx = fxRand(-ROCK_VMIN, ROCK_VMIN); rk.vy = fxRand(-ROCK_VMIN, ROCK_VMIN); }
          else { const k = Math.min(1 + dt * 1.2, ROCK_VMIN / sp); rk.vx *= k; rk.vy *= k; }
        }
      }
      // 🪐 행성에 운석이 부딪히면 금이 가고 튀여나가요
      for (const pl of this.planets) {
        if (pl.dead) continue;
        for (const rk of this.rocks.slice()) {
          if (rk.dead || (PHY.grab && PHY.grab.rk === rk)) continue;
          const dx = rk.x - pl.x, dy = rk.y - pl.y, d = Math.hypot(dx, dy) || .01, min = pl.r + rk.r * .85;
          if (d >= min) continue;
          const nx = dx / d, ny = dy / d, push = min - d;
          rk.x += nx * push; rk.y += ny * push;
          const rel = Math.hypot(rk.vx - pl.vx, rk.vy - pl.vy);
          const kick = Math.min(VMAX, Math.max(0.5, rel * 1.1));
          rk.vx = pl.vx * .5 + nx * kick; rk.vy = pl.vy * .5 + ny * kick;
          rk.hot = 1; rk.hitT = performance.now();
          // 느긋하게 굴러 닿아도 '몇 번' 부딪히면 금이 가요 (같은 운석은 1.1초에 한 번)
          const nowT = performance.now();
          if (nowT - (rk.dmgT || 0) > 1100) { rk.dmgT = nowT; this.hitPlanet(pl, rk.x, rk.y, 1, ARC.live(rk)); }
        }
      }
      // 운석끼리 부딪힘 → 불꽃 폭발
      for (let i = 0; i < this.rocks.length; i++) {
        const a = this.rocks[i]; if (a.dead || (PHY.grab && PHY.grab.rk === a)) continue;
        for (let j = i + 1; j < this.rocks.length; j++) {
          const b = this.rocks[j]; if (b.dead || (PHY.grab && PHY.grab.rk === b)) continue;
          const dx = b.x - a.x, dy = b.y - a.y, d = Math.hypot(dx, dy) || .01, min = a.r + b.r;
          if (d >= min) continue;
          const rel = Math.hypot(a.vx - b.vx, a.vy - b.vy);
          // 🔒 놀이 중엔 빠른 운석끼리 부딪혀도 터지지 않고 튕겨요 (핑퐁이 끊기지 않게)
          if (rel > (LOCK.on ? 460 : 24)) {
            a.dead = b.dead = true;
            this.boom((a.x + b.x) / 2, (a.y + b.y) / 2, Math.max(a.r, b.r));
            break;
          }
          // 살살 스치면 서로 밀어내기만
          const nx = dx / d, ny = dy / d, push = (min - d) / 2 + .2;
          a.x -= nx * push; a.y -= ny * push; b.x += nx * push; b.y += ny * push;
          const relN = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny;
          if (relN < 0) { const imp = relN * .85; a.vx += nx * imp; a.vy += ny * imp; b.vx -= nx * imp; b.vy -= ny * imp; }
        }
      }
      if (this.rocks.some(rk => rk.dead)) this.rocks = this.rocks.filter(rk => !rk.dead);
      // 별똥별
      let w = 0;
      for (let i = 0; i < this.streaks.length; i++) {
        const s = this.streaks[i];
        s.x += s.vx * dt; s.y += s.vy * dt;
        s.life -= dt;
        if (s.life > 0) this.streaks[w++] = s; else this.freeS(s);
      }
      this.streaks.length = w;
      // 💥 화면 흔들림은 빠르게 잦아들어요
      if (this.shakeAmt > 0) this.shakeAmt = Math.max(0, this.shakeAmt - dt * 2.2);
      // 불꽃 · 먼지
      w = 0;
      for (let i = 0; i < this.sparks.length; i++) {
        const p = this.sparks[i];
        p.vy += p.g * dt;
        p.vx *= (1 - dt * 0.9); p.vy *= (1 - dt * 0.9);
        p.x += p.vx * dt; p.y += p.vy * dt;
        p.life -= dt;
        if (p.life > 0) this.sparks[w++] = p; else this.freeP(p);
      }
      this.sparks.length = w;
      // 터진 불빛 고리
      w = 0;
      for (let i = 0; i < this.flashes.length; i++) {
        const f = this.flashes[i]; f.t += dt;
        if (f.t < f.life) this.flashes[w++] = f;
      }
      this.flashes.length = w;
    },
    freeS(s) { if (this.poolS.length < 160) this.poolS.push(s); },
    freeP(p) { if (this.poolP.length < 260) this.poolP.push(p); },

    draw(now) {
      const g = this.g; if (!g) return;
      g.setTransform(this.dpr, 0, 0, this.dpr, 0, 0);
      g.clearRect(0, 0, this.w, this.h);
      // 💥 화면 흔들림 (초신성): 그리는 동안만 캔버스 전체를 살짝 밀어요 (비용 거의 없음)
      const sh = this.shakeAmt || 0;
      if (sh > 0.01) {
        g.save();
        g.translate((Math.random() * 2 - 1) * 15 * sh, (Math.random() * 2 - 1) * 12 * sh);
      }
      // 0.5) 🪐 떠다니는 행성 (운석보다 아래에 그려 큼직하게 떠 보이게)
      for (const pl of this.planets) {
        if (pl.dead) continue;
        const sp = this.planetSprites[pl.sp % this.planetSprites.length];
        const sx = pl.x + (pl.shake > 0 ? fxRand(-1, 1) * pl.shake * 2.6 : 0);
        const sy = pl.y + (pl.shake > 0 ? fxRand(-1, 1) * pl.shake * 2.6 : 0);
        g.save();
        g.globalAlpha = Math.max(0, Math.min(1, pl.fade * (this.planetAlpha == null ? .55 : this.planetAlpha)));
        // 행성 빛무리 (한 번 구워 둔 그림을 늘여 써요: 매 프레임 그라데이션 생성 없음 — 렉 줄이기)
        if (!this.haloSprite) {
          const N = 192, hc = document.createElement('canvas'); hc.width = hc.height = N;
          const hq = hc.getContext('2d');
          const hg = hq.createRadialGradient(N / 2, N / 2, N * .14, N / 2, N / 2, N / 2);
          hg.addColorStop(0, 'rgba(190,235,255,.20)'); hg.addColorStop(1, 'rgba(120,180,255,0)');
          hq.fillStyle = hg; hq.fillRect(0, 0, N, N);
          this.haloSprite = hc;
        }
        const hd = pl.r * 5;
        g.drawImage(this.haloSprite, sx - hd / 2, sy - hd / 2, hd, hd);
        if (sp) {
          g.translate(sx, sy); g.rotate(pl.rot * .3);
          const d = pl.r * 2.22;
          g.drawImage(sp, -d / 2, -d / 2, d, d);
        }
        g.restore();
        // 금 간 자리 (많이 맞을수록 깊고 밝게)
        if (pl.cracks.length) {
          g.save(); g.globalAlpha = Math.max(0, Math.min(1, pl.fade * (this.planetAlpha == null ? .55 : this.planetAlpha) + .18));
          for (const line of pl.cracks) {
            g.beginPath(); g.moveTo(sx + line[0].x * pl.r, sy + line[0].y * pl.r);
            for (let i = 1; i < line.length; i++) g.lineTo(sx + line[i].x * pl.r, sy + line[i].y * pl.r);
            g.strokeStyle = 'rgba(8,10,16,.72)'; g.lineWidth = Math.max(1.2, pl.r * .09); g.stroke();
            g.strokeStyle = 'rgba(255,196,120,' + (.18 + .16 * (pl.maxHp - pl.hp)) + ')'; g.lineWidth = Math.max(.8, pl.r * .045); g.stroke();
          }
          g.restore();
        }
      }
      // 1) 운석
      for (const rk of this.rocks) {
        const sp = this.sprites[rk.sp]; if (!sp) continue;
        const v = Math.hypot(rk.vx, rk.vy);
        // ☄️ 새총으로 던졌거나 블랙홀에 빨려갈 때: 뒤로 길게 불꽃 꼬리
        if ((rk.hot > 0 || v > 210) && v > 90) {
          const len = Math.min(150, v * 0.12), nx = rk.vx / v, ny = rk.vy / v;
          const tx = rk.x - nx * len, ty = rk.y - ny * len;
          const grd = g.createLinearGradient(rk.x, rk.y, tx, ty);
          grd.addColorStop(0, 'rgba(255,244,196,' + (0.5 + 0.4 * Math.min(1, rk.hot || 0)) + ')');
          grd.addColorStop(.35, 'rgba(255,158,64,.55)');
          grd.addColorStop(1, 'rgba(255,90,26,0)');
          g.globalCompositeOperation = 'lighter';
          g.strokeStyle = grd; g.lineWidth = rk.r * (1.05 + 0.5 * Math.min(1, rk.hot || 0)); g.lineCap = 'round';
          g.beginPath(); g.moveTo(rk.x, rk.y); g.lineTo(tx, ty); g.stroke();
          g.globalCompositeOperation = 'source-over';
        }
        g.globalAlpha = Math.max(0, Math.min(1, rk.fade));
        g.save(); g.translate(rk.x, rk.y); g.rotate(rk.rot);
        const d = rk.r * 2.1;
        g.drawImage(sp, -d / 2, -d / 2, d, d);
        g.restore();
      }
      g.globalAlpha = 1;
      // 1.5) 🕳 블랙홀 · 빨려드는 먼지 · 💥 충격파 (운석 위에 얹어요)
      PHY.draw(g);
      g.globalAlpha = 1;
      // 2) 별똥별 (빛으로 더해 그려요)
      g.globalCompositeOperation = 'lighter';
      for (const s of this.streaks) {
        const k = Math.max(0, s.life / s.max);
        const a = Math.pow(k, .85);
        const tx = s.x - s.dx * s.len, ty = s.y - s.dy * s.len;
        const nx = -s.dy * s.w, ny = s.dx * s.w;
        // 가늘게 사라지는 꼬리
        g.beginPath();
        g.moveTo(s.x + nx, s.y + ny); g.lineTo(s.x - nx, s.y - ny); g.lineTo(tx, ty); g.closePath();
        g.fillStyle = s.violet ? 'rgba(206,200,255,' + (a * .62) + ')' : 'rgba(184,246,255,' + (a * .62) + ')';
        g.fill();
        // 머리의 반짝이는 빛무리 (겹겹이)
        g.fillStyle = s.violet ? 'rgba(196,186,255,' + (a * .13) + ')' : 'rgba(180,244,255,' + (a * .13) + ')';
        g.beginPath(); g.arc(s.x, s.y, s.w * 4.4, 0, 6.283); g.fill();
        g.fillStyle = s.violet ? 'rgba(224,218,255,' + (a * .32) + ')' : 'rgba(216,252,255,' + (a * .32) + ')';
        g.beginPath(); g.arc(s.x, s.y, s.w * 2.2, 0, 6.283); g.fill();
        g.fillStyle = 'rgba(255,255,255,' + (a * .95) + ')';
        g.beginPath(); g.arc(s.x, s.y, s.w * .95, 0, 6.283); g.fill();
      }
      // 3) 불꽃 · 불덩이
      for (const p of this.sparks) {
        if (p.kind === 'dust') continue;
        const k = Math.max(0, p.life / p.max);
        const a = Math.pow(k, 0.45);
        if (p.kind === 'blob') {
          g.globalAlpha = a * .55;
          const rr2 = p.size * (1.1 + (1 - k) * 1.9);
          const bg = g.createRadialGradient(p.x, p.y, 0, p.x, p.y, rr2);
          bg.addColorStop(0, 'rgba(255,244,214,.95)'); bg.addColorStop(.45, 'rgba(255,168,62,.75)'); bg.addColorStop(1, 'rgba(214,64,16,0)');
          g.fillStyle = bg; g.beginPath(); g.arc(p.x, p.y, rr2, 0, 6.283); g.fill();
          continue;
        }
        g.globalAlpha = a;
        g.fillStyle = k > .70 ? 'rgba(255,255,245,1)' : k > .45 ? 'rgba(255,232,150,1)' : k > .22 ? 'rgba(255,166,62,1)' : 'rgba(226,74,30,1)';
        g.beginPath(); g.arc(p.x, p.y, p.size * (0.4 + 0.8 * k), 0, 6.283); g.fill();
      }
      // 4) 터진 불빛 고리 · 불덩이 핵
      for (const f of this.flashes) {        const k = f.t / f.life;
        if (f.core) {   // 처음엔 하얗게 타오르는 불덩이
          const rr2 = f.r * (0.22 + k * 0.9);
          g.globalAlpha = Math.pow(1 - k, 1.15) * .95;
          const cg = g.createRadialGradient(f.x, f.y, 0, f.x, f.y, rr2);
          cg.addColorStop(0, 'rgba(255,255,250,1)'); cg.addColorStop(.34, 'rgba(255,236,168,.95)');
          cg.addColorStop(.62, 'rgba(255,150,52,.62)'); cg.addColorStop(1, 'rgba(210,60,16,0)');
          g.fillStyle = cg; g.beginPath(); g.arc(f.x, f.y, rr2, 0, 6.283); g.fill();
        }
        g.globalAlpha = (1 - k) * .8;
        g.strokeStyle = 'rgba(255,226,170,1)'; g.lineWidth = 2.8 * (1 - k) + .4;
        g.beginPath(); g.arc(f.x, f.y, f.r * (0.22 + k * 1.3), 0, 6.283); g.stroke();
      }
      g.globalCompositeOperation = 'source-over';
      g.globalAlpha = 1;
      // 5) 먼지 (빛이 아니라 알갱이 — 그냥 겹쳐 그려요)
      for (const p of this.sparks) {
        if (p.kind !== 'dust') continue;
        const k = Math.max(0, p.life / p.max);
        g.globalAlpha = k * .42;
        g.fillStyle = 'rgba(196,204,214,1)';
        g.beginPath(); g.arc(p.x, p.y, p.size * (0.5 + 0.5 * k), 0, 6.283); g.fill();
      }
      g.globalAlpha = 1;
      try { ARC.draw(g); } catch (e) { }          // 🏓 패들·표적·🔢 타격 숫자 (맨 위에)
      if (sh > 0.01) g.restore();
    }
  };

  /* 손으로 그린 점들에 가장 잘 맞는 원의 중심 (최소자승 — 좌표만 더하고 3×3 방정식 한 번) */
  function fitCircle(P) {
    const n = P.length;
    if (n < 5) return null;
    let sx = 0, sy = 0, sxx = 0, syy = 0, sxy = 0, sxz = 0, syz = 0, sz = 0;
    for (const p of P) {
      const z = p.x * p.x + p.y * p.y;
      sx += p.x; sy += p.y; sxx += p.x * p.x; syy += p.y * p.y; sxy += p.x * p.y;
      sxz += p.x * z; syz += p.y * z; sz += z;
    }
    const A = [[sxx, sxy, sx], [sxy, syy, sy], [sx, sy, n]];
    const B = [-sxz, -syz, -sz];
    const det3 = m => m[0][0] * (m[1][1] * m[2][2] - m[1][2] * m[2][1])
      - m[0][1] * (m[1][0] * m[2][2] - m[1][2] * m[2][0])
      + m[0][2] * (m[1][0] * m[2][1] - m[1][1] * m[2][0]);
    const d = det3(A);
    if (!isFinite(d) || Math.abs(d) < 1e-6) return null;
    const swap = (m, col, v) => m.map((row, i) => row.map((val, j) => (j === col ? v[i] : val)));
    const D = det3(swap(A, 0, B)) / d, E = det3(swap(A, 1, B)) / d;
    const cx = -D / 2, cy = -E / 2;
    if (!isFinite(cx) || !isFinite(cy)) return null;
    return { x: cx, y: cy };
  }

  /* ═══════════ 🕳 블랙홀 · 💥 빅뱅 · ☄️ 새총 · 🌌 기울기 ═══════════
     우주에 손을 대면 물리가 반응해요. 모두 #fx 캔버스 위에서 돌아가고,
     입자는 풀에서 꺼내 쓰며 개수를 묶어 프레임당 비용을 1ms 아래로 잡아요.
     · 빈 우주에 원을 300° 넘게 빙글빙글 → 블랙홀이 생겨 먼지·운석을 소용돌이로 빨아들여요
     · 빈 우주를 톡톡 두 번 → 청록+화이트 충격파가 퍼지며 먼지·운석이 사방으로 튕겨요
     · 운석을 잡아 뒤로 당겼다 놓으면 → 불꽃 꼬리를 달고 날아가 부딪혀 터져요
     · 폰을 기울이면 → 은하수·별빛·소행성대가 살짝 시차로 흔들리고 운석에 중력이 실려요 */
  const PHY = {
    holes: [], dust: [], waves: [], trail: [],
    tilt: { x: 0, y: 0, tx: 0, ty: 0, live: false, px: 0, py: 0 },
    grab: null, ring: null, tap: { x: 0, y: 0, t: 0 }, suppressTap: false, pdown: false, pos: { x: 0, y: 0 },
    ptrs: new Map(), pinch: null, warp: { t: -1, life: 1.25 }, pop: [], blasts: 0,
    starPts: null, starDpr: 1, links: [], starLast: null, starT: 0,
    TURN: 5.24,            // 약 300° (한 바퀴에 조금 모자라게) 돌려도 소환 — 손 시뮬레이션으로도 쉬워요 (v1.0.10 · 400°→300°)
    cool: 0, cost: 0, holes_made: 0, bangs: 0, thrown: 0, eaten: 0, lastSpawn: 0,

    /* ── 손가락이 UI 위인지 (아이콘·단추·시트에서는 물리를 쓰지 않아요) ── */
    isUI(t) {
      if (!t || !t.closest) return false;
      return !!t.closest('button, input, textarea, select, a, label, .app, .pa, .chip, #ring, #sheet, #pick');
    },

    /* ── 누를 때: 운석 잡기 · 더블탭 · 원 그리기 시작 ── */
    down(e) {
      if (e.pointerId != null) this.ptrs.set(e.pointerId, { x: e.clientX, y: e.clientY });
      if (this.ptrs.size === 2) {
        const [a, b] = [...this.ptrs.values()];
        this.pinch = { d0: Math.hypot(a.x - b.x, a.y - b.y), t0: performance.now(), fired: false };
      }
      if (this.isUI(e.target)) return;
      const x = e.clientX, y = e.clientY, now = performance.now();
      this.pdown = true; this.pos = { x, y };
      this.strokeStars = new Set(); this.starLast = null;
      // ☄️ 운석을 잡았나요? (손가락 반경 안의 가장 가까운 운석)
      if (this.grab) this.grab = null;
      let best = null, bd = 1e9;
      for (const rk of FX.rocks) {
        const d = Math.hypot(rk.x - x, rk.y - y);
        if (d < rk.r + 14 && d < bd) { best = rk; bd = d; }
      }
      if (best) {
        this.grab = { rk: best, lx: x, ly: y, vx: 0, vy: 0, t: now, from: { x: best.x, y: best.y }, samples: [{ t: now, x, y }] };
        best.hot = Math.max(best.hot || 0, .25);
        this.suppressTap = true;
        try { if (window.Native && Native.haptic) Native.haptic(1); } catch (err) { }
        return;
      }
      // 💥 빈 우주를 빠르게 두 번 톡 → 빅뱅 / 세 번 톡 → 🛸 우주선 미리보기
      this.taps = (this.taps || []).filter(t => now - t.t < 1500);
      this.taps.push({ t: now, x, y });
      const near = this.taps.filter(t => Math.hypot(t.x - x, t.y - y) < 60).length;
      if (near >= 3) { this.taps = []; this.shipPass(); return; }
      if (now - this.tap.t < 320 && Math.hypot(x - this.tap.x, y - this.tap.y) < 40) {
        this.bang(x, y, 1);
        this.tap.t = 0;
        return;
      }
      this.tap = { x, y, t: now };
      // 🕳 원 그리기 시작 (아직 후보일 뿐 — 400° 넘게 돌아야 소환)
      this.ring = { pts: [{ x, y }], c: null, acc: 0, r: 0, ok: false, armed: false, t0: now, fired: false };
    },

    /* ── 움직일 때: 새총 · 원 판정 ── */
    move(e) {
      const x = e.clientX, y = e.clientY, now = performance.now();
      this.pos = { x, y };
      if (e.pointerId != null && this.ptrs.has(e.pointerId)) this.ptrs.set(e.pointerId, { x, y });
      // ⚡ 두 손가락을 쫙 벌리면(pinch-out) 광속 워프
      if (this.pinch && this.ptrs.size >= 2 && !this.pinch.fired) {
        const [a, b] = [...this.ptrs.values()];
        const d = Math.hypot(a.x - b.x, a.y - b.y);
        if (now - this.pinch.t0 < 900 && d - this.pinch.d0 > 120) { this.pinch.fired = true; this.startWarp(); }
      }
      if (this.grab) {
        const g = this.grab, rk = g.rk;
        const dt = Math.max(8, now - g.t) / 1000;
        g.vx = (x - g.lx) / dt; g.vy = (y - g.ly) / dt;
        g.lx = x; g.ly = y; g.t = now;
        // 최근 160ms 평균 속도도 같이 (마지막 한 점만 보면 천천히 놀리다 놓을 때 약해져요)
        g.samples.push({ t: now, x, y });
        while (g.samples.length > 2 && now - g.samples[0].t > 160) g.samples.shift();
        const s0 = g.samples[0], wdt = (now - s0.t) / 1000;
        if (wdt > 0.02) { g.wvx = (x - s0.x) / wdt; g.wvy = (y - s0.y) / wdt; }
        rk.x = Math.max(rk.r, Math.min(FX.w - rk.r, x));
        rk.y = Math.max(rk.r, Math.min(FX.h - rk.r, y));
        rk.vx = 0; rk.vy = 0; rk.rot += dt * 1.2;
        // 끌고 있는 동안 손끝에 불티가 튀어요
        if (now - (this._lastSpark || 0) > 26) {
          this._lastSpark = now;
          FX.spark(rk.x + fxRand(-3, 3), rk.y + fxRand(-3, 3), fxRand(-.6, .6), fxRand(-.6, .6), 'fire', fxRand(18, 46));
        }
        return;
      }
      const R = this.ring;
      if (!R || R.fired || !R.ok) {
        // ✨ 별자리 잇기: 원 제스처가 아닌 보통 스와이프면 지나간 별들을 가늘게 이어 줘요
        if (this.pdown && now - (this.starT || 0) > 45) { this.starT = now; this.noteStar(x, y); }
        if (!R || R.fired) return;
      }
      const P = R.pts;
      const last = P[P.length - 1];
      if (last && Math.hypot(x - last.x, y - last.y) < 1.6) return;
      // 🖐 손 시뮬레이션 커서는 1~3px씩 떨려요: 점을 아주 살짝 늑여(0.7) 원 판정이 흔들리지 않게 해요
      const sm = R.sm || (R.sm = { x, y });
      sm.x += (x - sm.x) * 0.7; sm.y += (y - sm.y) * 0.7;
      P.push({ x: sm.x, y: sm.y });
      if (P.length > 240) P.shift();          // v1.0.10: 120 → 240 (천천히 큰 원을 그려도 각도가 잘리지 않게)
      // 원의 중심·반지름: 점들에 가장 잘 맞는 원(최소자승) — 손으로 대충 그려도 중심이 잡혀요
      const c = fitCircle(P) || (R.c || { x, y });
      R.c = c;
      let rmin = 1e9, rmax = 0, sum = 0, len = 0;
      for (let i = 0; i < P.length; i++) {
        const p = P[i];
        const d = Math.hypot(p.x - c.x, p.y - c.y);
        sum += d; if (d < rmin) rmin = d; if (d > rmax) rmax = d;
        if (i > 0) len += Math.hypot(p.x - P[i - 1].x, p.y - P[i - 1].y);
      }
      const rmean = sum / P.length;
      const lim = Math.min(FX.w, FX.h) * 0.50;
      // v1.0.10: 손으로 그린 원은 찌그러지고 반경이 흔들려요 → 작은 원(12px~)도, 꾀 찌그러진 원도 받아요
      // v1.0.12: 곧게 그은 끌기는 최소자승 원에서 '반지름이 아주 큰 원'으로 맞아떨어져요.
      //   진짜 원은 지나간 길이(L)가 반지름의 3배 이상이에요(반바퀴 3.1 · 한바퀴 6.3) — 직선은 2배를 못 넘어요.
      R.len = len;
      R.ok = rmean > 12 && rmean < lim && (rmax - rmin) < Math.max(46, rmean * 1.05) && len >= rmean * 2.6;
      if (R.ok) R.okAt = now;                 // 방금 원 모양이었나 (한두 프레임 흔들려도 이어서 세요)
      // 누적 각도
      let acc = 0;
      for (let i = 1; i < P.length; i++) {
        const a1 = Math.atan2(P[i - 1].y - c.y, P[i - 1].x - c.x);
        const a2 = Math.atan2(P[i].y - c.y, P[i].x - c.x);
        let d = a2 - a1;
        while (d > Math.PI) d -= 6.2832; while (d < -Math.PI) d += 6.2832;
        // 🛡 한 걸음에 60° 넘게 튀는 건 원을 그린 게 아니라 중심을 가로지른 것(좌우 낙서·손 떨림)이에요.
        //    진짜 원은 30fps 로 빨라도 한 걸음 20° 안쪽이라, 이 문턱을 넘는 조각은 세지 않아요.
        if (Math.abs(d) < 1.05) acc += d;
      }
      // 🛡 (v1.0.12) '곧게 그은 끌기'를 원으로 오인하던 문제: 점들이 한 줄로 늘어서도 최소자승 원은
      //   반지름 20~70px 로 잘 맞고 각도만 180° 넘게 쌓여요. 그래서 **끝점이 시작점 근처로 돌아온 '닫힌 원'만**
      //   원으로 인정해요. 이게 없으면 페이지를 옆으로 끌 때마다 '원 그리기'로 잠겨 페이지가 안 넘어갔어요.
      R.closed = P.length >= 8 && Math.hypot(P[0].x - sm.x, P[0].y - sm.y) <= Math.max(26, rmean * 1.25);
      R.acc = acc; R.r = rmean; R.cx = c.x; R.cy = c.y;
      R.armed = R.ok && R.closed && Math.abs(acc) > 1.6;
      // 한두 프레임 원 판정이 흔들려도(손 떨림) 방금까지 원이었으면 계속 세요 (okAt 기억 0.45초)
      const ringOk = (R.ok || (R.okAt && now - R.okAt < 450)) && R.closed;
      if (ringOk && Math.abs(acc) >= this.TURN && now - this.cool > 900) {
        R.fired = true;
        const rr = Math.max(30, Math.min(74, rmean * 0.5));
        this.hole(c.x, c.y, rr);
      }
    },

    /* ── 손을 뗈 때: 새총 발사 ── */
    up(e) {
      this.pdown = false;
      if (e && e.pointerId != null) { this.ptrs.delete(e.pointerId); if (this.ptrs.size < 2) this.pinch = null; }
      if (this.grab) {
        const g = this.grab, rk = g.rk;
        const vx = g.wvx != null && Math.abs(g.wvx) > Math.abs(g.vx) ? g.wvx : g.vx;
        const vy = g.wvy != null && Math.abs(g.wvy) > Math.abs(g.vy) ? g.wvy : g.vy;
        const sp = Math.hypot(vx, vy);
        if (sp > 12) {
          // 🐢 세게 던져도 아주 느긋하게 떠가요 (최고 속도 = FX.vmax() — 🔒 놀이 고정 중엔 빠르게)
          const k = Math.min(1.2, 0.5 + sp / 2400);
          const cap = FX.vmax();
          rk.vx = Math.max(-cap, Math.min(cap, vx * k));
          rk.vy = Math.max(-cap, Math.min(cap, vy * k));
          rk.hot = 1.5;
          rk.live = performance.now();           // 내가 던진 운석 (🔒 놀이에서 표적·골인 점수)
          this.thrown++;
          try { if (window.Native && Native.haptic) Native.haptic(1); } catch (err) { }
        } else { rk.vx = 0; rk.vy = 0; rk.hot = Math.min(rk.hot || 0, .4); }
        this.grab = null;
        setTimeout(() => { this.suppressTap = false; }, 260);
        return;
      }
      this.ring = null;
    },
    cancel(e) {
      this.pdown = false; this.grab = null; this.ring = null;
      this.suppressTap = false;                 // 취소된 손이 '다음 탭 무시'를 남기지 않게
      if (e && e.pointerId != null) this.ptrs.delete(e.pointerId);
      this.pinch = null;
    },

    /* ── ⚡ 광속 워프 (두 손가락 벌리기) ── */
    startWarp() {
      const now = performance.now();
      if (this.warp.t >= 0 && now - this.warp.t < this.warp.life * 1000) return;
      this.warp = { t: now, life: 1.25 };
      this.blasts++;
      this.waves.push({ x: FX.w / 2, y: FX.h / 2, t: 0, life: .9, power: 1.6, color: 'white' });
      try { if (window.Native && Native.haptic) Native.haptic(2); } catch (err) { }
    },
    /* 0..1 — 워프 세기 (은하수·별빛이 선으로 늘어나요) */
    warpK() {
      if (this.warp.t < 0) return 0;
      const p = (performance.now() - this.warp.t) / (this.warp.life * 1000);
      if (p >= 1) { this.warp.t = -1; return 0; }
      return Math.sin(Math.PI * Math.pow(p, .85));
    },

    /* ── ☁️ 구름이 톡! (빙그르르 + 청록 별가루) ── */
    petPop() {
      const c = cv();
      let x = FX.w / 2, y = FX.h / 2;
      if (c && O.cx != null) {
        const r = c.getBoundingClientRect();
        x = r.left + O.cx; y = r.top + O.cy;
      }
      PET.pop = { t0: performance.now(), dir: Math.random() < .5 ? 1 : -1 };
      this.gwave(x, y);      // 🌊 가운데 구름펫을 톡 두드리면 중력파 링이 퍼져요
      const n = 26;
      for (let i = 0; i < n; i++) {
        const a = (i / n) * 6.2832 + fxRand(-.12, .12);
        this.pop.push({
          x: x + Math.cos(a) * 5, y: y + Math.sin(a) * 4,
          vx: Math.cos(a) * fxRand(70, 190), vy: Math.sin(a) * fxRand(60, 160) - 20,
          r: fxRand(.9, 2.3), life: .7 + Math.random() * .5, max: .7 + Math.random() * .5,
          tone: Math.random() < .45 ? 0 : 1, rot: a
        });
      }
      this.popCount = (this.popCount || 0) + 1;
      try { if (window.Native && Native.haptic) Native.haptic(1); } catch (err) { }
      if (typeof aurora === 'function') aurora(3600);
    },

    /* ── 🪐 정각 행성 직렬 (9개 앱이 가로 일렬로 모였다가 풀려요) ── */
    align() {
      this.al = { t: 0, life: 2.6 };
      this.aligns = (this.aligns || 0) + 1;
      try { if (window.Native && Native.haptic) Native.haptic(1); } catch (err) { }
    },
    alignK() {
      if (!this.al) return 0;
      const p = this.al.t / this.al.life;
      if (p >= 1) { this.al = null; return 0; }
      // 0.6초에 모이고, 1.2초 카메라처럼 멈췄다가, 0.8초에 스르르 풀려요
      if (p < 0.23) return Math.pow(p / 0.23, 2);
      if (p < 0.72) return 1;
      return 1 - Math.pow((p - 0.72) / 0.28, 1.6);
    },

    /* ── ✨ 밤하늘 별자리 잇기: 손가락 근처의 별을 이어 2.5초 뒤 스르르 사라져요 ── */
    noteStar(x, y) {
      const pts = this.starPts; if (!pts || !pts.length) { this.starLast = null; return; }
      const dp = this.starDpr || 1;
      const used = this.strokeStars || (this.strokeStars = new Set());
      let best = null, bd = 1e9;
      for (const p of pts) {
        if (used.has(p)) continue;                 // 한 번 이은 별은 이 획에서 다시 안 써요
        const sx = p.x / dp, sy = p.y / dp;
        const d2 = (sx - x) * (sx - x) + (sy - y) * (sy - y);
        if (d2 < bd) { bd = d2; best = p; }
      }
      if (!best || bd > 2200) { this.starLast = null; return; }
      used.add(best);
      const cur = { x: best.x / dp, y: best.y / dp };
      const L = this.starLast;
      if (L && Math.hypot(cur.x - L.x, cur.y - L.y) > 12) {
        this.links.push({ ax: L.x, ay: L.y, bx: cur.x, by: cur.y, t: 0, life: 2.5 });
        if (this.links.length > 48) this.links.shift();
      }
      this.starLast = cur;
    },
    /* ── 🕳 웜홀: 앱을 열 때 누른 자리에서 파동이 쫙 (앱 실행은 그대로 바로) ── */
    wormhole(x, y) {
      if (!this.worms) this.worms = [];
      if (this.worms.length > 4) this.worms.shift();
      this.worms.push({ x, y, t: 0, life: .52 });
    },

    /* ── 🛸 정각 우주선 지나가기 ── */
    shipPass() {
      if (this.ship && this.ship.t < this.ship.life) return;
      this.ship = { t: 0, life: 9.5, y: FX.h * (0.10 + Math.random() * 0.09), hue: Math.random() < .5 ? 0 : 1, pull: 0 };
      this.ships = (this.ships || 0) + 1;
    },
    /* 우주선의 지금 자리 (블랙홀에 끌리면 pull 만큼 아래로 휘어요) */
    shipPos() {
      const s = this.ship; if (!s) return null;
      const p = s.t / s.life;
      return { x: -70 + (FX.w + 140) * p, y: s.y + Math.sin(p * Math.PI * 2) * 5 + (s.pull || 0) };
    },

    /* ── 🕳 블랙홀 소환 ── */
    hole(x, y, r) {
      const h = {
        x, y, r: r || 36, t: 0, life: 4.8, ph: Math.random() * 6.2832, grow: 0,
        absorbed: 0, rot: 1
      };
      this.holes.push(h);
      this.cool = performance.now();
      this.holes_made++;
      this.lastSpawn = performance.now();
      // 🕳 (v1.0.16) 주변 먼지를 예전의 1/4로만 끌어 모아요 — 궤도 입자가 많아 어지럽고 잔상처럼 보였어요
      for (let i = 0; i < 18; i++) this.mkDust(h, true);
      this.waves.push({ x, y, t: 0, life: .7, power: .55, color: 'cyan' });
      try { if (window.Native && Native.haptic) Native.haptic(2); } catch (err) { }
      return h;
    },
    mkDust(h, far) {
      if (this.dust.length > 46) return;   // 🕳 (v1.0.16) 150 → 46: 소수 정예만
      const a = Math.random() * 6.2832;
      const d = h.r * (far ? 1.4 + Math.random() * 1.9 : 2.0 + Math.random() * 1.4);
      this.dust.push({
        h, a, d, r: .6 + Math.random() * 1.5,
        sp: 1.5 + Math.random() * 1.5,
        tone: Math.random() < .42 ? 0 : Math.random() < .6 ? 1 : 2,
        al: .35 + Math.random() * .5, life: 3.2 + Math.random() * 2.4
      });
    },

    /* ── 💥 빅뱅 / 충격파 ── */
    bang(x, y, power) {
      power = power || 1;
      this.bangs++;
      this.waves.push({ x, y, t: 0, life: 1.15, power: 1.35 * power, color: 'cyan' });
      this.waves.push({ x, y, t: 0, life: .82, power: .95 * power, color: 'white' });
      // 가까이 있는 먼지·운석을 사방으로 튕겨요 (멀수록 약하게)
      for (const rk of FX.rocks) {
        const dx = rk.x - x, dy = rk.y - y, d = Math.hypot(dx, dy) || 1;
        const k = Math.max(0, 1 - d / 420);
        if (k <= 0) continue;
        const push = 620 * k * power;
        rk.vx += dx / d * push; rk.vy += dy / d * push;
        rk.hot = Math.max(rk.hot || 0, .5);
      }
      for (let i = 0; i < 26; i++) {
        const a = Math.random() * 6.2832, sp = fxRand(90, 420) * power;
        FX.spark(x, y, Math.cos(a), Math.sin(a), i < 8 ? 'fire' : 'dust', sp);
      }
      for (let i = 0; i < 5; i++) FX.flashes.push({ x: x + fxRand(-4, 4), y: y + fxRand(-4, 4), t: 0, life: .22 + Math.random() * .2, r: 10 + Math.random() * 16, core: false });
      FX.flashes.push({ x, y, t: 0, life: .34, r: 26 * power, core: true });
      try { if (window.Native && Native.haptic) Native.haptic(2); } catch (err) { }
    },

    /* ── 매 프레임 ── */
    step(dt) {
      const t0 = performance.now();
      // 기울기 스무딩
      this.tilt.x += (this.tilt.tx - this.tilt.x) * Math.min(1, dt * 4);
      this.tilt.y += (this.tilt.ty - this.tilt.y) * Math.min(1, dt * 4);
      this.applyTilt();

      for (const h of this.holes) {
        h.t += dt;
        h.grow = Math.min(1, h.grow + dt * 2.6);
        h.ph += dt * .9;
        // 손가락을 대고 있으면 조금 더 오래 머물러요
        if (this.pdown && Math.hypot(this.pos.x - h.x, this.pos.y - h.y) < 180) h.life = Math.max(h.life, .9);
        h.life -= dt;
        // 가끔 새 먼지가 성긴 곳에서 빨려 들어와요
        if (Math.random() < dt * 7) this.mkDust(h, false);   // v1.0.16: 26 → 7 (성기게, 깔끔하게)
        // 운석을 중력으로 끌어요 (나선으로 휘도록 접선 성분도 조금)
        for (const rk of FX.rocks) {
          if (rk.dead) continue;
          const dx = h.x - rk.x, dy = h.y - rk.y, d = Math.hypot(dx, dy) || 1;
          if (d > h.r * 9) continue;
          const pull = 14000 / Math.max(900, d * d) * (1 + 90 / d);
          const nx = dx / d, ny = dy / d;
          // 🌀 소용돌이: 안쪽으로 당기는 힘 + 회전(접선) 방향을 크게 줘 나선으로 감겨 들어가요
          const spin = pull * (1.15 + 0.45 * (1 - Math.min(1, d / Math.max(1, h.r * 9))));
          rk.vx += (nx * pull - ny * spin) * dt;
          rk.vy += (ny * pull + nx * spin) * dt;
          rk.hot = Math.max(rk.hot || 0, .35);
          if (d < h.r * .95) {
            rk.dead = true; h.absorbed++; this.eaten++;
            try { if (ARC.on) ARC.goal(h, rk); } catch (e) { }   // 🕳️ GOAL! (놀이 고정 중에만 점수)
            // 사건의 지평선 '테두리'에서 불똥이 튀어요 (검은 원 안에 흰 고리가 생기지 않게)
            const ea = Math.atan2(rk.y - h.y, rk.x - h.x);
            for (let i = 0; i < 3; i++) FX.spark(h.x + Math.cos(ea) * h.r * .96, h.y + Math.sin(ea) * h.r * .72,
                Math.cos(ea) * .6 + fxRand(-1, 1), Math.sin(ea) * .6 + fxRand(-1, 1), 'fire', fxRand(50, 130));
          }
        }
        // 🪐 떠다니는 행성도 중력에 끌려 휘어 들어가요 (무거워서 더 세게, 들어가면 터져요)
        for (const pl of FX.planets) {
          if (pl.dead) continue;
          const dx = h.x - pl.x, dy = h.y - pl.y, d = Math.hypot(dx, dy) || 1;
          if (d > h.r * 14) continue;
          const pull = 5200 / Math.max(1200, d * d) * (1 + 80 / d);
          const nx = dx / d, ny = dy / d;
          pl.vx += (nx * pull - ny * pull * .55) * dt;
          pl.vy += (ny * pull + nx * pull * .55) * dt;
          pl.hot = 1;
          if (d < h.r * 1.2) {
            FX.explodePlanet(pl); h.absorbed++; this.eaten++;
            this.waves.push({ x: h.x, y: h.y, t: 0, life: .5, power: .7, color: 'amber' });
          }
        }
        // 빨려 들어오는 먼지는 나선으로
        for (const p of this.dust) {
          if (p.h !== h) continue;
          const k = Math.max(.12, Math.min(1, h.r / p.d));
          p.d -= (30 + 150 * k * k) * dt;
          p.a += (2.2 + 3.6 * k) * dt * p.sp * .5;
          p.life -= dt;
          if (p.d <= h.r * .98) {
            p.d = -1;
            h.absorbed++; this.eaten++;
            if (Math.random() < .18) {   // v1.0.16: .32 → .18 (불똥도 줄여요)
              const ea = p.a;
              FX.spark(h.x + Math.cos(ea) * h.r * .98, h.y + Math.sin(ea) * h.r * .74,
                Math.cos(ea + 1.4) * .5, Math.sin(ea + 1.4) * .5, 'fire', fxRand(40, 90));
            }
          }
        }
        if (h.life <= 0) this.collapse(h);
      }
      // 🕳🕳 블랙홀 두 개가 만나면 → 💥 초신성 (화면이 흔들리고 사방으로 터져요)
      if (this.holes.length > 1) {
        for (let i = 0; i < this.holes.length; i++) {
          for (let j = i + 1; j < this.holes.length; j++) {
            const a = this.holes[i], b = this.holes[j];
            if (!a || !b || a.dead || b.dead) continue;
            if (Math.hypot(a.x - b.x, a.y - b.y) < (a.r + b.r) * 0.95) { this.supernova(a, b); break; }
          }
        }
      }
      if (this.holes.some(h => h.dead || h.life <= 0)) this.holes = this.holes.filter(h => !h.dead && h.life > 0);
      this.dust = this.dust.filter(p => p.d > 0 && p.life > 0);

      // ✨ 별자리 선은 2.5초 동안 천천히 사라져요
      if (this.links.length) {
        for (const L of this.links) L.t += dt;
        this.links = this.links.filter(L => L.t < L.life);
      }

      // 충격파
      for (const w of this.waves) w.t += dt;
      this.waves = this.waves.filter(w => w.t < w.life);
      // 🌊 중력파 링은 조용히 퍼지다 사라져요
      if (this.gw && this.gw.length) {
        for (const r of this.gw) r.t += dt;
        const keep = [];
        for (const r of this.gw) { if (r.t < r.life) keep.push(r); else if (this.gwPool.length < 12) this.gwPool.push(r); }
        this.gw = keep;
      }

      // 🕳 웜홀 · 🛸 우주선
      if (this.worms && this.worms.length) {
        for (const w of this.worms) w.t += dt;
        this.worms = this.worms.filter(w => w.t < w.life);
      }
      if (this.ship) {
        this.ship.t += dt;
        // 🕳 블랙홀이 가까우면 지나가던 우주선도 휘어 들어가 사라져요
        const sp = this.shipPos();
        if (sp) {
          for (const h of this.holes) {
            const dx = h.x - sp.x, dy = h.y - sp.y, d = Math.hypot(dx, dy) || 1;
            if (d > h.r * 9) continue;
            this.ship.pull += (dy / d) * (220 / Math.max(1, d / 50)) * dt;
            this.ship.pull *= (1 - Math.min(.9, dt * 1.4));
            if (d < h.r * 1.7) {
              this.ship = null; h.absorbed++; this.eaten++;
              this.waves.push({ x: h.x, y: h.y, t: 0, life: .45, power: .6, color: 'amber' });
              for (let i = 0; i < 8; i++) FX.spark(h.x + fxRand(-4, 4), h.y + fxRand(-4, 4), fxRand(-1, 1), fxRand(-1, 1), 'dust', fxRand(50, 130));
              break;
            }
          }
        }
        if (this.ship && this.ship.t >= this.ship.life) this.ship = null;
      }
      if (this.al) this.al.t += dt;
      // ☄️ 태양풍 혜성 (가끔, 구름펫의 바깥쪽으로 이온 꼬리를 뻗어요)
      if (this.comet) {
        this.comet.t += dt;
        const c = this.comet;
        c.x += c.vx * dt; c.y += c.vy * dt;
        if (c.t > c.life || c.x < -80 || c.x > FX.w + 80 || c.y < -80 || c.y > FX.h + 80) this.comet = null;
      } else {
        this.nextComet = this.nextComet || (performance.now() + 12000 + Math.random() * 20000);
        if (performance.now() > this.nextComet && !document.hidden) {
          this.nextComet = performance.now() + 26000 + Math.random() * 34000;
          const fromLeft = Math.random() < .5;
          const y = FX.h * (0.10 + Math.random() * 0.55);
          const sp = 58 + Math.random() * 42;
          this.comet = {
            x: fromLeft ? -40 : FX.w + 40, y, t: 0, life: 16,
            vx: fromLeft ? sp : -sp * .85, vy: (Math.random() - .5) * 34
          };
          this.comets = (this.comets || 0) + 1;
        }
      }

      // ☁️ 구름이 톡! 별가루
      for (const p of this.pop) {
        p.x += p.vx * dt; p.y += p.vy * dt;
        p.vx *= (1 - dt * 1.6); p.vy *= (1 - dt * 1.6); p.vy -= 26 * dt;
        p.life -= dt;
      }
      if (this.pop.length) this.pop = this.pop.filter(p => p.life > 0);

      // 기울기로 운석에 미세 중력
      if (this.tilt.live) {
        for (const rk of FX.rocks) {
          if (rk.dead || rk === (this.grab && this.grab.rk)) continue;
          rk.vx += this.tilt.x * 11 * dt;
          rk.vy += this.tilt.y * 11 * dt;
        }
      }
      this.cost = this.cost ? this.cost * .9 + (performance.now() - t0) * .1 : (performance.now() - t0);
    },

    /* 블랙홀이 사라질 때: 남은 먼지를 **즉시 버리고** 작은 충격파만 남겨요 (v1.0.16: 잔상 0)
       예전에는 먼지를 바깥으로 튕겨 불꽃으로 바꿨어요 — 그 꼬리 입자가 배경에 오래 남아
       '블랙홀이 사라진 뒤에도 주변이 계속 도는' 것처럼 보였어요. */
    collapse(h) {
      this.waves.push({ x: h.x, y: h.y, t: 0, life: .85, power: 1.0, color: 'amber' });
      // 공전·흡수 입자는 **그 자리에서 끝**이에요 (재생·잔상 없음)
      this.dust = this.dust.filter(p => p.h !== h);
      h.dust = 0;
      for (const rk of FX.rocks) {
        const dx = rk.x - h.x, dy = rk.y - h.y, d = Math.hypot(dx, dy) || 1;
        if (d > h.r * 7) continue;
        const k = Math.max(0, 1 - d / (h.r * 7));
        rk.vx += dx / d * 260 * k; rk.vy += dy / d * 260 * k;
        rk.hot = Math.max(rk.hot || 0, .4);
      }
      try { if (window.Native && Native.haptic) Native.haptic(1); } catch (err) { }
    },

    /** 🧹 (v1.0.16) 블랙홀·공전 입자·충격파를 한 번에 비워요 (잠금 해제·화면 끌 때 잔상 0) */
    flush() {
      this.dust.length = 0;
      this.holes.length = 0;
      this.waves.length = 0;
      try { if (this.gw) this.gw.length = 0; } catch (e) { }
      return this;
    },

    /* 🕳🕳💥 초신성: 블랙홀 두 개가 만나면 하나로 터져요 (화면 흔들림 + 크게 퍼지는 빛) */
    supernova(a, b) {
      if (!a || !b || a.dead || b.dead) return;
      const x = (a.x + b.x) / 2, y = (a.y + b.y) / 2;
      const R = Math.max(a.r, b.r);
      a.dead = b.dead = true;
      this.supernovae = (this.supernovae || 0) + 1;
      this.holes = this.holes.filter(h => h !== a && h !== b);
      this.dust = this.dust.filter(p => p.h !== a && p.h !== b);   // 🧹 공전 입자도 즉시 비움 (v1.0.16)
      FX.shake(1.25);
      FX.boom(x, y, R * 2.6);
      this.waves.push({ x, y, t: 0, life: 1.15, power: 1.55, color: 'white' });
      this.waves.push({ x, y, t: 0, life: 1.45, power: 2.0, color: 'cyan' });
      this.waves.push({ x, y, t: 0, life: .85, power: 1.1, color: 'amber' });
      for (let i = 0; i < 46; i++) {
        const ang = Math.random() * 6.2832, sp = fxRand(140, 620);
        FX.spark(x, y, Math.cos(ang), Math.sin(ang), i < 16 ? 'fire' : 'dust', sp);
      }
      // 주변 운석은 강하게 밖으로 날려 보내요 (속도 상한은 그대로)
      for (const rk of FX.rocks) {
        const dx = rk.x - x, dy = rk.y - y, d = Math.hypot(dx, dy) || 1;
        const k = Math.max(0, 1 - d / (R * 11));
        if (k <= 0) continue;
        rk.vx += dx / d * 900 * k; rk.vy += dy / d * 900 * k;
        rk.hot = 1;
      }
      // 빨려들던 먼지도 사방으로 흔들어 보내요
      for (const p of this.dust) { if (p.h === a || p.h === b) p.d = -1; }
      try { if (window.Native && Native.haptic) Native.haptic(3); } catch (err) { }
    },

    /* 🌊 중력파 링: 구름펫을 톡 두드리면 시공간 파동이 둥글게 퍼져요 (가벼운 풀링) */
    gwave(x, y) {
      if (!this.gw) this.gw = [];
      if (!this.gwPool) this.gwPool = [];
      if (x == null) {
        const c = cv();
        x = FX.w / 2; y = FX.h / 2;
        if (c && O.cx != null) { const r = c.getBoundingClientRect(); x = r.left + O.cx; y = r.top + O.cy; }
      }
      for (let i = 0; i < 2; i++) {
        const r = this.gwPool.pop() || {};
        r.x = x; r.y = y; r.t = -i * 0.14; r.life = 1.15 + i * 0.3; r.pow = 1 - i * 0.32;
        this.gw.push(r);
      }
      if (this.gw.length > 6) {
        const drop = this.gw.splice(0, this.gw.length - 6);
        for (const d of drop) if (this.gwPool.length < 12) this.gwPool.push(d);
      }
      // 주변 미세 입자가 링을 따라 살짝 일렁여요 (아주 적은 수만)
      for (let i = 0; i < 10; i++) {
        const a = Math.random() * 6.2832, d = 12 + Math.random() * 26;
        FX.spark(x + Math.cos(a) * d, y + Math.sin(a) * d, Math.cos(a) * .5, Math.sin(a) * .5, 'dust', fxRand(18, 44));
      }
      try { if (window.Native && Native.haptic) Native.haptic(1); } catch (err) { }
    },

    /* ── 그리기 ── */
    draw(g) {
      // 1) 원을 그리는 중이면 손끝 궤적을 옅게 (무엇을 하려는지 보이게)
      const R = this.ring;
      if (R && !R.fired && R.pts.length > 4) {
        const P = R.pts, n = Math.min(P.length, 44), s0 = P.length - n;
        g.save();
        g.lineWidth = R.armed ? 2.4 : 1.4;
        for (let i = 1; i < n; i++) {
          const k = i / n;
          g.strokeStyle = R.armed ? 'rgba(120,244,238,' + (0.10 + 0.55 * k) + ')' : 'rgba(150,220,255,' + (0.05 + 0.22 * k) + ')';
          g.beginPath(); g.moveTo(P[s0 + i - 1].x, P[s0 + i - 1].y); g.lineTo(P[s0 + i].x, P[s0 + i].y); g.stroke();
        }
        g.restore();
        if (R.armed && R.cx != null) {
          // 조금만 더 돌리면 열린다는 표시 (가운데에 옅은 원)
          const k = Math.min(1, Math.abs(R.acc) / this.TURN);
          g.save(); g.globalAlpha = .55;
          g.strokeStyle = 'rgba(150,246,240,' + (.25 + .5 * k) + ')'; g.lineWidth = 2;
          g.beginPath(); g.arc(R.cx, R.cy, Math.max(10, R.r * .55), -1.5708, -1.5708 + 6.2832 * k); g.stroke();
          g.restore();
        }
      }

      // 2) 블랙홀
      for (const h of this.holes) this.drawHole(g, h);

      // 3) 빨려 들어오는 먼지 (나선 궤도)
      if (this.dust.length) {
        g.save(); g.globalCompositeOperation = 'lighter';
        const tone = ['rgba(255,214,150,', 'rgba(255,246,226,', 'rgba(140,236,255,'];
      for (let i = 0; i < this.dust.length; i++) {
        const p = this.dust[i];
        if (!p || !p.h || p.h.dead || p.h.life <= 0 || p.d <= 0) continue;   // 🧹 죽은 블랙홀의 입자는 그리지 않아요
        const h = p.h;
          const k = Math.max(0, Math.min(1, h.r / p.d));
          if (p.d <= 0) continue;
          const x = h.x + Math.cos(p.a) * p.d, y = h.y + Math.sin(p.a) * p.d * (0.55 + 0.3 * k);
          const al = p.al * (0.35 + 0.65 * k);
          // 꼬리 (진행 방향 반대로 짧게)
          const ta = p.a - 0.30, td = p.d + 2 + 4 * k;
          const tx = h.x + Math.cos(ta) * td, ty = h.y + Math.sin(ta) * td * (0.55 + 0.3 * k);
          g.strokeStyle = tone[p.tone] + (al * .55) + ')';
          g.lineWidth = p.r * .9;
          g.beginPath(); g.moveTo(tx, ty); g.lineTo(x, y); g.stroke();
          g.fillStyle = tone[p.tone] + al + ')';
          g.beginPath(); g.arc(x, y, p.r, 0, 6.283); g.fill();
        }
        g.restore();
      }

      // 4) 충격파 고리
      for (const w of this.waves) {
        const k = w.t / w.life, e = 1 - Math.pow(1 - k, 2.4);
        const rad = (w.color === 'white' ? 300 : 460) * w.power * e + 8;
        const a = (1 - k) * (w.color === 'white' ? .55 : .75);
        g.save(); g.globalCompositeOperation = 'lighter';
        for (let i = 0; i < 3; i++) {
          const rr = rad * (1 - i * 0.16);
          if (rr <= 2) continue;
          g.strokeStyle = w.color === 'amber' ? 'rgba(255,206,140,' + (a * (0.45 - i * 0.12)) + ')' : 'rgba(' + (i === 1 ? '190,250,255' : '120,238,235') + ',' + (a * (0.52 - i * 0.14)) + ')';
          g.lineWidth = (3.4 - i * 0.9) * (1 - k) + .5;
          g.beginPath(); g.arc(w.x, w.y, rr, 0, 6.283); g.stroke();
        }
        // 중심 섬광
        if (k < .3) {
          const rr = 30 * w.power * (1 - k / .3) + 6;
          const gr = g.createRadialGradient(w.x, w.y, 0, w.x, w.y, rr * 2.4);
          gr.addColorStop(0, 'rgba(255,255,255,' + (1 - k / .3) * .8 + ')');
          gr.addColorStop(.4, 'rgba(150,244,240,' + (1 - k / .3) * .45 + ')');
          gr.addColorStop(1, 'rgba(120,200,255,0)');
          g.fillStyle = gr; g.beginPath(); g.arc(w.x, w.y, rr * 2.4, 0, 6.283); g.fill();
        }
        g.restore();
      }

      // 5) 🌊 중력파 링 (구름펫을 톡 두드리면 시공간 파동이 둥글게 퍼져요 — 얇은 청록 링 두 줄)
      if (this.gw && this.gw.length) {
        g.save(); g.globalCompositeOperation = 'lighter';
        for (const r of this.gw) {
          if (r.t < 0) continue;
          const k = r.t / r.life, e = 1 - Math.pow(1 - k, 2.4);
          const rad = 12 + e * Math.min(FX.w, FX.h) * 0.60 * r.pow;
          const al = (1 - k) * (1 - k) * .62 * r.pow;
          if (al < .01) continue;
          g.strokeStyle = 'rgba(120,242,235,' + al + ')';
          g.lineWidth = Math.max(.7, 2.1 * (1 - k) * r.pow);
          g.beginPath(); g.arc(r.x, r.y, rad, 0, 6.283); g.stroke();
          g.strokeStyle = 'rgba(200,255,250,' + (al * .38) + ')';
          g.lineWidth = Math.max(.6, 6.5 * (1 - k) * r.pow);
          g.beginPath(); g.arc(r.x, r.y, rad * .982, 0, 6.283); g.stroke();
        }
        g.restore();
      }

      // 5) ☁️ 구름이 톡! 별가루 (청록·하늘)
      if (this.pop.length) {
        g.save(); g.globalCompositeOperation = 'lighter';
        for (const p of this.pop) {
          const k = Math.max(0, p.life / p.max);
          const al = Math.min(1, k * 1.6);
          const col = p.tone === 0 ? 'rgba(150,250,240,' : 'rgba(160,210,255,';
          g.fillStyle = col + (al * .5) + ')';
          g.beginPath(); g.arc(p.x, p.y, p.r * 2.6, 0, 6.283); g.fill();
          g.fillStyle = 'rgba(255,255,255,' + al + ')';
          // 네 갈래 작은 별
          g.save(); g.translate(p.x, p.y); g.rotate(p.rot + p.life * 2);
          for (let i = 0; i < 2; i++) {
            g.rotate(Math.PI / 2);
            g.beginPath(); g.moveTo(0, -p.r * 2.1); g.lineTo(p.r * .5, 0); g.lineTo(0, p.r * 2.1); g.lineTo(-p.r * .5, 0); g.closePath(); g.fill();
          }
          g.restore();
        }
        g.restore();
      }

      // 6) 🕳 웜홀 (앱을 열 때 쫙 퍼지는 시안·보라 파동)
      if (this.worms && this.worms.length) {
        for (const w of this.worms) {
          const k = w.t / w.life;
          g.save(); g.globalCompositeOperation = 'lighter';
          for (let i = 0; i < 3; i++) {
            const rr = Math.max(1, (42 - 36 * k) * (1 - i * 0.2) + i * 8);
            const a = (1 - k) * (0.55 - i * 0.13);
            g.strokeStyle = i === 0 ? 'rgba(125,246,255,' + a + ')' : i === 1 ? 'rgba(152,150,255,' + (a * .85) + ')' : 'rgba(212,250,255,' + (a * .6) + ')';
            g.lineWidth = 2.4 - i * 0.5;
            g.beginPath(); g.arc(w.x, w.y, rr, 0, 6.283); g.stroke();
          }
          for (let i = 0; i < 5; i++) {
            const a = i * 1.2566 + k * 2.4, d = Math.max(2, 36 * (1 - k) + 4);
            g.fillStyle = 'rgba(224,255,255,' + ((1 - k) * .85) + ')';
            g.beginPath(); g.arc(w.x + Math.cos(a) * d, w.y + Math.sin(a) * d, 1.7, 0, 6.283); g.fill();
          }
          g.restore();
        }
      }

      // 9) ✨ 별자리 선 (가늘고 반짝이며 2.5초 뒤 사라져요)
      if (this.links.length) {
        g.save(); g.globalCompositeOperation = 'lighter';
        for (const L of this.links) {
          const k = 1 - L.t / L.life;
          const al = Math.min(1, k * 1.4) * .5;
          g.strokeStyle = 'rgba(190,240,255,' + al + ')';
          g.lineWidth = .9 + .7 * k;
          g.beginPath(); g.moveTo(L.ax, L.ay); g.lineTo(L.bx, L.by); g.stroke();
          g.fillStyle = 'rgba(255,255,255,' + (al * 1.5) + ')';
          g.beginPath(); g.arc(L.bx, L.by, 1.5 * k + .5, 0, 6.283); g.fill();
        }
        g.restore();
      }

      // 8) ☄️ 태양풍 혜성 — 꼬리는 항상 가운데(구름펫)의 바깥쪽으로
      if (this.comet) {
        const c = this.comet;
        let cx0 = FX.w / 2, cy0 = FX.h * 0.48;
        const cc = cv();
        if (cc && O.cx != null) { const r = cc.getBoundingClientRect(); cx0 = r.left + O.cx; cy0 = r.top + O.cy; }
        const dx = c.x - cx0, dy = c.y - cy0, d = Math.hypot(dx, dy) || 1;
        const ux = dx / d, uy = dy / d;
        g.save(); g.globalCompositeOperation = 'lighter';
        // 이온 꼬리: 짧은 선분 10개 (가벼워요)
        for (let i = 1; i <= 10; i++) {
          const k = i / 10;
          const tx = c.x + ux * k * (26 + 54 * k), ty = c.y + uy * k * (26 + 54 * k);
          const al = (1 - k) * .62;
          g.strokeStyle = i % 3 === 0 ? 'rgba(150,255,230,' + al + ')' : 'rgba(120,220,255,' + al + ')';
          g.lineWidth = Math.max(.8, 2.4 * (1 - k));
          g.beginPath(); g.moveTo(c.x + ux * k * 20, c.y + uy * k * 20); g.lineTo(tx, ty); g.stroke();
        }
        const hg = g.createRadialGradient(c.x, c.y, 0, c.x, c.y, 14);
        hg.addColorStop(0, 'rgba(255,255,255,.95)'); hg.addColorStop(.4, 'rgba(190,250,255,.55)'); hg.addColorStop(1, 'rgba(120,220,255,0)');
        g.fillStyle = hg; g.beginPath(); g.arc(c.x, c.y, 14, 0, 6.283); g.fill();
        g.restore();
      }

      // 7) 🛸 정각 우주선 (얇은 궤적을 남기며 상단을 가로질러요 · 블랙홀이 있으면 휘어 들어가요)
      if (this.ship) {
        const s = this.ship, p = s.t / s.life, pos = this.shipPos() || { x: 0, y: 0 };
        const x = pos.x, y = pos.y;
        const fade = Math.min(1, Math.min(p, 1 - p) * 6);
        g.save(); g.globalCompositeOperation = 'lighter'; g.globalAlpha = fade;
        const tr = 110 + 40 * Math.sin(p * 9);
        const lg = g.createLinearGradient(x - tr, y, x, y);
        lg.addColorStop(0, 'rgba(120,230,255,0)');
        lg.addColorStop(.55, 'rgba(150,240,255,.32)');
        lg.addColorStop(1, 'rgba(240,255,255,.9)');
        g.strokeStyle = lg; g.lineWidth = 1.8;
        g.beginPath(); g.moveTo(x - tr, y + 1.5); g.lineTo(x, y); g.stroke();
        g.fillStyle = 'rgba(244,253,255,.96)';
        g.beginPath(); g.ellipse(x, y, 7, 3.1, 0, 0, 6.283); g.fill();
        g.fillStyle = 'rgba(120,220,255,.9)';
        g.beginPath(); g.ellipse(x - 3.6, y - 2.4, 3, 1.5, 0, 0, 6.283); g.fill();
        const eg = g.createRadialGradient(x - 9, y, 0, x - 9, y, 11);
        eg.addColorStop(0, 'rgba(205,250,255,.9)'); eg.addColorStop(1, 'rgba(80,180,255,0)');
        g.fillStyle = eg; g.beginPath(); g.arc(x - 9, y, 11, 0, 6.283); g.fill();
        g.restore();
      }
    },

    drawHole(g, h) {
      const s = 0.35 + 0.65 * h.grow;
      const r = h.r * s;
      const x = h.x, y = h.y;
      // 그라데이션은 크기가 바뀔 때만 새로 (매 프레임 만들면 소프트웨어 렌더링에서 느려요)
      if (!h.grad || Math.abs((h.gr || 0) - r) > .6) {
        h.gr = r;
        const halo = g.createRadialGradient(0, 0, r * .9, 0, 0, r * 3.1);
        halo.addColorStop(0, 'rgba(255,196,120,.30)');
        halo.addColorStop(.45, 'rgba(255,150,70,.11)');
        halo.addColorStop(1, 'rgba(120,60,20,0)');
        h.grad = { halo };
      }
      g.save();
      g.globalCompositeOperation = 'lighter';
      g.translate(x, y);
      g.fillStyle = h.grad.halo;
      g.beginPath(); g.arc(0, 0, r * 3.1, 0, 6.283); g.fill();
      g.translate(-x, -y);
      // 강착원반: 살짝 기울어진 타원 고리 3겹이 서로 다른 속도로 돌아요 (조각 18 → 12: 더 깔끔하고 가볍게, v1.0.16)
      const spins = [[1.72, 'rgba(255,196,120,', 2.2, .55], [1.40, 'rgba(255,150,90,', 3.1, .62], [1.12, 'rgba(190,246,255,', 4.4, .8]];
      for (const [k, col, spd, al] of spins) {
        g.save(); g.translate(x, y); g.rotate(0.28);
        for (let seg = 0; seg < 12; seg++) {
          const a0 = (seg / 12) * 6.2832 + h.ph * spd * .1;
          const a1 = a0 + 6.2832 / 12 * .82;
          const hot = 0.55 + 0.45 * Math.sin(seg * 1.7 + h.ph * 2.1);
          g.strokeStyle = col + (al * hot) + ')';
          g.lineWidth = Math.max(1.4, r * .15 * (1.2 - k + .3));
          g.beginPath(); g.ellipse(0, 0, r * k, r * k * .38, 0, a0, a1); g.stroke();
        }
        g.restore();
      }
      // 사건의 지평선 (빛도 못 나오는 검은 원)
      g.globalCompositeOperation = 'source-over';
      if (!h.gradCore || Math.abs((h.grCore || 0) - r) > .6) {
        h.grCore = r;
        const core = g.createRadialGradient(x, y, 0, x, y, r);
        core.addColorStop(0, '#000000');
        core.addColorStop(.62, '#000000');
        core.addColorStop(.88, 'rgba(10,7,16,.96)');
        core.addColorStop(1, 'rgba(24,16,40,0)');
        h.gradCore = core;
      }
      g.fillStyle = h.gradCore; g.beginPath(); g.arc(x, y, r, 0, 6.283); g.fill();
      // 광자 고리 (아주 얇고 밝은 테)
      g.globalCompositeOperation = 'lighter';
      g.strokeStyle = 'rgba(255,232,190,' + (.42 + .18 * Math.sin(h.ph * 3)) + ')'; g.lineWidth = 1.6;
      g.beginPath(); g.arc(x, y, r * 1.02, 0, 6.283); g.stroke();
      g.strokeStyle = 'rgba(150,240,255,.22)'; g.lineWidth = 3.4;
      g.beginPath(); g.arc(x, y, r * 1.12, 0, 6.283); g.stroke();
      g.restore();
    },

    /* ── 🌌 폰 기울기 (자이로) ── */
    initTilt() {
      if (!('DeviceOrientationEvent' in window)) return;
      const on = e => {
        if (e.beta == null && e.gamma == null) return;
        const gx = Math.max(-1, Math.min(1, (e.gamma || 0) / 26));
        const gy = Math.max(-1, Math.min(1, ((e.beta || 0) - 40) / 26));
        this.tilt.tx = gx; this.tilt.ty = gy;
        if (!this.tilt.live) this.tilt.live = true;
      };
      try { addEventListener('deviceorientation', on, { passive: true }); } catch (e) { }
      // iOS 처럼 허락이 필요한 기기: 조용히 시도하고, 안 되면 그냥 폴백(움직임 없음)
      try {
        const DOE = window.DeviceOrientationEvent;
        if (DOE && typeof DOE.requestPermission === 'function') {
          DOE.requestPermission().then(r => { if (r !== 'granted') this.tilt.live = false; }).catch(() => { });
        }
      } catch (e) { }
    },
    applyTilt() {
      if (!this.tilt.live && Math.abs(this.tilt.x) < .01 && Math.abs(this.tilt.y) < .01) return;
      const px = Math.round(this.tilt.x * 13 * 10) / 10, py = Math.round(this.tilt.y * 11 * 10) / 10;
      if (Math.abs(px - this.tilt.px) < .2 && Math.abs(py - this.tilt.py) < .2) return;
      this.tilt.px = px; this.tilt.py = py;
      const nb = $('nebula'), st = $('stars');
      if (nb) nb.style.transform = 'translate3d(' + (px * .8) + 'px,' + (py * .8) + 'px,0) scale(1.04)';
      if (st) st.style.transform = 'translate3d(' + (px * 1.15) + 'px,' + (py * 1.15) + 'px,0)';
    }
  };

  /* ═══════════ 🔒 화면 고정 · 🏓 우주 아케이드 ═══════════
     고정(놀이 잠금)을 켜면 런처의 화면 전환 손짓(좌우 넘김·서랍·쓸어내리기)이 모두 잠기고,
     우주에서만 놀 수 있어요. 화면 고정은 lockToggle 이, 놀이 준비는 여기 ARC 가 맡아요.
     · 🏓 운석 핑퐁: 화면 아래 네온 패들이 손가락(또는 손 커서)을 묵직하게 따라와요.
        내려오는 운석을 받아치면 위로 날아가고, 위쪽에 떠 있는 소행성 표적을 깨면 점수·콤보·파티클!
     · 🕳️ 블랙홀 포켓볼: 원을 그려 만든 블랙홀(또는 저절로 뜬 골대)에 운석을 튕겨 넣으면 GOAL!
     · 🔢 타격 숫자: 패들·손·행성·골인마다 아주 작은 +점수 숫자와 가는 충격 링이 떠올라요.
     가벼움: 표적 3~5개 + 숫자 몇 개만 그려요(프레임 비용 0.1ms 아래) — 고정을 끄면 하나도 안 그려요. */
  const ARC = {
    on: false, ping: 0, hole: 0, combo: 0, comboT: 0, best: 0,
    hits: 0, goals: 0, breaks: 0, wave: 0, goalNext: 0, nextWave: 0, forced: false,
    pad: { x: 0, tx: 0, vx: 0, w: 104, y: 0, glow: 0 },
    targets: [], pops: [], rings: [],

    /* ── 🔒 켜기 / 끄기 ── */
    toggle(on) {
      on = !!on;
      if (on === this.on) return;
      this.on = on;
      this.combo = 0; this.comboT = 0;
      this.pops.length = 0; this.rings.length = 0;
      this.goalNext = 0; this.nextWave = 0;
      if (on) {
        // 별똥별·운석을 꺼 두었어도 놀이를 하려면 우주가 돌아야 해요 (끄면 원래대로)
        if (!FX.running) { this.forced = true; FX.on = true; FX.clear(); FX.seed(); FX.start(); }
        this.resize();
        this.pad.x = this.pad.tx = FX.w / 2; this.pad.vx = 0; this.pad.glow = 0;
        this.spawnTargets();
        for (const rk of FX.rocks) this.launch(rk);
        this.goalNext = performance.now() + 1500;
      } else {
        this.targets.length = 0;
        // 다시 차분한 우주로: 운석 속도를 조용한 상한 안으로 되돌려요
        const cap = FX.vmax();
        for (const rk of FX.rocks) {
          const sp = Math.hypot(rk.vx, rk.vy) || 1;
          if (sp > cap) { rk.vx = rk.vx / sp * cap; rk.vy = rk.vy / sp * cap; }
          rk.hot = 0;
        }
        try { PHY.holes = PHY.holes.filter(h => !h.goal); } catch (e) { }
        if (this.forced) { this.forced = false; FX.on = S.fxOn !== false; if (!FX.on) FX.setEnabled(false); }
      }
      this.paint();
    },
    resize() {
      const w = FX.w || window.innerWidth || 412, h = FX.h || window.innerHeight || 892;
      this.pad.w = Math.min(w * 0.48, w >= 600 ? 150 : 112);
      // 독(고정 바)을 가리지 않게 그 바로 위에 떠 있어요 — 독의 진짜 윗자리를 재서
      let baseTop = h - 96;
      try { const r = $('dock').getBoundingClientRect(); if (r.height > 20) baseTop = r.top; } catch (e) { }
      this.pad.y = Math.max(h * 0.60, baseTop - Math.max(22, Math.min(34, h * 0.035)));
      const half = this.pad.w / 2;
      if (!this.pad.x) this.pad.x = w / 2;
      this.pad.x = Math.max(half, Math.min(w - half, this.pad.x));
      this.pad.tx = Math.max(half, Math.min(w - half, this.pad.tx || w / 2));
      for (const tg of this.targets) { tg.x = Math.max(tg.r + 6, Math.min(w - tg.r - 6, tg.x)); }
    },
    /* ── 🏓 패들: 손가락·손 커서의 x 를 따라가요 ── */
    aim(x) { if (this.on && isFinite(x)) { this.pad.tx = x; this.pad.last = performance.now(); } },
    /* 손을 대고 있을 때(또는 조금 전까지 움직였을 때)만 패들이 운석을 받아쳐요 —
       가만히 두면 패들은 쉬고, 게임이 저절로 돌아가지 않아요. */
    touch(down) {
      if (!this.on) return;
      this.pad.down = !!down;
      if (down) { this.pad.last = performance.now(); }
    },
    active() { return !!(this.pad.down || (performance.now() - (this.pad.last || 0) < 3000)); },
    /* ── 🔢 타격 숫자 (놀이 중에는 내가 친 것만 숫자+점수) ── */
    dmg(x, y, n, scored) {
      if (this.on) { if (scored) this.addPts('ping', n, x, y); return; }   // 저절로 떠다니다 부딪힌 건 점수가 아니에요
      this.pop(x, y, '+' + n);
    },
    pop(x, y, txt, col, size) {
      if (this.pops.length >= 16) this.pops.shift();
      this.pops.push({ x, y, txt, col: col || 'rgba(226,250,255,', size: size || 10.5, t: 0, life: .95,
        vx: fxRand(-7, 7), vy: fxRand(-30, -18) });
    },
    ring(x, y, col, r) {
      if (this.rings.length >= 12) this.rings.shift();
      this.rings.push({ x, y, col: col || 'rgba(150,244,240,', r: r || 26, t: 0, life: .44 });
    },
    addPts(kind, base, x, y, goal) {
      const now = performance.now();
      this.combo = (now - this.comboT < 3000) ? this.combo + 1 : 1;
      this.comboT = now;
      if (this.combo > (this.best || 0)) this.best = this.combo;
      const mult = Math.min(5, this.combo);
      const pts = Math.round(base * (1 + (mult - 1) * 0.2) / 5) * 5;   // 5점 단위로 깔끔하게
      if (kind === 'hole') this.hole += pts; else this.ping += pts;
      this.pop(x, y, (goal ? 'GOAL +' : '+') + pts, goal || mult >= 3 ? 'rgba(255,228,160,' : 'rgba(226,250,255,', goal ? 11 : 10.5);
      if (this.combo >= 2) this.pop(x, y - 15, '×' + mult, 'rgba(255,214,138,', 9);
      this.ring(x, y, goal ? 'rgba(255,226,170,' : 'rgba(150,244,240,', goal ? 40 : 24);
      this.paint();
    },
    paint() {
      const a = $('arcping'), b = $('archole'), c = $('arccombo');
      if (a) a.textContent = this.ping;
      if (b) b.textContent = this.hole;
      if (c) c.textContent = this.combo >= 2 ? '×' + Math.min(5, this.combo) : '';
    },
    /* ── 🎯 위쪽 표적 (소행성 한 줄) ── */
    spawnTargets() {
      const w = FX.w || window.innerWidth || 412, h = FX.h || window.innerHeight || 892;
      const n = w >= 600 ? 5 : 3;
      this.wave = (this.wave || 0) + 1;
      this.targets = [];
      const top = h * 0.125, bandH = h * 0.075;
      for (let i = 0; i < n; i++) {
        const r = 12.5 * (w >= 600 ? 1.15 : 1) * fxRand(.92, 1.12);
        this.targets.push({
          x: w * (0.13 + 0.74 * (i + 0.5) / n) + fxRand(-9, 9),
          y: top + fxRand(0, bandH), r, hp: 2, maxHp: 2, tone: i % 3,
          vx: fxRand(-9, 9), vy: fxRand(-7, 7), rot: fxRand(0, 6.28), vr: fxRand(-.5, .5),
          top, bandH, shake: 0, hot: 0, hitT: 0, dead: false
        });
      }
      this.nextWave = 0;
    },
    hitTarget(tg, x, y) {
      if (!tg || tg.dead) return;
      const now = performance.now();
      if (now - (tg.hitT || 0) < 120) return;
      tg.hitT = now; tg.hp -= 1; tg.shake = 1; tg.hot = 1;
      if (tg.hp > 0) {
        this.addPts('ping', 25, x, y);
        FX.flashes.push({ x, y, t: 0, life: .2, r: tg.r * .8 });
        for (let i = 0; i < 6; i++) FX.spark(x, y, fxRand(-1, 1), fxRand(-1, 1), 'dust', fxRand(50, 110));
        try { if (window.Native && Native.haptic) Native.haptic(1); } catch (e) { }
      } else {
        tg.dead = true; this.breaks++;
        this.addPts('ping', 60, x, y);
        FX.boom(tg.x, tg.y, tg.r * .9);
        this.ring(tg.x, tg.y, 'rgba(255,226,150,', tg.r * 1.8);
        try { if (window.Native && Native.haptic) Native.haptic(2); } catch (e) { }
      }
    },
    /* ── 🕳️ 블랙홀 골인 (내가 친 운석만 골인으로 쳐요) ── */
    goal(h, rk) {
      const x = (rk && rk.x) || (h && h.x) || 0, y = (rk && rk.y) || (h && h.y) || 0;
      if (!this.live(rk)) return;
      this.goals++;
      this.addPts('hole', 50, x, y - 26, true);
      this.ring(x, y, 'rgba(150,244,240,', 48);
      try { if (window.Native && Native.haptic) Native.haptic(2); } catch (e) { }
      try { aurora(1400); } catch (e) { }
    },
    /* 지난 9초 안에 내가 패들·손·새총으로 건드린 운석만 점수가 돼요 (저절로 떠다니다 맞는 건 점수 없음) */
    live(rk) {
      if (!rk || !rk.live) return false;
      return (performance.now() - rk.live) < 9000;
    },
    /* 운석을 놀이 속도로 (위쪽으로) ── */
    launch(rk) {
      if (!rk || rk.dead) return;
      const a = fxRand(-2.35, -0.80), s = fxRand(150, 235);
      rk.vx = Math.cos(a) * s; rk.vy = Math.sin(a) * s;
      rk.hot = Math.max(rk.hot || 0, .55);
    },

    /* ── 매 프레임 ── */
    step(dt) {
      const now = performance.now();
      // 🔢 숫자 · 영향 링은 고정이 꺼져 있어도(행성 타격 등) 스르르 사라져요
      if (this.pops.length) {
        for (const p of this.pops) { p.t += dt; p.x += p.vx * dt; p.y += p.vy * dt; p.vy *= (1 - Math.min(.9, dt * 1.8)); }
        this.pops = this.pops.filter(p => p.t < p.life);
      }
      if (this.rings.length) {
        for (const r of this.rings) r.t += dt;
        this.rings = this.rings.filter(r => r.t < r.life);
      }
      if (this.pad.glow > 0) this.pad.glow = Math.max(0, this.pad.glow - dt * 2.6);
      if (this.combo && now - this.comboT > 3600) { this.combo = 0; this.paint(); }
      if (!this.on) return;

      const w = FX.w, h = FX.h, p = this.pad;
      // 🏓 패들이 손을 묵직하게 따라와요
      const dx = p.tx - p.x;
      p.vx = dx * 15;
      p.x += dx * Math.min(1, dt * 16);
      p.x = Math.max(p.w / 2, Math.min(w - p.w / 2, p.x));
      const live = this.active();

      // 운석은 늘 놀이 속도로 (너무 느리면 굴러오게)
      for (const rk of FX.rocks) {
        if (rk.dead || (PHY.grab && PHY.grab.rk === rk)) continue;
        const sp = Math.hypot(rk.vx, rk.vy);
        if (sp < 120) { const k = Math.min(120 / Math.max(1, sp), 1 + dt * 8); rk.vx *= k; rk.vy *= k; }
      }
      if (FX.rocks.length < (w >= 600 ? 3 : 2) && now > (FX.nextRock || 0)) {
        FX.addRock(false); FX.nextRock = now + 900;
      }

      // 🏓 내려오는 운석을 받아쳐 위로 (맞힌 자리만큼 방향이 갈라져요)
      const half = p.w / 2;
      for (const rk of (live ? FX.rocks : [])) {
        if (rk.dead || (PHY.grab && PHY.grab.rk === rk)) continue;
        if (rk.vy <= 0) continue;
        if (Math.abs(rk.x - p.x) > half + rk.r * .9) continue;
        if (rk.y + rk.r < p.y - 12 || rk.y - rk.r > p.y + 28) continue;
        const off = Math.max(-1, Math.min(1, (rk.x - p.x) / half));
        const sp = Math.max(210, Math.min(620, Math.hypot(rk.vx, rk.vy)));
        rk.y = p.y - rk.r - 2;
        rk.vy = -sp * (0.90 + 0.12 * Math.abs(off));
        rk.vx = off * sp * 1.15 + p.vx * 0.10;
        rk.hot = 1.5; rk.hitT = now;
        rk.live = now;                             // 내가 친 운석 (이제 표적·골인이 점수가 돼요)
        p.glow = 1;
        this.hits++;
        this.addPts('ping', 10, rk.x, p.y - 16);
        try { if (window.Native && Native.haptic) Native.haptic(1); } catch (e) { }
      }

      // 🎯 표적: 운석이 세게 부딪히면 금·점수, 다 맞으면 펑
      for (const tg of this.targets) {
        if (tg.dead) continue;
        if (tg.shake > 0) tg.shake = Math.max(0, tg.shake - dt * 3);
        if (tg.hot > 0) tg.hot = Math.max(0, tg.hot - dt * 1.5);
        tg.x += tg.vx * dt; tg.y += tg.vy * dt; tg.rot += tg.vr * dt;
        const m = tg.r + 6;
        if (tg.x < m) { tg.x = m; tg.vx = Math.abs(tg.vx); }
        else if (tg.x > w - m) { tg.x = w - m; tg.vx = -Math.abs(tg.vx); }
        if (tg.y < tg.top) { tg.y = tg.top; tg.vy = Math.abs(tg.vy); }
        else if (tg.y > tg.top + tg.bandH) { tg.y = tg.top + tg.bandH; tg.vy = -Math.abs(tg.vy); }
        for (const rk of FX.rocks) {
          if (rk.dead || (PHY.grab && PHY.grab.rk === rk)) continue;
          const d = Math.hypot(rk.x - tg.x, rk.y - tg.y);
          if (d > tg.r + rk.r * .92) continue;
          const v = Math.hypot(rk.vx, rk.vy);
          if (v < 60) continue;                     // 살살 떠다니는 운석은 표적을 깨지 않아요
          const nx = (rk.x - tg.x) / (d || 1), ny = (rk.y - tg.y) / (d || 1);
          rk.x = tg.x + nx * (tg.r + rk.r); rk.y = tg.y + ny * (tg.r + rk.r);
          rk.vx = nx * v * .9; rk.vy = ny * v * .9; rk.hot = 1;
          if (this.live(rk)) this.hitTarget(tg, rk.x, rk.y);   // 내가 친 운석만 표적을 깨요
          else for (let i = 0; i < 3; i++) FX.spark(rk.x, rk.y, fxRand(-1, 1), fxRand(-1, 1), 'dust', 40);
        }
      }
      if (this.targets.length && this.targets.every(t => t.dead)) {
        if (!this.nextWave) this.nextWave = now + 2400;
        else if (now >= this.nextWave) this.spawnTargets();
      }

      // 🕳️ 골대: 블랙홀이 하나도 없으면 저절로 하나 떠 있어요 (튕겨 넣으면 GOAL!)
      if (!PHY.holes.length) {
        if (!this.goalNext) this.goalNext = now + 1500;
        else if (now >= this.goalNext) {
          const gh = PHY.hole(w * fxRand(.30, .70), h * fxRand(.34, .58), w >= 600 ? 34 : 30);
          gh.goal = true; gh.life = 15; gh.grow = .12;
          this.goalNext = now + 13000;
        }
      } else this.goalNext = now + 1400;
    },

    /* ── 그리기 (FX 캔버스 맨 위) ── */
    draw(g) {
      if (this.on) {
        // 🎯 표적
        for (const tg of this.targets) {
          if (tg.dead) continue;
          const sp = FX.planetSprites[tg.tone % FX.planetSprites.length];
          const j = (tg.shake || 0) * 2.2;
          const sx = tg.x + (j ? fxRand(-j, j) : 0), sy = tg.y + (j ? fxRand(-j, j) : 0);
          g.save();
          g.globalCompositeOperation = 'lighter';
          g.strokeStyle = 'rgba(150,244,240,' + (0.20 + 0.55 * (tg.hot || 0)) + ')';
          g.lineWidth = 1.2;
          g.beginPath(); g.arc(sx, sy, tg.r + 5.5, 0, 6.283); g.stroke();
          g.globalCompositeOperation = 'source-over';
          g.globalAlpha = .94;
          if (sp) { const d = tg.r * 2.3; g.drawImage(sp, sx - d / 2, sy - d / 2, d, d); }
          g.restore();
        }
        // 🏓 네온 패들 (손을 대면 밝게, 쉬고 있으면 아주 은은하게)
        const p = this.pad, half = p.w / 2, y = p.y;
        const a = this.active() ? .55 + .40 * p.glow : .24 + .12 * p.glow;
        g.save();
        g.globalCompositeOperation = 'lighter';
        g.lineCap = 'round';
        g.strokeStyle = 'rgba(120,238,235,' + (a * .30) + ')';
        g.lineWidth = 9;
        g.beginPath(); g.moveTo(p.x - half * .92, y); g.lineTo(p.x + half * .92, y); g.stroke();
        g.strokeStyle = 'rgba(214,255,252,' + a + ')';
        g.lineWidth = 2.6;
        g.beginPath(); g.moveTo(p.x - half, y); g.lineTo(p.x + half, y); g.stroke();
        g.fillStyle = 'rgba(255,255,250,' + (a * .85) + ')';
        g.beginPath(); g.arc(p.x - half, y, 2.1, 0, 6.283); g.fill();
        g.beginPath(); g.arc(p.x + half, y, 2.1, 0, 6.283); g.fill();
        g.restore();
      }
      // 💫 가는 충격 링
      if (this.rings.length) {
        g.save(); g.globalCompositeOperation = 'lighter';
        for (const r of this.rings) {
          const k = r.t / r.life, e = 1 - Math.pow(1 - k, 2);
          g.strokeStyle = r.col + ((1 - k) * .85) + ')';
          g.lineWidth = 2.4 * (1 - k) + .4;
          g.beginPath(); g.arc(r.x, r.y, r.r * (.45 + e * 1.5), 0, 6.283); g.stroke();
        }
        g.restore();
      }
      // 🔢 아주 작은 타격 숫자
      if (this.pops.length) {
        g.save();
        g.textAlign = 'center'; g.textBaseline = 'middle';
        for (const p of this.pops) {
          const k = p.t / p.life;
          const a = k < .12 ? k / .12 : Math.pow(1 - (k - .12) / .88, 1.5);
          g.font = '600 ' + p.size + 'px "Pretendard", -apple-system, "Noto Sans KR", system-ui, sans-serif';
          g.fillStyle = 'rgba(2,10,18,' + (a * .55) + ')';
          g.fillText(p.txt, p.x + 1, p.y + 1);       // 그림자 한 번 (우주 배경에서도 읽히게)
          g.fillStyle = p.col + (a * .95) + ')';
          g.fillText(p.txt, p.x, p.y);
        }
        g.restore();
      }
    }
  };

  /* ── 🔒 화면 고정 켜기/끄기 ──
     잠그는 순간 끌고 있던 페이지·올라오던 서랍을 그 자리에서 정리해서, 잠근 뒤에 화면이 넘어가는 일이 없어요. */
  function lockToggle(on) {
    on = !!on;
    LOCK.on = on;
    document.body.classList.toggle('lockmode', on);
    const b = $('lockbtn');
    if (b) {
      b.textContent = on ? '🔓' : '🔒';
      b.classList.toggle('on', on);
      b.setAttribute('aria-pressed', on ? 'true' : 'false');
      b.setAttribute('aria-label', on ? '화면 고정 풀기' : '화면 고정(놀이 잠금)');
    }
    P.track = false;
    try { pgSnapTo(-P.i * 100); } catch (e) { }
    try { if (DRW.peeking) { DRW.peeking = false; drwClose(); } } catch (e) { }
    try { if (S.view === 'drawer') showView('home'); } catch (e) { }
    try { ARC.toggle(on); } catch (e) { console.error('[구름 홈] 아케이드', e); }
    // 🧹 (v1.0.16) 잠금을 풀면 블랙홀·공전 입자·충격파를 **즉시 비워** 잔상이 남지 않게 해요
    if (!on) { try { PHY.flush(); FX.clear(); } catch (e) { } }
    try { if (window.Native && Native.haptic) Native.haptic(1); } catch (e) { }
    try { toast(on ? '🔒 화면 고정 — 아래를 좌우로 밀어 운석을 받아쳐요' : '🔓 화면 고정 풀었어요'); } catch (e) { }
  }
  function bindLock() {
    const b = $('lockbtn'); if (!b) return;
    b.onclick = () => lockToggle(!LOCK.on);
  }

  /* ── 은하수 성운 ─────────────────────────────────────────────────
     깊은 우주 느낌: 대각선으로 비스듬히 흐르는 청회색·호박빛 먼지 띠와
     미세 별빛을 한 번만 그려 두고, 크기가 바뀔 때만 다시 그려요(매 프레임 비용 0). */
  function nebula() {
    const c = $('nebula'); if (!c) return;
    const k = 0.66;                                 // 해상도는 조금 낮춰 그리고 CSS로 늘려요 (가볍게)
    const w0 = Math.max(1, innerWidth), h0 = Math.max(1, innerHeight);
    c.width = Math.round(w0 * k); c.height = Math.round(h0 * k);
    const g = c.getContext('2d');
    const w = c.width, h = c.height;
    if (!w || !h) return;
    g.clearRect(0, 0, w, h);
    const rnd = (a, b) => a + Math.random() * (b - a);
    const gauss = () => (Math.random() + Math.random() + Math.random()) / 1.5 - 1;   // -1..1, 가운데가 빽빽
    // 띠의 중심축: 왼쪽 아래 → 오른쪽 위로 비스듬히 흐르는 은하수
    const ax = w * 0.5, ay = h * 0.44, dx = 0.86, dy = -0.5;
    // 0) 띠 전체를 덮는 넓고 흐린 빛 — 성운의 결을 크게 깔아 줘요
    const nx = -dy, ny = dx, half = Math.min(w, h) * 0.34;
    const band = g.createLinearGradient(ax - nx * half, ay - ny * half, ax + nx * half, ay + ny * half);
    band.addColorStop(0, 'rgba(28,44,72,0)');
    band.addColorStop(0.28, 'rgba(46,66,102,0.36)');
    band.addColorStop(0.48, 'rgba(84,104,142,0.54)');
    band.addColorStop(0.62, 'rgba(136,122,132,0.38)');
    band.addColorStop(0.80, 'rgba(70,86,120,0.18)');
    band.addColorStop(1, 'rgba(28,44,72,0)');
    g.fillStyle = band; g.fillRect(0, 0, w, h);
    const blobs = [
      [0.00, 180, 96, 118, 168, 226, .20], [0.10, 240, 86, 96, 150, 214, .18],
      [0.22, 210, 104, 130, 178, 238, .20], [0.34, 270, 62, 196, 162, 208, .13],
      [0.45, 220, 96, 234, 176, 106, .17], [0.56, 250, 74, 246, 198, 138, .20],
      [0.66, 230, 84, 128, 176, 240, .19], [0.78, 210, 70, 176, 172, 238, .14],
      [0.88, 250, 92, 154, 210, 252, .17], [1.00, 190, 110, 104, 156, 218, .13]
    ];
    g.globalCompositeOperation = 'lighter';
    for (const [t, rad, spread, r, gg, bb, al] of blobs) {
      const px = ax + (t - 0.5) * w * dx * 1.25 + rnd(-40, 40);
      const py = ay + (t - 0.5) * h * dy * 1.25 + gauss() * spread * 0.55;
      const rr = rad * Math.min(w, h) / 620;
      const gr = g.createRadialGradient(px, py, 0, px, py, rr);
      gr.addColorStop(0, 'rgba(' + r + ',' + gg + ',' + bb + ',' + al + ')');
      gr.addColorStop(.45, 'rgba(' + r + ',' + gg + ',' + bb + ',' + (al * 0.45) + ')');
      gr.addColorStop(1, 'rgba(' + r + ',' + gg + ',' + bb + ',0)');
      g.fillStyle = gr; g.beginPath(); g.arc(px, py, rr, 0, 6.283); g.fill();
    }
    // 작고 밝은 먼지 구름 — 큰 안개 위에 결을 얹어 성운처럼 보이게
    for (let i = 0; i < 34; i++) {
      const t = Math.random();
      const px = ax + (t - 0.5) * w * dx * 1.28 + gauss() * w * 0.05;
      const py = ay + (t - 0.5) * h * dy * 1.28 + gauss() * h * 0.06;
      const rr = rnd(16, 52) * Math.min(w, h) / 620;
      const warm = Math.random() < 0.3;
      const gr = g.createRadialGradient(px, py, 0, px, py, rr);
      gr.addColorStop(0, warm ? 'rgba(246,206,154,0.20)' : 'rgba(168,214,252,0.20)');
      gr.addColorStop(.5, warm ? 'rgba(226,178,120,0.07)' : 'rgba(120,170,230,0.07)');
      gr.addColorStop(1, 'rgba(0,0,0,0)');
      g.fillStyle = gr; g.beginPath(); g.arc(px, py, rr, 0, 6.283); g.fill();
    }
    // 어두운 티끌 띠 — 밝은 성운 사이로 검은 결이 흐르게
    g.globalCompositeOperation = 'source-over';
    for (let i = 0; i < 16; i++) {
      const t = Math.random();
      const px = ax + (t - 0.5) * w * dx * 1.2, py = ay + (t - 0.5) * h * dy * 1.2 + gauss() * 30;
      const rr = rnd(30, 86) * Math.min(w, h) / 620;
      const gr = g.createRadialGradient(px, py, 0, px, py, rr);
      gr.addColorStop(0, 'rgba(4,7,14,0.38)'); gr.addColorStop(1, 'rgba(4,7,14,0)');
      g.fillStyle = gr; g.beginPath(); g.arc(px, py, rr, 0, 6.283); g.fill();
    }
    // 미세 별빛 — 띠 쪽에 더 많이, 나머지는 온 하늘에
    g.globalCompositeOperation = 'lighter';
    const n = Math.round(w * h / 640);
    for (let i = 0; i < n; i++) {
      const inBand = Math.random() < 0.62;
      let x, y;
      if (inBand) {
        const t = rnd(-0.12, 1.12);
        x = ax + (t - 0.5) * w * dx * 1.3 + gauss() * w * 0.10;
        y = ay + (t - 0.5) * h * dy * 1.3 + gauss() * h * 0.10;
      } else { x = Math.random() * w; y = Math.random() * h; }
      if (x < 0 || x > w || y < 0 || y > h) continue;
      const s = Math.random() < 0.05 ? rnd(1.3, 2.1) : rnd(0.4, 1.0);
      const warm = Math.random() < 0.22;
      const al = rnd(0.10, 0.62) * (inBand ? 1 : 0.8);
      g.fillStyle = warm ? 'rgba(255,232,196,' + al + ')' : (Math.random() < .3 ? 'rgba(186,236,255,' + al + ')' : 'rgba(236,244,255,' + al + ')');
      g.beginPath(); g.arc(x, y, s, 0, 6.283); g.fill();
    }
    // 몇 개의 밝은 별에는 아주 옅은 둥근 빛무리
    g.globalCompositeOperation = 'lighter';
    for (let i = 0; i < 7; i++) {
      const x = rnd(w * .06, w * .94), y = rnd(h * .06, h * .94), rr = rnd(5, 11) * Math.min(w, h) / 620;
      const gr = g.createRadialGradient(x, y, 0, x, y, rr * 3.2);
      gr.addColorStop(0, 'rgba(226,244,255,.42)'); gr.addColorStop(.35, 'rgba(178,220,255,.12)'); gr.addColorStop(1, 'rgba(150,200,255,0)');
      g.fillStyle = gr; g.beginPath(); g.arc(x, y, rr * 3.2, 0, 6.283); g.fill();
    }
    g.globalCompositeOperation = 'source-over';
  }

  /* ── 별 배경 ── */
  function stars() {
    const c = $('stars'), g = c.getContext('2d');
    let W = 0, H = 0, pts = [];
    const size = () => { W = c.width = innerWidth * Math.min(2, devicePixelRatio || 1); H = c.height = innerHeight * Math.min(2, devicePixelRatio || 1); g.setTransform(1, 0, 0, 1, 0, 0); };
    size();
    function mk() {
      pts = [];
      const n = Math.round(innerWidth * innerHeight / 3200);
      for (let i = 0; i < n; i++) pts.push({ x: Math.random() * W, y: Math.random() * H, r: (Math.random() * 1.3 + .3) * (devicePixelRatio || 1), a: Math.random(), s: Math.random() * .5 + .15 });
      // ✨ 별자리 잇기에 쓰도록 별 좌표를 공유해요 (device px)
      PHY.starPts = pts; PHY.starDpr = Math.min(2, devicePixelRatio || 1);
    }
    mk();
    addEventListener('resize', () => { size(); mk(); });
    let last = 0, lastWarp = 0, warpK = 0;
    function frame(t) {
      requestAnimationFrame(frame);
      if (t - last < 70) return; last = t;
      const wk = PHY.warpK();
      const dp = Math.min(2, devicePixelRatio || 1);
      const lens = PHY.holes.length ? PHY.holes.map(h => ({ x: h.x * dp, y: h.y * dp, r: h.r * 4.2 * dp })) : null;
      const warping = wk > 0.004 || warpK > 0.004;
      warpK = wk;
      g.clearRect(0, 0, W, H);
      if (warping) {
        // ⚡ 광속 워프: 별들이 가운데에서 바깥으로 길게 늘어나요
        const cx = W / 2, cy = H / 2, maxR = Math.hypot(cx, cy);
        const stretch = 1 + 26 * wk;
        g.globalCompositeOperation = 'lighter';
        for (const p of pts) {
          const dx = p.x - cx, dy = p.y - cy;
          const d = Math.hypot(dx, dy) || 1;
          const nx = dx / d, ny = dy / d;
          const inner = d * 0.92, outer = d * 0.92 + (d * 0.35 + 26) * (stretch - 1);
          const a = (0.16 + 0.72 * Math.abs(Math.sin(p.a * Math.PI))) * (0.25 + 0.75 * wk);
          g.strokeStyle = p.r > 1.4 ? 'rgba(190,247,255,' + a + ')' : 'rgba(220,238,255,' + a + ')';
          g.lineWidth = Math.max(.7, p.r * 0.85);
          g.beginPath(); g.moveTo(cx + nx * inner, cy + ny * inner); g.lineTo(cx + nx * Math.min(maxR * 1.15, outer), cy + ny * Math.min(maxR * 1.15, outer)); g.stroke();
        }
        // 가운데 하얀 섬광
        if (wk > .25) {
          const rr = maxR * 0.5 * (wk - .25) / .75;
          const gr = g.createRadialGradient(cx, cy, 0, cx, cy, Math.max(1, rr));
          gr.addColorStop(0, 'rgba(235,252,255,' + (0.5 * wk) + ')');
          gr.addColorStop(.4, 'rgba(150,240,255,' + (0.18 * wk) + ')');
          gr.addColorStop(1, 'rgba(120,200,255,0)');
          g.fillStyle = gr; g.beginPath(); g.arc(cx, cy, Math.max(1, rr), 0, 6.283); g.fill();
        }
        g.globalCompositeOperation = 'source-over';
        return;
      }
      for (const p of pts) {
        p.a += 0.012 * p.s; if (p.a > 1) p.a = 0.15;
        g.globalAlpha = 0.15 + 0.55 * Math.abs(Math.sin(p.a * Math.PI));
        g.fillStyle = p.r > 1.4 ? '#bff7ff' : '#dceaff';
        // 🔭 중력 렌즈: 블랙홀 근처의 별빛이 바깥으로 살짝 밀려 보여요 (좌표만 2~7px)
        let sx = p.x, sy = p.y;
        if (lens) {
          for (const L of lens) {
            const dx = sx - L.x, dy = sy - L.y, d = Math.hypot(dx, dy);
            if (d < L.r && d > .5) { const k = 1 - d / L.r; sx += dx / d * k * k * 7; sy += dy / d * k * k * 7; }
          }
        }
        g.beginPath(); g.arc(sx, sy, p.r, 0, 6.283); g.fill();
      }
      g.globalAlpha = 1;
    }
    requestAnimationFrame(frame);
  }

  /* ── 설정 시트 ── */
  function markSegs() {
    document.querySelectorAll('#gridseg button').forEach(b => b.classList.toggle('on', b.dataset.g === (S.grid.cols + 'x' + S.grid.rows)));
    document.querySelectorAll('#shapeseg button').forEach(b => b.classList.toggle('on', b.dataset.s === S.icon.shape));
    const sz = $('sizesld'), al = $('alphasld');
    if (sz) sz.value = String(Math.round((S.icon.size || 1) * 100));
    if (al) al.value = String(Math.round((S.icon.alpha == null ? 1 : S.icon.alpha) * 100));
    const pn = $('pagen'); if (pn) pn.textContent = S.pages;
  }
  function openSheet() {
    markSegs();
    $('sheet').classList.remove('hidden');
    try { readAccState(); } catch (e) { }
    if (L && L.homeState) L.homeState().then(r => { S.defaultHome = !!(r && r.default); const d = $('homedesc'); if (d) d.textContent = S.defaultHome ? '지금 구름 홈이 기본 홈 앱이에요 ✓' : '폰의 홈 버튼을 눌렀을 때 구름 홈이 열려요. 설정에서 구름을 골라 주세요.'; }).catch(() => { });
  }
  /** ♿ 손으로 누르기(접근성) 상태를 설정 화면에 한 줄로 (v1.0.18) */
  async function readAccState() {
    const d = $('accdesc'), b = $('accfix');
    if (!d) return;
    if (!OV || !OV.accState) { d.textContent = '미리보기(폰 앱에서 확인)'; return; }
    try {
      const r = await OV.accState();
      const st = (r && r.state) || 'off';
      d.textContent = (st === 'on' ? '✓ ' : st === 'stale' ? '⚠ ' : '· ') + ((r && r.message) || '');
      if (b) b.classList.toggle('ok', st !== 'on');
    } catch (e) { d.textContent = '확인하지 못했어요'; }
  }

  /* 📅 그날 일정 시트: 바깥·닫기를 누르면 닫고, '캘린더 앱 열기'는 폰 캘린더로 */
  function bindCalDay() {
    const box = $('calday'); if (!box) return;
    box.addEventListener('click', e => { if (e.target.dataset.close) box.classList.add('hidden'); });
    const done = $('caldaydone'); if (done) done.onclick = () => box.classList.add('hidden');
    const open = $('caldayopen'); if (open) open.onclick = () => { box.classList.add('hidden'); openCalApp(); };
  }

  function bindSheet() {
    $('setbtn').onclick = openSheet;    $('sheet').addEventListener('click', e => { if (e.target.dataset.close) $('sheet').classList.add('hidden'); });
    $('homeset').onclick = () => { if (L && L.homeSettings) L.homeSettings().catch(() => toast('설정 화면을 열지 못했어요')); else toast('폰 앱에서 홈 앱을 고를 수 있어요'); };
    $('reload').onclick = () => refreshApps();
    $('shippass').onclick = () => { $('sheet').classList.add('hidden'); PHY.align(); PHY.shipPass(); toast('🪐 행성 직렬 · 🛸 우주선'); };
    $('favreset').onclick = () => {
      S.layout = null; S.layouts = {}; S.pages = 3; S.grid = { cols: 4, rows: 5 }; S.icon = { shape: 'squircle', size: 1, alpha: 1 };
      store.del(K.layout); store.del(K.layout + '.bak'); saveIconOpt();
      ensureLayout(); saveLayout(); renderHome(); markSegs();
      toast('홈 배치를 처음 상태로 돌렸어요');
    };
    $('tochat') && ($('tochat').onclick = null);
    // ✋ 손 방향·속도·카메라: Z 폴드처럼 접거나 돌렸을 때 바로 맞춰요 (폰 앱에서만)
    const hs = $('handseg');
    if (hs) {
      const paintHand = (r) => {
        if (!r) return;
        const bx = hs.querySelector('[data-h="x"]'), by = hs.querySelector('[data-h="y"]'), bv = hs.querySelector('[data-h="v"]'), bc = hs.querySelector('[data-h="c"]');
        if (bx) bx.classList.toggle('on', !!r.flipX);
        if (by) by.classList.toggle('on', !!r.flipY);
        if (bv) bv.textContent = '🎚 ' + (r.speed < 0.85 ? '느림' : r.speed > 1.15 ? '빠름' : '보통');
        if (bc) bc.classList.toggle('on', !!r.rear);
      };
      let hx = false, hy = false, hv = 1, hc = false;
      const read = async () => {
        try { const r = await OV.handTune({}); hx = !!r.flipX; hy = !!r.flipY; hv = r.speed || 1; } catch (e) { }
        try { const s = await OV.handState(); hc = !!(s && s.rear); } catch (e) { }
        paintHand({ flipX: hx, flipY: hy, speed: hv, rear: hc });
      };
      hs.querySelectorAll('button').forEach(b => b.onclick = async () => {
        if (!OV || !OV.handTune) return toast('폰 앱에서 바꿀 수 있어요');
        const k = b.dataset.h;
        try {
          if (k === 'c') {
            hc = !hc;
            await OV.handCam({ rear: hc });
            toast(hc ? '📷 바깥(후면) 카메라로 바꿨어요' : '📷 셀카(전면) 카메라로 바꿨어요');
          } else if (k === 'v') {
            hv = hv < 0.85 ? 1 : hv > 1.15 ? 0.7 : 1.35;
            await OV.handTune({ speed: hv });
            toast('🎚 커서 속도 · ' + (hv < 0.85 ? '느림' : hv > 1.15 ? '빠름' : '보통'));
          } else {
            const nx = k === 'x' ? !hx : hx, ny = k === 'y' ? !hy : hy;
            await OV.handTune({ flipX: nx, flipY: ny });
            hx = nx; hy = ny;
            toast(k === 'x' ? '↔ 좌우 반전 ' + (nx ? '켜짐' : '꺼짐') : '↕ 상하 반전 ' + (ny ? '켜짐' : '꺼짐'));
          }
          paintHand({ flipX: hx, flipY: hy, speed: hv, rear: hc });
        } catch (e) { toast('바꾸지 못했어요'); }
      });
      if (OV) read();
    }
    // ♿ (v1.0.18) 손으로 누르기(접근성) 상태 — '설정은 켜졌는데 연결만 끊긴' 경우를 구분해 안내해요
    const accDesc = $('accdesc'), accFix = $('accfix');
    if (accFix) accFix.onclick = async () => {
      if (!OV || !OV.accFix) return toast('폰 앱에서 설정을 열 수 있어요');
      try { await OV.accFix(); } catch (e) { toast('설정 화면을 열지 못했어요'); }
    };
    // ✋ (v1.0.16) 내 손 3초 맞춤 — 편 손 1초 → 주먹 1초 → 엄지·검지 1초
    const cs = $('calseg');
    if (cs) {
      cs.querySelectorAll('button').forEach(b => b.onclick = async () => {
        if (!OV || !OV.handCalib) return toast('폰 앱에서 맞출 수 있어요');
        if (b.dataset.c === '0') {
          try { await OV.handTune({ calReset: true }); } catch (e) { }
          try { const r = await OV.handCalib({ start: false }); toast((r && r.cal) || '기본값으로 돌렸어요'); } catch (e) { toast('기본값으로 돌렸어요'); }
          return;
        }
        try {
          const r = await OV.handCalib({ start: true });
          if (!r || !r.ok) { toast('✋ 손 조작을 먼저 켜 주세요'); return; }
          toast('✋ 3초 맞춤 시작 — ①편 손 ②주먹 ③엄지·검지');
          $('sheet').classList.add('hidden');   // 손이 보이도록 설정 창을 잠깐 닫아요
        } catch (e) { toast('맞춤을 시작하지 못했어요'); }
      });
    }
    // ☁️ 구름 앱(대화·목소리)이 깔려 있는지 + 📲 이 앱(구름 홈)의 새 판 확인
    const cfState = $('cloverstate');
    if (cfState) {
      if (L && L.appInstalled) {
        L.appInstalled({ pkg: CLOVER }).then(r => {
          cfState.textContent = r && r.installed ? (r.version ? '설치됨 · ' + r.version : '설치됨') : '없음 · 구름 앱을 깔면 대화가 이어져요';
        }).catch(() => { cfState.textContent = '알 수 없음'; });
      } else {
        cfState.textContent = '미리보기(폰 앱에서 확인)';
      }
    }
    const upDesc = $('updesc'), upBtn = $('upcheck');
    // 설정 머리에 지금 판을 보여 줘요 (앱 밖에서도 바로 알 수 있게)
    try { const hh = document.querySelector('#sheet .card h3'); if (hh && !hh.dataset.ver) { hh.dataset.ver = '1'; hh.insertAdjacentHTML('beforeend', ' <small style="opacity:.55;font-size:11px">v' + GRUM_VERSION + '</small>'); } } catch (e) { }
    let upApk = '', upVer = '';
    async function checkUpdate(manual) {
      let cur = null;
      if (UP) { try { cur = await UP.info(); } catch (e) { } }
      if (upDesc && cur && !upApk) upDesc.textContent = '지금 판 ' + cur.versionName + ' (빌드 ' + cur.versionCode + ')';
      try {
        const r = await fetch('https://raw.githubusercontent.com/aa7230-max/Grum-home/main/version.json?t=' + Date.now(), { cache: 'no-store' });
        const j = await r.json();
        if (cur && Number(j.versionCode) > Number(cur.versionCode)) {
          // 🔒 새 판 파일은 오직 구름 홈 저장소(Grum-home)의 것만 써요 — 구름 앱(clover) 주소가 섞이면 무시해요
          const HOME_APK = 'https://github.com/aa7230-max/Grum-home/releases/latest/download/grum-home.apk';
          const apk = String(j.apk || '');
          upApk = /^https:\/\/github\.com\/aa7230-max\/Grum-home\//.test(apk) ? apk : HOME_APK;
          upVer = String(j.versionName || '');
          if (upBtn) { upBtn.textContent = '새 판 설치'; upBtn.classList.add('ok'); }
          if (upDesc) upDesc.textContent = '🆕 새 판 ' + upVer + ' (빌드 ' + j.versionCode + ')이 있어요';
          if (manual) toast('🆕 구름 홈 새 판 ' + upVer + ' — 「새 판 설치」를 눌러 주세요');
          return;
        }
        if (upDesc) upDesc.textContent = cur
          ? '지금 판 ' + cur.versionName + ' (빌드 ' + cur.versionCode + ') · 가장 새 판이에요'
          : '지금이 가장 새 판이에요';
        if (manual) toast('지금이 가장 새 판이에요' + (cur ? ' · ' + cur.versionName : ''));
      } catch (e) { if (manual) toast('업데이트를 확인하지 못했어요 (인터넷을 확인해 주세요)'); }
    }
    if (upBtn) upBtn.onclick = () => {
      if (upApk && UP && UP.install) {
        UP.install({ url: upApk })
          .then(() => toast('설치 화면을 열었어요 — 「업데이트」를 눌러 주세요'))
          .catch(e => {
            const m = String((e && e.message) || e);
            toast(m === 'permission' ? '설정에서 「이 앱의 설치 허용」을 켜 주세요' : (m === 'busy' ? '이미 받는 중이에요' : '설치 파일을 받지 못했어요'));
          });
        return;
      }
      checkUpdate(true);
    };
    if (!SOLAR_MODE) checkUpdate(false);   // 🪐 위젯 창에서는 업데이트를 묻지 않아요
    // 페이지 수
    const pm = $('pageminus'), pp = $('pageplus');
    if (pm) pm.onclick = () => {
      if (S.pages <= 1) return toast('페이지는 한 장부터예요');
      S.pages--; if (P.i > S.pages) setPage(S.pages);
      saveLayout(); renderHome(); markSegs(); toast('홈 페이지 ' + S.pages + '장');
    };
    if (pp) pp.onclick = () => {
      if (S.pages >= 6) return toast('페이지는 여섯 장까지예요');
      S.pages++; saveLayout(); renderHome(); markSegs(); toast('홈 페이지 ' + S.pages + '장');
    };
    // 격자 배열 · 아이콘 모양
    document.querySelectorAll('#gridseg button').forEach(b => b.onclick = () => {
      const [c, r] = b.dataset.g.split('x').map(Number);
      S.grid = { cols: c, rows: r };
      saveLayout(); renderHome(); markSegs(); toast('홈 격자 ' + c + '×' + r);
    });
    document.querySelectorAll('#shapeseg button').forEach(b => b.onclick = () => {
      S.icon.shape = b.dataset.s; saveIconOpt(); applyHomeStyle(); markSegs();
    });
    const sz = $('sizesld');
    if (sz) sz.oninput = () => { S.icon.size = (+sz.value || 100) / 100; saveIconOpt(); applyHomeStyle(); };
    const al = $('alphasld');
    if (al) al.oninput = () => { S.icon.alpha = (+al.value || 100) / 100; saveIconOpt(); applyHomeStyle(); };
    // 위젯 바로 놓기
    document.querySelectorAll('#widgetseg button').forEach(b => b.onclick = () => addWidget(b.dataset.w));
    const sw2 = $('syswidget'); if (sw2) sw2.onclick = () => addSystemWidget();
    const sw = (el, key, fn) => {
      if (!el) return;
      el.onclick = () => { const on = !el.classList.contains('on'); el.classList.toggle('on', on); el.setAttribute('aria-checked', String(on)); fn(on); };
    };
    S.opt = store.get(K.opt, { time24: true, spin: true, fx: true });
    S.time24 = S.opt.time24 !== false; S.spin = S.opt.spin !== false; S.fxOn = S.opt.fx !== false;
    S.meteorSpd = Math.max(0.5, Math.min(3.5, Number(S.opt.meteor) || 1.25));
    S.planetAlpha = Math.max(0.2, Math.min(1, Number(S.opt.planetAlpha) || 0.55));
    S.clickMode = [0, 1, 2].includes(S.opt.click) ? S.opt.click : 0;
    FX.setSpeed(S.meteorSpd); FX.setPlanetAlpha(S.planetAlpha);
    const sync = () => store.set(K.opt, { time24: S.time24, spin: S.spin, fx: S.fxOn, meteor: S.meteorSpd, planetAlpha: S.planetAlpha, click: S.clickMode });
    $('sw24').classList.toggle('on', S.time24); $('sw24').setAttribute('aria-checked', String(S.time24));
    $('swspin').classList.toggle('on', S.spin); $('swspin').setAttribute('aria-checked', String(S.spin));
    $('swfx').classList.toggle('on', S.fxOn); $('swfx').setAttribute('aria-checked', String(S.fxOn));
    sw($('sw24'), 'time24', on => { S.time24 = on; sync(); tickClock(); });
    sw($('swspin'), 'spin', on => { S.spin = on; sync(); });
    sw($('swfx'), 'fx', on => { S.fxOn = on; sync(); FX.setEnabled(on); });
    // ☄️ 운석 속도 슬라이더 (지금 떠 있는 운석에도 즉시 반영해요)
    const ms = $('meteorsld');
    if (ms) {
      ms.value = String(Math.round(S.meteorSpd * 100));
      ms.oninput = () => {
        S.meteorSpd = Math.max(0.5, Math.min(3.5, (+ms.value || 125) / 100));
        FX.setSpeed(S.meteorSpd); sync();
      };
    }
    // 🪐 행성 투명도 슬라이더 (앱을 가리지 않게 은은하게)
    const ps = $('planetsld');
    if (ps) {
      ps.value = String(Math.round(S.planetAlpha * 100));
      ps.oninput = () => {
        S.planetAlpha = Math.max(0.2, Math.min(1, (+ps.value || 55) / 100));
        FX.setPlanetAlpha(S.planetAlpha); sync();
      };
    }
    // 👆 클릭 방식 (✊ 주먹 / 👆 엄지·검지 / 둘 다)
    const paintClick = () => document.querySelectorAll('#clickseg button').forEach(x => x.classList.toggle('on', +x.dataset.c === S.clickMode));
    paintClick();
    document.querySelectorAll('#clickseg button').forEach(b => b.onclick = async () => {
      const c = +(b.dataset.c || 0);
      S.clickMode = c; paintClick(); sync();
      if (OV && OV.handTune) { try { const r = OV.handTune({ quick: c }); if (r && r.catch) r.catch(() => { }); } catch (e) { } }
      toast(c === 1 ? '✊ 주먹으로 누르기' : c === 2 ? '👆 엄지·검지로 누르기' : '✊ 주먹 · 👆 엄지·검지 둘 다로 누르기');
    });
    if (OV && OV.handTune && S.opt.click !== S.clickMode) { try { const r = OV.handTune({ quick: S.clickMode }); if (r && r.catch) r.catch(() => { }); } catch (e) { } }
  }

  /* ── 앱 길게 누르기 메뉴 (홈 배치 · 정보 · 궤도) ── */
  function appMenu(a, el, ctx) {
    ctx = ctx || {};
    const box = document.createElement('div');
    box.className = 'appmenu';
    box.style.cssText = 'position:fixed;z-index:70;left:50%;bottom:calc(env(safe-area-inset-bottom,0px) + 24px);transform:translateX(-50%);display:flex;flex-wrap:wrap;justify-content:center;gap:8px;max-width:92vw;padding:10px 12px;border-radius:18px;background:rgba(10,26,44,.97);border:1px solid rgba(99,242,226,.4);box-shadow:0 14px 40px rgba(0,0,0,.6)';
    const mk = (t, fn) => { const b = document.createElement('button'); b.textContent = t; b.style.cssText = 'padding:9px 13px;border-radius:12px;font-size:13px;background:rgba(99,242,226,.14);border:1px solid rgba(99,242,226,.3)'; b.onclick = ev => { ev.stopPropagation(); box.remove(); fn(); }; return b; };
    box.appendChild(mk(labelOf(a) + ' 열기', () => launch(a, null, { icon: true })));
    if (ctx.entry) {
      box.appendChild(mk('홈에서 빼기', () => { removeEntry(ctx.page, ctx.entry); toast('홈에서 뺐어요'); }));
    } else {
      box.appendChild(mk('지금 페이지에 놓기', () => {
        const p = P.i >= 1 ? P.i : 1;
        const at = firstFreeIn(pageList(p), 1, 1);
        if (at < 0) return toast('이 페이지에는 빈자리가 없어요');
        dropTo(p, at, { kind: 'app', pkg: a.pkg }, { from: 'drawer' });
      }));
    }
    if (L && L.appInfo && !a.built) box.appendChild(mk('앱 정보', () => L.appInfo({ pkg: a.pkg }).catch(() => { })));
    // 🗑️ 제거하기 — 안드로이드 삭제 확인 창이 떠요 (기본 앱·런처 자신·내장 바로가기는 빼요)
    if (!a.built && !a.sys && !a.self && a.pkg !== 'com.seacat.grumhome' && String(a.pkg || '').indexOf('grum://') !== 0) {
      const del = mk(a.sc ? '🗑️ 바로가기 지우기' : '🗑️ 제거하기', () => uninstallApp(a));
      del.style.cssText += ';color:#ffd9d9;background:rgba(255,110,110,.16);border-color:rgba(255,130,130,.42)';
      box.appendChild(del);
    }
    // 궤도(공전)는 고른 앱만 — 여기서 바로 넣고 빼요
    const inOrb = (S.orb || []).includes(a.pkg);
    box.appendChild(mk(inOrb ? '궤도에서 빼기' : '궤도에 올리기 (' + orbPicks().length + '/' + ORB_COUNT + ')', () => {
      const r = toggleOrb(a.pkg);
      if (r === 'full') return;
      toast(r === 'on' ? labelOf(a) + ' · 궤도에 올렸어요' : labelOf(a) + ' · 궤도에서 뺐어요');
      if (!$('pick').classList.contains('hidden')) renderPick();
    }));
    document.body.appendChild(box);
    setTimeout(() => {
      const close = ev => { if (!box.contains(ev.target)) { box.remove(); document.removeEventListener('pointerdown', close); } };
      document.addEventListener('pointerdown', close);
      setTimeout(() => box.remove(), 6000);
    }, 30);
  }

  /* ── 검색창 (앱 찾기 / 구름에게 묻기) ── */
  function bindSearch() {
    const run = (inp, all) => {
      const t = inp.value.trim();
      if (!t) { S.q = ''; renderAll(); buildOrbit(); return; }
      // 🔤 영어 이름 앱도 한글 별칭·발음으로 걸러요 (유튜브→YouTube, 캔바→Canva …)
      const hits = rankApps(all, t);
      if (hits.length === 1) { launch(hits[0], null, { icon: true }); inp.value = ''; return; }
      // 같은 이름이 정확히 하나면(유튜브→YouTube, 나머지는 더 약하게) 그 앱을 바로 열어요
      if (hits.length > 1 && appScore(hits[0], t) >= 100 && appScore(hits[1], t) < 100) {
        launch(hits[0], null, { icon: true }); inp.value = ''; return;
      }
      if (hits.length === 0) { handle(t); inp.value = ''; S.q = ''; return; }
      S.q = t; renderAll();
    };
    $('q').addEventListener('keydown', e => { if (e.key === 'Enter') { e.preventDefault(); clearTimeout(qT); run($('q'), S.apps); $('q').blur(); } });
    // 손 제스처 ✌️ 받아쓰기도 이 칸으로 들어와요: 다 치고 잠깐 쉬면(또는 명령 말투면) 바로 알아들어요.
    let qT = 0;
    $('q').addEventListener('input', () => {
      S.q = $('q').value;
      clearTimeout(qT);
      const t0 = String(S.q).trim();
      if (!t0) return;
      const cmd = /(켜\s*줘|켜|열어\s*줘|열어|실행해\s*줘|실행해|검색해\s*줘|검색해|찾아\s*줘|찾아|말해\s*줘|알려\s*줘)$/.test(t0);
      qT = setTimeout(() => {
        const t = String($('q').value || '').trim();
        if (!t) return;
        if (cmd || t.length > 2 && resolveApp(t)) { $('q').value = ''; S.q = ''; handle(t); return; }
        showView('drawer'); $('q2').value = t; renderAll();
      }, cmd ? 900 : 1400);
    });
    $('q2').addEventListener('input', () => { S.q = $('q2').value; renderAll(); });
    $('q2').addEventListener('keydown', e => {
      if (e.key === 'Enter') {
        e.preventDefault();
        const rows = filtered();
        if (rows.length === 1) { launch(rows[0], null, { icon: true }); $('q2').value = ''; S.q = ''; return; }
        if (S.q.trim()) { handle(S.q.trim()); $('q2').value = ''; S.q = ''; renderAll(); }
      }
    });
    $('mic').onclick = voice;
  }

  /* ── 시작 ── */
  function bindRing() {
    $('ringbtn').onclick = openRing;    const db = $('drawerback'); if (db) db.onclick = () => backHome();
    const vb = $('voicebtn'), vg = $('voicego'), vp = $('voicepick');
    if (vb) vb.onclick = openRing; if (vg) vg.onclick = voice; if (vp) vp.onclick = voice;
    $('ringcore').onclick = () => { closeRing(); voice(); };
    $('ring').addEventListener('click', e => { if (e.target.dataset.close) closeRing(); });
    document.querySelectorAll('#ring .node').forEach(b => { b.onclick = () => ringAct(b.dataset.act); });
    document.querySelectorAll('#aside [data-act]').forEach(b => { b.onclick = () => ringAct(b.dataset.act); });
  }
  window.grumGoHome = function () { resetGestures(); showView('home'); };
  window.grumOpen = function (what) { if (what === 'launcher') return showView('home'); if (!what || what === 'chat') return askGrum(''); goApp(what); };

  /* ── 시작 ──
     ⚠ 실기기(안드로이드 WebView)에서 한 단계가 예외를 던지거나 응답이 없어도
       별·은하수·구름펫·독·홈이 통째로 멈추지 않게, 단계마다 따로 감싸요.
       실패한 단계는 console.error 로 남기고 다음 단계로 넘어가요. */
  async function boot() {
    const failed = [];
    async function step(name, fn) {
      try { return await fn(); }
      catch (e) { failed.push(name); console.error('[구름 홈 시작] ' + name + ' 실패', e); return undefined; }
    }
    const waitMax = (p, ms) => Promise.race([Promise.resolve(p), new Promise(r => setTimeout(r, ms))]);

    // 1) 화면 조작 연결 — 하나가 실패해도 나머지는 그대로 붙어요
    await step('bindRing', bindRing);
    await step('bindSheet', bindSheet);
    await step('bindLock', bindLock);
    await step('bindCalDay', bindCalDay);
    await step('bindSearch', bindSearch);
    await step('bindNav', bindNav);
    await step('bindOrbit', bindOrbit);
    await step('bindPick', bindPick);
    await step('bindTaps', bindTaps);
    await step('bindMoonMenu', bindMoonMenu);
    await step('bindPager', () => { if (!SOLAR_MODE) bindPager(); });   // 🪐 위젯 창: 넘기기·서랍 손짓 없음
    await step('bindFolder', bindFolder);
    await step('bindDrawerScroll', bindDrawerScroll);
    await step('watchGestures', watchGestures);
    await step('bindSysWidgetEvents', bindSysWidgetEvents);
    await step('bindAppsEvents', bindAppsEvents);      // 📦 앱 설치·삭제 자동 반영
    await step('bindDockPick', bindDockPick);
    await step('bindTapGate', bindTapGate);

    // 2) 기억해 둔 배치·설정 읽기
    await step('state', () => {
      S.use = store.get(K.use, {}); S.pin = store.get(K.pin, []); S.dockPin = store.get(K.dock, []);
      S.recent = store.get(K.recent, []);
      S.sats = store.get(K.sats, {}) || {};
      S.fnames = store.get(K.fname, {}) || {};
      S.orb = store.get(K.orb, null);
      // 홈 페이지 배치 · 아이콘 모양 · 메모를 기억해 둔 대로 (업데이트가 와도 그대로 살려요)
      S.icon = Object.assign({ shape: 'squircle', size: 1, alpha: 1 }, store.get(K.iconopt, {}) || {});
      let lay = store.get(K.layout, null);
      if (!lay || !lay.all) { const bak = store.get(K.layout + '.bak', null); if (bak && bak.all) lay = bak; }  // 🛟 백업에서 복구
      S.size = sizeKey();
      S.layouts = (lay && lay.all) ? lay.all : {};
      if (lay && lay.map && !(S.layouts && S.layouts.narrow)) {
        S.layouts.narrow = { pages: lay.pages || 3, grid: lay.grid || defaultGridFor('narrow'), map: lay.map };
      }
      S.memo = store.get(K.memo, '') || '';
    });
    await step('applySizeSlot', () => applySizeSlot(S.size));
    await step('applyHomeStyle', applyHomeStyle);
    await step('renderCats', renderCats);
    await step('clock', () => { tickClock(); setInterval(tickClock, 15000); });

    // 3) 앱 목록을 읽기 전에도 홈·독을 먼저 한 번 그려 둬요 (빈 화면 방지)
    await step('seedBuilt', seedBuilt);
    await step('renderHome(boot)', renderHome);
    if (SOLAR_MODE) await step('solarBoot', solarBoot);   // 🪐 위젯 창: 태양계를 바로 펼쳐요

    // 4) 배경 · 펫 — 여기서 하나가 실패해도 위의 홈·독은 그대로 남아요
    await step('stars', stars);
    if (!SOLAR_MODE) await step('initBattery', () => waitMax(initBattery(), 6000));
    if (!SOLAR_MODE) await step('initWeather', () => waitMax(initWeather(), 6000));
    await step('loadPet', loadPet);
    await step('FX.init', () => FX.init());
    await step('PHY.initTilt', () => PHY.initTilt());
    // 가끔(26초마다 1/3쯤) 구름이 숨을 쉬듯 오로라가 아주 잠깐 어려요
    await step('auroraTimer', () => setInterval(() => { if (!document.hidden && Math.random() < .34) aurora(3200); }, 26000));
    await step('nebula', nebula);
    await step('resizeNebula', () => {
      let nbt = 0;
      addEventListener('resize', () => { clearTimeout(nbt); nbt = setTimeout(nebula, 260); });
    });
    await step('wxButton', () => {
      if ($('wx')) $('wx').onclick = () => toast(S.weather ? (S.weather.place || '') + ' ' + S.weather.label + ' ' + Math.round(S.weather.temp) + '도' : '날씨는 구름 앱을 한 번 열면 사는 곳 기준으로 받아 와요');
    });

    // 5) 진짜 앱 목록 (폰 플러그인이 응답하지 않아도 8초 뒤엔 다음 단계로 넘어가요)
    await step('loadApps', () => waitMax(loadApps(false), 8000));
    await step('renderAfterApps', () => { renderHome(); renderDock(); });
    if (!SOLAR_MODE) await step('newShortcuts', () => waitMax(pullNewShortcuts(), 3000));   // 📌 꺼져 있는 사이 받은 바로가기
    await step('refreshNotifs', () => waitMax(refreshNotifs(), 5000));
    await step('loadCal', () => waitMax(loadCal(false), 5000));
    await step('calTimer', () => setInterval(() => { if (!document.hidden) loadCal(false); }, 15 * 60000));
    await step('visibility', () => document.addEventListener('visibilitychange', () => { if (!document.hidden) refreshNotifs(); }));
    await step('orbitLoop', () => { if (!SOL.loop) requestAnimationFrame(orbitLoop); });
    await step('holoReturn', () => { try { sessionStorage.setItem('holoReturn', '1'); } catch (e) { } });   // 뒤로가기로 대화창이 열리지 않게 app.js와 약속
    if (!SOLAR_MODE) await step('history', () => { try { history.pushState({ holo: 'home' }, '', ''); } catch (e) { } });
    // 🧭 폰 쪽(MainActivity)에 "지금 런처 화면이 살아 있다"고 알려 둬요.
    //    그래야 뒤로가기(손등 뒤집기 포함)가 대화창(index.html)으로 넘어가지 않고 런처에 머물러요.
    if (!SOLAR_MODE) await step('launcherAlive', () => tellLauncherAlive(true));
    if (!SOLAR_MODE) await step('homeState', () => {
      if (L && L.homeState) L.homeState().then(r => { S.defaultHome = !!(r && r.default); if (!S.defaultHome) toast('⚙ 에서 구름 홈을 기본 홈 앱으로 고를 수 있어요', 3600); }).catch(() => { });
    });
    // 앱이 홈 버튼으로 열렸다면 이미 이 화면이에요. 폰 앱에서 손 제스처 상태만 살짝 확인해 둬요.
    await step('handState', () => setTimeout(() => { if (OV && OV.handState) OV.handState().catch(() => { }); }, 1200));

    // 6) 마지막 점검: 홈 격자가 정말 그려졌는지 보고, 비어 있으면 한 번 더 그려요
    await step('verifyHome', () => {
      if (!SOLAR_MODE && !document.querySelectorAll('#home .app, #dock .app').length) { ensureLayout(); renderHome(); renderDock(); }
    });
    if (failed.length) console.warn('[구름 홈 시작] 실패한 단계:', failed.join(', '));
    window.GRUM_BOOT_OK = true;
  }

  /* ═══════════ ✊ (v1.0.18) 손 탭을 웹이 직접 눌러요 ═══════════
     왜 필요한가요: 손 커서가 독 아이콘 위에 와 있어도, 접근성 주입 좌표가 1~2% 어긋나거나
     화면 맨 아래(시스템 제스처 영역·인셋)에서는 '눌러도 아무 반응이 없었어요'.
     특히 하단 독(카톡 등)은 아이콘이 작아 조금만 빗나가도 빈 곳을 눌렀어요.
     → 구름 홈 화면에서는 웹이 그 자리 요소를 직접 찾아 누르고(살짝 빗나가면 가까운 아이콘에 자석처럼),
       정말 아무 것도 없을 때만 폰에 '직접 눌러 달라'고 해요. 좌표 오차 0. */
  const TAPMAG = { dock: 26, normal: 16 };        // 아이콘 사각형 바깥 이만큼(px)까지 자석

  function tapVisible(el) {
    if (!el || !el.getBoundingClientRect) return false;
    const r = el.getBoundingClientRect();
    if (r.width < 8 || r.height < 8) return false;
    if (r.bottom < 0 || r.top > innerHeight || r.right < 0 || r.left > innerWidth) return false;
    const cs = getComputedStyle(el);
    if (cs.visibility === 'hidden' || cs.display === 'none' || cs.pointerEvents === 'none') return false;
    let n = el;
    for (let i = 0; i < 10 && n && n !== document.body; i++, n = n.parentElement) {
      if (n.classList && (n.classList.contains('hidden') || n.classList.contains('away'))) return false;
    }
    return true;
  }

  function pickClickable(el) {
    let n = el;
    for (let i = 0; i < 9 && n && n !== document.body; i++, n = n.parentElement) {
      if (n.matches && n.matches('button, input, textarea, .app, .pa, .cell, [data-act], .hub, .node'))
        return (n.disabled || !tapVisible(n)) ? null : n;
      if (n.id === 'fx' || n.id === 'bg') return null;          // 배경 그림이면 여기 요소 없음
    }
    return null;
  }

  /** 커서 자리에서 가장 가까운 누를 것 (자석) — 독은 반경을 더 넓게 */
  function nearestTarget(x, y) {
    let best = null, bestD = 1e9;
    let list;
    try { list = document.querySelectorAll('#dock .app, #home .app, .pgrid > .app, #allgrid .app, .psheet .pa, #ring .node, button, [data-act]'); }
    catch (e) { return null; }
    for (const el of list) {
      if (el.disabled || !tapVisible(el)) continue;
      const r = el.getBoundingClientRect();
      const inDock = !!el.closest('#dock');
      const pad = inDock ? TAPMAG.dock : TAPMAG.normal;
      const dx = Math.max(r.left - x, 0, x - r.right), dy = Math.max(r.top - y, 0, y - r.bottom);
      const d = Math.hypot(dx, dy);
      if (d > pad + Math.min(r.width, r.height) * 0.30) continue;
      if (d < bestD) { bestD = d; best = el; }
    }
    return best;
  }

  function tapMiss(nx, ny) {
    try { if (OV && OV.handTapMiss) OV.handTapMiss({ x: nx, y: ny }).catch(() => { }); } catch (e) { }
  }

  /** ✊ 손 탭 (0~1 좌표). 웹이 눌렀으면 true, 폰에 넘겼으면 false */
  function grumClickAt(nx, ny) {
    try {
      const x = Math.max(0, Math.min(innerWidth - 1, nx * innerWidth));
      const y = Math.max(0, Math.min(innerHeight - 1, ny * innerHeight));
      if (LOCK.on) {                                        // 🔒 고정 중엔 🔒·⚙ 만
        const t0 = document.elementFromPoint(x, y);
        if (!t0 || !t0.closest || !t0.closest('#lockbtn, #setbtn, #sheet')) return true;
      }
      const under = document.elementFromPoint(x, y);
      if (under && under.closest && under.closest('#orbit')) {
        return window.grumTapOrbit ? window.grumTapOrbit(x, y) : false;   // 🪐 궤도 행성
      }
      const target = pickClickable(under) || nearestTarget(x, y);
      if (!target) { tapMiss(nx, ny); return false; }
      if (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA') {
        try { target.focus(); target.click(); } catch (e) { }
        return true;
      }
      try { target.click(); } catch (e) { tapMiss(nx, ny); return false; }
      return true;
    } catch (e) { tapMiss(nx, ny); return false; }
  }

  /** 🖕 다음 장 (웹이 페이지를 넘겼으면 true) */
  function grumFlip(dir) {
    try {
      if (LOCK.on || DR.on || S.view !== 'home') return false;
      flip(dir >= 0 ? 1 : -1);
      return true;
    } catch (e) { return false; }
  }

  /** ♿ 업데이트 뒤 '설정은 켜졌는데 연결이 끊긴' 상태를 한 번 알려 줘요 */
  function grumAccStale() {
    if (window.__grumAccStaleShown) return;
    window.__grumAccStaleShown = true;
    toast('♿ 업데이트로 접근성 연결이 끊겼어요 — ⚙ 설정 → 「접근성 설정 열기」에서 구름 홈을 껐다 켜 주세요', 5200);
  }

  /* ═══════════ 🪐 (v1.0.23) 태양계 위젯 모드 ═══════════
     홈 화면(One UI 등)에 올린 「구름이」 위젯을 누르면 투명 창이 떠요.
     · 위젯 자리에서 구름이가 커지며 태양계가 펼쳐지고(위젯 크기 → 전체), 뒤에는 원래 홈 화면이 비쳐요
     · 운석·블랙홀(원 그리기)·빅뱅(두 번 톡) 그대로 · 가운데 구름이를 한 번 더 누르면 손 시뮬레이션
     · 궤도에 떠 있는 앱을 누르면 그 앱이 열리고 창은 저절로 접혀요
     · 뒤로 가기 또는 태양계 바깥 빈 곳을 한 번 톡 → 위젯 자리로 작아지며 접혀요 */
  const SOL = { from: null, closing: false, loop: false, bound: false };
  function solarParse() {
    try {
      const p = new URLSearchParams(location.search || '');
      const n = k => parseFloat(p.get(k));
      const f = { bx: n('bx'), by: n('by'), bw: n('bw'), bh: n('bh') };
      return (isFinite(f.bx) && isFinite(f.by) && f.bw > 0 && f.bh > 0) ? f : null;
    } catch (e) { return null; }
  }
  /* 위젯 자리(화면 비율 0~1)에 맞춘 시작/끝 모양: 구름이를 위젯 한가운데, 바깥 궤도를 위젯 그림의 바깥 궤도에 */
  /* (v1.0.25) 태양계를 '위젯 자리 그대로' 펼쳐요: 구름이(궤도 중심)가 위젯 한가운데에 머물고 크기만 커져요.
     · base = 옮기기 전 구름이 자리(#home 변형 없이 잰 값) · dock = 펼친 뒤 옮겨 둘 거리(화면 밖으로 넘치지 않게 맞춤)
     · start = 위젯 크기(시작·접힘) */
  function solarBase() {
    const home = $('home'), c = cv();
    const keep = home ? home.style.transform : '';
    if (home) home.style.transform = 'none';
    const hr = home ? home.getBoundingClientRect() : { left: 0, top: 0 };
    const r = c ? c.getBoundingClientRect() : { left: 0, top: 0, width: innerWidth, height: innerHeight };
    if (home) home.style.transform = keep;
    return { cx: r.left + (O.cx || r.width / 2), cy: r.top + (O.cy || r.height * 0.46), hl: hr.left, ht: hr.top };
  }
  function solarShape(f) {
    const b = SOL.base || (SOL.base = solarBase());
    const R = O.R || Math.min(innerWidth, innerHeight) * 0.42;
    let wx = innerWidth / 2, wy = innerHeight * 0.46, ws = Math.min(innerWidth, innerHeight) * 0.32;
    if (f) { wx = (f.bx + f.bw / 2) * innerWidth; wy = (f.by + f.bh / 2) * innerHeight; ws = Math.min(f.bw * innerWidth, f.bh * innerHeight); }
    const s = Math.max(0.06, Math.min(0.95, (ws * 0.41) / R));   // 위젯 그림의 바깥 궤도 = 너비의 41%
    // 펼친 태양계도 위젯 자리에: 가로·세로로 화면 밖으로 나가지 않게만 살짝 맞춰요
    const ax = R + IR() * 1.4, ay = R * (O.tilt || 0.4) + IR() * 2.4 + (O.cr || 30) + 24;
    let tx = wx, ty = wy;
    tx = (2 * ax >= innerWidth) ? innerWidth / 2 : Math.max(ax, Math.min(innerWidth - ax, tx));
    ty = (2 * ay >= innerHeight) ? innerHeight / 2 : Math.max(ay + 24, Math.min(innerHeight - ay, ty));
    const dx = tx - b.cx, dy = ty - b.cy;
    return {
      origin: (b.cx - b.hl) + 'px ' + (b.cy - b.ht) + 'px',
      tf: 'translate(' + (wx - b.cx).toFixed(1) + 'px,' + (wy - b.cy).toFixed(1) + 'px) scale(' + s.toFixed(4) + ')',
      dock: 'translate(' + dx.toFixed(1) + 'px,' + dy.toFixed(1) + 'px)'
    };
  }
  function solarOpen(f) {
    SOL.from = f || null; SOL.closing = false;
    const home = $('home'), root = document.documentElement;
    if (!home) return;
    SOL.base = solarBase();
    const sh = solarShape(SOL.from);
    home.style.transition = 'none';
    home.style.transformOrigin = sh.origin;
    home.style.transform = sh.tf;
    home.style.opacity = '1';                 // 위젯 그림 자리에서 그대로 이어져 커져요 (두 개로 보이지 않게)
    root.classList.remove('solar-on');
    void home.offsetWidth;
    requestAnimationFrame(() => requestAnimationFrame(() => {
      home.style.transition = 'transform 640ms var(--ease-heavy)';
      home.style.transform = sh.dock;         // 펼친 뒤에도 위젯 자리에 머물러요
      root.classList.add('solar-on');
      try { PHY.petPop(); } catch (e) { }
      try { if (window.Native && Native.haptic) Native.haptic(1); } catch (e) { }
      setTimeout(() => { if (!SOL.closing) home.style.transition = ''; }, 700);
    }));
  }
  function solarClose(instant) {
    if (!SOLAR_MODE) return false;
    if (SOL.closing) return true;
    SOL.closing = true;
    const done = () => { try { if (SP && SP.close) SP.close().catch(() => { }); } catch (e) { } };
    if (instant) { done(); return true; }
    const home = $('home');
    if (home) {
      const sh = solarShape(SOL.from);
      home.style.transformOrigin = sh.origin;
      home.style.transition = 'transform 360ms cubic-bezier(.55,0,.75,.25)';
      home.style.transform = sh.tf;           // 위젯 크기로 작아져 위젯 그림과 겹쳐요
    }
    document.documentElement.classList.remove('solar-on');
    setTimeout(done, 350);
    return true;
  }
  /* 태양계 바깥인가 (궤도 타원 + 아이콘 여유보다 바깥) */
  function solarOutside(x, y) {
    const c = cv(); if (!c || !O.R) return false;
    const r = c.getBoundingClientRect();
    const cx = r.left + O.cx, cy = r.top + O.cy;
    const ax = O.R + IR() * 1.4, ay = O.R * O.tilt + IR() * 2.4 + (O.cr || 30) + 24;
    const dx = (x - cx) / ax, dy = (y - cy) / ay;
    return dx * dx + dy * dy > 1;
  }
  function solarOverlayOpen() {
    for (const id of ['orbpop', 'pick', 'sat', 'sheet', 'ring']) {
      const el = $(id); if (el && !el.classList.contains('hidden')) return true;
    }
    return false;
  }
  function bindSolarClose() {
    if (SOL.bound) return; SOL.bound = true;
    let d = null, timer = 0;
    addEventListener('pointerdown', e => {
      clearTimeout(timer);   // 두 번째 톡(빅뱅)이면 접지 않아요
      d = { x: e.clientX, y: e.clientY, t: performance.now(), ui: !!(e.target && e.target.closest && e.target.closest('button, input, textarea, .app, .pa')) };
    }, true);
    addEventListener('pointerup', e => {
      const s = d; d = null;
      if (!s || s.ui || SOL.closing || solarOverlayOpen()) return;
      if (performance.now() - s.t > 380 || Math.hypot(e.clientX - s.x, e.clientY - s.y) > 12) return;
      if (PHY.grab) return;                                   // 운석을 잡은 손가락
      if (!solarOutside(e.clientX, e.clientY)) return;
      timer = setTimeout(() => {
        if (SOL.closing || PHY.grab || (PHY.ring && PHY.ring.armed) || solarOverlayOpen()) return;
        solarClose(false);
      }, 340);
    }, true);
    addEventListener('pointercancel', () => { d = null; }, true);
  }
  function solarBoot() {
    document.documentElement.classList.add('solar');
    setPage(0, true);
    try { drawOrbit(performance.now()); } catch (e) { }
    if (!SOL.loop) { SOL.loop = true; requestAnimationFrame(orbitLoop); }
    solarOpen(solarParse());
    bindSolarClose();
    // 궤도 앱을 기억해 둔 목록에서 바로 읽어 와요 (뒤의 단계를 기다리지 않게)
    try { Promise.resolve(loadApps(false)).then(() => { try { buildOrbit(); } catch (e) { } }).catch(() => { }); } catch (e) { }
    try {
      if (!store.get('holo.solar.tip', false)) { store.set('holo.solar.tip', true); setTimeout(() => toast('구름이를 누르면 ✋ 손 시뮬레이션 · 바깥 빈 곳을 톡 누르면 접혀요', 3400), 900); }
    } catch (e) { }
  }
  window.grumSolarClose = () => solarClose(false);
  /* 🎙 (v1.0.24) 손 ✌️ 음성 명령: 폰이 알아들은 말을 그대로 넘겨줘요 (앱 이름이면 열고, 아니면 검색) */
  window.grumVoiceText = t => {
    const s = String(t || '').trim(); if (!s) return false;
    try { toast('“' + s + '”', 1600); handle(s); } catch (e) { }
    return true;
  };
  window.grumSolarOpen = f => { if (!SOLAR_MODE) return false; SOL.closing = false; solarOpen(f || null); return true; };

  window.grumClickAt = grumClickAt;
  window.grumFlip = grumFlip;
  window.grumAccStale = grumAccStale;

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', boot);
  else boot();
  // 시험·미리보기에서 쓰도록
  window.GrumHome = { S, O, FX, PHY, P, DR, handle, launch, showView, GRUM_VERSION, resolveApp, rankApps, appScore, openRing, closeRing, voice, refreshApps, PET, openPick, closePick, toggleOrb, orbPicks, defaultOrb, drawPet, orbitLayout, SOLAR, ringTint, BELT, nebula, ringRadii, petSize, iconHTML, paintURL, hourWarn, satApps, satCount, toggleSat, ensureSats, openSat, closeSat, openOrbPop, closeOrbPop, autoGroup, folderName, setFolderName, expandNotifications, refreshNotifs,
    // ✊ (v1.0.18) 손 탭·다음 장을 웹이 직접 처리 (grumClickAt·grumFlip)
    grumClickAt, grumFlip, nearestTarget, pickClickable,
    // 📦 (v1.0.21) 앱 설치·삭제 자동 반영 (앱 목록 지문·자동 맞춤·삭제)
    appsCheckNow, grumAppsCheck: appsCheckNow, doAutoSync, uninstallApp, finishUninstall, forgetApp, iconsDel,
    // 🔒 화면 고정 · 🏓 우주 아케이드
    LOCK, ARC, lockToggle, arcade: ARC,
    // 🪐 순환 멀티 페이지 · 자유 배치 · 폴더 · 위젯
    setPage, flip, grumBack, backHome, renderHome, renderPages, addWidget, placeWidgetAt, removeEntry, dropTo, startDrag, drUp, openFolder, closeFolder, addWidgets: addWidget, cellMenu, applyHomeStyle, ensureLayout, normalizeLayout, pageList, firstFreeIn, cover, loadCal,
    // 🛰️ 위성 탭 · 📌 하단 독 바꾸기
    moonSpots, orbitHit, satApps, dockPicks, renderDock, openDockPick, closeDockPick, pinDock, renderDockPick, addDock, removeDock, syncSysWidgets, addSystemWidget, cellMenu };
})();
