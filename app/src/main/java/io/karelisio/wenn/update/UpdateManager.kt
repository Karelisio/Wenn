package io.karelisio.wenn.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.util.Log
import io.karelisio.wenn.BuildConfig
import io.karelisio.wenn.R
import io.karelisio.wenn.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** État de la mise à jour in-app (carte de Réglages et feuille). */
data class UpdateState(
    val checking: Boolean = false,
    /** Dernière vérification manuelle réussie sans nouvelle version. */
    val upToDate: Boolean = false,
    /** Version plus récente que celle installée. */
    val available: ReleaseInfo? = null,
    /** Téléchargement en cours : 0..1, ou -1 si la taille est inconnue. */
    val progress: Float? = null,
    /** APK téléchargé, installeur système lancé. */
    val installing: Boolean = false,
    val error: String? = null,
) {
    val busy: Boolean get() = progress != null || installing
}

/**
 * Mise à jour in-app (appUpdate.ts) : compare la dernière Release GitHub à la
 * version installée, télécharge l'APK dans le cache puis l'installe avec une
 * session PackageInstaller (confirmation système demandée par
 * [InstallResultReceiver]).
 */
class UpdateManager(
    context: Context,
    private val settingsStore: SettingsStore,
    private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val _sheetVisible = MutableStateFlow(false)
    val sheetVisible: StateFlow<Boolean> = _sheetVisible.asStateFlow()

    private var checkJob: Job? = null
    private var downloadJob: Job? = null

    val currentVersion: String get() = BuildConfig.VERSION_NAME

    /** Au lancement : au plus une vérification toutes les 6 h, feuille ouverte si une version sort. */
    fun checkAtLaunch() {
        scope.launch {
            val last = settingsStore.lastUpdateCheck.first()
            val now = System.currentTimeMillis()
            if (now in last until last + CHECK_INTERVAL_MS) return@launch
            check(manual = false)
        }
    }

    /** Bouton « Vérifier » de Réglages. */
    fun check(manual: Boolean = true) {
        if (checkJob?.isActive == true || _state.value.busy) return
        checkJob = scope.launch {
            _state.update { it.copy(checking = true, error = null, upToDate = false) }
            val release = fetchLatest()
            if (release == null) {
                _state.update {
                    it.copy(checking = false, error = if (manual) appContext.getString(R.string.update_check_error) else null)
                }
                return@launch
            }
            settingsStore.setLastUpdateCheck(System.currentTimeMillis())
            val newer = release.takeIf { isNewerVersion(it.version, currentVersion) }
            _state.update { it.copy(checking = false, available = newer, upToDate = newer == null && manual) }
            if (newer != null) _sheetVisible.value = true
        }
    }

    fun showSheet() {
        if (_state.value.available != null) _sheetVisible.value = true
    }

    fun dismissSheet() {
        _sheetVisible.value = false
    }

    fun canInstallPackages(): Boolean = appContext.packageManager.canRequestPackageInstalls()

    /** Télécharge puis installe l'APK de [UpdateState.available]. */
    fun downloadAndInstall() {
        val release = _state.value.available ?: return
        if (downloadJob?.isActive == true) return
        val url = release.apkUrl
        if (url == null) {
            _state.update { it.copy(error = appContext.getString(R.string.update_no_apk)) }
            return
        }
        downloadJob = scope.launch {
            _state.update { it.copy(progress = 0f, error = null, installing = false) }
            val file = try {
                download(url, release.apkSize)
            } catch (e: IOException) {
                Log.w(TAG, "Téléchargement échoué : ${e.javaClass.simpleName}")
                _state.update { it.copy(progress = null, error = appContext.getString(R.string.update_download_error)) }
                return@launch
            }
            _state.update { it.copy(progress = null, installing = true) }
            try {
                withContext(Dispatchers.IO) { install(file) }
            } catch (e: Exception) {
                Log.w(TAG, "Installation impossible : ${e.javaClass.simpleName}")
                _state.update { it.copy(installing = false, error = appContext.getString(R.string.update_install_error)) }
            }
        }
    }

    /** Résultat final de la session (succès : le processus est remplacé, rien à faire). */
    internal fun onInstallResult(status: Int) {
        if (status == PackageInstaller.STATUS_SUCCESS) return
        val error = if (status == PackageInstaller.STATUS_FAILURE_ABORTED) null else appContext.getString(R.string.update_install_error)
        _state.update { it.copy(installing = false, error = error) }
    }

    private suspend fun fetchLatest(): ReleaseInfo? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/$REPO/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Wenn-Android")
            .build()
        try {
            client.newCall(request).execute().use { res ->
                if (!res.isSuccessful) {
                    Log.w(TAG, "Vérification : HTTP ${res.code}")
                    null
                } else {
                    parseRelease(res.body.string())
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "Vérification impossible : ${e.javaClass.simpleName}")
            null
        }
    }

    private suspend fun download(url: String, announcedSize: Long): File = withContext(Dispatchers.IO) {
        val dir = File(appContext.cacheDir, "updates").apply { mkdirs() }
        val file = File(dir, APK_NAME)
        client.newCall(Request.Builder().url(url).build()).execute().use { res ->
            if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
            val body = res.body
            val total = body.contentLength().takeIf { it > 0 } ?: announcedSize
            body.byteStream().use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        val progress = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else -1f
                        _state.update { it.copy(progress = progress) }
                    }
                }
            }
        }
        file
    }

    private fun install(file: File) {
        val installer = appContext.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            .apply { setAppPackageName(appContext.packageName) }
        val sessionId = installer.createSession(params)
        try {
            installer.openSession(sessionId).use { session ->
                file.inputStream().use { input ->
                    session.openWrite(APK_NAME, 0, file.length()).use { output ->
                        input.copyTo(output)
                        session.fsync(output)
                    }
                }
                val callback = PendingIntent.getBroadcast(
                    appContext,
                    sessionId,
                    Intent(appContext, InstallResultReceiver::class.java),
                    // Mutable : l'installeur y ajoute le statut et l'intent de confirmation.
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(callback.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            throw e
        }
    }

    private companion object {
        const val TAG = "UpdateManager"
        const val REPO = "Karelisio/Wenn"
        const val APK_NAME = "wenn-update.apk"
        const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
    }
}
