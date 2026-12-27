package com.nagi.naminori.watch

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale

// ---------------------------------------------------------------- Phone palette
// Same colours as the Nagi Launcher home screen and the Naminori widget on the phone:
// pure black, white text with alpha steps, and the orange Flame heatmap ramp.

val Bg = Color(0xFF000000)
val Ink = Color(0xFFFFFFFF)
val Muted = Ink.copy(alpha = 0.55f)
val Subtle = Ink.copy(alpha = 0.68f)
val Faint = Ink.copy(alpha = 0.14f)
val Fill = Ink.copy(alpha = 0.08f)
val FillHi = Ink.copy(alpha = 0.14f)
val Track = Ink.copy(alpha = 0.12f)
val Stroke = Ink.copy(alpha = 0.18f)

val Flame0 = Ink.copy(alpha = 0.09f)
val Flame1 = Color(0xFF4A1E0A)
val Flame2 = Color(0xFF7F3710)
val Flame3 = Color(0xFFBC5817)
val Flame4 = Color(0xFFF08A2C)
val Flame5 = Color(0xFFFFC77A)
val Accent = Flame4
val AccentBright = Flame5
val OnAccent = Color(0xFF140A03)
val Bad = Color(0xFFFF9A86)

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold)
)


@Composable
fun StyledText(
    text: String,
    size: TextUnit,
    color: Color = Ink,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    textAlign: TextAlign = TextAlign.Start,
    lineHeight: TextUnit = TextUnit.Unspecified,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    fontFamily: FontFamily? = Inter,
    shadow: Shadow? = null
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontSize = size,
            fontWeight = weight,
            textAlign = textAlign,
            lineHeight = lineHeight,
            letterSpacing = letterSpacing,
            fontFamily = fontFamily,
            shadow = shadow
        ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        softWrap = true
    )
}

@Composable
fun StyledAnnotated(
    text: AnnotatedString,
    size: TextUnit,
    color: Color = Ink,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    textAlign: TextAlign = TextAlign.Start,
    lineHeight: TextUnit = TextUnit.Unspecified,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    fontFamily: FontFamily? = Inter
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontSize = size,
            fontWeight = weight,
            textAlign = textAlign,
            lineHeight = lineHeight,
            letterSpacing = letterSpacing,
            fontFamily = fontFamily
        ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        softWrap = true
    )
}

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sub: String? = null,
    background: Color = Accent,
    foreground: Color = OnAccent,
    subColor: Color? = null,
    height: Dp = 42.dp,
    enabled: Boolean = true,
    horizontalPadding: Dp = 6.dp,
    textSize: TextUnit = 13.5.sp,
    subSize: TextUnit = 9.sp,
    weight: FontWeight = FontWeight.Bold
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
        label = "pillPress"
    )
    val shape = RoundedCornerShape(50)
    val fill = if (pressed) lerp(background, foreground, 0.16f) else background
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.38f
            }
            .height(height)
            .clip(shape)
            .background(fill)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = horizontalPadding)
        ) {
            StyledText(
                text = text,
                size = textSize,
                weight = weight,
                color = foreground,
                maxLines = 1,
                textAlign = TextAlign.Center,
                lineHeight = textSize * 1.15f
            )
            if (!sub.isNullOrBlank()) {
                StyledText(
                    text = sub,
                    size = subSize,
                    weight = FontWeight.Normal,
                    color = subColor ?: foreground.copy(alpha = 0.72f),
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    lineHeight = subSize * 1.2f
                )
            }
        }
    }
}

@Composable
fun CircleButton(
    text: String,
    sub: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color = FillHi,
    foreground: Color = Ink,
    subColor: Color? = null,
    size: Dp = 60.dp,
    enabled: Boolean = true,
    textSize: TextUnit = 13.5.sp,
    subSize: TextUnit = 8.5.sp
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.91f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
        label = "circlePress"
    )
    val fill = if (pressed) lerp(background, foreground, 0.16f) else background
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.38f
            }
            .size(size)
            .clip(CircleShape)
            .background(fill)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            StyledText(
                text = text,
                size = textSize,
                weight = FontWeight.Bold,
                color = foreground,
                maxLines = 1,
                textAlign = TextAlign.Center,
                lineHeight = textSize * 1.12f
            )
            if (!sub.isNullOrBlank()) {
                StyledText(
                    text = sub,
                    size = subSize,
                    weight = FontWeight.Normal,
                    color = subColor ?: foreground.copy(alpha = 0.72f),
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    lineHeight = subSize * 1.2f
                )
            }
        }
    }
}

