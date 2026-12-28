package com.eetu.youtubeapp.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Background card for the miniplayer rendered underneath the scaled Watch WebView.
 */
@Composable
fun MiniplayerCardBackground(
    offsetX: Dp,
    offsetY: Dp,
    barWidth: Dp,
    barHeight: Dp,
    alpha: Float,
    isDark: Boolean,
    cornerRadius: Dp = 12.dp
) {
    if (alpha <= 0.01f) return
    val bgColor = if (isDark) Color(0xFF212121) else Color(0xFFF8F8F8)

    Surface(
        modifier = Modifier
            .offset(x = offsetX, y = offsetY)
            .size(width = barWidth, height = barHeight)
            .graphicsLayer { this.alpha = alpha },
        shape = RoundedCornerShape(cornerRadius),
        color = bgColor,
        shadowElevation = 8.dp,
        tonalElevation = 4.dp
    ) {}
}

/**
 * Interactive miniplayer controls overlay rendered above the scaled Watch WebView.
 * Leaves the left [videoWidth] transparent so the live playing video shows directly inside it.
 */
@Composable
fun MiniplayerControlsOverlay(
    offsetX: Dp,
    offsetY: Dp,
    barWidth: Dp,
    barHeight: Dp,
    videoWidth: Dp,
    title: String,
    channelName: String,
    isPlaying: Boolean,
    isDark: Boolean,
    alpha: Float,
    cornerRadius: Dp = 12.dp,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onDismiss: () -> Unit,
    onSwipeUpDeltaPx: (Float) -> Unit,
    onSwipeUpEnd: (totalDeltaY: Float) -> Unit
) {
    val primaryText = if (isDark) Color.White else Color(0xFF0F0F0F)
    val secondaryText = if (isDark) Color(0xFFAAAAAA) else Color(0xFF606060)

    var totalVerticalDrag by remember { mutableFloatStateOf(0f) }
    var totalHorizontalDrag by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .offset(x = offsetX, y = offsetY)
            .offset { IntOffset(totalHorizontalDrag.roundToInt(), 0) }
            .size(width = barWidth, height = barHeight)
            .clip(RoundedCornerShape(cornerRadius))
            .graphicsLayer { this.alpha = alpha.coerceIn(0f, 1f) }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onExpand() })
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    totalVerticalDrag = 0f
                    totalHorizontalDrag = 0f
                    var axisLocked = 0 // 0 = undecided, 1 = vertical, 2 = horizontal
                    val overSlop = awaitTouchSlopOrCancellation(down.id) { change, over ->
                        if (abs(over.y) >= abs(over.x)) {
                            axisLocked = 1
                            totalVerticalDrag += over.y
                        } else {
                            axisLocked = 2
                            totalHorizontalDrag += over.x
                        }
                        change.consume()
                    }
                    if (overSlop != null) {
                        val completed = drag(overSlop.id) { change ->
                            val delta = change.positionChange()
                            if (axisLocked == 1) {
                                totalVerticalDrag += delta.y
                                if (totalVerticalDrag < 0f) {
                                    onSwipeUpDeltaPx(-totalVerticalDrag)
                                }
                            } else if (axisLocked == 2) {
                                totalHorizontalDrag += delta.x
                            }
                            change.consume()
                        }
                        if (completed) {
                            if (axisLocked == 1) {
                                if (totalVerticalDrag > 90f) {
                                    onDismiss()
                                } else {
                                    onSwipeUpEnd(totalVerticalDrag)
                                }
                            } else if (axisLocked == 2) {
                                if (abs(totalHorizontalDrag) > size.width * 0.3f) {
                                    onDismiss()
                                }
                            }
                        } else if (axisLocked == 1) {
                            onSwipeUpEnd(0f)
                        }
                    }
                    totalVerticalDrag = 0f
                    totalHorizontalDrag = 0f
                }
            }
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Transparent slot over the live Watch WebView video thumbnail
            Spacer(modifier = Modifier.width(videoWidth).fillMaxHeight())

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp, end = 4.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = title.ifBlank { "YouTube" },
                    color = primaryText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (channelName.isNotBlank() && channelName != "YouTube") {
                    Text(
                        text = channelName,
                        color = secondaryText,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = primaryText
                )
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(40.dp).padding(end = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close miniplayer",
                    tint = primaryText
                )
            }
        }
    }
}
