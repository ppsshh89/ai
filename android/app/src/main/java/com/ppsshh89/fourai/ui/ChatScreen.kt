package com.ppsshh89.fourai.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ppsshh89.fourai.data.AgentResponse
import com.ppsshh89.fourai.data.AiElement
import com.ppsshh89.fourai.data.MeetingRound
import com.ppsshh89.fourai.data.ResponseStatus
import com.ppsshh89.fourai.data.SAMPLE_QUESTIONS
import com.ppsshh89.fourai.data.SourceLink
import com.ppsshh89.fourai.ui.theme.ChatColors

/**
 * 4원소 AI 단톡방 메인 Compose 화면
 */
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onShowToast: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val currentUrl by viewModel.webExtractor.currentUrl.collectAsState()
    val pageProgress by viewModel.webExtractor.pageProgress.collectAsState()
    val context = LocalContext.current

    var inputText by remember { mutableStateOf("") }
    var menuExpanded by remember { mutableStateOf(false) }
    var confirmClearDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    // 새 라운드나 응답 갱신 시 가장 아래로 부드럽게 스크롤
    LaunchedEffect(state.rounds.size, state.isRunning, state.activeStepIndex) {
        if (state.rounds.isNotEmpty()) {
            listState.animateScrollToItem(state.rounds.size - 1)
        }
    }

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
        // 1. 상단 헤더 바
        ChatHeaderBar(
            hasGoogleCookie = state.hasGoogleCookie,
            menuExpanded = menuExpanded,
            onMenuToggle = { menuExpanded = it },
            onLoginClick = { viewModel.openLoginSessionSheet() },
            onWebViewClick = { viewModel.openWebViewInspector() },
            onBackupSave = {
                menuExpanded = false
                viewModel.triggerManualBackup()
            },
            onBackupRestore = {
                menuExpanded = false
                viewModel.restoreFromAutoBackup()
            },
            onCopyAll = {
                menuExpanded = false
                val transcript = viewModel.buildFullTranscriptText()
                if (transcript.isBlank()) {
                    onShowToast("복사할 대화가 없습니다.")
                } else {
                    copyToClipboard(context, "4원소 AI 단톡방 대화", transcript)
                    onShowToast("전체 대화 내용을 복사했습니다.")
                }
            },
            onClearRequest = {
                menuExpanded = false
                confirmClearDialog = true
            }
        )

        // 2. 진행 상태 배너 (순차 호출 중일 때만 노출)
        if (state.isRunning) {
            RunningStatusBanner(
                stepIndex = state.activeStepIndex,
                activeElement = state.activeElement,
                message = state.statusBannerText,
                onStop = { viewModel.stopCurrentRun() },
                onInspect = { viewModel.openWebViewInspector("진행 중 내장 WebView 화면") }
            )
        } else {
            // 조용한 백업 상태 안내 줄
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF151921))
                    .padding(horizontal = 14.dp, vertical = 5.dp)
            ) {
                Text(
                    text = state.lastBackupMessage,
                    fontSize = 11.sp,
                    color = ChatColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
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
                        hasGoogleCookie = state.hasGoogleCookie,
                        onLoginClick = { viewModel.openLoginSessionSheet() },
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
                        onOpenWebView = { el, url ->
                            viewModel.openWebViewInspector(
                                title = "${el.displayName} 원본 검색",
                                urlToLoad = url.ifBlank { null }
                            )
                        },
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

    // 5. 내장 WebView 모달 (구글 로그인/세션 확인, 캡차 직접 해결, 실시간 화면 확인)
    if (state.showWebViewSheet) {
        val latestRound = state.rounds.lastOrNull()
        val captureTarget = state.authPrompt?.element ?: state.activeElement ?: AiElement.HYDROGEN
        WebViewModalDialog(
            title = state.webViewSheetTitle,
            currentUrl = currentUrl,
            progress = pageProgress,
            authPrompt = state.authPrompt,
            webView = viewModel.webExtractor.webView,
            canCaptureToBubble = latestRound != null,
            captureLabel = "${captureTarget.shortSymbol} 말풍선에 담기",
            onReload = { viewModel.reloadWebView() },
            onCapture = {
                if (latestRound != null) {
                    viewModel.captureCurrentWebViewToElement(latestRound.id, captureTarget)
                }
            },
            onResumeOrDone = { viewModel.closeWebViewSheet(resumeAfterAuth = true) },
            onSkipOrClose = { viewModel.closeWebViewSheet(resumeAfterAuth = false) }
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

    // 7. 대화 비우기 확인 다이얼로그
    if (confirmClearDialog) {
        AlertDialog(
            onDismissRequest = { confirmClearDialog = false },
            containerColor = ChatColors.SurfaceCard,
            title = { Text("대화 비우기", color = ChatColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "현재 저장된 모든 대화 내역을 비울까요?\n(필요하면 먼저 메뉴에서 백업 JSON 저장을 실행하세요.)",
                    color = ChatColors.TextSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearDialog = false
                        viewModel.clearAllChats()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ChatColors.Carbon)
                ) {
                    Text("비우기", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearDialog = false }) {
                    Text("취소", color = ChatColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun ChatHeaderBar(
    hasGoogleCookie: Boolean,
    menuExpanded: Boolean,
    onMenuToggle: (Boolean) -> Unit,
    onLoginClick: () -> Unit,
    onWebViewClick: () -> Unit,
    onBackupSave: () -> Unit,
    onBackupRestore: () -> Unit,
    onCopyAll: () -> Unit,
    onClearRequest: () -> Unit
) {
    Surface(
        color = ChatColors.ChromeBackground,
        tonalElevation = 0.dp
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "4원소 AI 단톡방",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = ChatColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "5",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = ChatColors.TextMuted
                        )
                    }
                    Text(
                        text = "API 키 없음 · 삼성 브라우저 AI 모드 연동",
                        fontSize = 11.sp,
                        color = ChatColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // [구글 로그인] 버튼 + 로그인 배지 (SID 또는 SSID 쿠키가 실제로 확인될 때만 초록색)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFF212733),
                    border = BorderStroke(
                        1.dp,
                        if (hasGoogleCookie) Color(0x6669DB7C) else Color(0x66FFD43B)
                    ),
                    modifier = Modifier.clickable { onLoginClick() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (hasGoogleCookie) "● 로그인됨" else "● 구글 로그인",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (hasGoogleCookie) ChatColors.Neon else ChatColors.Helium
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                // 내장 WebView 실시간 열기
                IconButton(
                    onClick = onWebViewClick,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Language,
                        contentDescription = "내장 웹뷰 보기",
                        tint = ChatColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // 백업 및 관리 메뉴
                Box {
                    IconButton(
                        onClick = { onMenuToggle(true) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "더보기 메뉴",
                            tint = ChatColors.TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { onMenuToggle(false) },
                        modifier = Modifier.background(ChatColors.SurfaceCard)
                    ) {
                        DropdownMenuItem(
                            text = { Text("자동백업 지금 저장 (Documents)", color = ChatColors.TextPrimary, fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Filled.Save, null, tint = ChatColors.Hydrogen) },
                            onClick = onBackupSave
                        )
                        DropdownMenuItem(
                            text = { Text("백업 JSON 복원", color = ChatColors.TextPrimary, fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Filled.Restore, null, tint = ChatColors.Neon) },
                            onClick = onBackupRestore
                        )
                        DropdownMenuItem(
                            text = { Text("전체 대화 복사", color = ChatColors.TextPrimary, fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Filled.ContentCopy, null, tint = ChatColors.Helium) },
                            onClick = onCopyAll
                        )
                        DropdownMenuItem(
                            text = { Text("대화 비우기", color = ChatColors.Carbon, fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Filled.DeleteOutline, null, tint = ChatColors.Carbon) },
                            onClick = onClearRequest
                        )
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
    onStop: () -> Unit,
    onInspect: () -> Unit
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
                text = message.ifBlank { "순차 호출 진행 중…" },
                color = ChatColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "보기",
                color = ChatColors.Hydrogen,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onInspect() }
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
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
    hasGoogleCookie: Boolean,
    onLoginClick: () -> Unit,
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
                text = "4원소 AI 원탁회의에 오신 걸 환영합니다",
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = ChatColors.TextPrimary
            )
            Text(
                text = "질문 1개를 입력하면 1/4 Hydrogen(초안) → 2/4 Helium(보완) → 3/4 Neon(팩트체크) 순서로 앞 모델의 답변을 읽고 발전시키며, 마지막 4/4 Carbon 의장이 전체 토론을 종합해 최종 결론을 내립니다.",
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = ChatColors.TextSecondary
            )

            // 4원소 역할 요약 카드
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
                                border = BorderStroke(1.dp, ChatColors.BorderSubtle),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(Color(el.accentHex)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = el.shortSymbol,
                                            color = Color(0xFF12161D),
                                            fontWeight = FontWeight.Black,
                                            fontSize = 12.sp
                                        )
                                    }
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

            if (!hasGoogleCookie) {
                Surface(
                    shape = RoundedCornerShape(11.dp),
                    color = Color(0x1FFFD43B),
                    border = BorderStroke(1.dp, Color(0x44FFD43B)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onLoginClick() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.VerifiedUser,
                            contentDescription = null,
                            tint = ChatColors.Helium,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "먼저 상단 [구글 로그인]을 1회 진행하면 AI 모드 응답이 훨씬 안정적입니다.",
                            color = Color(0xFFFFE899),
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            }

            // 예시 질문 칩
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
    onOpenWebView: (AiElement, String) -> Unit,
    onCopy: (AiElement, String) -> Unit,
    onOpenExternal: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 시스템 날짜/라운드 구분 알약
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0x55000000)
            ) {
                Text(
                    text = "4원소 원탁회의 시작 · ${round.createdAt}",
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
            AiBubbleRow(
                element = element,
                response = res,
                isGlobalRunning = isGlobalRunning,
                onRetry = { onRetry(element) },
                onEdit = { onEdit(element) },
                onOpenWebView = { onOpenWebView(element, res.sourceUrl) },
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
    onRetry: () -> Unit,
    onEdit: () -> Unit,
    onOpenWebView: () -> Unit,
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
            BorderStroke(1.dp, Color(0x88FF6B6B))
        else ->
            BorderStroke(1.dp, ChatColors.BorderSubtle)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        // 아바타
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(accent),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = element.shortSymbol,
                color = Color(0xFF12161D),
                fontWeight = FontWeight.Black,
                fontSize = 13.sp
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Column(modifier = Modifier.weight(1f)) {
            // 이름 + 파라미터 배지 + 상태 태그
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(bottom = 4.dp)
            ) {
                Text(
                    text = element.displayName,
                    color = Color(0xFFDEE2E6),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0x14FFFFFF)
                ) {
                    Text(
                        text = element.paramBadge,
                        color = ChatColors.TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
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
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isCarbon) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.WorkspacePremium,
                                    contentDescription = null,
                                    tint = Color(0xFFFFA8A8),
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (response.status == ResponseStatus.COMPLETED) {
                                        "Carbon 의장 최종 판결"
                                    } else {
                                        "Carbon 의장 최종 판결실 (3개 의견 종합)"
                                    },
                                    color = Color(0xFFFFA8A8),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }

                        when (response.status) {
                            ResponseStatus.PENDING -> {
                                Text(
                                    text = "앞 단계 답변을 받은 뒤 이어서 [${element.roleTitle}] 단계를 진행합니다…",
                                    color = ChatColors.TextMuted,
                                    fontSize = 13.sp
                                )
                            }
                            ResponseStatus.LOADING, ResponseStatus.STREAMING -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TypingDotsIndicator(color = accent)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (response.status == ResponseStatus.STREAMING) {
                                            "AI 모드 답변 스트리밍 수신 중…"
                                        } else {
                                            "검색 페이지 불러오는 중…"
                                        },
                                        color = ChatColors.TextSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            ResponseStatus.COMPLETED -> {
                                Text(
                                    text = response.text,
                                    color = ChatColors.TextPrimary,
                                    fontSize = 14.sp,
                                    lineHeight = 21.sp
                                )
                                if (response.sources.isNotEmpty()) {
                                    SourceLinksRow(
                                        sources = response.sources,
                                        onOpenExternal = onOpenExternal
                                    )
                                }
                            }
                            ResponseStatus.FAILED, ResponseStatus.SKIPPED -> {
                                Text(
                                    text = response.errorHint.ifBlank { "응답을 자동으로 가져오지 못했습니다." },
                                    color = Color(0xFFFFC9C9),
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp
                                )
                            }
                        }

                        // 하단 유틸 액션 버튼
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
                                    // 실패한 단계부터 이어서 Carbon까지 릴레이 재실행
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
                                if (response.sourceUrl.isNotBlank()) {
                                    MiniActionChip("원문", Icons.Filled.Language, onClick = onOpenWebView)
                                }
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
        ResponseStatus.LOADING -> Triple("로딩", Color(0x284DABF7), Color(0xFF74C0FC))
        ResponseStatus.STREAMING -> Triple("수신중", Color(0x28FFD43B), Color(0xFFFFE066))
        ResponseStatus.COMPLETED -> if (isCarbon) {
            Triple("최종 판결", Color(0x33FF6B6B), Color(0xFFFFA8A8))
        } else {
            Triple("완료", Color(0x2869DB7C), Color(0xFF8CE99A))
        }
        ResponseStatus.FAILED -> Triple("확인 필요", Color(0x33FF6B6B), Color(0xFFFFA8A8))
        ResponseStatus.SKIPPED -> Triple("건너뜀", Color(0x1FFFFFFF), ChatColors.TextSecondary)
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
    highlight: Boolean = false // 실패 단계의 [여기서부터 재시도] 강조 표시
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
                            text = if (isRunning) "회의 진행 중… (완료 후 질문 가능)" else "질문 입력 (예: 오창 양청리 삼겹살집)",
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
private fun WebViewModalDialog(
    title: String,
    currentUrl: String,
    progress: Int,
    authPrompt: com.ppsshh89.fourai.data.AuthPromptState?,
    webView: android.webkit.WebView,
    canCaptureToBubble: Boolean,
    captureLabel: String,
    onReload: () -> Unit,
    onCapture: () -> Unit,
    onResumeOrDone: () -> Unit,
    onSkipOrClose: () -> Unit
) {
    Dialog(
        onDismissRequest = onSkipOrClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false
        )
    ) {
        // 전체 화면 WebView (구글 로그인 / 캡차 직접 해결 / 실시간 화면 확인)
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(0.dp),
            color = ChatColors.ChromeBackground
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 모달 상단 바
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            color = ChatColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = currentUrl.ifBlank { "로딩 준비 중…" },
                            color = ChatColors.TextMuted,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onReload) {
                        Icon(Icons.Filled.Refresh, contentDescription = "새로고침", tint = ChatColors.TextSecondary)
                    }
                    IconButton(onClick = onSkipOrClose) {
                        Icon(Icons.Filled.Close, contentDescription = "닫기", tint = ChatColors.TextSecondary)
                    }
                }

                if (progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = ChatColors.Hydrogen,
                        trackColor = Color(0xFF232A36)
                    )
                }

                // 캡차/로그인 직접 해결 안내 배너
                if (authPrompt != null) {
                    Surface(
                        color = Color(0x28FFD43B),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Security, null, tint = ChatColors.Helium, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = authPrompt.message,
                                color = Color(0xFFFFE899),
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }

                // 공유 내장 WebView
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color.White)
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = {
                            (webView.parent as? ViewGroup)?.removeView(webView)
                            webView
                        },
                        update = { view ->
                            // 별도 재로드 없이 현재 세션 화면 유지
                            view.requestLayout()
                        }
                    )
                }

                // 모달 하단 제어 바
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ChatColors.ChromeBackground)
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (authPrompt != null) {
                        OutlinedButton(
                            onClick = onSkipOrClose,
                            border = BorderStroke(1.dp, ChatColors.BorderStrong),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("건너뛰기", color = ChatColors.TextSecondary, fontSize = 12.sp)
                        }
                        Button(
                            onClick = onResumeOrDone,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ChatColors.MyBubble,
                                contentColor = ChatColors.TextOnYellow
                            ),
                            modifier = Modifier.weight(1.3f)
                        ) {
                            Text("확인 완료 · 계속 진행", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    } else {
                        if (canCaptureToBubble) {
                            OutlinedButton(
                                onClick = onCapture,
                                border = BorderStroke(1.dp, ChatColors.BorderStrong),
                                modifier = Modifier.weight(1.2f)
                            ) {
                                Text(
                                    text = captureLabel,
                                    color = ChatColors.Hydrogen,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Button(
                            onClick = onResumeOrDone,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ChatColors.MyBubble,
                                contentColor = ChatColors.TextOnYellow
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("세션 저장·닫기", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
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
                    text = "자동 추출이 아쉬울 때 웹 화면에서 복사한 답변을 직접 붙여넣을 수 있습니다.",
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
