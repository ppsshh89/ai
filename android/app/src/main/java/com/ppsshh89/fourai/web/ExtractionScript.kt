package com.ppsshh89.fourai.web

/**
 * 구글 검색 AI 모드(udm=50) 화면에서
 * 1) 캡차·로그인 요구 감지
 * 2) 스트리밍 진행 여부 확인
 * 3) UI 노이즈를 제거한 깔끔한 한국어 AI 답변 본문 및 출처 추출
 * 을 수행하는 JavaScript 모음.
 */
object ExtractionScript {

    /**
     * 현재 WebView 페이지의 상태(AUTH/CAPTCHA/LOADING/STREAMING/READY)와
     * 정제된 AI 답변 본문을 JSON 문자열로 반환하는 스크립트
     */
    val EXTRACT_AI_ANSWER_JS: String = """
        (function() {
          try {
            const href = String(location.href || "");
            const bodyText = (document.body && document.body.innerText) ? document.body.innerText : "";
            const bodyLower = bodyText.toLowerCase();

            // 1. 캡차(reCAPTCHA / 비정상 트래픽) 감지 - 자동 우회 없이 사용자 직접 해결 유도
            const hasCaptchaDom = !!(
              document.querySelector('form#captcha-form') ||
              document.querySelector('#recaptcha') ||
              document.querySelector('.g-recaptcha') ||
              document.querySelector('iframe[src*="recaptcha"]') ||
              document.querySelector('iframe[title*="reCAPTCHA"]')
            );
            const isSorryUrl = href.indexOf('/sorry/') !== -1;
            const hasCaptchaText =
              bodyText.indexOf('비정상적인 트래픽') !== -1 ||
              bodyText.indexOf('로봇이 아닙니다') !== -1 ||
              bodyLower.indexOf('unusual traffic') !== -1 ||
              bodyLower.indexOf('not a robot') !== -1;

            if (isSorryUrl || hasCaptchaDom || (hasCaptchaText && bodyText.length < 2500)) {
              return JSON.stringify({
                status: 'CAPTCHA',
                text: '',
                textLength: 0,
                isStreaming: false,
                sources: [],
                pageUrl: href,
                debugHint: '보안 확인(캡차) 화면 감지'
              });
            }

            // 2. 구글 로그인 페이지 이동 또는 로그인 강제 화면 감지
            const isLoginUrl =
              href.indexOf('accounts.google.com/v3/signin') !== -1 ||
              href.indexOf('accounts.google.com/ServiceLogin') !== -1 ||
              href.indexOf('accounts.google.com/signin') !== -1;
            const isLoginWall =
              (bodyText.indexOf('Google 계정에 로그인') !== -1 ||
               bodyText.indexOf('계속하려면 로그인') !== -1 ||
               bodyLower.indexOf('sign in to continue') !== -1) &&
              bodyText.length < 1800;

            if (isLoginUrl || isLoginWall) {
              return JSON.stringify({
                status: 'LOGIN',
                text: '',
                textLength: 0,
                isStreaming: false,
                sources: [],
                pageUrl: href,
                debugHint: '구글 로그인 필요 화면 감지'
              });
            }

            // 3. 스트리밍 또는 생성 진행 중 인디케이터 감지
            const hasStopButton = !!(
              document.querySelector('button[aria-label*="중지"]') ||
              document.querySelector('button[aria-label*="Stop"]') ||
              document.querySelector('[role="button"][aria-label*="중지"]')
            );
            const hasBusyMarker = !!(
              document.querySelector('[role="main"] [aria-busy="true"]') ||
              document.querySelector('main [aria-busy="true"]') ||
              document.querySelector('[role="progressbar"]')
            );
            const hasGeneratingText =
              bodyText.indexOf('답변 생성 중') !== -1 ||
              bodyText.indexOf('생각하는 중') !== -1 ||
              bodyText.indexOf('Generating') !== -1 ||
              bodyText.indexOf('Thinking…') !== -1;

            const isStreaming = hasStopButton || hasBusyMarker || hasGeneratingText;

            // 노이즈 요소 판별용 헬퍼
            const EXCLUDE_SELECTOR = [
              'script', 'style', 'noscript', 'svg', 'canvas', 'iframe',
              'header', 'footer', 'nav', 'form[role="search"]',
              '[role="navigation"]', '[role="dialog"]', '[role="menu"]', '[role="listbox"]',
              '[data-text-ad]', '.uEierd',
              '[aria-label*="광고"]', '[aria-label*="Sponsored"]',
              '[aria-label*="좋아요"]', '[aria-label*="싫어요"]',
              '[aria-label*="공유"]', '[aria-label*="피드백"]',
              '[aria-label*="복사"]'
            ].join(',');

            const NOISE_LINES = [
              'AI 개요', 'AI 모드', 'AI 대답', 'AI 답변',
              'AI 대답에는 오류가 있을 수 있습니다.',
              'AI 답변에는 오류가 있을 수 있습니다.',
              '생성형 AI는 실험용입니다.',
              '자세히 알아보기', '더보기', '모두 표시', '접기',
              '좋아요', '싫어요', '공유', '복사', '피드백 보내기', '피드백',
              '관련 질문', '질문하기', '후속 질문하기', '무엇이든 물어보세요',
              '검색', '전체', '이미지', '동영상', '뉴스', '지도', '쇼핑', '도서',
              '로그인', '설정', '도구', '약관', '개인정보처리방침', '출처'
            ];

            function isNoiseLine(line) {
              if (!line) return true;
              const trimmed = line.trim();
              if (!trimmed) return true;
              if (trimmed.length <= 1) return true;
              if (NOISE_LINES.indexOf(trimmed) !== -1) return true;
              if (/^https?:\/\/\S+$/i.test(trimmed)) return true;
              if (/^[\d\s·•.,]+$/.test(trimmed)) return true;
              if (trimmed.startsWith('AI 모드에 관해') || trimmed.startsWith('의견 보내기')) return true;
              if (trimmed.startsWith('결과 더보기') || trimmed.startsWith('답변이 도움이')) return true;
              return false;
            }

            // DOM 복제본에서 깔끔한 줄바꿈 텍스트 추출
            function extractCleanText(el) {
              if (!el) return '';
              const clone = el.cloneNode(true);
              clone.querySelectorAll(EXCLUDE_SELECTOR).forEach(function(n) { n.remove(); });
              clone.querySelectorAll('button').forEach(function(b) {
                const bt = (b.innerText || b.textContent || '').trim();
                if (bt.length <= 14 || isNoiseLine(bt)) b.remove();
              });

              // 블록 요소 앞뒤에 개행을 넣어 가독성 유지
              const blockTags = clone.querySelectorAll('p, li, h1, h2, h3, h4, h5, h6, tr, br, div');
              blockTags.forEach(function(node) {
                const tag = node.tagName.toLowerCase();
                if (tag === 'li') {
                  node.insertBefore(document.createTextNode('\n• '), node.firstChild);
                } else if (tag === 'br') {
                  node.replaceWith(document.createTextNode('\n'));
                } else if (tag === 'h1' || tag === 'h2' || tag === 'h3' || tag === 'h4') {
                  node.insertBefore(document.createTextNode('\n\n'), node.firstChild);
                  node.appendChild(document.createTextNode('\n'));
                } else if (tag === 'p' || tag === 'tr') {
                  node.appendChild(document.createTextNode('\n'));
                }
              });

              const raw = (clone.textContent || '').replace(/\u00a0/g, ' ').replace(/\r/g, '');
              const rawLines = raw.split('\n');
              const cleaned = [];
              let prevLine = '';

              for (let i = 0; i < rawLines.length; i++) {
                const line = rawLines[i].replace(/[ \t]+/g, ' ').trim();
                if (isNoiseLine(line)) continue;
                if (line === prevLine) continue;
                cleaned.push(line);
                prevLine = line;
              }
              return cleaned.join('\n').replace(/\n{3,}/g, '\n\n').trim();
            }

            // 4. AI 모드 본문 후보 컨테이너 점수화 탐색
            function scoreCandidate(el, text) {
              if (!text || text.length < 30) return -1;
              let score = Math.min(text.length, 3000) * 0.4;
              const pCount = el.querySelectorAll('p').length;
              const liCount = el.querySelectorAll('li').length;
              const hCount = el.querySelectorAll('h1, h2, h3, h4').length;
              score += pCount * 45 + liCount * 35 + hCount * 40;

              const attrs = (el.getAttribute('data-attrid') || '') + ' ' +
                            (el.getAttribute('data-container-id') || '') + ' ' +
                            (el.getAttribute('data-xid') || '') + ' ' +
                            (el.getAttribute('class') || '');
              if (/ai|aim|mcpr|overview|magi|response|answer/i.test(attrs)) score += 320;
              if (el.hasAttribute('data-mcpr') || el.hasAttribute('data-mg-cp')) score += 400;

              // 검색창 자체나 프롬프트 에코가 너무 큰 컨테이너는 감점
              if (el.querySelectorAll('textarea').length > 0) score -= 280;
              return score;
            }

            const selectorGroups = [
              '[data-mcpr], [data-mg-cp], [data-attrid*="ai"], [data-xid*="aim"], [data-container-id*="ai"]',
              '[role="main"] article, [role="main"] section, main article, main section',
              '#center_col > div, #rso > div, [role="main"] > div, main > div',
              '[role="main"], #center_col, #rso, main'
            ];

            let bestText = '';
            let bestEl = null;
            let bestScore = -1;

            for (let g = 0; g < selectorGroups.length; g++) {
              const nodes = document.querySelectorAll(selectorGroups[g]);
              for (let i = 0; i < nodes.length; i++) {
                const el = nodes[i];
                const t = extractCleanText(el);
                if (t.length < 30 || t.length > 12000) continue;
                const sc = scoreCandidate(el, t);
                if (sc > bestScore) {
                  bestScore = sc;
                  bestText = t;
                  bestEl = el;
                }
              }
              // 높은 우선순위 그룹에서 충분히 좋은 본문을 찾으면 즉시 확정
              if (g === 0 && bestText.length >= 120) break;
              if (g === 1 && bestText.length >= 180) break;
            }

            // 최후 폴백: 전체 body에서 정제 텍스트 추출
            if (bestText.length < 30 && document.body) {
              bestText = extractCleanText(document.body);
              bestEl = document.body;
            }

            // 5. 출처 링크 추출 (구글 자체 링크 제외, 최대 4개)
            const sources = [];
            const seenUrls = {};
            const linkRoot = bestEl || document.querySelector('[role="main"]') || document.body;
            if (linkRoot) {
              const anchors = linkRoot.querySelectorAll('a[href^="http"]');
              for (let i = 0; i < anchors.length && sources.length < 4; i++) {
                const a = anchors[i];
                const u = a.getAttribute('href') || '';
                if (!u || seenUrls[u]) continue;
                if (u.indexOf('google.com') !== -1 || u.indexOf('googleusercontent.com') !== -1) continue;
                if (u.indexOf('gstatic.com') !== -1 || u.indexOf('youtube.com/watch') !== -1) continue;
                let title = (a.innerText || a.textContent || '').replace(/\s+/g, ' ').trim();
                if (title.length < 2) {
                  try { title = new URL(u).hostname; } catch (e) { title = u; }
                }
                if (title.length > 42) title = title.slice(0, 42) + '…';
                seenUrls[u] = true;
                sources.push({ title: title, url: u });
              }
            }

            // 과도하게 긴 본문은 깔끔하게 상한 적용
            if (bestText.length > 2600) {
              bestText = bestText.slice(0, 2600).trim() + '\n…(이하 생략)';
            }

            const status = bestText.length >= 25 ? (isStreaming ? 'STREAMING' : 'READY') : 'LOADING';
            return JSON.stringify({
              status: status,
              text: bestText,
              textLength: bestText.length,
              isStreaming: isStreaming,
              sources: sources,
              pageUrl: href,
              debugHint: '추출 길이=' + bestText.length + ', 스트리밍=' + isStreaming
            });
          } catch (err) {
            return JSON.stringify({
              status: 'ERROR',
              text: '',
              textLength: 0,
              isStreaming: false,
              sources: [],
              pageUrl: String(location.href || ''),
              debugHint: String(err && err.message ? err.message : err)
            });
          }
        })();
    """.trimIndent()
}
