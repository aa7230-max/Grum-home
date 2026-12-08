# 🪐 구름 홈 (Grum Home)

**대화창이 없는 초경량 안드로이드 홈(런처)** — 우주 홈 · 행성 궤도 앱 서랍 · 폰의 진짜 위젯 · 전 화면 손 시뮬레이션.

구름 앱(`aa7230-max/clover`)에서 런처 부분만 떼어 내 **따로 설치되는 앱**으로 만들었어요.

| 앱 | 패키지 | 맡는 일 |
|---|---|---|
| **구름** (`clover`) | `com.seacat.clover` | AI 대화 · 목소리 · 비서 서버 |
| **구름 홈** (이 저장소) | `com.seacat.grumhome` | 런처 · 앱/위젯 관리 · 우주 홈 · 손 시뮬레이션 |
| **소드 월드** (`Sward_world`) | 웹(PWA) | 게임 |

- 두 앱은 패키지가 달라 **나란히 설치**되고, 런처에서 「구름」 아이콘을 누르면 구름 앱이 열려요(대화창은 구름 앱에만 있어요).
- 이 앱 안에는 `index.html`(대화창) · 발성 랩 · VRM 3D 모델 · Piper/음성 모델이 **하나도 없어요.** 그래서 가볍고, 대화창이 실수로 튀어나오는 오류가 구조적으로 0이에요.

## 지금 들어 있는 것

- **🪐 홈 한 장**: 가운데 구름펫, 그 둘레를 도는 행성 궤도(앱 묶음), 하단 독, 검색·날씨·설정 한 줄
- **📱 앱 서랍·검색**: 폰에 깔린 앱 전체 · 아이콘은 폰에서 직접 읽어요(`QUERY_ALL_PACKAGES`)
- **🧩 진짜 안드로이드 위젯**: 삼성 캘린더·에브리타임·날씨 같은 폰 위젯을 홈에 그대로 올려요
- **📅 월간 달력 위젯**: 폰 캘린더를 **직접** 읽어요(서버 토큰 필요 없음)
- **✋ 전 화면 손 시뮬레이션**: 카메라로 손을 보고 커서·클릭·끌기·뒤로·최근 앱·볼륨·받아쓰기 (접근성 서비스 + 오버레이)
- **📲 새 판 확인**: `version.json` 을 보고 새 판이 있으면 앱 안에서 APK 를 받아 설치

## 🎞 모션 (v1.0.12)

**v1.0.12 손 조작** — 양옆 끝까지 닿고, 더 묵직하고, 제스처 역할이 정리됐어요.

| 항목 | v1.0.12 |
|---|---|
| 커서 가로 매핑 | 구간표 — 카메라 **0.22→화면 0.00, 0.78→화면 1.00** (가운데 1.6배 · 바깥 2.1배) |
| 커서 세로 매핑 | 구간표 — 카메라 **54%→화면 0.88(독), 56%→0.97, 58%→0.98, 60%→바닥** (속도 0.7배에서도 64%면 바닥) |
| 커서 감쇠 | 손(카메라) 좌표에서 One-Euro **minCut 0.62**(펼친 화면 0.70) · beta 5.6 · 데드 밴드 **0.75%** · **정지 잠금 0.15초**(벗어남 1.55배, 느린 평균에 안착) |
| 자석 | 홈 아이콘 0.066×화면폭(하단 독 1.25배) · 접근성 단추 0.102(하단 1.8배 세로 여유) · 붙는 힘 0.90 |
| 제스처 | 👆 엄지+검지 = 왼쪽 클릭·끌기 · 🖱 엄지+중지 = 오른쪽 클릭 · ✊ 주먹 = 클릭 · 🤚↩️ 손등 = 뒤로 · 👎 엄지 아래 = 손 조작 끄기 · 👍 엄지 위 = 최근 앱 |
| 손끝·마디 | 랜드마크 스무딩 (손목 0.86 · 손바닥 0.80 · 엄지 0.55 · PIP 0.50 · DIP 0.46 · TIP 0.45 · z 20% 더) |
| 핀치 판정 | 손바닥 크기로 나눈 3D 거리(z 0.55) · 붙음 0.25 / 떼 0.40 / 확실히 0.55 · 2프레임 확인 (오른쪽 클릭은 0.21 / 0.34 / 0.46) |
| 클릭 잠금 | 접촉 순간 커서를 **0.17초 전 자리**에 잠그고 끌기는 그 자리에서 이어짐 |
| 위쪽 안전선 | 상태바 + 24dp 아래에서만 끌기 시작 (알림창 내리기 차단 — 그대로) |
| 진동 | 자석 틱(EFFECT_TICK) · 클릭(EFFECT_CLICK + 25ms) · 끌기 18ms · 길게 60ms |
| 클릭 리플 | 커서가 22% 안쪽으로 눌렸다가 0.34초 동안 두 겹 물결로 퍼져요 |
| 블랙홀 원 | 300° 돌리면 소환 · 반지름 12px 부터 · 찌그러짐 1.05배까지 허용 · **닫힌 원**(끝점이 시작점으로, 길이 ≥ 2.6×반지름)만 인정 — 곧은 끌기는 원이 아니에요 |

