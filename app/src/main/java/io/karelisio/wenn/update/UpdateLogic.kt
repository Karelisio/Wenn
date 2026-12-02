package io.karelisio.wenn.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Dernière Release GitHub publiée (seulement ce dont l'appli a besoin). */
data class ReleaseInfo(
    /** Version sans le « v » du tag, ex. « 2.0.3 ». */
    val version: String,
    /** Notes de version (corps de la Release), null si vides. */
    val notes: String?,
    /** Premier asset .apk, null si la Release n'en a pas. */
    val apkUrl: String?,
    /** Taille annoncée de l'APK en octets (0 si inconnue). */
    val apkSize: Long,
)

private val json = Json { ignoreUnknownKeys = true }

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

/** Lit la réponse de `GET /repos/…/releases/latest`. Null si illisible ou sans tag. */
fun parseRelease(text: String): ReleaseInfo? {
    val root = runCatching { json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
    val version = root.string("tag_name")?.trim()?.removePrefix("v")?.takeIf { it.isNotEmpty() } ?: return null
    val apk = (root["assets"] as? JsonArray).orEmpty()
        .filterIsInstance<JsonObject>()
        .firstOrNull { it.string("name")?.endsWith(".apk", ignoreCase = true) == true }
    return ReleaseInfo(
        version = version,
        notes = root.string("body")?.trim()?.takeIf { it.isNotEmpty() },
        apkUrl = apk?.string("browser_download_url"),
        apkSize = (apk?.get("size") as? JsonPrimitive)?.longOrNull ?: 0L,
    )
}

/**
 * Compare deux versions X.Y.Z (un « v » initial et un suffixe « -beta… » sont
 * ignorés, une partie manquante vaut 0). Négatif si [a] < [b], 0 si égales.
 */
fun compareVersions(a: String, b: String): Int {
    val left = versionParts(a)
    val right = versionParts(b)
    for (i in 0 until maxOf(left.size, right.size)) {
        val diff = left.getOrElse(i) { 0 }.compareTo(right.getOrElse(i) { 0 })
        if (diff != 0) return diff
    }
    return 0
}

private fun versionParts(version: String): List<Int> =
    version.trim().removePrefix("v").removePrefix("V")
        .substringBefore('-').substringBefore('+')
        .split('.')
        .map { part -> part.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }

/** Vrai si [latest] est strictement plus récente que [current]. */
fun isNewerVersion(latest: String, current: String): Boolean = compareVersions(latest, current) > 0

/** Ligne des notes de version, pour un rendu simple du markdown. */
sealed interface NotesLine {
    val text: String

    data class Heading(override val text: String) : NotesLine
    data class Bullet(override val text: String) : NotesLine
    data class Paragraph(override val text: String) : NotesLine
}

private val HEADING = Regex("""^#{1,6}\s+(.*)$""")
private val BULLET = Regex("""^\s*[-*+]\s+(.*)$""")

/** Titres (#), puces (- * +) et paragraphes ; gras et code en ligne retirés, lignes vides ignorées. */
fun parseReleaseNotes(notes: String): List<NotesLine> = notes.lines().mapNotNull { raw ->
    val line = raw.trimEnd()
    if (line.isBlank()) return@mapNotNull null
    HEADING.matchEntire(line.trim())?.let { return@mapNotNull NotesLine.Heading(cleanInline(it.groupValues[1])) }
    BULLET.matchEntire(line)?.let { return@mapNotNull NotesLine.Bullet(cleanInline(it.groupValues[1])) }
    NotesLine.Paragraph(cleanInline(line.trim()))
}

private fun cleanInline(text: String): String = text.replace("**", "").replace("__", "").replace("`", "").trim()
