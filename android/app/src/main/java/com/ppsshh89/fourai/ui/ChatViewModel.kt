package com.ppsshh89.fourai.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ppsshh89.fourai.api.ApiCallResult
import com.ppsshh89.fourai.api.ApiSettings
import com.ppsshh89.fourai.api.ApiSettingsStore
import com.ppsshh89.fourai.api.DebatePrompts
import com.ppsshh89.fourai.api.GeminiApiClient
import com.ppsshh89.fourai.data.AgentResponse
import com.ppsshh89.fourai.data.AiElement
import com.ppsshh89.fourai.data.ChatHistoryStore
import com.ppsshh89.fourai.data.ChatSession
import com.ppsshh89.fourai.data.MeetingRound
import com.ppsshh89.fourai.data.ResponseStatus
import com.ppsshh89.fourai.data.SearchUrlBuilder
import com.ppsshh89.fourai.data.buildSessionTitle
import com.ppsshh89.fourai.data.formatKoreanTimeNow
import com.ppsshh89.fourai.web.CustomTabHelper
import kotlinx.coroutines.CancellationException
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
    val apiSettings: ApiSettings = ApiSettings(),
    val isEncryptedKeyStorage: Boolean = false,
    val showSettingsDialog: Boolean = false,
    val isTestingApiKey: Boolean = false,
    val apiTestResult: String? = null,
    val apiTestSuccess: Boolean = false,
    val isOfficeCollapsed: Boolean = false, // 2D 오피스 회의실 [▲ 접기] 토글 상태
    val editingTarget: Pair<String, AiElement>? = null // (roundId, element) 수동 편집 모달
)

/**
 * 1회성 UI 이벤트 (토스트 / 진짜 삼브 웹 카본 자동 인앱 팝업)
 */
sealed class ChatUiEvent {
    data class Toast(val message: String) : ChatUiEvent()
    data class OpenCarbonReview(val url: String) : ChatUiEvent()
}

/**
 * 4원소 AI 단톡방 공식 Gemini REST API 4단계 자동 토론 ViewModel
 *
 * 1/4 Hydrogen(초안 제안) → 2/4 Helium(실속 보완·태클) → 3/4 Neon(팩트체크·허점 지적) → 4/4 Carbon(의장 최종 리포트)
 * 앱 내부 다중 대화 세션 저장소(ChatHistoryStore)로 좌측 서랍 대화목록과 새 채팅을 관리하며,
 * 4단계 의장 카드 하단 버튼으로 삼브 웹 카본 Custom Tabs 인앱 팝업을 띄워 실시간 검색 검수를 지원한다.
 */
