package io.karelisio.wenn.domain

import java.time.LocalDate

// Aides reprises de scripts/smoke-test.ts.

fun shift(date: String, n: Int): String = LocalDate.parse(date).plusDays(n.toLong()).toString()

fun day(date: String, flow: FlowIntensity?): CycleDay = CycleDay(id = date, space = "c", date = date, flow = flow)

/** Règles de [length] jours (flux "moyen") à partir de chaque date de début. */
fun periods(starts: List<String>, length: Int = 4): List<CycleDay> =
    starts.flatMap { start -> (0 until length).map { i -> day(shift(start, i), FlowIntensity.MOYEN) } }

fun note(date: String, authorId: String, message: String) =
    PartnerNote(id = "$date-$authorId-$message", space = "c", date = date, authorId = authorId, message = message)

fun resource(path: String): String =
    checkNotNull(object {}.javaClass.classLoader?.getResource(path)) { "ressource $path absente" }.readText()
