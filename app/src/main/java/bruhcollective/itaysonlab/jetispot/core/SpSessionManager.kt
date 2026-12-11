package bruhcollective.itaysonlab.jetispot.core

import android.content.Context
import androidx.core.content.edit
import bruhcollective.itaysonlab.jetispot.core.util.SpUtils
import com.spotify.connectstate.Connect
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import xyz.gianlu.librespot.common.Utils
import xyz.gianlu.librespot.core.Session
import java.io.File
import java.security.SecureRandom
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SpSessionManager @Inject constructor(
    @ApplicationContext val appContext: Context,
) {
    @Volatile
    private var _session: Session? = null
    @Volatile
    private var sessionReady = CompletableDeferred<Session>()
    val session get() = _session ?: throw IllegalStateException("Session is not created yet!")

    fun hasStoredCredentials(): Boolean = File(appContext.filesDir, SP_CREDENTIALS_FILE).exists()
    fun usernameOrNull(): String? = _session?.username()

    suspend fun awaitSession(): Session = _session ?: sessionReady.await()

    fun awaitSessionBlocking(timeoutMs: Long = 20_000L): Session =
        _session ?: runBlocking { withTimeout(timeoutMs) { sessionReady.await() } }

    fun failSessionStartup(cause: Throwable) {
        synchronized(this) {
            if (_session == null && !sessionReady.isCompleted) {
                sessionReady.completeExceptionally(cause)
            }
        }
    }

    sealed class SessionState {
        object Created : SessionState()
        data class Error(val message: String) : SessionState()
    }

    // Listeners to this flow: [RadioBroadcasterService], [RadioBroadcasterViewModel]
    private val _sessionState = MutableStateFlow<SessionState?>(null)
    val sessionState = _sessionState.asStateFlow()

    val spSessionDeviceName: String = SpUtils.getDeviceName(appContext)
    val spSessionDeviceType: Connect.DeviceType = Connect.DeviceType.SMARTPHONE
    val spSessionDeviceId: String = loadDeviceID()

    fun loadDeviceID(): String {
        val sharedPreferences = appContext.getSharedPreferences(
            SP_PREFERENCE_NAME,
            Context.MODE_PRIVATE,
        )
        var espotiDeviceId = sharedPreferences.getString(SP_SESSION_DEVICE_ID_PREFERENCE, null)

        if (espotiDeviceId == null) {
            // Generate a new device ID
            espotiDeviceId =
                Utils.randomHexString(
                    SecureRandom(),
                    SP_SESSION_DEVICE_ID_LENGTH,
                ).lowercase(Locale.getDefault())

            // Save it for future use
            sharedPreferences.edit { putString(SP_SESSION_DEVICE_ID_PREFERENCE, espotiDeviceId) }
        }

        return espotiDeviceId
    }

    fun createSession(): Session.Builder = Session.Builder(createCfg())
        .setDeviceType(spSessionDeviceType)
        .setDeviceName(spSessionDeviceName)
        .setDeviceId(spSessionDeviceId)
        .setPreferredLocale(Locale.getDefault().language)

    private fun createCfg() = Session.Configuration.Builder()
        .setCacheEnabled(true)
        .setDoCacheCleanUp(true)
        .setCacheDir(File(appContext.cacheDir, SP_CACHE_DIR ))
        .setStoredCredentialsFile(File(appContext.filesDir, SP_CREDENTIALS_FILE ))
        .setConnectionTimeout(15)
        .build()

    fun createAndSetupSession(username: String, decryptedBlob: ByteArray): Boolean {
        return try {
            val newSession = createSession()
                .blob(username, decryptedBlob)
                .create()
            setSession(newSession)
            true
        } catch (e: Exception) {
            val errorMessage = e.message ?: "Failed to create session"
            _sessionState.value = SessionState.Error(errorMessage)
            false
        }
    }
    // Session.isValid() blocks on the auth lock while the session is reconnecting, so never call it on the main thread.
    suspend fun isSignedIn() = withContext(Dispatchers.IO) { _session?.isValid == true }
    fun setSession(s: Session) {
        synchronized(this) {
            _session = s
            _sessionState.value = SessionState.Created
            if (sessionReady.isCompleted) {
                sessionReady = CompletableDeferred(s)
            } else {
                sessionReady.complete(s)
            }
        }
    }

    companion object {
        private const val SP_SESSION_DEVICE_ID_PREFERENCE = "sp_session_device_id"
        private const val SP_PREFERENCE_NAME = "sp_preferences"
        private const val SP_CACHE_DIR = "spa_cache"
        const val SP_CREDENTIALS_FILE = "spa_creds"

        private const val SP_SESSION_DEVICE_ID_LENGTH = 40
    }
}