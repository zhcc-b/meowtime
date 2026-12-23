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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mytime.R
import com.example.mytime.ui.ClockState
import com.example.mytime.ui.UiFontFamily

@Composable
internal fun DailyAlarmHint(
    state: ClockState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progress = state.dailyAlarmProgressFraction()
    val isSnoozing = state.dailyAlarmSnoozeRemainingSeconds > 0
    val title = if (isSnoozing) {
        stringResource(id = R.string.alarm_snooze_hint)
    } else {
        stringResource(id = R.string.alarm_enabled_hint)
    }
    val detail = if (isSnoozing) {
        stringResource(id = R.string.alarm_next_in, formatDurationWords(state.dailyAlarmSnoozeRemainingSeconds))
    } else {
        stringResource(id = R.string.alarm_next_in, formatDurationWords(state.secondsUntilDailyAlarm()))
    }
    Box(modifier = modifier) {
        SettingsCardSurface(
            shape = RoundedCornerShape(20.dp),
            padding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
            modifier = Modifier
                .clickable(onClick = onClick)
                .drawWithContent {
                    drawContent()
                    val stroke = 2.4.dp.toPx()
                    val corner = 20.dp.toPx()
                    val inset = stroke / 2f
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.10f),
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - stroke, size.height - stroke),
                        cornerRadius = CornerRadius(corner, corner),
                        style = Stroke(width = stroke)
                    )
                    drawRoundedBorderProgress(
                        progress = progress,
                        inset = inset,
                        corner = corner,
                        stroke = stroke + 0.8.dp.toPx()
                    )
                }
        ) {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = LiquidGlassText.copy(alpha = 0.62f),
                    fontSize = 10.sp,
                    fontFamily = UiFontFamily
                )
                Text(
                    text = "%02d:%02d".format(state.dailyAlarmHour, state.dailyAlarmMinute),
                    color = LiquidGlassText.copy(alpha = 0.92f),
                    fontSize = 15.sp,
                    fontFamily = UiFontFamily,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = detail,
                    color = LiquidGlassText.copy(alpha = 0.48f),
                    fontSize = 9.sp,
                    fontFamily = UiFontFamily
                )
            }
        }
    }
}

