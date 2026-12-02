package io.karelisio.wenn.ui.calendar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.karelisio.wenn.R
import io.karelisio.wenn.domain.CycleDay
import io.karelisio.wenn.domain.CycleDayFields
import io.karelisio.wenn.domain.FLOW_INTENSITY_EMOJI
import io.karelisio.wenn.domain.FLOW_LABELS
import io.karelisio.wenn.domain.FLOW_VALUES
import io.karelisio.wenn.domain.MOOD_OPTIONS
import io.karelisio.wenn.domain.PAIN_EMOJI
import io.karelisio.wenn.domain.PAIN_LABELS
import io.karelisio.wenn.domain.PAIN_VALUES
import io.karelisio.wenn.domain.PartnerNote
import io.karelisio.wenn.domain.SYMPTOM_LABELS
import io.karelisio.wenn.domain.SYMPTOM_OPTIONS
import io.karelisio.wenn.domain.isCustomMood
import io.karelisio.wenn.domain.isCustomSymptom
import io.karelisio.wenn.ui.theme.rememberReduceMotion
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Durée de la goutte qui tombe puis de l'onde, à l'enregistrement. */
private const val SAVE_DROP_MS = 560

private val TITLE_FORMAT = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH)

/** « mercredi 2 décembre » -> « Mercredi 2 Décembre » (text-transform: capitalize de la v1). */
private fun capitalizeWords(text: String) =
    text.split(" ").joinToString(" ") { word -> word.replaceFirstChar { it.titlecase(Locale.FRENCH) } }

