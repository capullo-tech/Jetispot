package bruhcollective.itaysonlab.jetispot.core

import android.content.Context
import android.util.Log
import com.spotify.metadata.Metadata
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
import xyz.gianlu.librespot.audio.MetadataWrapper
import xyz.gianlu.librespot.common.Utils
import xyz.gianlu.librespot.metadata.PlayableId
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

    /** Stream id handed to us by the server's control callback; properties are pushed to it. */
    @Volatile
    private var controlStreamId: String? = null

    private var attachedPlayer: Player? = null

    /**
     * Pushes `Plugin.Stream.Player.Properties` notifications on every librespot state change, so
     * Snapcast controllers (Snapweb, Snapdroid, Home Assistant, ...) see the current track and
     * playback status instead of the snapshot taken once at `Plugin.Stream.Ready`.
     */
    private val propertiesListener = object : Player.EventsListener {
        override fun onContextChanged(player: Player, newUri: String) = Unit
        // Both fire on every track change while the previous track is still current;
        // onMetadataAvailable pushes the new track, paused/inactive cover real stops.
        override fun onTrackChanged(player: Player, id: PlayableId, metadata: MetadataWrapper?, userInitiated: Boolean) = Unit
        override fun onPlaybackEnded(player: Player) = Unit
        override fun onPlaybackPaused(player: Player, trackTime: Long) = pushProperties()
        override fun onPlaybackResumed(player: Player, trackTime: Long) = pushProperties()
        override fun onPlaybackFailed(player: Player, e: Exception) = pushProperties()
        override fun onTrackSeeked(player: Player, trackTime: Long) = pushProperties()
        override fun onMetadataAvailable(player: Player, metadata: MetadataWrapper) = pushProperties()
        override fun onPlaybackHaltStateChanged(player: Player, halted: Boolean, trackTime: Long) = Unit
        override fun onInactiveSession(player: Player, timeout: Boolean) = pushProperties()
        override fun onVolumeChanged(player: Player, volume: Float) = Unit
        override fun onPanicState(player: Player) = pushProperties()
        override fun onStartedLoading(player: Player) = Unit
        override fun onFinishedLoading(player: Player) = pushProperties()
    }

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
                    controlStreamId = streamId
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
            ).copy(bufferMs = SERVER_BUFFER_MS)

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

    /**
     * Starts mirroring [player]'s state into the Snapcast stream properties. Call once the player
     * exists ([start] runs before it is constructed).
     */
    fun attachPlayer(player: Player) {
        synchronized(lock) {
            if (attachedPlayer === player) return
            detachPlayerLocked()
            player.addEventsListener(propertiesListener)
            attachedPlayer = player
        }
        pushProperties()
    }

    private fun detachPlayerLocked() {
        attachedPlayer?.let { runCatching { it.removeEventsListener(propertiesListener) } }
        attachedPlayer = null
    }

    fun stop() {
        synchronized(lock) {
            detachPlayerLocked()
            controlStreamId = null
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
        val params = req.optJSONObject("params")
        val player = playerProvider?.invoke()

        fun reply(result: Any) {
            if (id == null) return
            srv.sendControlMessage(streamId, JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", id)
                put("result", result)
            }.toString())
        }

        fun replyError(code: Int, message: String) {
            if (id == null) return
            srv.sendControlMessage(streamId, JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", id)
                // snapserver reads error.data as a string (PcmStream::sendRequest); omitting it
                // makes the server throw instead of relaying the error to the controller.
                put("error", JSONObject().put("code", code).put("message", message).put("data", message))
            }.toString())
        }

        when (method) {
            "Plugin.Stream.Player.GetProperties" -> reply(buildProperties(player))

            "Plugin.Stream.Player.Control" -> {
                if (player == null) return replyError(ERROR_INTERNAL, "Player not available")
                when (params?.optString("command").orEmpty()) {
                    "play" -> player.play()
                    "pause", "stop" -> player.pause()
                    "playPause" -> player.playPause()
                    "next" -> player.next()
                    "previous" -> player.previous()
                    else -> return replyError(ERROR_INVALID_PARAMS, "Unsupported command")
                }
                reply("ok")
            }

            "Plugin.Stream.Player.SetProperty" -> {
                if (player == null) return replyError(ERROR_INTERNAL, "Player not available")
                when {
                    params?.has("shuffle") == true -> player.setShuffle(params.optBoolean("shuffle"))
                    params?.has("loopStatus") == true -> when (params.optString("loopStatus")) {
                        "none" -> player.setRepeat(false, false)
                        "track" -> player.setRepeat(true, false)
                        "playlist" -> player.setRepeat(false, true)
                        else -> return replyError(ERROR_INVALID_PARAMS, "Invalid loopStatus")
                    }
                    // volume/mute/rate are handled per Snapcast client, not by the source.
                    else -> return replyError(ERROR_INVALID_PARAMS, "Unsupported property")
                }
                reply("ok")
                // librespot has no event for shuffle/repeat changes.
                pushProperties()
            }

            else -> replyError(ERROR_METHOD_NOT_FOUND, "Method not found")
        }
    }

    private fun pushProperties() {
        val srv = server ?: return
        // Before Plugin.Stream.Ready the server queries GetProperties itself.
        val streamId = controlStreamId ?: return
        val properties = runCatching { buildProperties(playerProvider?.invoke()) }
            .onFailure { Log.w(TAG, "Failed building stream properties", it) }
            .getOrNull() ?: return

        srv.sendControlMessage(streamId, JSONObject().apply {
            put("jsonrpc", "2.0")
            put("method", "Plugin.Stream.Player.Properties")
            put("params", properties)
        }.toString())
    }

    private fun buildProperties(player: Player?): JSONObject {
        val playerState = runCatching { player?.stateWrapper?.state }.getOrNull()
        val metadata = runCatching { player?.currentMetadata() }.getOrNull()

        val playbackStatus = when {
            playerState == null || !playerState.isPlaying -> "stopped"
            playerState.isPaused -> "paused"
            else -> "playing"
        }

        val options = playerState?.options
        val loopStatus = when {
            options?.repeatingTrack == true -> "track"
            options?.repeatingContext == true -> "playlist"
            else -> "none"
        }

        return JSONObject().apply {
            put("canGoNext", true)
            put("canGoPrevious", true)
            put("canPlay", true)
            put("canPause", true)
            put("canSeek", false)
            put("canControl", true)
            put("playbackStatus", playbackStatus)
            put("loopStatus", loopStatus)
            put("shuffle", options?.shufflingContext == true)
            // time() is -1 until the decoder is ready (e.g. right after a track change); fall back
            // to the position librespot reports to Spotify Connect.
            val positionMs = runCatching { player?.time() }.getOrNull()?.takeIf { it >= 0 }?.toLong()
                ?: playerState?.takeIf { it.isPlaying }?.positionAsOfTimestamp
            positionMs?.let { put("position", it / 1000.0) }
            if (metadata != null) put("metadata", buildMetadata(metadata))
        }
    }

    private fun buildMetadata(metadata: MetadataWrapper) = JSONObject().apply {
        runCatching { metadata.id.toSpotifyUri() }.getOrNull()?.let { put("trackId", it) }
        metadata.name?.let { put("title", it) }
        metadata.albumName?.let { put("album", it) }
        metadata.artist?.let { put("artist", JSONArray().put(it)) }
        metadata.duration().takeIf { it > 0 }?.let { put("duration", it / 1000.0) }
        coverUrl(metadata.coverImage)?.let { put("artUrl", it) }
    }

    private fun coverUrl(group: Metadata.ImageGroup?): String? {
        val images = group?.imageList?.takeIf { it.isNotEmpty() } ?: return null
        val image = images.firstOrNull { it.size == Metadata.Image.Size.LARGE }
            ?: images.firstOrNull { it.size == Metadata.Image.Size.DEFAULT }
            ?: images.first()
        return "https://i.scdn.co/image/" + Utils.bytesToHex(image.fileId).lowercase()
    }

    companion object {
        private const val TAG = "SnapcastManager"
        const val STREAM_NAME = "RadioCapullo"
        const val LIBRESPOT_SAMPLE_FORMAT = "44100:16:2"
        const val DEFAULT_CODEC = "flac"
        const val DEFAULT_STREAM_PORT = 1704
        const val DEFAULT_CONTROL_PORT = 1705
        const val DEFAULT_HTTP_PORT = 1780
        // Keep the in-process JNI ring buffer at JniPcmStream's minimum floor (8 x 20ms chunks):
        // librespot already buffers decoded/CDN audio upstream, and any bytes sitting here drain
        // at 1x real-time on pause/seek.
        const val RING_BUFFER_MS = 160
        // Lower than Snapcast's 1000ms default so pause/seek feels responsive while staying safely
        // above Android AAudio/Bluetooth output latency (~200-300ms) and LAN multi-room jitter.
        const val SERVER_BUFFER_MS = 400

        private const val ERROR_METHOD_NOT_FOUND = -32601
        private const val ERROR_INVALID_PARAMS = -32602
        private const val ERROR_INTERNAL = -32603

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
