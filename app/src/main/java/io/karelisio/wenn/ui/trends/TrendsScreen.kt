package io.karelisio.wenn.ui.trends

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.karelisio.wenn.R
import io.karelisio.wenn.data.CycleRepository
import io.karelisio.wenn.domain.TrendsStats
import io.karelisio.wenn.domain.computeTrendsStats
import io.karelisio.wenn.domain.niceAxisTicks
import io.karelisio.wenn.ui.components.StaggeredAppear
import io.karelisio.wenn.ui.components.rememberCountUp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val MONTH_FORMAT = DateTimeFormatter.ofPattern("MMM", Locale.FRENCH)
private val DAY_FORMAT = DateTimeFormatter.ofPattern("d MMM", Locale.FRENCH)
private val INTENSITY_TICKS = listOf(0.0, 1.0, 2.0, 3.0)

/** Tendances (Trends.tsx) : moyennes, longueur des cycles, flux et douleurs. */
@Composable
fun TrendsScreen(repository: CycleRepository) {
    val cycleDays by repository.cycleDays.collectAsStateWithLifecycle(emptyList())
    val fallbackCycle by repository.averageCycleLength.collectAsStateWithLifecycle(CycleRepository.DEFAULT_CYCLE_LENGTH)
    val fallbackPeriod by repository.averagePeriodLength.collectAsStateWithLifecycle(CycleRepository.DEFAULT_PERIOD_LENGTH)
    val stats = remember(cycleDays, fallbackCycle, fallbackPeriod) {
        computeTrendsStats(cycleDays, fallbackCycle, fallbackPeriod, LocalDate.now())
    }

    val colors = MaterialTheme.colorScheme
    val gradientHeight = with(LocalDensity.current) { 320.dp.toPx() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .background(Brush.verticalGradient(listOf(colors.primaryContainer, colors.background), endY = gradientHeight))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        StaggeredAppear(0) {
            Column {
                Text(
                    text = stringResource(R.string.nav_trends),
                    style = MaterialTheme.typography.headlineLarge,
                    color = colors.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.trends_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        StatsCard(stats)
        CycleLengthCard(stats)
        IntensityCards(stats)
    }
}

@Composable
private fun StatsCard(stats: TrendsStats) {
    // Compteurs qui montent jusqu'à leur valeur à l'ouverture.
    val averageCycle = rememberCountUp(stats.averageCycleLength)
    val averagePeriod = rememberCountUp(stats.averagePeriodLength)
    val variability = stats.variability?.let { rememberCountUp(it) }
    TrendsCard(index = 1) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Stat(stringResource(R.string.trends_average), stringResource(R.string.trends_days_value, averageCycle), Modifier.weight(1f))
            Stat(stringResource(R.string.trends_period), stringResource(R.string.trends_days_value, averagePeriod), Modifier.weight(1f))
            Stat(
                stringResource(R.string.trends_variability),
                variability?.let { stringResource(R.string.trends_variability_value, it) } ?: stringResource(R.string.trends_no_value),
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun CycleLengthCard(stats: TrendsStats) {
    TrendsCard(index = 2, title = stringResource(R.string.trends_cycle_length_title)) {
        if (stats.cycleLengths.isEmpty()) {
            Text(stringResource(R.string.trends_cycle_length_empty), style = MaterialTheme.typography.bodyMedium)
        } else {
            val lengths = stats.cycleLengths.map { it.length }
            val ticks = remember(lengths, stats.averageCycleLength) {
                niceAxisTicks(maxOf(lengths.max(), stats.averageCycleLength).toDouble())
            }
            val daysFormat = stringResource(R.string.trends_cycle_value)
            LineChart(
                labels = stats.cycleLengths.map { LocalDate.parse(it.start).format(MONTH_FORMAT) },
                series = listOf(
                    ChartSeries(stringResource(R.string.trends_series_cycle), lengths.map { it.toDouble() }, MaterialTheme.colorScheme.primary),
                ),
                yTicks = ticks,
                yTickLabel = { it.toInt().toString() },
                valueLabel = { daysFormat.format(Locale.FRENCH, it.toInt()) },
                height = 240.dp,
                referenceY = stats.averageCycleLength.toDouble(),
                showPointValues = true,
            )
        }
    }
}

@Composable
private fun IntensityCards(stats: TrendsStats) {
    val levelLabels = mapOf(
        0.5 to stringResource(R.string.trends_level_spotting),
        1.0 to stringResource(R.string.trends_level_light),
        2.0 to stringResource(R.string.trends_level_medium),
        3.0 to stringResource(R.string.trends_level_strong),
    )
    // Graduations 1-3 seulement (0 = axe), comme ticks={[1, 2, 3]} de la v1.
    val tickLabel: (Double) -> String = { if (it == 0.0) "" else levelLabels[it].orEmpty() }
    val valueLabel: (Double) -> String = { levelLabels[it] ?: "—" }
    val labels = remember(stats.intensity) { stats.intensity.map { LocalDate.parse(it.date).format(DAY_FORMAT) } }
    val flow = ChartSeries(stringResource(R.string.trends_series_flow), stats.intensity.map { it.flow }, MaterialTheme.colorScheme.primary)
    val pain = ChartSeries(stringResource(R.string.trends_series_pain), stats.intensity.map { it.pain }, MaterialTheme.colorScheme.tertiary)

    TrendsCard(index = 3, title = stringResource(R.string.trends_flow_title)) {
        if (!stats.hasFlow) {
            EmptyText(stringResource(R.string.trends_flow_empty))
        } else {
            LineChart(labels, listOf(flow), INTENSITY_TICKS, tickLabel, valueLabel, height = 210.dp)
        }
    }
    TrendsCard(index = 4, title = stringResource(R.string.trends_pain_title)) {
        if (!stats.hasPain) {
            EmptyText(stringResource(R.string.trends_pain_empty))
        } else {
            LineChart(labels, listOf(pain), INTENSITY_TICKS, tickLabel, valueLabel, height = 210.dp)
        }
    }
    TrendsCard(index = 5, title = stringResource(R.string.trends_compare_title)) {
        if (stats.intensity.isEmpty()) {
            EmptyText(stringResource(R.string.trends_compare_empty))
        } else {
            LineChart(
                labels = labels,
                series = listOf(flow.copy(dotRadius = 4.dp), pain.copy(dotRadius = 4.dp)),
                yTicks = INTENSITY_TICKS,
                yTickLabel = tickLabel,
                valueLabel = valueLabel,
                height = 220.dp,
                showLegend = true,
            )
        }
    }
}

@Composable
private fun EmptyText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun TrendsCard(index: Int, title: String? = null, content: @Composable () -> Unit) {
    StaggeredAppear(index) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (title != null) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                content()
            }
        }
    }
}