/** Low-emphasis text action with a comfortable touch area. */
@Composable
fun TextLink(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Muted,
    textSize: TextUnit = 11.sp
) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .padding(horizontal = 18.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        StyledText(
            text = text,
            size = textSize,
            color = color,
            weight = FontWeight.SemiBold,
            maxLines = 1,
            textAlign = TextAlign.Center
        )
    }
}

/** Thin progress arc around the whole watch bezel. */
@Composable
fun BezelProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = Accent,
    track: Color = Track,
    stroke: Dp = 3.dp,
    inset: Dp = 5.5.dp
) {
    val p by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 750, easing = FastOutSlowInEasing),
        label = "bezel"
    )
    Canvas(modifier.fillMaxSize()) {
        val sw = stroke.toPx()
        val insetPx = inset.toPx()
        val d = size.minDimension - 2f * insetPx
        if (d <= 0f) return@Canvas
        val topLeft = Offset((size.width - d) / 2f, (size.height - d) / 2f)
        val arcSize = Size(d, d)
        drawArc(
            color = track,
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = sw, cap = StrokeCap.Round)
        )
        if (p > 0.002f) {
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * p,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = sw, cap = StrokeCap.Round)
            )
        }
    }
}

/** Day-progress style bar from the phone home screen: a solid pill and dots for what is left. */
@Composable
fun SegmentedBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
    color: Color = Accent,
    dotColor: Color = Ink.copy(alpha = 0.22f)
) {
    val p by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "segbar"
    )
    Canvas(modifier.height(height)) {
        val h = size.height
        val dotRadius = 1.1.dp.toPx() * (h / 6.dp.toPx())
        val dotStep = 3.4.dp.toPx() * (h / 6.dp.toPx())
        var x = dotRadius
        while (x < size.width) {
            drawCircle(
                color = dotColor,
                radius = dotRadius,
                center = Offset(x, h / 2f)
            )
            x += dotStep
        }
        if (p > 0.001f) {
            val w = (size.width * p).coerceIn(h, size.width)
            drawRoundRect(
                color = color,
                size = Size(w, h),
                cornerRadius = CornerRadius(h / 2f, h / 2f)
            )
        }
    }
}

@Composable
fun RingProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    stroke: Dp = 5.dp,
    track: Color = Track,
    color: Color = Accent,
    content: @Composable BoxScope.() -> Unit
) {
    val p by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
        label = "ring"
    )
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = stroke.toPx()
            val inset = sw / 2f
            val arcSize = Size(size.width - sw, size.height - sw)
            drawArc(
                color = track,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = sw, cap = StrokeCap.Round)
            )
            if (p > 0.002f) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * p,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = sw, cap = StrokeCap.Round)
                )
            }
        }
        content()
    }
}

@Composable
fun Spinner(modifier: Modifier = Modifier, color: Color = Accent) {
    val transition = rememberInfiniteTransition(label = "spin")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 900, easing = LinearEasing)),
        label = "angle"
    )
    Canvas(modifier) {
        val sw = 3.dp.toPx()
        drawArc(
            color = color,
            startAngle = angle,
            sweepAngle = 250f,
            useCenter = false,
            topLeft = Offset(sw / 2f, sw / 2f),
            size = Size(size.width - sw, size.height - sw),
            style = Stroke(width = sw, cap = StrokeCap.Round)
        )
    }
}

// ---------------------------------------------------------------- Text helpers

/** One short line in the phone stats style: muted label on the left, bright value on the right. */
@Composable
fun StatRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 10.5.sp
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 1.5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        StyledText(text = label, size = fontSize, color = Muted, maxLines = 1, lineHeight = fontSize * 1.3f)
        StyledText(text = value, size = fontSize, color = Ink, weight = FontWeight.SemiBold, maxLines = 1, lineHeight = fontSize * 1.3f)
    }
}

/** Centered phone-style stat line: "Label  Value". */
@Composable
fun StatInline(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 10.5.sp
) {
    Row(
        modifier = modifier.padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StyledText(text = label, size = fontSize, color = Muted, maxLines = 1, lineHeight = fontSize * 1.35f)
        Spacer(Modifier.size(width = 6.dp, height = 1.dp))
        StyledText(text = value, size = fontSize, color = Ink, weight = FontWeight.SemiBold, maxLines = 1, lineHeight = fontSize * 1.35f)
    }
}

