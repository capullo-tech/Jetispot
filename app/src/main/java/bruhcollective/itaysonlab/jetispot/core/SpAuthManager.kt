package bruhcollective.itaysonlab.jetispot.core

import android.util.Log
import bruhcollective.itaysonlab.jetispot.core.collection.SpCollectionManager
import com.tencent.mmkv.MMKV
import dagger.Lazy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.gianlu.librespot.core.Session
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SpAuthManager @Inject constructor(
    private val spSessionManager: SpSessionManager,
    private val spPlayerManager: Lazy<SpPlayerManager>,
    private val spCollectionManager: Lazy<SpCollectionManager>,
    private val lastPlaybackStore: Lazy<LastPlaybackStore>,
) {
    private val authScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var storedAuthDeferred: Deferred<AuthResult>? = null

    suspend fun authSuccess() = withContext(Dispatchers.IO) {
        authScope.launch { spPlayerManager.get().createPlayer() }
        authScope.launch { spCollectionManager.get().init() }
    }

    fun prefetchStoredAuth() {
        if (!spSessionManager.hasStoredCredentials()) return
        startOrGetStoredAuth()
    }

    suspend fun authStored(): AuthResult = startOrGetStoredAuth().await()

    private fun startOrGetStoredAuth(): Deferred<AuthResult> = synchronized(this) {
        val existing = storedAuthDeferred
        if (existing != null && (!existing.isCompleted || existing.getCompleted() is AuthResult.Success)) {
            return@synchronized existing
        }
        authScope.async {
            runCatching {
                val session = createStoredSessionWithRetry()
                spSessionManager.setSession(session)
                authScope.launch { spPlayerManager.get().createPlayer() }
                authScope.launch {
                    delay(COLLECTION_INIT_DELAY_MS)
                    spCollectionManager.get().init()
                }
            }.fold(
                onSuccess = {
                    Log.i("SpAuthManager", "auth stored success")
                    AuthResult.Success
                },
                onFailure = { th ->
                    Log.i("SpAuthManager", "auth stored failure", th)
                    spSessionManager.failSessionStartup(th)
                    AuthResult.Exception(if (th is Exception) th else Exception(th))
                }
            )
        }.also { storedAuthDeferred = it }
    }

    private suspend fun createStoredSessionWithRetry(): Session {
        var attempt = 0
        while (true) {
            try {
                return spSessionManager.createSession().stored().create()
            } catch (e: IOException) {
                if (attempt >= STORED_AUTH_RETRY_DELAYS_MS.size) throw e
                val wait = STORED_AUTH_RETRY_DELAYS_MS[attempt++]
                Log.w("SpAuthManager", "stored auth attempt $attempt failed (${e.message}), retrying in ${wait}ms")
                delay(wait)
            }
        }
    }

    sealed class AuthResult {
        object Success : AuthResult()
        class Exception(val e: kotlin.Exception) : AuthResult()
    }

    private companion object {
        val STORED_AUTH_RETRY_DELAYS_MS = longArrayOf(1_000, 3_000)
        const val COLLECTION_INIT_DELAY_MS = 1_500L
    }

    fun reset() {
        Log.i("SpAuthManager", "resetting session")
        File(spSessionManager.appContext.filesDir, SpSessionManager.SP_CREDENTIALS_FILE).delete()
        runCatching { MMKV.mmkvWithID("dac_cache").clearAll() }
        runCatching { lastPlaybackStore.get().clear() }
    }
}