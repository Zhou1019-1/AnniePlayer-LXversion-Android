package com.annieplayer.annie_music.kt.ui.theme

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

object DisplayScale {
    var applied: Float = 1f
}

fun proportionalScaleFor(width: Dp, height: Dp): Float {
    if (width.value <= 0f || height.value <= 0f) return 1f
    val baseWidth = if (width > height) AppSize.baseHeight else AppSize.baseWidth
    val baseHeight = if (width > height) AppSize.baseWidth else AppSize.baseHeight
    val scale = minOf(width.value / baseWidth.value, height.value / baseHeight.value)
    return scale.coerceIn(1f, 3f)
}

@Composable
fun logicalSize(): DpSize {
    val configuration = LocalConfiguration.current
    return DpSize(configuration.screenWidthDp.dp, configuration.screenHeightDp.dp)
}

@Composable
fun UnscaledContent(content: @Composable () -> Unit) {
    val scale = DisplayScale.applied
    if (scale == 1f) {
        content()
        return
    }
    val context = LocalContext.current
    val density = LocalDensity.current
    val unscaled = remember(context, scale) {
        val configuration = Configuration(context.resources.configuration)
        configuration.densityDpi = (configuration.densityDpi / scale).roundToInt()
        context.createConfigurationContext(configuration)
    }
    CompositionLocalProvider(
        LocalContext provides unscaled,
        LocalDensity provides Density(density.density / scale, density.fontScale),
    ) {
        content()
    }
}
