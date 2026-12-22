package com.ppsshh89.fourai.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ppsshh89.fourai.data.AgentResponse
import com.ppsshh89.fourai.data.AiElement
import com.ppsshh89.fourai.data.AuthPromptState
import com.ppsshh89.fourai.data.BackupManager
import com.ppsshh89.fourai.data.MeetingRound
import com.ppsshh89.fourai.data.ResponseStatus
import com.ppsshh89.fourai.data.SearchUrlBuilder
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
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * 단톡방 화면 전체 UI 상태
 */
data class ChatUiState(
    val rounds: List<MeetingRound> = emptyList(),
    val isRunning: Boolean = false,
    val activeElement: AiElement? = null,
    val activeStepIndex: Int = 0, // 1..4
    val statusBannerText: String = "",
    val showWebViewSheet: Boolean = false,
    val isLoginSheet: Boolean = false, // 구글 로그인용 전체 화면 WebView 여부
    val webViewSheetTitle: String = "내장 웹 브라우저",
    val authPrompt: AuthPromptState? = null,
    val hasGoogleCookie: Boolean = false, // SID 또는 SSID 쿠키가 실제로 확인된 경우에만 true
    val lastBackupMessage: String = "Documents/${BackupManager.BACKUP_FILE_NAME} 자동 백업 대기",
    val editingTarget: Pair<String, AiElement>? = null // (roundId, element) 수동 편집 모달
)

/**
 * 1회성 UI 이벤트 (토스트/파일 선택기 열기 등)
 */
sealed class ChatUiEvent {
    data class Toast(val message: String) : ChatUiEvent()
    object OpenBackupFilePicker : ChatUiEvent()
}

/**
 * 4원소 AI 단톡방 4단계 순차 릴레이 파이프라인 ViewModel
 *
 * 1/4 Hydrogen(초안·후보 탐색) → 2/4 Helium(검토·보완) → 3/4 Neon(팩트체크·약점 비판) → 4/4 Carbon(종합·최종 결론)
 * 앞 모델의 '정제된 답변'을 다음 모델의 질문(q)에 포함해 반드시 1개씩 순차 로드한다.
 * (구글 AI 모드 '대화목록'에도 4번의 검색 세션이 모두 기록된다)
 */
