package io.karelisio.wenn.ui.calendar

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.karelisio.wenn.R
import io.karelisio.wenn.domain.CyclePhase
import io.karelisio.wenn.domain.CyclePrediction
import io.karelisio.wenn.domain.OrbitState
import io.karelisio.wenn.domain.computeOrbitState
import io.karelisio.wenn.ui.components.OrbitLogo
import io.karelisio.wenn.ui.components.rememberCountUp
import io.karelisio.wenn.ui.theme.rememberReduceMotion
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

private val SHORT_DATE_FORMAT = DateTimeFormatter.ofPattern("d MMMM", Locale.FRENCH)

/** Couleur d'une phase, prise dans le thème (Material You). */
@Composable
internal fun phaseColor(phase: CyclePhase): Color {
    val colors = MaterialTheme.colorScheme
    return when (phase) {
        CyclePhase.PERIOD -> colors.primary
        CyclePhase.FOLLICULAR -> colors.secondary
        CyclePhase.FERTILE, CyclePhase.OVULATION -> colors.tertiary
        CyclePhase.LUTEAL -> lerp(colors.primary, colors.secondary, 0.5f)
    }
}

private fun phaseLabel(phase: CyclePhase): Int = when (phase) {
    CyclePhase.PERIOD -> R.string.phase_period
    CyclePhase.FOLLICULAR -> R.string.phase_follicular
    CyclePhase.FERTILE -> R.string.phase_fertile
    CyclePhase.OVULATION -> R.string.phase_ovulation
    CyclePhase.LUTEAL -> R.string.phase_luteal
}

/**
 * En-tête « orbite » du calendrier : l'anneau se remplit jusqu'au jour du
 * cycle, le point s'y pose en ressort, teinté selon la phase. Au centre : jour
 * du cycle et compte à rebours avant les règles. Mêmes informations que
 * l'ancienne carte de résumé (y compris l'ovulation et l'absence de données).
 */
@Composable
internal fun OrbitHeader(prediction: CyclePrediction, today: LocalDate, modifier: Modifier = Modifier) {
    val orbit = remember(prediction, today) { computeOrbitState(prediction, today) }
    val daysUntil = prediction.nextPeriodStart?.let { ChronoUnit.DAYS.between(today, LocalDate.parse(it)).toInt() }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        if (orbit == null || daysUntil == null) {
            Row(
                Modifier.padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                OrbitLogo(contentDescription = null, size = 56.dp)
                Text(
                    text = stringResource(R.string.calendar_no_data),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            OrbitContent(orbit, prediction, daysUntil)
        }
    }
}

@Composable
private fun OrbitContent(orbit: OrbitState, prediction: CyclePrediction, daysUntil: Int) {
    val cycleDay = prediction.currentCycleDay
    val cycleDayText = if (cycleDay != null && cycleDay != 0) {
        stringResource(R.string.calendar_cycle_day, cycleDay)
    } else {
        stringResource(R.string.calendar_cycle_ongoing)
    }
    val periodText = when {
        daysUntil <= 0 -> stringResource(R.string.calendar_period_today)
        daysUntil == 1 -> stringResource(R.string.calendar_period_tomorrow)
        else -> stringResource(R.string.calendar_period_in_days, daysUntil)
    }
    val phaseText = stringResource(phaseLabel(orbit.phase))
    val ovulationText = prediction.ovulationDate?.let {
        stringResource(R.string.calendar_ovulation, LocalDate.parse(it).format(SHORT_DATE_FORMAT))
    }
    val spoken = listOfNotNull(cycleDayText, periodText, phaseText, ovulationText).joinToString(". ")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp)
            // Lu d'une traite par TalkBack, comme l'ancienne carte.
            .clearAndSetSemantics { contentDescription = spoken },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val color by animateColorAsState(phaseColor(orbit.phase), label = "phaseColor")
        Box(Modifier.size(212.dp), contentAlignment = Alignment.Center) {
            OrbitRing(orbit, color, Modifier.fillMaxSize())
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.widthIn(max = 150.dp),
            ) {
                Text(
                    text = cycleDayText,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (daysUntil > 0) {
                    Text(
                        text = rememberCountUp(daysUntil).toString(),
                        style = MaterialTheme.typography.displayMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = pluralStringResource(R.plurals.orbit_days_before, daysUntil),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.widget_period_emoji),
                        style = MaterialTheme.typography.displaySmall,
                    )
                    Text(
                        text = periodText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(10.dp).background(color, CircleShape))
            Text(phaseText, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        }
        if (ovulationText != null) {
            Text(
                text = ovulationText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Anneau : piste, repères (règles, fenêtre fertile), arc du cycle écoulé et point du jour. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OrbitRing(orbit: OrbitState, color: Color, modifier: Modifier = Modifier) {
    val reduceMotion = rememberReduceMotion()
    val colors = MaterialTheme.colorScheme
    val arc = remember { Animatable(if (reduceMotion) orbit.progress else 0f) }
    val dot = remember { Animatable(if (reduceMotion) orbit.progress else 0f) }
    val arcSpec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    val dotSpec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(orbit.progress, reduceMotion) {
        if (reduceMotion) {
            arc.snapTo(orbit.progress)
            dot.snapTo(orbit.progress)
        } else {
            launch { arc.animateTo(orbit.progress, arcSpec) }
            dot.animateTo(orbit.progress, dotSpec)
        }
    }
    val track = colors.surfaceContainerHighest
    val periodMark = colors.primary.copy(alpha = 0.28f)
    val fertileMark = colors.tertiary.copy(alpha = 0.32f)
    val dotRing = colors.surfaceContainerLow
    Canvas(modifier) {
        val stroke = 14.dp.toPx()
        val dotRadius = 12.dp.toPx()
        val radius = size.minDimension / 2 - dotRadius - 2.dp.toPx()
        drawOrbitArc(track, 0f, 1f, radius, stroke, StrokeCap.Butt)
        drawOrbitArc(periodMark, 0f, orbit.periodEnd, radius, stroke, StrokeCap.Butt)
        drawOrbitArc(fertileMark, orbit.fertileStart, orbit.fertileEnd, radius, stroke, StrokeCap.Butt)
        drawOrbitArc(color, 0f, arc.value.coerceIn(0f, 1f), radius, stroke, StrokeCap.Round)

        val angle = Math.toRadians((-90.0 + 360.0 * dot.value))
        val dotCenter = Offset(center.x + radius * cos(angle).toFloat(), center.y + radius * sin(angle).toFloat())
        drawCircle(dotRing, dotRadius + 3.dp.toPx(), dotCenter)
        drawCircle(color, dotRadius, dotCenter)
    }
}

/** Arc de [from] à [to] (fractions du tour, 0 = en haut, sens horaire). */
private fun DrawScope.drawOrbitArc(color: Color, from: Float, to: Float, radius: Float, stroke: Float, cap: StrokeCap) {
    if (to <= from) return
    drawArc(
        color = color,
        startAngle = -90f + 360f * from,
        sweepAngle = 360f * (to - from),
        useCenter = false,
        topLeft = Offset(center.x - radius, center.y - radius),
        size = Size(radius * 2, radius * 2),
        style = Stroke(stroke, cap = cap),
    )
}
