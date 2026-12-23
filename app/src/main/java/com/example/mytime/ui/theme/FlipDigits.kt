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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mytime.ui.ClockFont
import com.example.mytime.ui.ClockState
import kotlin.math.sin

@Composable
internal fun MainTimeDisplay(
    state: ClockState,
    baseSize: Float,
    modifier: Modifier,
    showSeconds: Boolean = true
) {
    val display = remember(state) { state.timerDisplay() }
    BoxWithConstraints(modifier = modifier) {
        val fontScale = LocalDensity.current.fontScale
        val gap = if (showSeconds) 12.dp else 8.dp
        val secondsScale = state.selectedFont.secondsScale
        val widthFactor = 1.86f * 2 + 0.40f + if (showSeconds) 0.28f * secondsScale * 1.84f else 0f
        val gaps = if (showSeconds) 3 else 2
        val fittedWidth = ((maxWidth.value - gap.value * gaps) / (widthFactor * fontScale)).coerceAtLeast(1f)
        val fittedHeight = if (maxHeight.value.isFinite()) ((maxHeight.value - 2f) / (1.12f * fontScale)).coerceAtLeast(1f) else baseSize
        val resolvedBaseSize = minOf(baseSize, fittedWidth, fittedHeight)
        val colonWidth = with(LocalDensity.current) { (resolvedBaseSize * 0.40f).sp.toDp() }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            FlipDigit(display.hour, state.selectedFont, resolvedBaseSize)
            Text(":", modifier = Modifier.width(colonWidth), textAlign = TextAlign.Center, color = LiquidGlassText.copy(alpha = 0.84f), fontSize = (resolvedBaseSize * 0.78f).sp, fontWeight = FontWeight.Light)
            FlipDigit(display.minute, state.selectedFont, resolvedBaseSize)
            if (showSeconds) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FlipDigit(
                        display.second,
                        state.selectedFont,
                        (resolvedBaseSize * 0.28f) * secondsScale,
                        compact = true
                    )
                }
            }
        }
    }
}

