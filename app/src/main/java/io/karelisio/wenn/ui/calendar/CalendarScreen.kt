package io.karelisio.wenn.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.karelisio.wenn.R
import io.karelisio.wenn.data.CycleRepository
import io.karelisio.wenn.domain.AppMode
import io.karelisio.wenn.domain.CycleDay
import io.karelisio.wenn.domain.CyclePrediction
import io.karelisio.wenn.domain.Role
import io.karelisio.wenn.domain.computeCyclePrediction
import io.karelisio.wenn.ui.components.SyncBanner
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Pages du calendrier : ±100 ans autour du mois courant, largement assez. */
private const val PAGE_COUNT = 2401
private const val CURRENT_MONTH_PAGE = PAGE_COUNT / 2

private val MONTH_FORMAT = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.FRENCH)
private val SHORT_DATE_FORMAT = DateTimeFormatter.ofPattern("d MMMM", Locale.FRENCH)

/** Calendrier (Calendar.tsx) : résumé du cycle, grille mensuelle et fiche du jour. */
@Composable
fun CalendarScreen(repository: CycleRepository) {
    val cycleDays by repository.cycleDays.collectAsStateWithLifecycle(emptyList())
    val partnerNotes by repository.partnerNotes.collectAsStateWithLifecycle(emptyList())
    val coupleName by repository.coupleName.collectAsStateWithLifecycle("")
    val role by repository.role.collectAsStateWithLifecycle(null)
    val canEdit by repository.canEdit.collectAsStateWithLifecycle(false)
    val offline by repository.offline.collectAsStateWithLifecycle(false)
    val pendingCount by repository.pendingSyncCount.collectAsStateWithLifecycle(0)
    val fallbackCycle by repository.averageCycleLength.collectAsStateWithLifecycle(CycleRepository.DEFAULT_CYCLE_LENGTH)
    val fallbackPeriod by repository.averagePeriodLength.collectAsStateWithLifecycle(CycleRepository.DEFAULT_PERIOD_LENGTH)

    val today = LocalDate.now()
    val prediction = remember(cycleDays, fallbackCycle, fallbackPeriod, today) {
        computeCyclePrediction(cycleDays, fallbackCycle, fallbackPeriod, today)
    }
    val daysByDate = remember(cycleDays) { cycleDays.associateBy { it.date } }
    var selectedDate by rememberSaveable { mutableStateOf<String?>(null) }

    val colors = MaterialTheme.colorScheme
    val gradientHeight = with(LocalDensity.current) { 320.dp.toPx() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            // Dégradé dans la zone qui défile, comme en v1.
            .background(
                Brush.verticalGradient(
                    listOf(colors.primaryContainer, colors.background),
                    startY = 0f,
                    endY = gradientHeight,
                ),
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Header(coupleName = coupleName, readOnly = role == Role.PARTNER)
        SyncBanner(offline = offline, pendingCount = pendingCount)
        SummaryCard(prediction, today)
        Card(
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 16.dp)) {
                MonthPager(
                    today = today,
                    prediction = prediction,
                    daysByDate = daysByDate,
                    onDayClick = { selectedDate = it },
                )
                Legend(Modifier.padding(top = 16.dp, start = 4.dp, end = 4.dp))
            }
        }
    }

    selectedDate?.let { date ->
        DaySheet(
            date = date,
            existing = daysByDate[date],
            partnerNotes = partnerNotes.filter { it.date == date },
            canEdit = canEdit,
            canAddPartnerNote = repository.mode == AppMode.DUO && !canEdit,
            onSave = { fields -> repository.upsertCycleDay(date, fields) },
            onAddPartnerNote = { message -> repository.addPartnerNote(date, message) },
            onDismiss = { selectedDate = null },
        )
    }
}

@Composable
private fun Header(coupleName: String, readOnly: Boolean) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                painter = painterResource(R.drawable.ic_stat_wenn),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp),
            )
        }
        Text(
            text = if (readOnly) stringResource(R.string.calendar_read_only, coupleName) else coupleName,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SummaryCard(prediction: CyclePrediction, today: LocalDate) {
    // Jours calendaires entre dates locales (pas d'arrondi sur des millisecondes).
    val daysUntilNextPeriod = prediction.nextPeriodStart?.let {
        ChronoUnit.DAYS.between(today, LocalDate.parse(it)).toInt()
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(20.dp)) {
            if (daysUntilNextPeriod != null) {
                val cycleDay = prediction.currentCycleDay
                Text(
                    text = if (cycleDay != null && cycleDay != 0) {
                        stringResource(R.string.calendar_cycle_day, cycleDay)
                    } else {
                        stringResource(R.string.calendar_cycle_ongoing)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = when {
                        daysUntilNextPeriod <= 0 -> stringResource(R.string.calendar_period_today)
                        daysUntilNextPeriod == 1 -> stringResource(R.string.calendar_period_tomorrow)
                        else -> stringResource(R.string.calendar_period_in_days, daysUntilNextPeriod)
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 4.dp),
                )
                prediction.ovulationDate?.let {
                    Text(
                        text = stringResource(R.string.calendar_ovulation, LocalDate.parse(it).format(SHORT_DATE_FORMAT)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.calendar_no_data),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun MonthPager(
    today: LocalDate,
    prediction: CyclePrediction,
    daysByDate: Map<String, CycleDay>,
    onDayClick: (String) -> Unit,
) {
    val baseMonth = remember { YearMonth.now() }
    val pagerState = rememberPagerState(initialPage = CURRENT_MONTH_PAGE) { PAGE_COUNT }
    val scope = rememberCoroutineScope()
    val shownMonth = baseMonth.plusMonths((pagerState.currentPage - CURRENT_MONTH_PAGE).toLong())

    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) } }) {
            Icon(painterResource(R.drawable.ic_chevron_left), stringResource(R.string.calendar_previous_month))
        }
        Text(
            text = shownMonth.format(MONTH_FORMAT).replaceFirstChar { it.titlecase(Locale.FRENCH) },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        IconButton(onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) } }) {
            Icon(painterResource(R.drawable.ic_chevron_right), stringResource(R.string.calendar_next_month))
        }
    }

    Row(Modifier.padding(top = 8.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(CELL_GAP)) {
        DayOfWeek.entries.forEach { day ->
            Text(
                text = day.getDisplayName(TextStyle.NARROW, Locale.FRENCH),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
    }

    HorizontalPager(state = pagerState, verticalAlignment = Alignment.Top, beyondViewportPageCount = 1) { page ->
        MonthGrid(
            month = baseMonth.plusMonths((page - CURRENT_MONTH_PAGE).toLong()),
            today = today,
            prediction = prediction,
            daysByDate = daysByDate,
            onDayClick = onDayClick,
        )
    }
}

@Composable
private fun Legend(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LegendItem(stringResource(R.string.legend_period), fill = colors.primary)
        LegendItem(stringResource(R.string.legend_prediction), fill = colors.primary.copy(alpha = 0.16f), ring = colors.primary)
        LegendItem(
            stringResource(R.string.legend_fertile),
            fill = colors.tertiary.copy(alpha = 0.30f),
            ring = colors.tertiary.copy(alpha = 0.65f),
        )
        LegendItem(stringResource(R.string.legend_ovulation), fill = colors.tertiary)
    }
}

@Composable
private fun LegendItem(label: String, fill: Color, ring: Color? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(10.dp)
                .drawBehind {
                    drawCircle(fill)
                    if (ring != null) {
                        val width = 1.5.dp.toPx()
                        drawCircle(ring, radius = size.minDimension / 2 - width / 2, style = Stroke(width))
                    }
                },
        )
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
