package com.annieplayer.annie_music.kt.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import java.util.Locale
import kotlin.math.abs

const val PlaybackStatePlaying: String = "正在播放"
const val PlaybackStateIdle: String = "未在播放"

const val SelectedStateOn: String = "当前已选中"
const val SelectedStateOff: String = "当前未选中"

fun selectableLabel(label: String, isSelected: Boolean): String =
    "$label ${if (isSelected) SelectedStateOn else SelectedStateOff}"

const val LikeButtonLabel: String = "喜欢按钮"

fun likeButtonLabel(liked: Boolean): String =
    if (liked) "$LikeButtonLabel 当前已加入喜欢" else "$LikeButtonLabel 当前未加入喜欢"

const val RescanButtonLabel: String = "重新扫描"

fun rescanButtonLabel(rescanning: Boolean): String =
    if (rescanning) "$RescanButtonLabel 当前重扫中" else RescanButtonLabel

fun rescanProgressLabel(rescanning: Boolean): String? =
    if (rescanning) "已开始重新扫描" else null

/**
 * 重扫的**一次性**播报：开始一句、结束一句。
 *
 * 为什么要有：按钮自己只是把状态从「重新扫描」变成「重新扫描 当前重扫中」，
 * 但用户点完焦点还在按钮上，不会主动重读；而扫描可能几秒到几十秒，
 * 中间没有任何反馈 —— 听起来就是「点了没反应」。
 *
 * 首次组合不播（页面打开时可能本来就在扫，那不算一次新的开始）。
 */
@Composable
fun RescanAnnouncement(rescanning: Boolean) {
    val view = LocalView.current
    val previous = remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(rescanning) {
        val was = previous.value
        previous.value = rescanning
        if (was == null) return@LaunchedEffect
        view.announceForAccessibility(if (rescanning) "已开始重新扫描" else "重新扫描完成")
    }
}

fun pickerRowLabel(
    title: String,
    subtitle: String,
    selectedLabel: String?,
    unselectedLabel: String,
): String = buildList {
    add(title)
    if (subtitle.isNotBlank()) add(subtitle)
    add("当前${selectedLabel ?: unselectedLabel}")
}.joinToString("，")

fun Modifier.a11yRowLabel(text: String): Modifier = this.clearAndSetSemantics {
    contentDescription = text
}

fun qualityOptionLabel(label: String, desc: String?): String =
    if (desc.isNullOrBlank()) label else "$label，$desc"

const val PlayModeButtonLabel: String = "播放模式"

fun loopModeA11yLabel(modeName: String, nextName: String): String =
    "$PlayModeButtonLabel，$modeName，点按切换为$nextName"

const val ExpandedStateOn: String = "已展开"
const val ExpandedStateOff: String = "已收起"
const val SwitchStateOn: String = "已开启"
const val SwitchStateOff: String = "已关闭"

fun switchRowName(label: String, subtitle: String?): String =
    if (subtitle.isNullOrBlank()) label else "$label，$subtitle"

fun switchRowState(checked: Boolean): String =
    if (checked) SwitchStateOn else SwitchStateOff

fun Modifier.switchRowSemantics(label: String, subtitle: String?, checked: Boolean): Modifier =
    this.clearAndSetSemantics {
        contentDescription = switchRowName(label, subtitle)
        stateDescription = switchRowState(checked)
    }

fun Modifier.switchNodeSemantics(label: String, checked: Boolean): Modifier =
    this.semantics {
        contentDescription = label
        stateDescription = switchRowState(checked)
    }

const val PlayPauseLabel: String = "播放暂停按钮"

const val ProgressBarLabel: String = "播放进度"

fun Modifier.playPauseSemantics(): Modifier = this.semantics {
    contentDescription = PlayPauseLabel
}

@Composable
fun SelectionModeAnnouncement(active: Boolean) {
    val view = LocalView.current
    LaunchedEffect(active) {
        if (active) view.announceForAccessibility("已进入多选模式")
    }
}

@Composable
fun PageOpenedAnnouncement(title: String?) {
    AnnounceText(title?.takeIf { it.isNotBlank() }?.let { "已打开$it" })
}