@Composable
fun FlipDigit(value: String, font: ClockFont, fontSize: Float, compact: Boolean = false) {
    var outgoingValue by remember { mutableStateOf(value) }
    var currentValue by remember { mutableStateOf(value) }
    val progress = remember { Animatable(1f) }
    val density = LocalDensity.current
    val slotWidth = with(density) { (fontSize * if (compact) 1.84f else 1.86f).sp.toDp() }
    val slotHeight = with(density) { (fontSize * if (compact) 1.08f else 1.12f).sp.toDp() }
    val gap = if (compact) 1.dp else 2.dp
    val totalHeight = slotHeight + gap
    val layer = rememberGlassLayer(clock = true, compact = compact)
    val flipDuration = if (compact) 720 else 860
    val topEnd = if (compact) 220 else 250
    val holdStart = if (compact) 280 else 330
    val holdEnd = if (compact) 330 else 390

    LaunchedEffect(value) {
        if (value != currentValue) {
            outgoingValue = currentValue
            currentValue = value
            progress.snapTo(0f)
            var released = false
            progress.animateTo(
                1f,
                keyframes {
                    durationMillis = flipDuration
                    0f at 0
                    0.46f at topEnd
                    0.50f at holdStart
                    0.54f at holdEnd
                    1f at flipDuration
                }
            ) {
                if (!released && this.value >= 0.5f) {
                    layer?.motion?.flip()
                    released = true
                }
            }
            outgoingValue = currentValue
        }
    }

    val topRotation = if (progress.value < 0.5f) -180f * progress.value else -90f
    val bottomRotation = if (progress.value > 0.5f) 90f - ((progress.value - 0.5f) * 180f) else 90f
    // Strict sequential: top stays with outgoing during top flip, then switches to current
    val staticTopValue = if (progress.value < 0.5f) outgoingValue else currentValue
    // Once the flip finishes, render exactly one bottom face.
    val staticBottomValue = if (progress.value >= 1f) currentValue else outgoingValue
    val topPhase = (progress.value / 0.5f).coerceIn(0f, 1f)
    val bottomPhase = ((progress.value - 0.5f) / 0.5f).coerceIn(0f, 1f)
    val hingePulse = (1f - (kotlin.math.abs(progress.value - 0.5f) / 0.5f)).coerceIn(0f, 1f)
    val topFlipDepth = sin(topPhase * Math.PI.toFloat()).coerceIn(0f, 1f)
    val bottomFlipDepth = sin(bottomPhase * Math.PI.toFloat()).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .width(slotWidth)
            .height(totalHeight)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            FlipDigitHalf(
                value = staticTopValue,
                fontFamily = font.family,
                fontSize = fontSize,
                slotHeight = slotHeight,
                isTop = true,
                modifier = Modifier.fillMaxWidth(),
                hingeShadowStrength = 0.08f + hingePulse * 0.10f,
                compact = compact,
                verticalBias = font.verticalBias
            )
            FlipDigitHalf(
                value = staticBottomValue,
                fontFamily = font.family,
                fontSize = fontSize,
                slotHeight = slotHeight,
                isTop = false,
                modifier = Modifier.fillMaxWidth(),
                hingeShadowStrength = 0.10f + hingePulse * 0.12f,
                compact = compact,
                verticalBias = font.verticalBias
            )
        }
        if (progress.value < 0.5f) {
            FlipDigitHalf(
                value = outgoingValue,
                fontFamily = font.family,
                fontSize = fontSize,
                slotHeight = slotHeight,
                isTop = true,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .graphicsLayer {
                        rotationX = topRotation
                        cameraDistance = 22f * density.density
                        transformOrigin = TransformOrigin(0.5f, 1f)
                        translationY = topFlipDepth * if (compact) 1.5f else 2.5f
                        scaleY = 1f - topFlipDepth * 0.018f
                    },
                elevated = true,
                edgeShadowStrength = 0.12f + topPhase * 0.26f,
                hingeShadowStrength = 0.18f + topPhase * 0.28f,
                sheenStrength = 0.14f - topPhase * 0.08f,
                backFaceShade = 0.08f + topFlipDepth * 0.20f,
                compact = compact,
                verticalBias = font.verticalBias
            )
        }
        if (progress.value > 0.5f && progress.value < 1f) {
            FlipDigitHalf(
                value = currentValue,
                fontFamily = font.family,
                fontSize = fontSize,
                slotHeight = slotHeight,
                isTop = false,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .graphicsLayer {
                        rotationX = bottomRotation
                        cameraDistance = 22f * density.density
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        translationY = -bottomFlipDepth * if (compact) 1.2f else 2.0f
                        scaleY = 1f - bottomFlipDepth * 0.015f
                    },
                elevated = true,
                edgeShadowStrength = 0.30f - bottomPhase * 0.18f,
                hingeShadowStrength = 0.26f - bottomPhase * 0.14f,
                sheenStrength = 0.04f + bottomPhase * 0.10f,
                backFaceShade = 0.18f + bottomFlipDepth * 0.16f,
                compact = compact,
                verticalBias = font.verticalBias
            )
        }
        HingeOverlay(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(if (compact) 6.dp else 10.dp),
            strength = (if (compact) 0.18f else 0.24f) + hingePulse * (if (compact) 0.22f else 0.34f),
            compact = compact
        )
        if (layer != null) {
            Canvas(Modifier.matchParentSize().onSizeChanged {
                layer.resize(it.width.toFloat(), it.height.toFloat(), (if (compact) 18f else 28f) * density.density)
            }.graphicsLayer()) {
                layer.paint(drawContext.canvas.nativeCanvas)
            }
        }
    }
}

