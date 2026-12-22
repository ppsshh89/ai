package com.ppsshh89.fourai.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ppsshh89.fourai.data.AiElement
import com.ppsshh89.fourai.ui.theme.ChatColors
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

// 논리 오피스 좌표계 (360 x 185)
private const val STAGE_W = 360f
private const val STAGE_H = 185f

/** 캐릭터별 발표 시 머리 위 픽셀 말풍선 텍스트 */
internal fun officeBubbleText(element: AiElement): String = when (element) {
    AiElement.HYDROGEN -> "내가 먼저 찾아볼게!"
    AiElement.HELIUM -> "잠깐, 그건 아쉽지!"
    AiElement.NEON -> "팩트 체크한다!"
    AiElement.CARBON -> "팀장 최종 정리!"
}

/** 캐릭터의 개인 책상 좌표 */
private fun deskSpot(element: AiElement): Offset = when (element) {
    AiElement.HYDROGEN -> Offset(82f, 92f)
    AiElement.HELIUM -> Offset(82f, 146f)
    AiElement.NEON -> Offset(278f, 92f)
    AiElement.CARBON -> Offset(278f, 146f)
}

/** 커피머신 앞 휴식 좌표 */
private val COFFEE_SPOT = Offset(44f, 74f)

/** 화이트보드 앞 발표 위치 */
private val PRESENTER_SPOT = Offset(180f, 68f)

/** 원탁 좌석 좌표 (발표자를 제외한 나머지 3명이 순서대로 착석) */
private val ROUNDTABLE_SEATS = listOf(
    Offset(132f, 120f),
    Offset(228f, 120f),
    Offset(180f, 152f)
)

/**
 * 한 프레임 이동 계산 (순수 함수 — 단위 테스트 검증 가능)
 */
internal fun moveToward(
    curX: Float,
    curY: Float,
    targetX: Float,
    targetY: Float,
    maxStep: Float
): Triple<Float, Float, Boolean> {
    val dx = targetX - curX
    val dy = targetY - curY
    val dist = hypot(dx, dy)
    if (dist <= maxStep || dist < 0.5f) {
        return Triple(targetX, targetY, true)
    }
    val ratio = maxStep / dist
    return Triple(curX + dx * ratio, curY + dy * ratio, false)
}

/** 실시간 4원소 캐릭터 이동·애니메이션 상태 */
private class OfficeActor(
    val element: AiElement,
    var x: Float,
    var y: Float,
    var targetX: Float = x,
    var targetY: Float = y,
    var walkPhase: Float = 0f,
    var idleTimer: Float = Random.nextFloat() * 2.5f + 1.0f,
    var idleMode: String = "💻", // "☕" 또는 "💻" 또는 ""
    var isMoving: Boolean = false
)

/**
 * 카이로소프트 도트 타이쿤 감성 실시간 2D 오피스 회의실 스테이지.
 * - 높이 185.dp, 우측 상단 [▲ 접기] 토글 지원
 * - 대기 중: 사무실 자유 배회 / 커피머신(☕) / 개인 책상(💻) 휴식
 * - 회의 중: 전원 중앙 원탁 집결, 현재 발언자만 화이트보드 앞으로 나와 팔 흔들며 발표 + 픽셀 말풍선
 */