class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val historyStore = ChatHistoryStore(application)
    private val settingsStore = ApiSettingsStore(application)
    private val apiClient = GeminiApiClient()

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ChatUiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ChatUiEvent> = _events.asSharedFlow()

    private var activeRunJob: Job? = null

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
        val loadedSettings = settingsStore.load()

        _uiState.update {
            it.copy(
                sessions = loadedSessions,
                currentSessionId = activeSession?.id,
                rounds = activeSession?.rounds.orEmpty(),
                apiSettings = loadedSettings,
                isEncryptedKeyStorage = settingsStore.isEncryptedStorage
            )
        }
    }

    /**
     * 상단 ⚙️ 설정 다이얼로그 제어
     */
    fun openSettingsDialog() {
        _uiState.update {
            it.copy(
                showSettingsDialog = true,
                apiTestResult = null,
                apiTestSuccess = false
            )
        }
    }

    fun closeSettingsDialog() {
        _uiState.update {
            it.copy(
                showSettingsDialog = false,
                isTestingApiKey = false,
                apiTestResult = null,
                apiTestSuccess = false
            )
        }
    }

    /**
     * API 키 및 모델 설정을 기기 보안 저장소에 저장한다.
     */
    fun saveApiSettings(newSettings: ApiSettings) {
        val normalized = newSettings.normalized()
        settingsStore.save(normalized)
        _uiState.update {
            it.copy(
                apiSettings = normalized,
                isEncryptedKeyStorage = settingsStore.isEncryptedStorage,
                showSettingsDialog = false,
                apiTestResult = null,
                apiTestSuccess = false
            )
        }
        emitToast(
            if (normalized.hasApiKey) "API 키와 모델 설정을 안전하게 저장했습니다."
            else "모델 설정을 저장했습니다. (API 키 미등록)"
        )
    }

    /**
     * 저장된 API 키 삭제
     */
    fun clearApiKey() {
        settingsStore.clearApiKey()
        _uiState.update {
            it.copy(
                apiSettings = it.apiSettings.copy(apiKey = ""),
                apiTestResult = "저장된 API 키를 삭제했습니다.",
                apiTestSuccess = false
            )
        }
        emitToast("저장된 API 키를 삭제했습니다.")
    }

    /**
     * 설정 다이얼로그 [연결 테스트] 버튼
     */
    fun testApiConnection(candidateKey: String, candidateModel: String) {
        if (_uiState.value.isTestingApiKey) return
        val key = candidateKey.trim()
        val model = candidateModel.trim().ifBlank { ApiSettings.DEFAULT_PANEL_MODEL }
        _uiState.update {
            it.copy(
                isTestingApiKey = true,
                apiTestResult = "연결 확인 중… ($model)",
                apiTestSuccess = false
            )
        }
        viewModelScope.launch {
            val result = apiClient.testConnection(key, model)
            _uiState.update { state ->
                when (result) {
                    is ApiCallResult.Success -> state.copy(
                        isTestingApiKey = false,
                        apiTestSuccess = true,
                        apiTestResult = "연결 성공! (${result.modelUsed})"
                    )
                    is ApiCallResult.Failure -> state.copy(
                        isTestingApiKey = false,
                        apiTestSuccess = false,
                        apiTestResult = result.message
                    )
                }
            }
        }
    }

    /**
     * Google AI Studio API 키 발급 페이지 인앱 Custom Tab 오픈
     */
    fun openAiStudioKeyPage(context: Context) {
        val opened = CustomTabHelper.openInAppTab(context, ApiSettings.AI_STUDIO_KEY_URL)
        if (!opened) {
            emitToast("브라우저를 열 수 없습니다. Google AI Studio에서 키를 발급해 주세요.")
        }
    }

    /**
     * 4단계 의장 카드 하단 '[👑 삼브 웹 카본(실시간 검색)으로 최종 검수]' 버튼:
     * Android Custom Tabs 인앱 팝업으로 삼성 인터넷 기반 구글 AI 모드 카본 직통 주소를 즉시 연다.
     */
    fun openCarbonReviewCustomTab(context: Context, round: MeetingRound) {
        val collected = AiElement.PANEL_MEMBERS.mapNotNull { el ->
            val txt = round.responses[el]?.text?.trim().orEmpty()
            if (txt.isNotEmpty()) el to txt else null
        }.toMap()
        val url = SearchUrlBuilder.buildCarbonReviewUrl(round.question, collected)
        val opened = CustomTabHelper.openInAppTab(context, url)
        if (!opened) {
            emitToast("인앱 팝업을 열 수 있는 브라우저를 찾지 못했습니다.")
        }
    }

    /**
     * 상단 2D 오피스 회의실 [▲ 접기] / [▼ 열기] 토글
     */
    fun toggleOfficeCollapsed() {
        _uiState.update { it.copy(isOfficeCollapsed = !it.isOfficeCollapsed) }
    }

    /**
     * 상단 바 빠른 토글: [⚡ 마지막에 진짜 삼브 카본 자동 열기] ON/OFF 즉시 저장
     */
    fun toggleAutoOpenCarbonTab() {
        val next = !_uiState.value.apiSettings.autoOpenCarbonTab
        val updated = _uiState.value.apiSettings.copy(autoOpenCarbonTab = next)
        settingsStore.save(updated)
        _uiState.update { it.copy(apiSettings = updated) }
        emitToast(
            if (next) "토론 완료 시 진짜 삼브 웹 카본을 자동으로 엽니다."
            else "진짜 삼브 웹 카본 자동 열기를 껐습니다."
        )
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
     * 새 질문을 현재 채팅방(없으면 새 채팅방 자동 생성)에 등록하고 4단계 자동 토론을 시작한다.
     */
    fun submitQuestion(rawQuestion: String) {
        val question = rawQuestion.trim()
        if (question.isEmpty()) {
            emitToast("질문을 먼저 입력해 주세요.")
            return
        }
        if (!_uiState.value.apiSettings.hasApiKey) {
            emitToast("먼저 우측 상단 ⚙️ 설정에서 Google AI Studio 무료 API 키를 등록해 주세요.")
            openSettingsDialog()
            return
        }
        if (_uiState.value.isRunning) {
            emitToast("현재 이전 질문의 토론이 진행 중입니다. 완료 후 전송하거나 [중지]해 주세요.")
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
                statusBannerText = bannerText(AiElement.HYDROGEN)
            )
        }
        historyStore.setLastSessionId(targetSessionId)
        persistSessionsAsync()

        activeRunJob = viewModelScope.launch {
            runDebatePipeline(targetSessionId, round.id, AiElement.ALL_ORDERED)
        }
    }

    /**
     * 선택한 단계부터 끝(Carbon 의장)까지 이어서 다시 실행한다.
     */
    fun retryFromElement(roundId: String, element: AiElement) {
        if (_uiState.value.isRunning) {
            emitToast("현재 진행 중인 토론이 끝난 뒤 재시도해 주세요.")
            return
        }
        if (!_uiState.value.apiSettings.hasApiKey) {
            emitToast("먼저 우측 상단 ⚙️ 설정에서 API 키를 등록해 주세요.")
            openSettingsDialog()
            return
        }
        val sessionId = _uiState.value.currentSessionId ?: return
        val round = findRound(sessionId, roundId) ?: return

        // 선택 단계 이전 발언이 비어 있으면 토론 문맥이 없으므로 가장 앞의 빈 단계부터 시작
        val firstGap = AiElement.ALL_ORDERED
            .takeWhile { it != element }
            .firstOrNull { round.responses[it]?.text.isNullOrBlank() }
        val startFrom = firstGap ?: element
        val finalSequence = AiElement.ALL_ORDERED.dropWhile { it != startFrom }
        if (startFrom != element) {
            emitToast("${startFrom.displayName.substringBefore(" ·")} 발언이 비어 있어 해당 단계부터 이어서 진행합니다.")
        }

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
                statusBannerText = bannerText(first, "재시도 중…")
            )
        }
        persistSessionsAsync()

        activeRunJob = viewModelScope.launch {
            runDebatePipeline(sessionId, roundId, finalSequence)
        }
    }

    /**
     * 현재 진행 중인 4단계 토론을 중지한다.
     */
    fun stopCurrentRun(showToast: Boolean = true) {
        activeRunJob?.cancel()
        activeRunJob = null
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
                statusBannerText = ""
            )
        }
        persistSessionsAsync()
        if (showToast) {
            emitToast("진행 중인 토론을 중지했습니다.")
        }
    }

    private fun bannerText(element: AiElement, detail: String = ""): String {
        val step = AiElement.ALL_ORDERED.indexOf(element) + 1
        val base = "$step/4 ${element.progressLabel}"
        return if (detail.isBlank()) base else "$base · $detail"
    }

    /**
     * 핵심 4단계 자동 토론 파이프라인 (공식 Gemini REST API 순차 호출):
     * Hydrogen → Helium → Neon → Carbon 순서로 앞선 발언을 모두 인용·반박·검증해 연속 출력한다.
     */
    private suspend fun runDebatePipeline(
        sessionId: String,
        roundId: String,
        sequence: List<AiElement>
    ) {
        val settings = _uiState.value.apiSettings.normalized()
        var haltedAt: AiElement? = null
        var lastCarbonReviewUrl = ""
        var panelCountForAutoOpen = 0

        try {
            for ((idx, element) in sequence.withIndex()) {
                val round = findRound(sessionId, roundId) ?: break

                // 앞 단계에서 완료된 동료 발언을 모두 수집 (현재 질문·현재 라운드만 참조해 이전 방 제목 혼입 원천 차단)
                val collected = AiElement.ALL_ORDERED
                    .takeWhile { it != element }
                    .mapNotNull { prev ->
                        val txt = round.responses[prev]?.text?.trim().orEmpty()
                        if (txt.isNotEmpty()) prev to txt else null
                    }.toMap()

                val isChairman = element == AiElement.CARBON
                val primaryModel = if (isChairman) settings.chairmanModel else settings.panelModel
                val fallbackModel = if (isChairman) settings.chairmanFallbackModel else settings.panelFallbackModel

                val primaryPrompt = DebatePrompts.build(
                    element = element,
                    originalQuestion = round.question,
                    collectedAnswers = collected,
                    highReasoningFallback = false
                )
                val fallbackPromptBuilder: (() -> com.ppsshh89.fourai.api.DebatePromptSpec)? =
                    if (isChairman) {
                        {
                            DebatePrompts.build(
                                element = element,
                                originalQuestion = round.question,
                                collectedAnswers = collected,
                                highReasoningFallback = true
                            )
                        }
                    } else null

                // 카톡 단톡방 + 2D 오피스 발표자가 자연스럽게 이동하는 호흡
                if (idx > 0) {
                    delay(500L)
                }

                _uiState.update {
                    it.copy(
                        activeElement = element,
                        activeStepIndex = AiElement.ALL_ORDERED.indexOf(element) + 1,
                        statusBannerText = bannerText(element, primaryModel)
                    )
                }

                val reviewUrlForCarbon = if (isChairman) {
                    val built = SearchUrlBuilder.buildCarbonReviewUrl(round.question, collected)
                    lastCarbonReviewUrl = built
                    panelCountForAutoOpen = collected.size
                    built
                } else ""

                updateResponse(sessionId, roundId, element) {
                    it.copy(
                        status = ResponseStatus.LOADING,
                        sourceUrl = reviewUrlForCarbon,
                        errorHint = ""
                    )
                }

                val callResult = apiClient.generateWithFallback(
                    apiKey = settings.apiKey,
                    primaryModel = primaryModel,
                    fallbackModel = fallbackModel,
                    primaryPrompt = primaryPrompt,
                    isChairman = isChairman,
                    fallbackPromptBuilder = fallbackPromptBuilder
                )

                when (callResult) {
                    is ApiCallResult.Success -> {
                        if (callResult.usedFallback && callResult.fallbackNotice.isNotBlank()) {
                            emitToast(callResult.fallbackNotice)
                        }
                        updateResponse(sessionId, roundId, element) {
                            AgentResponse(
                                text = callResult.text,
                                status = ResponseStatus.COMPLETED,
                                sourceUrl = reviewUrlForCarbon,
                                savedAt = formatKoreanTimeNow(),
                                modelUsed = callResult.modelUsed
                            )
                        }
                        persistSessionsAsync()
                    }
                    is ApiCallResult.Failure -> {
                        updateResponse(sessionId, roundId, element) {
                            it.copy(
                                status = ResponseStatus.FAILED,
                                sourceUrl = reviewUrlForCarbon,
                                errorHint = callResult.message
                            )
                        }
                        persistSessionsAsync()
                        haltedAt = element
                        break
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
            persistSessionsAsync()

            val halted = haltedAt
            val autoOpenEnabled = _uiState.value.apiSettings.autoOpenCarbonTab
            val shouldAutoOpenCarbon = autoOpenEnabled &&
                lastCarbonReviewUrl.isNotBlank() &&
                (halted == null || (halted == AiElement.CARBON && panelCountForAutoOpen >= 3))

            if (shouldAutoOpenCarbon) {
                emitToast(
                    if (halted == null) "토론 완료! 진짜 삼브 웹 카본을 자동으로 엽니다."
                    else "팀원 3인 토론 완료! 진짜 삼브 웹 카본을 바로 엽니다."
                )
                delay(550L)
                _events.tryEmit(ChatUiEvent.OpenCarbonReview(lastCarbonReviewUrl))
            } else if (halted != null) {
                val step = AiElement.ALL_ORDERED.indexOf(halted) + 1
                emitToast("$step/4 ${halted.displayName.substringBefore(" ·")} 단계에서 중단되었습니다. [여기서부터 재시도]를 눌러 이어가세요.")
            } else {
                emitToast("4단계 토론이 완료되었습니다! 팀장 카드 하단에서 실시간 웹 카본 검수도 가능합니다.")
            }
        } catch (_: CancellationException) {
            // stopCurrentRun에서 상태 정리 처리
        } finally {
            activeRunJob = null
        }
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
                errorHint = "",
                modelUsed = if (cleaned.isNotEmpty()) "수동 입력" else ""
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
            sb.appendLine("=== 토론 #${idx + 1} (${r.createdAt}) ===")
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
    }
}
