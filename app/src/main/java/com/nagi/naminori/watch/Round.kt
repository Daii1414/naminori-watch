package com.nagi.naminori.watch

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// ---------------------------------------------------------------- Round screen geometry
// The whole app is laid out on a 212 × 212 grid (Galaxy Watch 5 Pro: 450 px at 340 dpi).
// The bezel ring takes the outermost 4 dp; everything inside [RimDp] belongs to the content.
// Controls are horizontal bands whose ends follow the ring, so no corner space is lost.

const val FaceDp = 212f
const val CenterDp = FaceDp / 2f

/** Radius that content and controls may reach: right up to the inner side of the bezel ring. */
const val RimDp = 100.5f

/** Half of the free width at height [y] (dp from the top of the screen). */
fun halfChord(y: Float, radius: Float = RimDp): Float {
    val d = y - CenterDp
    return sqrt((radius * radius - d * d).coerceAtLeast(0f))
}

/** Opaque plate colours: bands also lie over card photos and scrolling text. */
val Plate = Color(0xFF191919)
val PlateHi = Color(0xFF2A2A2A)

/** Maps any round watch to the 212 dp grid, so the bands keep their proportions. */
@Composable
fun RoundFace(content: @Composable () -> Unit) {
    val window = LocalWindowInfo.current.containerSize
    val base = LocalDensity.current
    val side = min(window.width, window.height)
    val density = if (side <= 0) base else Density(side / FaceDp, base.fontScale.coerceAtMost(1.12f))
    CompositionLocalProvider(LocalDensity provides density, content = content)
}

/**
 * A button that fills the screen between heights [top] and [bottom]; its ends follow the ring.
 * [from] / [to] (dp from the vertical axis) cut a part of the band for split buttons.
 * [reach] makes the touch area taller than the visible band by so many dp upwards.
 */
@Composable
fun BoxScope.Band(
    top: Float,
    bottom: Float,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    from: Float = -FaceDp,
    to: Float = FaceDp,
    color: Color = Plate,
    enabled: Boolean = true,
    corner: Float = 7f,
    reach: Float = 0f,
    content: @Composable BoxScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val widest = halfChord(CenterDp.coerceIn(top, bottom))
    val x0 = max(from, -widest)
    val x1 = min(to, widest)
    val fill = if (pressed) lerp(color, Ink, 0.18f) else color
    Box(
        modifier = modifier
            .align(Alignment.TopStart)
            .offset((CenterDp + x0).dp, (top - reach).dp)
            .size((x1 - x0).dp, (bottom - top + reach).dp)
            .drawWithCache {
                // Rounded tips: the shape is shrunk by the corner radius and grown back
                // with a round-joined stroke of the same width.
                val r = corner.dp.toPx()
                val rect = Path().apply { addRect(Rect(r, reach.dp.toPx() + r, size.width - r, size.height - r)) }
                val circle = Path().apply {
                    addOval(Rect(center = Offset(-x0.dp.toPx(), (CenterDp - top + reach).dp.toPx()), radius = RimDp.dp.toPx() - r))
                }
                val shape = Path.combine(PathOperation.Intersect, rect, circle)
                val stroke = Stroke(width = r * 2f, join = StrokeJoin.Round)
                onDrawBehind {
                    drawPath(shape, fill)
                    drawPath(shape, fill, style = stroke)
                }
            }
            .semantics { contentDescription = label }
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .padding(top = reach.dp),
        contentAlignment = Alignment.Center,
        content = content
    )
}

/**
 * A small bare icon at the top arc, centred at [x] (dp from the vertical axis) and [y].
 * Only the icon is visible; the touch area is 32 × 34 dp. A soft shadow keeps it readable on photos.
 */
@Composable
fun BoxScope.RimIcon(
    x: Float,
    y: Float,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .align(Alignment.TopStart)
            .offset((CenterDp + x - 16f).dp, (y - 17f).dp)
            .size(32.dp, 34.dp)
            .drawBehind {
                drawCircle(
                    Brush.radialGradient(
                        0f to Color.Black.copy(alpha = 0.55f),
                        1f to Color.Transparent,
                        center = center,
                        radius = 9.dp.toPx()
                    ),
                    radius = 9.dp.toPx()
                )
            }
            .semantics { contentDescription = label }
            .clickable(remember { MutableInteractionSource() }, indication = null, enabled = enabled, role = Role.Button) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center,
        content = content
    )
}

/** Header of a secondary screen: the narrow top of the circle is one wide "back" button. */
@Composable
fun BoxScope.BackCap(title: String, onClick: () -> Unit) {
    Band(top = CapTop, bottom = CapBottom, onClick = onClick, label = "$title, назад") {
        Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Chevron(Modifier.graphicsLayer { rotationZ = 90f }, color = AccentBright, width = 9.dp)
            Spacer(Modifier.width(4.dp))
            StyledText(title, size = 12.sp, weight = FontWeight.Bold, maxLines = 1, lineHeight = 15.sp)
        }
    }
}

const val CapTop = 6f
const val CapBottom = 38f

/** Scrolling page cut by the inner side of the bezel ring instead of by a rectangle. */
@Composable
fun CircleScroll(
    top: Float,
    bottom: Float,
    modifier: Modifier = Modifier,
    scroll: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit
) {
    Box(modifier.fillMaxSize().padding((CenterDp - RimDp).dp).clip(CircleShape)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(top = (top - CenterDp + RimDp).dp, bottom = bottom.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content
        )
    }
}

/** A list row at full width in the middle of the screen; near the edges it shrinks to the circle. */
fun Modifier.hugCircle(): Modifier = composed {
    val density = LocalDensity.current
    var fit by remember { mutableFloatStateOf(1f) }
    onGloballyPositioned { c ->
        val h = c.size.height / density.density
        val y = c.positionInRoot().y / density.density
        val inset = h * 0.12f // the corners of the row are empty
        val far = if (abs(y + inset - CenterDp) > abs(y + h - inset - CenterDp)) y + inset else y + h - inset
        val half = c.size.width / density.density / 2f
        fit = (halfChord(far) / half).coerceIn(0.5f, 1f)
    }.graphicsLayer {
        scaleX = fit
        scaleY = fit
    }
}
