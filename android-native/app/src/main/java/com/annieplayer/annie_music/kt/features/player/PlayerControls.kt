package com.annieplayer.annie_music.kt.features.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.annieplayer.annie_music.kt.data.model.LoopMode
import com.annieplayer.annie_music.kt.widgets.a11yRowLabel
import com.annieplayer.annie_music.kt.ui.theme.AppColors
import com.annieplayer.annie_music.kt.ui.theme.AppFontSize
import com.annieplayer.annie_music.kt.ui.theme.AppFontWeight
import com.annieplayer.annie_music.kt.ui.theme.AppRadius
import com.annieplayer.annie_music.kt.ui.theme.AppSpacing
import com.annieplayer.annie_music.kt.widgets.PauseIcon
import com.annieplayer.annie_music.kt.widgets.PlayIcon
import com.annieplayer.annie_music.kt.widgets.ProgressBarLabel
import com.annieplayer.annie_music.kt.widgets.clickableNoRipple
import com.annieplayer.annie_music.kt.widgets.playPauseSemantics
import com.annieplayer.annie_music.kt.widgets.spokenProgress
import kotlin.math.roundToInt

/** 进度条触控高度（Flutter：26）；端点小圆点直径直接取轨道高度，不另立常量 */
private val PlayerProgressTouchHeight = 26.dp

/** 进度轨高度（Flutter：5） */
private val PlayerProgressTrackHeight = 5.dp

private val PlayerVolumeTrackHeight = 5.dp

private val PlayerVolumeIconSize = 14.dp

/** 控制栏左右图标（循环 / 切歌 / 队列） */
internal val PlayerControlIconSize = 30.dp

/** 播放 / 暂停图标：去掉白色圆盘后靠尺寸撑视觉重量，比左右图标再大一号 */
internal val PlayerPlayIconSize = 46.dp

/** 待下载条抓数徽标直径（Flutter `Container(width: 22, height: 22)`） */
private val PlayerPendingBadgeSize = 22.dp

/** `秒 -> m:ss`（对齐 Flutter `_fmt`，补零到两位） */
private fun playerFormatTime(seconds: Double): String {
    val safe = if (seconds > 0.0) seconds else 0.0
    val minutes = (safe / 60).toInt()
    val secs = (safe % 60).toInt()
    return "$minutes:${secs.toString().padStart(2, '0')}"
}

internal fun loopModeA11yLabel(mode: LoopMode): String = when (mode) {
    LoopMode.sequential -> com.annieplayer.annie_music.kt.widgets.loopModeA11yLabel("顺序播放", "单曲循环")
    LoopMode.single -> com.annieplayer.annie_music.kt.widgets.loopModeA11yLabel("单曲循环", "随机播放")
    LoopMode.shuffle -> com.annieplayer.annie_music.kt.widgets.loopModeA11yLabel("随机播放", "顺序播放")
}

/**
 * 进度条（**音量条样式**）：触控区 26dp、轨道 5dp（white 0.08）、已播部分 white 0.30、
 * 端点一颗白 25% 的小圆点（直径 = 轨道高度，不再是 15dp 大球）；
 * 左右时间 `12sp`（白 0.7）等宽数字 + 加粗。
 *
 * 「播放时发光、暂停复原」：只有 [isPlaying] 为 true 时，已播段后面垫一层
 * `BlurMaskFilter` 画的模糊白（紧+宽两道，见 [PlayerProgressGlow]）；
 * 暂停/拖动中这一层不画，进度条就是干净的平涂。
 *
 * 交互：水平拖拽中通过 [onDragging] 上报比例；松手通过 [onSeekEnd] 上报比例
 * （宿主据此执行 `setCurrentTime + seekTo + setDragging(false)`）。
 */
