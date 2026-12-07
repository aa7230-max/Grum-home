# 🤖 자동 빌드 켜기 (한 번만)

`ci/android.yml` 은 GitHub Actions 에서 APK 를 만들어 릴리스에 올리고 `version.json` 을 갱신하는 정의예요.
지금은 **Pickle GitHub 앱에 `Workflows` 권한이 없어서** `.github/workflows/` 로 옮겨 올리지 못했어요.
아래 둘 중 하나만 하면 켜져요.

## 방법 1 — 권한 주기 (권장, 한 번만)

1. https://github.com/apps/pickle/installations/new → 저장소 `Grum-home` 선택 → **Workflows** 권한 허용
2. 그다음 채팅에서 "구름 홈 워크플로 올려 줘"라고 말하면 끝.

## 방법 2 — 직접 올리기 (권한 없이)

1. GitHub 에서 `Grum-home` → **Add file → Create new file**
2. 파일 이름: `.github/workflows/android.yml`
3. `ci/android.yml` 내용을 그대로 붙여넣고 **Commit**

## 서명 열쇠 Secret 두 개

빌드가 서명하려면 저장소 Secret 이 필요해요 (Settings → Secrets and variables → Actions → New repository secret):

| 이름 | 값 |
|---|---|
| `GRUM_KS_B64` | `grum-home.jks` 를 base64 로 바꾼 글자 (아래 명령의 출력 전체) |
| `GRUM_KS_PASS` | 그 열쇠의 비밀번호 |

```bash
# 열쇠 파일을 base64 글자로 (한 줄로 나옵니다)
base64 -w0 grum-home.jks; echo
```

> `grum-home.jks` 는 이 저장소에 올리지 않아요. 같은 열쇠로 서명해야 새 판이 예전 판 위에 덮여 설치돼요(배치·설정이 남아요).
> 열쇠 파일은 `work/grum-home/grum-home.jks` 에 있고 비밀번호는 같은 폴더 `.ks-pass` 에 있어요.
