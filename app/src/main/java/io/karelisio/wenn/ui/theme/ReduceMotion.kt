package io.karelisio.wenn.ui.theme

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Vrai si « Supprimer les animations » est activé (échelle de durée des
 * animations à 0 dans les options d'accessibilité ou de développement) : les
 * animations décoratives doivent alors s'afficher directement à leur état final.
 */
@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
}
