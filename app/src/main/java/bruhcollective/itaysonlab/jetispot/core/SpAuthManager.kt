package bruhcollective.itaysonlab.jetispot.core

import android.util.Log
import bruhcollective.itaysonlab.jetispot.core.collection.SpCollectionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import xyz.gianlu.librespot.core.Session
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SpAuthManager @Inject constructor(
    private val spSessionManager: SpSessionManager,
    private val spPlayerManager: SpPlayerManager,
    private val spCollectionManager: SpCollectionManager
) {
    suspend fun authSuccess() = withContext(Dispatchers.IO) {
        spPlayerManager.createPlayer()
        spCollectionManager.init()
    }

    suspend fun authStored() = withContext(Dispatchers.IO) {
        runCatching {
            spSessionManager.setSession(createStoredSessionWithRetry())
            spPlayerManager.createPlayer()
            spCollectionManager.init()
        }.onSuccess {
            Log.i("SpAuthManager", "auth stored success")
            AuthResult.Success
        }.onFailure { th ->
            Log.i("SpAuthManager", "auth stored failure", th)
            AuthResult.Exception(Exception(th))
        }
    }

    /**
     * Network failures (e.g. an access point resetting the connection, or apresolve being unreachable) are
     * transient; retry them before giving up and sending the user to the login screen. Authentication errors
     * are not retried.
     */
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
    }

    fun reset() {
        Log.i("SpAuthManager", "resetting session")
        File(spSessionManager.appContext.filesDir, SpSessionManager.SP_CREDENTIALS_FILE).delete()
    }
}