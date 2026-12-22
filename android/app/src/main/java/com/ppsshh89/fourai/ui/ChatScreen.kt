package com.ppsshh89.fourai.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ppsshh89.fourai.data.AgentResponse
import com.ppsshh89.fourai.data.AiElement
import com.ppsshh89.fourai.data.ChatSession
import com.ppsshh89.fourai.data.MeetingRound
import com.ppsshh89.fourai.data.ResponseStatus
import com.ppsshh89.fourai.data.SAMPLE_QUESTIONS
import com.ppsshh89.fourai.data.SourceLink
import com.ppsshh89.fourai.ui.theme.ChatColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 4원소 AI 단톡방 메인 Compose 화면
 * - 공식 Gemini REST API 4단계 동료 토론 티키타카
 * - 4단계 의장 카드 하단 '[👑 삼브 웹 카본(실시간 검색)으로 최종 검수]' 인앱 Custom Tabs 버튼
 * - 제미나이 스타일 좌측 슬라이드 대화목록(ModalNavigationDrawer) 및 [+ 새 채팅]
 */
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onShowToast: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    var inputText by remember { mutableStateOf("") }
    var menuExpanded by remember { mutableStateOf(false) }
    var deleteTargetSession by remember { mutableStateOf<ChatSession?>(null) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val currentSession = remember(state.sessions, state.currentSessionId) {
        state.sessions.firstOrNull { it.id == state.currentSessionId }
    }

    // 새 라운드나 응답 갱신 시 가장 아래로 부드럽게 스크롤
    LaunchedEffect(state.currentSessionId, state.rounds.size, state.isRunning, state.activeStepIndex) {
        if (state.rounds.isNotEmpty()) {
            listState.animateScrollToItem(state.rounds.size - 1)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ChatHistoryDrawerContent(
                sessions = state.sessions,
                currentSessionId = state.currentSessionId,
                onNewChat = {
                    viewModel.startNewChat()
                    inputText = ""
                    scope.launch { drawerState.close() }
                },
                onSelectSession = { session ->
                    viewModel.selectSession(session.id)
                    scope.launch { drawerState.close() }
                },
                onDeleteRequest = { session ->
                    deleteTargetSession = session
                },
                onCloseDrawer = {
                    scope.launch { drawerState.close() }
                }
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(ChatColors.RoomBackground, ChatColors.RoomBackgroundDeep)
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // 1. 상단 헤더 바 ([≡] + 제목 + [⚡] + [⚙️] + [+ 새 채팅] + [⋮])
            ChatHeaderBar(
                subtitle = currentSession?.title ?: "2D 오피스 · 4단계 단톡방 토론",
                hasApiKey = state.apiSettings.hasApiKey,
                autoOpenCarbonTab = state.apiSettings.autoOpenCarbonTab,
                canDeleteCurrent = currentSession != null,
                menuExpanded = menuExpanded,
                onMenuToggle = { menuExpanded = it },
                onOpenDrawer = { scope.launch { drawerState.open() } },
                onToggleAutoOpenCarbon = { viewModel.toggleAutoOpenCarbonTab() },
                onSettingsClick = { viewModel.openSettingsDialog() },
                onNewChatClick = {
                    viewModel.startNewChat()
                    inputText = ""
                },
                onCopyAll = {
                    menuExpanded = false
                    val transcript = viewModel.buildFullTranscriptText()
                    if (transcript.isBlank()) {
                        onShowToast("복사할 대화가 없습니다.")
                    } else {
                        copyToClipboard(context, "4원소 AI 단톡방 대화", transcript)
                        onShowToast("현재 대화 내용을 복사했습니다.")
                    }
                },
                onDeleteCurrentRequest = {
                    menuExpanded = false
                    if (currentSession != null) {
                        deleteTargetSession = currentSession
                    }
                }
            )

            // 1-2. 카이로소프트 감성 실시간 2D 오피스 타이쿤 회의실 (185.dp / [▲ 접기] 지원)
            OfficeStage(
                isRunning = state.isRunning,
                activeElement = state.activeElement,
                isCollapsed = state.isOfficeCollapsed,
                onToggleCollapse = { viewModel.toggleOfficeCollapsed() }
            )

            // 2. 진행 상태 배너 (4단계 토론 중일 때만 표시)
            if (state.isRunning) {
                RunningStatusBanner(
                    stepIndex = state.activeStepIndex,
                    activeElement = state.activeElement,
                    message = state.statusBannerText,
                    onStop = { viewModel.stopCurrentRun() }
                )
            }

            // 3. 카톡 스타일 대화 목록
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (state.rounds.isEmpty()) {
                    item(key = "welcome_card") {
                        WelcomeGuideCard(
                            hasApiKey = state.apiSettings.hasApiKey,
                            onSettingsClick = { viewModel.openSettingsDialog() },
                            onSampleClick = { sample ->
                                inputText = sample
                                viewModel.submitQuestion(sample)
                                inputText = ""
                            }
                        )
                    }
                } else {
                    items(items = state.rounds, key = { it.id }) { round ->
                        MeetingRoundSection(
                            round = round,
                            isGlobalRunning = state.isRunning,
                            onRetry = { el -> viewModel.retryFromElement(round.id, el) },
                            onEdit = { el -> viewModel.openEditModal(round.id, el) },
                            onCarbonReviewClick = { viewModel.openCarbonReviewCustomTab(context, round) },
                            onCopy = { el, txt ->
                                copyToClipboard(context, el.displayName, txt)
                                onShowToast("${el.displayName} 답변을 복사했습니다.")
                            },
                            onOpenExternal = { url ->
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                }.onFailure {
                                    onShowToast("링크를 열 수 없습니다.")
                                }
                            }
                        )
                    }
                }
            }

            // 4. 하단 메시지 입력창
            ChatInputBar(
                value = inputText,
                isRunning = state.isRunning,
                onValueChange = { inputText = it },
                onSend = {
                    val q = inputText.trim()
                    if (q.isNotEmpty()) {
                        viewModel.submitQuestion(q)
                        inputText = ""
                    } else {
                        onShowToast("질문을 먼저 입력해 주세요.")
                    }
                }
            )
        }
    }

    // 5. Gemini API 및 모델 매핑 설정 다이얼로그
    if (state.showSettingsDialog) {
        ApiSettingsDialog(
            initialSettings = state.apiSettings,
            isEncryptedStorage = state.isEncryptedKeyStorage,
            isTesting = state.isTestingApiKey,
            testResult = state.apiTestResult,
            testSuccess = state.apiTestSuccess,
            onOpenKeyGuide = { viewModel.openAiStudioKeyPage(context) },
            onTestConnection = { key, model -> viewModel.testApiConnection(key, model) },
            onClearKey = { viewModel.clearApiKey() },
            onDismiss = { viewModel.closeSettingsDialog() },
            onSave = { updated -> viewModel.saveApiSettings(updated) }
        )
    }

    // 6. 수동 편집/붙여넣기 다이얼로그
    val editTarget = state.editingTarget
    if (editTarget != null) {
        val (roundId, element) = editTarget
        val existingText = state.rounds
            .firstOrNull { it.id == roundId }
            ?.responses
            ?.get(element)
            ?.text
            .orEmpty()
        ManualEditDialog(
            element = element,
            initialText = existingText,
            onDismiss = { viewModel.closeEditModal() },
            onSave = { newText -> viewModel.saveManualAnswer(roundId, element, newText) }
        )
    }

    // 7. 개별 대화 삭제 확인 다이얼로그
    val targetSession = deleteTargetSession
    if (targetSession != null) {
        AlertDialog(
            onDismissRequest = { deleteTargetSession = null },
            containerColor = ChatColors.SurfaceCard,
            title = { Text("대화 삭제", color = ChatColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "\"${targetSession.title}\" 대화를 삭제할까요?\n삭제한 대화는 복구할 수 없습니다.",
                    color = ChatColors.TextSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteTargetSession = null
                        viewModel.deleteSession(targetSession.id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ChatColors.Danger)
                ) {
                    Text("삭제", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargetSession = null }) {
                    Text("취소", color = ChatColors.TextSecondary)
                }
            }
        )
    }
}

