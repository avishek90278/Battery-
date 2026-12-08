package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.model.ChartSamplePoint
import com.example.ui.theme.CoolCyan
import com.example.ui.theme.GlassBorderBright
import com.example.ui.theme.GlassBorderSubtle
import com.example.ui.theme.GlassCardFill
import com.example.ui.theme.LocalThermalAccent
import com.example.ui.theme.SignalViolet
import com.example.ui.theme.TabularMonoHero
import com.example.ui.theme.TabularMonoMedium
import com.example.ui.theme.TabularMonoSmall
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WattageGold
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun ObsidianGlassCard(
    modifier: Modifier = Modifier,
    accentBorderColor: Color? = null,
    cornerRadius: Dp = 20.dp,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val borderBrush = Brush.linearGradient(
        colors = listOf(
            accentBorderColor?.copy(alpha = 0.45f) ?: GlassBorderBright,
            GlassBorderSubtle
        )
    )
    Column(
        modifier = modifier
            .clip(shape)
            .background(GlassCardFill)
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun RollingNumericTicker(
    text: String,
    style: TextStyle = TabularMonoHero,
    color: Color = TextPrimary,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            (slideInVertically(animationSpec = tween(220)) { it / 3 } + fadeIn(tween(180))) togetherWith
                (slideOutVertically(animationSpec = tween(220)) { -it / 3 } + fadeOut(tween(150))) using
                SizeTransform(clip = false)
        },
        label = "rolling_numeric_ticker",
        modifier = modifier
    ) { value ->
        Text(text = value, style = style, color = color, maxLines = 1)
    }
}

@Composable
fun SpringHeroArcGauge(
    title: String,
    valueText: String,
    unitText: String,
    subtitle: String,
    progress: Float,
    accentColor: Color,
    secondaryAccent: Color = accentColor.copy(alpha = 0.4f),
    modifier: Modifier = Modifier
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0.02f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "spring_arc_gauge"
    )

    Box(
        modifier = modifier.size(164.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 11.dp.toPx()
            val inset = strokePx / 2f + 4.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            val startAngle = 140f
            val maxSweep = 260f

            // Background rail
            drawArc(
                color = Color.White.copy(alpha = 0.08f),
                startAngle = startAngle,
                sweepAngle = maxSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // Outer neon halo
            drawArc(
                color = accentColor.copy(alpha = 0.18f),
                startAngle = startAngle,
                sweepAngle = maxSweep * animatedProgress,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx + 6.dp.toPx(), cap = StrokeCap.Round)
            )

            // Active sweep arc
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(secondaryAccent, accentColor, accentColor)
                ),
                startAngle = startAngle,
                sweepAngle = maxSweep * animatedProgress,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // Precision perimeter tick marks
            val cx = size.width / 2f
            val cy = size.height / 2f
            val outerR = (size.minDimension / 2f) - 18.dp.toPx()
            val innerR = outerR - 4.dp.toPx()
            for (i in 0..16) {
                val deg = startAngle + (maxSweep * i / 16f)
                val rad = deg * (PI / 180.0)
                val tickActive = (i / 16f) <= animatedProgress
                drawLine(
                    color = if (tickActive) accentColor.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.14f),
                    start = Offset(cx + (innerR * cos(rad)).toFloat(), cy + (innerR * sin(rad)).toFloat()),
                    end = Offset(cx + (outerR * cos(rad)).toFloat(), cy + (outerR * sin(rad)).toFloat()),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                RollingNumericTicker(
                    text = valueText,
                    style = TabularMonoHero,
                    color = TextPrimary
                )
                Text(
                    text = unitText,
                    style = TabularMonoSmall,
                    color = accentColor,
                    modifier = Modifier.padding(start = 2.dp, bottom = 5.dp)
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 1
            )
        }
    }
}