/**
 * Fiche de saisie d'un jour (DaySheet.tsx). Les cinq champs sont envoyés
 * ensemble à l'enregistrement ; la saisie n'est plus remplacée par la version
 * enregistrée dès qu'elle a été modifiée.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DaySheet(
    date: String,
    existing: CycleDay?,
    partnerNotes: List<PartnerNote>,
    canEdit: Boolean,
    onSave: suspend (CycleDayFields) -> Result<Unit>,
    onDismiss: () -> Unit,
    /** Duo, partenaire : ajout d'un mot doux / rappel sur ce jour. */
    canAddPartnerNote: Boolean = false,
    onAddPartnerNote: suspend (String) -> Result<Unit> = { Result.success(Unit) },
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    var flow by remember(date) { mutableStateOf(existing?.flow) }
    var vaginalPain by remember(date) { mutableStateOf(existing?.vaginalPain) }
    var symptoms by remember(date) { mutableStateOf(existing?.symptoms.orEmpty()) }
    var mood by remember(date) { mutableStateOf(existing?.mood) }
    var note by remember(date) { mutableStateOf(existing?.note.orEmpty()) }
    var customSymptom by remember(date) { mutableStateOf("") }
    var customMood by remember(date) { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var newPartnerNote by remember(date) { mutableStateOf("") }
    var addingNote by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // Vrai dès que la saisie a été touchée (ou qu'on a tenté de l'enregistrer) :
    // elle n'est alors plus jamais remplacée par la version enregistrée.
    var edited by remember(date) { mutableStateOf(false) }

    // Un changement du contenu enregistré n'est repris que tant que rien n'a été touché.
    val existingContent = listOf(existing?.flow, existing?.vaginalPain, existing?.symptoms, existing?.mood, existing?.note)
    LaunchedEffect(date, existingContent) {
        if (edited) return@LaunchedEffect
        flow = existing?.flow
        vaginalPain = existing?.vaginalPain
        symptoms = existing?.symptoms.orEmpty()
        mood = existing?.mood
        note = existing?.note.orEmpty()
    }

    fun close() {
        scope.launch { sheetState.hide() }.invokeOnCompletion { if (!sheetState.isVisible) onDismiss() }
    }

    fun toggleSymptom(s: String) {
        edited = true
        symptoms = if (s in symptoms) symptoms - s else symptoms + s
    }

    fun addCustomSymptom() {
        val trimmed = customSymptom.trim()
        if (trimmed.isEmpty() || trimmed in symptoms) return
        edited = true
        symptoms = symptoms + trimmed
        customSymptom = ""
    }

    fun addCustomMood() {
        val trimmed = customMood.trim()
        if (trimmed.isEmpty()) return
        edited = true
        mood = trimmed
        customMood = ""
    }

    val saveErrorText = stringResource(R.string.sheet_save_error)
    val haptic = LocalHapticFeedback.current
    val reduceMotion = rememberReduceMotion()
    // Goutte + onde sur le bouton une fois la saisie enregistrée (0 → 1).
    val drop = remember { Animatable(0f) }
    fun save() {
        edited = true
        saving = true
        error = null
        scope.launch {
            val result = onSave(CycleDayFields.all(flow, vaginalPain, symptoms, mood, note.ifEmpty { null }))
            saving = false
            val failure = result.exceptionOrNull()
            if (failure != null) {
                error = failure.message ?: saveErrorText
                return@launch
            }
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            if (!reduceMotion) {
                drop.snapTo(0f)
                drop.animateTo(1f, tween(SAVE_DROP_MS, easing = LinearEasing))
            }
            close()
        }
    }

    fun addPartnerNote() {
        val message = newPartnerNote.trim()
        // Anti double envoi : un seul ajout à la fois.
        if (message.isEmpty() || addingNote) return
        addingNote = true
        error = null
        scope.launch {
            try {
                onAddPartnerNote(message)
                    .onSuccess { newPartnerNote = "" }
                    .onFailure { error = it.message ?: saveErrorText }
            } finally {
                addingNote = false
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = capitalizeWords(LocalDate.parse(date).format(TITLE_FORMAT)),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() },
            )

            Section(stringResource(R.string.sheet_flow)) {
                ChipRow {
                    FLOW_VALUES.forEach { value ->
                        FilterChip(
                            selected = flow == value,
                            enabled = canEdit,
                            onClick = {
                                edited = true
                                flow = if (flow == value) null else value
                            },
                            label = { Text("${FLOW_INTENSITY_EMOJI.getValue(value)} ${FLOW_LABELS.getValue(value)}") },
                        )
                    }
                }
            }

            Section(stringResource(R.string.sheet_pain)) {
                ChipRow {
                    PAIN_VALUES.forEach { value ->
                        FilterChip(
                            selected = vaginalPain == value,
                            enabled = canEdit,
                            onClick = {
                                edited = true
                                vaginalPain = if (vaginalPain == value) null else value
                            },
                            label = { Text("${PAIN_EMOJI.getValue(value)} ${PAIN_LABELS.getValue(value)}") },
                        )
                    }
                }
            }

            Section(stringResource(R.string.sheet_mood)) {
                ChipRow {
                    MOOD_OPTIONS.forEach { m ->
                        FilterChip(
                            selected = mood == m,
                            enabled = canEdit,
                            onClick = {
                                edited = true
                                mood = if (mood == m) null else m
                            },
                            label = { Text(m, fontSize = 18.sp) },
                        )
                    }
                    mood?.takeIf(::isCustomMood)?.let { custom ->
                        RemovableChip(custom, enabled = canEdit) {
                            edited = true
                            mood = null
                        }
                    }
                }
                if (canEdit) {
                    AddField(
                        value = customMood,
                        onValueChange = { customMood = it },
                        placeholder = stringResource(R.string.sheet_custom_mood_hint),
                        onAdd = ::addCustomMood,
                    )
                }
            }

            Section(stringResource(R.string.sheet_symptoms)) {
                ChipRow {
                    SYMPTOM_OPTIONS.forEach { s ->
                        FilterChip(
                            selected = s in symptoms,
                            enabled = canEdit,
                            onClick = { toggleSymptom(s) },
                            label = { Text(SYMPTOM_LABELS.getValue(s)) },
                        )
                    }
                    symptoms.filter(::isCustomSymptom).forEach { s ->
                        RemovableChip(s, enabled = canEdit) { toggleSymptom(s) }
                    }
                }
                if (canEdit) {
                    AddField(
                        value = customSymptom,
                        onValueChange = { customSymptom = it },
                        placeholder = stringResource(R.string.sheet_custom_symptom_hint),
                        onAdd = ::addCustomSymptom,
                    )
                }
            }

            Section(stringResource(R.string.sheet_notes)) {
                OutlinedTextField(
                    value = note,
                    onValueChange = {
                        edited = true
                        note = it
                    },
                    enabled = canEdit,
                    minLines = 3,
                    placeholder = { Text(stringResource(R.string.sheet_note_hint)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (partnerNotes.isNotEmpty()) {
                Section(stringResource(R.string.sheet_partner_notes)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        partnerNotes.forEach { n ->
                            Card(
                                shape = MaterialTheme.shapes.medium,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(n.message, modifier = Modifier.padding(12.dp))
                            }
                        }
                    }
                }
            }

            if (canAddPartnerNote) {
                Section(stringResource(R.string.sheet_add_partner_note)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newPartnerNote,
                            onValueChange = { newPartnerNote = it },
                            enabled = !addingNote,
                            placeholder = { Text(stringResource(R.string.sheet_partner_note_hint)) },
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Send,
                            ),
                            keyboardActions = KeyboardActions(onSend = { addPartnerNote() }),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(onClick = ::addPartnerNote, enabled = !addingNote && newPartnerNote.isNotBlank()) {
                            Text(stringResource(R.string.sheet_add))
                        }
                    }
                }
            }

            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = ::close, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.sheet_close))
                }
                if (canEdit) {
                    Box(Modifier.weight(2f)) {
                        Button(onClick = ::save, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(if (saving) R.string.sheet_saving else R.string.sheet_save))
                        }
                        val dropColor = MaterialTheme.colorScheme.primary
                        Canvas(Modifier.matchParentSize()) {
                            if (drop.value > 0f && drop.value < 1f) drawSaveDrop(drop.value, dropColor)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() },
        )
        content()
    }
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

