package io.karelisio.wenn.ui.onboarding

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.karelisio.wenn.AppContainer
import io.karelisio.wenn.DuoSessionState
import io.karelisio.wenn.R
import io.karelisio.wenn.domain.AppMode
import io.karelisio.wenn.ui.components.OrbitLogo
import io.karelisio.wenn.ui.permissions.WennPermission
import io.karelisio.wenn.ui.permissions.openPermissionSettings
import io.karelisio.wenn.ui.permissions.rememberNotificationPermissionRequest
import io.karelisio.wenn.ui.permissions.rememberPermissionGranted
import io.karelisio.wenn.ui.screens.DuoPairingScreen
import io.karelisio.wenn.ui.screens.ModeSelectScreen
import io.karelisio.wenn.ui.theme.rememberReduceMotion
import kotlinx.coroutines.launch

/** Pages de l'onboarding, dans l'ordre. */
private sealed interface OnboardingPage {
    data object Welcome : OnboardingPage
    data object Mode : OnboardingPage
    data object Pairing : OnboardingPage
    data class Permission(val permission: WennPermission, val step: Int, val total: Int) : OnboardingPage
    data object Done : OnboardingPage
}

private fun onboardingPages(mode: AppMode?): List<OnboardingPage> = buildList {
    add(OnboardingPage.Welcome)
    add(OnboardingPage.Mode)
    if (mode == AppMode.DUO) add(OnboardingPage.Pairing)
    val permissions = WennPermission.entries.filter { it.applicable }
    permissions.forEachIndexed { i, p -> add(OnboardingPage.Permission(p, i + 1, permissions.size)) }
    add(OnboardingPage.Done)
}

/**
 * Premier lancement : présentation, choix Solo/Duo, appairage en Duo, une page
 * par autorisation (« Plus tard » toujours possible), puis fin. On avance par
 * les boutons (pas de balayage : l'appairage ne doit pas être sauté par
 * mégarde) ; le retour (prédictif) ramène à la page précédente.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnboardingScreen(container: AppContainer, mode: AppMode?, onFinish: () -> Unit) {
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberReduceMotion()
    val duoState by container.duoSession.collectAsStateWithLifecycle()
    val paired = duoState is DuoSessionState.Paired
    // Choix gardé ici : les pages suivantes en dépendent tout de suite, avant
    // que le réglage enregistré ne revienne par le flux.
    var chosenMode by rememberSaveable { mutableStateOf(mode) }
    val pages = remember(chosenMode) { onboardingPages(chosenMode) }
    val pagerState = rememberPagerState { pages.size }
    val current = pages.getOrElse(pagerState.currentPage) { OnboardingPage.Done }
    val pageSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()

    fun goTo(page: Int) {
        val target = page.coerceIn(0, pages.lastIndex)
        scope.launch {
            if (reduceMotion) pagerState.scrollToPage(target) else pagerState.animateScrollToPage(target, animationSpec = pageSpec)
        }
    }

    fun next() = goTo(pagerState.currentPage + 1)

    fun previous() {
        var target = pagerState.currentPage - 1
        // Déjà appairé : on ne repasse pas par l'appairage.
        if (pages.getOrNull(target) == OnboardingPage.Pairing && paired) target--
        goTo(target)
    }

    fun chooseMode(selected: AppMode) {
        chosenMode = selected
        scope.launch { container.settingsStore.setMode(selected) }
        next()
    }

    // Appairage réussi (sync initiale faite) : page suivante.
    LaunchedEffect(paired, current) {
        if (paired && current == OnboardingPage.Pairing) next()
    }

    // Retour prédictif : la page recule légèrement pendant le geste.
    var backProgress by remember { mutableFloatStateOf(0f) }
    val canGoBack = pagerState.currentPage > 0 && current != OnboardingPage.Pairing
    PredictiveBackHandler(enabled = canGoBack) { events ->
        try {
            events.collect { backProgress = it.progress }
            previous()
        } finally {
            backProgress = 0f
        }
    }
    val backShift by animateFloatAsState(
        targetValue = if (reduceMotion) 0f else backProgress,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "predictiveBack",
    )

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding()) {
            Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.CenterStart) {
                if (canGoBack) {
                    TextButton(onClick = ::previous, modifier = Modifier.padding(start = 8.dp)) {
                        Text(stringResource(R.string.onboarding_back))
                    }
                }
            }
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = false,
                key = { pages[it].toString() },
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer {
                        val scale = 1f - 0.06f * backShift
                        scaleX = scale
                        scaleY = scale
                        translationX = backShift * 24.dp.toPx()
                    },
            ) { index ->
                when (val page = pages[index]) {
                    OnboardingPage.Welcome -> MessagePage(
                        title = stringResource(R.string.onboarding_welcome_title),
                        subtitle = stringResource(R.string.onboarding_welcome_subtitle),
                    ) { OrbitLogo(contentDescription = stringResource(R.string.onboarding_logo_description), size = 140.dp) }
                    OnboardingPage.Mode -> ModeSelectScreen(onSelect = ::chooseMode)
                    OnboardingPage.Pairing -> DuoPairingScreen(
                        unlinked = (duoState as? DuoSessionState.Unpaired)?.unlinked == true,
                        onBack = ::previous,
                        onCreate = container::createSpace,
                        onJoin = container::joinSpace,
                        onDismissUnlinked = container::clearUnlinkedMessage,
                    )
                    is OnboardingPage.Permission -> PermissionPage(page)
                    OnboardingPage.Done -> MessagePage(
                        title = stringResource(R.string.onboarding_done_title),
                        subtitle = stringResource(R.string.onboarding_done_subtitle),
                    ) { OrbitLogo(contentDescription = null, size = 120.dp) }
                }
            }
            BottomBar(
                page = current,
                onNext = ::next,
                onFinish = onFinish,
            )
            PageIndicator(
                count = pages.size,
                current = pagerState.currentPage,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(vertical = 16.dp),
            )
        }
    }
}

/** Boutons du bas : selon la page (le choix du mode et l'appairage ont les leurs). */
@Composable
private fun BottomBar(page: OnboardingPage, onNext: () -> Unit, onFinish: () -> Unit) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .heightIn(min = 104.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Bottom),
    ) {
        when (page) {
            OnboardingPage.Welcome -> PrimaryButton(stringResource(R.string.onboarding_next), onNext)
            OnboardingPage.Done -> PrimaryButton(stringResource(R.string.onboarding_start), onFinish)
            is OnboardingPage.Permission -> {
                val granted = rememberPermissionGranted(page.permission)
                val requestNotifications = rememberNotificationPermissionRequest { }
                if (granted) {
                    PrimaryButton(stringResource(R.string.onboarding_continue), onNext)
                } else {
                    PrimaryButton(stringResource(R.string.permission_allow)) {
                        if (page.permission == WennPermission.NOTIFICATIONS) {
                            requestNotifications()
                        } else {
                            openPermissionSettings(context, page.permission)
                        }
                    }
                    TextButton(onClick = onNext, modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth()) {
                        Text(stringResource(R.string.onboarding_later))
                    }
                }
            }
            OnboardingPage.Mode, OnboardingPage.Pairing -> Unit
        }
    }
}

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        contentPadding = PaddingValues(vertical = 16.dp),
        modifier = Modifier
            .widthIn(max = 400.dp)
            .fillMaxWidth(),
    ) { Text(text, style = MaterialTheme.typography.titleMedium) }
}