/**
 * 제미나이 스타일 좌측 슬라이드 서랍 (새 채팅 + 최근 대화 목록 + 개별 삭제)
 */
@Composable
private fun ChatHistoryDrawerContent(
    sessions: List<ChatSession>,
    currentSessionId: String?,
    onNewChat: () -> Unit,
    onSelectSession: (ChatSession) -> Unit,
    onDeleteRequest: (ChatSession) -> Unit,
    onCloseDrawer: () -> Unit
) {
    ModalDrawerSheet(
        drawerContainerColor = Color(0xFF131720),
        drawerContentColor = ChatColors.TextPrimary,
        modifier = Modifier
            .width(296.dp)
            .fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "4원소 AI 단톡방",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = ChatColors.TextPrimary
                    )
                    Text(
                        text = "H → He → Ne → C 동료 토론",
                        fontSize = 11.sp,
                        color = ChatColors.TextMuted
                    )
                }
                IconButton(onClick = onCloseDrawer, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "메뉴 닫기",
                        tint = ChatColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // 최상단 [+ 새 채팅] 버튼
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0x26FEE500),
                border = BorderStroke(1.dp, Color(0x66FEE500)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onNewChat() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        tint = ChatColors.MyBubble,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "새 채팅",
                        color = Color(0xFFFFF3A1),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "최근 대화 목록",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = ChatColors.TextMuted,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
            )

            if (sessions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "아직 저장된 대화가 없습니다.\n질문을 입력하면 이곳에 자동으로 추가됩니다.",
                        color = ChatColors.TextMuted,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(items = sessions, key = { it.id }) { session ->
                        val selected = session.id == currentSessionId
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) Color(0xFF232B3A) else Color.Transparent,
                            border = if (selected) BorderStroke(1.dp, Color(0x444DABF7)) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectSession(session) }
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ChatBubbleOutline,
                                    contentDescription = null,
                                    tint = if (selected) ChatColors.Hydrogen else ChatColors.TextMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = session.title,
                                        color = if (selected) ChatColors.TextPrimary else Color(0xFFCED4DA),
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${formatSessionDate(session.updatedAt)} · 질문 ${session.rounds.size}개",
                                        color = ChatColors.TextMuted,
                                        fontSize = 10.sp,
                                        maxLines = 1
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteRequest(session) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "대화 삭제",
                                        tint = ChatColors.TextMuted,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = ChatColors.BorderSubtle, thickness = 1.dp)
            Text(
                text = "대화 내역은 앱 내부에 자동 저장됩니다.",
                color = ChatColors.TextMuted,
                fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
            )
        }
    }
}

