package com.annieplayer.annie_music.kt.core.diagnostics

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.annieplayer.annie_music.kt.core.audio.UsbAudioDirect
import com.annieplayer.annie_music.kt.core.audio.dsp.NativeUacStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DiagnosticsExport {

    fun share(context: Context): String {
        val name = "annie-diag-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
        val text = build(context)
        return runCatching {
            val dir = File(context.cacheDir, "diag")
            dir.mkdirs()
            val file = File(dir, name)
            file.writeText(text)
            val uri = FileProvider.getUriForFile(context, context.packageName + ".diagfiles", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "AnnieMusic 诊断 " + name)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(send, "分享诊断").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
            "已生成 " + name + "，选一个应用发送即可"
        }.getOrElse {
            runCatching {
                writeDownloads(context, name, text) ?: writeAppFiles(context, name, text)
            }.getOrElse { "分享失败：" + it::class.java.simpleName + (it.message?.let { m -> " " + m } ?: "") }
        }
    }

    private fun build(context: Context): String {
        val sb = StringBuilder()
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        sb.appendLine("AnnieMusic 诊断")
        sb.appendLine("导出时间 " + now)
        sb.appendLine(
            "设备 " + Build.MANUFACTURER + " " + Build.MODEL +
                " · Android " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")",
        )
        versionName(context)?.let { sb.appendLine("应用版本 " + it) }
        sb.appendLine()
        sb.appendLine("===== USB 独占 native（最近一次开流 / 失败） =====")
        val detail = NativeUacStream.lastDetail()
        sb.appendLine(if (detail.isBlank()) "（无）" else detail.trimEnd())
        sb.appendLine()
        sb.appendLine("===== usbdac 库（直连是否真的开起来了） =====")
        sb.appendLine("库版本 " + runCatching { dev.usbdac.UsbDac.nativeVersion }.getOrElse { "不可用:" + it::class.java.simpleName })
        sb.appendLine("最近一次 " + com.annieplayer.annie_music.kt.core.audio.UsbdacNotes.lastOpenNote.ifBlank { "（无）" })
        sb.appendLine("最近失败 " + com.annieplayer.annie_music.kt.core.audio.UsbdacNotes.lastFailure.ifBlank { "（无）" })
        sb.appendLine()
        sb.appendLine("===== USB 描述符（只读，不 claim 接口） =====")
        sb.appendLine(usbDescriptorSection(context))
        sb.appendLine()
        sb.appendLine("===== 运行日志（新 → 旧） =====")
        RuntimeLog.snapshot().forEach { sb.appendLine("[" + it.tag + "] " + it.message) }
        return sb.toString()
    }

    private fun usbDescriptorSection(context: Context): String {
        val devices = runCatching { UsbAudioDirect.audioDevices(context) }.getOrDefault(emptyList())
        if (devices.isEmpty()) return "（当前没有 USB 音频设备）"
        val sb = StringBuilder()
        for (device in devices) {
            sb.appendLine(
                "设备 vid=0x" + Integer.toHexString(device.vendorId) +
                    " pid=0x" + Integer.toHexString(device.productId) +
                    " · " + device.deviceName,
            )
            val granted = runCatching { UsbAudioDirect.hasPermission(context, device) }.getOrDefault(false)
            if (!granted) {
                sb.appendLine("  未授权，跳过描述符（插上后先在应用内允许一次）")
                continue
            }
            val text = runCatching { UsbAudioDirect.describe(context, device) }.getOrNull()
            sb.appendLine(if (text.isNullOrBlank()) "  （描述符读取失败）" else text.trimEnd())
        }
        return sb.toString().trimEnd()
    }

    private fun versionName(context: Context): String? =
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()

    private fun writeDownloads(context: Context, name: String, text: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } ?: return null
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return "已导出到 下载/" + name
    }

    private fun writeAppFiles(context: Context, name: String, text: String): String {
        val file = File(context.filesDir, name)
        file.writeText(text)
        return "已导出到 " + file.absolutePath
    }
}
