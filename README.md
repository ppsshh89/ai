# 4원소 AI 단톡방 (`ppsshh89/ai`)

API 키(`GEMINI_API_KEY`)나 외부 유료 API 없이, **지정된 삼성 브라우저 기반 구글 검색 AI 모드 웹 주소 4개(Hydrogen, Helium, Neon, Carbon)** 만을 카카오톡 단톡방처럼 순차 호출·종합하는 프로젝트입니다.

## 구성

1. **삼성 브라우저용 카톡형 웹 런처 (`index.html`)**
   - 접속 주소: `https://ppsshh89.github.io/ai/`
   - 질문 입력 시 모델별 역할 프롬프트가 주입된 직통 링크(`<a>`)를 말풍선으로 생성
   - 새 탭에서 답변 복사 후 복귀(`visibilitychange`) 시 클립보드 내용을 자동 감지해 말풍선에 반영
   - 3개 의견이 모이면 `[원래 질문 + 의견 요약]`이 담긴 **Carbon(`arv=4`) 의장 최종 판결** 링크 자동 활성화
   - JSON 백업 저장/복원(`AI단톡방_자동백업.json`) 지원

2. **단독 설치형 Android APK (`android/`)**
   - 기술 스택: Kotlin + Jetpack Compose(다크모드 카톡 단톡방 UI) + 내장 WebView 컨트롤러
   - 갤럭시 삼성 인터넷 모바일 User-Agent 적용 및 `CookieManager` 구글 로그인 세션 유지
   - 캡차(reCAPTCHA)나 로그인 요구 감지 시 WebView 창을 띄워 사용자가 직접 완료 후 이어서 진행
   - 봇 탐지 방지 순차 호출: `Hydrogen → Helium → Neon → Carbon` 1개씩 순차 로드
   - 스트리밍 완료 감지 후 JS(`evaluateJavascript`)로 답변 본문 추출 → 말풍선 자동 표시
   - 로컬 저장 + `Documents/AI단톡방_자동백업.json` 단일 파일 자동 백업 및 복원 지원

3. **자동 빌드 (`.github/workflows/build-apk.yml`)**
   - `main` 브랜치 푸시 시 GitHub Actions에서 `4원소AI단톡방-latest.apk` 자동 빌드
   - **Actions → Artifacts** 및 **Releases (`latest`)** 에서 다운로드 가능

## 사용 모델 주소 규격

도메인은 `"https://" + "www.google.com" + "/search"` 로 결합하며 아래 파라미터를 사용합니다.

| 모델 | 역할 | 쿼리 파라미터 |
| --- | --- | --- |
| **Hydrogen** | 빠른 핵심·후보 조사 | `?hl=ko&sclient=mobile-gws-wiz-hp&aep=126&udm=50&csuir=1&q={Q}&oq={Q}` |
| **Helium** | 가성비·실속 분석 (`arv=6`) | `?hl=ko&sclient=mobile-gws-wiz-hp&aep=126&udm=50&arv=6&csuir=1&q={Q}&oq={Q}` |
| **Neon** | 단점·광고 필터링·팩트체크 (`arv=5`) | `?hl=ko&sclient=mobile-gws-wiz-hp&aep=126&udm=50&arv=5&csuir=1&q={Q}&oq={Q}` |
| **Carbon** | 최종 의장 판결 (`arv=4`) | `?hl=ko&sclient=mobile-gws-wiz-hp&udm=50&arv=4&zs=1&q={Q}&oq={Q}` |