/** Small down chevron for tappable selectors. */
@Composable
fun Chevron(
    modifier: Modifier = Modifier,
    color: Color = Muted,
    width: Dp = 9.dp
) {
    Canvas(modifier.size(width = width, height = width * 0.6f)) {
        val w = size.width
        val h = size.height
        val sw = 1.6.dp.toPx().coerceAtMost(h * 0.7f)
        val path = Path().apply {
            moveTo(sw / 2f, sw / 2f)
            lineTo(w / 2f, h - sw / 2f)
            lineTo(w - sw / 2f, sw / 2f)
        }
        drawPath(path, color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Small gear glyph for the review settings button: teeth, body ring and hub. */
@Composable
fun GearIcon(
    color: Color = Subtle,
    modifier: Modifier = Modifier,
    width: Dp = 12.dp
) {
    Canvas(modifier.size(width = width, height = width)) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f
        val teeth = 8
        val toothW = r * 0.36f
        val toothLen = r * 0.46f
        for (i in 0 until teeth) {
            rotate(degrees = (360f / teeth) * i, pivot = c) {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(c.x - toothW / 2f, c.y - r),
                    size = Size(toothW, toothLen),
                    cornerRadius = CornerRadius(toothW * 0.35f, toothW * 0.35f)
                )
            }
        }
        drawCircle(color = color, radius = r * 0.66f, center = c, style = Stroke(width = r * 0.36f))
        drawCircle(color = color, radius = r * 0.16f, center = c)
    }
}

/** Small speaker glyph for the card sound button: cone body plus one or two sound arcs. */
@Composable
fun SpeakerIcon(
    color: Color = Ink,
    playing: Boolean = false,
    modifier: Modifier = Modifier,
    width: Dp = 12.dp
) {
    Canvas(modifier.size(width = width, height = width)) {
        val s = size.minDimension / 24f
        val body = Path().apply {
            moveTo(2.5f * s, 9f * s)
            lineTo(6.5f * s, 9f * s)
            lineTo(12f * s, 4.5f * s)
            lineTo(12f * s, 19.5f * s)
            lineTo(6.5f * s, 15f * s)
            lineTo(2.5f * s, 15f * s)
            close()
        }
        drawPath(body, color)
        val sw = 2.1f * s
        val cx = 11.5f * s
        val cy = 12f * s
        val r1 = 5.2f * s
        drawArc(
            color = color,
            startAngle = -45f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(cx - r1, cy - r1),
            size = Size(r1 * 2f, r1 * 2f),
            style = Stroke(width = sw, cap = StrokeCap.Round)
        )
        if (playing) {
            val r2 = 9.4f * s
            drawArc(
                color = color,
                startAngle = -45f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(cx - r2, cy - r2),
                size = Size(r2 * 2f, r2 * 2f),
                style = Stroke(width = sw, cap = StrokeCap.Round)
            )
        }
    }
}

// ---------------------------------------------------------------- Naminori heatmap

fun heatColor(cards: Int): Color = when {
    cards <= 0 -> Flame0
    cards < 100 -> Flame1
    cards < 300 -> Flame2
    cards < 600 -> Flame3
    cards < 1000 -> Flame4
    else -> Flame5
}

/** Month name in the nominative case ("Декабрь"), for captions like "Декабрь · 395 карточек". */
fun monthTitle(date: LocalDate = LocalDate.now()): String {
    val name = date.month.getDisplayName(JavaTextStyle.FULL_STANDALONE, Locale("ru"))
    return name.replaceFirstChar { it.titlecase(Locale("ru")) }
}

/** The current month as a heatmap calendar, in the Flame palette of the Naminori widget. */
@Composable
fun MonthHeatmap(
    days: Map<LocalDate, Int>,
    modifier: Modifier = Modifier,
    cell: Dp = 13.dp,
    gap: Dp = 3.dp,
    today: LocalDate = LocalDate.now()
) {
    val first = today.withDayOfMonth(1)
    val offset = first.dayOfWeek.value - 1
    val length = today.lengthOfMonth()
    val weeks = (offset + length + 6) / 7
    val shape = RoundedCornerShape(3.5.dp)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        for (week in 0 until weeks) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (col in 0 until 7) {
                    val day = week * 7 + col - offset + 1
                    if (day in 1..length) {
                        val date = first.withDayOfMonth(day)
                        val cards = if (date.isAfter(today)) 0 else days[date] ?: 0
                        Box(Modifier.size(cell).clip(shape).background(heatColor(cards)))
                    } else {
                        Spacer(Modifier.size(cell))
                    }
                }
            }
        }
    }
}