private fun formatSessionDate(timestamp: Long): String {
    return runCatching {
        SimpleDateFormat("M월 d일 a h:mm", Locale.KOREAN).format(Date(timestamp))
    }.getOrDefault("")
}

@Composable
private fun ChatHeaderBar(
    subtitle: String,
    hasApiKey: Boolean,
    autoOpenCarbonTab: Boolean,
    canDeleteCurrent: Boolean,
    menuExpanded: Boolean,
    onMenuToggle: (Boolean) -> Unit,
    onOpenDrawer: () -> Unit,
    onToggleAutoOpenCarbon: () -> Unit,
    onSettingsClick: () -> Unit,
    onNewChatClick: () -> Unit,
    onCopyAll: () -> Unit,
    onDeleteCurrentRequest: () -> Unit
) {
    Surface(
        color = ChatColors.ChromeBackground,
        tonalElevation = 0.dp
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onOpenDrawer,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Menu,
                        contentDescription = "대화목록 열기",
                        tint = ChatColors.TextPrimary,
                        modifier = Modifier.size(21.dp)
                    )
                }

                Spacer(modifier = Modifier.width(2.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "4원소 AI 단톡방",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = ChatColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        fontSize = 10.sp,
                        color = ChatColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                // [⚡] 마지막에 진짜 삼브 카본 자동 열기 빠른 토글 칩
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = if (autoOpenCarbonTab) Color(0x28E6C17A) else Color(0x14FFFFFF),
                    border = BorderStroke(
                        1.dp,
                        if (autoOpenCarbonTab) ChatColors.Carbon.copy(alpha = 0.85f) else ChatColors.BorderSubtle
                    ),
                    modifier = Modifier.clickable { onToggleAutoOpenCarbon() }
                ) {
                    Text(
                        text = if (autoOpenCarbonTab) "⚡ON" else "⚡OFF",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (autoOpenCarbonTab) ChatColors.CarbonSoftGold else ChatColors.TextMuted,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp)
                    )
                }

                Spacer(modifier = Modifier.width(2.dp))

                // 상단 ⚙️ API 키·모델 설정 버튼 (등록 여부에 따라 초록/노란 상태 점 표시)
                Box {
                    IconButton(
                        onClick = onSettingsClick,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = "API 및 모델 설정",
                            tint = if (hasApiKey) ChatColors.TextPrimary else ChatColors.Helium,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = (-6).dp, y = 7.dp)
                            .size(6.5.dp)
                            .clip(CircleShape)
                            .background(if (hasApiKey) ChatColors.Neon else ChatColors.Helium)
                    )
                }

                Spacer(modifier = Modifier.width(2.dp))

                // 우측 [+ 새 채팅] 빠른 버튼
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0x22FEE500),
                    border = BorderStroke(1.dp, Color(0x66FEE500)),
                    modifier = Modifier.clickable { onNewChatClick() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "새 채팅",
                            tint = ChatColors.MyBubble,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = "새 채팅",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFFF3A1)
                        )
                    }
                }

                Box {
                    IconButton(
                        onClick = { onMenuToggle(true) },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "더보기 메뉴",
                            tint = ChatColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { onMenuToggle(false) },
                        modifier = Modifier.background(ChatColors.SurfaceCard)
                    ) {
                        DropdownMenuItem(
                            text = { Text("API 및 모델 설정", color = ChatColors.TextPrimary, fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Filled.Settings, null, tint = ChatColors.Hydrogen) },
                            onClick = {
                                onMenuToggle(false)
                                onSettingsClick()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("현재 대화 복사", color = ChatColors.TextPrimary, fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Filled.ContentCopy, null, tint = ChatColors.Helium) },
                            onClick = onCopyAll
                        )
                        if (canDeleteCurrent) {
                            DropdownMenuItem(
                                text = { Text("현재 대화 삭제", color = ChatColors.Danger, fontSize = 13.sp) },
                                leadingIcon = { Icon(Icons.Filled.DeleteOutline, null, tint = ChatColors.Danger) },
                                onClick = onDeleteCurrentRequest
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = ChatColors.BorderSubtle, thickness = 1.dp)
        }
    }
}

