package com.annieplayer.annie_music.kt.features.settings

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import com.annieplayer.annie_music.kt.ui.theme.logicalSize
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.annieplayer.annie_music.kt.core.audio.AudioDirectProbe
import com.annieplayer.annie_music.kt.core.audio.DsdFormatProbe
import com.annieplayer.annie_music.kt.widgets.AppSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 「输出能力（实测）」—— 本机**真的**能做到什么。
 *
 * 全部数据来自 [AudioDirectProbe.report]：设备声明率、`AudioFormat` 可建档、
 * 真建轨实测（>192k）、AAudio 独占矩阵、最近一次播放失败。
 *
 * ## 曾经这里是「本机直通能力」
 *
 * 那一版大半篇幅在列"哪种编码能建 offload 轨"。**offload 直通功能已整条删除**，
 * 于是那批行（编码×采样率、策略声明、API 不可达、兜底候选）一起没了 ——
 * 面板只保留仍然有意义、且**能验证**的那几行。
 *
 * 定位是"状态快照"，事件流在「日志诊断」页。
 */
@Composable
fun OutputCapabilitiesSheet(
    visible: Boolean,
    onClose: () -> Unit,
) {
    AppSheet(
        visible = visible,
        title = "输出能力（实测）",
        onClose = onClose,
        // 从设置页打开的纯信息面板，底下没有迷你播放条 → 不预留那 100dp
        reserveBottomInset = false,
    ) {
        // 打开时取快照；「重新探测」会重跑并刷新
        var reload by remember { mutableIntStateOf(0) }
        var probing by remember { mutableStateOf(false) }
        val rows = remember(visible, reload) {
            if (visible) AudioDirectProbe.report() else emptyList()
        }
        val screenH = logicalSize().height
        val cap = (screenH * 0.6f - 130.dp).coerceAtLeast(200.dp)
        val scroll = rememberScrollState()
        val context = LocalContext.current
        val usbText = produceState(initialValue = "读取中…", visible, reload) {
            value = if (visible) withContext(Dispatchers.IO) { usbDirectReport(context) } else ""
        }
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
            ) {
                Text(
                    text = if (probing) "探测中…" else "重新探测",
                    color = Color.White.copy(alpha = if (probing) 0.45f else 0.8f),
                    fontSize = 13.sp,
                    modifier = Modifier.clickable(enabled = !probing) {
                        probing = true
                        // direct 端口的占用状态会变，DSD 建轨结论必须跟着重跑
                        DsdFormatProbe.invalidate()
                        AudioDirectProbe.reprobeAsync {
                            probing = false
                            reload++
                        }
                    },
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "刷新",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 13.sp,
                    modifier = Modifier.clickable { reload++ },
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = cap)
                    // 点击事件就地吃掉：否则会穿透到 scrim，一碰就把面板关掉
                    .pointerInput(Unit) { detectTapGestures { } }
                    .verticalScroll(scroll)
                    .padding(start = 16.dp, end = 24.dp, bottom = 12.dp),
            ) {
                CapabilitySection("探测结论")
                if (rows.isEmpty()) {
                    Text(
                        text = "还没有探测结果",
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 14.sp,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
                rows.forEach { (label, value) ->
                    CapabilityRow(label = label, value = value)
                }
                CapabilityDivider()
                CapabilitySection("USB 独占")
                CapabilityBlock(value = usbText.value)
            }
        }
    }
}

@Composable
private fun CapabilitySection(title: String) {
    Text(
        text = title,
        color = Color.White.copy(alpha = 0.72f),
        fontSize = 12.5.sp,
        modifier = Modifier.padding(top = 2.dp, bottom = 2.dp),
    )
}

@Composable
private fun CapabilityRow(label: String, value: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.50f),
            fontSize = 11.5.sp,
        )
        Text(
            text = value,
            color = Color.White.copy(alpha = 0.94f),
            fontSize = 14.sp,
            lineHeight = 20.sp,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

@Composable
private fun CapabilityBlock(value: String) {
    Text(
        text = value,
        color = Color.White.copy(alpha = 0.86f),
        fontSize = 13.sp,
        lineHeight = 19.sp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 4.dp),
    )
}

@Composable
private fun CapabilityDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .height(1.dp)
            .background(Color.White.copy(alpha = 0.07f)),
    )
}

private fun usbDirectReport(context: Context): String {
    val devices = runCatching { dev.usbdac.UsbDac.attachedDacs(context) }.getOrDefault(emptyList())
    if (devices.isEmpty()) return "未检测到 USB 音频设备"
    return devices.joinToString("\n") { device ->
        val title = listOfNotNull(device.manufacturerName, device.productName)
            .joinToString(" ")
            .ifEmpty { device.deviceName }
        val granted = runCatching { dev.usbdac.UsbDac.hasPermission(context, device) }.getOrDefault(false)
        val body = if (granted) {
            runCatching { device.configurations }
                .getOrDefault(emptyList())
                .joinToString("\n") { cfg ->
                    "config ${cfg.id} · 播放=${if (cfg.hasPlayback) "有" else "无"} · 录音=${if (cfg.hasCapture) "有" else "无"}"
                }
                .ifBlank { "（没有配置信息）" }
        } else {
            "未授权（播放时申请）"
        }
        val probed = usbdacProbeBlock(context, device)
        if (probed == null) "$title\n$body" else "$title\n$body\n$probed"
    }
}

private fun usbdacProbeBlock(context: Context, device: dev.usbdac.DacDeviceInfo): String? {
    val prefs = runCatching {
        context.getSharedPreferences("usbdac-caps", Context.MODE_PRIVATE)
    }.getOrNull() ?: return null
    val raw = runCatching {
        prefs.getString("probe:" + device.vendorId + ":" + device.productId, null)
    }.getOrNull() ?: return null
    val record = runCatching {
        com.annieplayer.annie_music.kt.core.audio.UsbdacProbeCodec.decode(raw)
    }.getOrNull() ?: return null
    val pcm = record.pcmRates.sorted().joinToString("/") {
        com.annieplayer.annie_music.kt.core.audio.usbdacProbePcmLabel(it)
    }.ifEmpty { "-" }
    val native = record.nativeBitRates.sorted().joinToString("/") {
        com.annieplayer.annie_music.kt.core.audio.usbdacProbeDsdLabel(it)
    }.ifEmpty { "-" }
    val dop = record.dopOpenOk.sorted().joinToString("/") {
        com.annieplayer.annie_music.kt.core.audio.usbdacProbeDsdLabel(it)
    }.ifEmpty { "-" }
    val heard = if (record.dopHeardKnown) {
        record.dopHeard.sorted().joinToString("/") {
            com.annieplayer.annie_music.kt.core.audio.usbdacProbeDsdLabel(it)
        }.ifEmpty { "-" }
    } else {
        "未验证"
    }
    val variants = record.nativeVariants.entries.sortedBy { it.key }.joinToString("/") {
        com.annieplayer.annie_music.kt.core.audio.usbdacProbeDsdLabel(it.key) + "@" + it.value.label
    }.ifEmpty { "-" }
    return "实测 UAC" + record.uacVersion + " · " + record.pcm16.size + " 档 16bit · " +
        record.pcm24.size + " 档 24bit" +
        "\nPCM " + pcm +
        "\nnative " + native + "（" + variants + "）" +
        "\nDoP 开流 " + dop + " · 出声 " + heard
}
