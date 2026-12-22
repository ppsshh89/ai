package com.ppsshh89.fourai.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ppsshh89.fourai.data.AgentResponse
import com.ppsshh89.fourai.data.AiElement
import com.ppsshh89.fourai.data.AuthPromptState
import com.ppsshh89.fourai.data.ChatHistoryStore
import com.ppsshh89.fourai.data.ChatSession
import com.ppsshh89.fourai.data.MeetingRound
import com.ppsshh89.fourai.data.ResponseStatus
import com.ppsshh89.fourai.data.SearchUrlBuilder
import com.ppsshh89.fourai.data.buildSessionTitle
import com.ppsshh89.fourai.data.formatKoreanTimeNow
import com.ppsshh89.fourai.web.WebViewExtractor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * 단톡방 화면 전체 UI 상태
 */
data class ChatUiState(
    val sessions: List<ChatSession> = emptyList(),
    val currentSessionId: String? = null, // null이면 새 채팅 화면
    val rounds: List<MeetingRound> = emptyList(), // 현재 열린 대화방의 회의 목록
    val isRunning: Boolean = false,
    val activeElement: AiElement? = null,
    val activeStepIndex: Int = 0, // 1..4
    val statusBannerText: String = "",
    val showWebViewSheet: Boolean = false,
    val isLoginSheet: Boolean = false, // 구글 로그인용 전체 화면 WebView 여부
    val webViewSheetTitle: String = "내장 웹 브라우저",
    val authPrompt: AuthPromptState? = null,
    val hasGoogleCookie: Boolean = false, // SID 또는 SSID 쿠키가 실제로 확인된 경우에만 true
    val editingTarget: Pair<String, AiElement>? = null // (roundId, element) 수동 편집 모달
)

/**
 * 1회성 UI 이벤트 (토스트)
 */
sealed class ChatUiEvent {
    data class Toast(val message: String) : ChatUiEvent()
}

/**
 * 4원소 AI 단톡방 4단계 순차 릴레이 파이프라인 ViewModel
 *
 * 1/4 Hydrogen(초안·후보 탐색) → 2/4 Helium(검토·보완) → 3/4 Neon(팩트체크·약점 비판) → 4/4 Carbon(종합·최종 결론)
 * 앱 내부 다중 대화 세션 저장소(ChatHistoryStore)로 좌측 서랍 대화목록과 새 채팅을 관리한다.
 */