@Composable
fun OfficeStage(
    isRunning: Boolean,
    activeElement: AiElement?,
    isCollapsed: Boolean,
    onToggleCollapse: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (isCollapsed) {
        Surface(
            color = Color(0xFF141A24),
            modifier = modifier.fillMaxWidth()
        ) {
            androidx.compose.foundation.layout.Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleCollapse() }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (isRunning) ChatColors.CarbonSoftGold else ChatColors.Neon)
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = if (isRunning && activeElement != null) {
                            "오피스 회의실 · ${activeElement.displayName.substringBefore(" ·")} 발표 중"
                        } else {
                            "오피스 회의실 · 팀원 대기 중"
                        },
                        color = ChatColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = Color(0x22FFFFFF),
                        border = BorderStroke(1.dp, ChatColors.BorderSubtle)
                    ) {
                        Text(
                            text = "▼ 열기",
                            color = ChatColors.TextPrimary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                HorizontalDivider(color = ChatColors.BorderSubtle, thickness = 1.dp)
            }
        }
        return
    }

    val actors = remember {
        AiElement.ALL_ORDERED.map { el ->
            val d = deskSpot(el)
            OfficeActor(element = el, x = d.x, y = d.y)
        }
    }
    var frameTick by remember { mutableFloatStateOf(0f) }
    val textMeasurer = rememberTextMeasurer()

    // 스테이지가 펼쳐져 있을 때만 가벼운 프레임 루프 실행
    LaunchedEffect(isRunning, activeElement) {
        var lastNs = 0L
        while (true) {
            withFrameNanos { nowNs ->
                if (lastNs == 0L) {
                    lastNs = nowNs
                    return@withFrameNanos
                }
                val dt = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNs = nowNs
                frameTick += dt

                // 회의 중이면 발표자 -> 화이트보드 앞, 나머지 -> 원탁 좌석으로 집결
                val speaker = activeElement ?: AiElement.HYDROGEN
                val listeners = AiElement.ALL_ORDERED.filter { it != speaker }

                actors.forEach { actor ->
                    if (isRunning) {
                        val dest = if (actor.element == speaker) {
                            PRESENTER_SPOT
                        } else {
                            val idx = listeners.indexOf(actor.element).coerceIn(0, ROUNDTABLE_SEATS.lastIndex)
                            ROUNDTABLE_SEATS[idx]
                        }
                        actor.targetX = dest.x
                        actor.targetY = dest.y
                        actor.idleMode = ""
                        val (nx, ny, arrived) = moveToward(
                            actor.x,
                            actor.y,
                            actor.targetX,
                            actor.targetY,
                            maxStep = 95f * dt
                        )
                        actor.x = nx
                        actor.y = ny
                        actor.isMoving = !arrived
                        if (!arrived) {
                            actor.walkPhase += dt * 15f
                        } else {
                            actor.walkPhase = 0f
                        }
                    } else {
                        // 대기 중: 커피머신, 자기 책상, 사무실 중앙 주변을 여유롭게 배회
                        actor.idleTimer -= dt
                        val (nx, ny, arrived) = moveToward(
                            actor.x,
                            actor.y,
                            actor.targetX,
                            actor.targetY,
                            maxStep = 40f * dt
                        )
                        actor.x = nx
                        actor.y = ny
                        actor.isMoving = !arrived
                        if (!arrived) {
                            actor.walkPhase += dt * 10f
                        } else {
                            actor.walkPhase = 0f
                            if (actor.idleTimer <= 0f) {
                                val roll = Random.nextFloat()
                                val nextSpot: Pair<Offset, String> = when {
                                    roll < 0.30f -> Offset(
                                        COFFEE_SPOT.x + Random.nextFloat() * 14f - 7f,
                                        COFFEE_SPOT.y + Random.nextFloat() * 10f - 5f
                                    ) to "☕"
                                    roll < 0.68f -> deskSpot(actor.element) to "💻"
                                    else -> Offset(
                                        Random.nextFloat() * 180f + 90f,
                                        Random.nextFloat() * 75f + 78f
                                    ) to ""
                                }
                                actor.targetX = nextSpot.first.x
                                actor.targetY = nextSpot.first.y
                                actor.idleMode = nextSpot.second
                                actor.idleTimer = Random.nextFloat() * 3.0f + 2.2f
                            }
                        }
                    }
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(185.dp)
            .background(Color(0xFF1A202B))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // time 읽기 → 매 프레임 리드로우 트리거
            val t = frameTick
            val sx = size.width / STAGE_W
            val sy = size.height / STAGE_H
            val unit = minOf(sx, sy)
            val offsetX = (size.width - STAGE_W * unit) / 2f
            val offsetY = (size.height - STAGE_H * unit) / 2f

            fun px(x: Float) = offsetX + x * unit
            fun py(y: Float) = offsetY + y * unit

            // 1. 벽면 및 창문·화이트보드 (전체 너비 채움)
            drawRect(color = Color(0xFF232B3A), topLeft = Offset.Zero, size = Size(size.width, py(50f)))
            drawRect(color = Color(0xFF181E28), topLeft = Offset(0f, py(46f)), size = Size(size.width, 4f * unit))

            // 바닥 우드/체크 타일 (전체 너비 채움)
            drawRect(
                color = Color(0xFF2B3342),
                topLeft = Offset(0f, py(50f)),
                size = Size(size.width, size.height - py(50f))
            )
            val tileSize = 18f * unit
            if (tileSize > 2f) {
                var row = 0
                var ty = py(50f)
                while (ty < size.height) {
                    var col = 0
                    var tx = 0f
                    while (tx < size.width) {
                        if ((row + col) % 2 == 0) {
                            drawRect(
                                color = Color(0xFF262D3B),
                                topLeft = Offset(tx, ty),
                                size = Size(tileSize, tileSize)
                            )
                        }
                        tx += tileSize
                        col++
                    }
                    ty += tileSize
                    row++
                }
            }

            // 좌/우 오피스 창문
            drawOfficeWindow(px(46f), py(10f), unit)
            drawOfficeWindow(px(278f), py(10f), unit)

            // 벽시계
            val clockCenter = Offset(px(108f), py(22f))
            drawCircle(color = Color(0xFFCFD8E3), radius = 7.5f * unit, center = clockCenter)
            drawCircle(color = Color(0xFF1A202B), radius = 6.2f * unit, center = clockCenter)
            drawLine(
                color = ChatColors.Carbon,
                start = clockCenter,
                end = Offset(
                    clockCenter.x + sin(t * 0.4f) * 4.5f * unit,
                    clockCenter.y - kotlin.math.cos(t * 0.4f) * 4.5f * unit
                ),
                strokeWidth = 1.2f * unit
            )

            // 정중앙 발표용 화이트보드
            val wbLeft = px(136f)
            val wbTop = py(8f)
            val wbW = 88f * unit
            val wbH = 34f * unit
            drawRoundRect(
                color = Color(0xFF6B7280),
                topLeft = Offset(wbLeft - 2f * unit, wbTop - 2f * unit),
                size = Size(wbW + 4f * unit, wbH + 4f * unit),
                cornerRadius = CornerRadius(3f * unit)
            )
            drawRoundRect(
                color = Color(0xFFF1F5F9),
                topLeft = Offset(wbLeft, wbTop),
                size = Size(wbW, wbH),
                cornerRadius = CornerRadius(2f * unit)
            )
            // 화이트보드 내부 그래프/체크 라인 (회의 중일 때 활발히 점등)
            val activeBoardColor = activeElement?.let { Color(it.accentHex) } ?: ChatColors.Hydrogen
            drawLine(
                color = if (isRunning) activeBoardColor else Color(0xFF94A3B8),
                start = Offset(wbLeft + 8f * unit, wbTop + 9f * unit),
                end = Offset(wbLeft + 38f * unit, wbTop + 9f * unit),
                strokeWidth = 2f * unit
            )
            drawLine(
                color = Color(0xFF94A3B8),
                start = Offset(wbLeft + 8f * unit, wbTop + 16f * unit),
                end = Offset(wbLeft + 52f * unit, wbTop + 16f * unit),
                strokeWidth = 1.6f * unit
            )
            drawLine(
                color = if (isRunning) ChatColors.Carbon else Color(0xFFCBD5E1),
                start = Offset(wbLeft + 8f * unit, wbTop + 23f * unit),
                end = Offset(wbLeft + 44f * unit, wbTop + 23f * unit),
                strokeWidth = 1.6f * unit
            )
            // 미니 막대그래프
            val barBaseY = wbTop + 28f * unit
            listOf(8f, 14f, 10f, 18f).forEachIndexed { idx, h ->
                val pulse = if (isRunning) (1f + 0.15f * sin(t * 4f + idx)) else 1f
                val bh = h * pulse * unit * 0.85f
                drawRect(
                    color = when (idx) {
                        0 -> ChatColors.Hydrogen
                        1 -> ChatColors.Helium
                        2 -> ChatColors.Neon
                        else -> ChatColors.Carbon
                    },
                    topLeft = Offset(wbLeft + (58f + idx * 6.5f) * unit, barBaseY - bh),
                    size = Size(4.5f * unit, bh)
                )
            }
            // 보드 받침
            drawRect(
                color = Color(0xFF4B5563),
                topLeft = Offset(wbLeft + 6f * unit, wbTop + wbH),
                size = Size(wbW - 12f * unit, 3f * unit)
            )

            // 2. 커피머신 & 모락모락 스팀 + 화분들
            drawCoffeeMachine(px(18f), py(44f), unit, t)
            drawPlant(px(332f), py(48f), unit)
            drawPlant(px(14f), py(154f), unit)
            drawPlant(px(344f), py(154f), unit)

            // 3. 좌/우 컴퓨터 책상 4자리
            drawDesk(px(58f), py(82f), unit, t, phaseOffset = 0f)
            drawDesk(px(58f), py(136f), unit, t, phaseOffset = 1.7f)
            drawDesk(px(254f), py(82f), unit, t, phaseOffset = 0.8f)
            drawDesk(px(254f), py(136f), unit, t, phaseOffset = 2.4f)

            // 4. 정중앙 원탁 회의 테이블 + 의자 3~4개
            drawRoundTable(px(180f), py(118f), unit)

            // 5. 캐릭터 Y좌표 깊이 정렬 후 그리기
            val speaker = activeElement
            actors.sortedBy { it.y }.forEach { actor ->
                val isSpeakingNow = isRunning && speaker == actor.element && !actor.isMoving
                val isListeningNow = isRunning && speaker != null && speaker != actor.element && !actor.isMoving
                val nodOffset = if (isListeningNow) sin(t * 6f + actor.element.ordinal) * 1.4f * unit else 0f
                val bounceOffset = if (actor.isMoving) -kotlin.math.abs(sin(actor.walkPhase)) * 2.6f * unit else nodOffset

                drawPixelCharacter(
                    element = actor.element,
                    centerX = px(actor.x),
                    footY = py(actor.y) + bounceOffset,
                    shadowY = py(actor.y),
                    unit = unit,
                    walkPhase = actor.walkPhase,
                    isMoving = actor.isMoving,
                    isSpeaking = isSpeakingNow,
                    time = t
                )
            }

            // 6. 말풍선 / 리액션 버블 (캐릭터 최상단 레이어에 또렷하게)
            actors.forEach { actor ->
                val headTopY = py(actor.y) - 31f * unit
                if (isRunning && speaker != null) {
                    if (actor.element == speaker && !actor.isMoving) {
                        drawSpeechBubble(
                            textMeasurer = textMeasurer,
                            text = officeBubbleText(actor.element),
                            anchorX = px(actor.x),
                            anchorY = headTopY - 2f * unit,
                            accent = Color(actor.element.accentHex),
                            unit = unit,
                            canvasWidth = size.width
                        )
                    } else if (actor.element != speaker && !actor.isMoving) {
                        val showReaction = sin(t * 2.5f + actor.element.ordinal * 2.1f) > -0.2f
                        if (showReaction) {
                            val reaction = if ((actor.element.ordinal + (t / 2f).toInt()) % 2 == 0) "!" else "💭"
                            drawMiniIconBubble(
                                textMeasurer = textMeasurer,
                                text = reaction,
                                anchorX = px(actor.x),
                                anchorY = headTopY,
                                unit = unit
                            )
                        }
                    }
                } else if (!actor.isMoving && actor.idleMode.isNotEmpty()) {
                    drawMiniIconBubble(
                        textMeasurer = textMeasurer,
                        text = actor.idleMode,
                        anchorX = px(actor.x),
                        anchorY = headTopY,
                        unit = unit
                    )
                }
            }
        }

        // 좌측 상단 상태 배지
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = Color(0xCC10151E),
            border = BorderStroke(
                1.dp,
                if (isRunning) ChatColors.Carbon else ChatColors.BorderStrong
            ),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (isRunning) ChatColors.CarbonSoftGold else ChatColors.Neon)
                )
                Text(
                    text = if (isRunning) "LIVE 회의 중" else "오피스 대기 중",
                    color = if (isRunning) ChatColors.CarbonSoftGold else Color(0xFFD0EBFF),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 우측 상단 [▲ 접기] 토글 버튼
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = Color(0xCC10151E),
            border = BorderStroke(1.dp, ChatColors.BorderStrong),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .clickable { onToggleCollapse() }
        ) {
            Text(
                text = "▲ 접기",
                color = ChatColors.TextPrimary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
            )
        }

        HorizontalDivider(
            color = ChatColors.BorderSubtle,
            thickness = 1.dp,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

private fun DrawScope.drawOfficeWindow(x: Float, y: Float, u: Float) {
    val w = 36f * u
    val h = 24f * u
    drawRoundRect(
        color = Color(0xFF475569),
        topLeft = Offset(x - 1.5f * u, y - 1.5f * u),
        size = Size(w + 3f * u, h + 3f * u),
        cornerRadius = CornerRadius(2f * u)
    )
    drawRect(color = Color(0xFF1E3A5F), topLeft = Offset(x, y), size = Size(w, h))
    // 밤 도시 작은 빌딩 불빛
    drawRect(color = Color(0xFF0F2138), topLeft = Offset(x + 2f * u, y + 10f * u), size = Size(9f * u, 14f * u))
    drawRect(color = Color(0xFF0F2138), topLeft = Offset(x + 14f * u, y + 6f * u), size = Size(10f * u, 18f * u))
    drawRect(color = Color(0xFF0F2138), topLeft = Offset(x + 26f * u, y + 12f * u), size = Size(8f * u, 12f * u))
    drawRect(color = ChatColors.CarbonSoftGold, topLeft = Offset(x + 16f * u, y + 9f * u), size = Size(2f * u, 2f * u))
    drawRect(color = ChatColors.CarbonSoftGold, topLeft = Offset(x + 20f * u, y + 13f * u), size = Size(2f * u, 2f * u))
    drawRect(color = ChatColors.CarbonSoftGold, topLeft = Offset(x + 5f * u, y + 15f * u), size = Size(2f * u, 2f * u))
    // 창살
    drawLine(color = Color(0xFF475569), start = Offset(x + w / 2f, y), end = Offset(x + w / 2f, y + h), strokeWidth = 1.5f * u)
}

private fun DrawScope.drawCoffeeMachine(x: Float, y: Float, u: Float, t: Float) {
    // 작은 테이블
    drawRoundRect(
        color = Color(0xFF5C4633),
        topLeft = Offset(x, y + 12f * u),
        size = Size(26f * u, 14f * u),
        cornerRadius = CornerRadius(2f * u)
    )
    // 머신 본체
    drawRoundRect(
        color = Color(0xFF4B5563),
        topLeft = Offset(x + 4f * u, y),
        size = Size(16f * u, 14f * u),
        cornerRadius = CornerRadius(2f * u)
    )
    drawRect(color = Color(0xFF1F2937), topLeft = Offset(x + 6f * u, y + 6f * u), size = Size(12f * u, 6f * u))
    // 전원 표시등
    drawCircle(color = ChatColors.CarbonMint, radius = 1.4f * u, center = Offset(x + 17f * u, y + 3f * u))
    // 미니 컵
    drawRect(color = Color(0xFFF1F5F9), topLeft = Offset(x + 10f * u, y + 8.5f * u), size = Size(4f * u, 3.5f * u))
    // 모락모락 김
    val steamY = ((t * 8f) % 6f) * u
    drawCircle(color = Color(0x66FFFFFF), radius = 1.5f * u, center = Offset(x + 11f * u, y - 1f * u - steamY))
    drawCircle(color = Color(0x44FFFFFF), radius = 1.2f * u, center = Offset(x + 14f * u, y - 3f * u - steamY * 0.7f))
}

private fun DrawScope.drawPlant(cx: Float, y: Float, u: Float) {
    // 잎사귀
    drawCircle(color = Color(0xFF2F9E44), radius = 6.5f * u, center = Offset(cx, y))
    drawCircle(color = Color(0xFF40C057), radius = 4.5f * u, center = Offset(cx - 3.5f * u, y - 3f * u))
    drawCircle(color = Color(0xFF51CF66), radius = 4.2f * u, center = Offset(cx + 3.5f * u, y - 2.5f * u))
    // 화분
    drawRoundRect(
        color = Color(0xFFB46A46),
        topLeft = Offset(cx - 5f * u, y + 4f * u),
        size = Size(10f * u, 9f * u),
        cornerRadius = CornerRadius(1.5f * u)
    )
    drawRect(color = Color(0xFFCC8058), topLeft = Offset(cx - 6f * u, y + 3.5f * u), size = Size(12f * u, 2.5f * u))
}

private fun DrawScope.drawDesk(x: Float, y: Float, u: Float, t: Float, phaseOffset: Float) {
    val w = 48f * u
    val h = 16f * u
    // 책상 그림자
    drawRoundRect(
        color = Color(0x44000000),
        topLeft = Offset(x + 2f * u, y + 4f * u),
        size = Size(w, h),
        cornerRadius = CornerRadius(2f * u)
    )
    // 상판
    drawRoundRect(
        color = Color(0xFF6B533E),
        topLeft = Offset(x, y),
        size = Size(w, h),
        cornerRadius = CornerRadius(2f * u)
    )
    drawRoundRect(
        color = Color(0xFF81664E),
        topLeft = Offset(x + 1f * u, y + 1f * u),
        size = Size(w - 2f * u, h - 5f * u),
        cornerRadius = CornerRadius(1.5f * u)
    )
    // 모니터 (은은한 화면 점등)
    val glow = 0.65f + 0.35f * sin(t * 2f + phaseOffset)
    drawRect(color = Color(0xFF1F2937), topLeft = Offset(x + 15f * u, y - 7f * u), size = Size(18f * u, 11f * u))
    drawRect(
        color = Color(0xFF4DABF7).copy(alpha = glow * 0.85f),
        topLeft = Offset(x + 16.5f * u, y - 5.5f * u),
        size = Size(15f * u, 8f * u)
    )
    // 키보드
    drawRect(color = Color(0xFFCBD5E1), topLeft = Offset(x + 17f * u, y + 6.5f * u), size = Size(14f * u, 3.5f * u))
    // 작은 머그
    drawRect(color = Color(0xFFFDE68A), topLeft = Offset(x + 38f * u, y + 4f * u), size = Size(4f * u, 4f * u))
}

private fun DrawScope.drawRoundTable(cx: Float, cy: Float, u: Float) {
    val rx = 38f * u
    val ry = 20f * u
    // 좌석 3개 (원탁 의자)
    ROUNDTABLE_SEATS.forEach { seat ->
        val sx = cx + (seat.x - 180f) * u
        val sy = cy + (seat.y - 118f) * u
        drawCircle(color = Color(0xFF334155), radius = 8f * u, center = Offset(sx, sy + 2f * u))
        drawCircle(color = Color(0xFF475569), radius = 6.2f * u, center = Offset(sx, sy + 1f * u))
    }
    // 그림자
    drawOval(
        color = Color(0x55000000),
        topLeft = Offset(cx - rx + 2f * u, cy - ry + 6f * u),
        size = Size(rx * 2f, ry * 2f)
    )
    // 테이블 옆면(입체감)
    drawOval(
        color = Color(0xFF5A4331),
        topLeft = Offset(cx - rx, cy - ry + 3f * u),
        size = Size(rx * 2f, ry * 2f)
    )
    // 테이블 상판
    drawOval(
        color = Color(0xFF7B5E46),
        topLeft = Offset(cx - rx, cy - ry),
        size = Size(rx * 2f, ry * 2f)
    )
    drawOval(
        color = ChatColors.Carbon.copy(alpha = 0.35f),
        topLeft = Offset(cx - rx, cy - ry),
        size = Size(rx * 2f, ry * 2f),
        style = Stroke(width = 1.2f * u)
    )
    // 중앙 회의 서류·커피 도트
    drawRect(color = Color(0xFFF1F5F9), topLeft = Offset(cx - 10f * u, cy - 5f * u), size = Size(10f * u, 7f * u))
    drawRect(color = Color(0xFFE2E8F0), topLeft = Offset(cx + 2f * u, cy - 3f * u), size = Size(9f * u, 6f * u))
    drawCircle(color = Color(0xFFFFD43B), radius = 2.5f * u, center = Offset(cx - 18f * u, cy + 2f * u))
    drawCircle(color = Color(0xFF63E6BE), radius = 2.5f * u, center = Offset(cx + 18f * u, cy + 2f * u))
}

/**
 * 2D 픽셀/도트풍 미니 캐릭터 그리기
 * - H: 파란 머리
 * - He: 노란 후드
 * - Ne: 민트 안경
 * - C: 골드 왕관 팀장
 */
private fun DrawScope.drawPixelCharacter(
    element: AiElement,
    centerX: Float,
    footY: Float,
    shadowY: Float,
    unit: Float,
    walkPhase: Float,
    isMoving: Boolean,
    isSpeaking: Boolean,
    time: Float
) {
    // 그림자
    drawOval(
        color = Color(0x55000000),
        topLeft = Offset(centerX - 8f * unit, shadowY - 2f * unit),
        size = Size(16f * unit, 5f * unit)
    )

    val legSwing = if (isMoving) sin(walkPhase) * 2.5f * unit else 0f
    // 다리
    drawRect(
        color = Color(0xFF1F2937),
        topLeft = Offset(centerX - 5f * unit, footY - 5f * unit + legSwing * 0.4f),
        size = Size(4f * unit, 5f * unit)
    )
    drawRect(
        color = Color(0xFF1F2937),
        topLeft = Offset(centerX + 1f * unit, footY - 5f * unit - legSwing * 0.4f),
        size = Size(4f * unit, 5f * unit)
    )

    // 몸통 (의상)
    val outfitColor = when (element) {
        AiElement.HYDROGEN -> Color(0xFFE2E8F0)
        AiElement.HELIUM -> ChatColors.Helium
        AiElement.NEON -> Color(0xFF2D3748)
        AiElement.CARBON -> Color(0xFF161B26)
    }
    drawRoundRect(
        color = outfitColor,
        topLeft = Offset(centerX - 6.5f * unit, footY - 14f * unit),
        size = Size(13f * unit, 10f * unit),
        cornerRadius = CornerRadius(2f * unit)
    )

    // 의상 포인트 (넥타이/후드/민트 셔츠)
    when (element) {
        AiElement.HYDROGEN -> {
            drawRect(color = ChatColors.Hydrogen, topLeft = Offset(centerX - 1f * unit, footY - 13f * unit), size = Size(2f * unit, 6f * unit))
        }
        AiElement.HELIUM -> {
            drawRect(color = Color(0xFFD99B00), topLeft = Offset(centerX - 4f * unit, footY - 8.5f * unit), size = Size(8f * unit, 2f * unit))
        }
        AiElement.NEON -> {
            drawRect(color = ChatColors.Neon, topLeft = Offset(centerX - 2f * unit, footY - 13.5f * unit), size = Size(4f * unit, 8f * unit))
        }
        AiElement.CARBON -> {
            drawRect(color = ChatColors.Carbon, topLeft = Offset(centerX - 1.2f * unit, footY - 13f * unit), size = Size(2.4f * unit, 7f * unit))
            drawRoundRect(
                color = ChatColors.Carbon.copy(alpha = 0.7f),
                topLeft = Offset(centerX - 6.5f * unit, footY - 14f * unit),
                size = Size(13f * unit, 10f * unit),
                cornerRadius = CornerRadius(2f * unit),
                style = Stroke(width = 0.8f * unit)
            )
        }
    }

    // 팔 (발표 시 흔들기)
    val waveLeft = if (isSpeaking) sin(time * 12f) * 3.5f * unit - 2f * unit else 0f
    val waveRight = if (isSpeaking) -sin(time * 12f) * 3.5f * unit - 4f * unit else 0f
    drawRect(
        color = outfitColor,
        topLeft = Offset(centerX - 9.5f * unit, footY - 13f * unit + waveLeft),
        size = Size(3f * unit, 7f * unit)
    )
    drawRect(
        color = outfitColor,
        topLeft = Offset(centerX + 6.5f * unit, footY - 13f * unit + waveRight),
        size = Size(3f * unit, 7f * unit)
    )

    // 얼굴
    val headLeft = centerX - 7f * unit
    val headTop = footY - 26f * unit
    drawRoundRect(
        color = Color(0xFFF7D9BE),
        topLeft = Offset(headLeft, headTop),
        size = Size(14f * unit, 12.5f * unit),
        cornerRadius = CornerRadius(3f * unit)
    )

    // 시그니처 헤어 / 후드 / 왕관
    when (element) {
        AiElement.HYDROGEN -> {
            drawRoundRect(
                color = ChatColors.Hydrogen,
                topLeft = Offset(headLeft - 0.5f * unit, headTop - 2.5f * unit),
                size = Size(15f * unit, 6.5f * unit),
                cornerRadius = CornerRadius(2.5f * unit)
            )
            drawRect(color = Color(0xFF74C0FC), topLeft = Offset(headLeft + 2f * unit, headTop - 1f * unit), size = Size(6f * unit, 2f * unit))
        }
        AiElement.HELIUM -> {
            drawRoundRect(
                color = ChatColors.Helium,
                topLeft = Offset(headLeft - 1.5f * unit, headTop - 2.5f * unit),
                size = Size(17f * unit, 11f * unit),
                cornerRadius = CornerRadius(4f * unit),
                style = Stroke(width = 2.6f * unit)
            )
            drawRect(color = ChatColors.Helium, topLeft = Offset(headLeft - 1f * unit, headTop - 2.5f * unit), size = Size(16f * unit, 4.5f * unit))
        }
        AiElement.NEON -> {
            drawRoundRect(
                color = Color(0xFF1E293B),
                topLeft = Offset(headLeft - 0.5f * unit, headTop - 2.2f * unit),
                size = Size(15f * unit, 5.5f * unit),
                cornerRadius = CornerRadius(2f * unit)
            )
        }
        AiElement.CARBON -> {
            drawRoundRect(
                color = Color(0xFF1F2430),
                topLeft = Offset(headLeft - 0.5f * unit, headTop - 1.8f * unit),
                size = Size(15f * unit, 5f * unit),
                cornerRadius = CornerRadius(2f * unit)
            )
            // 골드 왕관
            drawCrown(centerX = centerX, baseY = headTop - 1.5f * unit, width = 12f * unit, height = 6.5f * unit)
        }
    }

    // 눈 깜빡임
    val isBlink = sin(time * 1.4f + element.ordinal * 3.1f) > 0.96f
    val eyeY = headTop + 6.5f * unit
    if (isBlink) {
        drawLine(Color(0xFF1F2937), Offset(centerX - 4f * unit, eyeY), Offset(centerX - 1.8f * unit, eyeY), strokeWidth = 1.1f * unit)
        drawLine(Color(0xFF1F2937), Offset(centerX + 1.8f * unit, eyeY), Offset(centerX + 4f * unit, eyeY), strokeWidth = 1.1f * unit)
    } else {
        drawRect(Color(0xFF1F2937), Offset(centerX - 3.6f * unit, eyeY - 1f * unit), Size(2f * unit, 2.2f * unit))
        drawRect(Color(0xFF1F2937), Offset(centerX + 1.6f * unit, eyeY - 1f * unit), Size(2f * unit, 2.2f * unit))
    }

    // Neon 민트 안경
    if (element == AiElement.NEON) {
        drawRect(ChatColors.Neon, Offset(centerX - 5.2f * unit, eyeY - 2.3f * unit), Size(4.6f * unit, 4.2f * unit), style = Stroke(width = 1.1f * unit))
        drawRect(ChatColors.Neon, Offset(centerX + 0.6f * unit, eyeY - 2.3f * unit), Size(4.6f * unit, 4.2f * unit), style = Stroke(width = 1.1f * unit))
        drawLine(ChatColors.Neon, Offset(centerX - 0.6f * unit, eyeY - 0.2f * unit), Offset(centerX + 0.6f * unit, eyeY - 0.2f * unit), strokeWidth = 1.1f * unit)
    }
}

private fun DrawScope.drawCrown(centerX: Float, baseY: Float, width: Float, height: Float) {
    val left = centerX - width / 2f
    val right = centerX + width / 2f
    val path = Path().apply {
        moveTo(left, baseY)
        lineTo(left, baseY - height * 0.85f)
        lineTo(left + width * 0.28f, baseY - height * 0.42f)
        lineTo(centerX, baseY - height)
        lineTo(right - width * 0.28f, baseY - height * 0.42f)
        lineTo(right, baseY - height * 0.85f)
        lineTo(right, baseY)
        close()
    }
    drawPath(path = path, color = ChatColors.Carbon)
    drawPath(path = path, color = ChatColors.CarbonSoftGold, style = Stroke(width = width * 0.06f))
    // 중앙 보석(에메랄드 민트)
    drawCircle(
        color = ChatColors.CarbonMint,
        radius = width * 0.09f,
        center = Offset(centerX, baseY - height * 0.30f)
    )
}

private fun DrawScope.drawSpeechBubble(
    textMeasurer: TextMeasurer,
    text: String,
    anchorX: Float,
    anchorY: Float,
    accent: Color,
    unit: Float,
    canvasWidth: Float
) {
    val layout = textMeasurer.measure(
        text = text,
        style = TextStyle(
            color = Color(0xFF141923),
            fontSize = (9.2f).sp,
            fontWeight = FontWeight.ExtraBold
        )
    )
    val padX = 7f * unit
    val padY = 3.5f * unit
    val bw = layout.size.width + padX * 2f
    val bh = layout.size.height + padY * 2f
    val bx = (anchorX - bw / 2f).coerceIn(6f * unit, (canvasWidth - bw - 6f * unit).coerceAtLeast(6f * unit))
    val by = (anchorY - bh - 4f * unit).coerceAtLeast(4f * unit)

    // 말풍선 꼬리
    val tailPath = Path().apply {
        moveTo(anchorX - 3.5f * unit, by + bh - 0.5f * unit)
        lineTo(anchorX, by + bh + 4.5f * unit)
        lineTo(anchorX + 3.5f * unit, by + bh - 0.5f * unit)
        close()
    }
    drawPath(tailPath, color = Color(0xFFFFFBF0))

    drawRoundRect(
        color = Color(0xFFFFFBF0),
        topLeft = Offset(bx, by),
        size = Size(bw, bh),
        cornerRadius = CornerRadius(5f * unit)
    )
    drawRoundRect(
        color = accent,
        topLeft = Offset(bx, by),
        size = Size(bw, bh),
        cornerRadius = CornerRadius(5f * unit),
        style = Stroke(width = 1.4f * unit)
    )
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(bx + padX, by + padY)
    )
}

private fun DrawScope.drawMiniIconBubble(
    textMeasurer: TextMeasurer,
    text: String,
    anchorX: Float,
    anchorY: Float,
    unit: Float
) {
    val layout = textMeasurer.measure(
        text = text,
        style = TextStyle(
            color = Color(0xFFF1F3F5),
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Bold
        )
    )
    val padX = 4.5f * unit
    val padY = 2f * unit
    val bw = layout.size.width + padX * 2f
    val bh = layout.size.height + padY * 2f
    val bx = anchorX - bw / 2f
    val by = (anchorY - bh - 2f * unit).coerceAtLeast(2f * unit)

    drawRoundRect(
        color = Color(0xDD12161D),
        topLeft = Offset(bx, by),
        size = Size(bw, bh),
        cornerRadius = CornerRadius(4f * unit)
    )
    drawRoundRect(
        color = Color(0x55FFFFFF),
        topLeft = Offset(bx, by),
        size = Size(bw, bh),
        cornerRadius = CornerRadius(4f * unit),
        style = Stroke(width = 0.8f * unit)
    )
    drawText(textLayoutResult = layout, topLeft = Offset(bx + padX, by + padY))
}

/**
 * 채팅 말풍선 & 환영 카드용 2D 도트 얼굴 아바타 (알파벳 원형 대체)
 * - H: 파란 머리
 * - He: 노란 후드
 * - Ne: 민트 안경
 * - C: 골드 왕관 팀장 (딥 네이비 배경 + 샴페인 골드 테두리)
 */
@Composable
fun PixelFaceAvatar(
    element: AiElement,
    modifier: Modifier = Modifier
) {
    val bgColor = if (element == AiElement.CARBON) ChatColors.CarbonBubble else Color(0xFF1D2430)
    val borderColor = Color(element.accentHex)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val u = minOf(w, h) / 24f

            // 테두리
            drawRoundRect(
                color = borderColor.copy(alpha = if (element == AiElement.CARBON) 0.9f else 0.7f),
                topLeft = Offset(u * 0.6f, u * 0.6f),
                size = Size(w - u * 1.2f, h - u * 1.2f),
                cornerRadius = CornerRadius(7f * u),
                style = Stroke(width = if (element == AiElement.CARBON) 1.5f * u else 1.1f * u)
            )

            val cx = w / 2f
            val faceTop = h * 0.34f
            val faceW = 12f * u
            val faceH = 10.5f * u

            // 어깨/옷
            val bodyColor = when (element) {
                AiElement.HYDROGEN -> Color(0xFFE2E8F0)
                AiElement.HELIUM -> ChatColors.Helium
                AiElement.NEON -> Color(0xFF334155)
                AiElement.CARBON -> Color(0xFF161B26)
            }
            drawRoundRect(
                color = bodyColor,
                topLeft = Offset(cx - 7f * u, faceTop + faceH - 0.5f * u),
                size = Size(14f * u, 6f * u),
                cornerRadius = CornerRadius(2.5f * u)
            )
            if (element == AiElement.HYDROGEN) {
                drawRect(ChatColors.Hydrogen, Offset(cx - u, faceTop + faceH), Size(2f * u, 4.5f * u))
            } else if (element == AiElement.NEON) {
                drawRect(ChatColors.Neon, Offset(cx - 2f * u, faceTop + faceH), Size(4f * u, 4.5f * u))
            } else if (element == AiElement.CARBON) {
                drawRect(ChatColors.Carbon, Offset(cx - 1.2f * u, faceTop + faceH), Size(2.4f * u, 5f * u))
            }

            // 얼굴
            drawRoundRect(
                color = Color(0xFFF7D9BE),
                topLeft = Offset(cx - faceW / 2f, faceTop),
                size = Size(faceW, faceH),
                cornerRadius = CornerRadius(2.5f * u)
            )

            // 시그니처 헤어·후드·왕관
            when (element) {
                AiElement.HYDROGEN -> {
                    drawRoundRect(
                        color = ChatColors.Hydrogen,
                        topLeft = Offset(cx - 6.8f * u, faceTop - 2.6f * u),
                        size = Size(13.6f * u, 5.5f * u),
                        cornerRadius = CornerRadius(2.2f * u)
                    )
                    drawRect(Color(0xFFA5D8FF), Offset(cx - 4f * u, faceTop - 1.2f * u), Size(5f * u, 1.5f * u))
                }
                AiElement.HELIUM -> {
                    drawRoundRect(
                        color = ChatColors.Helium,
                        topLeft = Offset(cx - 7.4f * u, faceTop - 2.4f * u),
                        size = Size(14.8f * u, 12.8f * u),
                        cornerRadius = CornerRadius(3.5f * u),
                        style = Stroke(width = 2.4f * u)
                    )
                    drawRect(ChatColors.Helium, Offset(cx - 7f * u, faceTop - 2.2f * u), Size(14f * u, 4f * u))
                }
                AiElement.NEON -> {
                    drawRoundRect(
                        color = Color(0xFF1E293B),
                        topLeft = Offset(cx - 6.8f * u, faceTop - 2.4f * u),
                        size = Size(13.6f * u, 5f * u),
                        cornerRadius = CornerRadius(2f * u)
                    )
                }
                AiElement.CARBON -> {
                    drawRoundRect(
                        color = Color(0xFF202634),
                        topLeft = Offset(cx - 6.6f * u, faceTop - 1.6f * u),
                        size = Size(13.2f * u, 4.2f * u),
                        cornerRadius = CornerRadius(1.8f * u)
                    )
                    drawCrown(centerX = cx, baseY = faceTop - 1.4f * u, width = 10.5f * u, height = 5.4f * u)
                }
            }

            // 눈
            val eyeY = faceTop + 5f * u
            drawRect(Color(0xFF1F2937), Offset(cx - 3.6f * u, eyeY), Size(1.9f * u, 2.2f * u))
            drawRect(Color(0xFF1F2937), Offset(cx + 1.7f * u, eyeY), Size(1.9f * u, 2.2f * u))

            // Neon 민트 안경
            if (element == AiElement.NEON) {
                drawRect(ChatColors.Neon, Offset(cx - 5f * u, eyeY - 1.3f * u), Size(4.4f * u, 4.1f * u), style = Stroke(width = 1.1f * u))
                drawRect(ChatColors.Neon, Offset(cx + 0.6f * u, eyeY - 1.3f * u), Size(4.4f * u, 4.1f * u), style = Stroke(width = 1.1f * u))
                drawLine(ChatColors.Neon, Offset(cx - 0.6f * u, eyeY + 0.7f * u), Offset(cx + 0.6f * u, eyeY + 0.7f * u), strokeWidth = 1.1f * u)
            }

            // 작은 미소 입
            drawRect(Color(0xFFB06D56), Offset(cx - 1.4f * u, faceTop + 8.3f * u), Size(2.8f * u, 1.0f * u))
        }
    }
}