fun pageEnteredLabel(kind: String, title: String): String =
    if (title.isBlank()) "正在打开${kind}页面" else "已进入${kind}页面，$title"

@Composable
fun PageEnteredAnnouncement(kind: String, title: String) {
    AnnounceText(pageEnteredLabel(kind, title))
}

@Composable
fun AnnounceText(text: String?) {
    val view = LocalView.current
    LaunchedEffect(text) {
        if (!text.isNullOrBlank()) view.announceForAccessibility(text)
    }
}

@Composable
fun OverlayOpenedAnnouncement(visible: Boolean, title: String) {
    val view = LocalView.current
    LaunchedEffect(visible) {
        if (visible) view.announceForAccessibility("已打开$title")
    }
}

@Composable
fun ExpandAnnouncement(expanded: Boolean, title: String) {
    val view = LocalView.current
    LaunchedEffect(expanded) {
        if (expanded) view.announceForAccessibility("已展开$title")
    }
}

fun songRowLabel(title: String, artist: String): String = buildString {
    append("歌曲标题 ")
    append(title.ifBlank { "未知" })
    if (artist.isNotBlank()) {
        append("，歌手 ")
        append(artist)
    }
}

fun spokenDuration(seconds: Int): String {
    if (seconds <= 0) return ""
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return buildString {
        if (h > 0) append(h).append(" 小时 ")
        if (m > 0) append(m).append(" 分 ")
        if (s > 0 || (h == 0 && m == 0)) append(s).append(" 秒")
    }.trim()
}

fun spokenProgress(positionSeconds: Int, durationSeconds: Int): String =
    spokenDuration(positionSeconds).ifEmpty { "0 秒" } +
        "，共 " +
        spokenDuration(durationSeconds).ifEmpty { "0 秒" }

private val MmSsPattern = Regex("(\\d+):(\\d{2})")

fun speakDurations(text: String): String = MmSsPattern.replace(text) { m ->
    val minutes = m.groupValues[1].toInt()
    val seconds = m.groupValues[2].toInt()
    spokenDuration(minutes * 60 + seconds)
}

fun dropdownRowLabel(label: String, value: String): String = "$label，当前 $value"

fun countryPickerLabel(name: String, code: String): String = buildString {
    append("地区选择，当前地区：")
    if (name.isNotBlank()) append(name).append(' ')
    append(code.uppercase())
}

private fun spokenDecimal(value: Float, digits: Int): String =
    if (value == value.toInt().toFloat()) value.toInt().toString()
    else String.format(Locale.US, "%.${digits}f", value)

fun spokenGainDb(value: Float): String {
    val rounded = (value * 10f).toInt() / 10f
    val magnitude = abs(rounded)
    val text = spokenDecimal(magnitude, 1)
    return when {
        rounded > 0f -> "提升 $text 分贝"
        rounded < 0f -> "衰减 $text 分贝"
        else -> "0 分贝"
    }
}

fun spokenFrequency(hz: Float): String {
    if (hz <= 0f) return ""
    return if (hz >= 1000f) "${spokenDecimal(hz / 1000f, 1)} 千赫兹" else "${spokenDecimal(hz, 0)} 赫兹"
}

fun songRowA11yLabel(
    title: String,
    artist: String,
    album: String? = null,
    index: Int? = null,
    extra: String? = null,
    playing: Boolean = false,
    selecting: Boolean = false,
    selected: Boolean = false,
): String {
    val safeTitle = title.ifBlank { "未知" }
    if (!selecting && playing) return "$PlaybackStatePlaying $safeTitle"
    return buildList {
        add(
            if (selecting) {
                if (selected) SelectedStateOn else SelectedStateOff
            } else {
                PlaybackStateIdle
            },
        )
        if (index != null && index >= 0) add("第 ${index + 1} 首")
        add("歌曲标题 $safeTitle")
        if (artist.isNotBlank()) add("歌手 $artist")
        if (!album.isNullOrBlank()) add("专辑 $album")
        if (!extra.isNullOrBlank()) add(speakDurations(extra))
    }.joinToString("，")
}
