package io.karelisio.wenn.sync

import io.karelisio.wenn.data.remote.TABLE_CYCLE_DAYS
import io.karelisio.wenn.data.remote.TABLE_PARTNER_NOTES
import io.karelisio.wenn.data.remote.WennApi
import io.karelisio.wenn.data.remote.SyncResponse
import io.karelisio.wenn.domain.CycleDay
import io.karelisio.wenn.domain.CycleDayFields
import io.karelisio.wenn.domain.FlowIntensity
import io.karelisio.wenn.domain.PartnerNote
import io.karelisio.wenn.domain.Present
import kotlinx.serialization.json.JsonNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncLogicTest {
    private val serverDay = CycleDay(
        id = "h1:2026-11-01",
        space = "h1",
        date = "2026-11-01",
        flow = FlowIntensity.MOYEN,
        symptoms = listOf("crampes"),
        mood = "😊",
        note = "serveur",
        createdAt = "2026-11-01T08:00:00.000Z",
        updatedAt = "2026-11-01T08:00:00.000Z",
    )

    private fun pendingDay(id: Long, date: String, fields: CycleDayFields, at: String) =
        PendingChange(id, TABLE_CYCLE_DAYS, cycleDayChangeRow(date, fields, at), at)

    @Test
    fun changeRowCarriesOnlyPresentFieldsAndNulls() {
        val row = cycleDayChangeRow(
            "2026-11-01",
            CycleDayFields(flow = Present(null), symptoms = listOf("crampes", "migraine")),
            "2026-11-02T10:00:00.000Z",
        )
        assertEquals(setOf("date", "flow", "symptoms", "updated_at"), row.keys)
        assertEquals(JsonNull, row["flow"])
        val back = fieldsFromRow(row)
        assertEquals(Present(null), back.flow)
        assertEquals(listOf("crampes", "migraine"), back.symptoms)
        assertNull(back.mood)
        assertNull(back.note)
    }

    @Test
    fun fieldsRoundTrip() {
        val fields = CycleDayFields.all(FlowIntensity.ABONDANT, FlowIntensity.LEGER, listOf("x"), "stressée", null)
        assertEquals(fields, fieldsFromRow(cycleDayChangeRow("2026-11-01", fields, "t")))
    }

    @Test
    fun pendingWritesAreOverlaidInOrderOnServerCopy() {
        val pending = listOf(
            pendingDay(1, "2026-11-01", CycleDayFields(mood = Present("😢")), "2026-11-02T10:00:00.000Z"),
            pendingDay(2, "2026-11-03", CycleDayFields(flow = Present(FlowIntensity.LEGER)), "2026-11-03T10:00:00.000Z"),
            pendingDay(3, "2026-11-01", CycleDayFields(note = Present(null)), "2026-11-04T10:00:00.000Z"),
            PendingChange(4, TABLE_PARTNER_NOTES, partnerNoteChangeRow("n1", "2026-11-01", "Courage", "2026-11-05T10:00:00.000Z"), "2026-11-05T10:00:00.000Z"),
        )
        val (days, notes) = overlayPending(listOf(serverDay), emptyList(), pending, "h1", "m1")

        assertEquals(listOf("2026-11-01", "2026-11-03"), days.map { it.date })
        val merged = days[0]
        assertEquals(FlowIntensity.MOYEN, merged.flow) // champ absent : gardé
        assertEquals(listOf("crampes"), merged.symptoms)
        assertEquals("😢", merged.mood)
        assertNull(merged.note) // effacé par la dernière écriture
        assertEquals("2026-11-04T10:00:00.000Z", merged.updatedAt)
        assertEquals(serverDay.createdAt, merged.createdAt)

        val created = days[1]
        assertEquals("h1:2026-11-03", created.id)
        assertEquals(FlowIntensity.LEGER, created.flow)
        assertEquals("m1", created.updatedBy)

        val note = notes.single()
        assertEquals("n1", note.id)
        assertEquals("m1", note.authorId)
        assertEquals("Courage", note.message)
    }

    @Test
    fun noPendingReturnsServerCopy() {
        val (days, notes) = overlayPending(listOf(serverDay), emptyList(), emptyList(), "h1", "m1")
        assertEquals(listOf(serverDay), days)
        assertTrue(notes.isEmpty())
    }

    @Test
    fun planAppliesRowsThenConflictsAndDeletes() {
        val response = WennApi.json.decodeFromString(
            SyncResponse.serializer(),
            SyncEngineTest.syncResponse(
                cursor = 3,
                days = listOf(
                    SyncEngineTest.day("2026-11-01", flow = "moyen"),
                    SyncEngineTest.day("2026-11-02", deletedAt = "2026-11-03T00:00:00.000Z"),
                ),
                notes = listOf(SyncEngineTest.note("n1", "2026-11-01", "Coucou")),
                conflictDays = listOf(SyncEngineTest.day("2026-11-01", flow = "leger")),
            ),
        )
        val plan = planSync(response, "h1", full = false)
        assertFalse(plan.full)
        assertEquals(listOf("2026-11-02"), plan.dayDeletes)
        assertEquals(FlowIntensity.LEGER, plan.dayUpserts.single().flow)
        assertEquals("h1:2026-11-01", plan.dayUpserts.single().id)
        assertEquals("n1", plan.noteUpserts.single().id)

        val existingNote = PartnerNote("n0", "h1", "2026-10-01", "m2", "ancien")
        val old = serverDay.copy(id = "h1:2026-11-02", date = "2026-11-02")
        val (days, notes) = applyPlan(listOf(old), listOf(existingNote), plan)
        assertEquals(listOf("2026-11-01"), days.map { it.date })
        assertEquals(listOf("n0", "n1"), notes.map { it.id })

        val (fullDays, fullNotes) = applyPlan(listOf(old), listOf(existingNote), plan.copy(full = true))
        assertEquals(listOf("2026-11-01"), fullDays.map { it.date })
        assertEquals(listOf("n1"), fullNotes.map { it.id })
    }

    @Test
    fun emptyIncrementalPlanHasNoChanges() {
        val response = WennApi.json.decodeFromString(SyncResponse.serializer(), SyncEngineTest.syncResponse(cursor = 3))
        assertFalse(planSync(response, "h1", full = false).hasChanges)
        assertTrue(planSync(response, "h1", full = true).hasChanges)
    }
}
