package io.karelisio.wenn.data.remote

import android.util.Log
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.serializer
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Résultat d'un appel (comme `src/lib/api.ts`) : ne lève jamais. [status] vaut 0
 * sans réseau (l'appelant garde alors sa copie locale et sa file).
 */
data class ApiResult<out T>(val data: T?, val error: String?, val status: Int) {
    val isNetworkError: Boolean get() = status == 0
}

/** Messages produits côté client (lus dans strings.xml par l'AppContainer). */
data class ApiMessages(
    val offline: String,
    /** Format avec un %d (code HTTP). */
    val httpError: String,
    val invalidResponse: String,
)

/**
 * Client du Worker Wenn. Données de santé : aucun corps (requête ou réponse)
 * n'est journalisé, seulement la route et le statut.
 */
class WennApi(
    baseUrl: String,
    private val messages: ApiMessages,
    private val client: OkHttpClient = defaultClient(),
) {
    private val baseUrl = baseUrl.trimEnd('/')

    suspend fun pairCreate(name: String): ApiResult<PairResponse> =
        call("POST", "/pair/create", null, buildJsonObject { put("name", name) })

    suspend fun pairJoin(code: String): ApiResult<PairResponse> =
        call("POST", "/pair/join", null, buildJsonObject { put("code", code) })

    /** Titulaire : code pour le/la partenaire ; [forMe] : code pour un autre de ses appareils. */
    suspend fun pairCode(token: String, forMe: Boolean): ApiResult<PairCodeResponse> =
        call("POST", "/pair/code", token, buildJsonObject { put("for_me", forMe) })

    suspend fun getMe(token: String): ApiResult<SpaceInfo> = call("GET", "/me", token, null)

    suspend fun putMe(token: String, notificationsDaysBefore: Int): ApiResult<SpaceInfo> =
        call("PUT", "/me", token, buildJsonObject { put("notifications_days_before", notificationsDaysBefore) })

    suspend fun putCouple(token: String, name: String): ApiResult<SpaceInfo> =
        call("PUT", "/couple", token, buildJsonObject { put("name", name) })

    suspend fun sync(token: String, request: SyncRequest): ApiResult<SyncResponse> =
        call("POST", "/sync", token, json.encodeToJsonElement(SyncRequest.serializer(), request))

    suspend fun putFcmToken(token: String, fcmToken: String): ApiResult<OkResponse> =
        call("PUT", "/device/fcm", token, buildJsonObject { put("fcm_token", fcmToken) })

    suspend fun deleteDevice(token: String): ApiResult<OkResponse> = call("DELETE", "/device", token, null)

    /** Partenaire : se délie ; titulaire : supprime tout l'espace. */
    suspend fun leave(token: String): ApiResult<OkResponse> = call("POST", "/leave", token, null)

    suspend fun orbitLink(token: String): ApiResult<OrbitLinkResponse> = call("POST", "/orbit/link", token, null)

    suspend fun orbitUnlink(token: String): ApiResult<OkResponse> = call("DELETE", "/orbit/link", token, null)

    private suspend inline fun <reified T> call(
        method: String,
        path: String,
        token: String?,
        body: JsonElement?,
    ): ApiResult<T> = request(method, path, token, body, serializer())

    private suspend fun <T> request(
        method: String,
        path: String,
        token: String?,
        body: JsonElement?,
        deserializer: KSerializer<T>,
    ): ApiResult<T> {
        val requestBody = when {
            body != null -> body.toString().toRequestBody(JSON_MEDIA_TYPE)
            method == "POST" || method == "PUT" -> ByteArray(0).toRequestBody(null)
            else -> null
        }
        val request = runCatching {
            Request.Builder()
                .url(baseUrl + path)
                .method(method, requestBody)
                .apply { if (token != null) header("Authorization", "Bearer $token") }
                .build()
        }.getOrElse { return ApiResult(null, messages.offline, 0) }

        val response = try {
            client.newCall(request).await()
        } catch (_: IOException) {
            Log.w(TAG, "$method $path : pas de réseau")
            return ApiResult(null, messages.offline, 0)
        }
        return response.use { res ->
            val status = res.code
            val text = try {
                res.body.string()
            } catch (_: IOException) {
                return@use ApiResult(null, messages.offline, 0)
            }
            if (!res.isSuccessful) {
                Log.w(TAG, "$method $path : HTTP $status")
                val serverError = runCatching {
                    json.parseToJsonElement(text).jsonObject["error"]?.jsonPrimitive?.content
                }.getOrNull()
                return@use ApiResult(null, serverError ?: messages.httpError.format(status), status)
            }
            val data = runCatching { json.decodeFromString(deserializer, text) }.getOrNull()
            if (data == null) {
                Log.w(TAG, "$method $path : réponse illisible (HTTP $status)")
                ApiResult(null, messages.invalidResponse, status)
            } else {
                ApiResult(data, null, status)
            }
        }
    }

    companion object {
        private const val TAG = "WennApi"
        private val JSON_MEDIA_TYPE = "application/json".toMediaType()

        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            explicitNulls = true
        }

        /** Délai total d'un appel, comme le timeout de 20 s de la v1. */
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}

/** Appel asynchrone annulable (l'annulation de la coroutine annule la requête). */
private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(
        object : Callback {
            override fun onResponse(call: Call, response: Response) {
                cont.resume(response) { _, value, _ -> value.close() }
            }

            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWith(Result.failure(e))
            }
        },
    )
}