@Composable
fun PlayerProgressBar(
    position: Double,
    duration: Double,
    isPlaying: Boolean,
    isDragging: Boolean,
    seekRatio: Double,
    onDragging: (Double) -> Unit,
    onSeekEnd: (Double) -> Unit,
) {
    val progress = (if (isDragging) seekRatio else if (duration > 0) position / duration else 0.0)
        .coerceIn(0.0, 1.0)
    val displayTime = if (isDragging) seekRatio * duration else position
    val durationSec = duration.coerceAtLeast(0.0)
    val currentSec = displayTime.coerceIn(0.0, durationSec)
    val seekable = durationSec > 0.0
    val seekTo: (Double) -> Unit = { seconds ->
        if (seekable) onSeekEnd((seconds / durationSec).coerceIn(0.0, 1.0))
    }
    val density = LocalDensity.current
    // 端点圆点半径 = 轨道半高（「和进度条一样粗」）
    val endDotRadiusPx = with(density) { PlayerProgressTrackHeight.toPx() / 2f }

    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.screenPaddingH)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            PlayerWidthProvider { widthPx ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(PlayerProgressTouchHeight)
                        .pointerInput(widthPx) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                var ratio = (down.position.x / widthPx).coerceIn(0f, 1f)
                                down.consume()
                                onDragging(ratio.toDouble())
                                var following = false
                                while (true) {
                                    val change = awaitPointerEvent().changes
                                        .firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    if (!following &&
                                        kotlin.math.abs(change.position.x - down.position.x) >
                                        viewConfiguration.touchSlop
                                    ) {
                                        following = true
                                    }
                                    if (following) {
                                        val r = (change.position.x / widthPx).coerceIn(0f, 1f)
                                        if (r != ratio) {
                                            ratio = r
                                            onDragging(ratio.toDouble())
                                        }
                                        change.consume()
                                    }
                                }
                                onSeekEnd(ratio.toDouble())
                            }
                        }
                        .semantics {
                            contentDescription = ProgressBarLabel
                            if (seekable) {
                                progressBarRangeInfo = ProgressBarRangeInfo(
                                    current = currentSec.toFloat(),
                                    range = 0f..durationSec.toFloat(),
                                )
                                if (!isPlaying || isDragging) {
                                    stateDescription = spokenProgress(
                                        currentSec.toInt(),
                                        durationSec.toInt(),
                                    )
                                }
                                setProgress { target ->
                                    seekTo(target.toDouble())
                                    true
                                }
                                scrollBy { _, y ->
                                    seekTo(currentSec + if (y < 0f) -15.0 else 15.0)
                                    true
                                }
                                customActions = listOf(
                                    CustomAccessibilityAction("快进 15 秒") {
                                        seekTo(currentSec + 15.0)
                                        true
                                    },
                                    CustomAccessibilityAction("后退 15 秒") {
                                        seekTo(currentSec - 15.0)
                                        true
                                    },
                                )
                            }
                        },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    // 轨道（与音量条同一款：白 0.08 / 5dp / 圆角 2.5）
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(PlayerProgressTrackHeight)
                            .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(AppRadius.r2_5)),
                    )
                    // 播放中在已播段后面垫一层模糊白（真辉光）；暂停/拖动时这一层整个不画
                    val glowing = isPlaying && !isDragging && progress > 0.0
                    if (glowing) {
                        PlayerProgressGlow(
                            modifier = Modifier
                                .fillMaxWidth(progress.toFloat())
                                .height(PlayerProgressTrackHeight),
                        )
                    }
                    // 已播进度：音量条同款白 0.30
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.toFloat())
                            .height(PlayerProgressTrackHeight)
                            .background(AppColors.white30, RoundedCornerShape(AppRadius.r2_5)),
                    )
                    // 端点小圆点：白 25%，直径 = 轨道高度（不再是 15dp 大球）
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset((progress.toFloat() * widthPx - endDotRadiusPx).roundToInt(), 0)
                            }
                            .size(PlayerProgressTrackHeight)
                            .background(AppColors.whiteA25, CircleShape),
                    )
                }
            }

            Spacer(modifier = Modifier.height(AppSpacing.sp4))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = playerFormatTime(displayTime),
                    modifier = Modifier.clearAndSetSemantics { },
                    style = TextStyle(
                        color = AppColors.white70,
                        fontSize = AppFontSize.sm,
                        fontWeight = AppFontWeight.bold,
                        fontFeatureSettings = "tnum",
                    ),
                )
                Text(
                    text = playerFormatTime(duration),
                    modifier = Modifier.clearAndSetSemantics { },
                    style = TextStyle(
                        color = AppColors.white70,
                        fontSize = AppFontSize.sm,
                        fontWeight = AppFontWeight.bold,
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
        }
    }
}

