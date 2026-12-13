package com.annieplayer.annie_music.kt.features.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.annieplayer.annie_music.kt.core.state.AppleGenreDetailRoute
import com.annieplayer.annie_music.kt.data.model.HomeTarget
import com.annieplayer.annie_music.kt.data.model.Song
import com.annieplayer.annie_music.kt.data.sources.home.AppleGenreDetail
import com.annieplayer.annie_music.kt.features.library.LocalOverlayFrame
import com.annieplayer.annie_music.kt.features.library.LocalStaticBackdrop
import com.annieplayer.annie_music.kt.ui.theme.AppColors
import com.annieplayer.annie_music.kt.ui.theme.AppSpacing
import com.annieplayer.annie_music.kt.widgets.PageOpenedAnnouncement
import com.annieplayer.annie_music.kt.widgets.SkeletonLoader

private val AppleGenreTopInset = 8.dp
private val AppleGenreTopBarHeight = 48.dp
private val AppleGenreHeaderTop = 16.dp
private val AppleGenreTitleMinHeight = 78.dp
private const val AppleGenreDetailTitleSize = 34f
private const val AppleGenreDetailNoteSize = 20f

@Composable
internal fun AppleGenreDetailScreen(
    route: AppleGenreDetailRoute,
    onClose: () -> Unit,
    state: AppleGenreDetailState,
    currentSongId: String?,
    onPlaySong: (Song, List<Song>) -> Unit,
    onMore: (Song) -> Unit,
    onOpenTarget: (HomeTarget) -> Unit,
    onOpenRoom: (String, String) -> Unit,
) {
    LaunchedEffect(route.key) {
        state.load(route.curatorId)
    }

    LocalOverlayFrame(onClose = onClose) { requestClose ->
        val detail = state.detail
        Box(modifier = Modifier.fillMaxSize()) {
            LocalStaticBackdrop(modifier = Modifier.fillMaxSize())
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .padding(top = AppleGenreTopInset),
            ) {
                when {
                    detail == null && state.loading -> SkeletonLoader(
                        modifier = Modifier.fillMaxSize(),
                        columns = 1,
                        largeRows = true,
                    )

                    detail == null -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "加载失败",
                            color = AppColors.textSecondary,
                            fontSize = 14.sp,
                        )
                    }

                    else -> AppleGenreSections(
                        detail = detail,
                        fallbackTitle = route.title,
                        currentSongId = currentSongId,
                        onPlaySong = onPlaySong,
                        onMore = onMore,
                        onOpenTarget = onOpenTarget,
                        onOpenRoom = onOpenRoom,
                    )
                }
                PageOpenedAnnouncement(route.title)
                RoomTopBar(onClose = requestClose)
            }
        }
    }
}

@Composable
private fun AppleGenreSections(
    detail: AppleGenreDetail,
    fallbackTitle: String,
    currentSongId: String?,
    onPlaySong: (Song, List<Song>) -> Unit,
    onMore: (Song) -> Unit,
    onOpenTarget: (HomeTarget) -> Unit,
    onOpenRoom: (String, String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = AppleGenreTopBarHeight,
            bottom = AppSpacing.bottomBarInset,
        ),
    ) {
        item(key = "genreHeader") {
            AppleGenreHeader(detail = detail, fallbackTitle = fallbackTitle)
        }
        items(detail.sections, key = { it.id }) { section ->
            NewTabSectionBlock(
                section = section,
                currentSongId = currentSongId,
                onPlaySong = onPlaySong,
                onMore = onMore,
                onOpenTarget = onOpenTarget,
                onOpenRoom = onOpenRoom,
            )
        }
    }
}

@Composable
private fun AppleGenreHeader(detail: AppleGenreDetail, fallbackTitle: String) {
    val title = detail.title.ifEmpty { fallbackTitle }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = AppleGenreSidePadding,
                end = AppleGenreSidePadding,
                top = AppleGenreHeaderTop,
            ),
    ) {
        if (title.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = AppleGenreTitleMinHeight),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = title,
                    color = AppColors.white,
                    fontSize = AppleGenreDetailTitleSize.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (detail.note.isNotEmpty()) {
            Text(
                text = detail.note,
                color = AppColors.textSecondary,
                fontSize = AppleGenreDetailNoteSize.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
