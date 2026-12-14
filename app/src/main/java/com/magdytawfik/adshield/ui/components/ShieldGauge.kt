package com.magdytawfik.adshield.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.magdytawfik.adshield.ui.theme.adShieldColors

/**
 * The home dial: a 270° ring that fills with how much has been blocked today, wrapped around a
 * shield. It reads as a gauge rather than a generic progress bar, and it doubles as the on/off
 * control target.
 */
@Composable
fun ShieldGauge(
    progress: Float,
    active: Boolean,
    primaryText: String,
    secondaryText: String,
    modifier: Modifier = Modifier
) {
    val colors = adShieldColors
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 900),
        label = "gauge"
    )
    val accent = if (active) colors.running else colors.stopped
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = size.minDimension * 0.055f
            val inset = stroke * 1.6f
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            val startAngle = 135f
            val sweep = 270f

            drawArc(
                color = trackColor,
                startAngle = startAngle,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            if (animated > 0.001f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        listOf(accent.copy(alpha = 0.55f), accent, accent.copy(alpha = 0.85f))
                    ),
                    startAngle = startAngle,
                    sweepAngle = sweep * animated,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
            // Inner shield, drawn from proportions so it scales with the gauge.
            val cx = size.width / 2f
            val top = size.height * 0.22f
            val bottom = size.height * 0.52f
            val halfWidth = size.width * 0.105f
            val shield = Path().apply {
                moveTo(cx, top)
                lineTo(cx + halfWidth, top + size.height * 0.045f)
                lineTo(cx + halfWidth, (top + bottom) / 2f)
                quadraticTo(cx + halfWidth, bottom - size.height * 0.03f, cx, bottom)
                quadraticTo(cx - halfWidth, bottom - size.height * 0.03f, cx - halfWidth, (top + bottom) / 2f)
                lineTo(cx - halfWidth, top + size.height * 0.045f)
                close()
            }
            drawPath(shield, color = accent.copy(alpha = if (active) 0.16f else 0.10f))
            drawPath(shield, color = accent.copy(alpha = 0.55f), style = Stroke(width = stroke * 0.22f))
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 96.dp)
        ) {
            Text(
                text = primaryText,
                style = MaterialTheme.typography.displayLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = secondaryText,
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** A small status dot plus label, used in the app bar and cards. */
@Composable
fun StatusPill(text: String, color: Color, modifier: Modifier = Modifier) {
    androidx.compose.material3.Surface(
        modifier = modifier,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
        color = color.copy(alpha = 0.14f)
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Canvas(modifier = Modifier.padding(end = 6.dp).size(8.dp)) {
                drawCircle(color = color)
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = color
            )
        }
    }
}
