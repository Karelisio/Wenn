package io.karelisio.wenn.domain

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Cas « sauvegarde » de scripts/smoke-test.ts, plus des fichiers réels v1/v2. */
class BackupFormatTest {
    private val fullDay = day("2026-07-01", FlowIntensity.MOYEN).copy(
        vaginalPain = FlowIntensity.LEGER,
        symptoms = listOf("crampes", "migraine"),
        mood = "stressée",
        note = "fatiguée",
    )

    private val fullFields = CycleDayFields.all(FlowIntensity.MOYEN, FlowIntensity.LEGER, listOf("crampes", "migraine"), "stressée", "fatiguée")

    private fun json(vararg entries: Pair<String, String>) = entries.joinToString(",", "{", "}") { (k, v) -> "\"$k\":$v" }

    @Test
    fun `export puis relecture - jours et mots doux identiques (format version 2)`() {
        val file = buildBackup(listOf(fullDay), listOf(note("2026-07-01", "me", "courage 💕")), "Nous")
        assertEquals(2, file.version)
        val parsed = parseBackup(file.toJson())
        assertEquals(0, parsed.invalidDays)
        assertEquals(listOf(RestoreDay("2026-07-01", fullFields)), parsed.days)
        assertEquals(listOf(RestoreNote("2026-07-01", "courage 💕", "me")), parsed.notes)
    }

    @Test
    fun `une sauvegarde de version 1 (jours seulement) reste lisible`() {
        val v1 = """{"app":"wenn","version":1,"exportedAt":"","coupleName":"","cycleDays":[
            {"couple_id":"c","date":"2026-07-01","flow":"moyen","vaginal_pain":"leger","symptoms":["crampes","migraine"],
             "mood":"stressée","note":"fatiguée","updated_by":null,"created_at":"","updated_at":""}]}"""
        val parsed = parseBackup(v1)
        assertEquals(1, parsed.days.size)
        assertEquals(emptyList<RestoreNote>(), parsed.notes)
    }

    @Test
    fun `un champ absent du fichier n ecrase rien (il n est pas restaure a vide)`() {
        val parsed = parseBackup("""{"cycleDays":[{"date":"2026-07-02","flow":"leger"}]}""")
        assertEquals(CycleDayFields(flow = Present(FlowIntensity.LEGER)), parsed.days[0].fields)
        // Appliqué à un jour existant, seul le flux change.
        val merged = parsed.days[0].fields.applyTo(fullDay)
        assertEquals(fullDay.copy(flow = FlowIntensity.LEGER), merged)
    }

    @Test
    fun `entrees invalides ecartees et comptees`() {
        val parsed = parseBackup(
            """
            {"app":"wenn","cycleDays":[
              {"date":"2026-07-03","flow":null,"symptoms":[]},
              {"date":"2026-02-30","flow":"moyen"},
              {"date":"2026-07-04","flow":"enorme"},
              {"date":"2026-07-05","vaginal_pain":"spotting"},
              {"date":"2026-07-06","symptoms":"crampes"},
              {"date":"2026-07-07","symptoms":["crampes",3]},
              {"date":"2026-07-08","mood":5},
              {"date":"2026-07-09","note":["?"]},
              {"date":"2026-07-10"},
              "n'importe quoi",
              null
            ],
            "partnerNotes":[{"date":"2026-07-03","message":"  "},{"date":"hier","message":"coucou"}]}
            """.trimIndent(),
        )
        assertEquals(listOf(RestoreDay("2026-07-03", CycleDayFields(flow = Present(null), symptoms = emptyList()))), parsed.days)
        assertEquals(10, parsed.invalidDays)
        assertEquals(2, parsed.invalidNotes)
    }

    @Test
    fun `un fichier qui n est pas une sauvegarde Wenn est refuse`() {
        fun message(text: String) = assertThrows(BackupFormatException::class.java) { parseBackup(text) }.message.orEmpty()
        assertTrue(message("{pas du json").contains("illisible"))
        assertTrue(message("[]").contains("pas une sauvegarde Wenn"))
        assertTrue(message(json("cycleDays" to "{}")).contains("pas une sauvegarde Wenn"))
        assertTrue(message(json("app" to "\"orbit\"", "cycleDays" to "[]")).contains("pas une sauvegarde Wenn"))
    }