@Composable
internal fun DailyAlarmDialog(
    state: ClockState,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF06111D).copy(alpha = 0.58f)),
        contentAlignment = Alignment.Center
    ) {
        val dialogShape = RoundedCornerShape(34.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .widthIn(max = 520.dp)
                .frostedGlass(dialogShape, whiteAlpha = 0.16f, shadeAlpha = 0.30f)
                .padding(horizontal = 24.dp, vertical = 22.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = stringResource(id = R.string.alarm_dialog_title),
                    color = LiquidGlassText,
                    fontSize = 28.sp,
                    fontFamily = UiFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "%02d:%02d".format(state.dailyAlarmHour, state.dailyAlarmMinute),
                    color = LiquidGlassText.copy(alpha = 0.90f),
                    fontSize = 46.sp,
                    fontFamily = UiFontFamily,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(id = R.string.alarm_dialog_body),
                    color = LiquidGlassText.copy(alpha = 0.60f),
                    fontSize = 13.sp,
                    fontFamily = UiFontFamily,
                    textAlign = TextAlign.Center
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AlarmDialogActionButton(
                        title = stringResource(id = R.string.alarm_snooze_title),
                        subtitle = stringResource(id = R.string.alarm_snooze_subtitle),
                        titleColor = Color.White,
                        subtitleColor = Color.White.copy(alpha = 0.72f),
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF4C9DFF),
                                Color(0xFF567F77)
                            )
                        ),
                        onClick = onSnooze,
                        modifier = Modifier
                            .weight(1f)
                            .height(72.dp)
                    )
                    AlarmDialogActionButton(
                        title = stringResource(id = R.string.alarm_dismiss),
                        subtitle = null,
                        titleColor = Color(0xFF1C2531),
                        subtitleColor = Color(0xFF1C2531).copy(alpha = 0.70f),
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFE5E9EF).copy(alpha = 0.96f),
                                Color(0xFFB8C0CB).copy(alpha = 0.95f)
                            )
                        ),
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(72.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun TimerAlertDialog(
    state: ClockState,
    onRepeat: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF06111D).copy(alpha = 0.58f)),
        contentAlignment = Alignment.Center
    ) {
        val dialogShape = RoundedCornerShape(34.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .widthIn(max = 520.dp)
                .frostedGlass(dialogShape, whiteAlpha = 0.16f, shadeAlpha = 0.30f)
                .padding(horizontal = 24.dp, vertical = 22.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = stringResource(id = R.string.timer_dialog_title),
                    color = LiquidGlassText,
                    fontSize = 28.sp,
                    fontFamily = UiFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = formatCountdownLabel(state.countdownDurationMinutes * 60),
                    color = LiquidGlassText.copy(alpha = 0.90f),
                    fontSize = 46.sp,
                    fontFamily = UiFontFamily,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(id = R.string.timer_dialog_body),
                    color = LiquidGlassText.copy(alpha = 0.60f),
                    fontSize = 13.sp,
                    fontFamily = UiFontFamily,
                    textAlign = TextAlign.Center
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AlarmDialogActionButton(
                        title = stringResource(id = R.string.timer_repeat_title),
                        subtitle = stringResource(id = R.string.timer_repeat_subtitle, state.countdownDurationMinutes),
                        titleColor = Color.White,
                        subtitleColor = Color.White.copy(alpha = 0.72f),
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF4C9DFF),
                                Color(0xFF567F77)
                            )
                        ),
                        onClick = onRepeat,
                        modifier = Modifier
                            .weight(1f)
                            .height(72.dp)
                    )
                    AlarmDialogActionButton(
                        title = stringResource(id = R.string.timer_stop),
                        subtitle = null,
                        titleColor = Color(0xFF1C2531),
                        subtitleColor = Color(0xFF1C2531).copy(alpha = 0.70f),
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFE5E9EF).copy(alpha = 0.96f),
                                Color(0xFFB8C0CB).copy(alpha = 0.95f)
                            )
                        ),
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(72.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AlarmDialogActionButton(
    title: String,
    subtitle: String?,
    titleColor: Color,
    subtitleColor: Color,
    brush: Brush,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick)
            .background(brush = brush, shape = shape)
            .border(
                width = 0.5.dp,
                color = Color.White.copy(alpha = 0.26f),
                shape = shape
            )
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.20f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.10f)
                        )
                    )
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = title,
                color = titleColor,
                fontFamily = UiFontFamily,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = subtitleColor,
                    fontFamily = UiFontFamily,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

private fun DrawScope.drawRoundedBorderProgress(
    progress: Float,
    inset: Float,
    corner: Float,
    stroke: Float
) {
    val clampedProgress = progress.coerceIn(0f, 1f)
    if (clampedProgress <= 0f || size.width <= stroke || size.height <= stroke) return

    val left = inset
    val top = inset
    val right = size.width - inset
    val bottom = size.height - inset
    val radius = corner
        .coerceAtMost((right - left) / 2f)
        .coerceAtMost((bottom - top) / 2f)

    val path = android.graphics.Path().apply {
        val centerX = (left + right) / 2f
        moveTo(centerX, top)
        lineTo(right - radius, top)
        quadTo(right, top, right, top + radius)
        lineTo(right, bottom - radius)
        quadTo(right, bottom, right - radius, bottom)
        lineTo(left + radius, bottom)
        quadTo(left, bottom, left, bottom - radius)
        lineTo(left, top + radius)
        quadTo(left, top, left + radius, top)
        lineTo(centerX, top)
        close()
    }

    val progressPath = android.graphics.Path()
    val measure = android.graphics.PathMeasure(path, false)
    measure.getSegment(0f, measure.length * clampedProgress, progressPath, true)

    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = stroke
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
        shader = android.graphics.LinearGradient(
            0f,
            0f,
            size.width,
            size.height,
            intArrayOf(
                android.graphics.Color.argb(245, 191, 236, 255),
                android.graphics.Color.argb(235, 236, 223, 255),
                android.graphics.Color.argb(245, 255, 205, 238)
            ),
            floatArrayOf(0f, 0.52f, 1f),
            android.graphics.Shader.TileMode.CLAMP
        )
    }

    drawContext.canvas.nativeCanvas.drawPath(progressPath, paint)
}
