package com.annieplayer.annie_music.kt.features.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.annieplayer.annie_music.kt.data.sources.home.AppleGenreCard
import com.annieplayer.annie_music.kt.ui.theme.AppColors
import com.annieplayer.annie_music.kt.ui.theme.AppSpacing
import com.annieplayer.annie_music.kt.widgets.SkeletonLoader
import com.annieplayer.annie_music.kt.widgets.clickableRipple

internal val AppleGenreSidePadding = 16.dp
internal val AppleGenreTileGap = 10.dp
internal val AppleGenreTileRadius = 7.dp
internal val AppleGenreTileTextInset = 10.dp
internal val AppleGenreFirstRowTop = 18.dp
internal const val AppleGenreColumns = 2
internal const val AppleGenreAspect = 1.777f
internal const val AppleGenreTitleSize = 17f

@Composable
internal fun AppleGenreFeed(
    state: AppleGenreState,
    onOpenGenre: (AppleGenreCard) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cards = state.cards
    when {
        cards.isEmpty() && (state.loading || !state.loaded) -> SkeletonLoader(
            modifier = modifier.fillMaxSize(),
            columns = AppleGenreColumns,
            largeRows = false,
        )

        cards.isEmpty() -> AppleGenreEmpty(modifier = modifier.fillMaxSize())

        else -> LazyVerticalGrid(
            columns = GridCells.Fixed(AppleGenreColumns),
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = AppleGenreSidePadding,
                end = AppleGenreSidePadding,
                top = AppleGenreFirstRowTop,
                bottom = AppSpacing.listBottomInset,
            ),
            horizontalArrangement = Arrangement.spacedBy(AppleGenreTileGap),
            verticalArrangement = Arrangement.spacedBy(AppleGenreTileGap),
        ) {
            items(cards, key = { it.id }) { card ->
                AppleGenreTile(card = card, onClick = { onOpenGenre(card) })
            }
        }
    }
}

@Composable
private fun AppleGenreTile(card: AppleGenreCard, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(AppleGenreAspect)
            .clip(RoundedCornerShape(AppleGenreTileRadius))
            .background(AppColors.whiteA03)
            .clearAndSetSemantics { contentDescription = card.title }
            .clickableRipple(onClick),
    ) {
        NewTabCover(url = card.hero, placeholderSize = 20.sp)
        Text(
            text = card.title,
            color = AppColors.white,
            fontSize = AppleGenreTitleSize.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(AppleGenreTileTextInset),
        )
    }
}

@Composable
private fun AppleGenreEmpty(modifier: Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = "该地区暂无流派",
            color = AppColors.textSecondary,
            fontSize = 14.sp,
        )
    }
}
