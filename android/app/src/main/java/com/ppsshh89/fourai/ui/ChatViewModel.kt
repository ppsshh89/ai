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
    val webViewSheetTitle: String = "내장 웹 브라우저",
    val authPrompt: AuthPromptState? = null,
    val hasGoogleCookie: Boolean = false,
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
 * 4원소 AI 단톡방 순차 티키타카 상태 머신 ViewModel
 * - 봇 탐지 완화를 위해 반드시 Hydrogen → Helium → Neon 순서로 1개씩 순차 호출
 * - 3개 답변이 모이면 [원래 질문 + 3개 모델 의견 요약]으로 Carbon(arv=4) 최종 판결 자동 실행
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
        val loaded = backupManager.loadInternal()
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

        // 쿠키 상태 변화를 실시간 UI에 반영
        viewModelScope.launch {
            webExtractor.hasGoogleSessionCookie.collect { loggedIn ->
                _uiState.update { it.copy(hasGoogleCookie = loggedIn) }
            }
        }
    }

    /**
     * 새 질문을 단톡방에 등록하고 4원소 순차 원탁회의를 시작한다.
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
                statusBannerText = "4원소 원탁회의 시작 · Hydrogen 준비 중…"
            )
        }
        persistInternalOnly()

        activeRunJob = viewModelScope.launch {
            runSequentialCouncil(round.id, AiElement.ALL_ORDERED)
        }
    }

    /**
     * 특정 모델 말풍선 하나만 다시 호출한다.
     * Carbon을 재시도하면 현재 모여 있는 H/He/Ne 답변을 다시 조합해 전송한다.
     */
    fun retryElement(roundId: String, element: AiElement) {
        if (_uiState.value.isRunning) {
            emitToast("현재 진행 중인 작업이 끝난 뒤 재시도해 주세요.")
            return
        }
        val targetList = listOf(element)
        _uiState.update {
            it.copy(
                isRunning = true,
                activeElement = element,
                activeStepIndex = AiElement.ALL_ORDERED.indexOf(element) + 1,
                statusBannerText = "${element.displayName} 재호출 중…"
            )
        }
        activeRunJob = viewModelScope.launch {
            runSequentialCouncil(roundId, targetList)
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
                            errorHint = "사용자에 의해 중지됨"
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
     * 핵심 순차 실행 루프: Hydrogen → Helium → Neon → Carbon 순서대로 1개씩 로드
     */
    private suspend fun runSequentialCouncil(roundId: String, sequence: List<AiElement>) {
        try {
            sequence.forEachIndexed { idx, element ->
                val round = findRound(roundId) ?: return
                val stepNum = AiElement.ALL_ORDERED.indexOf(element) + 1

                // 이미 모인 패널 답변으로 URL 조립 (Carbon은 H/He/Ne 요약 포함)
                val collected = AiElement.PANEL_MEMBERS.mapNotNull { member ->
                    val txt = round.responses[member]?.text?.trim().orEmpty()
                    if (txt.isNotEmpty()) member to txt else null
                }.toMap()

                val targetUrl = SearchUrlBuilder.buildUrl(
                    element = element,
                    originalQuestion = round.question,
                    collectedAnswers = collected
                )

                // 모델별 자연스러운 순차 대기 (첫 항목 제외)
                if (idx > 0) {
                    val waitMs = Random.nextLong(1800L, 2800L)
                    _uiState.update {
                        it.copy(
                            activeElement = element,
                            activeStepIndex = stepNum,
                            statusBannerText = "봇 탐지 방지 대기 후 ${element.displayName} 호출 준비 중…"
                        )
                    }
                    delay(waitMs)
                }

                // 상태를 로딩 중으로 갱신
                updateResponse(roundId, element) {
                    it.copy(
                        status = ResponseStatus.LOADING,
                        sourceUrl = targetUrl,
                        errorHint = ""
                    )
                }

                var finished = false
                while (!finished) {
                    _uiState.update {
                        it.copy(
                            activeElement = element,
                            activeStepIndex = stepNum,
                            statusBannerText = "${stepNum}/4 ${element.displayName} 의견 수신 중…"
                        )
                    }

                    val result = webExtractor.fetchModelAnswer(
                        element = element,
                        url = targetUrl,
                        onStatusUpdate = { msg ->
                            _uiState.update { state ->
                                state.copy(statusBannerText = "${stepNum}/4 $msg")
                            }
                            if (msg.contains("스트리밍")) {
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
                                    statusBannerText = "${element.displayName} · 사용자 확인 대기 중"
                                )
                            }
                            val shouldRetry = deferred.await()
                            authResumeSignal = null
                            if (!shouldRetry) {
                                updateResponse(roundId, element) {
                                    it.copy(
                                        status = ResponseStatus.SKIPPED,
                                        errorHint = "보안 확인/로그인을 건너뛰었습니다."
                                    )
                                }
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
                            finished = true
                        }
                    }
                }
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
            emitToast("4원소 단톡방 응답 및 자동 백업이 완료되었습니다.")
        } catch (_: kotlinx.coroutines.CancellationException) {
            // stopCurrentRun에서 상태 정리 처리
        } finally {
            activeRunJob = null
        }
    }

    /**
     * 상단 [로그인] 버튼: 구글 로그인/세션 확인용 내장 WebView 창 열기
     */
    fun openLoginSessionSheet() {
        _uiState.update {
            it.copy(
                showWebViewSheet = true,
                webViewSheetTitle = "구글 로그인 / 세션 확인",
                authPrompt = null
            )
        }
        viewModelScope.launch {
            webExtractor.openUrl(SearchUrlBuilder.LOGIN_CHECK_URL)
        }
    }

    /**
     * 특정 URL 또는 현재 진행 중인 내장 WebView 화면 열기
     */
    fun openWebViewInspector(title: String = "실시간 내장 WebView 화면", urlToLoad: String? = null) {
        _uiState.update {
            it.copy(
                showWebViewSheet = true,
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
     */
    fun closeWebViewSheet(resumeAfterAuth: Boolean = false) {
        webExtractor.flushCookies()
        val waiting = authResumeSignal
        _uiState.update {
            it.copy(
                showWebViewSheet = false,
                authPrompt = null
            )
        }
        if (waiting != null && !waiting.isCompleted) {
            waiting.complete(resumeAfterAuth)
        } else if (resumeAfterAuth) {
            emitToast("쿠키 및 로그인 세션이 저장되었습니다.")
        }
    }

    /**
     * WebView 모달에서 현재 열린 페이지 텍스트를 즉시 추출해 가장 최근/대기 중인 모델에 반영
     */
    fun captureCurrentWebViewToElement(roundId: String, element: AiElement) {
        viewModelScope.launch {
            val snap = webExtractor.extractCurrentPageOnce()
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
            _uiState.update { it.copy(showWebViewSheet = false, authPrompt = null) }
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
