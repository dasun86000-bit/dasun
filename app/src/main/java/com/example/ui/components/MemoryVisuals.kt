package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.MemorySnapshot
import com.example.model.PressureLevel
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.SmoothRamThemeTokens
import com.example.util.Formatters
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun pressureColor(level: PressureLevel): Color {
    val semantic = SmoothRamThemeTokens.semantic
    return when (level) {
        PressureLevel.SMOOTH -> semantic.smooth
        PressureLevel.MODERATE -> semantic.moderate
        PressureLevel.TIGHT -> semantic.tight
    }
}

@Composable
fun pressureContainerColor(level: PressureLevel): Color {
    val semantic = SmoothRamThemeTokens.semantic
    return when (level) {
        PressureLevel.SMOOTH -> semantic.smoothContainer
        PressureLevel.MODERATE -> semantic.moderateContainer
        PressureLevel.TIGHT -> semantic.tightContainer
    }
}

@Composable
fun pressureLabel(level: PressureLevel): String = when (level) {
    PressureLevel.SMOOTH -> stringResource(R.string.pressure_smooth)
    PressureLevel.MODERATE -> stringResource(R.string.pressure_moderate)
    PressureLevel.TIGHT -> stringResource(R.string.pressure_tight)
}

@Composable
fun MemoryPressureGauge(
    snapshot: MemorySnapshot,
    isOptimizing: Boolean,
    modifier: Modifier = Modifier
) {
    val targetSweep = (snapshot.pressurePercent / 100f).coerceIn(0f, 1f) * 260f
    val animatedSweep by animateFloatAsState(
        targetValue = targetSweep,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "pressure_sweep"
    )
    val accent by animateColorAsState(
        targetValue = pressureColor(snapshot.pressureLevel),
        animationSpec = tween(durationMillis = 360),
        label = "pressure_accent"
    )
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val subtleTickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f)
    val primaryColor = MaterialTheme.colorScheme.primary

    val infiniteTransition = rememberInfiniteTransition(label = "optimize_pulse")
    val pulseRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin_angle"
    )
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.22f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_alpha"
    )

    val statusText = pressureLabel(snapshot.pressureLevel)
    val a11yDesc = "${stringResource(R.string.pressure_label)} ${snapshot.pressurePercent} percent, $statusText"

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .semantics { contentDescription = a11yDesc },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = size.minDimension * 0.088f
            val inset = strokePx * 0.9f
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            val center = Offset(size.width / 2f, size.height / 2f)
            val startAngle = 140f

            // Ambient radial halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = if (isOptimizing) glowAlpha + 0.06f else glowAlpha),
                        Color.Transparent
                    ),
                    center = center,
                    radius = size.minDimension * 0.50f
                ),
                radius = size.minDimension * 0.50f,
                center = center
            )

            // Delicate inner radial ticks (precision instrument feel)
            val tickRadiusOuter = arcSize.minDimension / 2f - strokePx * 0.92f
            val tickRadiusInner = tickRadiusOuter - size.minDimension * 0.025f
            val tickCount = 30
            for (i in 0..tickCount) {
                val angleDeg = startAngle + (260f * i / tickCount)
                val rad = angleDeg * (PI / 180.0)
                val isMajor = i % 5 == 0
                val innerR = if (isMajor) tickRadiusInner - size.minDimension * 0.012f else tickRadiusInner
                val start = Offset(
                    center.x + (cos(rad) * innerR).toFloat(),
                    center.y + (sin(rad) * innerR).toFloat()
                )
                val end = Offset(
                    center.x + (cos(rad) * tickRadiusOuter).toFloat(),
                    center.y + (sin(rad) * tickRadiusOuter).toFloat()
                )
                drawLine(
                    color = if (i.toFloat() / tickCount <= (animatedSweep / 260f)) {
                        accent.copy(alpha = if (isMajor) 0.72f else 0.35f)
                    } else subtleTickColor,
                    start = start,
                    end = end,
                    strokeWidth = if (isMajor) 2.2.dp.toPx() else 1.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Track arc
            drawArc(
                color = trackColor,
                startAngle = startAngle,
                sweepAngle = 260f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // Active gradient arc
            if (animatedSweep > 1f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colorStops = arrayOf(
                            0.0f to accent,
                            0.55f to primaryColor,
                            1.0f to accent
                        ),
                        center = center
                    ),
                    startAngle = startAngle,
                    sweepAngle = animatedSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }

            // Optimizing orbital sweep highlight
            if (isOptimizing) {
                drawArc(
                    color = Color.White.copy(alpha = 0.55f),
                    startAngle = pulseRotation,
                    sweepAngle = 48f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx * 0.42f, cap = StrokeCap.Round)
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 24.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(pressureContainerColor(snapshot.pressureLevel))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                    Text(
                        text = statusText.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        ),
                        color = accent
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = snapshot.pressurePercent.toString(),
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontFamily = JetBrainsMono,
                        fontSize = 48.sp,
                        letterSpacing = (-2).sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "%",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = JetBrainsMono
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp, start = 2.dp)
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "${Formatters.formatBytes(snapshot.availableBytes)} free",
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun PressureSparklineChart(
    samples: List<Int>,
    alertThresholdPercent: Int,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
    val thresholdColor = SmoothRamThemeTokens.semantic.tight.copy(alpha = 0.55f)
    val linePath = remember { Path() }
    val fillPath = remember { Path() }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(92.dp)
    ) {
        val width = size.width
        val height = size.height
        val topPad = 10.dp.toPx()
        val bottomPad = 10.dp.toPx()
        val usableH = (height - topPad - bottomPad).coerceAtLeast(1f)

        // Horizontal reference hairlines (25%, 50%, 75%)
        listOf(0.25f, 0.5f, 0.75f).forEach { frac ->
            val y = topPad + usableH * (1f - frac)
            drawLine(
                color = gridColor,
                start = Offset(0f, y),
                end = Offset(width, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Alert threshold dashed line
        val thY = topPad + usableH * (1f - (alertThresholdPercent / 100f).coerceIn(0f, 1f))
        drawLine(
            color = thresholdColor,
            start = Offset(0f, thY),
            end = Offset(width, thY),
            strokeWidth = 1.2.dp.toPx(),
            pathEffect = dashEffect
        )

        if (samples.isEmpty()) return@Canvas

        val pts = if (samples.size == 1) {
            val v = samples.first().coerceIn(0, 100) / 100f
            val y = topPad + usableH * (1f - v)
            listOf(Offset(0f, y), Offset(width, y))
        } else {
            val stepX = width / (samples.size - 1).coerceAtLeast(1)
            samples.mapIndexed { idx, value ->
                val x = idx * stepX
                val y = topPad + usableH * (1f - (value.coerceIn(0, 100) / 100f))
                Offset(x, y)
            }
        }

        linePath.reset()
        linePath.moveTo(pts.first().x, pts.first().y)
        for (i in 0 until pts.size - 1) {
            val p0 = pts[i]
            val p1 = pts[i + 1]
            val cx = (p0.x + p1.x) / 2f
            linePath.cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
        }

        fillPath.reset()
        fillPath.addPath(linePath)
        fillPath.lineTo(pts.last().x, height)
        fillPath.lineTo(pts.first().x, height)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.28f),
                    accentColor.copy(alpha = 0.02f)
                ),
                startY = topPad,
                endY = height
            )
        )

        drawPath(
            path = linePath,
            color = accentColor,
            style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
        )

        // Live endpoint dot
        val last = pts.last()
        drawCircle(
            color = accentColor.copy(alpha = 0.24f),
            radius = 8.dp.toPx(),
            center = last
        )
        drawCircle(
            color = accentColor,
            radius = 4.dp.toPx(),
            center = last
        )
        drawCircle(
            color = Color.White,
            radius = 1.8.dp.toPx(),
            center = last
        )
    }
}

