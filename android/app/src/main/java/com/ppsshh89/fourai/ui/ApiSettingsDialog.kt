package com.ppsshh89.fourai.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ppsshh89.fourai.api.ApiSettings
import com.ppsshh89.fourai.api.ApiSettingsStore
import com.ppsshh89.fourai.ui.theme.ChatColors

/**
 * 상단 ⚙️ 설정 다이얼로그:
 * - Google AI Studio 무료 티어 API 키 입력/마스킹/연결 테스트/삭제
 * - 1~3단계 및 4단계 의장 모델명·폴백 모델명 직접 수정 지원
 */
@Composable
fun ApiSettingsDialog(
    initialSettings: ApiSettings,
    isEncryptedStorage: Boolean,
    isTesting: Boolean,
    testResult: String?,
    testSuccess: Boolean,
    onOpenKeyGuide: () -> Unit,
    onTestConnection: (apiKey: String, model: String) -> Unit,
    onClearKey: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (ApiSettings) -> Unit
) {
    var apiKey by remember(initialSettings) { mutableStateOf(initialSettings.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var panelModel by remember(initialSettings) { mutableStateOf(initialSettings.panelModel) }
    var panelFallback by remember(initialSettings) { mutableStateOf(initialSettings.panelFallbackModel) }
    var chairmanModel by remember(initialSettings) { mutableStateOf(initialSettings.chairmanModel) }
    var chairmanFallback by remember(initialSettings) { mutableStateOf(initialSettings.chairmanFallbackModel) }
    var autoOpenCarbonTab by remember(initialSettings) { mutableStateOf(initialSettings.autoOpenCarbonTab) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = Color(0xFF141922),
        unfocusedContainerColor = Color(0xFF141922),
        focusedBorderColor = ChatColors.Hydrogen,
        unfocusedBorderColor = ChatColors.BorderStrong,
        focusedTextColor = ChatColors.TextPrimary,
        unfocusedTextColor = ChatColors.TextPrimary,
        cursorColor = ChatColors.MyBubble
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = ChatColors.SurfaceCard,
            border = BorderStroke(1.dp, ChatColors.BorderStrong),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                // 헤더
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Key,
                        contentDescription = null,
                        tint = ChatColors.MyBubble,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Gemini API 및 모델 설정",
                            color = ChatColors.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (isEncryptedStorage) {
                                "API 키는 기기 암호화 저장소에만 보관됩니다."
                            } else {
                                "API 키는 기기 앱 내부 저장소에만 보관됩니다."
                            },
                            color = ChatColors.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "닫기",
                            tint = ChatColors.TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = ChatColors.BorderSubtle)
                Spacer(modifier = Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // API 키 입력
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Google AI Studio 무료 API 키",
                            color = ChatColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = ApiSettingsStore.maskApiKey(initialSettings.apiKey),
                            color = if (initialSettings.hasApiKey) ChatColors.Neon else ChatColors.Helium,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        placeholder = { Text("AIza... 키를 붙여넣으세요", color = ChatColors.TextMuted, fontSize = 12.sp) },
                        singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(
                                    imageVector = if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (showKey) "키 숨기기" else "키 보기",
                                    tint = ChatColors.TextSecondary
                                )
                            }
                        },
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0x1A4DABF7),
                            border = BorderStroke(1.dp, Color(0x444DABF7)),
                            modifier = Modifier.clickable { onOpenKeyGuide() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.OpenInBrowser,
                                    contentDescription = null,
                                    tint = ChatColors.Hydrogen,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "AI Studio 무료 키 발급",
                                    color = ChatColors.Hydrogen,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (initialSettings.hasApiKey) {
                            TextButton(onClick = {
                                apiKey = ""
                                onClearKey()
                            }) {
                                Text("저장 키 삭제", color = ChatColors.Danger, fontSize = 11.sp)
                            }
                        }
                    }

                    // 마지막에 진짜 삼브 카본 자동 열기 토글 (기본값 ON)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ChatColors.CarbonBubble,
                        border = BorderStroke(1.dp, ChatColors.Carbon.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "⚡ 마지막에 진짜 삼브 카본 자동 열기",
                                    color = ChatColors.CarbonSoftGold,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "4단계 요약 직후 실시간 검색 카본 팝업을 자동으로 띄웁니다.",
                                    color = ChatColors.TextMuted,
                                    fontSize = 10.sp,
                                    lineHeight = 14.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            androidx.compose.material3.Switch(
                                checked = autoOpenCarbonTab,
                                onCheckedChange = { autoOpenCarbonTab = it },
                                colors = androidx.compose.material3.SwitchDefaults.colors(
                                    checkedThumbColor = ChatColors.CarbonBubble,
                                    checkedTrackColor = ChatColors.Carbon,
                                    uncheckedThumbColor = ChatColors.TextSecondary,
                                    uncheckedTrackColor = Color(0xFF2B3240)
                                )
                            )
                        }
                    }

                    // 연결 테스트
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onTestConnection(apiKey, panelModel) },
                            enabled = !isTesting && apiKey.isNotBlank(),
                            border = BorderStroke(1.dp, ChatColors.BorderStrong)
                        ) {
                            if (isTesting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = ChatColors.MyBubble
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text("연결 테스트", color = ChatColors.TextPrimary, fontSize = 12.sp)
                        }
                    }

                    if (!testResult.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (testSuccess) Color(0x2269DB7C) else Color(0x22E07A7A),
                            border = BorderStroke(
                                1.dp,
                                if (testSuccess) Color(0x5569DB7C) else Color(0x55E07A7A)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = testResult,
                                color = if (testSuccess) Color(0xFFB2F2BB) else Color(0xFFFFC9C9),
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    HorizontalDivider(color = ChatColors.BorderSubtle)
                    Spacer(modifier = Modifier.height(4.dp))

                    // 모델 매핑 설정
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "무료 티어 모델 매핑 (직접 변경 가능)",
                            color = ChatColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Row(
                            modifier = Modifier
                                .clickable {
                                    panelModel = ApiSettings.DEFAULT_PANEL_MODEL
                                    panelFallback = ApiSettings.DEFAULT_PANEL_FALLBACK_MODEL
                                    chairmanModel = ApiSettings.DEFAULT_CHAIRMAN_MODEL
                                    chairmanFallback = ApiSettings.DEFAULT_CHAIRMAN_FALLBACK_MODEL
                                }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                tint = ChatColors.TextSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("기본값 복원", color = ChatColors.TextSecondary, fontSize = 11.sp)
                        }
                    }

                    OutlinedTextField(
                        value = panelModel,
                        onValueChange = { panelModel = it },
                        label = { Text("1~3단계 기본 모델 (H · He · Ne)", fontSize = 11.sp) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = panelFallback,
                        onValueChange = { panelFallback = it },
                        label = { Text("1~3단계 폴백 모델", fontSize = 11.sp) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = chairmanModel,
                        onValueChange = { chairmanModel = it },
                        label = { Text("4단계 팀장 기본 모델 (Carbon 대행)", fontSize = 11.sp) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = chairmanFallback,
                        onValueChange = { chairmanFallback = it },
                        label = { Text("4단계 팀장 폴백 모델 (고추론 프롬프트)", fontSize = 11.sp) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "※ 4단계 실패 시 자동으로 고추론 프롬프트로 폴백되며, 팀장 카드 하단 버튼으로 삼브 웹 카본 실시간 검색 검수를 언제든 다시 열 수 있습니다.",
                        color = ChatColors.TextMuted,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("취소", color = ChatColors.TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSave(
                                ApiSettings(
                                    apiKey = apiKey,
                                    panelModel = panelModel,
                                    panelFallbackModel = panelFallback,
                                    chairmanModel = chairmanModel,
                                    chairmanFallbackModel = chairmanFallback,
                                    autoOpenCarbonTab = autoOpenCarbonTab
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ChatColors.MyBubble,
                            contentColor = ChatColors.TextOnYellow
                        )
                    ) {
                        Text("저장", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}
