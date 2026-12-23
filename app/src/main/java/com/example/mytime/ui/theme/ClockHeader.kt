package com.example.mytime.ui.theme

import com.example.mytime.ui.animateAt30Fps
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mytime.R
import com.example.mytime.ui.ClockState
import com.example.mytime.ui.HourlyForecast
import com.example.mytime.ui.ParticleWeather
import com.example.mytime.ui.UiFontFamily
import kotlin.math.roundToInt

@Composable
private fun SettingsGearButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(UiMetrics.TouchTarget)
    ) {
        Icon(
            imageVector = Icons.Default.Settings,
            contentDescription = stringResource(id = R.string.cd_settings),
            modifier = Modifier.size(22.dp),
            tint = LiquidGlassText.copy(alpha = 0.76f)
        )
    }
}

@Composable
internal fun StatusControlCard(
    batteryLevel: String,
    isCharging: Boolean,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    LiquidGlassSurface(
        shape = RoundedCornerShape(30.dp),
        padding = PaddingValues(
            start = if (compact) 10.dp else 12.dp,
            top = if (compact) 5.dp else 6.dp,
            end = 4.dp,
            bottom = if (compact) 5.dp else 6.dp
        ),
        modifier = modifier
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BatteryIndicator(
                batteryLevel = batteryLevel,
                isCharging = isCharging,
                compact = compact
            )
            SettingsGearButton(onClick = onOpenSettings)
        }
    }
}

@Composable
private fun BatteryIndicator(
    batteryLevel: String,
    isCharging: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val percent = remember(batteryLevel) {
        batteryLevel.filter { it.isDigit() }.toIntOrNull()
    } ?: return
    val isLow = percent < 30
    val accent = when {
        isCharging -> Color(0xFF77F4E5)
        isLow -> Color(0xFFFFC28C)
        else -> LiquidGlassText
    }
    var chargePhase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isCharging) {
        if (!isCharging) {
            chargePhase = 0f
            return@LaunchedEffect
        }
        val initialPhase = chargePhase
        animateAt30Fps { elapsedMs ->
            // Keep the original 20 steps of 83 ms per cycle.
            chargePhase = (initialPhase + (elapsedMs % 1660L) / 1660f) % 1f
        }
    }

    val batteryWidth = if (compact) 38.dp else 42.dp
    val batteryHeight = if (compact) 16.dp else 18.dp
    val capTextInset = if (compact) 3.dp else 3.5.dp

    Box(
        modifier = modifier
            .padding(
                horizontal = if (compact) 2.dp else 3.dp,
                vertical = if (compact) 3.dp else 4.dp
            )
            .width(batteryWidth)
            .height(batteryHeight)
    ) {
        Canvas(
            modifier = Modifier.fillMaxSize()
        ) {
            val stroke = 1.25.dp.toPx()
            val capWidth = 2.dp.toPx()
            val bodyWidth = size.width - capWidth - stroke
            val fillLeft = stroke * 1.5f
            val fillTop = stroke * 1.5f
            val fillHeight = size.height - stroke * 3f
            val fillWidth = (bodyWidth - stroke * 3f) * (percent / 100f).coerceIn(0f, 1f)
            drawRoundRect(
                color = accent.copy(alpha = if (isLow) 0.68f else 0.40f),
                topLeft = Offset(stroke / 2f, stroke / 2f),
                size = Size(bodyWidth, size.height - stroke),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                style = Stroke(width = stroke)
            )
            if (isCharging) {
                clipRect(
                    left = fillLeft,
                    top = fillTop,
                    right = fillLeft + fillWidth,
                    bottom = fillTop + fillHeight
                ) {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFF47D7FF).copy(alpha = 0.82f),
                                Color(0xFF8DFFCF).copy(alpha = 0.96f),
                                Color(0xFFBE8CFF).copy(alpha = 0.82f)
                            ),
                            startX = fillLeft + (chargePhase - 1f) * fillWidth,
                            endX = fillLeft + chargePhase * fillWidth
                        ),
                        topLeft = Offset(fillLeft, fillTop),
                        size = Size(fillWidth.coerceAtLeast(0f), fillHeight),
                        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                    )
                    val streakWidth = 3.dp.toPx()
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.54f),
                        topLeft = Offset(fillLeft + chargePhase * fillWidth - streakWidth, fillTop),
                        size = Size(streakWidth, fillHeight),
                        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                    )
                }
            } else {
                drawRoundRect(
                    color = accent.copy(alpha = if (isLow) 0.86f else 0.52f),
                    topLeft = Offset(fillLeft, fillTop),
                    size = Size(fillWidth.coerceAtLeast(0f), fillHeight),
                    cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                )
            }
            drawRoundRect(
                color = accent.copy(alpha = if (isLow) 0.68f else 0.36f),
                topLeft = Offset(bodyWidth + stroke, size.height * 0.30f),
                size = Size(capWidth, size.height * 0.40f),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )
        }
        // The terminal cap is outside this box, so this centers the number in the
        // visible battery body rather than in the whole battery-and-cap silhouette.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(end = capTextInset),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = percent.toString(),
                // Match the iOS status-bar principle: an unambiguous, high-contrast
                // number inside the symbol, independent of the coloured fill below.
                color = Color.White,
                fontSize = if (compact) 11.sp else 12.sp,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                style = TextStyle(
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.9f),
                        offset = Offset.Zero,
                        blurRadius = 2f
                    )
                ),
                modifier = Modifier.offset(y = (-1).dp),
                maxLines = 1
            )
        }
    }
}

