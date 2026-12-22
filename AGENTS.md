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
  - `debug` 및 `release` 빌드 모두 동일한 고정 키스토어로 서명하여, 기존 앱 삭제나 구글 로그인·대화목록 초기화 없이 덮어쓰기 업데이트가 가능하도록 유지한다.
- **버전 관리:** 기능 수정 및 패치 시 `android/app/build.gradle.kts`의 `versionCode`를 `+1` 올리고 `versionName`을 순차 업데이트한다.
- **최신 워크플로우 유지:** `.github/workflows/` 내 빌드 워크플로우는 Node.js 24 지원 최신 액션(`actions/checkout@v5`, `actions/setup-java@v5`, `gradle/actions/setup-gradle@v5`, `actions/upload-artifact@v6`, `softprops/action-gh-release@v3` 등)으로 유지하여 deprecation 경고가 발생하지 않게 한다.

## 3. 데이터 무결성 및 기존 검증 로직 보호
- **절대 원칙:** 외부 유료 API나 `GEMINI_API_KEY`를 절대 사용하지 않는다.
- **검증된 로직 보호:** 이미 검증 완료된 아래 기능은 임의로 훼손하지 않는다.
  - 구글 로그인(`● 로그인됨`) 세션 및 `CookieManager` 쿠키 유지 로직
  - 모바일 표준 User-Agent 설정 (`WebViewExtractor.kt`)
  - 4개 모델 전용 URL 규격 및 파라미터 (`udm=50`, `arv=6`, `arv=5`, `arv=4`) — 도메인은 `"https://" + "www.google.com" + "/search"` 결합 유지
  - Hydrogen → Helium → Neon → Carbon 4단계 순차 릴레이 파이프라인
  - 제미나이 스타일 좌측 슬라이드 대화목록(`ModalNavigationDrawer`) 및 `+ 새 채팅` UI
- **대화 데이터 보존:** 이 앱은 외부 JSON 파일 백업 UI 대신 **앱 내부 로컬 저장소(`ChatHistoryStore`, `filesDir/chat_sessions.json` + `SharedPreferences`) 기반 좌측 대화목록 방식**을 사용한다. 업데이트 후에도 기존 대화 내역이 유실되지 않도록 JSON 스키마 하위 호환성(및 구버전 `chat_history.json` 자동 이관)을 항상 유지한다.

## 4. 테스트 → 자동 배포 → 완료 대기 절차
1. 코드 수정 후 반드시 **로컬 단위 테스트 및 빌드 검증**을 먼저 수행한다.
   - 신규 파싱·정제·렌더링 로직 추가 시 관련 단위 테스트 케이스(하단 면책문구 절단, 첫 주어 보존, 고유명사 보존, 마크다운 파싱 등)를 함께 추가한다.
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