@Composable
private fun RunningStatusBanner(
    stepIndex: Int,
    activeElement: AiElement?,
    message: String,
    onStop: () -> Unit
) {
    val accent = activeElement?.let { Color(it.accentHex) } ?: ChatColors.Hydrogen
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF19202B))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = message.ifBlank { "4단계 동료 토론 진행 중…" },
                color = ChatColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Surface(
                shape = RoundedCornerShape(7.dp),
                color = Color(0x33FF6B6B),
                modifier = Modifier.clickable { onStop() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Stop, null, tint = Color(0xFFFFA8A8), modifier = Modifier.size(12.dp))
                    Spacer(modifier = Modifier.width(2.dp))
                    Text("중지", color = Color(0xFFFFA8A8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        LinearProgressIndicator(
            progress = { (stepIndex.coerceIn(0, 4)) / 4f },
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp),
            color = accent,
            trackColor = Color(0xFF232A36)
        )
    }
}

@Composable
private fun WelcomeGuideCard(
    hasApiKey: Boolean,
    onSettingsClick: () -> Unit,
    onSampleClick: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ChatColors.SurfaceCard,
        border = BorderStroke(1.dp, ChatColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "4원소 AI 동료 토론방에 오신 걸 환영합니다",
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = ChatColors.TextPrimary
            )
            Text(
                text = "질문 1개를 올리면 4명의 도트 팀원이 진짜 단톡방처럼 반박·팩트체크·정리하고, ⚡ 설정이 켜져 있으면 끝나자마자 진짜 삼브 웹 카본 실시간 검색 팝업을 자동으로 열어 줍니다.",
                fontSize = 13.sp,
                lineHeight = 20.sp,
                color = ChatColors.TextSecondary
            )

            // 4원소 역할 요약 카드 (2D 도트 얼굴 아바타 통일)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AiElement.ALL_ORDERED.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { el ->
                            Surface(
                                shape = RoundedCornerShape(11.dp),
                                color = Color(0xFF171C24),
                                border = BorderStroke(1.dp, if (el == AiElement.CARBON) ChatColors.Carbon.copy(alpha = 0.45f) else ChatColors.BorderSubtle),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    PixelFaceAvatar(
                                        element = el,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = el.displayName.substringBefore(" ·"),
                                            color = ChatColors.TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                        Text(
                                            text = el.roleTitle,
                                            color = ChatColors.TextMuted,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (!hasApiKey) {
                Surface(
                    shape = RoundedCornerShape(11.dp),
                    color = Color(0x1FFFD43B),
                    border = BorderStroke(1.dp, Color(0x44FFD43B)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSettingsClick() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Key,
                            contentDescription = null,
                            tint = ChatColors.Helium,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "먼저 우측 상단 ⚙️ 설정에서 Google AI Studio 무료 티어 API 키를 1회 등록해 주세요. (터치 시 열기)",
                            color = Color(0xFFFFE899),
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            }

            Text(
                text = "바로 테스트할 예시 질문",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = ChatColors.TextMuted
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SAMPLE_QUESTIONS.forEach { q ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF1A202B),
                        border = BorderStroke(1.dp, ChatColors.BorderStrong),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSampleClick(q) }
                    ) {
                        Text(
                            text = q,
                            color = ChatColors.TextPrimary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MeetingRoundSection(
    round: MeetingRound,
    isGlobalRunning: Boolean,
    onRetry: (AiElement) -> Unit,
    onEdit: (AiElement) -> Unit,
    onCarbonReviewClick: () -> Unit,
    onCopy: (AiElement, String) -> Unit,
    onOpenExternal: (String) -> Unit
) {
    val hasAnyPanelAnswer = AiElement.PANEL_MEMBERS.any { !round.responses[it]?.text.isNullOrBlank() }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0x55000000)
            ) {
                Text(
                    text = "4원소 동료 토론 시작 · ${round.createdAt}",
                    color = Color(0xFFCED4DA),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
        }

        // 내 노란 말풍선
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.Bottom
        ) {
            Text(
                text = round.createdAt,
                color = ChatColors.TextMuted,
                fontSize = 10.sp,
                modifier = Modifier.padding(end = 6.dp, bottom = 2.dp)
            )
            Surface(
                shape = RoundedCornerShape(topStart = 15.dp, topEnd = 3.dp, bottomStart = 15.dp, bottomEnd = 15.dp),
                color = ChatColors.MyBubble,
                modifier = Modifier.widthIn(max = 285.dp)
            ) {
                Text(
                    text = round.question,
                    color = ChatColors.TextOnYellow,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp)
                )
            }
        }

        // 4원소 말풍선 (Hydrogen → Helium → Neon → Carbon)
        AiElement.ALL_ORDERED.forEach { element ->
            val res = round.responses[element] ?: AgentResponse()
            val showCarbonReview = element == AiElement.CARBON &&
                (res.status == ResponseStatus.COMPLETED ||
                    res.status == ResponseStatus.FAILED ||
                    res.status == ResponseStatus.SKIPPED ||
                    hasAnyPanelAnswer)
            AiBubbleRow(
                element = element,
                response = res,
                isGlobalRunning = isGlobalRunning,
                showCarbonReviewButton = showCarbonReview,
                onCarbonReviewClick = onCarbonReviewClick,
                onRetry = { onRetry(element) },
                onEdit = { onEdit(element) },
                onCopy = { onCopy(element, res.text) },
                onOpenExternal = onOpenExternal
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiBubbleRow(
    element: AiElement,
    response: AgentResponse,
    isGlobalRunning: Boolean,
    showCarbonReviewButton: Boolean,
    onCarbonReviewClick: () -> Unit,
    onRetry: () -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onOpenExternal: (String) -> Unit
) {
    val isCarbon = element == AiElement.CARBON
    val accent = Color(element.accentHex)
    val bubbleColor = if (isCarbon) ChatColors.CarbonBubble else ChatColors.AiBubble
    val borderStroke = when {
        isCarbon && response.status == ResponseStatus.COMPLETED ->
            BorderStroke(1.5.dp, ChatColors.Carbon)
        isCarbon ->
            BorderStroke(1.dp, ChatColors.Carbon.copy(alpha = 0.65f))
        else ->
            BorderStroke(1.dp, ChatColors.BorderSubtle)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        // 알파벳 원형 대신 2D 도트 얼굴 아바타 (H 파란 머리 / He 노란 후드 / Ne 민트 안경 / C 골드 왕관 팀장)
        PixelFaceAvatar(
            element = element,
            modifier = Modifier.size(38.dp)
        )

        Spacer(modifier = Modifier.width(8.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(bottom = 4.dp)
            ) {
                Text(
                    text = element.displayName,
                    color = if (isCarbon) ChatColors.Carbon else Color(0xFFDEE2E6),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isCarbon) Color(0x1EE6C17A) else Color(0x14FFFFFF)
                ) {
                    Text(
                        text = response.modelUsed.ifBlank { element.paramBadge },
                        color = if (isCarbon) ChatColors.CarbonSoftGold else ChatColors.TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                }
                StatusBadgeChip(status = response.status, isCarbon = isCarbon)
            }

            Row(verticalAlignment = Alignment.Bottom) {
                Surface(
                    shape = RoundedCornerShape(topStart = 3.dp, topEnd = 15.dp, bottomStart = 15.dp, bottomEnd = 15.dp),
                    color = bubbleColor,
                    border = borderStroke,
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (isCarbon) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0x1FE6C17A),
                                border = BorderStroke(1.dp, ChatColors.Carbon.copy(alpha = 0.6f))
                            ) {
                                Text(
                                    text = "👑 Carbon 팀장 최종 판결",
                                    color = ChatColors.Carbon,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        }

                        when (response.status) {
                            ResponseStatus.PENDING -> {
                                Text(
                                    text = "앞선 동료 발언을 받은 뒤 [${element.roleTitle}] 차례가 이어집니다…",
                                    color = ChatColors.TextMuted,
                                    fontSize = 13.sp
                                )
                            }
                            ResponseStatus.LOADING, ResponseStatus.STREAMING -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TypingDotsIndicator(color = accent)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = when (element) {
                                            AiElement.HYDROGEN -> "핵심 후보 빠르게 정리하는 중…"
                                            AiElement.HELIUM -> "하이드로젠 말에 가성비 태클 거는 중…"
                                            AiElement.NEON -> "둘 다 스톱! 팩트 체크하는 중…"
                                            AiElement.CARBON -> "팀장 최종 결론 정리하는 중…"
                                        },
                                        color = ChatColors.TextSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            ResponseStatus.COMPLETED -> {
                                val boldPrimary = if (isCarbon) ChatColors.CarbonSoftGold else Color(0xFFFFF3BF)
                                val boldSecondary = if (isCarbon) ChatColors.CarbonMint else Color(0xFFFFF3BF)
                                val paragraphs = splitIntoParagraphs(response.text)
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    paragraphs.forEach { paragraph ->
                                        Text(
                                            text = buildBubbleAnnotatedString(
                                                paragraph = paragraph,
                                                accentColor = accent,
                                                boldColor = boldPrimary,
                                                secondaryBoldColor = boldSecondary
                                            ),
                                            color = ChatColors.TextPrimary,
                                            fontSize = 14.5.sp,
                                            lineHeight = 24.sp,
                                            letterSpacing = 0.1.sp
                                        )
                                    }
                                }
                                if (response.sources.isNotEmpty()) {
                                    SourceLinksRow(
                                        sources = response.sources,
                                        onOpenExternal = onOpenExternal
                                    )
                                }
                            }
                            ResponseStatus.FAILED, ResponseStatus.SKIPPED -> {
                                Text(
                                    text = response.errorHint.ifBlank { "응답을 받아오지 못했습니다. 잠시 후 재시도해 주세요." },
                                    color = Color(0xFFFFC9C9),
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp
                                )
                            }
                        }

                        // 4단계 팀장 카드 하단 '[👑 삼브 웹 카본(실시간 검색)으로 최종 검수]' 원터치 인앱 팝업 버튼
                        if (showCarbonReviewButton) {
                            Surface(
                                shape = RoundedCornerShape(11.dp),
                                color = Color(0x22E6C17A),
                                border = BorderStroke(1.dp, ChatColors.Carbon),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onCarbonReviewClick() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = "👑 삼브 웹 카본(실시간 검색)으로 최종 검수",
                                        color = ChatColors.CarbonSoftGold,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (response.status != ResponseStatus.PENDING &&
                            response.status != ResponseStatus.LOADING &&
                            response.status != ResponseStatus.STREAMING
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val needsRetry = response.status == ResponseStatus.FAILED ||
                                    response.status == ResponseStatus.SKIPPED
                                if (needsRetry) {
                                    MiniActionChip(
                                        label = "여기서부터 재시도",
                                        icon = Icons.Filled.Refresh,
                                        enabled = !isGlobalRunning,
                                        highlight = true,
                                        onClick = onRetry
                                    )
                                }
                                if (response.text.isNotBlank()) {
                                    MiniActionChip("복사", Icons.Filled.ContentCopy, onCopy)
                                }
                                if (!needsRetry) {
                                    MiniActionChip(
                                        label = "이 단계부터 재실행",
                                        icon = Icons.Filled.Refresh,
                                        enabled = !isGlobalRunning,
                                        onClick = onRetry
                                    )
                                }
                                MiniActionChip("수동 입력", Icons.Filled.Edit, onClick = onEdit)
                            }
                        }
                    }
                }

                if (response.savedAt.isNotBlank()) {
                    Text(
                        text = response.savedAt,
                        color = ChatColors.TextMuted,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(start = 6.dp, bottom = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBadgeChip(status: ResponseStatus, isCarbon: Boolean) {
    val (label, bg, fg) = when (status) {
        ResponseStatus.PENDING -> Triple("대기", Color(0x14FFFFFF), ChatColors.TextMuted)
        ResponseStatus.LOADING -> if (isCarbon) {
            Triple("정리중", Color(0x24E6C17A), ChatColors.CarbonSoftGold)
        } else {
            Triple("토론중", Color(0x284DABF7), Color(0xFF74C0FC))
        }
        ResponseStatus.STREAMING -> Triple("수신중", Color(0x28FFD43B), Color(0xFFFFE066))
        ResponseStatus.COMPLETED -> if (isCarbon) {
            Triple("최종 판결", Color(0x28E6C17A), ChatColors.CarbonSoftGold)
        } else {
            Triple("완료", Color(0x2869DB7C), Color(0xFF8CE99A))
        }
        ResponseStatus.FAILED -> Triple("확인 필요", Color(0x33E07A7A), Color(0xFFFFC9C9))
        ResponseStatus.SKIPPED -> Triple("중단됨", Color(0x1FFFFFFF), ChatColors.TextSecondary)
    }

    Surface(shape = RoundedCornerShape(999.dp), color = bg) {
        Text(
            text = label,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceLinksRow(
    sources: List<SourceLink>,
    onOpenExternal: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider(color = Color(0x22FFFFFF))
        Text(
            text = "참고 출처",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = ChatColors.TextMuted
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            sources.forEach { src ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0x1A74C0FC),
                    modifier = Modifier.clickable { onOpenExternal(src.url) }
                ) {
                    Text(
                        text = src.title,
                        color = Color(0xFF74C0FC),
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    enabled: Boolean = true,
    highlight: Boolean = false
) {
    val bg = if (highlight) Color(0x33FEE500) else Color(0x14FFFFFF)
    val fg = if (highlight) Color(0xFFFFE866) else ChatColors.TextSecondary
    val borderColor = if (highlight) Color(0x88FEE500) else ChatColors.BorderSubtle
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled) { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(12.dp))
            Spacer(modifier = Modifier.width(3.dp))
            Text(label, color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun TypingDotsIndicator(color: Color) {
    val transition = rememberInfiniteTransition(label = "typing_dots")
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(0, 180, 360).forEach { delayMs ->
            val alpha by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 650, delayMillis = delayMs),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "dot_alpha_$delayMs"
            )
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .alpha(alpha)
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

@Composable
private fun ChatInputBar(
    value: String,
    isRunning: Boolean,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit
) {
    Surface(
        color = ChatColors.ChromeBackground,
        tonalElevation = 0.dp
    ) {
        Column {
            HorizontalDivider(color = ChatColors.BorderSubtle, thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                OutlinedTextField(
                    value = value,
                    onValueChange = onValueChange,
                    placeholder = {
                        Text(
                            text = if (isRunning) "동료 토론 진행 중… (완료 후 질문 가능)" else "질문 입력 (예: 오창 양청리 삼겹살집)",
                            fontSize = 13.sp,
                            color = ChatColors.TextMuted
                        )
                    },
                    maxLines = 4,
                    shape = RoundedCornerShape(20.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color(0xFF212733),
                        unfocusedContainerColor = Color(0xFF212733),
                        focusedBorderColor = Color(0x99FEE500),
                        unfocusedBorderColor = ChatColors.BorderStrong,
                        focusedTextColor = ChatColors.TextPrimary,
                        unfocusedTextColor = ChatColors.TextPrimary,
                        cursorColor = ChatColors.MyBubble
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (!isRunning) onSend() }),
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onSend,
                    enabled = !isRunning && value.isNotBlank(),
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ChatColors.MyBubble,
                        contentColor = ChatColors.TextOnYellow,
                        disabledContainerColor = Color(0xFF343B48),
                        disabledContentColor = ChatColors.TextMuted
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    modifier = Modifier.height(50.dp)
                ) {
                    Text("전송", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun ManualEditDialog(
    element: AiElement,
    initialText: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var draft by remember(initialText) { mutableStateOf(initialText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ChatColors.SurfaceCard,
        title = {
            Text(
                text = "${element.displayName} 수동 입력",
                color = ChatColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "필요할 때 직접 발언 내용을 편집하거나 붙여넣을 수 있습니다.",
                    color = ChatColors.TextSecondary,
                    fontSize = 12.sp
                )
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("여기에 답변 내용을 입력하세요…", color = ChatColors.TextMuted) },
                    minLines = 5,
                    maxLines = 12,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color(0xFF141922),
                        unfocusedContainerColor = Color(0xFF141922),
                        focusedBorderColor = Color(element.accentHex),
                        unfocusedBorderColor = ChatColors.BorderStrong,
                        focusedTextColor = ChatColors.TextPrimary,
                        unfocusedTextColor = ChatColors.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(draft) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ChatColors.MyBubble,
                    contentColor = ChatColors.TextOnYellow
                )
            ) {
                Text("저장", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("취소", color = ChatColors.TextSecondary)
            }
        }
    )
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
