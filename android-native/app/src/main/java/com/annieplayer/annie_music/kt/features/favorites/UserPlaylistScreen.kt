package com.annieplayer.annie_music.kt.features.favorites

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.annieplayer.annie_music.kt.R
import com.annieplayer.annie_music.kt.core.audio.apple.ApplePrefetch
import com.annieplayer.annie_music.kt.core.compose.activityViewModel
import com.annieplayer.annie_music.kt.core.state.DownloadViewModel
import com.annieplayer.annie_music.kt.core.state.FavoriteViewModel
import com.annieplayer.annie_music.kt.core.state.PlayerViewModel
import com.annieplayer.annie_music.kt.core.state.PlaylistDetailData
import com.annieplayer.annie_music.kt.core.state.PlaylistPickerRequest
import com.annieplayer.annie_music.kt.core.state.PlaylistRoute
import com.annieplayer.annie_music.kt.core.state.UiViewModel
import com.annieplayer.annie_music.kt.core.util.downloadQualityFor
import com.annieplayer.annie_music.kt.core.util.enqueueDownload
import com.annieplayer.annie_music.kt.core.util.extractCoverPaletteFromBytes
import com.annieplayer.annie_music.kt.data.PlaylistService
import com.annieplayer.annie_music.kt.data.favorites.FavoriteKeys
import com.annieplayer.annie_music.kt.data.favorites.PlaylistScope
import com.annieplayer.annie_music.kt.data.favorites.UserPlaylist
import com.annieplayer.annie_music.kt.data.favorites.fallbackCover
import com.annieplayer.annie_music.kt.data.favorites.songsNewestFirst
import com.annieplayer.annie_music.kt.data.favorites.mergePlaylistSongs
import com.annieplayer.annie_music.kt.data.local.LocalTrackMeta
import com.annieplayer.annie_music.kt.data.model.MusicPlatform
import com.annieplayer.annie_music.kt.data.model.Quality
import com.annieplayer.annie_music.kt.data.model.Song
import com.annieplayer.annie_music.kt.data.model.DownloadStatus
import com.annieplayer.annie_music.kt.data.playQualityLabelOf
import com.annieplayer.annie_music.kt.features.downloads.batchDownloadQualities
import com.annieplayer.annie_music.kt.features.downloads.downloadOneAndRegister
import com.annieplayer.annie_music.kt.features.library.LocalSongRow
import com.annieplayer.annie_music.kt.ui.theme.AnnieTypography
import com.annieplayer.annie_music.kt.ui.theme.AppColors
import com.annieplayer.annie_music.kt.ui.theme.AppEasing
import com.annieplayer.annie_music.kt.ui.theme.AppFontSize
import com.annieplayer.annie_music.kt.ui.theme.AppFontWeight
import com.annieplayer.annie_music.kt.ui.theme.AppIconSize
import com.annieplayer.annie_music.kt.ui.theme.AppRadius
import com.annieplayer.annie_music.kt.ui.theme.AppSize
import com.annieplayer.annie_music.kt.ui.theme.AppSpacing
import com.annieplayer.annie_music.kt.ui.theme.ColorPalette
import com.annieplayer.annie_music.kt.widgets.CoverPaletteBackdrop
import com.annieplayer.annie_music.kt.widgets.a11yRowLabel
import com.annieplayer.annie_music.kt.widgets.DetailPlayAllPill
import com.annieplayer.annie_music.kt.widgets.DetailRoundIconButton
import com.annieplayer.annie_music.kt.widgets.DetailTopBar
import com.annieplayer.annie_music.kt.widgets.pageEnteredLabel
import com.annieplayer.annie_music.kt.widgets.DownloadIconPlaceholder
import com.annieplayer.annie_music.kt.widgets.HeaderPillButton
import com.annieplayer.annie_music.kt.widgets.LocalDetailQualityPickerHost
import com.annieplayer.annie_music.kt.widgets.blockTouches
import com.annieplayer.annie_music.kt.widgets.heroCoverFade
import com.annieplayer.annie_music.kt.widgets.MultiSelectDownloadBar
import com.annieplayer.annie_music.kt.widgets.MusicNoteGlyph
import com.annieplayer.annie_music.kt.widgets.QualityPickerSheet
import com.annieplayer.annie_music.kt.widgets.PageTintEffect
import com.annieplayer.annie_music.kt.widgets.ResumePlayingPill
import com.annieplayer.annie_music.kt.widgets.SongTile
import com.annieplayer.annie_music.kt.widgets.SongTrackRow
import com.annieplayer.annie_music.kt.widgets.clickableRipple
import com.annieplayer.annie_music.kt.widgets.LocalSelectionBottomEdge
import com.annieplayer.annie_music.kt.widgets.LocalSelectionDragRegistry
import com.annieplayer.annie_music.kt.widgets.bindTo
import com.annieplayer.annie_music.kt.widgets.TrackReorderHandle
import com.annieplayer.annie_music.kt.widgets.TrackReorderOverlay
import com.annieplayer.annie_music.kt.widgets.TrackReorderSettleWatcher
import com.annieplayer.annie_music.kt.widgets.TrackReorderShift
import com.annieplayer.annie_music.kt.widgets.TrackReorderState
import com.annieplayer.annie_music.kt.widgets.rememberCoverPalette
import com.annieplayer.annie_music.kt.widgets.rememberPlayingRowVisible
import com.annieplayer.annie_music.kt.widgets.rememberSelectionHost
import com.annieplayer.annie_music.kt.widgets.ReorderBridge
import com.annieplayer.annie_music.kt.widgets.selectPillFill
import com.annieplayer.annie_music.kt.widgets.SelectionHostActions
import com.annieplayer.annie_music.kt.widgets.shortScrollbar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/** 封面 hero 边长 = 屏宽的六成，与在线歌单详情同一比例 */
private const val HeroCoverFraction = 0.58f

