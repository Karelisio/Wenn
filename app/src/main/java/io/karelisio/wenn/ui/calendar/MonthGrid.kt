package io.karelisio.wenn.ui.calendar

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.karelisio.wenn.R
import io.karelisio.wenn.domain.CycleDay
import io.karelisio.wenn.domain.CyclePrediction
import io.karelisio.wenn.domain.FLOW_SPOKEN
import io.karelisio.wenn.domain.FlowIntensity
import io.karelisio.wenn.domain.dayEmojis
import io.karelisio.wenn.domain.isWithinRange
import io.karelisio.wenn.domain.predictedPeriodDatesUntil
import io.karelisio.wenn.ui.theme.rememberReduceMotion
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

internal val CELL_GAP = 4.dp

private val SPOKEN_DATE_FORMAT = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH)

/** Grille d'un mois, du lundi au dimanche (semaines complètes, comme en v1). */
@Composable
internal fun MonthGrid(
    month: YearMonth,
    today: LocalDate,
    prediction: CyclePrediction,
    daysByDate: Map<String, CycleDay>,
    onDayClick: (String) -> Unit,
) {
    val start = month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val end = month.atEndOfMonth().with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
    // Prédiction projetée sur plusieurs cycles jusqu'au mois affiché.
    val predicted = remember(prediction, end) {
        predictedPeriodDatesUntil(prediction.nextPeriodStart, prediction.averageCycleLength, prediction.averagePeriodLength, end)
    }
    val dates = remember(start, end) { generateSequence(start) { it.plusDays(1) }.takeWhile { it <= end }.toList() }
    val reduceMotion = rememberReduceMotion()

    Column(verticalArrangement = Arrangement.spacedBy(CELL_GAP)) {
        dates.chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(CELL_GAP)) {
                week.forEach { date ->
                    val dateStr = date.toString()
                    val day = daysByDate[dateStr]
                    val flow = day?.flow
                    val isPredicted = flow == null && dateStr in predicted
                    DayCell(
                        state = DayState(
                            date = date,
                            flow = flow,
                            predicted = isPredicted,
                            fertile = flow == null && !isPredicted &&
                                isWithinRange(dateStr, prediction.fertileWindowStart, prediction.fertileWindowEnd),
                            ovulation = dateStr == prediction.ovulationDate,
                            today = date == today,
                            outside = YearMonth.from(date) != month,
                            emojis = day?.let(::dayEmojis),
                        ),
                        reduceMotion = reduceMotion,
                        onClick = { onDayClick(dateStr) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

private data class DayState(
    val date: LocalDate,
    val flow: FlowIntensity?,
    val predicted: Boolean,
    val fertile: Boolean,
    val ovulation: Boolean,
    val today: Boolean,
    val outside: Boolean,
    val emojis: String?,
)

/** Libellé lu par la lecture d'écran : la date complète et ce que les couleurs indiquent. */
@Composable
private fun spokenLabel(state: DayState): String {
    val parts = mutableListOf(state.date.format(SPOKEN_DATE_FORMAT))
    if (state.today) parts += stringResource(R.string.day_today)
    when {
        state.flow != null -> parts += FLOW_SPOKEN.getValue(state.flow)
        state.predicted -> parts += stringResource(R.string.day_predicted_period)
        state.fertile -> parts += stringResource(R.string.day_fertile)
    }
    if (state.ovulation) parts += stringResource(R.string.day_ovulation)
    if (state.emojis != null) parts += stringResource(R.string.day_has_entry)
    return parts.joinToString(", ")
}

/**
 * Une case : forme expressive teintée selon le flux (cookie pour les règles
 * saisies ou prévues, trèfle pour l'ovulation, soleil pour aujourd'hui, rond
 * sinon), numéro du jour, et emoji de la saisie dessous. Un appui la fait
 * rebondir avant d'ouvrir la fiche du jour.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DayCell(state: DayState, reduceMotion: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val periodShape = MaterialShapes.Cookie9Sided.toShape()
    val ovulationShape = MaterialShapes.Clover4Leaf.toShape()
    val todayShape = MaterialShapes.Sunny.toShape()
    val isPeriod = state.flow != null || state.predicted
    // Ovulation en trèfle plein, sauf si le jour porte déjà des règles (point dans le coin).
    val ovulationCell = state.ovulation && !isPeriod
    val shape: Shape = when {
        isPeriod -> periodShape
        ovulationCell -> ovulationShape
        state.today -> todayShape
        else -> CircleShape
    }
    // Mêmes teintes que global.css : plus le flux est abondant, plus c'est marqué.
    val fill = when (state.flow) {
        FlowIntensity.SPOTTING -> colors.primary.copy(alpha = 0.22f)
        FlowIntensity.LEGER -> colors.primary.copy(alpha = 0.48f)
        FlowIntensity.MOYEN -> colors.primary.copy(alpha = 0.75f)
        FlowIntensity.ABONDANT -> colors.primary
        null -> when {
            state.predicted -> colors.primary.copy(alpha = 0.16f)
            ovulationCell -> colors.tertiary
            state.fertile -> colors.tertiary.copy(alpha = 0.30f)
            else -> Color.Transparent
        }
    }
    val strongFlow = state.flow == FlowIntensity.MOYEN || state.flow == FlowIntensity.ABONDANT
    val textColor = when {
        strongFlow -> colors.onPrimary
        ovulationCell -> colors.onTertiary
        else -> colors.onSurface
    }
    val todayRing = when {
        strongFlow -> colors.onPrimary
        ovulationCell -> colors.onTertiary
        else -> colors.primary
    }
    val fertileRing = colors.tertiary.copy(alpha = 0.65f)
    val label = spokenLabel(state)

    val scope = rememberCoroutineScope()
    val bounce = remember { Animatable(1f) }
    val bounceSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val click = {
        if (!reduceMotion) {
            scope.launch {
                bounce.animateTo(0.8f, bounceSpec)
                bounce.animateTo(1f, bounceSpec)
            }
        }
        onClick()
    }

    Column(
        modifier = modifier
            .alpha(if (state.outside) 0.3f else 1f)
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = click)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick { click(); true }
            }
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .graphicsLayer {
                    scaleX = bounce.value
                    scaleY = bounce.value
                }
                .drawBehind {
                    if (fill != Color.Transparent) drawShape(shape, fill)
                    if (state.predicted) strokeShape(shape, colors.primary, 1.5.dp, dashed = true)
                    if (state.today) strokeShape(shape, todayRing, 2.dp, inset = if (ovulationCell) 2.dp else 0.dp)
                    // Fenêtre fertile : anneau, à l'intérieur de celui d'aujourd'hui.
                    if (state.fertile && !ovulationCell) {
                        strokeShape(shape, fertileRing, 1.5.dp, inset = if (state.today) 2.dp else 0.dp)
                    }
                    if (state.ovulation && !ovulationCell) {
                        val r = 3.dp.toPx()
                        drawCircle(colors.tertiary, r, Offset(size.width - r - 2.dp.toPx(), r + 2.dp.toPx()))
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = state.date.dayOfMonth.toString(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (state.today || state.flow != null || ovulationCell) FontWeight.Bold else FontWeight.Medium,
                color = textColor,
            )
        }
        Box(Modifier.fillMaxWidth().height(12.dp), contentAlignment = Alignment.Center) {
            state.emojis?.let {
                BasicText(
                    text = it,
                    style = TextStyle(color = colors.onSurfaceVariant),
                    maxLines = 1,
                    softWrap = false,
                    autoSize = TextAutoSize.StepBased(minFontSize = 5.sp, maxFontSize = 9.sp, stepSize = 0.5.sp),
                )
            }
        }
    }
}

internal fun DrawScope.drawShape(shape: Shape, color: Color) {
    drawOutline(shape.createOutline(size, layoutDirection, this), color)
}

/** Contour de [shape] tracé à l'intérieur de la case (comme un `inset box-shadow`). */
internal fun DrawScope.strokeShape(shape: Shape, color: Color, width: Dp, inset: Dp = 0.dp, dashed: Boolean = false) {
    val strokePx = width.toPx()
    val offset = inset.toPx() + strokePx / 2
    val outline = shape.createOutline(Size(size.width - 2 * offset, size.height - 2 * offset), layoutDirection, this)
    val effect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())) else null
    translate(offset, offset) {
        drawOutline(outline, color, style = Stroke(strokePx, pathEffect = effect))
    }
}
