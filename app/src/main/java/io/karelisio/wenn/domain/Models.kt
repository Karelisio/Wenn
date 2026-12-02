package io.karelisio.wenn.domain

// Modèles du domaine, repris de src/types/index.ts (pur Kotlin, sans Android).
// Les dates sont des chaînes aaaa-mm-jj et les horodatages des chaînes ISO,
// comme côté TypeScript et Worker.

/** Quantité de flux (et niveau de douleurs, sans spotting). [value] = valeur sérialisée. */
enum class FlowIntensity(val value: String) {
    SPOTTING("spotting"),
    LEGER("leger"),
    MOYEN("moyen"),
    ABONDANT("abondant");

    companion object {
        fun fromValue(value: String?): FlowIntensity? = entries.firstOrNull { it.value == value }
    }
}

/** Mode d'utilisation choisi au premier lancement. */
enum class AppMode(val value: String) {
    SOLO("solo"),
    DUO("duo");

    companion object {
        fun fromValue(value: String?): AppMode? = entries.firstOrNull { it.value == value }
    }
}

/** Rôle de l'appareil dans un espace Duo (la titulaire en Solo). */
enum class Role { OWNER, PARTNER }

data class CycleDay(
    val id: String,
    /** "solo" en mode Solo, l'id du foyer en Duo (ancien `couple_id`). */
    val space: String,
    val date: String,
    val flow: FlowIntensity? = null,
    /** Douleurs : léger/moyen/abondant seulement. */
    val vaginalPain: FlowIntensity? = null,
    /** Options fixes ([SYMPTOM_OPTIONS]) ou texte libre. */
    val symptoms: List<String> = emptyList(),
    /** Emoji de [MOOD_OPTIONS] ou texte libre. */
    val mood: String? = null,
    val note: String? = null,
    val updatedBy: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
    val deletedAt: String? = null,
)

data class PartnerNote(
    val id: String,
    val space: String,
    val date: String,
    val authorId: String,
    val message: String,
    val createdAt: String = "",
    val updatedAt: String? = null,
    val deletedAt: String? = null,
)

/** Valeur présente dans une écriture partielle (même si elle vaut null). */
data class Present<out T>(val value: T)

/**
 * Écriture partielle d'un jour (`Partial<Pick<CycleDay, ...>>` en TS) : un champ
 * null est absent et n'écrase rien ; `Present(null)` efface la valeur.
 */
data class CycleDayFields(
    val flow: Present<FlowIntensity?>? = null,
    val vaginalPain: Present<FlowIntensity?>? = null,
    val symptoms: List<String>? = null,
    val mood: Present<String?>? = null,
    val note: Present<String?>? = null,
) {
    val isEmpty: Boolean
        get() = flow == null && vaginalPain == null && symptoms == null && mood == null && note == null

    /** Applique les champs présents sur [day]. */
    fun applyTo(day: CycleDay): CycleDay = day.copy(
        flow = if (flow != null) flow.value else day.flow,
        vaginalPain = if (vaginalPain != null) vaginalPain.value else day.vaginalPain,
        symptoms = symptoms ?: day.symptoms,
        mood = if (mood != null) mood.value else day.mood,
        note = if (note != null) note.value else day.note,
    )

    companion object {
        /** Les cinq champs, comme envoyés par la fiche du jour. */
        fun all(
            flow: FlowIntensity?,
            vaginalPain: FlowIntensity?,
            symptoms: List<String>,
            mood: String?,
            note: String?,
        ) = CycleDayFields(Present(flow), Present(vaginalPain), symptoms, Present(mood), Present(note))
    }
}

data class CycleLength(val start: String, val length: Int)

data class CyclePrediction(
    val lastPeriodStart: String?,
    val nextPeriodStart: String?,
    val ovulationDate: String?,
    val fertileWindowStart: String?,
    val fertileWindowEnd: String?,
    val averageCycleLength: Int,
    val averagePeriodLength: Int,
    val cycleLengths: List<CycleLength>,
    val currentCycleDay: Int?,
)
