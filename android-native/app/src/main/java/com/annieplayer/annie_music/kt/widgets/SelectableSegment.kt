package com.annieplayer.annie_music.kt.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import com.annieplayer.annie_music.kt.ui.theme.AppColors
import com.annieplayer.annie_music.kt.ui.theme.AppFontSize
import com.annieplayer.annie_music.kt.ui.theme.AppRadius
import com.annieplayer.annie_music.kt.ui.theme.AppSpacing

@Composable
fun Modifier.selectableSegment(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    withRipple: Boolean = false,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    return this
        .clearAndSetSemantics {
            contentDescription = selectableLabel(label, isSelected)
        }
        .clickable(
            interactionSource = interaction,
            indication = if (withRipple) ripple(color = AppColors.white24) else null,
            enabled = enabled,
            onClick = onClick,
        )
}

@Composable
fun SelectableSegment(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    withRipple: Boolean = false,
    shape: Shape = RoundedCornerShape(AppRadius.pill),
    selectedBackground: Color = AppColors.white12,
    unselectedBackground: Color = AppColors.whiteA03,
    selectedTextColor: Color = AppColors.textPrimary,
    unselectedTextColor: Color = AppColors.textSecondary,
    fontSize: TextUnit = AppFontSize.size15,
    selectedFontWeight: FontWeight = FontWeight.SemiBold,
    unselectedFontWeight: FontWeight = FontWeight.Normal,
    contentPadding: PaddingValues = PaddingValues(
        horizontal = AppSpacing.sp14,
        vertical = AppSpacing.sp8,
    ),
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (isSelected) selectedBackground else unselectedBackground)
            .selectableSegment(
                label = label,
                isSelected = isSelected,
                onClick = onClick,
                enabled = enabled,
                withRipple = withRipple,
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (isSelected) selectedTextColor else unselectedTextColor,
            fontSize = fontSize,
            fontWeight = if (isSelected) selectedFontWeight else unselectedFontWeight,
            maxLines = 1,
        )
    }
}
