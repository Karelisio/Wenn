package io.karelisio.wenn.ui.trends

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.karelisio.wenn.R
import io.karelisio.wenn.ui.theme.rememberReduceMotion
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

/** Une courbe : une valeur par libellé de l'axe X (null = pas de point, la ligne relie les voisins). */
data class ChartSeries(
    val name: String,
    val values: List<Double?>,
    val color: Color,
    val dotRadius: Dp = 5.dp,
)

/**
 * Courbes en Canvas, à la manière des LineChart recharts de la v1 : grille en
 * pointillés, axes, ligne monotone, points, ligne de référence facultative et
 * valeurs au-dessus des points. Les courbes se dessinent de gauche à droite à
 * l'entrée (sauf « Supprimer les animations »). Toucher un point affiche son
 * détail sous le graphique (l'info-bulle de la v1).
 */
@Composable
fun LineChart(
    labels: List<String>,
    series: List<ChartSeries>,
    yTicks: List<Double>,
    yTickLabel: (Double) -> String,
    valueLabel: (Double) -> String,
    height: Dp,
    modifier: Modifier = Modifier,
    referenceY: Double? = null,
    showPointValues: Boolean = false,
    showLegend: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val axisStyle = TextStyle(fontSize = 11.sp, color = colors.onSurfaceVariant)
    val valueStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.onSurface)
    val yMin = yTicks.first()
    val yMax = yTicks.last()

    val reduceMotion = rememberReduceMotion()
    val reveal = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion) reveal.snapTo(1f) else reveal.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
    }
    var selected by rememberSaveable(labels.size) { mutableStateOf<Int?>(null) }

    // Marges du tracé : largeur des graduations à gauche, place des libellés en bas.
    val yLabelWidth = remember(yTicks, axisStyle) {
        yTicks.maxOf { textMeasurer.measure(yTickLabel(it), axisStyle).size.width }
    }
    val xLabelHeight = remember(axisStyle) { textMeasurer.measure("0", axisStyle).size.height }
    val maxXLabelWidth = remember(labels, axisStyle) {
        labels.maxOfOrNull { textMeasurer.measure(it, axisStyle).size.width } ?: 0
    }
    val geometry = with(density) {
        ChartGeometry(
            left = yLabelWidth + 8.dp.toPx() + 10.dp.toPx(),
            rightInset = 14.dp.toPx(),
            top = (if (showPointValues) 22.dp else 10.dp).toPx(),
            bottom = xLabelHeight + 8.dp.toPx(),
        )
    }

    val description = buildChartDescription(labels, series, valueLabel)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height)
                .semantics { contentDescription = description }
                .pointerInput(labels.size, geometry) {
                    detectTapGestures { offset ->
                        val index = geometry.nearestIndex(offset.x, size.width.toFloat(), labels.size)
                        selected = if (index == selected) null else index
                    }
                },
        ) {
            val plotBottom = size.height - geometry.bottom
            val plotRight = size.width - geometry.rightInset
            val axisLeft = geometry.left - 10.dp.toPx()
            fun yAt(value: Double): Float =
                (plotBottom - (value - yMin) / (yMax - yMin) * (plotBottom - geometry.top)).toFloat()
            fun xAt(index: Int): Float = geometry.xAt(index, size.width, labels.size)

            // Grille en pointillés (horizontale aux graduations, verticale à chaque point).
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
            val gridColor = colors.outline.copy(alpha = 0.2f)
            yTicks.forEach { tick ->
                val y = yAt(tick)
                drawLine(gridColor, Offset(axisLeft, y), Offset(plotRight + 4.dp.toPx(), y), 1.dp.toPx(), pathEffect = dash)
            }
            labels.indices.forEach { i ->
                drawLine(gridColor, Offset(xAt(i), geometry.top), Offset(xAt(i), plotBottom), 1.dp.toPx(), pathEffect = dash)
            }
            // Axes.
            val axisColor = colors.onSurfaceVariant.copy(alpha = 0.6f)
            drawLine(axisColor, Offset(axisLeft, plotBottom), Offset(plotRight + 4.dp.toPx(), plotBottom), 1.dp.toPx())
            drawLine(axisColor, Offset(axisLeft, geometry.top - 4.dp.toPx()), Offset(axisLeft, plotBottom), 1.dp.toPx())
            yTicks.forEach { tick ->
                val layout = textMeasurer.measure(yTickLabel(tick), axisStyle)
                drawText(layout, topLeft = Offset(axisLeft - 6.dp.toPx() - layout.size.width, yAt(tick) - layout.size.height / 2f))
            }
            // Libellés X : un sur [step] quand ils se chevaucheraient, le dernier toujours montré.
            val spacing = if (labels.size > 1) (plotRight - geometry.left) / (labels.size - 1) else Float.MAX_VALUE
            val step = max(1, ceil((maxXLabelWidth + 6.dp.toPx()) / spacing).toInt())
            labels.forEachIndexed { i, label ->
                if ((labels.size - 1 - i) % step != 0) return@forEachIndexed
                val layout = textMeasurer.measure(label, axisStyle)
                val x = (xAt(i) - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
                drawText(layout, topLeft = Offset(x, plotBottom + 6.dp.toPx()))
            }
            referenceY?.let { ref ->
                val y = yAt(ref)
                drawLine(
                    colors.primary,
                    Offset(geometry.left - 10.dp.toPx(), y),
                    Offset(plotRight + 4.dp.toPx(), y),
                    1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
                )
            }
            selected?.let { i ->
                drawLine(colors.outline, Offset(xAt(i), geometry.top), Offset(xAt(i), plotBottom), 1.dp.toPx())
            }

            // Courbes et points, dévoilés de gauche à droite.
            clipRect(right = size.width * reveal.value) {
                series.forEach { s ->
                    val points = s.values.mapIndexedNotNull { i, v -> v?.let { Offset(xAt(i), yAt(it)) } }
                    drawPath(monotonePath(points), s.color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                    s.values.forEachIndexed { i, v ->
                        if (v == null) return@forEachIndexed
                        val center = Offset(xAt(i), yAt(v))
                        val radius = if (i == selected) 6.dp.toPx() else s.dotRadius.toPx()
                        drawCircle(s.color, radius, center)
                        if (showPointValues) {
                            val layout = textMeasurer.measure(valueLabelShort(v), valueStyle)
                            drawText(
                                layout,
                                topLeft = Offset(center.x - layout.size.width / 2f, center.y - radius - 4.dp.toPx() - layout.size.height),
                            )
                        }
                    }
                }
            }
        }
        if (showLegend) Legend(series)
        SelectionDetail(selected?.takeIf { it < labels.size }, labels, series, valueLabel)
    }
}