/**
 * 已播段的「发光」层：在轨道上画一条模糊白。
 *
 * 用 `BlurMaskFilter` 而不是 `Modifier.shadow`——轨道只有 5dp 高，elevation 阴影在这么薄的
 * 盒子上几乎糊不出来，真机上等于没有；模糊笔刷是实打实的辉光，且能溢出到轨道上下两侧。
 * 两道叠加：4dp 紧光晕负责「亮」，12dp 宽光晕负责「晕开」。
 */
@Composable
private fun PlayerProgressGlow(modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val paints = remember(density) {
        fun glowPaint(blurDp: Float, alpha: Int): android.graphics.Paint =
            android.graphics.Paint().apply {
                isAntiAlias = true
                style = android.graphics.Paint.Style.FILL
                color = android.graphics.Color.WHITE
                this.alpha = alpha
                maskFilter = android.graphics.BlurMaskFilter(
                    with(density) { blurDp.dp.toPx() },
                    android.graphics.BlurMaskFilter.Blur.NORMAL,
                )
            }
        listOf(glowPaint(4f, 190), glowPaint(12f, 96))
    }

    Box(
        modifier = modifier.drawBehind {
            val r = size.height / 2f
            drawIntoCanvas { canvas ->
                for (p in paints) {
                    canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, p)
                }
            }
        },
    )
}

/**
 * `BoxWithConstraints` 的轻量替身：只需要宽度（px），用于把触摸位置换算成比例。
 *
 * 说明：为避免在每帧更新比例时触发重组，这里直接把约束宽度交给内容 lambda。
 */
@Composable
private fun PlayerWidthProvider(content: @Composable (widthPx: Float) -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = Modifier.fillMaxWidth(),
    ) {
        content(constraints.maxWidth.toFloat().coerceAtLeast(1f))
    }
}

/**
 * 控制栏：循环模式（单曲在右上角叠加「1」角标）/ 上一首 / 播放暂停 / 下一首 / 队列。
 *
 * 播放暂停没有白色圆盘，与左右切歌同一款自绘字形，只把尺寸放大一档（[PlayerPlayIconSize]）。
 */
@Composable
fun PlayerControlsBar(
    isPlaying: Boolean,
    loopMode: LoopMode,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onLoopMode: () -> Unit,
    onQueue: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.screenPaddingH),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 循环模式：顺序 -> repeat，单曲 -> repeat + 「1」，随机 -> shuffle（对齐 Flutter 三态三图标）
        Box(
            modifier = Modifier
                .clickableNoRipple { onLoopMode() }
                .semantics { contentDescription = loopModeA11yLabel(loopMode) },
        ) {
            if (loopMode == LoopMode.shuffle) {
                PlayerShuffleGlyph(
                    modifier = Modifier.size(PlayerControlIconSize),
                    tint = AppColors.white70,
                )
            } else {
                PlayerRepeatGlyph(
                    modifier = Modifier.size(PlayerControlIconSize),
                    tint = AppColors.white70,
                )
                if (loopMode == LoopMode.single) {
                    Text(
                        text = "1",
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clearAndSetSemantics { },
                        color = AppColors.white70,
                        fontSize = AppFontSize.size9,
                        fontWeight = AppFontWeight.extraBold,
                    )
                }
            }
        }

        // 上一首
        Box(
            modifier = Modifier
                .clickableNoRipple { onPrevious() }
                .semantics { contentDescription = "上一首" },
        ) {
            PlayerSkipGlyph(
                forward = false,
                modifier = Modifier.size(PlayerControlIconSize),
                tint = AppColors.white70,
            )
        }

        // 播放 / 暂停：与上一首/下一首同一款式（纯自绘字形、white70），尺寸放大一档
        Box(
            modifier = Modifier
                .clickableNoRipple { onTogglePlay() }
                .playPauseSemantics(),
        ) {
            if (isPlaying) {
                PauseIcon(
                    modifier = Modifier.size(PlayerPlayIconSize),
                    tint = AppColors.white70,
                )
            } else {
                PlayIcon(
                    modifier = Modifier.size(PlayerPlayIconSize),
                    tint = AppColors.white70,
                )
            }
        }

        // 下一首
        Box(
            modifier = Modifier
                .clickableNoRipple { onNext() }
                .semantics { contentDescription = "下一首" },
        ) {
            PlayerSkipGlyph(
                forward = true,
                modifier = Modifier.size(PlayerControlIconSize),
                tint = AppColors.white70,
            )
        }

        // 播放队列
        Box(
            modifier = Modifier
                .clickableNoRipple { onQueue() }
                .semantics { contentDescription = "播放队列" },
        ) {
            PlayerQueueGlyph(
                modifier = Modifier.size(PlayerControlIconSize),
                tint = AppColors.white70,
            )
        }
    }
}