/** 排序拖动时的边缘滚动触发带 */
private val ReorderEdgeZone = 72.dp

/** 排序拖动时的边缘滚动上限速度 */
private val ReorderScrollSpeed = 900.dp

private fun mmssText(seconds: Int): String = "%d:%02d".format(seconds / 60, seconds % 60)

/**
 * **自建播放列表详情**（`UserPlaylistRoute` 渲染它）。
 *
 * 布局与「收藏的在线歌单」详情对齐：大封面 hero + 名称 + `N 首` + 动作行 + 曲目列表。
 * 差别只有四处：
 * 1. 没有爱心，换成**删除**（删整个歌单，二次确认）；
 * 2. 右上角是 `+` → 链接导入（只往**这个歌单**里写，不再走"加入收藏"）；
 * 3. 多选 + 批量下载（音质面板交给宿主，见下）；
 * 4. 曲目行的 ⋮ 里将来会多一项「从本歌单移除」。
 *
 * ## 为什么收 id 不收对象
 * 歌单是可编辑的：路由里存一份快照，导入之后返回上一层再进来看到的就是旧的。
 * 这里每次从 `FavoriteViewModel.snapshot` 现取。
 *
 * ## 音质面板必须交给宿主
 * 页面内联渲染会被常驻迷你播放条压住（AGENTS.md §7.7）。所以这里只在组合期读一次
 * 可见性、由 `SideEffect` 把面板写进 `LocalDetailQualityPickerHost` 的槽位。
 */
