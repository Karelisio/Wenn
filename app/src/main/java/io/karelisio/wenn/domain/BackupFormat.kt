package io.karelisio.wenn.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

// Port exact de src/lib/backupFormat.ts. Le fichier produit est identique à
// celui de la v1 (mêmes clés, même ordre, JSON.stringify(_, null, 2)) : une
// sauvegarde de la v1 s'importe ici et inversement.

/**
 * Date du jour (ou de [instant]) au format aaaa-mm-jj, dans le fuseau du
 * téléphone. Jamais en UTC : entre minuit et 1-2 h du matin en France, on
 * obtenait la date de la veille.
 */
fun localDateString(instant: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String =
    instant.atZone(zone).toLocalDate().toString()

private val DATE_PATTERN = Regex("""^\d{4}-\d{2}-\d{2}$""")

/** Vrai pour une date réelle du calendrier au format aaaa-mm-jj (« 2026-02-30 » est refusé). */
fun isValidDateString(value: Any?): Boolean {
    if (value !is String || !DATE_PATTERN.matches(value)) return false
    val (year, month, day) = value.split("-").map { it.toInt() }
    // Comme `new Date(year, month - 1, day)` en JS : les années 0 à 99 y
    // deviennent 1900 à 1999, la date est donc refusée.
    if (year < 100) return false
    return runCatching { LocalDate.of(year, month, day) }.isSuccess
}

/** Un jour tel qu'écrit dans le fichier de sauvegarde. */
data class BackupEntry(
    val date: String,
    val flow: FlowIntensity?,
    val vaginalPain: FlowIntensity?,
    val symptoms: List<String>,
    val mood: String?,
    val note: String?,
)

/** Un mot doux tel qu'écrit dans le fichier de sauvegarde (depuis la version 2). */
data class BackupNote(
    val date: String,
    val message: String,
    val authorId: String,
    val createdAt: String,
)

/**
 * Version 2 : ajout des mots doux (`partnerNotes`). Les fichiers de version 1
 * (jours seulement) restent acceptés à la restauration.
 */
const val BACKUP_VERSION = 2

data class BackupFile(
    val exportedAt: String,
    val coupleName: String,
    val cycleDays: List<BackupEntry>,
    val partnerNotes: List<BackupNote>,
    val version: Int = BACKUP_VERSION,
) {
    val app: String get() = "wenn"

    fun toJsonElement(): JsonObject = buildJsonObject {
        put("app", app)
        put("version", version)
        put("exportedAt", exportedAt)
        put("coupleName", coupleName)
        put("cycleDays", buildJsonArray {
            for (d in cycleDays) {
                add(buildJsonObject {
                    put("date", d.date)
                    put("flow", d.flow?.value)
                    put("vaginal_pain", d.vaginalPain?.value)
                    put("symptoms", JsonArray(d.symptoms.map(::JsonPrimitive)))
                    put("mood", d.mood)
                    put("note", d.note)
                })
            }
        })
        put("partnerNotes", buildJsonArray {
            for (n in partnerNotes) {
                add(buildJsonObject {
                    put("date", n.date)
                    put("message", n.message)
                    put("author_id", n.authorId)
                    put("created_at", n.createdAt)
                })
            }
        })
    }

    /** Contenu du fichier, comme `JSON.stringify(backup, null, 2)`. */
    fun toJson(): String = jsonStringify(toJsonElement())
}

/** `Date.toISOString()` : UTC, millisecondes, suffixe Z. */
private val ISO_MILLIS: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

fun isoTimestamp(instant: Instant = Instant.now()): String = ISO_MILLIS.format(instant)

fun buildBackup(
    cycleDays: List<CycleDay>,
    partnerNotes: List<PartnerNote>,
    coupleName: String,
    now: Instant = Instant.now(),
): BackupFile = BackupFile(
    exportedAt = isoTimestamp(now),
    coupleName = coupleName,
    cycleDays = cycleDays.map { BackupEntry(it.date, it.flow, it.vaginalPain, it.symptoms, it.mood, it.note) },
    partnerNotes = partnerNotes.map { BackupNote(it.date, it.message, it.authorId, it.createdAt) },
)

/** Nom du fichier exporté, daté du jour local (pas UTC). */
fun backupFileName(now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String =
    "wenn-sauvegarde-${localDateString(now, zone)}.json"

data class RestoreDay(
    val date: String,
    /** Seulement les champs présents dans le fichier : un champ absent n'écrase rien. */
    val fields: CycleDayFields,
)

data class RestoreNote(
    val date: String,
    val message: String,
    /** null si le fichier ne dit pas qui l'a écrit (restauration alors impossible). */
    val authorId: String?,
)

data class ParsedBackup(
    val days: List<RestoreDay>,
    val notes: List<RestoreNote>,
    /** Entrées écartées à la lecture (date ou valeur invalide, rien à restaurer). */
    val invalidDays: Int,
    val invalidNotes: Int,
)

/** Fichier refusé par [parseBackup] ; [message] est affichable tel quel. */
class BackupFormatException(message: String) : IllegalArgumentException(message)

/** Chaîne JSON (et non nombre, booléen ou null), sinon null. */
private val JsonElement?.stringOrNull: String?
    get() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

/** `String.prototype.trim()` de JavaScript (espaces Unicode, fins de ligne, BOM). */
internal fun jsTrim(value: String): String =
    value.trim { it == '\uFEFF' || it in "\t\n\u000B\u000C\r" || Character.isSpaceChar(it) }

/** Texte libre facultatif : null, ou une chaîne (vide = null, comme à la saisie). Null si invalide. */
private fun optionalText(value: JsonElement): Present<String?>? {
    if (value is JsonNull) return Present(null)
    val text = value.stringOrNull ?: return null
    return Present(jsTrim(text).ifEmpty { null })
}

/** Flux ou douleurs : null, ou une des [allowed]. Null si invalide. */
private fun optionalIntensity(value: JsonElement, allowed: List<FlowIntensity>): Present<FlowIntensity?>? {
    if (value is JsonNull) return Present(null)
    val intensity = FlowIntensity.fromValue(value.stringOrNull)?.takeIf { it in allowed } ?: return null
    return Present(intensity)
}

/**
 * Valide un jour du fichier. Seuls les champs présents sont repris ; une valeur
 * présente mais invalide écarte tout le jour. Symptômes et humeur acceptent aussi
 * le texte libre saisi dans l'app (« Douleur spécifique », « Humeur spécifique »).
 */
internal fun parseDay(raw: JsonElement?): RestoreDay? {
    if (raw !is JsonObject) return null
    val date = raw["date"].stringOrNull
    if (date == null || !isValidDateString(date)) return null
    var fields = CycleDayFields()

    raw["flow"]?.let { fields = fields.copy(flow = optionalIntensity(it, FLOW_VALUES) ?: return null) }
    raw["vaginal_pain"]?.let { fields = fields.copy(vaginalPain = optionalIntensity(it, PAIN_VALUES) ?: return null) }
    raw["symptoms"]?.let { value ->
        if (value !is JsonArray) return null
        val symptoms = value.map { s -> s.stringOrNull?.takeIf { jsTrim(it).isNotEmpty() } ?: return null }
        fields = fields.copy(symptoms = symptoms.map(::jsTrim).distinct())
    }
    raw["mood"]?.let { fields = fields.copy(mood = optionalText(it) ?: return null) }
    raw["note"]?.let { fields = fields.copy(note = optionalText(it) ?: return null) }

    // Une date seule : rien à restaurer.
    if (fields.isEmpty) return null
    return RestoreDay(date, fields)
}

internal fun parseNote(raw: JsonElement?): RestoreNote? {
    if (raw !is JsonObject) return null
    val date = raw["date"].stringOrNull
    if (date == null || !isValidDateString(date)) return null
    val message = raw["message"].stringOrNull
    if (message == null || jsTrim(message).isEmpty()) return null
    return RestoreNote(
        date = date,
        message = jsTrim(message),
        authorId = raw["author_id"].stringOrNull?.takeIf { it.isNotEmpty() },
    )
}

/**
 * Lit le contenu d'un fichier de sauvegarde (version 1 ou 2). Lève une
 * [BackupFormatException] lisible si ce n'est pas une sauvegarde Wenn ; sinon,
 * chaque jour et mot doux est validé un par un, les invalides sont comptés au
 * lieu d'être restaurés.
 */
fun parseBackup(text: String): ParsedBackup {
    val data = try {
        Json.parseToJsonElement(text)
    } catch (_: Exception) {
        throw BackupFormatException("Fichier de sauvegarde illisible ou corrompu")
    }
    val cycleDays = (data as? JsonObject)?.get("cycleDays")
    if (data !is JsonObject || cycleDays !is JsonArray || ("app" in data && data["app"].stringOrNull != "wenn")) {
        throw BackupFormatException("Ce fichier n'est pas une sauvegarde Wenn")
    }

    val days = mutableListOf<RestoreDay>()
    var invalidDays = 0
    for (raw in cycleDays) {
        val day = parseDay(raw)
        if (day != null) days += day else invalidDays++
    }

    val notes = mutableListOf<RestoreNote>()
    var invalidNotes = 0
    for (raw in data["partnerNotes"] as? JsonArray ?: JsonArray(emptyList())) {
        val note = parseNote(raw)
        if (note != null) notes += note else invalidNotes++
    }

    return ParsedBackup(days, notes, invalidDays, invalidNotes)
}

data class RestoreReport(
    val daysRestored: Int,
    val daysIgnored: Int,
    val notesRestored: Int,
    val notesIgnored: Int,
)

/** Mode duo seulement : le mode solo n'a pas de mots doux (ils ne sont alors pas comptés). */
class RestoreNotesTarget(
    /** Mots doux déjà présents : jamais recréés en double. */
    val existing: List<PartnerNote>,
    /** Appareil connecté : la base n'accepte un mot doux que de son auteur. */
    val userId: String,
    /** Renvoie un message d'erreur, ou null si réussi. */
    val add: suspend (date: String, message: String) -> String?,
)

class RestoreTarget(
    /** Renvoie un message d'erreur, ou null si réussi. */
    val upsertCycleDay: suspend (date: String, fields: CycleDayFields) -> String?,
    val notes: RestoreNotesTarget? = null,
    val onProgress: ((done: Int, total: Int) -> Unit)? = null,
)

/**
 * Restaure une sauvegarde lue par parseBackup, un jour à la fois, et compte ce qui
 * a été restauré ou ignoré. Un refus n'arrête pas tout : l'entrée est comptée
 * comme ignorée et on continue.
 */
suspend fun restoreBackup(backup: ParsedBackup, target: RestoreTarget): RestoreReport {
    val notesTarget = target.notes
    val notes = if (notesTarget != null) backup.notes else emptyList()
    var daysRestored = 0
    var daysIgnored = backup.invalidDays
    var notesRestored = 0
    var notesIgnored = if (notesTarget != null) backup.invalidNotes else 0
    val total = backup.days.size + notes.size
    var done = 0

    for (day in backup.days) {
        if (target.upsertCycleDay(day.date, day.fields) != null) daysIgnored++ else daysRestored++
        target.onProgress?.invoke(++done, total)
    }

    if (notesTarget != null) {
        val present = notesTarget.existing.map { "${it.date}|${it.authorId}|${it.message}" }.toMutableSet()
        for (note in notes) {
            val key = "${note.date}|${note.authorId}|${note.message}"
            if (key in present) {
                // Déjà là (sauvegarde du même espace) : rien à recréer.
                notesRestored++
            } else if (note.authorId != notesTarget.userId) {
                notesIgnored++
            } else if (notesTarget.add(note.date, note.message) != null) {
                notesIgnored++
            } else {
                notesRestored++
                present += key
            }
            target.onProgress?.invoke(++done, total)
        }
    }

    return RestoreReport(daysRestored, daysIgnored, notesRestored, notesIgnored)
}

private fun count(n: Int, singular: String, plural: String): String = "$n ${if (n > 1) plural else singular}"

/** Résumé affiché après une restauration, ex. « 118 jours restaurés, 2 ignorés (invalides ou refusés). » */
fun restoreSummary(report: RestoreReport): String {
    var text = count(report.daysRestored, "jour restauré", "jours restaurés")
    if (report.daysIgnored != 0) text += ", ${count(report.daysIgnored, "ignoré", "ignorés")} (invalides ou refusés)"
    if (report.notesRestored != 0 || report.notesIgnored != 0) {
        text += " · ${count(report.notesRestored, "mot doux restauré", "mots doux restaurés")}"
        if (report.notesIgnored != 0) {
            text += ", ${count(report.notesIgnored, "ignoré", "ignorés")} " +
                "(seule la personne qui a écrit un mot doux peut le restaurer)"
        }
    }
    return if (report.daysIgnored != 0 || report.notesIgnored != 0) "$text." else "$text ✅"
}

/**
 * `JSON.stringify(value, null, 2)` : indentation de 2 espaces, `"clé": valeur`,
 * tableaux et objets vides écrits `[]` / `{}`, mêmes échappements.
 */
fun jsonStringify(element: JsonElement): String = StringBuilder().also { appendJson(it, element, "") }.toString()

private fun appendJson(out: StringBuilder, element: JsonElement, indent: String) {
    when (element) {
        is JsonObject -> {
            if (element.isEmpty()) {
                out.append("{}")
                return
            }
            val inner = "$indent  "
            out.append("{\n")
            element.entries.forEachIndexed { i, (key, value) ->
                if (i > 0) out.append(",\n")
                out.append(inner)
                appendJsonString(out, key)
                out.append(": ")
                appendJson(out, value, inner)
            }
            out.append('\n').append(indent).append('}')
        }
        is JsonArray -> {
            if (element.isEmpty()) {
                out.append("[]")
                return
            }
            val inner = "$indent  "
            out.append("[\n")
            element.forEachIndexed { i, value ->
                if (i > 0) out.append(",\n")
                out.append(inner)
                appendJson(out, value, inner)
            }
            out.append('\n').append(indent).append(']')
        }
        is JsonPrimitive -> if (element.isString) appendJsonString(out, element.content) else out.append(element.content)
    }
}

/** Échappement de `JSON.stringify` (QuoteJSONString, ES2019 : surrogats isolés en \uXXXX). */
private fun appendJsonString(out: StringBuilder, value: String) {
    out.append('"')
    var i = 0
    while (i < value.length) {
        val c = value[i]
        when {
            c == '"' -> out.append("\\\"")
            c == '\\' -> out.append("\\\\")
            c == '\b' -> out.append("\\b")
            c == '\u000C' -> out.append("\\f")
            c == '\n' -> out.append("\\n")
            c == '\r' -> out.append("\\r")
            c == '\t' -> out.append("\\t")
            c < ' ' -> out.append("\\u").append(c.code.toString(16).padStart(4, '0'))
            c.isHighSurrogate() && i + 1 < value.length && value[i + 1].isLowSurrogate() -> {
                out.append(c).append(value[i + 1])
                i++
            }
            c.isSurrogate() -> out.append("\\u").append(c.code.toString(16).padStart(4, '0'))
            else -> out.append(c)
        }
        i++
    }
    out.append('"')
}
