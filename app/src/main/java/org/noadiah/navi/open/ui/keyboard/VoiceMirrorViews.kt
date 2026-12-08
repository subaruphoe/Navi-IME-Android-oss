package org.noadiah.navi.open.ui.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.noadiah.navi.open.core.NaviI18n
import org.noadiah.navi.open.core.ScriptOutput
import org.noadiah.navi.open.voice.VoiceMirrorSession
import kotlin.math.roundToInt

/**
 * 語音上屏後的頂欄藍線 Mirror 校對條：
 * 含候選替換池的分詞片段以藍線標記，點按展開原位替換氣泡並就地修改已上屏文字。
 */
@Composable
fun VoiceMirrorTopBarContent(
    session: VoiceMirrorSession,
    theme: NaviKeyboardTheme,
    appScript: ScriptOutput,
    onSegmentClick: (String, Rect) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val underlineColor = if (theme.isDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
    val selectedBg = underlineColor.copy(alpha = if (theme.isDark) 0.22f else 0.12f)

    Row(
        modifier = modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Outlined.Mic,
            contentDescription = null,
            tint = underlineColor.copy(alpha = 0.85f),
            modifier = Modifier
                .padding(start = 2.dp, end = 6.dp)
                .size(16.dp)
        )

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .horizontalScroll(scrollState),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            session.segments.forEach { segment ->
                var segBounds by remember(segment.id) { mutableStateOf<Rect?>(null) }
                val isSelected = session.activePopoverSegmentId == segment.id
                val interactive = segment.showsBlueUnderline && segment.alternatives.isNotEmpty()
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isSelected) selectedBg else Color.Transparent)
                        .onGloballyPositioned { segBounds = it.boundsInRoot() }
                        .let { base ->
                            if (interactive) {
                                base.clickable {
                                    segBounds?.let { rect -> onSegmentClick(segment.id, rect) }
                                }
                            } else {
                                base
                            }
                        }
                        .drawBehind {
                            if (interactive) {
                                val strokePx = 2.dp.toPx()
                                val y = size.height - 2.dp.toPx()
                                drawLine(
                                    color = underlineColor,
                                    start = Offset(2.dp.toPx(), y),
                                    end = Offset(size.width - 2.dp.toPx(), y),
                                    strokeWidth = strokePx
                                )
                            }
                        }
                        .padding(horizontal = if (interactive) 4.dp else 1.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = segment.text,
                        fontSize = 17.sp,
                        fontFamily = theme.fontFamily,
                        fontWeight = if (interactive) FontWeight.Medium else FontWeight.Normal,
                        color = if (interactive) underlineColor else theme.primaryTextColor
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(4.dp))
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = NaviI18n.text("關閉", appScript),
                tint = theme.secondaryTextColor,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * 藍線片段的浮動替換選單：支援改選同音候選詞或改回 ASR 原字。
 */
@Composable
fun VoiceMirrorAlternativePopover(
    session: VoiceMirrorSession,
    theme: NaviKeyboardTheme,
    appScript: ScriptOutput,
    rootBoundsInRoot: Rect,
    onSelectAlternative: (String, String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeSegment = session.segments.firstOrNull { it.id == session.activePopoverSegmentId } ?: return
    val anchor = session.activePopoverAnchorRect ?: return
    val alternatives = activeSegment.alternatives
    if (alternatives.isEmpty()) return

    val density = LocalDensity.current
    var popoverWidthPx by remember { mutableIntStateOf(0) }
    val marginPx = with(density) { 8.dp.roundToPx() }
    val containerWidthPx = rootBoundsInRoot.width.roundToInt().coerceAtLeast(1)

    val anchorCenterX = (anchor.center.x - rootBoundsInRoot.left).roundToInt()
    val desiredLeft = if (popoverWidthPx > 0) anchorCenterX - popoverWidthPx / 2 else anchorCenterX - 100
    val clampedLeft = desiredLeft.coerceIn(
        marginPx,
        (containerWidthPx - popoverWidthPx - marginPx).coerceAtLeast(marginPx)
    )
    val topPx = (anchor.bottom - rootBoundsInRoot.top + with(density) { 4.dp.toPx() }).roundToInt().coerceAtLeast(marginPx)

    val surfaceColor = if (theme.isDark) Color(0xFF222736) else Color.White
    val borderColor = if (theme.isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.10f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        Row(
            modifier = Modifier
                .offset { IntOffset(clampedLeft, topPx) }
                .onSizeChanged { popoverWidthPx = it.width }
                .shadow(10.dp, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(surfaceColor)
                .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            alternatives.forEach { alt ->
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(theme.primaryCandidateFill.copy(alpha = 0.55f))
                        .clickable { onSelectAlternative(activeSegment.id, alt.text) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = alt.text,
                        fontSize = 15.5.sp,
                        fontFamily = theme.fontFamily,
                        fontWeight = FontWeight.Medium,
                        color = theme.primaryTextColor
                    )
                    if (!alt.reading.isNullOrBlank()) {
                        Text(
                            text = alt.reading ?: "",
                            fontSize = 10.sp,
                            color = theme.secondaryTextColor
                        )
                    } else if (alt.source == "asr_raw") {
                        Text(
                            text = NaviI18n.text("原字", appScript),
                            fontSize = 10.sp,
                            color = theme.secondaryTextColor
                        )
                    }
                }
            }
        }
    }
}