@Composable
fun SegmentedMemoryBar(
    snapshot: MemorySnapshot,
    modifier: Modifier = Modifier
) {
    val total = snapshot.totalBytes.coerceAtLeast(1L).toFloat()
    val activeFrac = (snapshot.activeBytes / total).coerceIn(0f, 1f)
    val cachedFrac = (snapshot.cachedBytes / total).coerceIn(0f, 1f)
    val buffersFrac = (snapshot.buffersBytes / total).coerceIn(0f, 1f)

    val animActive by animateFloatAsState(activeFrac, spring(stiffness = Spring.StiffnessLow), label = "active_seg")
    val animCached by animateFloatAsState(cachedFrac, spring(stiffness = Spring.StiffnessLow), label = "cached_seg")
    val animBuffers by animateFloatAsState(buffersFrac, spring(stiffness = Spring.StiffnessLow), label = "buffers_seg")

    val semantic = SmoothRamThemeTokens.semantic
    val activeColor = MaterialTheme.colorScheme.primary
    val cachedColor = semantic.cached
    val buffersColor = semantic.buffers
    val freeColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(50))
        ) {
            val w = size.width
            val h = size.height
            drawRoundRect(
                color = freeColor,
                size = size,
                cornerRadius = CornerRadius(h / 2f, h / 2f)
            )
            val gap = 2.5.dp.toPx()
            var x = 0f
            val activeW = (w * animActive).coerceAtLeast(0f)
            if (activeW > 1f) {
                drawRect(color = activeColor, topLeft = Offset(x, 0f), size = Size(activeW, h))
                x += activeW + gap
            }
            val cachedW = (w * animCached).coerceAtLeast(0f).coerceAtMost((w - x).coerceAtLeast(0f))
            if (cachedW > 1f) {
                drawRect(color = cachedColor, topLeft = Offset(x, 0f), size = Size(cachedW, h))
                x += cachedW + gap
            }
            val buffersW = (w * animBuffers).coerceAtLeast(0f).coerceAtMost((w - x).coerceAtLeast(0f))
            if (buffersW > 1f) {
                drawRect(color = buffersColor, topLeft = Offset(x, 0f), size = Size(buffersW, h))
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            LegendItem(
                color = activeColor,
                label = stringResource(R.string.ram_active_label),
                value = Formatters.formatBytes(snapshot.activeBytes)
            )
            LegendItem(
                color = cachedColor,
                label = stringResource(R.string.ram_cached_label),
                value = Formatters.formatBytes(snapshot.cachedBytes)
            )
            LegendItem(
                color = freeColor,
                label = stringResource(R.string.ram_free_short),
                value = Formatters.formatBytes(snapshot.availableBytes),
                borderColor = MaterialTheme.colorScheme.outline
            )
        }
    }
}

@Composable
private fun LegendItem(
    color: Color,
    label: String,
    value: String,
    borderColor: Color = Color.Transparent
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(color)
                    .then(
                        if (borderColor != Color.Transparent) {
                            Modifier.border(1.dp, borderColor, CircleShape)
                        } else Modifier
                    )
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(
                fontFamily = JetBrainsMono,
                fontWeight = FontWeight.SemiBold
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
