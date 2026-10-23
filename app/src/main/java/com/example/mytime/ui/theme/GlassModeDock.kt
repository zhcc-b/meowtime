package com.example.mytime.ui.theme

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Timelapse
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mytime.ui.ClockMode
import com.example.mytime.ui.UiFontFamily
import kotlin.math.abs

/** A touch-first mode dock. The animation belongs to this composable's lifecycle. */
@Composable
internal fun GlassModeDock(
    currentMode: ClockMode,
    onSelect: (ClockMode) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val shape = RoundedCornerShape(22.dp)
    BoxWithConstraints(
        modifier.height(if (compact) 48.dp else 56.dp)
            .frostedGlass(shape, whiteAlpha = 0.10f)
            .padding(horizontal = 4.dp, vertical = if (compact) 0.dp else 4.dp)
    ) {
        val cellWidth = maxWidth / ClockMode.entries.size
        val target = cellWidth * ClockMode.entries.indexOf(currentMode)
        val position by animateDpAsState(target, spring(dampingRatio = 0.82f, stiffness = 450f), label = "modeGlassPill")
        val stretch = (abs(target.value - position.value) / cellWidth.value.coerceAtLeast(1f) * 0.06f).coerceAtMost(0.15f)
        Box(
            Modifier.offset(x = position).width(cellWidth).fillMaxHeight().padding(2.dp)
                .graphicsLayer {
                    scaleX = 1f + stretch
                    transformOrigin = TransformOrigin(if (target > position) 0f else 1f, 0.5f)
                }
                .clip(RoundedCornerShape(17.dp))
                .background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.26f), GlassAccent.copy(alpha = 0.20f))))
                .border(1.dp, Color.White.copy(alpha = 0.34f), RoundedCornerShape(17.dp))
        )
        Row(Modifier.fillMaxSize().selectableGroup()) {
            ClockMode.entries.forEach { mode ->
                val active = currentMode == mode
                val itemModifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(17.dp))
                    .selectable(selected = active, role = Role.Tab, onClick = { onSelect(mode) })
                val label: @Composable () -> Unit = {
                    Text(
                        mode.label(), color = LiquidGlassText.copy(alpha = if (active) 1f else 0.62f),
                        fontFamily = UiFontFamily, fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                if (compact) {
                    Row(
                        itemModifier.padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
                    ) {
                        Icon(
                            when (mode) {
                                ClockMode.CLOCK -> Icons.Default.Schedule
                                ClockMode.POMODORO -> Icons.Default.Timelapse
                                ClockMode.COUNTDOWN -> Icons.Default.HourglassEmpty
                                ClockMode.STOPWATCH -> Icons.Default.Timer
                            }, contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = LiquidGlassText.copy(alpha = if (active) 1f else 0.58f)
                        )
                        label()
                    }
                } else {
                    Box(itemModifier, contentAlignment = Alignment.Center) { label() }
                }
            }
        }
    }
}
