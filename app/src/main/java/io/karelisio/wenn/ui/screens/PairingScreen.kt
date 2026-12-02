package io.karelisio.wenn.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.karelisio.wenn.R
import io.karelisio.wenn.ui.theme.WennTheme
import kotlinx.coroutines.launch

private enum class PairingStep { CHOICE, CREATE, JOIN }

private const val CODE_LENGTH = 6

/**
 * Appairage Duo (Login.tsx) : la titulaire crée l'espace, les autres appareils
 * le rejoignent avec un code à 6 chiffres. [onCreate]/[onJoin] renvoient le
 * message d'erreur, null une fois appairé (après la sync initiale).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DuoPairingScreen(
    unlinked: Boolean,
    onBack: () -> Unit,
    onCreate: suspend (String) -> String?,
    onJoin: suspend (String) -> String?,
    onDismissUnlinked: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableStateOf(PairingStep.CHOICE) }
    val defaultName = stringResource(R.string.pairing_default_name)
    var name by rememberSaveable { mutableStateOf(defaultName) }
    var code by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    // Pas sauvegardé : après recréation de l'activité, l'appel en cours ne répondrait plus ici.
    var loading by remember { mutableStateOf(false) }

    fun go(next: PairingStep) {
        if (loading) return
        error = null
        step = next
    }

    fun back() = if (step == PairingStep.CHOICE) onBack() else go(PairingStep.CHOICE)

    fun submit() {
        if (loading || (step == PairingStep.JOIN && code.length != CODE_LENGTH)) return
        error = null
        loading = true
        onDismissUnlinked()
        scope.launch {
            val result = if (step == PairingStep.CREATE) onCreate(name) else onJoin(code)
            loading = false
            error = result
        }
    }

    BackHandler(enabled = !loading, onBack = ::back)

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
                    .widthIn(max = 400.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(onClick = ::back, enabled = !loading, modifier = Modifier.align(Alignment.Start)) {
                    Text(stringResource(R.string.pairing_back))
                }
                Box(
                    Modifier
                        .size(88.dp)
                        .background(MaterialTheme.colorScheme.tertiaryContainer, MaterialShapes.Cookie9Sided.toShape()),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_stat_wenn),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(44.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.pairing_tagline),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (unlinked) {
                    Text(
                        text = stringResource(R.string.pairing_unlinked),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }

                AnimatedContent(targetState = step, label = "pairingStep") { current ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        when (current) {
                            PairingStep.CHOICE -> {
                                Button(
                                    onClick = { go(PairingStep.CREATE) },
                                    shape = MaterialTheme.shapes.large,
                                    contentPadding = PaddingValues(vertical = 18.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(stringResource(R.string.pairing_owner), style = MaterialTheme.typography.titleMedium) }
                                Button(
                                    onClick = { go(PairingStep.JOIN) },
                                    shape = MaterialTheme.shapes.large,
                                    contentPadding = PaddingValues(vertical = 18.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(stringResource(R.string.pairing_have_code), style = MaterialTheme.typography.titleMedium) }
                            }
                            PairingStep.CREATE -> {
                                Hint(stringResource(R.string.pairing_create_hint))
                                OutlinedTextField(
                                    value = name,
                                    onValueChange = { name = it },
                                    enabled = !loading,
                                    singleLine = true,
                                    label = { Text(stringResource(R.string.pairing_name_label)) },
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { submit() }),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            PairingStep.JOIN -> {
                                Hint(stringResource(R.string.pairing_join_hint))
                                OutlinedTextField(
                                    value = code,
                                    onValueChange = { value -> code = value.filter(Char::isDigit).take(CODE_LENGTH) },
                                    enabled = !loading,
                                    singleLine = true,
                                    placeholder = {
                                        Text("123456", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                                    },
                                    textStyle = TextStyle(fontSize = 24.sp, letterSpacing = 6.sp, textAlign = TextAlign.Center),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { submit() }),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        if (current != PairingStep.CHOICE) {
                            error?.let {
                                Text(
                                    text = it,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                )
                            }
                            Button(
                                onClick = ::submit,
                                enabled = !loading && (current != PairingStep.JOIN || code.length == CODE_LENGTH),
                                shape = MaterialTheme.shapes.large,
                                contentPadding = PaddingValues(vertical = 16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (loading) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                } else {
                                    Text(
                                        stringResource(
                                            if (current == PairingStep.CREATE) R.string.pairing_create else R.string.pairing_join,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Preview(showBackground = true)
@Composable
private fun DuoPairingPreview() {
    WennTheme(dynamicColor = false) {
        DuoPairingScreen(unlinked = true, onBack = {}, onCreate = { null }, onJoin = { null }, onDismissUnlinked = {})
    }
}