/** Page de texte centrée, illustration au-dessus. */
@Composable
private fun MessagePage(title: String, subtitle: String, illustration: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        illustration()
        Spacer(Modifier.height(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private fun permissionEmoji(permission: WennPermission): String = when (permission) {
    WennPermission.NOTIFICATIONS -> "🔔"
    WennPermission.EXACT_ALARMS -> "⏰"
    WennPermission.INSTALL_PACKAGES -> "📦"
    WennPermission.BATTERY -> "🔋"
}

/** Une autorisation : pourquoi elle sert, et une coche animée une fois accordée (revérifiée au retour). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PermissionPage(page: OnboardingPage.Permission) {
    val granted = rememberPermissionGranted(page.permission)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Box(contentAlignment = Alignment.BottomEnd) {
            Box(
                Modifier
                    .size(120.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, MaterialShapes.Cookie9Sided.toShape()),
                contentAlignment = Alignment.Center,
            ) {
                Text(permissionEmoji(page.permission), fontSize = 52.sp, modifier = Modifier.clearAndSetSemantics { })
            }
            AnimatedCheck(granted, Modifier.size(48.dp))
        }
        Text(
            text = stringResource(R.string.onboarding_permission_step, page.step, page.total),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = stringResource(page.permission.title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(page.permission.description),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (page.permission == WennPermission.BATTERY) {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Text(
                    text = stringResource(R.string.onboarding_battery_honor),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        AnimatedVisibility(visible = granted, enter = fadeIn(), exit = fadeOut()) {
            Text(
                text = stringResource(R.string.onboarding_permission_granted),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

/** Pastille qui grossit en ressort puis coche qui se trace. Immédiate si les animations sont supprimées. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AnimatedCheck(checked: Boolean, modifier: Modifier = Modifier) {
    val reduceMotion = rememberReduceMotion()
    val badge = remember { Animatable(if (checked) 1f else 0f) }
    val tick = remember { Animatable(if (checked) 1f else 0f) }
    val badgeSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val tickSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    LaunchedEffect(checked, reduceMotion) {
        val target = if (checked) 1f else 0f
        if (reduceMotion) {
            badge.snapTo(target)
            tick.snapTo(target)
        } else if (checked) {
            badge.animateTo(1f, badgeSpec)
            tick.animateTo(1f, tickSpec)
        } else {
            tick.snapTo(0f)
            badge.animateTo(0f, badgeSpec)
        }
    }
    val fill = MaterialTheme.colorScheme.primary
    val ring = MaterialTheme.colorScheme.background
    val mark = MaterialTheme.colorScheme.onPrimary
    val path = remember { Path() }
    val measure = remember { PathMeasure() }
    val partial = remember { Path() }
    Canvas(modifier) {
        val scale = badge.value.coerceAtLeast(0f)
        if (scale <= 0f) return@Canvas
        val radius = size.minDimension / 2 * scale
        drawCircle(ring, radius)
        drawCircle(fill, radius - 3.dp.toPx() * scale)
        path.reset()
        path.moveTo(size.width * 0.30f, size.height * 0.52f)
        path.lineTo(size.width * 0.44f, size.height * 0.66f)
        path.lineTo(size.width * 0.71f, size.height * 0.37f)
        measure.setPath(path, false)
        partial.reset()
        measure.getSegment(0f, measure.length * tick.value.coerceIn(0f, 1f), partial, true)
        drawPath(partial, mark, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Indicateur de pages : la page courante s'étire en pilule. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PageIndicator(count: Int, current: Int, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.onboarding_page_indicator, current + 1, count)
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { i ->
            val selected = i == current
            val width by animateDpAsState(
                targetValue = if (selected) 24.dp else 8.dp,
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "indicatorWidth",
            )
            val color by animateColorAsState(
                targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                label = "indicatorColor",
            )
            Box(
                Modifier
                    .height(8.dp)
                    .width(width)
                    .background(color, CircleShape),
            )
        }
    }
}