/** Entrée libre (humeur ou symptôme), affichée sélectionnée avec ✕ pour la retirer. */
@Composable
private fun RemovableChip(text: String, enabled: Boolean, onRemove: () -> Unit) {
    val description = stringResource(R.string.sheet_remove, text)
    FilterChip(
        selected = true,
        enabled = enabled,
        onClick = onRemove,
        label = { Text("$text ✕") },
        modifier = Modifier.semantics { contentDescription = description },
    )
}

@Composable
private fun AddField(value: String, onValueChange: (String) -> Unit, placeholder: String, onAdd: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            placeholder = { Text(placeholder) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onAdd() }),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.weight(1f),
        )
        FilledTonalButton(onClick = onAdd, enabled = value.isNotBlank()) {
            Text(stringResource(R.string.sheet_add))
        }
    }
}

/**
 * Goutte qui tombe sur le centre du bouton (première moitié de [t]) puis onde
 * qui s'élargit en s'effaçant (seconde moitié). Dessinée hors des limites du
 * bouton : l'onde reste visible autour de lui.
 */
private fun DrawScope.drawSaveDrop(t: Float, color: Color) {
    val impact = 0.45f
    val r = 6.dp.toPx()
    if (t < impact) {
        val fall = t / impact
        val cy = center.y - 40.dp.toPx() * (1f - fall * fall)
        val cx = center.x
        val path = Path().apply {
            moveTo(cx, cy - 2.2f * r)
            cubicTo(cx + 0.3f * r, cy - 1.5f * r, cx + r, cy - 0.9f * r, cx + r, cy)
            arcTo(Rect(cx - r, cy - r, cx + r, cy + r), 0f, 180f, false)
            cubicTo(cx - r, cy - 0.9f * r, cx - 0.3f * r, cy - 1.5f * r, cx, cy - 2.2f * r)
            close()
        }
        drawPath(path, color)
    } else {
        val wave = (t - impact) / (1f - impact)
        val maxRadius = size.width * 0.55f
        for (i in 0..1) {
            val p = (wave - i * 0.25f).coerceIn(0f, 1f)
            if (p <= 0f) continue
            drawCircle(
                color = color.copy(alpha = 0.55f * (1f - p)),
                radius = r + (maxRadius - r) * p,
                style = Stroke(3.dp.toPx() * (1f - p) + 1f),
            )
        }
    }
}
