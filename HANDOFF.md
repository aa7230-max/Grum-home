# 🪐 구름 홈 — 대화창 없는 초경량 런처

이 저장소는 **구름 홈** 앱 하나만 담아요. 구름 AI 앱(`aa7230-max/clover`)과는 다른 패키지(`com.seacat.grumhome`)라 나란히 설치돼요.

## 3단 체계

- **구름 (`clover`)** — AI 대화 · 목소리 · 비서 서버
- **구름 홈 (여기)** — 런처 · 앱/위젯 관리 · 우주 홈 · 전 화면 손 시뮬레이션
- **소드 월드 (`Sward_world`)** — 게임 (웹/PWA)

각 저장소에서 자기 부분만 고치고, 서로는 "구름 앱을 연다 / 소드 월드 주소를 연다" 정도로만 이어져요.

## 이 앱이 하지 않는 일

- 구름 대화(`index.html`)·발성 랩·VRM·음성 모델을 넣지 않아요 → 대화창이 실수로 뜨는 오류가 없고, 앱이 가벼워요.
- 서버에 토큰을 저장하지 않아요. 캘린더는 폰에서 직접 읽어요.
- 카메라 영상(손 인식)은 저장하거나 보내지 않아요.

## 빌드

`.github/workflows/android.yml` 이 main 에 올리면 APK 를 만들어 `구름 홈 최신` 릴리스에 올리고 `version.json` 을 갱신해요.
로컬 빌드는 README 의 「빌드」를 보세요.

## v1.0.4 (2026-12-07)

- **실기기에서 앱이 1/9개(내장 4개)만 뜨고 앱 목록·위젯·손 조작이 모두 먹통이던 원인을 고쳤어요.**
  `android/app/build.gradle` 의 release 에 `minifyEnabled true`·`shrinkResources true` 가 켜져 있는데
  `proguard-rules.pro` 에 Capacitor 플러그인 keep 규칙이 없어서, R8 이 `GrumLauncherPlugin.apps()`·`openClover()`·`calendar()` 같은
  `@PluginMethod` 들과 MediaPipe 클래스를 전부 지워 버렸어요(웹은 이름으로 부르니 못 찾음).
- release 는 이제 **`minifyEnabled false` · `shrinkResources false`** — 리플렉션으로 부르는 것을 아예 줄이지 않아요(APK 약 27.9MB).
- 나중에 줄이기를 켜도 안전하도록 `proguard-rules.pro` 에 `com.seacat.grumhome.**`, `com.getcapacitor.**`, `@PluginMethod`, `com.google.mediapipe.**` keep 규칙을 넣어 뒀어요.
- 앱 목록을 못 읽으면 조용히 빈 화면으로 두지 않고 **까닭을 토스트로 보여 줘요** (`앱 목록을 불러오지 못했어요: …`).
- 📅 달력의 그날 일정 시트가 **뒤로가기·Esc 로도 닫히게** 했어요.
- `test/touch_check.py` — 궤도·독·서랍·설정 시트·달력 날짜를 실제로 눌러 확인(콘솔 오류 0).

## v1.0.3 (2026-12-07)

- 실기기에서 상단 바·독 테두리만 남고 가운데가 비던 문제(초기화 멈춤)를 고쳤어요.
- 앱이 처음 여는 `www/index.html` 이 곧 런처 화면이에요(`launcher.html` 과 같은 내용, 리다이렉트 없음).
- `launcher.js` 의 `boot()` 는 단계마다 따로 감싸서, 한 단계가 실패해도 별·은하수·구름펫·독·홈은 반드시 그려져요.
- 앱 목록을 읽기 전에도 내장 앱으로 홈·독을 먼저 그리고, 8초 안에 응답이 없으면 다음 단계로 넘어가요.
- `test/native_check.py` — 네이티브 흉내(정상·플러그인 폭발·초기화 한 단계 폭발) 점검.

## 확인한 화면

- 폰 412×892 · 패드 884×1104 · 패드 가로 1280×800 에서 콘솔 오류 0
- 폰·패드 모두 기본 홈 앱으로 등록되고 한 화면을 꽉 채움
