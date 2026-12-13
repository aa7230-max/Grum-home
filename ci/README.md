# 🤖 자동 빌드 (v1.0.22부터)

`.github/workflows/android.yml` 이 main 에 푸시될 때마다 APK 를 만들어 릴리스(`latest`)에 올리고 `version.json` 을 갱신해요.
`ci/android.yml` 은 같은 내용의 사본이에요.

## 서명 열쇠

- 열쇠는 `ci/grum-home.jks.enc` 에 **암호화된 채로** 들어 있어요 (AES-256, 비밀번호 없이는 못 열어요).
- 비밀번호는 저장소 Secret `GRUM_KS_PASS` 하나에만 넣어요 (Settings → Secrets and variables → Actions).
- 2026-12-13 에 새 열쇠로 바꿨어요. 예전 v1.0.21 이하와는 서명이 달라서, 한 번은 지우고 새로 깔아야 해요.
- 비밀번호를 잃어버리면 다시 새 열쇠를 만들어야 하니 따로 적어 두세요.