class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val backupManager = BackupManager(application)
    val webExtractor = WebViewExtractor(application)

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ChatUiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ChatUiEvent> = _events.asSharedFlow()

    private var activeRunJob: Job? = null
    private var authResumeSignal: CompletableDeferred<Boolean>? = null

    init {
        // 앱이 강제 종료되어 '로딩/수신 중'으로 저장된 단계는 재시도 가능한 상태로 정리
        val loaded = backupManager.loadInternal().map { round ->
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
        val hasCookie = webExtractor.refreshGoogleCookieStatus()
        _uiState.update {
            it.copy(
                rounds = loaded,
                hasGoogleCookie = hasCookie,
                lastBackupMessage = if (loaded.isNotEmpty()) {
                    "로컬 기록 ${loaded.size}건 로드됨 · 자동 백업 연동"
                } else {
                    "자동 백업 대상: Documents/${BackupManager.BACKUP_FILE_NAME}"
                }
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
     * 새 질문을 단톡방에 등록하고 4단계 릴레이를 시작한다.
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

        val round = MeetingRound(
            id = "r_${System.currentTimeMillis()}_${Random.nextInt(100, 999)}",
            question = question,
            createdAt = formatKoreanTimeNow(),
            responses = AiElement.ALL_ORDERED.associateWith { AgentResponse(status = ResponseStatus.PENDING) }
        )

        _uiState.update { state ->
            state.copy(
                rounds = state.rounds + round,
                isRunning = true,
                activeElement = AiElement.HYDROGEN,
                activeStepIndex = 1,
                statusBannerText = bannerText(AiElement.HYDROGEN, "준비 중…")
            )
        }
        persistInternalOnly()

        activeRunJob = viewModelScope.launch {
            runRelay(round.id, AiElement.ALL_ORDERED)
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
        // 선택 단계 이전 답변이 비어 있으면 릴레이 문맥이 없으므로 가장 앞의 빈 단계부터 시작
        val round = findRound(roundId) ?: return
        val firstGap = AiElement.ALL_ORDERED
            .takeWhile { it != element }
            .firstOrNull { round.responses[it]?.text.isNullOrBlank() }
        val startFrom = firstGap ?: element
        val finalSequence = AiElement.ALL_ORDERED.dropWhile { it != startFrom }
        if (startFrom != element) {
            emitToast("${startFrom.displayName.substringBefore(" ·")} 답변이 비어 있어 해당 단계부터 이어서 진행합니다.")
        }

        // 재실행 대상 단계 초기화
        _uiState.update { state ->
            val updated = state.rounds.map { r ->
                if (r.id != roundId) r else {
                    val newMap = r.responses.toMutableMap()
                    finalSequence.forEach { el -> newMap[el] = AgentResponse(status = ResponseStatus.PENDING) }
                    r.copy(responses = newMap)
                }
            }
            val first = finalSequence.first()
            state.copy(
                rounds = updated,
                isRunning = true,
                activeElement = first,
                activeStepIndex = AiElement.ALL_ORDERED.indexOf(first) + 1,
                statusBannerText = bannerText(first, "재시도 준비 중…")
            )
        }
        persistInternalOnly()

        activeRunJob = viewModelScope.launch {
            runRelay(roundId, finalSequence)
        }
    }

    /**
     * 현재 진행 중인 순차 호출을 중지한다.
     */
    fun stopCurrentRun() {
        activeRunJob?.cancel()
        activeRunJob = null
        authResumeSignal?.complete(false)
        authResumeSignal = null
        _uiState.update { state ->
            val updated = state.rounds.map { round ->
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
            state.copy(
                rounds = updated,
                isRunning = false,
                activeElement = null,
                activeStepIndex = 0,
                statusBannerText = "",
                authPrompt = null
            )
        }
        persistAutoBackupAsync()
        emitToast("진행 중인 회의를 중지했습니다.")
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
     * 중간 단계가 실패하면 즉시 중단하고, 실패한 말풍선의 [여기서부터 재시도]로 이어갈 수 있다.
     */
    private suspend fun runRelay(roundId: String, sequence: List<AiElement>) {
        var haltedAt: AiElement? = null
        try {
            loop@ for ((idx, element) in sequence.withIndex()) {
                val round = findRound(roundId) ?: break@loop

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

                updateResponse(roundId, element) {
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
                                updateResponse(roundId, element) { old ->
                                    if (old.status == ResponseStatus.LOADING) {
                                        old.copy(status = ResponseStatus.STREAMING)
                                    } else old
                                }
                            }
                        }
                    )

                    when (result) {
                        is WebViewExtractor.FetchResult.Success -> {
                            updateResponse(roundId, element) {
                                AgentResponse(
                                    text = result.text,
                                    status = ResponseStatus.COMPLETED,
                                    sourceUrl = targetUrl,
                                    savedAt = formatKoreanTimeNow(),
                                    sources = result.sources
                                )
                            }
                            persistInternalOnly()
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
                                updateResponse(roundId, element) {
                                    it.copy(
                                        status = ResponseStatus.SKIPPED,
                                        errorHint = "보안 확인/로그인을 건너뛰었습니다. [여기서부터 재시도]로 이어갈 수 있습니다."
                                    )
                                }
                                persistInternalOnly()
                                haltedAt = element
                                finished = true
                            }
                        }
                        is WebViewExtractor.FetchResult.Failure -> {
                            updateResponse(roundId, element) {
                                it.copy(
                                    status = ResponseStatus.FAILED,
                                    sourceUrl = targetUrl,
                                    errorHint = result.reason
                                )
                            }
                            persistInternalOnly()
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
            persistAutoBackupAsync()

            val halted = haltedAt
            if (halted != null) {
                val step = AiElement.ALL_ORDERED.indexOf(halted) + 1
                emitToast("$step/4 ${halted.displayName.substringBefore(" ·")} 단계에서 중단되었습니다. 말풍선의 [여기서부터 재시도]를 눌러 이어가세요.")
            } else {
                emitToast("4단계 릴레이가 완료되어 자동 백업했습니다.")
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
            val round = findRound(roundId) ?: return@launch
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
            updateResponse(roundId, element) { old ->
                old.copy(
                    text = snap.text,
                    status = ResponseStatus.COMPLETED,
                    savedAt = formatKoreanTimeNow(),
                    errorHint = "",
                    sources = snap.sources
                )
            }
            persistAutoBackupAsync()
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
        val cleaned = newText.trim()
        updateResponse(roundId, element) { old ->
            old.copy(
                text = cleaned,
                status = if (cleaned.isNotEmpty()) ResponseStatus.COMPLETED else ResponseStatus.PENDING,
                savedAt = if (cleaned.isNotEmpty()) formatKoreanTimeNow() else "",
                errorHint = ""
            )
        }
        _uiState.update { it.copy(editingTarget = null) }
        persistAutoBackupAsync()
        emitToast("${element.displayName} 말풍선을 저장했습니다.")
    }

    /**
     * Documents/AI단톡방_자동백업.json 수동/자동 백업 실행
     */
    fun triggerManualBackup() {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                backupManager.saveAutoBackup(_uiState.value.rounds)
            }
            _uiState.update { it.copy(lastBackupMessage = res.message) }
            emitToast(res.message)
        }
    }

    /**
     * Documents/AI단톡방_자동백업.json 에서 복원 시도
     */
    fun restoreFromAutoBackup() {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                backupManager.restoreFromDocuments()
            }
            if (res.success) {
                _uiState.update {
                    it.copy(
                        rounds = res.rounds,
                        lastBackupMessage = res.message
                    )
                }
                emitToast(res.message)
            } else {
                emitToast(res.message)
                if (res.needsFilePicker) {
                    _events.tryEmit(ChatUiEvent.OpenBackupFilePicker)
                }
            }
        }
    }

    /**
     * 파일 선택기로 고른 백업 JSON URI에서 복원
     */
    fun restoreFromPickedUri(uri: Uri) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                backupManager.restoreFromUri(uri)
            }
            if (res.success) {
                _uiState.update {
                    it.copy(
                        rounds = res.rounds,
                        lastBackupMessage = res.message
                    )
                }
            }
            emitToast(res.message)
        }
    }

    /**
     * 전체 대화 텍스트를 내보내기/복사용 문자열로 생성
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

    /**
     * 대화 비우기
     */
    fun clearAllChats() {
        if (_uiState.value.isRunning) {
            stopCurrentRun()
        }
        _uiState.update { it.copy(rounds = emptyList()) }
        persistAutoBackupAsync()
        emitToast("대화 내용을 비웠습니다.")
    }

    private fun findRound(roundId: String): MeetingRound? =
        _uiState.value.rounds.firstOrNull { it.id == roundId }

    private fun updateResponse(
        roundId: String,
        element: AiElement,
        transform: (AgentResponse) -> AgentResponse
    ) {
        _uiState.update { state ->
            val updated = state.rounds.map { round ->
                if (round.id != roundId) {
                    round
                } else {
                    val current = round.responses[element] ?: AgentResponse()
                    val newMap = round.responses.toMutableMap()
                    newMap[element] = transform(current)
                    round.copy(responses = newMap)
                }
            }
            state.copy(rounds = updated)
        }
    }

    private fun persistInternalOnly() {
        val snapshot = _uiState.value.rounds
        viewModelScope.launch(Dispatchers.IO) {
            backupManager.saveInternal(snapshot)
        }
    }

    private fun persistAutoBackupAsync() {
        val snapshot = _uiState.value.rounds
        viewModelScope.launch(Dispatchers.IO) {
            val res = backupManager.saveAutoBackup(snapshot)
            _uiState.update { it.copy(lastBackupMessage = res.message) }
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
