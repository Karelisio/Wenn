package io.karelisio.wenn.sync

import io.karelisio.wenn.data.DeviceSession
import io.karelisio.wenn.data.DuoRepository
import io.karelisio.wenn.data.remote.ApiMessages
import io.karelisio.wenn.data.remote.WennApi
import io.karelisio.wenn.domain.CycleDayFields
import io.karelisio.wenn.domain.FlowIntensity
import io.karelisio.wenn.domain.Present
import io.karelisio.wenn.domain.Role
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.Proxy
import java.util.concurrent.TimeUnit

/** SyncEngine + DuoRepository contre un faux Worker (MockWebServer), stockage en mémoire. */
class SyncEngineTest {
    private lateinit var server: MockWebServer
    private lateinit var api: WennApi
    private val store = InMemoryDuoStore()
    private val owner = DeviceSession(token = "tok-owner", memberId = "m1", householdId = "h1", role = Role.OWNER)
    private var currentSession: DeviceSession? = owner
    private var unlinkedCalls = 0
    private var dataChangedCalls = 0
    private lateinit var engine: SyncEngine

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).callTimeout(5, TimeUnit.SECONDS).build()
        api = WennApi(server.url("/").toString(), MESSAGES, client)
        engine = SyncEngine(
            api = api,
            store = store,
            session = { currentSession },
            onUnlinked = {
                unlinkedCalls++
                currentSession = null
                store.wipe()
            },
            onDataChanged = { dataChangedCalls++ },
            timeZone = { "Europe/Paris" },
        )
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun repository(session: DeviceSession = owner, noteId: String = "note-1") = DuoRepository(
        session = session,
        store = store,
        offlineFlow = engine.offline,
        ownerOnlyMessage = OWNER_ONLY,
        requestSync = {},
        now = { NOW },
        newId = { noteId },
    )

    private fun respond(body: String, code: Int = 200) {
        server.enqueue(MockResponse.Builder().code(code).body(body).build())
    }

    private fun RecordedRequest.json(): JsonObject = Json.parseToJsonElement(body!!.utf8()).jsonObject

    @Test
    fun batchIsSentAndQueueClearedOn200() = runBlocking {
        val repo = repository()
        repo.upsertCycleDay("2026-11-30", CycleDayFields(flow = Present(FlowIntensity.MOYEN), mood = Present("😊")))
        assertEquals(1, store.pendingCount("h1"))
        respond(syncResponse(cursor = 5, days = listOf(day("2026-11-30", flow = "moyen", mood = "😊"))))

        engine.sync()

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/sync", request.url.encodedPath)
        assertEquals("Bearer tok-owner", request.headers["Authorization"])
        val body = request.json()
        assertEquals(0L, body["since"]!!.jsonPrimitive.long)
        assertEquals("Europe/Paris", body["tz"]!!.jsonPrimitive.content)
        val change = body["changes"]!!.jsonArray.single().jsonObject
        assertEquals("cycle_days", change["table"]!!.jsonPrimitive.content)
        val row = change["row"]!!.jsonObject
        // Écriture partielle : seulement les champs présents, + updated_at = heure de la saisie.
        assertEquals(setOf("date", "flow", "mood", "updated_at"), row.keys)
        assertEquals("moyen", row["flow"]!!.jsonPrimitive.content)
        assertEquals(NOW, row["updated_at"]!!.jsonPrimitive.content)

        assertEquals(0, store.pendingCount("h1"))
        assertEquals(5L, store.cursor("h1"))
        val days = repo.cycleDays.first()
        assertEquals(listOf("2026-11-30"), days.map { it.date })
        assertEquals("h1:2026-11-30", days.single().id)
        assertEquals(FlowIntensity.MOYEN, days.single().flow)
        assertEquals("Nos règles", repo.coupleName.first())
        assertEquals(30, repo.averageCycleLength.first())
        assertEquals(4, repo.averagePeriodLength.first())
        assertFalse(engine.offline.value)
        assertEquals(1, dataChangedCalls)
    }

    @Test
    fun queueIsKeptWithoutNetwork() = runBlocking {
        val repo = repository()
        repo.upsertCycleDay("2026-11-30", CycleDayFields(flow = Present(FlowIntensity.LEGER)))
        server.close() // plus de serveur : connexion refusée

        engine.sync()

        assertTrue(engine.offline.value)
        assertEquals(1, store.pendingCount("h1"))
        assertEquals(1, repo.pendingSyncCount.first())
        // La saisie reste affichée par-dessus la copie (vide) du serveur.
        assertEquals(FlowIntensity.LEGER, repo.cycleDays.first().single().flow)
        assertEquals(0, unlinkedCalls)
        assertEquals(0, dataChangedCalls)
    }

    @Test
    fun serverErrorKeepsQueueWithoutGoingOffline() = runBlocking {
        val repo = repository()
        repo.upsertCycleDay("2026-11-30", CycleDayFields(note = Present("x")))
        respond("""{"error":"Erreur interne"}""", code = 500)

        engine.sync()

        assertEquals(1, store.pendingCount("h1"))
        assertFalse(engine.offline.value)
        assertEquals("Erreur interne", engine.lastError.value)
    }

    @Test
    fun unauthorizedWipesEverything() = runBlocking {
        val repo = repository()
        respond(syncResponse(cursor = 3, days = listOf(day("2026-11-01"))))
        engine.sync()
        repo.upsertCycleDay("2026-11-30", CycleDayFields(flow = Present(FlowIntensity.MOYEN)))
        respond("""{"error":"Appareil inconnu"}""", code = 401)

        engine.sync()

        assertEquals(1, unlinkedCalls)
        assertNull(currentSession)
        assertEquals(0, store.pendingCount("h1"))
        assertEquals(0L, store.cursor("h1"))
        assertTrue(repo.cycleDays.first().isEmpty())
        // Plus de session : plus aucune requête.
        engine.sync()
        assertEquals(2, server.requestCount)
    }

    @Test
    fun fullReloadStartsFromEmptyThenIncremental() = runBlocking {
        val repo = repository()
        // Restes locaux sans curseur (ex. copie d'avant) : since == 0 repart de vide.
        store.days.value = mapOf("h1" to listOf(day("2026-10-01").let { parseDay(it) }))
        respond(syncResponse(cursor = 7, days = listOf(day("2026-11-01"), day("2026-11-02"))))
        engine.sync()
        assertEquals(0L, server.takeRequest().json()["since"]!!.jsonPrimitive.long)
        assertEquals(listOf("2026-11-01", "2026-11-02"), repo.cycleDays.first().map { it.date })

        // Sync suivante : depuis le curseur, une suppression et un ajout.
        respond(
            syncResponse(
                cursor = 9,
                days = listOf(day("2026-11-02", deletedAt = "2026-11-03T00:00:00.000Z"), day("2026-11-05")),
            ),
        )
        engine.sync()
        assertEquals(7L, server.takeRequest().json()["since"]!!.jsonPrimitive.long)
        assertEquals(listOf("2026-11-01", "2026-11-05"), repo.cycleDays.first().map { it.date })
        assertEquals(9L, store.cursor("h1"))
    }

    @Test
    fun conflictsReplaceRefusedWrites() = runBlocking {
        val repo = repository()
        respond(syncResponse(cursor = 2, days = listOf(day("2026-11-10", flow = "abondant"))))
        engine.sync()
        server.takeRequest()
        repo.upsertCycleDay("2026-11-10", CycleDayFields(flow = Present(FlowIntensity.SPOTTING)))
        assertEquals(FlowIntensity.SPOTTING, repo.cycleDays.first().single().flow)

        // Écriture plus ancienne que le serveur : stale, la version serveur revient dans conflicts.
        respond(
            syncResponse(
                cursor = 2,
                results = """["stale"]""",
                conflictDays = listOf(day("2026-11-10", flow = "leger")),
            ),
        )
        engine.sync()

        assertEquals(0, store.pendingCount("h1"))
        assertEquals(FlowIntensity.LEGER, repo.cycleDays.first().single().flow)
    }

    @Test
    fun queueIsSentInBatchesOf200() = runBlocking {
        val repo = repository()
        repeat(250) { i ->
            repo.upsertCycleDay("2026-01-01", CycleDayFields(note = Present("n$i")))
        }
        respond(syncResponse(cursor = 1))
        respond(syncResponse(cursor = 2))

        engine.sync()

        assertEquals(2, server.requestCount)
        assertEquals(200, server.takeRequest().json()["changes"]!!.jsonArray.size)
        val second = server.takeRequest().json()
        assertEquals(50, second["changes"]!!.jsonArray.size)
        assertEquals(1, second["since"]!!.jsonPrimitive.int)
        assertEquals(0, store.pendingCount("h1"))
    }

    @Test
    fun partnerCannotWriteCycleButAddsNotes() = runBlocking {
        val partner = owner.copy(token = "tok-partner", memberId = "m2", role = Role.PARTNER)
        currentSession = partner
        val repo = repository(partner, noteId = "abc-123")

        val refused = repo.upsertCycleDay("2026-11-30", CycleDayFields(flow = Present(FlowIntensity.MOYEN)))
        assertEquals(OWNER_ONLY, refused.exceptionOrNull()?.message)
        assertFalse(repo.canEdit.first())

        assertTrue(repo.addPartnerNote("2026-11-30", "  Courage 💕 ").isSuccess)
        assertEquals("Courage 💕", repo.partnerNotes.first().single().message)

        respond(syncResponse(cursor = 4, role = "partner", notes = listOf(note("abc-123", "2026-11-30", "Courage 💕"))))
        engine.sync()
        val row = server.takeRequest().json()["changes"]!!.jsonArray.single().jsonObject
        assertEquals("partner_notes", row["table"]!!.jsonPrimitive.content)
        val noteRow = row["row"]!!.jsonObject
        assertEquals("abc-123", noteRow["id"]!!.jsonPrimitive.content)
        assertEquals("Courage 💕", noteRow["message"]!!.jsonPrimitive.content)
        assertEquals(NOW, noteRow["created_at"]!!.jsonPrimitive.content)
        assertEquals(1, repo.partnerNotes.first().size)
        assertEquals(0, repo.pendingSyncCount.first())
    }

    @Test
    fun apiErrorMessages() = runBlocking {
        respond("""{"error":"Code invalide ou expiré"}""", code = 404)
        val notFound = api.pairJoin("123456")
        assertEquals(404, notFound.status)
        assertEquals("Code invalide ou expiré", notFound.error)
        assertNull(notFound.data)

        respond("<html>Bad gateway</html>", code = 502)
        assertEquals("Erreur serveur (HTTP 502)", api.deleteDevice("t").error)

        respond("""{"token":"t1","member_id":"m","household_id":"h","role":"owner"}""")
        val created = api.pairCreate("Nos règles")
        assertEquals("t1", created.data?.token)
        assertEquals(Role.OWNER, created.data?.role?.toDomain())
        server.takeRequest() // pair/join
        server.takeRequest() // device
        val request = server.takeRequest()
        assertEquals("/pair/create", request.url.encodedPath)
        assertNull(request.headers["Authorization"])
        assertEquals("Nos règles", request.json()["name"]!!.jsonPrimitive.content)

        server.close()
        val offline = api.getMe("t")
        assertEquals(0, offline.status)
        assertEquals(MESSAGES.offline, offline.error)
    }

    companion object {
        const val NOW = "2026-12-01T10:00:00.000Z"
        const val OWNER_ONLY = "Seule la titulaire peut modifier le cycle"
        val MESSAGES = ApiMessages(
            offline = "Pas de connexion internet. Vérifie le réseau puis réessaie.",
            httpError = "Erreur serveur (HTTP %d)",
            invalidResponse = "Réponse vide du serveur",
        )

        fun day(
            date: String,
            flow: String? = "moyen",
            mood: String? = null,
            deletedAt: String? = null,
        ): String = """{"id":"h1:$date","couple_id":"h1","date":"$date","flow":${flow.q()},"vaginal_pain":null,""" +
            """"symptoms":["crampes"],"mood":${mood.q()},"note":null,"updated_by":"m1",""" +
            """"created_at":"2026-11-01T00:00:00.000Z","updated_at":"2026-11-01T00:00:00.000Z","deleted_at":${deletedAt.q()}}"""

        fun note(id: String, date: String, message: String): String =
            """{"id":"$id","couple_id":"h1","date":"$date","author_id":"m2","message":"$message",""" +
                """"created_at":"$NOW","updated_at":"$NOW","deleted_at":null}"""

        fun parseDay(json: String) = WennApi.json
            .decodeFromString(io.karelisio.wenn.data.remote.ApiCycleDay.serializer(), json)
            .toDomain("h1")

        private fun String?.q() = if (this == null) "null" else "\"$this\""

        fun syncResponse(
            cursor: Long,
            days: List<String> = emptyList(),
            notes: List<String> = emptyList(),
            conflictDays: List<String> = emptyList(),
            role: String = "owner",
            results: String = "[]",
        ): String = """{"results":$results,"reasons":[],""" +
            """"rows":{"cycle_days":[${days.joinToString(",")}],"partner_notes":[${notes.joinToString(",")}]},""" +
            """"conflicts":{"cycle_days":[${conflictDays.joinToString(",")}],"partner_notes":[]},""" +
            """"cursor":$cursor,"space":{"member_id":"m1","role":"$role",""" +
            """"couple":{"id":"h1","name":"Nos règles","average_cycle_length":30,"average_period_length":4,""" +
            """"created_at":"2026-01-01T00:00:00.000Z","has_partner":true},""" +
            """"notifications_days_before":2,"orbit_linked":false}}"""
    }
}
