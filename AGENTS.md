# AGENTS.md — 4원소 AI 단톡방 (`ppsshh89/ai`) 전역 작업 규칙

이 저장소에서 작업하는 모든 에이전트는 아래 전역 규칙을 **예외 없이 상시 준수**한다.

---

## 1. 언어 및 소통 원칙
- 사고 과정(Thinking), 작업 상태 표시, 코드 주석, 커밋 메시지, 아티팩트 카드 제목, 최종 브리핑 등 **모든 출력과 인터페이스는 100% 한국어**로만 작성한다.

## 2. 빌드·서명 및 GitHub Actions 파이프라인 보호
- **앱 이름 / 패키지명(`applicationId`):** `4원소 AI 단톡방` / `com.ppsshh89.fourai`
- **고정 키스토어 서명 유지:**
  - 키스토어 경로: `android/app/fixed-debug.keystore` (`signingConfigs.fixedDebug`, alias: `androiddebugkey`)
  - 인증서 SHA-256: `63:7F:D3:44:61:65:E3:82:6A:DB:31:02:E4:E3:46:80:11:79:D6:91:4E:0F:F7:62:F4:3A:B5:96:9A:E2:14:F7`
  - `debug` 및 `release` 빌드 모두 동일한 고정 키스토어로 서명하여, 기존 앱 삭제나 대화목록 초기화 없이 덮어쓰기 업데이트가 가능하도록 유지한다.
- **버전 관리:** 기능 수정 및 패치 시 `android/app/build.gradle.kts`의 `versionCode`를 `+1` 올리고 `versionName`을 순차 업데이트한다.
- **최신 워크플로우 유지:** `.github/workflows/` 내 빌드 워크플로우는 Node.js 24 지원 최신 액션(`actions/checkout@v5`, `actions/setup-java@v5`, `gradle/actions/setup-gradle@v5`, `actions/upload-artifact@v6`, `softprops/action-gh-release@v3` 등)으로 유지하고, 릴리즈 APK 파일명은 영문(`4element-ai-chat-latest.apk`, `4element-ai-chat-debug.apk`)을 유지한다.

## 3. 구글 약관 준수 아키텍처 및 데이터 무결성 보호
- **절대 원칙 (v2.0.0 정책 전환):**
  - 백그라운드 WebView 자동 스크래핑 및 구글 로그인 쿠키 추출을 **절대 재도입하지 않는다**.
  - 모든 4단계 자동 토론은 사용자가 상단 설정(⚙️)에서 직접 등록한 **Google AI Studio 무료 티어 API 키**로 **공식 Gemini REST API (`https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent`, `x-goog-api-key` 헤더)**를 호출해 실행한다.
  - API 키는 코드·저장소·로그에 절대 하드코딩하거나 커밋하지 않고, 기기 로컬 저장소(`ApiSettingsStore`, `EncryptedSharedPreferences` 우선)에만 보관하며 `android:allowBackup="false"`를 유지한다.
- **검증된 로직 보호:** 아래 기능은 임의로 훼손하지 않는다.
  - 4단계 동료 토론 티키타카 파이프라인 (`Hydrogen` 초안 제안 → `Helium` 실속 보완·태클 → `Neon` 팩트체크 → `Carbon` 의장 최종 교통정리)
  - 무료 티어 호환 기본 모델 매핑 및 자동 폴백 (`1~3단계: gemini-helium → gemini-2.5-flash`, `4단계: gemini-2.5-pro → gemini-helium` 고추론 프롬프트) 및 설정에서 모델명 직접 변경 기능
  - 4단계 의장 카드 하단 **`[👑 삼브 웹 카본(실시간 검색)으로 최종 검수]`** 버튼 (`androidx.browser:browser` Custom Tabs 인앱 팝업, 도메인은 `"https://" + "www.google.com" + "/search?hl=ko&sclient=mobile-gws-wiz-hp&udm=50&arv=4&zs=1&q="` 결합 유지)
  - 제미나이 스타일 좌측 슬라이드 대화목록(`ModalNavigationDrawer`) 및 `+ 새 채팅` UI
- **대화 데이터 보존:** 이 앱은 외부 JSON 파일 백업 UI 대신 **앱 내부 로컬 저장소(`ChatHistoryStore`, `filesDir/chat_sessions.json` + `SharedPreferences`) 기반 좌측 대화목록 방식**을 사용한다. 업데이트 후에도 기존 대화 내역이 유실되지 않도록 JSON 스키마 하위 호환성(및 구버전 `chat_history.json` 자동 이관)을 항상 유지한다.

## 4. 테스트 → 자동 배포 → 완료 대기 절차
1. 코드 수정 후 반드시 **로컬 단위 테스트 및 빌드 검증**을 먼저 수행한다.
   - 신규 API 요청/응답 파싱·프롬프트 조립·폴백·카본 URL·마크다운 파싱 로직 추가 시 관련 단위 테스트 케이스를 함께 추가한다.
   - Android 단위 테스트: `cd android && ./gradlew testDebugUnitTest`
   - 로컬 APK 빌드 검증: `cd android && ./gradlew assembleDebug assembleRelease`
2. 로컬 검증이 100% 통과하면 `main` 브랜치에 **한국어 커밋 메시지**로 자동 커밋 및 푸시한다.
3. 푸시 후 **GitHub Actions 빌드가 최종 성공(초록불)할 때까지 대기·확인**하고, 실패 시 원인을 분석해 즉시 수정 후 재푸시한다.
4. 아티팩트나 문서를 생성할 때는 영문 파일명 대신 **명확한 한국어 제목/URL 아티팩트 카드**로 제공한다.

## 5. 작업 완료 시 필수 출력 포맷
모든 작업과 GitHub Actions 빌드 성공 확인이 끝나면 마지막에 반드시 아래 코드블록을 출력한다.

```text
[제미나이 연동용 작업 브리핑]
- 최신 버전 / 커밋: vX.X.X (versionCode XX) / main 커밋 해시 / GitHub Actions Run #XX 성공
- 변경된 핵심 파일: (AGENTS.md 포함 수정된 파일 목록)
- 반영 완료 내역: (이번에 수정·추가된 핵심 로직 요약)
- 테스트 통과 현황: (기존 XX건 + 신규 XX건 = 총 XX건 통과)
- 특이사항 / 다음 확인 포인트: (있을 경우만 기재)
```
