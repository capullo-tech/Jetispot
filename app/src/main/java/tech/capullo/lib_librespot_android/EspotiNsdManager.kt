package tech.capullo.lib_librespot_android

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class EspotiNsdManager @Inject constructor(
    private val nsdManager: NsdManager,
    val server: EspotiZeroconfServer,
) {

    suspend fun start() {
        val listeningPort = server.initAndGetPort()

        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "Jetispot"
            serviceType = "_spotify-connect._tcp"
            port = listeningPort
        }

        var registrationListener: NsdManager.RegistrationListener? = null
        try {
            registrationListener = registerNsdService(serviceInfo)
            server.listen()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error starting server", e)
        } finally {
            registrationListener?.let { listener ->
                runCatching { nsdManager.unregisterService(listener) }
                    .onFailure { Log.w(TAG, "Error unregistering NSD service", it) }
            }
            server.close()
        }
    }

    suspend fun registerNsdService(serviceInfo: NsdServiceInfo): NsdManager.RegistrationListener =
        suspendCancellableCoroutine { continuation ->
            val registrationListener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(nsdServiceInfo: NsdServiceInfo) {
                    if (continuation.isActive) {
                        continuation.resume(this)
                    } else {
                        runCatching { nsdManager.unregisterService(this) }
                    }
                }

                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(Exception("Registration failed: $errorCode"))
                    }
                }

                override fun onServiceUnregistered(arg0: NsdServiceInfo) {
                }

                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                }
            }

            nsdManager.registerService(
                serviceInfo,
                NsdManager.PROTOCOL_DNS_SD,
                registrationListener,
            )

            continuation.invokeOnCancellation {
                runCatching { nsdManager.unregisterService(registrationListener) }
            }
        }

    companion object {
        private val TAG = EspotiNsdManager::class.java.simpleName
    }
}