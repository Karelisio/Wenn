package io.karelisio.wenn.crash

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Dernière fermeture brutale : date (jj/mm/aaaa hh:mm) et trace. */
data class CrashReport(val whenText: String?, val trace: String)

/**
 * Garde la dernière fermeture brutale pour l'afficher dans Réglages
 * (CrashLogPlugin de la v1) : sans logcat sur le téléphone, c'est le seul moyen
 * de savoir pourquoi l'appli « se ferme toute seule ». Fichier interne à
 * l'appli, première ligne = date, puis la trace.
 */
object CrashLog {
    private const val FILE_NAME = "last_crash.txt"

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE_NAME)

    /** À appeler en tout premier dans Application.onCreate. */
    fun install(context: Context) {
        val target = file(context)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                val date = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRENCH).format(Date())
                // Écriture synchrone : le processus meurt juste après.
                target.writeText("$date\n[${thread.name}] $trace")
            } catch (_: Throwable) {
                // rien de plus à faire : laisser Android terminer
            }
            previous?.uncaughtException(thread, error)
        }
    }

    fun read(context: Context): CrashReport? = runCatching {
        val f = file(context)
        if (!f.isFile) return null
        val text = f.readText()
        val whenText = text.substringBefore('\n').takeIf { it.isNotBlank() }
        val trace = text.substringAfter('\n', "").ifBlank { return null }
        CrashReport(whenText, trace)
    }.getOrNull()

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }
}