/** Positions horizontales des points (échelle « point » de recharts : un seul point au centre). */
private data class ChartGeometry(val left: Float, val rightInset: Float, val top: Float, val bottom: Float) {
    fun xAt(index: Int, width: Float, count: Int): Float {
        val right = width - rightInset
        return if (count <= 1) (left + right) / 2f else left + (right - left) * index / (count - 1)
    }

    fun nearestIndex(x: Float, width: Float, count: Int): Int? =
        if (count == 0) null else (0 until count).minBy { abs(xAt(it, width, count) - x) }
}

private fun valueLabelShort(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()

private fun monotonePath(points: List<Offset>): Path {
    val path = Path()
    if (points.isEmpty()) return path
    path.moveTo(points[0].x, points[0].y)
    val tangents = monotoneTangents(FloatArray(points.size) { points[it].x }, FloatArray(points.size) { points[it].y })
    for (i in 0 until points.size - 1) {
        val p0 = points[i]
        val p1 = points[i + 1]
        val h = (p1.x - p0.x) / 3f
        path.cubicTo(p0.x + h, p0.y + h * tangents[i], p1.x - h, p1.y - h * tangents[i + 1], p1.x, p1.y)
    }
    return path
}

@Composable
private fun Legend(series: List<ChartSeries>) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
    ) {
        series.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(10.dp).background(s.color, CircleShape))
                Text(s.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Détail du point touché (ou l'indication pour toucher un point). */
@Composable
private fun SelectionDetail(
    index: Int?,
    labels: List<String>,
    series: List<ChartSeries>,
    valueLabel: (Double) -> String,
) {
    val style = MaterialTheme.typography.bodySmall
    if (index == null) {
        Text(stringResource(R.string.trends_tap_hint), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val parts = series.map { s -> stringResource(R.string.trends_point, s.name, s.values[index]?.let(valueLabel) ?: "—") }
    Text(
        text = (listOf(labels[index]) + parts).joinToString(" · "),
        style = style,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

/** Lecture TalkBack : « libellé — série : valeur » pour chaque point. */
@Composable
private fun buildChartDescription(
    labels: List<String>,
    series: List<ChartSeries>,
    valueLabel: (Double) -> String,
): String {
    val lines = labels.mapIndexed { i, label ->
        val values = series.mapNotNull { s -> s.values[i]?.let { "${s.name} : ${valueLabel(it)}" } }
        "$label — ${values.joinToString(", ")}"
    }
    return lines.joinToString(". ")
}
