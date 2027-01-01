package com.worddrill.app.ui.practice

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.worddrill.app.R
import com.worddrill.app.ui.theme.WordDrillThemeTokens

@Composable
internal fun WordCircle(
    text: String,
    diameter: Dp,
    clock: QuestionClock,
    active: Boolean,
    answered: Boolean,
    timedOut: Boolean,
    onReplay: () -> Unit,
) {
    val p = WordDrillThemeTokens.palette
    val time = remember(clock) { mutableLongStateOf(clock.remaining()) }
    // The frame clock only paints the arc. Eligibility and deadline use elapsedRealtime.
    LaunchedEffect(clock, active, answered) {
        time.longValue = clock.remaining()
        if (active && !answered) {
            while (time.longValue > 0L) withFrameNanos { time.longValue = clock.remaining() }
        }
    }
    val seconds by remember(clock) { derivedStateOf { (time.longValue + 999L) / 1000L } }
    val tint = when {
        timedOut -> p.wrong
        answered -> p.textSecondary
        seconds <= 3L -> p.wrong
        else -> p.brand
    }
    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val width = 4.dp.toPx()
            val edge = width / 2f
            drawCircle(color = p.brandSoft.copy(alpha = 0.5f))
            drawCircle(color = p.divider, radius = size.minDimension / 2f - edge, style = Stroke(width))
            val fraction = time.longValue.toFloat() / QuestionClock.LIMIT_MS.toFloat()
            drawArc(
                color = tint, startAngle = -90f, sweepAngle = fraction * 360f, useCenter = false,
                topLeft = Offset(edge, edge), size = Size(size.width - width, size.height - width),
                style = Stroke(width, cap = StrokeCap.Round),
            )
        }
        Text(
            if (timedOut) "超时 · 不认识" else "$seconds 秒",
            modifier = Modifier.offset(y = -(diameter * .31f)), color = tint, fontWeight = FontWeight.SemiBold,
            fontSize = if (diameter < 210.dp) 12.sp else 14.sp, maxLines = 1,
        )
        CircleLabel(text, diameter, Modifier.clickable(onClickLabel = "重听英文", onClick = onReplay))
        Row(
            Modifier.offset(y = diameter * .31f)
                .clickable(onClickLabel = "重听", onClick = onReplay)
                .heightIn(min = 48.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(painterResource(R.drawable.ic_volume_up), null, Modifier.size(18.dp), tint = p.brand)
            Text("重听", color = p.brand, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/** Single tokens stay on one line. Phrases can wrap only at a complete word boundary. */
@Composable
private fun CircleLabel(text: String, diameter: Dp, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val base = MaterialTheme.typography.headlineMedium.copy(
        color = WordDrillThemeTokens.palette.textPrimary, fontWeight = FontWeight.Bold,
        letterSpacing = 0.sp, textAlign = TextAlign.Center,
    )
    val phrase = text.contains(' ')
    val width = diameter * (if (phrase) .81f else .87f)
    val height = diameter * .36f
    val lines = if (phrase) 3 else 1
    val (size, scroll) = remember(text, diameter, density, measurer, base) {
        val maxW = with(density) { width.roundToPx() }
        val maxH = with(density) { height.roundToPx() }
        fun fits(sp: Int): Boolean {
            val style = base.copy(fontSize = sp.sp, lineHeight = (sp * 1.19f).sp)
            val measured = measurer.measure(
                AnnotatedString(text), style = style, softWrap = phrase, maxLines = lines,
                constraints = if (phrase) Constraints(maxWidth = maxW) else Constraints(),
            )
            if (measured.hasVisualOverflow || measured.size.height > maxH) return false
            if (!phrase) return measured.size.width <= maxW - maxOf(6, maxW / 35)
            return (1 until measured.lineCount).all {
                val start = measured.getLineStart(it)
                start > 0 && text[start - 1].isWhitespace()
            }
        }
        var low = (11f / density.fontScale).toInt().coerceIn(7, 11)
        var high = if (phrase) 28 else 42
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (fits(mid)) low = mid else high = mid - 1
        }
        low to !fits(low)
    }
    key(text) {
        Box(modifier.width(width), contentAlignment = Alignment.Center) {
            BasicText(
                text, maxLines = if (scroll) 1 else lines, softWrap = phrase && !scroll,
                style = base.copy(fontSize = size.sp, lineHeight = (size * 1.19f).sp),
                modifier = if (scroll) Modifier.horizontalScroll(rememberScrollState()) else Modifier.fillMaxWidth(),
            )
        }
    }
}