전환은 **transform·opacity 두 가지만** 움직여요. filter·backdrop-filter·width/left/top 은 쓰지 않아요(매 프레임 다시 그리면 끊겨요).

| 전환 | 시간 | 곡선 |
|---|---|---|
| 좌우 페이지 | 480ms (남은 거리에 따라 210~480ms) | `cubic-bezier(0.19, 1, 0.22, 1)` (질량감 있는 감속) — 순환 경계는 판을 고정하고 두 페이지를 미끄러뜨려요 |
| 앱 서랍 | 440ms | 위와 같음 — 손가락을 따라올 때는 트랜지션 없이 1:1 |
| 시트·모달 | 360ms | 위와 같음 |
| 버튼·아이콘 누름 | 220~260ms | 위와 같음 (튀는 곡선 대신) |

- 손가락 추종은 `requestAnimationFrame` 으로 **프레임에 한 번만** transform 을 써요.
- 서랍이 올라오면 홈은 `scale(.96)` + 아주 살짝 위로 물러나고 어두워져요(어둑함은 투명도만 바꾸는 `#dim`).
- 다 열리면 홈은 화면에서 내려 그리기 비용을 아끼고, 닫을 때 다시 드러나며 제자리로 돌아와요.

## 폰에 설치

1. [Releases](https://github.com/aa7230-max/Grum-home/releases/latest) 에서 **`grum-home.apk`** 를 받아 설치 (출처를 모르는 앱 허용).
2. 폰 설정 → **기본 앱 → 홈 앱** → **구름 홈** 선택.
3. 처음 한 번: 📅 달력 권한 허용(월간 달력 위젯), ✋ 손으로 조작을 켤 때 카메라·다른 앱 위에 표시·접근성(**구름 홈이 손을 따라 눌러 주기**)을 켜 주세요.

## 갤럭시 패드 · Z 폴드

- `AndroidManifest.xml` 에 `HOME`/`DEFAULT` 런처 인텐트와 `resizeableActivity="true"`, 회전·폴드·화면 크기 변화를 직접 처리하는 `configChanges` 가 들어 있어요.
- `supports-screens` 를 small ~ xlarge 까지 열어 두어 폰(412×892)·Z 폴드 접힘/펼침·갤럭시 패드(884×1104, 1280×800)에서 **한 화면을 꽉 채워** 그려요. 화면이 바뀌어도 앱을 다시 만들지 않아요.

## 빌드

로컬 빌드에는 **JDK 17 이상** 이 필요해요(Capacitor 8 · 이 저장소는 JDK 17 로도 빌드돼요). `JAVA_HOME` 을 JDK 21 로 두고 아래를 실행하세요.

```bash
npm ci                                    # @capacitor/android 만 씁니다
sh scripts/sync-web.sh                    # www → android/app/src/main/assets/public (index.html 포함)
cd android && ./gradlew assembleRelease -PgrumBuild=9
# -> android/app/build/outputs/apk/release/app-release.apk
```

- 서명 열쇠 `grum-home.jks` 는 **저장소에 넣지 않아요.** 로컬에서는 저장소 위(`../grum-home.jks`)에 두고 `GRUM_KS_FILE`·`GRUM_KS_PASS` 로 알려 주세요. GitHub Actions 에서는 Secret `GRUM_KS_B64`(base64) · `GRUM_KS_PASS` 에서 꺼내 씁니다. 같은 열쇠로 서명해야 새 판이 예전 판 위에 덮여 설치돼요(배치·설정이 남아요).
- 빌드는 `com.seacat.grumhome` 패키지, 화면은 `www/launcher.html` 하나예요(`www/index.html` 은 앱이 먼저 여는 자리라 런처로 한 번 넘겨 줍니다).

## 자동 빌드 · 업데이트

`.github/workflows/android.yml` — main 에 `android/`·`www/` 등이 바뀌면 APK 를 만들어 **`구름 홈 최신`** 릴리스에 올리고 `version.json` 을 갱신해요.
앱은 홈 설정(⚙) → **앱 업데이트** 에서 `version.json` 과 지금 판을 비교해 새 판을 알려 주고, 「새 판 설치」로 바로 받아 설치해요.

## 폴더

```
www/                 런처 화면 (launcher.html · launcher.js · launcher-icons.js · native.js · sw.js · manifest)
  img/red/           가운데 구름펫 그림 두 장 (13KB)
android/             Capacitor 안드로이드 프로젝트
  app/src/main/java/com/seacat/grumhome/
    MainActivity.java        홈 화면(한 장)
    GrumLauncherPlugin.java  앱 목록·아이콘·실행·검색·캘린더·날씨 자리·구름 앱 연결
    GrumWidgetPlugin.java    폰의 진짜 위젯을 홈 위에
    GrumOverlayPlugin.java   ✋ 손 조작 켜기/끄기
    OverlayService.java      손 커서·미니맵·배지 (대화·펫 없음)
    HandSwipe.java           MediaPipe 손 인식
    GrumAgentService.java    접근성: 대신 누르기
    GrumVoicePlugin.java     짧게 읽기·한 번 듣기
    GrumUpdatePlugin.java    새 APK 받아 설치
version.json         지금 배포된 판
```
