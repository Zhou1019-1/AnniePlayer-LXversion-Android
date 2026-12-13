package com.annieplayer.annie_music.kt.features.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.annieplayer.annie_music.kt.data.model.MusicPlatform
import com.annieplayer.annie_music.kt.data.sources.home.AppleGenreCard
import com.annieplayer.annie_music.kt.data.sources.home.AppleGenreDetail
import com.annieplayer.annie_music.kt.data.sources.home.fetchAppleGenreCards
import com.annieplayer.annie_music.kt.data.sources.home.fetchAppleGenreDetail

class AppleGenreState {

    var platform by mutableStateOf<MusicPlatform?>(null)
        private set

    var scope by mutableStateOf("")
        private set

    var cards by mutableStateOf<List<AppleGenreCard>>(emptyList())
        private set

    var loading by mutableStateOf(false)
        private set

    var loaded by mutableStateOf(false)
        private set

    private var requestSeq: Int = 0

    suspend fun load(
        target: MusicPlatform,
        targetScope: String = "",
        force: Boolean = false,
    ) {
        if (!force && platform == target && scope == targetScope && loaded) return
        val seq = ++requestSeq
        if (force || platform != target || scope != targetScope) cards = emptyList()
        platform = target
        scope = targetScope
        loading = true
        loaded = false
        val result = runCatching { fetchAppleGenreCards() }.getOrDefault(emptyList())
        if (seq != requestSeq) return
        cards = result
        loading = false
        loaded = true
    }
}

class AppleGenreDetailState {

    var curatorId by mutableStateOf("")
        private set

    var detail by mutableStateOf<AppleGenreDetail?>(null)
        private set

    var loading by mutableStateOf(false)
        private set

    private var requestSeq: Int = 0

    suspend fun load(id: String) {
        if (id.isEmpty()) return
        if (curatorId == id && detail != null) return
        val seq = ++requestSeq
        curatorId = id
        detail = null
        loading = true
        val result = runCatching { fetchAppleGenreDetail(id) }.getOrNull()
        if (seq != requestSeq) return
        detail = result
        loading = false
    }
}