    @Test
    fun `restauration - un refus n arrete pas tout, restaures et ignores sont comptes`() = runTest {
        val written = mutableListOf<String>()
        val parsed = parseBackup("""{"cycleDays":[{"date":"2026-07-01","flow":"moyen"},{"date":"2026-07-02","flow":"leger"},{"date":"x"}]}""")
        val report = restoreBackup(
            parsed,
            RestoreTarget(upsertCycleDay = { date, _ ->
                written += date
                if (date == "2026-07-01") "refusé" else null
            }),
        )
        assertEquals(listOf("2026-07-01", "2026-07-02"), written)
        assertEquals(RestoreReport(daysRestored = 1, daysIgnored = 2, notesRestored = 0, notesIgnored = 0), report)
        assertEquals("1 jour restauré, 2 ignorés (invalides ou refusés).", restoreSummary(report))
    }

    @Test
    fun `mots doux - deja presents gardes, seuls ceux du compte connecte recrees`() = runTest {
        val file = buildBackup(
            emptyList(),
            listOf(note("2026-07-01", "me", "à moi"), note("2026-07-01", "other", "déjà là"), note("2026-07-02", "other", "perdu")),
            "Nous",
        )
        val added = mutableListOf<String>()
        val report = restoreBackup(
            parseBackup(file.toJson()),
            RestoreTarget(
                upsertCycleDay = { _, _ -> null },
                notes = RestoreNotesTarget(
                    existing = listOf(note("2026-07-01", "other", "déjà là")),
                    userId = "me",
                    add = { date, message ->
                        added += "$date $message"
                        null
                    },
                ),
            ),
        )
        assertEquals(listOf("2026-07-01 à moi"), added)
        assertEquals(RestoreReport(daysRestored = 0, daysIgnored = 0, notesRestored = 2, notesIgnored = 1), report)
        assertEquals(
            "0 jour restauré · 2 mots doux restaurés, 1 ignoré (seule la personne qui a écrit un mot doux peut le restaurer).",
            restoreSummary(report),
        )
    }

    @Test
    fun `mode solo - les mots doux du fichier ne sont ni recrees ni comptes`() = runTest {
        val file = buildBackup(listOf(fullDay), listOf(note("2026-07-01", "other", "coucou")), "Nous")
        val report = restoreBackup(parseBackup(file.toJson()), RestoreTarget(upsertCycleDay = { _, _ -> null }))
        assertEquals(RestoreReport(daysRestored = 1, daysIgnored = 0, notesRestored = 0, notesIgnored = 0), report)
        assertEquals("1 jour restauré ✅", restoreSummary(report))
    }

    @Test
    fun `progression signalee a chaque entree`() = runTest {
        val progress = mutableListOf<Pair<Int, Int>>()
        val parsed = parseBackup("""{"cycleDays":[{"date":"2026-07-01","flow":"moyen"},{"date":"2026-07-02","mood":"😊"}]}""")
        restoreBackup(parsed, RestoreTarget(upsertCycleDay = { _, _ -> null }, onProgress = { done, total -> progress += done to total }))
        assertEquals(listOf(1 to 2, 2 to 2), progress)
    }

    @Test
    fun `texte libre - espaces retires, vide = null, doublons de symptomes fusionnes`() {
        val parsed = parseBackup(
            """{"cycleDays":[{"date":"2026-07-01","mood":"  sereine ","note":"   ","symptoms":[" migraine","migraine ","crampes"]}]}""",
        )
        assertEquals(
            CycleDayFields(symptoms = listOf("migraine", "crampes"), mood = Present("sereine"), note = Present(null)),
            parsed.days.single().fields,
        )
    }

    // --- Format du fichier exporté : identique octet pour octet à la v1 ---

    private val exportDays = listOf(
        fullDay,
        day("2026-07-02", FlowIntensity.SPOTTING).copy(mood = "😊", note = "ligne 1\nligne 2 \"citée\" \\ tab\t fin\u0001"),
        day("2026-07-03", null),
    )
    private val exportNotes = listOf(note("2026-07-01", "me", "courage 💕").copy(createdAt = "2026-07-01T09:00:00.000Z"))
    private val exportedAt = Instant.parse("2026-07-01T08:30:00.123Z")

    @Test
    fun `fichier exporte identique a JSON stringify de la v1`() {
        // Fichiers attendus produits par Node : JSON.stringify(buildBackup(...), null, 2).
        assertEquals(resource("backup/expected-export-v2.json"), buildBackup(exportDays, exportNotes, "Nous", exportedAt).toJson())
        assertEquals(resource("backup/expected-export-v2-empty.json"), buildBackup(emptyList(), emptyList(), "Nous", exportedAt).toJson())
    }

