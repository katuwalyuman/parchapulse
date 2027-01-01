package com.example.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.core.LocalAppStrings
import com.example.ui.theme.BallpointInk
import com.example.ui.theme.Laligurans
import com.example.ui.theme.LocalParchaColors
import com.example.ui.theme.LoktaPaper
import kotlinx.coroutines.delay

/** True when the person has turned animations off in Android's settings. */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** Presses in slightly under a finger, and draws a ring around the control for keyboard focus. */
fun Modifier.tactile(source: InteractionSource): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (pressed) 0.975f else 1f, tween(if (pressed) 150 else 220), label = "press")
    val ring = LocalContentColor.current
    graphicsLayer { scaleX = scale; scaleY = scale }.drawWithContent {
        drawContent()
        if (focused) {
            val gap = 3.dp.toPx()
            drawRoundRect(
                color = ring,
                topLeft = Offset(-gap, -gap),
                size = Size(size.width + gap * 2, size.height + gap * 2),
                cornerRadius = CornerRadius(11.dp.toPx()),
                style = Stroke(2.dp.toPx()),
            )
        }
    }
}

/** Lifts a block into place once, in reading order. */
@Composable
fun Entrance(index: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val still = rememberReducedMotion()
    var played by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (still || played) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) {
            delay(index * 60L)
            progress.animateTo(1f, tween(360, easing = LinearOutSlowInEasing))
        }
        played = true
    }
    Box(
        modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * 16.dp.toPx()
        }
    ) { content() }
}

/** Paper torn off a pad: square top corners and a toothed lower edge. */
val TornSlipShape = GenericShape { size, _ ->
    val teeth = (size.width / 22f).toInt().coerceAtLeast(6)
    val step = size.width / teeth
    val depth = step * 0.42f
    moveTo(0f, 0f)
    lineTo(size.width, 0f)
    lineTo(size.width, size.height - depth)
    for (tooth in teeth downTo 1) {
        lineTo((tooth - 0.5f) * step, size.height)
        lineTo((tooth - 1) * step, size.height - depth)
    }
    close()
}

/** The dashed fold line between parts of a slip. */
@Composable
fun FoldLine(modifier: Modifier = Modifier, color: Color = LocalParchaColors.current.rule) {
    Canvas(modifier.fillMaxWidth().height(1.dp)) {
        drawLine(
            color = color,
            start = Offset(0f, size.height / 2),
            end = Offset(size.width, size.height / 2),
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
        )
    }
}

private fun DrawScope.penStroke() = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

private fun scribble(left: Float, y: Float, width: Float, wave: Float) = Path().apply {
    moveTo(left, y)
    val loops = (width / (wave * 2.2f)).toInt().coerceAtLeast(2)
    val step = width / loops
    repeat(loops) { loop ->
        val x = left + loop * step
        cubicTo(x + step * 0.2f, y - wave * 1.4f, x + step * 0.6f, y - wave, x + step * 0.5f, y)
        cubicTo(x + step * 0.45f, y + wave * 0.9f, x + step * 0.8f, y + wave * 0.5f, x + step, y)
    }
}

private fun DrawScope.slip(left: Float, top: Float, width: Float, height: Float, paper: Color, ink: Color, accent: Color) {
    val stroke = penStroke()
    val sheet = Path().apply {
        val teeth = 9
        val step = width / teeth
        moveTo(left, top)
        lineTo(left + width, top)
        lineTo(left + width, top + height - step / 2)
        for (tooth in teeth downTo 1) {
            lineTo(left + (tooth - 0.5f) * step, top + height)
            lineTo(left + (tooth - 1) * step, top + height - step / 2)
        }
        close()
    }
    drawPath(sheet, paper)
    val margin = width * 0.13f
    val cross = width * 0.055f
    val crossAt = Offset(left + margin + cross, top + height * 0.12f)
    drawLine(accent, crossAt - Offset(cross, 0f), crossAt + Offset(cross, 0f), stroke.width, StrokeCap.Round)
    drawLine(accent, crossAt - Offset(0f, cross), crossAt + Offset(0f, cross), stroke.width, StrokeCap.Round)
    drawLine(
        ink, Offset(left + width * 0.36f, crossAt.y), Offset(left + width * 0.84f, crossAt.y), stroke.width, StrokeCap.Round,
    )
    listOf(0.62f, 0.46f, 0.68f).forEachIndexed { row, share ->
        drawPath(scribble(left + margin, top + height * (0.32f + row * 0.15f), width * share, width * 0.045f), ink, style = stroke)
    }
    val base = top + height * 0.8f
    val pulse = Path().apply {
        moveTo(left + margin, base)
        lineTo(left + width * 0.38f, base)
        lineTo(left + width * 0.45f, base - height * 0.09f)
        lineTo(left + width * 0.54f, base + height * 0.06f)
        lineTo(left + width * 0.61f, base)
        lineTo(left + width * 0.87f, base)
    }
    drawPath(pulse, accent, style = stroke)
}

