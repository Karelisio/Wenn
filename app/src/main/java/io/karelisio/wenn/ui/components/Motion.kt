package io.karelisio.wenn.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import io.karelisio.wenn.ui.theme.rememberReduceMotion
import kotlinx.coroutines.delay

/** Délai entre deux éléments d'une liste qui apparaît en cascade. */
private const val STAGGER_MS = 45L

/**
 * Compteur qui monte de 0 jusqu'à [target] à la première apparition, puis suit
 * les changements. Directement à [target] si les animations sont supprimées.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberCountUp(target: Int): Int {
    val reduceMotion = rememberReduceMotion()
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    if (reduceMotion) return target
    val value by animateIntAsState(
        targetValue = if (started) target else 0,
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "countUp",
    )
    return value
}

/**
 * Élément d'une liste qui apparaît en cascade (fondu + léger glissement vers
 * le haut), décalé selon [index]. Rien n'est animé si les animations sont
 * supprimées.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StaggeredAppear(index: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val reduceMotion = rememberReduceMotion()
    val progress = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(Unit) {
        if (progress.value < 1f) {
            delay(index.coerceAtMost(10) * STAGGER_MS)
            progress.animateTo(1f, spec)
        }
    }
    Box(
        modifier.graphicsLayer {
            val p = progress.value
            alpha = p.coerceIn(0f, 1f)
            translationY = (1f - p) * 24.dp.toPx()
        },
    ) { content() }
}
