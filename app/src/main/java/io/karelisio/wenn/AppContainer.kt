package io.karelisio.wenn

import android.content.Context
import io.karelisio.wenn.data.CycleRepository
import io.karelisio.wenn.data.SettingsStore
import io.karelisio.wenn.data.SoloRepository
import io.karelisio.wenn.data.WennDatabase
import io.karelisio.wenn.domain.AppMode

/** Dépendances de l'appli (injection manuelle, créée une fois dans [WennApp]). */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: WennDatabase by lazy { WennDatabase.create(appContext) }
    val settingsStore: SettingsStore by lazy { SettingsStore(appContext) }
    val soloRepository: SoloRepository by lazy { SoloRepository(database.cycleDao()) }

    /** Données du mode choisi. Le Duo arrive au jalon 3 : null en attendant. */
    fun repositoryFor(mode: AppMode): CycleRepository? = when (mode) {
        AppMode.SOLO -> soloRepository
        AppMode.DUO -> null
    }
}