/** Two handwritten slips from the same pad. Decorative. */
@Composable
fun SlipIllustration(modifier: Modifier = Modifier) {
    val colors = LocalParchaColors.current
    Canvas(modifier) {
        val slipHeight = size.height * 0.84f
        val slipWidth = (slipHeight * 0.74f).coerceAtMost(size.width * 0.6f)
        val left = (size.width - slipWidth) / 2
        val top = (size.height - slipHeight) / 2
        rotate(9f) {
            slip(left + slipWidth * 0.2f, top, slipWidth, slipHeight, colors.marigold.solid, colors.marigold.onSolid, colors.marigold.onSolid)
        }
        rotate(-5f) {
            slip(left - slipWidth * 0.1f, top, slipWidth, slipHeight, SlipPaper, SlipInk, SlipStamp)
        }
    }
}

// The drawn slip is a physical object, so its paper and ink stay the same in the dark theme.
private val SlipPaper = LoktaPaper
private val SlipInk = BallpointInk
private val SlipStamp = Laligurans

/** A strip of tablets with its printed name. */
private fun DrawScope.tabletStrip(left: Float, top: Float, width: Float, height: Float, paper: Color, ink: Color, accent: Color) {
    val stroke = penStroke()
    val corner = CornerRadius(height * 0.08f)
    drawRoundRect(paper, Offset(left, top), Size(width, height), corner)
    drawRoundRect(ink, Offset(left, top), Size(width, height), corner, style = stroke)
    val nameAt = top + height * 0.19f
    drawLine(accent, Offset(left + width * 0.1f, nameAt), Offset(left + width * 0.46f, nameAt), stroke.width * 1.6f, StrokeCap.Round)
    drawLine(ink, Offset(left + width * 0.56f, nameAt), Offset(left + width * 0.9f, nameAt), stroke.width, StrokeCap.Round)
    for (row in listOf(0.47f, 0.77f)) for (column in listOf(0.16f, 0.387f, 0.613f, 0.84f)) {
        drawCircle(ink, height * 0.105f, Offset(left + width * column, top + height * row), style = stroke)
    }
}

/** Camera corners around a slip, or around a medicine pack: how to frame the photo. Decorative. */
@Composable
fun FramingGuide(isPack: Boolean, modifier: Modifier = Modifier) {
    val corner = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val gap = 14.dp.toPx()
        val arm = 20.dp.toPx()
        val stroke = penStroke()
        val subjectHeight = size.height - 2 * (gap + stroke.width)
        val subjectWidth = subjectHeight * if (isPack) 1.5f else 0.78f
        val left = (size.width - subjectWidth) / 2
        val top = (size.height - subjectHeight) / 2
        if (isPack) {
            tabletStrip(left, top, subjectWidth, subjectHeight, SlipPaper, SlipInk, SlipStamp)
        } else {
            slip(left, top, subjectWidth, subjectHeight, SlipPaper, SlipInk, SlipStamp)
        }
        listOf(
            Triple(left - gap, top - gap, 1f to 1f),
            Triple(left + subjectWidth + gap, top - gap, -1f to 1f),
            Triple(left - gap, top + subjectHeight + gap, 1f to -1f),
            Triple(left + subjectWidth + gap, top + subjectHeight + gap, -1f to -1f),
        ).forEach { (x, y, direction) ->
            drawLine(corner, Offset(x, y), Offset(x + arm * direction.first, y), stroke.width, StrokeCap.Round)
            drawLine(corner, Offset(x, y), Offset(x, y + arm * direction.second), stroke.width, StrokeCap.Round)
        }
    }
}

/** Blank written lines shown while a list loads. */
@Composable
fun LoadingLines(modifier: Modifier = Modifier, rows: Int = 2) {
    val label = LocalAppStrings.current.loading
    val alpha = if (rememberReducedMotion()) {
        0.8f
    } else {
        rememberInfiniteTransition(label = "loading").animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
            label = "loading",
        ).value
    }
    Column(
        modifier = modifier.fillMaxWidth().semantics { contentDescription = label }.graphicsLayer { this.alpha = alpha },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(rows) {
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.medium).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                listOf(0.55f, 0.85f, 0.4f).forEach { share ->
                    Box(
                        Modifier.fillMaxWidth(share).height(12.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.extraSmall)
                    )
                }
            }
        }
    }
}
