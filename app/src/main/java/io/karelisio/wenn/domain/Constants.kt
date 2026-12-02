package io.karelisio.wenn.domain

// Listes, libellés et emoji, repris tels quels de src/types/index.ts (et des
// libellés de DaySheet.tsx / Calendar.tsx).

val SYMPTOM_OPTIONS: List<String> = listOf(
    "crampes",
    "fatigue",
    "maux_de_tete",
    "ballonnements",
    "seins_sensibles",
    "acne",
    "dos_douloureux",
    "nausees",
    "secretions",
    "rapport_sexuel",
    "autre_douleur",
)

val SYMPTOM_LABELS: Map<String, String> = mapOf(
    "crampes" to "Crampes",
    "fatigue" to "Fatigue",
    "maux_de_tete" to "Maux de tête",
    "ballonnements" to "Ballonnements",
    "seins_sensibles" to "Seins sensibles",
    "acne" to "Acné",
    "dos_douloureux" to "Mal de dos",
    "nausees" to "Nausées",
    "secretions" to "Sécrétions",
    "rapport_sexuel" to "Rapport sexuel",
    "autre_douleur" to "Autre douleur",
)

/** Emoji affiché sur le calendrier pour chaque symptôme enregistré. */
val SYMPTOM_EMOJI: Map<String, String> = mapOf(
    "crampes" to "😣",
    "fatigue" to "🥱",
    "maux_de_tete" to "🤕",
    "ballonnements" to "🎈",
    "seins_sensibles" to "💗",
    "acne" to "🔴",
    "dos_douloureux" to "🦴",
    "nausees" to "🤢",
    "secretions" to "💧",
    "rapport_sexuel" to "❤️",
    "autre_douleur" to "⚠️",
)

/** Emoji affiché sur le calendrier / la saisie du jour selon la quantité de flux. */
val FLOW_INTENSITY_EMOJI: Map<FlowIntensity, String> = mapOf(
    FlowIntensity.SPOTTING to "🟤",
    FlowIntensity.LEGER to "🩸",
    FlowIntensity.MOYEN to "🩸🩸",
    FlowIntensity.ABONDANT to "🩸🩸🩸",
)

const val VAGINAL_PAIN_EMOJI = "🔥"

val MOOD_OPTIONS: List<String> = listOf("😊", "😌", "😐", "😢", "😡", "🥱", "🥰", "😖")

/** Marqueurs génériques des entrées libres sur le calendrier. */
const val CUSTOM_MOOD_EMOJI = "💭"
const val CUSTOM_SYMPTOM_EMOJI = "📝"

/** Valeurs acceptées pour le flux (contraintes « check » de cycle_days). */
val FLOW_VALUES: List<FlowIntensity> = FlowIntensity.entries

/** Valeurs acceptées pour les douleurs : pas de spotting. */
val PAIN_VALUES: List<FlowIntensity> = listOf(FlowIntensity.LEGER, FlowIntensity.MOYEN, FlowIntensity.ABONDANT)

/** Libellés des puces Flux de la fiche du jour. */
val FLOW_LABELS: Map<FlowIntensity, String> = mapOf(
    FlowIntensity.SPOTTING to "Spotting",
    FlowIntensity.LEGER to "Léger",
    FlowIntensity.MOYEN to "Moyen",
    FlowIntensity.ABONDANT to "Abondant",
)

/** Libellés des puces Douleurs de la fiche du jour. */
val PAIN_LABELS: Map<FlowIntensity, String> = mapOf(
    FlowIntensity.LEGER to "Légère",
    FlowIntensity.MOYEN to "Moyenne",
    FlowIntensity.ABONDANT to "Forte",
)

/** Emoji des puces Douleurs (🔥 répété selon le niveau). */
val PAIN_EMOJI: Map<FlowIntensity, String> = mapOf(
    FlowIntensity.LEGER to VAGINAL_PAIN_EMOJI,
    FlowIntensity.MOYEN to VAGINAL_PAIN_EMOJI.repeat(2),
    FlowIntensity.ABONDANT to VAGINAL_PAIN_EMOJI.repeat(3),
)

/** Flux tel que lu par la lecture d'écran (le calendrier ne l'affiche qu'en couleur et en emoji). */
val FLOW_SPOKEN: Map<FlowIntensity, String> = mapOf(
    FlowIntensity.SPOTTING to "spotting",
    FlowIntensity.LEGER to "règles, flux léger",
    FlowIntensity.MOYEN to "règles, flux moyen",
    FlowIntensity.ABONDANT to "règles, flux abondant",
)

/** Vrai si [symptom] n'est pas une option fixe (saisie libre). */
fun isCustomSymptom(symptom: String): Boolean = symptom !in SYMPTOM_OPTIONS

/** Vrai si [mood] n'est pas un des emoji fixes (saisie libre). */
fun isCustomMood(mood: String): Boolean = mood !in MOOD_OPTIONS

/**
 * Emoji résumant une saisie sur le calendrier, dans l'ordre de Calendar.tsx
 * (flux, douleurs, humeur, symptômes fixes, symptôme libre) : 3 au plus, puis
 * « +N ». Null si rien n'est enregistré.
 */
fun dayEmojis(day: CycleDay): String? {
    val icons = mutableListOf<String>()
    day.flow?.let { icons += FLOW_INTENSITY_EMOJI.getValue(it) }
    if (day.vaginalPain != null) icons += VAGINAL_PAIN_EMOJI
    day.mood?.let { icons += if (isCustomMood(it)) CUSTOM_MOOD_EMOJI else it }
    for (s in SYMPTOM_OPTIONS) if (s in day.symptoms) icons += SYMPTOM_EMOJI.getValue(s)
    if (day.symptoms.any(::isCustomSymptom)) icons += CUSTOM_SYMPTOM_EMOJI
    if (icons.isEmpty()) return null
    val shown = icons.take(3)
    val extra = icons.size - shown.size
    return shown.joinToString("") + if (extra > 0) "+$extra" else ""
}
