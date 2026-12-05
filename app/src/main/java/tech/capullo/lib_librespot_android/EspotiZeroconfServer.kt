package tech.capullo.lib_librespot_android

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.ServerSocket
import java.net.SocketException
import javax.inject.Inject

class EspotiZeroconfServer @Inject constructor(val espotiConnectHandler: EspotiConnectHandler) {

    val dispatcher: CoroutineDispatcher = Dispatchers.IO

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Throws(IOException::class)
    fun initAndGetPort(): Int {
        close()
        return ServerSocket(0).also { serverSocket = it }.localPort
    }

    fun close() {
        val sock = serverSocket
        serverSocket = null
        if (sock != null && !sock.isClosed) {
            runCatching { sock.close() }
        }
    }

    suspend fun listen() = withContext(dispatcher) {
        val completionHandle = coroutineContext[Job]?.invokeOnCompletion { close() }
        try {
            while (isActive) {
                val sock = serverSocket ?: break
                val socket = try {
                    sock.accept()
                } catch (e: SocketException) {
                    if (!isActive || sock.isClosed) break
                    throw e
                }
                val sessionConnected = try {
                    espotiConnectHandler.onConnect(socket)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    e.printStackTrace()
                    false
                } finally {
                    runCatching { socket.close() }
                }
                if (sessionConnected) break
            }
        } finally {
            completionHandle?.dispose()
            close()
        }
    }
}