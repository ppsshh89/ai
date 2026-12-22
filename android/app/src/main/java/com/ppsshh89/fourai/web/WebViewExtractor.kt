package com.ppsshh89.fourai.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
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
 * 갤럭시 삼성 인터넷 브라우저 기준 모바일 환경 설정 및 단일 공유 WebView 컨트롤러
 * - CookieManager 로그인 세션 영구 유지
 * - 1개씩 순차 로드 (동시 호출 금지)
 * - AI 모드 스트리밍 완료 감지 후 JS 본문 추출
 * - 캡차/로그인 감지 시 사용자가 직접 풀 수 있도록 WebView 모달 오픈 신호 전달
 */
class WebViewExtractor(context: Context) {

    companion object {
        // 갤럭시 삼성 인터넷 모바일 브라우저 기준 User-Agent
        const val SAMSUNG_INTERNET_UA =
            "Mozilla/5.0 (Linux; Android 14; SM-S928N) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "SamsungBrowser/27.0 Chrome/125.0.0.0 Mobile Safari/537.36"

        private const val POLL_INTERVAL_MS = 1000L
        private const val MIN_WAIT_AFTER_LOAD_MS = 2500L
        private const val MAX_WAIT_TIMEOUT_MS = 45000L
        private const val REQUIRED_STABLE_TICKS = 3
        private const val REQUIRED_STREAMING_STABLE_TICKS = 6
    }

    /**
     * JS 추출 1회 결과
     */
    data class ExtractionSnapshot(
        val status: String,
        val text: String,
        val textLength: Int,
        val isStreaming: Boolean,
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
                databaseEnabled = true
                userAgentString = SAMSUNG_INTERNET_UA
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                mediaPlaybackRequiresUserGesture = true
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                cacheMode = WebSettings.LOAD_DEFAULT
                javaScriptCanOpenWindowsAutomatically = false
            }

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
     * CookieManager 쿠키로 구글 로그인 세션 존재 여부를 간단히 확인한다.
     */
    fun refreshGoogleCookieStatus(): Boolean {
        val cookieStr = runCatching {
            CookieManager.getInstance().getCookie("https://www.google.com").orEmpty()
        }.getOrDefault("")
        val loggedIn = cookieStr.contains("SID=") ||
            cookieStr.contains("SAPISID=") ||
            cookieStr.contains("__Secure-1PSID=") ||
            cookieStr.contains("__Secure-3PSID=")
        _hasGoogleSessionCookie.value = loggedIn
        return loggedIn
    }

    /**
     * 쿠키 변경사항을 디스크에 즉시 반영한다.
     */
    fun flushCookies() {
        runCatching { CookieManager.getInstance().flush() }
        refreshGoogleCookieStatus()
    }

    /**
     * 로그인/세션 확인 또는 수동 보기용 URL 로드
     */
    suspend fun openUrl(url: String) = withContext(Dispatchers.Main) {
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
     * 현재 WebView 화면에서 AI 답변 텍스트를 즉시 1회 추출한다 (수동 가져오기 버튼용).
     */
    suspend fun extractCurrentPageOnce(): ExtractionSnapshot? {
        return evaluateExtraction()
    }

    /**
     * 지정된 모델 URL을 로드하고, 스트리밍이 멈춰 렌더링이 안정화될 때까지 폴링해 본문을 추출한다.
     * 캡차나 로그인 화면이 감지되면 즉시 멈추고 AuthRequired를 반환한다.
     */
    suspend fun fetchModelAnswer(
        element: AiElement,
        url: String,
        onStatusUpdate: (String) -> Unit
    ): FetchResult {
        onStatusUpdate("${element.displayName} 페이지 불러오는 중…")
        val loadDeferred = CompletableDeferred<Boolean>()

        withContext(Dispatchers.Main) {
            activeLoadSignal = loadDeferred
            _currentUrl.value = url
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
            val snap = evaluateExtraction()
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
                        if (snap.text.length > lastBestText.length) {
                            lastBestText = snap.text
                            lastBestSources = snap.sources
                        }
                        if (snap.text == lastText && snap.textLength >= 35) {
                            stableTicks++
                        } else {
                            stableTicks = 0
                            lastText = snap.text
                        }

                        if (snap.isStreaming) {
                            onStatusUpdate("${element.displayName} 답변 스트리밍 수신 중… (${snap.textLength}자)")
                            // 스트리밍 표시가 남아있더라도 충분히 긴 텍스트가 6초간 안 변하면 완료 처리
                            if (stableTicks >= REQUIRED_STREAMING_STABLE_TICKS && snap.textLength >= 60) {
                                flushCookies()
                                return FetchResult.Success(snap.text, snap.sources, url)
                            }
                        } else {
                            onStatusUpdate("${element.displayName} 답변 정리·검증 중… (${snap.textLength}자)")
                            if (stableTicks >= REQUIRED_STABLE_TICKS && snap.textLength >= 35) {
                                flushCookies()
                                return FetchResult.Success(snap.text, snap.sources, url)
                            }
                        }
                    }
                    else -> {
                        onStatusUpdate("${element.displayName} AI 모드 렌더링 대기 중…")
                    }
                }
            }
            delay(POLL_INTERVAL_MS)
        }

        // 타임아웃 시점에 확보된 텍스트가 충분하면 활용
        if (lastBestText.length >= 25) {
            flushCookies()
            return FetchResult.Success(lastBestText, lastBestSources, url)
        }

        return FetchResult.Failure(
            reason = "응답 대기 시간(45초)이 초과되어 본문을 자동으로 읽지 못했습니다. [웹뷰 보기]에서 직접 확인하거나 재시도해 주세요.",
            url = url
        )
    }

    /**
     * WebView 내부에서 ExtractionScript를 실행하고 JSON 결과를 파싱한다.
     */
    private suspend fun evaluateExtraction(): ExtractionSnapshot? = withContext(Dispatchers.Main) {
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
                    ExtractionSnapshot(
                        status = obj.optString("status", "LOADING"),
                        text = obj.optString("text", "").trim(),
                        textLength = obj.optInt("textLength", 0),
                        isStreaming = obj.optBoolean("isStreaming", false),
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
