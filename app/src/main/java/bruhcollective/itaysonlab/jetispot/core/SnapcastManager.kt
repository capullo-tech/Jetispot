package bruhcollective.itaysonlab.jetispot.core

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import tech.capullo.lib_snapcast_android.ChannelMode
import tech.capullo.lib_snapcast_android.ClientState
import tech.capullo.lib_snapcast_android.JniPcmStreamConfig
import tech.capullo.lib_snapcast_android.LogLevel
import tech.capullo.lib_snapcast_android.SnapcastAndroid
import tech.capullo.lib_snapcast_android.SnapcastClient
import tech.capullo.lib_snapcast_android.SnapcastClientListener
import tech.capullo.lib_snapcast_android.SnapcastNative
import tech.capullo.lib_snapcast_android.SnapcastServer
import tech.capullo.lib_snapcast_android.StreamControlCallback
import tech.capullo.lib_snapcast_android.SyncStats
import xyz.gianlu.librespot.player.Player
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages the in-process [SnapcastServer] (fed zero-copy via [JniPcmStreamConfig]) and local
 * [SnapcastClient] (Oboe/OpenSL playback connected to loopback) for synchronized multi-room audio.
 */
@Singleton
class SnapcastManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val lock = Any()

    @Volatile
    private var server: SnapcastServer? = null

    @Volatile
    private var client: SnapcastClient? = null

    @Volatile
    private var playerProvider: (() -> Player?)? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _clientState = MutableStateFlow(ClientState.DISCONNECTED)
    val clientState: StateFlow<ClientState> = _clientState.asStateFlow()

    private val _syncStats = MutableStateFlow<SyncStats?>(null)
    val syncStats: StateFlow<SyncStats?> = _syncStats.asStateFlow()

    private val _channelMode = MutableStateFlow(ChannelMode.STEREO)
    val channelMode: StateFlow<ChannelMode> = _channelMode.asStateFlow()

    fun start(playerProvider: () -> Player?) {
        synchronized(lock) {
            this.playerProvider = playerProvider
            if (server?.isRunning == true) return

            SnapcastNative.configureLogging(LogLevel.INFO, TAG)

            val controlCallback = object : StreamControlCallback {
                override fun onStart(streamId: String) {
                    Log.i(TAG, "Stream control started for '$streamId'")
                    server?.sendControlMessage(
                        streamId,
                        """{"jsonrpc":"2.0","method":"Plugin.Stream.Ready"}""",
                    )
                }

                override fun onCommand(streamId: String, jsonRequest: String) {
                    handleStreamControlCommand(streamId, jsonRequest)
                }
            }

            val serverConfig = SnapcastAndroid.createServerConfig(
                context = context,
                codec = DEFAULT_CODEC,
                sampleFormat = LIBRESPOT_SAMPLE_FORMAT,
                streamPort = DEFAULT_STREAM_PORT,
                controlPort = DEFAULT_CONTROL_PORT,
                httpPort = DEFAULT_HTTP_PORT,
                jniStreams = listOf(
                    JniPcmStreamConfig(
                        name = STREAM_NAME,
                        codec = DEFAULT_CODEC,
                        sampleFormat = LIBRESPOT_SAMPLE_FORMAT,
                        ringBufferMs = RING_BUFFER_MS,
                        controlCallback = controlCallback,
                    ),
                ),
            )

            val newServer = SnapcastServer(serverConfig)
            newServer.start()
            server = newServer
            activeServer = newServer
            Log.i(TAG, "In-process SnapcastServer started (v${SnapcastNative.version()}, stream=$STREAM_NAME)")

            val clientConfig = SnapcastAndroid.createClientConfig(
                context = context,
                uri = "tcp://127.0.0.1:$DEFAULT_STREAM_PORT",
                channelMode = _channelMode.value,
            )

            val newClient = SnapcastClient(
                config = clientConfig,
                listener = object : SnapcastClientListener {
                    override fun onStateChanged(state: ClientState, message: String) {
                        _clientState.value = state
                        if (message.isNotBlank()) {
                            Log.i(TAG, "SnapcastClient state=$state ($message)")
                        } else {
                            Log.i(TAG, "SnapcastClient state=$state")
                        }
                    }

                    override fun onSyncStats(stats: SyncStats) {
                        _syncStats.value = stats
                    }
                },
            )
            newClient.start()
            client = newClient
            _isRunning.value = true
            Log.i(TAG, "In-process SnapcastClient started (player=${clientConfig.playerName}, uri=${clientConfig.uri})")
        }
    }

    fun stop() {
        synchronized(lock) {
            activeServer = null
            runCatching { client?.stop() }.onFailure { Log.w(TAG, "Error stopping SnapcastClient", it) }
            client = null

            runCatching { server?.stop() }.onFailure { Log.w(TAG, "Error stopping SnapcastServer", it) }
            server = null

            playerProvider = null
            _isRunning.value = false
            _clientState.value = ClientState.DISCONNECTED
            _syncStats.value = null
            Log.i(TAG, "In-process SnapcastServer and SnapcastClient stopped")
        }
    }

    fun setChannelMode(mode: ChannelMode) {
        _channelMode.value = mode
        client?.setChannelMode(mode)
    }

    private fun handleStreamControlCommand(streamId: String, jsonRequest: String) {
        val srv = server ?: return
        val req = runCatching { JSONObject(jsonRequest) }.getOrNull() ?: return
        val id = req.opt("id")
        val method = req.optString("method")
        val player = playerProvider?.invoke()

        when (method) {
            "Plugin.Stream.Player.GetProperties" -> {
                val metadata = runCatching { player?.currentMetadata() }.getOrNull()
                val metaJson = JSONObject().apply {
                    metadata?.name?.let { put("title", it) }
                    metadata?.albumName?.let { put("album", it) }
                    metadata?.artist?.let { put("artist", JSONArray().put(it)) }
                }
                val playerState = runCatching { player?.stateWrapper?.state }.getOrNull()
                val isPlaying = playerState != null && playerState.isPlaying && !playerState.isPaused
                val result = JSONObject().apply {
                    put("canGoNext", true)
                    put("canGoPrevious", true)
                    put("canPlay", true)
                    put("canPause", true)
                    put("canSeek", false)
                    put("canControl", true)
                    put("playbackStatus", if (isPlaying) "playing" else "paused")
                    put("metadata", metaJson)
                }
                if (id != null) {
                    val reply = JSONObject().apply {
                        put("jsonrpc", "2.0")
                        put("id", id)
                        put("result", result)
                    }
                    srv.sendControlMessage(streamId, reply.toString())
                }
            }

            "Plugin.Stream.Player.Control" -> {
                val command = req.optJSONObject("params")?.optString("command").orEmpty()
                when (command) {
                    "play" -> player?.play()
                    "pause" -> player?.pause()
                    "playPause" -> player?.playPause()
                    "next" -> player?.next()
                    "previous" -> player?.previous()
                }
                if (id != null) {
                    val reply = JSONObject().apply {
                        put("jsonrpc", "2.0")
                        put("id", id)
                        put("result", "ok")
                    }
                    srv.sendControlMessage(streamId, reply.toString())
                }
            }
        }
    }

    companion object {
        private const val TAG = "SnapcastManager"
        const val STREAM_NAME = "RadioCapullo"
        const val LIBRESPOT_SAMPLE_FORMAT = "44100:16:2"
        const val DEFAULT_CODEC = "flac"
        const val DEFAULT_STREAM_PORT = 1704
        const val DEFAULT_CONTROL_PORT = 1705
        const val DEFAULT_HTTP_PORT = 1780
        const val RING_BUFFER_MS = 1000

        @Volatile
        private var activeServer: SnapcastServer? = null

        /**
         * Zero-copy bridge invoked by [bruhcollective.itaysonlab.jetispot.playback.sp.SnapcastSinkOutput]
         * (which librespot-java instantiates via reflection).
         *
         * @return bytes accepted by [JniPcmStream], `0` if ring buffer is temporarily full, or `-1` if stopped.
         */
        fun writePcmDirect(buffer: ByteBuffer, offset: Int, length: Int): Int {
            val srv = activeServer ?: return -1
            if (!srv.isRunning) return -1
            return srv.writePcm(STREAM_NAME, buffer, offset, length)
        }
    }
}