internal data class WeatherHeader(
    val date: String,
    val dayOfWeek: String,
    val location: String,
    val temperatureCelsius: Double?,
    val apparentTemperatureCelsius: Double?
)

@Composable
internal fun ClockState.weatherHeader(): WeatherHeader =
    remember(date, dayOfWeek, location, temperatureCelsius, apparentTemperatureCelsius) {
        WeatherHeader(date, dayOfWeek, location, temperatureCelsius, apparentTemperatureCelsius)
    }

@Composable
internal fun PortraitHeader(
    state: WeatherHeader,
    batteryLevel: String,
    isCharging: Boolean,
    onOpenSettings: () -> Unit
) {
    SettingsCardSurface(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(UiMetrics.CardInset)) {
        Column(verticalArrangement = Arrangement.spacedBy(UiMetrics.Gap)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(UiMetrics.Gap)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(state.dayOfWeek, color = LiquidGlassText, fontFamily = UiFontFamily, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text(state.date, color = LiquidGlassText.copy(alpha = 0.72f), fontFamily = UiFontFamily, fontSize = 12.sp)
                }
                BatteryIndicator(batteryLevel, isCharging, compact = true)
                SettingsGearButton(onOpenSettings)
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(UiMetrics.Gap), verticalAlignment = Alignment.CenterVertically) {
                Text(state.location, modifier = Modifier.weight(1f), color = LiquidGlassText.copy(alpha = 0.82f), fontFamily = UiFontFamily, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                state.temperatureLabel()?.let {
                    Text(it, color = LiquidGlassText, fontFamily = UiFontFamily, fontSize = 13.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
internal fun LandscapeDateLocationBlock(state: WeatherHeader, modifier: Modifier = Modifier) {
    SettingsCardSurface(
        shape = RoundedCornerShape(18.dp),
        padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        modifier = modifier
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            LandscapeTemperatureLine(state)
            LandscapeHeaderLine("${state.date} · ${state.dayOfWeek}", fontSize = 12.sp, alpha = 0.64f)
        }
    }
}

/** Weather is the primary information; location remains a quiet contextual label. */
@Composable
private fun LandscapeTemperatureLine(state: WeatherHeader) {
    val temperature = state.temperatureCelsius?.roundToInt()
    val apparent = state.apparentTemperatureCelsius?.roundToInt()
    fun label(scale: Float): AnnotatedString = buildAnnotatedString {
        withStyle(SpanStyle(fontSize = 11.sp * scale, color = LiquidGlassText.copy(alpha = 0.56f))) {
            append(state.location)
        }
        if (temperature != null) {
            withStyle(SpanStyle(fontSize = 11.sp * scale, color = LiquidGlassText.copy(alpha = 0.38f))) {
                append("  ·  ")
            }
            withStyle(SpanStyle(fontSize = 18.sp * scale, fontWeight = FontWeight.SemiBold, color = temperatureColor(temperature.toDouble()))) {
                append("${temperature}°C")
            }
        }
        if (apparent != null) {
            withStyle(SpanStyle(fontSize = 11.sp * scale, color = LiquidGlassText.copy(alpha = 0.72f))) {
                append("   体感 ")
            }
            withStyle(SpanStyle(fontSize = 18.sp * scale, fontWeight = FontWeight.SemiBold, color = temperatureColor(apparent.toDouble()))) {
                append("${apparent}°C")
            }
        }
    }
    val measurer = rememberTextMeasurer()
    BoxWithConstraints {
        val style = TextStyle(fontFamily = UiFontFamily, fontSize = 14.sp)
        val measuredWidth = measurer.measure(label(1f), style, softWrap = false, maxLines = 1).size.width
        val availableWidth = with(LocalDensity.current) { maxWidth.toPx() }
        val fit = if (measuredWidth > 0) (availableWidth / measuredWidth).coerceAtMost(1f) else 1f
        Text(
            text = label(fit),
            fontFamily = UiFontFamily,
            fontSize = 14.sp * fit,
            lineHeight = 22.sp * fit,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** Keep each header row complete without making the clock pay for a wrapped third line. */
@Composable
private fun LandscapeHeaderLine(text: String, fontSize: androidx.compose.ui.unit.TextUnit, alpha: Float) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints {
        val style = TextStyle(fontFamily = UiFontFamily, fontSize = fontSize)
        val measuredWidth = measurer.measure(text, style, softWrap = false, maxLines = 1).size.width
        val availableWidth = with(LocalDensity.current) { maxWidth.toPx() }
        val fit = if (measuredWidth > 0) (availableWidth / measuredWidth).coerceAtMost(1f) else 1f
        Text(
            text = text,
            color = LiquidGlassText.copy(alpha = alpha),
            fontSize = fontSize * fit,
            fontFamily = UiFontFamily,
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun WeatherHeader.temperatureLabel(): String? {
    val temperature = temperatureCelsius?.roundToInt() ?: return null
    val apparent = apparentTemperatureCelsius?.roundToInt()
    return if (apparent == null) {
        "${temperature}°C"
    } else {
        "${temperature}°C · 体感 ${apparent}°C"
    }
}

@Composable
internal fun HourlyForecastCard(
    hourlyForecast: List<HourlyForecast>,
    modifier: Modifier = Modifier,
    fullWidth: Boolean = false
) {
    SettingsCardSurface(
        shape = RoundedCornerShape(UiMetrics.CardRadius),
        padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        // Landscape forecasts should hug their two short text rows instead of reserving
        // a fixed empty area on the right. Portrait deliberately uses the full row.
        modifier = if (fullWidth) modifier else modifier.widthIn(max = 230.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            for (index in 0 until minOf(2, hourlyForecast.size)) {
                val forecast = hourlyForecast[index]
                Text(
                    text = "${forecast.time}  ${forecast.weather.forecastLabel()} · ${forecast.temperatureCelsius.roundToInt()}°C",
                    // More readable than the original forecast, while remaining below
                    // the 0.94 opacity used for the primary live temperature.
                    color = LiquidGlassText.copy(alpha = 0.84f),
                    fontSize = 13.sp,
                    fontFamily = UiFontFamily,
                    maxLines = 1
                )
            }
        }
    }
}

private fun ParticleWeather.forecastLabel(): String = when (this) {
    ParticleWeather.SUNNY -> "晴"
    ParticleWeather.CLOUDY -> "多云"
    ParticleWeather.FOG -> "雾"
    ParticleWeather.DRIZZLE -> "小雨"
    ParticleWeather.RAIN -> "雨"
    ParticleWeather.SNOW -> "雪"
    ParticleWeather.BLIZZARD -> "暴雪"
    ParticleWeather.HAIL -> "冰雹"
    ParticleWeather.WIND -> "风"
}

@Composable
internal fun ThemePresetPill(
    label: String,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(UiMetrics.CardRadius)
) {
    SettingsCardSurface(
        shape = shape,
        padding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
        modifier = modifier
    ) {
        Text(
            text = label,
            color = LiquidGlassText.copy(alpha = 0.82f),
            fontFamily = UiFontFamily,
            fontSize = 12.sp,
            modifier = Modifier.align(Alignment.CenterStart)
        )
    }
}
