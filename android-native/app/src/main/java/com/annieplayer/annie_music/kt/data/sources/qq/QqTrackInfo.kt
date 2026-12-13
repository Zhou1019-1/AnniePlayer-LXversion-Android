package com.annieplayer.annie_music.kt.data.sources.qq

import com.annieplayer.annie_music.kt.data.model.Quality
import com.annieplayer.annie_music.kt.data.model.Song
import com.annieplayer.annie_music.kt.data.network.anyToJsonElement
import com.annieplayer.annie_music.kt.data.network.json
import com.annieplayer.annie_music.kt.data.network.jsonElementToAny

internal data class QqFileSizes(
    val flac: Long = 0L,
    val hires: Long = 0L,
    val mp3_320: Long = 0L,
    val mp3_128: Long = 0L,
)

private const val QqTrackInfoBatchSize = 20

internal suspend fun fetchQQTrackFiles(mids: List<String>): Map<String, QqFileSizes> {
    if (mids.isEmpty()) return emptyMap()
    val out = HashMap<String, QqFileSizes>(mids.size)
    for (chunk in mids.chunked(QqTrackInfoBatchSize)) {
        val payload = mapOf(
            "comm" to qqComm(),
            "req_0" to mapOf(
                "module" to "music.trackInfo.UniformRuleCtrl",
                "method" to "CgiGetTrackInfo",
                "param" to mapOf(
                    "ctx" to 0,
                    "client" to 1,
                    "types" to List(chunk.size) { 0 },
                    "modify_stamp" to List(chunk.size) { 0 },
                    "mids" to chunk,
                ),
            ),
        )
        val text = runCatching { qqAg1Post(anyToJsonElement(payload).toString()) }.getOrNull()
        if (text.isNullOrEmpty()) continue
        val root = runCatching { jsonElementToAny(json.parseToJsonElement(text)) }.getOrNull() as? Map<*, *>
            ?: continue
        val req0 = root["req_0"] as? Map<*, *> ?: continue
        val data = req0["data"] as? Map<*, *> ?: continue
        val tracks = data["tracks"] as? List<*> ?: continue
        for (item in tracks) {
            val track = item as? Map<*, *> ?: continue
            val mid = (track["mid"] ?: "").toString()
            if (mid.isEmpty()) continue
            val file = track["file"] as? Map<*, *> ?: continue
            out[mid] = QqFileSizes(
                flac = maxOf(_qqFileSize(file["size_flac"]), _qqSizeNew(file, 8)),
                hires = _qqFileSize(file["size_hires"]),
                mp3_320 = maxOf(_qqFileSize(file["size_320mp3"]), _qqSizeNew(file, 3)),
                mp3_128 = _qqFileSize(file["size_128mp3"]),
            )
        }
    }
    return out
}

internal suspend fun enrichQQQualities(songs: List<Song>): List<Song> {
    if (songs.isEmpty()) return songs
    val targets = songs.filter { Quality.flac !in it.qualities && Quality.hires !in it.qualities }
    if (targets.isEmpty()) return songs
    val files = runCatching {
        fetchQQTrackFiles(targets.map { it.id.removePrefix("qq:") })
    }.getOrDefault(emptyMap())
    if (files.isEmpty()) return songs
    return songs.map { song ->
        val sizes = files[song.id.removePrefix("qq:")] ?: return@map song
        if (sizes.flac <= 0L && sizes.hires <= 0L && sizes.mp3_320 <= 0L) return@map song
        val qualities = ArrayList<Quality>(4)
        if (sizes.hires > 0L) qualities.add(Quality.hires)
        if (sizes.flac > 0L) qualities.add(Quality.flac)
        if (sizes.mp3_320 > 0L) qualities.add(Quality.k320k)
        if (qualities.isEmpty()) qualities.add(Quality.k128k)
        val merged = HashMap<Quality, Long>(song.qualitySizes)
        if (sizes.hires > 0L) merged[Quality.hires] = sizes.hires
        if (sizes.flac > 0L) merged[Quality.flac] = sizes.flac
        if (sizes.mp3_320 > 0L) merged[Quality.k320k] = sizes.mp3_320
        if (sizes.mp3_128 > 0L) merged[Quality.k128k] = sizes.mp3_128
        song.copy(qualities = qualities, qualitySizes = merged)
    }
}

private fun _qqFileSize(value: Any?): Long = when (value) {
    is Number -> value.toLong()
    is String -> value.trim().toLongOrNull() ?: 0L
    else -> 0L
}

private fun _qqSizeNew(file: Map<*, *>, index: Int): Long {
    val arr = file["size_new"] as? List<*> ?: return 0L
    return _qqFileSize(arr.getOrNull(index))
}