class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val historyStore = ChatHistoryStore(application)
    val webExtractor = WebViewExtractor(application)

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ChatUiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ChatUiEvent> = _events.asSharedFlow()

    private var activeRunJob: Job? = null
    private var authResumeSignal: CompletableDeferred<Boolean>? = null

    init {
        // 앱이 강제 종료되어 '로딩/수신 중'으로 저장된 단계는 재시도 가능한 상태로 정리
        val loadedSessions = historyStore.loadSessions().map { session ->
            session.copy(
                rounds = session.rounds.map { round ->
                    round.copy(
                        responses = round.responses.mapValues { (_, res) ->
                            if (res.status == ResponseStatus.LOADING || res.status == ResponseStatus.STREAMING) {
                                res.copy(
                                    status = ResponseStatus.SKIPPED,
                                    errorHint = "이전 실행이 중단되었습니다. [여기서부터 재시도]로 이어가세요."
                                )
                            } else res
                        }
                    )
                }
            )
        }
        val lastId = historyStore.getLastSessionId()
        val activeSession = loadedSessions.firstOrNull { it.id == lastId }
        val hasCookie = webExtractor.refreshGoogleCookieStatus()

        _uiState.update {
            it.copy(
                sessions = loadedSessions,
                currentSessionId = activeSession?.id,
                rounds = activeSession?.rounds.orEmpty(),
                hasGoogleCookie = hasCookie
            )
        }

        // 쿠키 상태 변화를 실시간 UI(상단 배지)에 반영
        viewModelScope.launch {
            webExtractor.hasGoogleSessionCookie.collect { loggedIn ->
                _uiState.update { it.copy(hasGoogleCookie = loggedIn) }
            }
        }
    }

    /**
     * [새 채팅] 현재 화면을 비우고 새로운 4원소 회의를 시작할 준비를 한다.
     */
    fun startNewChat() {
        if (_uiState.value.isRunning) {
            stopCurrentRun(showToast = false)
        }
        _uiState.update {
            it.copy(
                currentSessionId = null,
                rounds = emptyList(),
                editingTarget = null
            )
        }
        historyStore.setLastSessionId(null)
    }

    /**
     * 좌측 대화목록에서 특정 채팅방을 선택해 즉시 전환한다.
     */
    fun selectSession(sessionId: String) {
        if (_uiState.value.currentSessionId == sessionId) return
        val target = _uiState.value.sessions.firstOrNull { it.id == sessionId } ?: return
        if (_uiState.value.isRunning) {
            stopCurrentRun(showToast = false)
        }
        _uiState.update {
            it.copy(
                currentSessionId = target.id,
                rounds = target.rounds,
                editingTarget = null
            )
        }
        historyStore.setLastSessionId(target.id)
    }

    /**
     * 좌측 대화목록에서 개별 대화방을 삭제한다.
     */
    fun deleteSession(sessionId: String) {
        val wasCurrent = _uiState.value.currentSessionId == sessionId
        if (wasCurrent && _uiState.value.isRunning) {
            stopCurrentRun(showToast = false)
        }
        _uiState.update { state ->
            val remaining = state.sessions.filterNot { it.id == sessionId }
            if (wasCurrent) {
                state.copy(
                    sessions = remaining,
                    currentSessionId = null,
                    rounds = emptyList(),
                    editingTarget = null
                )
            } else {
                state.copy(sessions = remaining)
            }
        }
        if (wasCurrent) {
            historyStore.setLastSessionId(null)
        }
        persistSessionsAsync()
        emitToast("대화를 삭제했습니다.")
    }

    /**
     * 현재 열린 대화방을 삭제한다. (열린 방이 없으면 안내만 표시)
     */
    fun deleteCurrentSession() {
        val curId = _uiState.value.currentSessionId
        if (curId == null) {
            emitToast("삭제할 대화가 없습니다.")
            return
        }
        deleteSession(curId)
    }

    /**
     * 새 질문을 현재 채팅방(없으면 새 채팅방 자동 생성)에 등록하고 4단계 릴레이를 시작한다.
     */
    fun submitQuestion(rawQuestion: String) {
        val question = rawQuestion.trim()
        if (question.isEmpty()) {
            emitToast("질문을 먼저 입력해 주세요.")
            return
        }
        if (_uiState.value.isRunning) {
            emitToast("현재 이전 질문의 회의가 진행 중입니다. 완료 후 전송하거나 [중지]해 주세요.")
            return
        }

        val now = System.currentTimeMillis()
        val round = MeetingRound(
            id = "r_${now}_${Random.nextInt(100, 999)}",
            question = question,
            createdAt = formatKoreanTimeNow(),
            responses = AiElement.ALL_ORDERED.associateWith { AgentResponse(status = ResponseStatus.PENDING) }
        )

        var targetSessionId = ""
        _uiState.update { state ->
            val curId = state.currentSessionId
            val existing = if (curId != null) state.sessions.firstOrNull { it.id == curId } else null

            val updatedSession = if (existing != null) {
                existing.copy(
                    updatedAt = now,
                    rounds = existing.rounds + round
                )
            } else {
                ChatSession(
                    id = "s_${now}_${Random.nextInt(100, 999)}",
                    title = buildSessionTitle(question),
                    createdAt = now,
                    updatedAt = now,
                    rounds = listOf(round)
                )
            }
            targetSessionId = updatedSession.id

            val nextSessions = (listOf(updatedSession) + state.sessions.filterNot { it.id == updatedSession.id })
                .sortedByDescending { it.updatedAt }

            state.copy(
                sessions = nextSessions,
                currentSessionId = updatedSession.id,
                rounds = updatedSession.rounds,
                isRunning = true,
                activeElement = AiElement.HYDROGEN,
                activeStepIndex = 1,
                statusBannerText = bannerText(AiElement.HYDROGEN, "준비 중…")
            )
        }
        historyStore.setLastSessionId(targetSessionId)
        persistSessionsAsync()

        activeRunJob = viewModelScope.launch {
            runRelay(targetSessionId, round.id, AiElement.ALL_ORDERED)
        }
    }

    /**
     * 선택한 단계부터 끝(Carbon)까지 이어서 다시 실행한다.
     * 선택 단계 이후의 답변은 앞 단계 결과에 의존하므로 함께 초기화한 뒤 순서대로 재실행한다.
     */
    fun retryFromElement(roundId: String, element: AiElement) {
        if (_uiState.value.isRunning) {
            emitToast("현재 진행 중인 작업이 끝난 뒤 재시도해 주세요.")
            return
        }
        val sessionId = _uiState.value.currentSessionId ?: return
        val round = findRound(sessionId, roundId) ?: return

        // 선택 단계 이전 답변이 비어 있으면 릴레이 문맥이 없으므로 가장 앞의 빈 단계부터 시작
        val firstGap = AiElement.ALL_ORDERED
            .takeWhile { it != element }
            .firstOrNull { round.responses[it]?.text.isNullOrBlank() }
        val startFrom = firstGap ?: element
        val finalSequence = AiElement.ALL_ORDERED.dropWhile { it != startFrom }
        if (startFrom != element) {
            emitToast("${startFrom.displayName.substringBefore(" ·")} 답변이 비어 있어 해당 단계부터 이어서 진행합니다.")
        }

        // 재실행 대상 단계 초기화
        mutateRound(sessionId, roundId) { r ->
            val newMap = r.responses.toMutableMap()
            finalSequence.forEach { el -> newMap[el] = AgentResponse(status = ResponseStatus.PENDING) }
            r.copy(responses = newMap)
        }
        val first = finalSequence.first()
        _uiState.update { state ->
            state.copy(
                isRunning = true,
                activeElement = first,
                activeStepIndex = AiElement.ALL_ORDERED.indexOf(first) + 1,
                statusBannerText = bannerText(first, "재시도 준비 중…")
            )
        }
        persistSessionsAsync()

        activeRunJob = viewModelScope.launch {
            runRelay(sessionId, roundId, finalSequence)
        }
    }

    /**
     * 현재 진행 중인 순차 호출을 중지한다.
     */
    fun stopCurrentRun(showToast: Boolean = true) {
        activeRunJob?.cancel()
        activeRunJob = null
        authResumeSignal?.complete(false)
        authResumeSignal = null
        _uiState.update { state ->
            val updatedSessions = state.sessions.map { session ->
                session.copy(
                    rounds = session.rounds.map { round ->
                        val mapped = round.responses.mapValues { (_, res) ->
                            if (res.status == ResponseStatus.LOADING || res.status == ResponseStatus.STREAMING) {
                                res.copy(
                                    status = ResponseStatus.SKIPPED,
                                    errorHint = "사용자에 의해 중지됨. [여기서부터 재시도]로 이어갈 수 있습니다."
                                )
                            } else res
                        }
                        round.copy(responses = mapped)
                    }
                )
            }
            val currentRounds = updatedSessions
                .firstOrNull { it.id == state.currentSessionId }
                ?.rounds
                .orEmpty()
            state.copy(
                sessions = updatedSessions,
                rounds = currentRounds,
                isRunning = false,
                activeElement = null,
                activeStepIndex = 0,
                statusBannerText = "",
                authPrompt = null
            )
        }
        persistSessionsAsync()
        if (showToast) {
            emitToast("진행 중인 회의를 중지했습니다.")
        }
    }

    /**
     * "1/4 Hydrogen 조사 중" 형태의 진행 문구 생성
     */
    private fun bannerText(element: AiElement, detail: String = ""): String {
        val step = AiElement.ALL_ORDERED.indexOf(element) + 1
        val base = "$step/4 ${element.progressLabel}"
        return if (detail.isBlank()) base else "$base · $detail"
    }

    /**
     * 핵심 릴레이 루프: Hydrogen → Helium → Neon → Carbon 순서로 1개씩 로드한다.
     * 앞 단계의 정제된 답변을 매번 다시 모아 다음 단계 질문(q)에 포함시킨다.
     */
    private suspend fun runRelay(sessionId: String, roundId: String, sequence: List<AiElement>) {
        var haltedAt: AiElement? = null
        try {
            loop@ for ((idx, element) in sequence.withIndex()) {
                val round = findRound(sessionId, roundId) ?: break@loop

                // 앞 단계에서 정제되어 저장된 답변을 모두 수집 (릴레이 문맥)
                val collected = AiElement.ALL_ORDERED
                    .takeWhile { it != element }
                    .mapNotNull { prev ->
                        val txt = round.responses[prev]?.text?.trim().orEmpty()
                        if (txt.isNotEmpty()) prev to txt else null
                    }.toMap()

                val prompt = SearchUrlBuilder.buildPrompt(element, round.question, collected)
                val targetUrl = SearchUrlBuilder.buildUrl(element, round.question, collected)

                // 봇 탐지 방지를 위한 자연스러운 간격 (첫 단계 제외)
                if (idx > 0) {
                    _uiState.update {
                        it.copy(
                            activeElement = element,
                            activeStepIndex = AiElement.ALL_ORDERED.indexOf(element) + 1,
                            statusBannerText = bannerText(element, "봇 탐지 방지 대기 중…")
                        )
                    }
                    delay(Random.nextLong(1800L, 2800L))
                }

                updateResponse(sessionId, roundId, element) {
                    it.copy(status = ResponseStatus.LOADING, sourceUrl = targetUrl, errorHint = "")
                }

                var finished = false
                while (!finished) {
                    _uiState.update {
                        it.copy(
                            activeElement = element,
                            activeStepIndex = AiElement.ALL_ORDERED.indexOf(element) + 1,
                            statusBannerText = bannerText(element)
                        )
                    }

                    val result = webExtractor.fetchModelAnswer(
                        element = element,
                        url = targetUrl,
                        prompt = prompt,
                        originalQuestion = round.question,
                        onStatusUpdate = { detail ->
                            _uiState.update { state ->
                                state.copy(statusBannerText = bannerText(element, detail))
                            }
                            if (detail.contains("스트리밍")) {
                                updateResponse(sessionId, roundId, element) { old ->
                                    if (old.status == ResponseStatus.LOADING) {
                                        old.copy(status = ResponseStatus.STREAMING)
                                    } else old
                                }
                            }
                        }
                    )

                    when (result) {
                        is WebViewExtractor.FetchResult.Success -> {
                            updateResponse(sessionId, roundId, element) {
                                AgentResponse(
                                    text = result.text,
                                    status = ResponseStatus.COMPLETED,
                                    sourceUrl = targetUrl,
                                    savedAt = formatKoreanTimeNow(),
                                    sources = result.sources
                                )
                            }
                            persistSessionsAsync()
                            finished = true
                        }
                        is WebViewExtractor.FetchResult.AuthRequired -> {
                            // 캡차/로그인 감지 시 사용자가 직접 풀 수 있도록 WebView 모달 오픈 후 대기
                            val deferred = CompletableDeferred<Boolean>()
                            authResumeSignal = deferred
                            _uiState.update {
                                it.copy(
                                    showWebViewSheet = true,
                                    isLoginSheet = false,
                                    webViewSheetTitle = if (result.kind == "CAPTCHA") {
                                        "보안 확인(캡차) 직접 해결"
                                    } else {
                                        "구글 계정 로그인 확인"
                                    },
                                    authPrompt = AuthPromptState(
                                        kind = result.kind,
                                        message = result.message,
                                        element = element
                                    ),
                                    statusBannerText = bannerText(element, "사용자 확인 대기 중")
                                )
                            }
                            val shouldRetry = deferred.await()
                            authResumeSignal = null
                            if (!shouldRetry) {
                                updateResponse(sessionId, roundId, element) {
                                    it.copy(
                                        status = ResponseStatus.SKIPPED,
                                        errorHint = "보안 확인/로그인을 건너뛰었습니다. [여기서부터 재시도]로 이어갈 수 있습니다."
                                    )
                                }
                                persistSessionsAsync()
                                haltedAt = element
                                finished = true
                            }
                        }
                        is WebViewExtractor.FetchResult.Failure -> {
                            updateResponse(sessionId, roundId, element) {
                                it.copy(
                                    status = ResponseStatus.FAILED,
                                    sourceUrl = targetUrl,
                                    errorHint = result.reason
                                )
                            }
                            persistSessionsAsync()
                            haltedAt = element
                            finished = true
                        }
                    }
                }

                // 중간 단계가 실패/건너뜀이면 다음 단계는 문맥이 없으므로 즉시 중단
                if (haltedAt != null) break@loop
            }

            _uiState.update {
                it.copy(
                    isRunning = false,
                    activeElement = null,
                    activeStepIndex = 0,
                    statusBannerText = ""
                )
            }
            persistSessionsAsync()

            val halted = haltedAt
            if (halted != null) {
                val step = AiElement.ALL_ORDERED.indexOf(halted) + 1
                emitToast("$step/4 ${halted.displayName.substringBefore(" ·")} 단계에서 중단되었습니다. 말풍선의 [여기서부터 재시도]를 눌러 이어가세요.")
            } else {
                emitToast("4단계 릴레이가 완료되었습니다.")
            }
        } catch (_: kotlinx.coroutines.CancellationException) {
            // stopCurrentRun에서 상태 정리 처리
        } finally {
            activeRunJob = null
        }
    }

    /**
     * 상단 [구글 로그인] 버튼: 전체 화면 WebView로 로그인 후 www.google.com 세션 확인
     */
    fun openLoginSessionSheet() {
        _uiState.update {
            it.copy(
                showWebViewSheet = true,
                isLoginSheet = true,
                webViewSheetTitle = "구글 로그인 / 세션 확인",
                authPrompt = null
            )
        }
        viewModelScope.launch {
            webExtractor.openUrl(SearchUrlBuilder.LOGIN_URL)
        }
    }

    /**
     * 특정 URL 또는 현재 진행 중인 내장 WebView 화면 열기
     */
    fun openWebViewInspector(title: String = "실시간 내장 WebView 화면", urlToLoad: String? = null) {
        _uiState.update {
            it.copy(
                showWebViewSheet = true,
                isLoginSheet = false,
                webViewSheetTitle = title
            )
        }
        if (!urlToLoad.isNullOrBlank()) {
            viewModelScope.launch {
                webExtractor.openUrl(urlToLoad)
            }
        }
    }

    /**
     * WebView 모달 닫기 (캡차/로그인 대기 중이었으면 재시도 여부 전달)
     * 로그인 화면에서 닫을 때는 CookieManager.flush() 후 SID/SSID 쿠키로 세션을 확인한다.
     */
    fun closeWebViewSheet(resumeAfterAuth: Boolean = false) {
        val wasLoginSheet = _uiState.value.isLoginSheet
        val loggedIn = webExtractor.flushCookies()
        val waiting = authResumeSignal
        _uiState.update {
            it.copy(
                showWebViewSheet = false,
                isLoginSheet = false,
                authPrompt = null,
                hasGoogleCookie = loggedIn
            )
        }
        if (waiting != null && !waiting.isCompleted) {
            waiting.complete(resumeAfterAuth)
        } else if (wasLoginSheet && resumeAfterAuth) {
            emitToast(
                if (loggedIn) "구글 로그인 세션을 확인하고 저장했습니다."
                else "아직 로그인 쿠키(SID/SSID)가 확인되지 않았습니다. 로그인을 끝낸 뒤 다시 눌러 주세요."
            )
        }
    }

    /**
     * WebView 모달에서 현재 열린 페이지 텍스트를 즉시 추출(정제)해 지정 말풍선에 반영
     */
    fun captureCurrentWebViewToElement(roundId: String, element: AiElement) {
        viewModelScope.launch {
            val sessionId = _uiState.value.currentSessionId ?: return@launch
            val round = findRound(sessionId, roundId) ?: return@launch
            val collected = AiElement.ALL_ORDERED
                .takeWhile { it != element }
                .mapNotNull { prev ->
                    val txt = round.responses[prev]?.text?.trim().orEmpty()
                    if (txt.isNotEmpty()) prev to txt else null
                }.toMap()
            val prompt = SearchUrlBuilder.buildPrompt(element, round.question, collected)

            val snap = webExtractor.extractCurrentPageOnce(prompt, round.question)
            if (snap == null || snap.text.length < 15) {
                emitToast("현재 화면에서 충분한 답변 텍스트를 찾지 못했습니다. 페이지가 다 뜬 뒤 다시 눌러주세요.")
                return@launch
            }
            updateResponse(sessionId, roundId, element) { old ->
                old.copy(
                    text = snap.text,
                    status = ResponseStatus.COMPLETED,
                    savedAt = formatKoreanTimeNow(),
                    errorHint = "",
                    sources = snap.sources
                )
            }
            persistSessionsAsync()
            _uiState.update { it.copy(showWebViewSheet = false, isLoginSheet = false, authPrompt = null) }
            emitToast("${element.displayName} 말풍선에 현재 화면 텍스트를 담았습니다.")
        }
    }

    fun reloadWebView() {
        viewModelScope.launch { webExtractor.reload() }
    }

    /**
     * 수동 답변 편집/붙여넣기 모달 제어
     */
    fun openEditModal(roundId: String, element: AiElement) {
        _uiState.update { it.copy(editingTarget = roundId to element) }
    }

    fun closeEditModal() {
        _uiState.update { it.copy(editingTarget = null) }
    }

    fun saveManualAnswer(roundId: String, element: AiElement, newText: String) {
        val sessionId = _uiState.value.currentSessionId ?: return
        val cleaned = newText.trim()
        updateResponse(sessionId, roundId, element) { old ->
            old.copy(
                text = cleaned,
                status = if (cleaned.isNotEmpty()) ResponseStatus.COMPLETED else ResponseStatus.PENDING,
                savedAt = if (cleaned.isNotEmpty()) formatKoreanTimeNow() else "",
                errorHint = ""
            )
        }
        _uiState.update { it.copy(editingTarget = null) }
        persistSessionsAsync()
        emitToast("${element.displayName} 말풍선을 저장했습니다.")
    }

    /**
     * 현재 채팅방 전체 대화 텍스트를 복사용 문자열로 생성
     */
    fun buildFullTranscriptText(): String {
        val rounds = _uiState.value.rounds
        if (rounds.isEmpty()) return ""
        val sb = StringBuilder()
        rounds.forEachIndexed { idx, r ->
            sb.appendLine("=== 회의 #${idx + 1} (${r.createdAt}) ===")
            sb.appendLine("[질문] ${r.question}")
            AiElement.ALL_ORDERED.forEach { el ->
                val txt = r.responses[el]?.text?.trim().orEmpty()
                if (txt.isNotEmpty()) {
                    sb.appendLine()
                    sb.appendLine("[${el.displayName}]")
                    sb.appendLine(txt)
                }
            }
            sb.appendLine()
        }
        return sb.toString().trim()
    }

    private fun findRound(sessionId: String, roundId: String): MeetingRound? =
        _uiState.value.sessions
            .firstOrNull { it.id == sessionId }
            ?.rounds
            ?.firstOrNull { it.id == roundId }

    private fun updateResponse(
        sessionId: String,
        roundId: String,
        element: AiElement,
        transform: (AgentResponse) -> AgentResponse
    ) {
        mutateRound(sessionId, roundId) { round ->
            val current = round.responses[element] ?: AgentResponse()
            val newMap = round.responses.toMutableMap()
            newMap[element] = transform(current)
            round.copy(responses = newMap)
        }
    }

    private fun mutateRound(
        sessionId: String,
        roundId: String,
        transform: (MeetingRound) -> MeetingRound
    ) {
        val now = System.currentTimeMillis()
        _uiState.update { state ->
            val updatedSessions = state.sessions.map { session ->
                if (session.id != sessionId) {
                    session
                } else {
                    val updatedRounds = session.rounds.map { r ->
                        if (r.id == roundId) transform(r) else r
                    }
                    session.copy(rounds = updatedRounds, updatedAt = now)
                }
            }.sortedByDescending { it.updatedAt }

            val activeRounds = updatedSessions
                .firstOrNull { it.id == state.currentSessionId }
                ?.rounds
                .orEmpty()

            state.copy(
                sessions = updatedSessions,
                rounds = activeRounds
            )
        }
    }

    private fun persistSessionsAsync() {
        val snapshot = _uiState.value.sessions
        viewModelScope.launch(Dispatchers.IO) {
            historyStore.saveSessions(snapshot)
        }
    }

    private fun emitToast(message: String) {
        _events.tryEmit(ChatUiEvent.Toast(message))
    }

    override fun onCleared() {
        super.onCleared()
        activeRunJob?.cancel()
        webExtractor.destroy()
    }
}
