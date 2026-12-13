package com.annieplayer.annie_music.kt.core.audio.ffmpeg

import com.annieplayer.annie_music.kt.data.model.AudioInfo

internal fun sourceAudioInfo(
    mime: String?,
    sampleRate: Int,
    bitrate: Int,
    initializationData: ByteArray?,
): AudioInfo = AudioInfo(
    codec = codecLabelOfMime(mime),
    bitDepth = when (mime?.lowercase()) {
        "audio/flac", "audio/x-flac" -> flacBitDepthOf(initializationData)
        "audio/alac", "audio/x-alac" -> alacBitDepthOf(initializationData)
        else -> 0
    },
    sampleRate = sampleRate.coerceAtLeast(0),
    bitrate = bitrate.coerceAtLeast(0),
)

internal fun codecLabelOfMime(mime: String?): String = when (mime?.lowercase()) {
    "audio/flac", "audio/x-flac" -> "FLAC"
    "audio/alac", "audio/x-alac" -> "ALAC"
    "audio/mp4a-latm", "audio/aac" -> "AAC"
    "audio/mpeg" -> "MP3"
    "audio/ac3" -> "AC3"
    "audio/eac3", "audio/eac3-joc" -> "EAC3"
    "audio/opus" -> "OPUS"
    "audio/vorbis" -> "VORBIS"
    "audio/true-hd" -> "TRUEHD"
    "audio/vnd.dts", "audio/vnd.dts.hd" -> "DTS"
    "audio/raw" -> "PCM"
    else -> mime?.substringAfterLast('/')?.uppercase().orEmpty()
}

internal fun fillMissingAudioInfo(base: AudioInfo?, extra: AudioInfo?): AudioInfo {
    val from = extra ?: AudioInfo()
    val onto = base ?: AudioInfo()
    return AudioInfo(
        codec = onto.codec.ifEmpty { from.codec },
        bitDepth = if (onto.bitDepth > 0) onto.bitDepth else from.bitDepth,
        sampleRate = if (onto.sampleRate > 0) onto.sampleRate else from.sampleRate,
        bitrate = if (onto.bitrate > 0) onto.bitrate else from.bitrate,
        replayGainDb = if (onto.replayGainDb != 0f) onto.replayGainDb else from.replayGainDb,
    )
}