@Composable
fun UserPlaylistScreen(
    playlistId: String,
    isTop: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    favoriteViewModel: FavoriteViewModel = activityViewModel(),
    playerViewModel: PlayerViewModel = activityViewModel(),
    uiViewModel: UiViewModel = activityViewModel(),
    downloadViewModel: DownloadViewModel = activityViewModel(),
) {
    val snapshot by favoriteViewModel.snapshot.collectAsState()
    val playlist = remember(snapshot, playlistId) {
        snapshot.userPlaylists.firstOrNull { it.id == playlistId }
    }
    val songs = remember(playlist) { playlist?.songsNewestFirst.orEmpty() }
    // 队列用曲库的实时对象（自建歌单里可能有本地歌，理由同「我喜欢」）
    val liveSongs = rememberLiveSongs(songs)
    val playback by playerViewModel.state.collectAsState()
    val tasks by downloadViewModel.state.collectAsState()

    val selection = rememberSelectionHost(isTop)
    val selectMode = selection.active
    val selectedIds = selection.ids
    var batchPickerVisible by remember { mutableStateOf(false) }
    var batchDownloading by remember { mutableStateOf(false) }
    var batchProgress by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    var importVisible by remember { mutableStateOf(false) }
    var importLink by remember { mutableStateOf("") }

    // 面板收起时把多选状态复位，避免删完歌单又打开另一个还是多选态
    LaunchedEffect(playlistId) {
        selection.exit()
    }

    fun toggleSelect(id: String) {
        selection.toggle(id)
    }

    val heroCoverBytes = remember(snapshot, playlistId) {
        if (playlistId.isEmpty()) null else favoriteViewModel.playlistCover(playlistId)
    }
    val fallbackCoverUrl = remember(snapshot, playlistId) { playlist?.fallbackCover.orEmpty() }
    val urlPalette = rememberCoverPalette(fallbackCoverUrl)
    var bytesPalette by remember(playlistId) { mutableStateOf<ColorPalette?>(null) }
    LaunchedEffect(heroCoverBytes) {
        val bytes = heroCoverBytes
        bytesPalette = if (bytes == null || bytes.isEmpty()) {
            null
        } else {
            extractCoverPaletteFromBytes(bytes)
        }
    }
    val coverPalette = bytesPalette ?: urlPalette
    PageTintEffect(uiViewModel, coverPalette, coverUrl = fallbackCoverUrl)
    val heroListState = rememberLazyListState()

    val rowPx = with(LocalDensity.current) { AppSize.detailRowHeight.toPx() }
    val topGapPx = with(LocalDensity.current) { 16.dp.toPx() }
    val bottomGapPx = with(LocalDensity.current) { 16.dp.toPx() }
    var pendingAnchor by remember { mutableStateOf<IntArray?>(null) }

    LaunchedEffect(songs, pendingAnchor) {
        val anchor = pendingAnchor ?: return@LaunchedEffect
        pendingAnchor = null
        heroListState.requestScrollToItem(anchor[0], anchor[1])
    }
    val topBarBottomPx = remember { mutableFloatStateOf(0f) }
    val bottomEdge = LocalSelectionBottomEdge.current
    val dragRegistry = LocalSelectionDragRegistry.current
    val screenHeightPx = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.height.toFloat()
    }

    val reorder = remember {
        TrackReorderState(
            rowHeightPx = rowPx,
            clampTop = { dragRegistry?.band()?.top ?: 0f },
            clampBottom = { bottomEdge.px ?: screenHeightPx },
        )
    }
    TrackReorderSettleWatcher(reorder)
    val reorderBridge = reorder.bindTo(songs.size) { from, to ->
        pendingAnchor = intArrayOf(
            heroListState.firstVisibleItemIndex,
            heroListState.firstVisibleItemScrollOffset,
        )
        val next = songs.toMutableList().apply { add(to, removeAt(from)) }
        favoriteViewModel.reorderUserPlaylist(playlistId, next)
    }
    reorderBridge.scrollBy = { delta -> heroListState.dispatchRawDelta(delta) }
    reorderBridge.topEdge = { topBarBottomPx.floatValue + topGapPx }
    reorderBridge.bottomEdge = { (bottomEdge.px ?: screenHeightPx) - bottomGapPx }
    reorderBridge.scrollBy = { delta -> heroListState.dispatchRawDelta(delta) }
    reorderBridge.topEdge = { topBarBottomPx.floatValue + topGapPx }
    reorderBridge.bottomEdge = { (bottomEdge.px ?: screenHeightPx) - bottomGapPx }

    SideEffect { dragRegistry?.reorder = reorderBridge }
    DisposableEffect(dragRegistry, reorderBridge) {
        onDispose {
            if (dragRegistry?.reorder === reorderBridge) dragRegistry.reorder = null
        }
    }

    val resumeScope = rememberCoroutineScope()
    val playingRowIndex = remember(songs, playback.currentSong?.id) {
        val cur = playback.currentSong?.id
        if (cur.isNullOrEmpty()) null else songs.indexOfFirst { it.id == cur }.takeIf { it >= 0 }
    }
    val playingRowVisible = rememberPlayingRowVisible(heroListState, playingRowIndex)
    val selectFill = selectPillFill(coverPalette)

    suspend fun batchDownload(quality: Quality) {
        batchPickerVisible = false
        batchDownloading = true
        val target = songs.filter { selectedIds.contains(it.id) }
        for (s in target) downloadViewModel.addTask(s, downloadQualityFor(s, quality))
        var index = 0
        for (song in target) {
            index++
            batchProgress = "$index/${target.size} ${song.title}"
            // 前置预备：把后面几首的清单请求提前打掉（Apple session 串行，只能靠重叠）
            ApplePrefetch.ahead(target.drop(index), quality)
            downloadOneAndRegister(
                downloadViewModel = downloadViewModel,
                playerViewModel = playerViewModel,
                song = song,
                quality = downloadQualityFor(song, quality),
                onProgress = { p ->
                    downloadViewModel.updateProgress(song.id, (p * 100).coerceIn(0.0, 100.0))
                },
            )
        }
        // 批量结束：丢掉没开始的预热（正在跑的那首随它跑完，Apple session 不能中途打断）
        ApplePrefetch.drain()
        batchDownloading = false
        batchProgress = ""
        selection.exit()
    }

    Box(modifier = modifier.fillMaxSize()) {
        CoverPaletteBackdrop(
            coverUrl = "playlist:$playlistId",
            palette = coverPalette,
            modifier = Modifier.fillMaxSize(),
        )
        val density = LocalDensity.current
        var heroHeightPx by remember { mutableStateOf(0) }
        var barBottomPx by remember { mutableStateOf(0) }
        LaunchedEffect(barBottomPx) {
            topBarBottomPx.floatValue = barBottomPx.toFloat()
        }
        val heroOffset by remember(heroListState, heroHeightPx) {
            derivedStateOf {
                val first = heroListState.layoutInfo.visibleItemsInfo.firstOrNull()
                if (first == null) 0 else (-first.offset).coerceIn(0, heroHeightPx)
            }
        }
        Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (playlist == null) {
                    FavEmptyHint(text = "这个播放列表已经不在了")
                    return@Box
                }
                LazyColumn(
                    state = heroListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .shortScrollbar(heroListState)
                        .drawWithContent {
                            clipRect(0f, barBottomPx.toFloat(), size.width, size.height) {
                                this@drawWithContent.drawContent()
                            }
                        },
                    contentPadding = PaddingValues(
                        top = with(density) { heroHeightPx.toDp() },
                        bottom = if (selectMode) {
                            // 多选下载条要压在底栏之上，列表末项别被它盖住
                            AppSpacing.listBottomInset + 56.dp
                        } else {
                            AppSpacing.listBottomInset
                        },
                    ),
                ) {
                    if (songs.isEmpty()) {
                        item(key = "empty") {
                            FavEmptyHint(
                                text = if (playlist.scope == PlaylistScope.online) {
                                    "这个播放列表还是空的\n点右上角 + 从链接导入"
                                } else {
                                    "这个播放列表还是空的"
                                },
                            )
                        }
                    }
                    itemsIndexed(songs, key = { _, s -> "${s.platform}:${s.id}" }) { index, song ->
                        val isDragged = index == reorder.from
                        val shift = TrackReorderShift(reorder, index)
                        val localMeta = if (song.platform == MusicPlatform.local) {
                            localLibraryMetaOf(song)
                        } else {
                            null
                        }
                        PlaylistSongRow(
                            song = song,
                            index = index,
                            playing = playback.currentSong?.id == song.id &&
                                playback.currentSong?.platform == song.platform,
                            playingTint = coverPalette.readablePrimary(),
                            selectMode = selectMode,
                            selected = selectedIds.contains(song.id),
                            dragging = isDragged,
                            downloadStatus = tasks[song.id]?.status,
                            leading = if (!selectMode) {
                                null
                            } else {
                                { TrackReorderHandle(index = index, dragging = isDragged) }
                            },
                            onClick = { playerViewModel.setQueue(liveSongs, index) },
                            onMore = {
                                uiViewModel.setSongActionsVisible(
                                    true,
                                    localMeta?.toSong() ?: song,
                                    playlistId,
                                )
                            },
                            onToggleSelect = { toggleSelect(song.id) },
                            modifier = Modifier
                                .zIndex(if (isDragged) 1f else 0f)
                                .graphicsLayer {
                                    translationY = if (isDragged) reorder.offset else shift
                                    alpha = if (isDragged) 0f else 1f
                                },
                        )
                    }
                }
                if (selectMode && playlist?.scope == PlaylistScope.online) {
                    MultiSelectDownloadBar(
                        selectedCount = selectedIds.size,
                        total = songs.size,
                        downloading = batchDownloading,
                        progressText = batchProgress,
                        onDownload = { if (selectedIds.isNotEmpty()) batchPickerVisible = true },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }

                TrackReorderOverlay(reorder, songs.size) { overlayIndex ->
                    val overlaySong = songs.getOrNull(overlayIndex) ?: return@TrackReorderOverlay
                    PlaylistSongRow(
                        song = overlaySong,
                        index = overlayIndex,
                        playing = playback.currentSong?.id == overlaySong.id &&
                            playback.currentSong?.platform == overlaySong.platform,
                        playingTint = coverPalette.readablePrimary(),
                        selectMode = selectMode,
                        selected = selectedIds.contains(overlaySong.id),
                        dragging = true,
                        downloadStatus = tasks[overlaySong.id]?.status,
                        leading = { TrackReorderHandle(index = overlayIndex, dragging = true) },
                        onClick = {},
                        onMore = {},
                        onToggleSelect = {},
                    )
                }

                if (!selectMode) {
                    val resumeIndex = playingRowIndex
                    ResumePlayingPill(
                        visible = resumeIndex != null && !playingRowVisible,
                        palette = coverPalette,
                        onClick = {
                            if (resumeIndex != null) {
                                resumeScope.launch { heroListState.animateScrollToItem(resumeIndex) }
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(
                                end = AppSpacing.sp16,
                                bottom = AppSpacing.bottomBarInset + AppSpacing.sp12,
                            ),
                    )
                }
            }

        // ── 批量音质面板：交给宿主渲染（迷你播放条之上） ──
        val pickerHost = LocalDetailQualityPickerHost.current
        val pickerOwner = remember { Any() }
        val selectedSongs = songs.filter { selectedIds.contains(it.id) }
        val pickerPanel: @Composable () -> Unit = {
            QualityPickerSheet(
                visible = batchPickerVisible,
                qualities = batchDownloadQualities(selectedSongs),
                sizeOf = { q ->
                    if (selectedSongs.size == 1) selectedSongs.first().qualitySizes[q] else null
                },
                labelOf = { q ->
                    val platforms = selectedSongs.map { it.platform }.distinct()
                    if (platforms.size == 1) playQualityLabelOf(platforms.first(), q) else q.label
                },
                onSelect = { q ->
                    // 跑在全局串行队列上：弹窗一关作用域就作废
                    enqueueDownload("userPlaylist_batch_" + System.currentTimeMillis()) { batchDownload(q) }
                },
                onCancel = { batchPickerVisible = false },
            )
        }
        if (pickerHost == null) {
            pickerPanel()
        } else {
            // 可见性必须在组合期读一次（`SideEffect` 里的读取不建立组合依赖）
            val pickerOpen = batchPickerVisible
            SideEffect { if (pickerOpen) pickerHost.show(pickerOwner, pickerPanel) }
            DisposableEffect(pickerOwner) {
                onDispose { pickerHost.clear(pickerOwner) }
            }
        }

        // ── 链接导入：只往这个歌单里写 ──
        PlaylistImportDialog(
            visible = importVisible,
            link = importLink,
            onLinkChange = { importLink = it },
            onDismiss = { importVisible = false },
            onView = { ref ->
                uiViewModel.pushRoute(
                    PlaylistRoute(PlaylistDetailData(id = ref.id, platform = ref.platform.name)),
                )
            },
            onImport = { ref ->
                val result = PlaylistService.fetchPlaylist(ref.platform, ref.id)
                when {
                    result == null -> "获取歌单失败，检查链接或网络"
                    playlist == null -> "播放列表已不存在"
                    else -> {
                        // 整份算好再写一次库（一个事务）：逐首 append 会是 800 次写 + 800 次 reload
                        val merged = mergePlaylistSongs(playlist.songs, result.songs)
                        favoriteViewModel.saveUserPlaylist(playlist.copy(songs = merged))
                        null
                    }
                }
            },
        )

        // ── 删除确认 ──
        if (confirmDelete && playlist != null) {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text(text = "删除播放列表？", style = AnnieTypography.dialogTitle) },
                text = {
                    Text(
                        text = "「${playlist.name}」将从收藏库移除，里面的歌曲不会被删除。",
                        color = AppColors.white70,
                        fontSize = AppFontSize.base,
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirmDelete = false
                        favoriteViewModel.deleteUserPlaylist(playlist.id)
                        onClose()
                    }) {
                        Text(
                            text = "删除",
                            color = AppColors.danger,
                            fontWeight = AppFontWeight.semiBold,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDelete = false }) {
                        Text(text = "取消", color = AppColors.textTertiary)
                    }
                },
                containerColor = AppColors.surface,
            )
        }
            }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(0, -heroOffset) }
                .graphicsLayer { alpha = heroCoverFade(heroOffset, heroHeightPx) },
        ) {
            playlist?.let { live ->
                UserPlaylistHero(
                    playlist = live,
                    // 自选封面存在 SQLite 里（BLOB），不走 URL
                    coverBytes = heroCoverBytes,
                    onPlayAll = {
                        if (liveSongs.isNotEmpty()) {
                            playerViewModel.setQueue(liveSongs, 0)
                        }
                    },
                    onShuffleAll = {
                        if (liveSongs.isNotEmpty()) {
                            playerViewModel.setQueue(liveSongs, liveSongs.indices.random())
                        }
                    },
                    selectMode = selectMode,
                    selectedCount = selectedIds.size,
                    onAddToPlaylist = {
                        val picked = songs.filter { selectedIds.contains(it.id) }
                        if (picked.isNotEmpty()) {
                            uiViewModel.openPlaylistPicker(
                                PlaylistPickerRequest(songs = picked, scope = PlaylistScope.local),
                            )
                        }
                    },
                    onDeleteSelected = {
                        val picked = songs.filter { selectedIds.contains(it.id) }
                        if (picked.isNotEmpty()) {
                            favoriteViewModel.removeSongsFromUserPlaylist(playlistId, picked)
                            selection.exit()
                        }
                    },
                    modifier = Modifier.onSizeChanged { heroHeightPx = it.height },
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .blockTouches()
                .onSizeChanged { barBottomPx = it.height }
                .statusBarsPadding(),
        ) {
            DetailTopBar(
                onClose = onClose,
                topInset = false,
                announceAs = pageEnteredLabel("歌单", playlist?.name.orEmpty()),
                leading = {
                Box(
                    modifier = Modifier
                        .clickableRipple { confirmDelete = true }
                        .padding(AppSpacing.sp4),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "删除播放列表",
                        tint = AppColors.white,
                        modifier = Modifier.size(AppIconSize.icon20),
                    )
                }
            },
            actions = {
                    SelectionHostActions(
                        state = selection,
                        allIds = songs.map { it.id },
                        palette = coverPalette,
                        leading = if (playlist?.scope == PlaylistScope.local &&
                            selectedIds.isNotEmpty()
                        ) {
                            {
                                HeaderPillButton(
                                    label = "移除",
                                    onClick = {
                                        val picked = songs.filter { selectedIds.contains(it.id) }
                                        if (picked.isNotEmpty()) {
                                            favoriteViewModel.removeSongsFromUserPlaylist(
                                                playlistId,
                                                picked,
                                            )
                                            selection.exit()
                                        }
                                    },
                                    fill = selectFill,
                                )
                            }
                        } else {
                            null
                        },
                    )
                    if (!selectMode && playlist?.scope == PlaylistScope.online) {
                        HeaderPillButton(
                            label = "",
                            onClick = { importVisible = true },
                            fill = selectFill,
                            glyph = {
                                Icon(
                                    painter = painterResource(R.drawable.ic_action_add),
                                    contentDescription = "链接导入",
                                    tint = AppColors.white,
                                    modifier = Modifier.size(AppIconSize.icon20),
                                )
                            },
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun PlaylistSongRow(
    song: Song,
    index: Int,
    playing: Boolean,
    playingTint: androidx.compose.ui.graphics.Color,
    selectMode: Boolean,
    selected: Boolean,
    dragging: Boolean,
    downloadStatus: DownloadStatus?,
    leading: (@Composable () -> Unit)?,
    onClick: () -> Unit,
    onMore: () -> Unit,
    onToggleSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val localMeta = if (song.platform == MusicPlatform.local) localLibraryMetaOf(song) else null
    val subtitle = if (localMeta != null) {
        listOfNotNull(
            localMeta.artistDisplay.takeIf { it.isNotBlank() },
            localMeta.album.takeIf { it.isNotBlank() && it != localMeta.folderName },
        ).joinToString(" · ").ifEmpty { localMeta.folderName }
    } else {
        listOfNotNull(
            song.artist.takeIf { it.isNotBlank() },
            song.album?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
    }
    SongTrackRow(
        song = song,
        subtitle = subtitle,
        index = index,
        playing = playing,
        playingTint = playingTint,
        onClick = onClick,
        onMore = onMore,
        selectMode = selectMode,
        selected = selected,
        onToggleSelect = onToggleSelect,
        downloadStatus = downloadStatus,
        leading = leading,
        modifier = modifier,
    )
}

/** hero：封面 + 名称 + `N 首` + 动作行（删除 / 播放全部 / 下载） */
@Composable
private fun UserPlaylistHero(
    playlist: UserPlaylist,
    coverBytes: ByteArray?,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    selectMode: Boolean,
    selectedCount: Int,
    onAddToPlaylist: () -> Unit,
    onDeleteSelected: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val coverUrl = playlist.fallbackCover
    Column(modifier = modifier.fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(0.92f)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Black,
                                0.62f to Color.Black,
                                0.86f to Color.Black.copy(alpha = 0.55f),
                                1f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                when {
                    coverBytes != null -> AsyncImage(
                        model = coverBytes,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )

                    coverUrl.isNotEmpty() -> AsyncImage(
                        model = coverUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )

                    else -> MusicNoteGlyph(
                        modifier = Modifier.size(AppIconSize.icon40),
                        tint = AppColors.whiteA15,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.42f to Color.Transparent,
                            0.70f to Color.Black.copy(alpha = 0.34f),
                            0.90f to Color.Black.copy(alpha = 0.28f),
                            1f to Color.Transparent,
                        ),
                    ),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = AppSpacing.sp24, vertical = AppSpacing.sp16),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = playlist.name.ifBlank { "未命名播放列表" },
                    color = AppColors.textPrimary,
                    fontSize = AppFontSize.size26,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(AppSpacing.sp4))
                Text(
                    text = "${playlist.songs.size} 首",
                    color = AppColors.whiteA40,
                    fontSize = AppFontSize.size13,
                    textAlign = TextAlign.Center,
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = AppSpacing.sp16),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectMode) {
                DetailRoundIconButton(
                    onClick = onAddToPlaylist,
                    enabled = selectedCount > 0,
                ) { tint ->
                    Icon(
                        painter = painterResource(R.drawable.ic_action_playlist_add),
                        contentDescription = "加入到歌单",
                        tint = tint,
                        modifier = Modifier.size(AppIconSize.icon22),
                    )
                }
                Spacer(modifier = Modifier.width(AppSpacing.sp16))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                DetailPlayAllPill(
                    onClick = onPlayAll,
                    enabled = playlist.songs.isNotEmpty(),
                )
                Spacer(modifier = Modifier.width(AppSpacing.sp16))
                DetailRoundIconButton(
                    onClick = onShuffleAll,
                    enabled = playlist.songs.isNotEmpty(),
                ) { tint ->
                    Icon(
                        painter = painterResource(R.drawable.ic_action_shuffle),
                        contentDescription = "随机播放",
                        tint = tint,
                        modifier = Modifier.size(AppIconSize.icon22),
                    )
                }
            }
            if (selectMode) {
                Spacer(modifier = Modifier.width(AppSpacing.sp16))
                DetailRoundIconButton(
                    onClick = onDeleteSelected,
                    enabled = selectedCount > 0,
                ) { tint ->
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "删除所选",
                        tint = tint,
                        modifier = Modifier.size(AppIconSize.icon20),
                    )
                }
            }
        }
    }
}

/** 本地歌的曲库元数据（自建歌单里可能有本地歌；查不到返回 null 走流媒体行） */
@Composable
private fun localLibraryMetaOf(song: Song): LocalTrackMeta? {
    val metaByPath = rememberLocalMetaByPath()
    return remember(song.id, metaByPath) {
        metaByPath[song.id.removePrefix("local:")]
    }
}
