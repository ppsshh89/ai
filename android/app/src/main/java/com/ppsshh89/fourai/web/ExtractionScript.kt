package com.ppsshh89.fourai.web

/**
 * 구글 검색 AI 모드(udm=50) 화면에서
 * 1) 캡차·로그인 요구 감지
 * 2) 스트리밍 진행 여부 확인
 * 3) 사이드바·순수 UI 버튼만 정밀 제외하고 인라인 고유명사(a/button/[role="button"]/[role="link"])는
 *    100% 보존하며, 블록 줄바꿈(\n\n, • ) 및 강조(**굵게**)를 구조적으로 추출하는 JavaScript 모음.
 */
object ExtractionScript {

    /**
     * 현재 WebView 페이지의 상태(AUTH/CAPTCHA/LOADING/STREAMING/READY)와
     * 구조화된 AI 답변 본문(마크다운 볼드·불릿·줄바꿈 포함)을 JSON 문자열로 반환하는 스크립트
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
                footerSeen: false,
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
                footerSeen: false,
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

            // 통째로 제외할 비본문·사이드바·광고 요소
            // 주의: 인라인 매장명·브랜드명 칩 보호를 위해 a, button, [role="button"], [role="link"]는 절대 통째로 제외하지 않는다!
            const HARD_EXCLUDE_SELECTOR = [
              'script', 'style', 'noscript', 'svg', 'canvas', 'iframe',
              'nav', 'aside', 'footer', 'form[role="search"]',
              '[role="navigation"]', '[role="dialog"]', '[role="menu"]', '[role="listbox"]',
              '[aria-hidden="true"]',
              '[data-text-ad]', '.uEierd',
              '[aria-label*="광고"]', '[aria-label*="Sponsored"]'
            ].join(',');

            // 후보 컨테이너 자신이 사이드바/메뉴/푸터 영역 내부에 있으면 후보에서 제외
            const SIDEBAR_ANCESTOR_SELECTOR =
              'aside, nav, header, footer, [role="navigation"], [role="dialog"], [role="menu"]';

            // 구글 AI 모드 좌측 '대화목록 히스토리 드로어' 전용 식별 문구
            const STRONG_SIDEBAR_MARKERS = ['대화목록 검색', '새 대화목록', '노트북 추가'];
            const SIDEBAR_MARKERS = ['옵션 더보기', '대화목록 검색', '새 대화목록', '노트북 추가'];

            // 본문 안의 순수 UI 버튼 문구(정확 일치일 때만 핀셋 제거)
            const UI_BUTTON_TEXTS = {
              '옵션 더보기': true,
              '복사': true,
              '링크 복사': true,
              '공유': true,
              '좋아요': true,
              '싫어요': true,
              '피드백': true,
              '피드백 보내기': true,
              '의견 보내기': true,
              '대답이 마음에 드시나요': true,
              '답변이 도움이 되었나요': true,
              '자세히 알아보기': true,
              '더보기': true,
              '접기': true,
              '모두 표시': true,
              '질문하기': true,
              '후속 질문하기': true,
              'AI 모드에 관해': true,
              '닫기': true,
              '메뉴': true,
              '검색': true,
              '대화목록 검색': true,
              '새 대화목록': true,
              '노트북 추가': true
            };

            const UI_ARIA_KEYWORDS = [
              '옵션 더보기', '좋아요', '싫어요', '공유', '복사', '피드백', '대답이 마음에 드시나요',
              '답변이 도움이 되었나요', '의견 보내기'
            ];

            const NOISE_LINES = {
              'AI 개요': true, 'AI 모드': true, 'AI 대답': true, 'AI 답변': true,
              '생성형 AI는 실험용입니다.': true,
              '자세히 알아보기': true, '더보기': true, '모두 표시': true, '접기': true,
              '좋아요': true, '싫어요': true, '공유': true, '복사': true, '링크 복사': true,
              '피드백 보내기': true, '피드백': true, '의견 보내기': true,
              '대답이 마음에 드시나요': true, '대답이 마음에 드시나요?': true,
              '답변이 도움이 되었나요': true, '답변이 도움이 되었나요?': true,
              '질문하기': true, '후속 질문하기': true, '무엇이든 물어보세요': true,
              '검색': true, '전체': true, '이미지': true, '동영상': true, '뉴스': true,
              '지도': true, '쇼핑': true, '도서': true,
              '로그인': true, '설정': true, '도구': true, '약관': true,
              '개인정보처리방침': true, '출처': true
            };

            function hasAnyMarker(t, list) {
              if (!t) return false;
              for (let i = 0; i < list.length; i++) {
                if (t.indexOf(list[i]) !== -1) return true;
              }
              return false;
            }

            function normalizeControlLabel(s) {
              return String(s || '').replace(/\u00a0/g, ' ').replace(/\s+/g, ' ').trim().replace(/[?.:!⋮·]+$/g, '').trim();
            }

            function isPureUiButtonNode(el) {
              const tag = el.tagName ? el.tagName.toLowerCase() : '';
              const role = el.getAttribute ? (el.getAttribute('role') || '').toLowerCase() : '';
              const aria = el.getAttribute ? (el.getAttribute('aria-label') || '') : '';
              const isControl = (tag === 'button' || role === 'button');
              const rawText = normalizeControlLabel(el.textContent || '');

              // 아이콘 전용 버튼이거나, 텍스트가 순수 UI 버튼 문구와 정확히 일치하는 경우에만 제거
              if (isControl) {
                if (rawText === '' && aria && hasAnyMarker(aria, UI_ARIA_KEYWORDS)) return true;
                if (UI_BUTTON_TEXTS[rawText]) return true;
                return false;
              }

              // 일반 요소라도 가시 텍스트가 순수 UI 버튼 문구 자체인 짧은 리프 요소(예: <span>옵션 더보기</span>)는 제거
              if (rawText.length > 0 && rawText.length <= 20 && UI_BUTTON_TEXTS[rawText] && el.children.length <= 2) {
                return true;
              }
              return false;
            }

            function isSidebarRowNode(el) {
              const tag = el.tagName ? el.tagName.toLowerCase() : '';
              if (tag === 'p' || tag === 'li' || tag === 'h1' || tag === 'h2' ||
                  tag === 'h3' || tag === 'h4' || tag === 'h5' || tag === 'h6') {
                return false;
              }
              const txt = (el.textContent || '').replace(/\s+/g, ' ').trim();
              if (!txt || txt.length > 90) return false;
              // 본문 문단·리스트·제목 태그가 포함된 블록은 절대 사이드바 행으로 오인하지 않음
              if (el.querySelector && el.querySelector('p, li, h1, h2, h3, h4')) return false;
              if (hasAnyMarker(txt, STRONG_SIDEBAR_MARKERS)) return true;
              if (txt.indexOf('옵션 더보기') !== -1) return true;
              // 자식 버튼의 aria-label에만 '옵션 더보기'가 있는 짧은 대화목록 행 감지
              if (el.querySelector && el.querySelector('[aria-label*="옵션 더보기"]') && el.children.length <= 4) {
                return true;
              }
              return false;
            }

            function isInlineDisplay(el) {
              const tag = el.tagName ? el.tagName.toLowerCase() : '';
              if (tag === 'span' || tag === 'a' || tag === 'b' || tag === 'strong' ||
                  tag === 'em' || tag === 'i' || tag === 'mark' || tag === 'code' ||
                  tag === 'sup' || tag === 'sub' || tag === 'small' || tag === 'label' ||
                  tag === 'button' || tag === 'time' || tag === 'abbr') {
                return true;
              }
              const role = el.getAttribute ? (el.getAttribute('role') || '').toLowerCase() : '';
              // Google AI 모드에서 매장명·브랜드명 인라인 칩이 <div role="button"> 등으로 감싸진 경우 줄바꿈 방지
              if (role === 'button' || role === 'link') return true;

              try {
                const disp = (window.getComputedStyle(el).display || '').toLowerCase();
                if (disp === 'inline' || disp === 'inline-block' || disp === 'inline-flex' || disp === 'inline-grid') {
                  return true;
                }
              } catch (e) {}
              return false;
            }

            // 원본 DOM을 수정하지 않고 재귀 순회해 줄바꿈(\n\n, • )과 볼드(**...**)를 보존한다.
            function serializeNode(node) {
              if (!node) return '';
              const type = node.nodeType;

              // 텍스트 노드
              if (type === 3) {
                return String(node.nodeValue || '').replace(/\u00a0/g, ' ').replace(/[\r\n\t]+/g, ' ');
              }
              if (type !== 1) return '';

              // 하드 제외(사이드바·네비·다이얼로그·푸터·숨김·광고·스크립트·SVG)
              if (node.matches && node.matches(HARD_EXCLUDE_SELECTOR)) return '';

              // 사이드바 대화목록 행(짧은 비본문 행) 제외
              if (isSidebarRowNode(node)) return '';

              // 순수 UI 버튼(옵션 더보기·복사·공유·대답이 마음에 드시나요 등)만 핀셋 제외
              // (매장명·브랜드명이 들어 있는 a/button/[role="button"]/[role="link"]는 100% 보존)
              if (isPureUiButtonNode(node)) return '';

              const tag = node.tagName ? node.tagName.toLowerCase() : '';
              if (tag === 'br') return '\n';

              let inner = '';
              const children = node.childNodes;
              for (let i = 0; i < children.length; i++) {
                inner += serializeNode(children[i]);
              }

              // 강조 태그(b/strong)는 마크다운 **강조텍스트** 형태로 보존
              if (tag === 'b' || tag === 'strong') {
                const leading = (inner.match(/^\s*/) || [''])[0];
                const trailing = (inner.match(/\s*$/) || [''])[0];
                const core = inner.trim().replace(/\*{2,}/g, '');
                if (!core) return leading + trailing;
                if (core.length <= 80 && core.indexOf('\n') === -1) {
                  return leading + '**' + core + '**' + trailing;
                }
                return inner;
              }

              if (tag === 'li') {
                const liText = inner.replace(/[ \t]+/g, ' ').replace(/^\s+|\s+$/g, '');
                if (!liText) return '';
                return '\n\n• ' + liText + '\n\n';
              }

              if (tag === 'h1' || tag === 'h2' || tag === 'h3' || tag === 'h4' || tag === 'h5' || tag === 'h6') {
                const hText = inner.trim();
                if (!hText) return '';
                return '\n\n' + hText + '\n\n';
              }

              if (tag === 'p') {
                const pText = inner.trim();
                if (!pText) return '';
                return '\n\n' + pText + '\n\n';
              }

              if (tag === 'tr') {
                const rText = inner.trim();
                if (!rText) return '';
                return '\n' + rText + '\n';
              }

              if (tag === 'td' || tag === 'th') {
                return inner.trim() ? (inner.trim() + ' ') : '';
              }

              if (isInlineDisplay(node)) {
                return inner;
              }

              // 일반 블록 요소(div, section, article, ul, ol 등)는 경계에서 줄바꿈 보장
              if (!inner.trim()) return '';
              return '\n' + inner + '\n';
            }

            function isNoiseLine(line) {
              if (!line) return true;
              const trimmed = line.trim();
              if (!trimmed) return true;
              const plain = trimmed.replace(/\*\*/g, '').trim();
              if (plain.length <= 1) return true;
              if (NOISE_LINES[plain]) return true;
              if (/^https?:\/\/\S+$/i.test(plain)) return true;
              if (/^[\d\s·•.,]+$/.test(plain)) return true;
              if (plain.startsWith('AI 모드에 관해') || plain.startsWith('의견 보내기')) return true;
              if (plain.startsWith('결과 더보기') || plain.startsWith('답변이 도움이')) return true;
              return false;
            }

            function extractCleanText(el) {
              if (!el) return '';
              const raw = serializeNode(el).replace(/\u00a0/g, ' ').replace(/\r/g, '');
              const rawLines = raw.split('\n');
              const cleaned = [];
              let prevLine = '';
              let prevBlank = false;

              for (let i = 0; i < rawLines.length; i++) {
                let line = rawLines[i].replace(/[ \t]+/g, ' ').trim();
                if (!line) {
                  if (cleaned.length > 0 && !prevBlank) {
                    cleaned.push('');
                    prevBlank = true;
                  }
                  continue;
                }
                // 연속된 별표(****)나 빈 볼드 정리
                line = line.replace(/\*{4,}/g, '**').replace(/\*\*\s*\*\*/g, '').trim();
                if (isNoiseLine(line)) continue;
                if (hasAnyMarker(line, SIDEBAR_MARKERS)) continue;
                if (line === prevLine) continue;
                cleaned.push(line);
                prevLine = line;
                prevBlank = false;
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

            // 본문 탐색 범위: 중앙 메인 영역(main 또는 [role="main"])만 대상으로 한다 (사이드바 히스토리 드로어 차단)
            const mainRoot = document.querySelector('main, [role="main"]');
            const searchScope = mainRoot || document;

            const selectorGroups = mainRoot ? [
              '[data-mcpr], [data-mg-cp], [data-attrid*="ai"], [data-xid*="aim"], [data-container-id*="ai"]',
              'article, section',
              '#center_col > div, #rso > div, :scope > div',
              '#center_col, #rso'
            ] : [
              '[data-mcpr], [data-mg-cp], [data-attrid*="ai"], [data-xid*="aim"], [data-container-id*="ai"]',
              'article, section',
              '#center_col > div, #rso > div',
              '#center_col, #rso'
            ];

            let bestText = '';
            let bestEl = null;
            let bestScore = -1;

            for (let g = 0; g < selectorGroups.length; g++) {
              const nodes = Array.prototype.slice.call(searchScope.querySelectorAll(selectorGroups[g]));
              if (g === selectorGroups.length - 1 && mainRoot) nodes.unshift(mainRoot);
              for (let i = 0; i < nodes.length; i++) {
                const el = nodes[i];
                // 사이드바·네비·다이얼로그 등의 내부에 있는 컨테이너는 후보에서 제외
                if (el.closest && el.closest(SIDEBAR_ANCESTOR_SELECTOR)) continue;
                const t = extractCleanText(el);
                if (t.length < 30 || t.length > 15000) continue;
                const sc = scoreCandidate(el, t);
                if (sc > bestScore) {
                  bestScore = sc;
                  bestText = t;
                  bestEl = el;
                }
              }
              if (g === 0 && bestText.length >= 120) break;
              if (g === 1 && bestText.length >= 180) break;
            }

            // 최후 폴백: main이 없는 경우에만 전체 body에서 정제 텍스트 추출 (동일한 사이드바·UI 필터 적용)
            if (bestText.length < 30 && document.body) {
              bestText = extractCleanText(mainRoot || document.body);
              bestEl = mainRoot || document.body;
            }

            // '답변 완료' 면책/푸터 문구 존재 여부 (푸터 요소는 본문에서 제외되므로 페이지 전체 기준으로 별도 확인)
            const fullPageText = bodyText + ' ' + (document.body ? (document.body.textContent || '') : '');
            const footerSeen = /AI는\s*실수를\s*할\s*수\s*있으니|AI\s*(대답|답변)에는\s*오류가\s*있을\s*수\s*있습니다|알려\s*주셔서\s*감사합니다|법적\s*문제가\s*있는\s*경우\s*법적\s*삭제\s*요청/.test(fullPageText);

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

            // 과도하게 긴 본문은 깔끔하게 상한 적용 (정제기 절단 전 여유 확보)
            if (bestText.length > 12000) {
              bestText = bestText.slice(0, 12000).trim();
            }

            const status = bestText.length >= 25 ? (isStreaming ? 'STREAMING' : 'READY') : 'LOADING';
            return JSON.stringify({
              status: status,
              text: bestText,
              textLength: bestText.length,
              isStreaming: isStreaming,
              footerSeen: footerSeen,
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
              footerSeen: false,
              sources: [],
              pageUrl: String(location.href || ''),
              debugHint: String(err && err.message ? err.message : err)
            });
          }
        })();
    """.trimIndent()
}