    @Test
    fun `cles et ordre du fichier exporte`() {
        val obj = Json.parseToJsonElement(buildBackup(exportDays, exportNotes, "Nous", exportedAt).toJson()) as JsonObject
        assertEquals(listOf("app", "version", "exportedAt", "coupleName", "cycleDays", "partnerNotes"), obj.keys.toList())
        val dayKeys = (obj["cycleDays"] as kotlinx.serialization.json.JsonArray)[0] as JsonObject
        assertEquals(listOf("date", "flow", "vaginal_pain", "symptoms", "mood", "note"), dayKeys.keys.toList())
        val noteKeys = (obj["partnerNotes"] as kotlinx.serialization.json.JsonArray)[0] as JsonObject
        assertEquals(listOf("date", "message", "author_id", "created_at"), noteKeys.keys.toList())
    }

    @Test
    fun `echappements de JSON stringify`() {
        val element = buildJsonObject {
            put("s", "\u0000\u001f\b\u000C\n\r\t\"\\/é😊")
            put("lone", "\uD83D")
            put("n", 2)
            put("b", true)
        }
        assertEquals(
            "{\n  \"s\": \"\\u0000\\u001f\\b\\f\\n\\r\\t\\\"\\\\/é😊\",\n  \"lone\": \"\\ud83d\",\n  \"n\": 2,\n  \"b\": true\n}",
            jsonStringify(element),
        )
    }

    // --- Fichiers réels ---

    @Test
    fun `fichier v1 reel - tous les jours importes, sans mots doux`() = runTest {
        val parsed = parseBackup(resource("backup/backup-v1.json"))
        assertEquals(17, parsed.days.size)
        assertEquals(0, parsed.invalidDays)
        assertEquals(emptyList<RestoreNote>(), parsed.notes)
        assertEquals(0, parsed.invalidNotes)

        val first = parsed.days.first()
        assertEquals("2026-03-02", first.date)
        assertEquals(
            CycleDayFields.all(FlowIntensity.MOYEN, FlowIntensity.MOYEN, listOf("crampes", "fatigue"), "😖", "Journée difficile, bouillotte 🔥"),
            first.fields,
        )
        // Note faite d'espaces : restaurée vide (null).
        assertEquals(Present(null), parsed.days.last().fields.note)

        // Restauration dans un « Solo » en mémoire, puis prédiction sur les jours restaurés.
        val store = linkedMapOf<String, CycleDay>()
        val report = restoreBackup(parsed, RestoreTarget(upsertCycleDay = { date, fields ->
            store[date] = fields.applyTo(store[date] ?: CycleDay(id = "solo:$date", space = "solo", date = date))
            null
        }))
        assertEquals("17 jours restaurés ✅", restoreSummary(report))
        assertEquals(listOf("sciatique"), store.getValue("2026-03-03").symptoms.filter(::isCustomSymptom))
        assertEquals("stressée", store.getValue("2026-03-15").mood)

        val p = computeCyclePrediction(store.values.toList())
        assertEquals(listOf(28, 28), p.cycleLengths.map { it.length })
        assertEquals("2026-04-27", p.lastPeriodStart)
        assertEquals(4, p.averagePeriodLength)
        assertEquals("2026-05-25", p.nextPeriodStart)
        assertEquals("2026-05-11", p.ovulationDate)
    }

    @Test
    fun `fichier v2 reel - jours et mots doux, restauration Duo`() = runTest {
        val parsed = parseBackup(resource("backup/backup-v2.json"))
        assertEquals(6, parsed.days.size)
        assertEquals(3, parsed.notes.size)
        assertEquals(RestoreNote("2026-11-02", "Bouillotte prête ce soir 🫶", "member-partner"), parsed.notes[1])

        val report = restoreBackup(
            parsed,
            RestoreTarget(
                upsertCycleDay = { _, _ -> null },
                notes = RestoreNotesTarget(existing = emptyList(), userId = "member-partner", add = { _, _ -> null }),
            ),
        )
        assertEquals(RestoreReport(daysRestored = 6, daysIgnored = 0, notesRestored = 2, notesIgnored = 1), report)
    }

    @Test
    fun `fichier v2 reexporte puis relu - rien ne se perd`() {
        val parsed = parseBackup(resource("backup/backup-v2.json"))
        val days = parsed.days.map { it.fields.applyTo(CycleDay(id = it.date, space = "solo", date = it.date)) }
        val notes = parsed.notes.map { note(it.date, it.authorId!!, it.message) }
        val again = parseBackup(buildBackup(days, notes, "Nous deux").toJson())
        assertEquals(parsed.days, again.days)
        assertEquals(parsed.notes, again.notes)
        assertNull(again.days.first { it.date == "2026-10-07" }.fields.note?.value)
    }
}