@Composable
fun PlayerVolumePlaceholder() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.screenPaddingH),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayerSpeakerGlyph(
            modifier = Modifier.size(PlayerVolumeIconSize),
            tint = AppColors.glyphDim,
            loud = false,
        )
        Spacer(modifier = Modifier.width(AppSpacing.sp10))
        Box(
            modifier = Modifier
                .weight(1f)
                .height(PlayerVolumeTrackHeight)
                .background(AppColors.white30, RoundedCornerShape(AppRadius.r2_5)),
        )
        Spacer(modifier = Modifier.width(AppSpacing.sp10))
        PlayerSpeakerGlyph(
            modifier = Modifier.size(PlayerVolumeIconSize),
            tint = AppColors.glyphDim,
            loud = true,
        )
    }
}

/**
 * 待下载条（对齐 Flutter 首页 `_PendingDownloadBar`）：
 * 主色 0.08 底、圆角 14；左侧数量圆标 + 「待下载歌曲」，右侧「清空」与「下载全部」。
 * 播放页复用同一视觉，用于批量下载入口。
 */
@Composable
fun PlayerPendingDownloadBar(
    count: Int,
    batchDownloading: Boolean,
    onView: () -> Unit,
    onClear: () -> Unit,
    onBatch: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = AppSpacing.sp16, end = AppSpacing.sp16, bottom = AppSpacing.sp8)
            .clip(RoundedCornerShape(AppRadius.panel))
            .background(AppColors.primaryA08)
            .padding(horizontal = AppSpacing.sp14, vertical = AppSpacing.sp10),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .a11yRowLabel("待下载歌曲，查看")
                .clickableNoRipple { onView() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(PlayerPendingBadgeSize)
                    .background(AppColors.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "$count",
                    color = AppColors.white,
                    fontSize = AppFontSize.xs,
                    fontWeight = AppFontWeight.bold,
                )
            }
            Spacer(modifier = Modifier.width(AppSpacing.sp6))
            Text(
                text = "待下载歌曲",
                color = AppColors.white70,
                fontSize = AppFontSize.size13,
                fontWeight = AppFontWeight.medium,
            )
        }
        Box(
            modifier = Modifier
                .a11yRowLabel("清空")
                .clickableNoRipple { onClear() }
                .padding(AppSpacing.sp4),
        ) {
            Text(
                text = "清空",
                color = AppColors.white38,
                fontSize = AppFontSize.sm,
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(AppRadius.r10))
                .background(AppColors.primary)
                .a11yRowLabel(if (batchDownloading) "下载中" else "下载全部")
                .clickableNoRipple { onBatch() }
                .padding(horizontal = AppSpacing.sp16, vertical = AppSpacing.sp8),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (batchDownloading) "下载中..." else "下载全部",
                color = AppColors.white,
                fontSize = AppFontSize.size13,
                fontWeight = AppFontWeight.semiBold,
            )
        }
    }
}

/** 循环模式图标：圆角回环 + 双向箭头（对齐 Flutter `Icons.repeat`） */
@Composable
internal fun PlayerRepeatGlyph(modifier: Modifier = Modifier, tint: Color) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.10f
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.16f, h * 0.24f),
            size = Size(w * 0.68f, h * 0.52f),
            cornerRadius = CornerRadius(w * 0.16f, w * 0.16f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        val right = Path().apply {
            moveTo(w * 0.60f, h * 0.10f)
            lineTo(w * 0.60f, h * 0.38f)
            lineTo(w * 0.88f, h * 0.24f)
            close()
        }
        drawPath(path = right, color = tint)
        val left = Path().apply {
            moveTo(w * 0.40f, h * 0.62f)
            lineTo(w * 0.40f, h * 0.90f)
            lineTo(w * 0.12f, h * 0.76f)
            close()
        }
        drawPath(path = left, color = tint)
    }
}

