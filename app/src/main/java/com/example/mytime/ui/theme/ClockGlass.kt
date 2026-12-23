package com.example.mytime.ui.theme

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

private val LiquidGlassTint = Color(0xFFF0ECE1)
private val LiquidGlassCool = Color(0xFFB7D7D2)
internal val LiquidGlassShadow = Color(0xFF09151E)
internal val LiquidGlassText = Color(0xFFF5F3ED)

@Composable
internal fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(26.dp),
    padding: PaddingValues = PaddingValues(0.dp),
    highlightAlpha: Float = 0.22f,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier.cardWeather(shape).frostedGlass(shape, whiteAlpha = highlightAlpha.coerceIn(0.10f, 0.18f)).padding(padding), content = content)
}

@Composable
internal fun SettingsPanelSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(34.dp),
    padding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier.frostedGlass(shape, whiteAlpha = 0.14f, shadeAlpha = 0.30f).padding(padding), content = content)
}

@Composable
internal fun SettingsCardSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(UiMetrics.CardRadius),
    padding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier.cardWeather(shape).frostedGlass(shape, whiteAlpha = 0.11f, shadeAlpha = 0.14f).padding(padding), content = content)
}

@Composable
internal fun SettingsChip(
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    padding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier.heightIn(min = UiMetrics.TouchTarget)
            .frostedGlass(shape, whiteAlpha = if (selected) 0.18f else 0.07f, selected = selected)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(padding),
        contentAlignment = Alignment.Center,
        content = content
    )
}
