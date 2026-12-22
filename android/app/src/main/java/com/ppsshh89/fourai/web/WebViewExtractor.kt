package com.ppsshh89.fourai.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.ppsshh89.fourai.data.AiElement
import com.ppsshh89.fourai.data.SourceLink
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.coroutines.resume

/**
 * 갤럭시 모바일 표준 UA 기반 단일 공유 WebView 컨트롤러
 * - 로그인용 화면과 백그라운드 추출용 화면이 '같은 WebView'(같은 UA·같은 쿠키)를 사용한다.
 * - CookieManager 서드파티 쿠키 허용 + flush()로 로그인 세션 영구 저장
 * - 1개씩 순차 로드 (동시 호출 금지)
 * - AI 모드 스트리밍 완료 감지 후 JS 본문 추출 + AnswerCleaner로 프롬프트 에코 제거
 * - 캡차/로그인 감지 시 사용자가 직접 풀 수 있도록 WebView 모달 오픈 신호 전달
 */
class WebViewExtractor(context: Context) {

    companion object {
        /**
         * 순수 갤럭시 모바일 표준 UA.
         * 구글 로그인 차단(disallowed_useragent)의 원인인 "; wv" 와 "Version/4.0" 을 포함하지 않는다.
         */
        const val GALAXY_MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 14; SM-S928N) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/131.0.0.0 Mobile Safari/537.36"

        private const val POLL_INTERVAL_MS = 1000L
        private const val MIN_WAIT_AFTER_LOAD_MS = 2500L
        private const val MAX_WAIT_TIMEOUT_MS = 50000L
        private const val REQUIRED_STABLE_TICKS = 3
        private const val REQUIRED_FOOTER_STABLE_TICKS = 2
        private const val REQUIRED_STREAMING_STABLE_TICKS = 6
        private const val MIN_BODY_CHARS = 35