@Composable
fun GlowingBezierTelemetryChart(
    samples: List<ChartSamplePoint>,
    modifier: Modifier = Modifier
) {
    val thermalAccent = LocalThermalAccent.current
    var scrubbedIndex by remember { mutableStateOf<Int?>(null) }

    val pulseTransition = rememberInfiniteTransition(label = "live_edge_pulse")
    val pulseRadius by pulseTransition.animateFloat(
        initialValue = 4f,
        targetValue = 11f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_radius"
    )

    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    ObsidianGlassCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "LIVE TELEMETRY STREAM",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                val inspected = scrubbedIndex?.let { samples.getOrNull(it) } ?: samples.lastOrNull()
                if (inspected != null) {
                    val rsrpTxt = inspected.rsrpDbm?.let { "${it}dBm" } ?: "--dBm"
                    Text(
                        text = "${"%.1f".format(inspected.batteryTempC)}°C  •  ${"%.2f".format(inspected.wattageW)}W  •  $rsrpTxt",
                        style = TabularMonoMedium,
                        color = TextPrimary
                    )
                } else {
                    Text(
                        text = "Collecting hardware frames...",
                        style = TabularMonoSmall,
                        color = TextMuted
                    )
                }
            }

            val inspectedTime = scrubbedIndex?.let { samples.getOrNull(it)?.timestampMs }
            Text(
                text = if (inspectedTime != null) timeFormatter.format(Date(inspectedTime)) else "LIVE",
                style = MaterialTheme.typography.labelSmall,
                color = if (inspectedTime != null) WattageGold else thermalAccent
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Series legend
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ChartLegendDot("Temp °C", thermalAccent)
            ChartLegendDot("Power W", WattageGold)
            ChartLegendDot("Signal dBm", SignalViolet)
        }

        Spacer(modifier = Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp)
                .pointerInput(samples.size) {
                    detectHorizontalDragGestures(
                        onDragEnd = { scrubbedIndex = null },
                        onDragCancel = { scrubbedIndex = null }
                    ) { change, _ ->
                        if (samples.isNotEmpty() && size.width > 0) {
                            val ratio = (change.position.x / size.width).coerceIn(0f, 1f)
                            scrubbedIndex = (ratio * (samples.size - 1)).roundToInt()
                        }
                    }
                }
                .pointerInput(samples.size) {
                    detectTapGestures { offset ->
                        if (samples.isNotEmpty() && size.width > 0) {
                            val ratio = (offset.x / size.width).coerceIn(0f, 1f)
                            scrubbedIndex = (ratio * (samples.size - 1)).roundToInt()
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@Canvas

                // Horizontal reference grid lines
                for (i in 0..3) {
                    val y = h * (i / 3f)
                    drawLine(
                        color = Color.White.copy(alpha = 0.06f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                if (samples.size < 2) return@Canvas

                val stepX = w / (samples.size - 1).coerceAtLeast(1)
                val minTemp = (samples.minOf { it.batteryTempC } - 2f).coerceAtMost(28f)
                val maxTemp = (samples.maxOf { it.batteryTempC } + 2f).coerceAtLeast(44f)
                val maxWatt = (samples.maxOf { it.wattageW } + 1f).coerceAtLeast(6f)

                val tempPoints = samples.mapIndexed { idx, s ->
                    val norm = ((s.batteryTempC - minTemp) / (maxTemp - minTemp).coerceAtLeast(1f)).coerceIn(0f, 1f)
                    Offset(idx * stepX, h - (norm * (h - 18f)) - 9f)
                }

                val wattPoints = samples.mapIndexed { idx, s ->
                    val norm = (s.wattageW / maxWatt).coerceIn(0f, 1f)
                    Offset(idx * stepX, h - (norm * (h - 24f)) - 12f)
                }

                val rsrpPoints = samples.mapIndexedNotNull { idx, s ->
                    val r = s.rsrpDbm ?: return@mapIndexedNotNull null
                    val norm = ((r + 130f) / 60f).coerceIn(0f, 1f)
                    Offset(idx * stepX, h - (norm * (h - 28f)) - 14f)
                }

                // Draw Signal Bezier (violet)
                if (rsrpPoints.size >= 2) {
                    val sigPath = buildSmoothBezierPath(rsrpPoints)
                    drawPath(
                        path = sigPath,
                        color = SignalViolet.copy(alpha = 0.72f),
                        style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                // Draw Wattage Bezier (gold)
                val wattPath = buildSmoothBezierPath(wattPoints)
                drawPath(
                    path = wattPath,
                    color = WattageGold.copy(alpha = 0.85f),
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )

                // Draw Temperature Bezier + Gradient Fill
                val tempPath = buildSmoothBezierPath(tempPoints)
                val fillPath = Path().apply {
                    addPath(tempPath)
                    lineTo(tempPoints.last().x, h)
                    lineTo(tempPoints.first().x, h)
                    close()
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(thermalAccent.copy(alpha = 0.30f), Color.Transparent)
                    )
                )
                drawPath(
                    path = tempPath,
                    color = thermalAccent.copy(alpha = 0.25f),
                    style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                )
                drawPath(
                    path = tempPath,
                    color = thermalAccent,
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
                )

                // Live pulsing edge dot
                val lastPt = tempPoints.last()
                drawCircle(
                    color = thermalAccent.copy(alpha = 0.28f),
                    radius = pulseRadius.dp.toPx(),
                    center = lastPt
                )
                drawCircle(
                    color = thermalAccent,
                    radius = 4.dp.toPx(),
                    center = lastPt
                )

                // Scrubbed vertical crosshair
                scrubbedIndex?.let { idx ->
                    val pt = tempPoints.getOrNull(idx) ?: return@let
                    drawLine(
                        color = Color.White.copy(alpha = 0.55f),
                        start = Offset(pt.x, 0f),
                        end = Offset(pt.x, h),
                        strokeWidth = 1.2.dp.toPx()
                    )
                    drawCircle(color = Color.White, radius = 5.dp.toPx(), center = pt)
                }
            }
        }
    }
}

private fun buildSmoothBezierPath(points: List<Offset>): Path {
    val path = Path()
    if (points.isEmpty()) return path
    path.moveTo(points.first().x, points.first().y)
    for (i in 1 until points.size) {
        val prev = points[i - 1]
        val curr = points[i]
        val midX = (prev.x + curr.x) / 2f
        path.cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
    }
    return path
}

@Composable
private fun ChartLegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    }
}

@Composable
fun CryogenicCooldownCanvas(
    isActive: Boolean,
    startTempC: Float,
    currentTempC: Float,
    targetTempC: Float,
    wattageDropLabel: String,
    velocityLabel: String,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "cryo_wave")
    val wavePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "cryo_ripple"
    )
    val particlePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "frost_particles"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(176.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.radialGradient(
                    colors = listOf(CoolCyan.copy(alpha = if (isActive) 0.18f else 0.08f), GlassCardFill)
                )
            )
            .border(1.dp, CoolCyan.copy(alpha = if (isActive) 0.55f else 0.22f), RoundedCornerShape(20.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension * 0.72f

            if (isActive) {
                for (ring in 0..2) {
                    val p = (wavePhase + ring * 0.33f) % 1f
                    drawCircle(
                        color = CoolCyan.copy(alpha = (1f - p) * 0.45f),
                        radius = p * maxR,
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }

                // Rising frost particles synced to active cooling
                for (i in 0 until 18) {
                    val xRatio = ((i * 37 + 13) % 100) / 100f
                    val yOffset = (particlePhase + (i * 0.17f)) % 1f
                    val px = size.width * xRatio
                    val py = size.height * (1f - yOffset)
                    val alpha = sin(yOffset * PI).toFloat().coerceIn(0f, 1f) * 0.7f
                    drawCircle(
                        color = Color(0xFFA5F3FC).copy(alpha = alpha),
                        radius = (2f + (i % 3)).dp.toPx(),
                        center = Offset(px, py)
                    )
                }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
            Text(
                text = if (isActive) "CRYO RECOVERY ACTIVE" else "ACTIVE COOLING READY",
                style = MaterialTheme.typography.labelMedium,
                color = CoolCyan
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${"%.1f".format(startTempC)}°C",
                    style = TabularMonoMedium,
                    color = TextSecondary
                )
                Text(text = "→", style = TabularMonoMedium, color = CoolCyan)
                RollingNumericTicker(
                    text = "${"%.1f".format(currentTempC)}°C",
                    style = TabularMonoHero,
                    color = TextPrimary
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "$wattageDropLabel  •  $velocityLabel",
                style = TabularMonoSmall,
                color = CoolCyan
            )
            Text(
                text = "Target ${"%.1f".format(targetTempC)}°C",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
        }
    }
}

@Composable
fun ShimmerLoadingCard(
    stageLabel: String,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "ai_shimmer")
    val shift by transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_x"
    )
    val shimmerBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.04f),
            CoolCyan.copy(alpha = 0.16f),
            Color.White.copy(alpha = 0.04f)
        ),
        start = Offset(shift, 0f),
        end = Offset(shift + 260f, 120f)
    )

    ObsidianGlassCard(modifier = modifier.fillMaxWidth(), accentBorderColor = CoolCyan) {
        Text(
            text = stageLabel,
            style = MaterialTheme.typography.titleSmall,
            color = CoolCyan,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(12.dp))
        repeat(3) { idx ->
            Box(
                modifier = Modifier
                    .fillMaxWidth(if (idx == 2) 0.65f else 1f)
                    .height(if (idx == 0) 22.dp else 14.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(shimmerBrush)
            )
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}