/** 随机播放图标：交叉双向箭头（对齐 Flutter `Icons.shuffle`） */
@Composable
internal fun PlayerShuffleGlyph(modifier: Modifier = Modifier, tint: Color) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.10f
        drawLine(tint, Offset(w * 0.12f, h * 0.24f), Offset(w * 0.60f, h * 0.74f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.12f, h * 0.76f), Offset(w * 0.60f, h * 0.26f), stroke, StrokeCap.Round)
        val arrowTop = Path().apply {
            moveTo(w * 0.56f, h * 0.10f)
            lineTo(w * 0.92f, h * 0.10f)
            lineTo(w * 0.92f, h * 0.46f)
            lineTo(w * 0.70f, h * 0.28f)
            close()
        }
        drawPath(path = arrowTop, color = tint)
        val arrowBottom = Path().apply {
            moveTo(w * 0.56f, h * 0.90f)
            lineTo(w * 0.92f, h * 0.90f)
            lineTo(w * 0.92f, h * 0.54f)
            lineTo(w * 0.70f, h * 0.72f)
            close()
        }
        drawPath(path = arrowBottom, color = tint)
    }
}

/** 上一首 / 下一首图标（对齐 Flutter `Icons.skip_previous` / `Icons.skip_next`） */
@Composable
internal fun PlayerSkipGlyph(forward: Boolean, modifier: Modifier = Modifier, tint: Color) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val triangle = Path().apply {
            if (forward) {
                moveTo(w * 0.16f, h * 0.18f)
                lineTo(w * 0.68f, h * 0.50f)
                lineTo(w * 0.16f, h * 0.82f)
            } else {
                moveTo(w * 0.84f, h * 0.18f)
                lineTo(w * 0.32f, h * 0.50f)
                lineTo(w * 0.84f, h * 0.82f)
            }
            close()
        }
        drawPath(path = triangle, color = tint)
        val barX = if (forward) w * 0.76f else w * 0.16f
        drawRoundRect(
            color = tint,
            topLeft = Offset(barX, h * 0.18f),
            size = Size(w * 0.08f, h * 0.64f),
            cornerRadius = CornerRadius(w * 0.04f, w * 0.04f),
        )
    }
}

/** 队列图标：三条圆角横线（对齐 Flutter `Icons.list`） */
@Composable
internal fun PlayerQueueGlyph(modifier: Modifier = Modifier, tint: Color) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.10f
        val ys = listOf(0.28f, 0.50f, 0.72f)
        for (y in ys) {
            drawLine(
                color = tint,
                start = Offset(w * 0.14f, h * y),
                end = Offset(w * 0.86f, h * y),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
internal fun PlayerLockGlyph(open: Float, modifier: Modifier = Modifier, tint: Color) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.10f
        rotate(degrees = -34f * open, pivot = Offset(w * 0.29f, h * 0.58f)) {
            val shackle = Path().apply {
                moveTo(w * 0.29f, h * 0.58f)
                lineTo(w * 0.29f, h * 0.35f)
                arcTo(
                    rect = Rect(w * 0.29f, h * 0.14f, w * 0.71f, h * 0.56f),
                    startAngleDegrees = 180f,
                    sweepAngleDegrees = 180f,
                    forceMoveTo = false,
                )
                lineTo(w * 0.71f, h * 0.58f)
            }
            drawPath(
                path = shackle,
                color = tint,
                style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.20f, h * 0.50f),
            size = Size(w * 0.60f, h * 0.40f),
            cornerRadius = CornerRadius(w * 0.13f, w * 0.13f),
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawCircle(color = tint, radius = w * 0.045f, center = Offset(w * 0.50f, h * 0.70f))
    }
}

@Composable
private fun PlayerSpeakerGlyph(modifier: Modifier = Modifier, tint: Color, loud: Boolean) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val body = Path().apply {
            moveTo(w * 0.08f, h * 0.36f)
            lineTo(w * 0.28f, h * 0.36f)
            lineTo(w * 0.52f, h * 0.14f)
            lineTo(w * 0.52f, h * 0.86f)
            lineTo(w * 0.28f, h * 0.64f)
            lineTo(w * 0.08f, h * 0.64f)
            close()
        }
        drawPath(path = body, color = tint)
        val stroke = w * 0.10f
        drawArc(
            color = tint,
            startAngle = -50f,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = Offset(w * 0.44f, h * 0.30f),
            size = Size(w * 0.28f, h * 0.40f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        if (loud) {
            drawArc(
                color = tint,
                startAngle = -50f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = Offset(w * 0.44f, h * 0.12f),
                size = Size(w * 0.50f, h * 0.76f),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
    }
}