        // 화면에 붙어있지 않을 때(백그라운드 추출) 사용할 가상 뷰포트 크기
        private const val OFFSCREEN_WIDTH_PX = 1080
        private const val OFFSCREEN_HEIGHT_PX = 2200
    }

    /**
     * JS 추출 1회 결과 (text는 AnswerCleaner 정제 후 본문)
     */
    data class ExtractionSnapshot(
        val status: String,
        val text: String,
        val rawText: String,
        val textLength: Int,
        val isStreaming: Boolean,
        val hasFooter: Boolean,
        val sources: List<SourceLink>,
        val pageUrl: String,
        val debugHint: String
    )

    /**
     * 단일 모델 호출 최종 결과
     */
    sealed class FetchResult {
        data class Success(
            val text: String,
            val sources: List<SourceLink>,
            val url: String
        ) : FetchResult()

        data class AuthRequired(
            val kind: String, // "CAPTCHA" 또는 "LOGIN"
            val message: String,
            val url: String
        ) : FetchResult()

        data class Failure(
            val reason: String,
            val url: String
        ) : FetchResult()
    }

    private val _currentUrl = MutableStateFlow("")
    val currentUrl: StateFlow<String> = _currentUrl.asStateFlow()

    private val _pageProgress = MutableStateFlow(0)
    val pageProgress: StateFlow<Int> = _pageProgress.asStateFlow()

    private val _hasGoogleSessionCookie = MutableStateFlow(false)
    val hasGoogleSessionCookie: StateFlow<Boolean> = _hasGoogleSessionCookie.asStateFlow()

    private var activeLoadSignal: CompletableDeferred<Boolean>? = null

    // 앱 전역에서 재사용하는 단일 WebView 인스턴스 (로그인 세션 및 현재 화면 즉시 공유)
    val webView: WebView = createConfiguredWebView(context.applicationContext)

    init {
        refreshGoogleCookieStatus()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(appContext: Context): WebView {
        return WebView(appContext).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                // 기본 WebView UA("; wv", "Version/4.0" 포함)를 순수 갤럭시 모바일 UA로 완전 교체
                userAgentString = GALAXY_MOBILE_UA
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                mediaPlaybackRequiresUserGesture = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                cacheMode = WebSettings.LOAD_DEFAULT
                javaScriptCanOpenWindowsAutomatically = true
                setSupportMultipleWindows(false)
            }

            // 서드파티 쿠키 허용 (구글 로그인 리다이렉트/세션 쿠키 필수)
            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(this, true)

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    _pageProgress.value = newProgress
                }
            }

            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    url?.let { _currentUrl.value = it }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    url?.let { _currentUrl.value = it }
                    // 페이지가 끝날 때마다 쿠키를 디스크에 즉시 저장하고 로그인 상태를 재확인
                    CookieManager.getInstance().flush()
                    refreshGoogleCookieStatus()
                    activeLoadSignal?.complete(true)
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    if (request?.isForMainFrame == true) {
                        activeLoadSignal?.complete(false)
                    }
                }
            }
        }
    }

    /**
     * www.google.com 쿠키에서 실제 로그인 쿠키(SID 또는 SSID)가 있는지 이름 단위로 정확히 확인한다.
     * (HSID, APISID, __Secure-1PSID 등 이름이 비슷한 쿠키는 로그인 판정에 사용하지 않는다)
     */
    fun refreshGoogleCookieStatus(): Boolean {
        val cookieStr = runCatching {
            CookieManager.getInstance().getCookie("https://" + "www.google.com").orEmpty()
        }.getOrDefault("")
        val names = cookieStr.split(";")
            .map { it.substringBefore("=").trim() }
        val loggedIn = names.any { it == "SID" || it == "SSID" }
        _hasGoogleSessionCookie.value = loggedIn
        return loggedIn
    }

    /**
     * 쿠키 변경사항을 디스크에 즉시 반영하고 로그인 상태를 갱신한다.
     */
    fun flushCookies(): Boolean {
        runCatching { CookieManager.getInstance().flush() }
        return refreshGoogleCookieStatus()
    }

    /**
     * 로그인/세션 확인 또는 수동 보기용 URL 로드
     */
    suspend fun openUrl(url: String) = withContext(Dispatchers.Main) {
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(webView, true)
        webView.onResume()
        webView.resumeTimers()
        _currentUrl.value = url
        webView.loadUrl(url)
    }

    /**
     * 현재 WebView 화면을 새로고침한다.
     */
    suspend fun reload() = withContext(Dispatchers.Main) {
        webView.reload()
    }

    /**
     * 화면에 붙어있지 않은 상태(백그라운드 추출)에서도 페이지가 정상 렌더링되도록
     * 가상 뷰포트 크기를 지정하고 타이머/렌더링을 재개한다.
     */
    private fun prepareForBackground() {
        webView.onResume()
        webView.resumeTimers()
        if (webView.parent == null) {
            webView.visibility = View.VISIBLE
            webView.measure(
                View.MeasureSpec.makeMeasureSpec(OFFSCREEN_WIDTH_PX, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(OFFSCREEN_HEIGHT_PX, View.MeasureSpec.EXACTLY)
            )
            webView.layout(0, 0, OFFSCREEN_WIDTH_PX, OFFSCREEN_HEIGHT_PX)
        }
    }

    /**
     * 현재 WebView 화면에서 AI 답변 텍스트를 즉시 1회 추출한다 (수동 가져오기 버튼용).
     */
    suspend fun extractCurrentPageOnce(prompt: String, originalQuestion: String): ExtractionSnapshot? {
        return evaluateExtraction(prompt, originalQuestion)
    }

    /**
     * 지정된 모델 URL을 로드하고, 스트리밍이 멈춰 렌더링이 안정화될 때까지 폴링해 본문을 추출한다.
     * 추출 원문은 AnswerCleaner로 정제해 '순수 AI 답변 본문'만 반환한다.
     * 캡차나 로그인 화면이 감지되면 즉시 멈추고 AuthRequired를 반환한다.
     *
     * @param prompt 구글에 보낸 q 질문 프롬프트 전체 (에코 제거 기준)
     * @param originalQuestion 사용자가 입력한 원래 질문
     * @param onStatusUpdate 세부 진행 상태 문구 (요소 이름 없이 짧게)
     */
    suspend fun fetchModelAnswer(
        element: AiElement,
        url: String,
        prompt: String,
        originalQuestion: String,
        onStatusUpdate: (String) -> Unit
    ): FetchResult {
        onStatusUpdate("검색 페이지 불러오는 중…")
        val loadDeferred = CompletableDeferred<Boolean>()

        withContext(Dispatchers.Main) {
            activeLoadSignal = loadDeferred
            _currentUrl.value = url
            prepareForBackground()
            webView.stopLoading()
            webView.loadUrl(url)
        }

        // 페이지 기본 로드 대기 (최대 18초)
        val startedAt = System.currentTimeMillis()
        while (!loadDeferred.isCompleted && System.currentTimeMillis() - startedAt < 18000L) {
            delay(200L)
        }
        if (loadDeferred.isCompleted && loadDeferred.getCompleted() == false) {
            return FetchResult.Failure(
                reason = "네트워크 오류로 검색 페이지를 불러오지 못했습니다. 연결 상태를 확인한 뒤 재시도해 주세요.",
                url = url
            )
        }

        // 초기 동적 렌더링 대기
        delay(MIN_WAIT_AFTER_LOAD_MS)

        var lastText = ""
        var stableTicks = 0
        var lastBestText = ""
        var lastBestSources: List<SourceLink> = emptyList()
        val pollStart = System.currentTimeMillis()

        while (System.currentTimeMillis() - pollStart < MAX_WAIT_TIMEOUT_MS) {
            val snap = evaluateExtraction(prompt, originalQuestion)
            if (snap != null) {
                when (snap.status) {
                    "CAPTCHA" -> {
                        return FetchResult.AuthRequired(
                            kind = "CAPTCHA",
                            message = "구글 보안 확인(캡차)이 감지되었습니다. 아래 웹 화면에서 직접 확인을 마친 뒤 [계속 진행]을 눌러 주세요.",
                            url = snap.pageUrl.ifBlank { url }
                        )
                    }
                    "LOGIN" -> {
                        return FetchResult.AuthRequired(
                            kind = "LOGIN",
                            message = "구글 계정 로그인이 필요합니다. 아래 웹 화면에서 로그인을 마친 뒤 [계속 진행]을 눌러 주세요.",
                            url = snap.pageUrl.ifBlank { url }
                        )
                    }
                    "READY", "STREAMING" -> {
                        val cleaned = snap.text
                        val streaming = snap.isStreaming

                        if (cleaned.length > lastBestText.length) {
                            lastBestText = cleaned
                            lastBestSources = snap.sources
                        }

                        if (cleaned.length < MIN_BODY_CHARS) {
                            // 정제 후 본문이 아직 없음 (검색 중/제목만 표시된 상태)
                            stableTicks = 0
                            lastText = cleaned
                            onStatusUpdate("AI 모드 답변 생성 대기 중…")
                        } else {
                            if (cleaned == lastText) stableTicks++ else {
                                stableTicks = 0
                                lastText = cleaned
                            }

                            if (streaming) {
                                onStatusUpdate("답변 스트리밍 수신 중 (${cleaned.length}자)")
                                // 스트리밍 표시가 남아있더라도 충분히 긴 본문이 6초간 안 변하면 완료 처리
                                if (stableTicks >= REQUIRED_STREAMING_STABLE_TICKS && cleaned.length >= 60) {
                                    flushCookies()
                                    return FetchResult.Success(cleaned, snap.sources, url)
                                }
                            } else {
                                onStatusUpdate("답변 정리·검증 중 (${cleaned.length}자)")
                                // 하단 '오류가 있을 수 있습니다' 푸터가 보이면 완료 신호로 보고 더 빨리 확정
                                val need = if (snap.hasFooter) REQUIRED_FOOTER_STABLE_TICKS else REQUIRED_STABLE_TICKS
                                if (stableTicks >= need) {
                                    flushCookies()
                                    return FetchResult.Success(cleaned, snap.sources, url)
                                }
                            }
                        }
                    }
                    else -> {
                        onStatusUpdate("AI 모드 렌더링 대기 중…")
                    }
                }
            }
            delay(POLL_INTERVAL_MS)
        }

        // 타임아웃 시점에 확보된 정제 본문이 충분하면 활용
        if (lastBestText.length >= 25) {
            flushCookies()
            return FetchResult.Success(lastBestText, lastBestSources, url)
        }

        return FetchResult.Failure(
            reason = "응답 대기 시간(50초)이 초과되어 본문을 자동으로 읽지 못했습니다. [원문]으로 직접 확인하거나 [여기서부터 재시도]를 눌러 주세요.",
            url = url
        )
    }

    /**
     * WebView 내부에서 ExtractionScript를 실행하고 JSON 결과를 파싱한 뒤 본문을 정제한다.
     */
    private suspend fun evaluateExtraction(
        prompt: String,
        originalQuestion: String
    ): ExtractionSnapshot? = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            webView.evaluateJavascript(ExtractionScript.EXTRACT_AI_ANSWER_JS) { rawResult ->
                if (!cont.isActive) return@evaluateJavascript
                val parsed = runCatching {
                    if (rawResult.isNullOrBlank() || rawResult == "null") return@runCatching null
                    // evaluateJavascript는 문자열을 JSON 리터럴("...")로 감싸 반환하므로 1차 언래핑
                    val innerJson = JSONTokener(rawResult).nextValue() as? String ?: return@runCatching null
                    val obj = JSONObject(innerJson)
                    val srcList = mutableListOf<SourceLink>()
                    val srcArr = obj.optJSONArray("sources")
                    if (srcArr != null) {
                        for (i in 0 until srcArr.length()) {
                            val s = srcArr.optJSONObject(i) ?: continue
                            val u = s.optString("url", "")
                            if (u.startsWith("http")) {
                                srcList.add(SourceLink(title = s.optString("title", u), url = u))
                            }
                        }
                    }
                    val raw = obj.optString("text", "")
                    val cleaned = AnswerCleaner.clean(raw, prompt, originalQuestion)
                    ExtractionSnapshot(
                        status = obj.optString("status", "LOADING"),
                        text = cleaned,
                        rawText = raw,
                        textLength = cleaned.length,
                        // JS 스트리밍 감지 + 원문에 '검색 중' 줄이 남아있으면 아직 생성 중으로 판단
                        isStreaming = obj.optBoolean("isStreaming", false) || AnswerCleaner.isStillSearching(raw),
                        hasFooter = obj.optBoolean("footerSeen", false) || AnswerCleaner.hasCompletionFooter(raw),
                        sources = srcList,
                        pageUrl = obj.optString("pageUrl", ""),
                        debugHint = obj.optString("debugHint", "")
                    )
                }.getOrNull()
                cont.resume(parsed)
            }
        }
    }

    fun destroy() {
        runCatching {
            flushCookies()
            webView.stopLoading()
            webView.destroy()
        }
    }
}