@Composable
private fun FlipDigitHalf(
    value: String,
    fontFamily: FontFamily,
    fontSize: Float,
    slotHeight: androidx.compose.ui.unit.Dp,
    isTop: Boolean,
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    edgeShadowStrength: Float = 0.08f,
    hingeShadowStrength: Float = 0.10f,
    sheenStrength: Float = 0.14f,
    backFaceShade: Float = 0f,
    compact: Boolean = false,
    verticalBias: Float = 0.1f
) {
    val halfHeight = slotHeight / 2
    val shape = if (isTop) {
        RoundedCornerShape(
            topStart = if (compact) 18.dp else 28.dp,
            topEnd = if (compact) 18.dp else 28.dp,
            bottomStart = if (compact) 8.dp else 12.dp,
            bottomEnd = if (compact) 8.dp else 12.dp
        )
    } else {
        RoundedCornerShape(
            topStart = if (compact) 8.dp else 12.dp,
            topEnd = if (compact) 8.dp else 12.dp,
            bottomStart = if (compact) 18.dp else 28.dp,
            bottomEnd = if (compact) 18.dp else 28.dp
        )
    }
    val baseTint = Color.White.copy(alpha = 0.04f)
    val textMeasurer = rememberTextMeasurer()
    val textStyle = TextStyle(
        fontSize = fontSize.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = fontFamily,
        color = LiquidGlassText.copy(alpha = 0.97f),
        textAlign = TextAlign.Center
    )

    Box(
        modifier = modifier
            .height(halfHeight)
            .frostedGlass(shape, whiteAlpha = 0.10f)
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            baseTint.copy(alpha = baseTint.alpha + sheenStrength * 0.10f),
                            Color.Transparent,
                            Color.Black.copy(alpha = (if (isTop) 0.05f else 0.12f) + edgeShadowStrength)
                        )
                    )
                )
                if (backFaceShade > 0f) {
                    drawRect(Color.Black.copy(alpha = backFaceShade))
                }
                if (isTop) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = hingeShadowStrength),
                                Color.Black.copy(alpha = hingeShadowStrength * 1.12f)
                            ),
                            startY = size.height * 0.62f,
                            endY = size.height
                        )
                    )
                    drawRect(
                        color = Color.Black.copy(alpha = 0.12f + edgeShadowStrength * 0.35f),
                        topLeft = Offset(0f, size.height - if (compact) 1.dp.toPx() else 1.5.dp.toPx()),
                        size = Size(size.width, if (compact) 1.dp.toPx() else 1.5.dp.toPx())
                    )
                } else {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = hingeShadowStrength * 1.18f),
                                Color.Black.copy(alpha = hingeShadowStrength * 0.72f),
                                Color.Transparent
                            ),
                            startY = 0f,
                            endY = size.height * 0.42f
                        )
                    )
                    drawRect(
                        color = Color.White.copy(alpha = 0.10f + sheenStrength * 0.24f),
                        topLeft = Offset(0f, 0f),
                        size = Size(size.width, if (compact) 1.dp.toPx() else 1.5.dp.toPx())
                    )
                }
            }
            .clipToBounds()
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(halfHeight)
        ) {
            val textLayout = textMeasurer.measure(
                text = AnnotatedString(value),
                style = textStyle,
                maxLines = 1
            )
            val fullHeightPx = slotHeight.toPx()
            val halfHeightPx = size.height
            val drawX = (size.width - textLayout.size.width) / 2f
            // Optical center sits slightly below the geometric center for these display fonts.
            val centeredY = (fullHeightPx - textLayout.size.height) / 2f + fontSize * verticalBias
            val drawY = if (isTop) centeredY else centeredY - halfHeightPx
            drawText(
                textLayoutResult = textLayout,
                topLeft = Offset(drawX, drawY)
            )
        }
    }
}

@Composable
private fun HingeOverlay(
    modifier: Modifier = Modifier,
    strength: Float,
    compact: Boolean = false
) {
    Canvas(modifier = modifier) {
        val y = size.height / 2f
        drawLine(
            color = Color.Black.copy(alpha = strength * 0.72f),
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = size.height * if (compact) 0.18f else 0.24f
        )
        drawLine(
            color = Color.White.copy(alpha = strength * 0.24f),
            start = Offset(0f, y - size.height * 0.18f),
            end = Offset(size.width, y - size.height * 0.18f),
            strokeWidth = size.height * if (compact) 0.08f else 0.12f
        )
        drawLine(
            color = LiquidGlassShadow.copy(alpha = strength * 0.40f),
            start = Offset(0f, y + size.height * 0.18f),
            end = Offset(size.width, y + size.height * 0.18f),
            strokeWidth = size.height * if (compact) 0.12f else 0.16f
        )
    }
}
