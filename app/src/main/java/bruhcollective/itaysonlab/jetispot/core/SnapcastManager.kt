package bruhcollective.itaysonlab.jetispot.core

import android.content.Context
import android.util.Log
import bruhcollective.itaysonlab.jetispot.proto.AudioQuality
import com.spotify.metadata.Metadata
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SnapcastManager internal constructor(
    private val context: Context,
    private val configurationManager: SpConfigurationManager,
    private val streamPort: Int,
    private val controlPort: Int,
    private val httpPort: Int,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        configurationManager: SpConfigurationManager,
    ) : this(
        context = context,
        configurationManager = configurationManager,
        streamPort = DEFAULT_STREAM_PORT,
        controlPort = DEFAULT_CONTROL_PORT,
        httpPort = DEFAULT_HTTP_PORT,
    )

    private val serverPorts = intArrayOf(streamPort, controlPort, httpPort)
    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var server: SnapcastServer? = null

    @Volatile
    private var client: SnapcastClient? = null

    @Volatile
    private var playerProvider: (() -> Player?)? = null

    @Volatile
    private var controlStreamId: String? = null

    @Volatile
    private var streamSampleRate: Int = SnapcastCodecProfile.DEFAULT_SAMPLE_RATE

    @Volatile
    private var activeProfile: SnapcastCodecProfile = SnapcastCodecProfile.forQuality(AudioQuality.HIGH)

    @Volatile
    private var pendingProfile: SnapcastCodecProfile? = null

    @Volatile
    private var useSnapcastOutput: Boolean = false

    @Volatile
    private var monitorSocket: Socket? = null

    private var attachedPlayer: Player? = null
    private var clientIdleStopJob: Job? = null
    private var returnToDirectJob: Job? = null
    private var remoteClientMonitorJob: Job? = null
    private var serverRecoveryJob: Job? = null
    private var playbackActivationJob: Job? = null
    private var qualityObserverJob: Job? = null
    private var codecReconfigureJob: Job? = null

    private val propertiesListener = object : Player.EventsListener {
        override fun onContextChanged(player: Player, newUri: String) = Unit
        override fun onTrackChanged(player: Player, id: PlayableId, metadata: MetadataWrapper?, userInitiated: Boolean) = Unit
        override fun onPlaybackEnded(player: Player) {
            if (!player.stateWrapper.state.isPlaying) {
                scheduleClientIdleStop()
            }
        }
        override fun onPlaybackPaused(player: Player, trackTime: Long) {
            scheduleClientIdleStop()
            pushProperties()
        }
        override fun onPlaybackResumed(player: Player, trackTime: Long) {
            onPlaybackActive()
            pushProperties()
        }
        override fun onPlaybackFailed(player: Player, e: Exception) {
            scheduleClientIdleStop()
            pushProperties()
        }
        override fun onTrackSeeked(player: Player, trackTime: Long) = pushProperties()
        override fun onMetadataAvailable(player: Player, metadata: MetadataWrapper) = pushProperties()
        override fun onPlaybackHaltStateChanged(player: Player, halted: Boolean, trackTime: Long) = Unit
        override fun onInactiveSession(player: Player, timeout: Boolean) {
            scheduleClientIdleStop()
            pushProperties()
        }
        override fun onVolumeChanged(player: Player, volume: Float) = Unit
        override fun onPanicState(player: Player) {
            scheduleClientIdleStop()
            pushProperties()
        }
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

    private val _codecProfile = MutableStateFlow(activeProfile)
    val codecProfile: StateFlow<SnapcastCodecProfile> = _codecProfile.asStateFlow()

    private val _remoteClientCount = MutableStateFlow(0)
    val remoteClientCount: StateFlow<Int> = _remoteClientCount.asStateFlow()

    private fun resolveCodecProfile(
        quality: AudioQuality = configurationManager.syncPlayerConfig().preferredQuality,
        sampleRate: Int = streamSampleRate,
    ): SnapcastCodecProfile {
        val supported = runCatching { SnapcastNative.supportedServerCodecs() }.getOrNull()
        return SnapcastCodecProfile.forQuality(
            quality = quality,
            sampleRate = sampleRate,
            supportedServerCodecs = supported,
        )
    }

    private fun ensureQualityObserverLocked() {
        if (qualityObserverJob?.isActive == true) return
        qualityObserverJob = scope.launch {
            configurationManager.dataStore.data
                .map { it.playerConfig.preferredQuality }
                .distinctUntilChanged()
                .collect { quality ->
                    reconfigureServerIfNeeded(resolveCodecProfile(quality = quality))
                }
        }
    }

    private fun reconfigureServerIfNeeded(targetProfile: SnapcastCodecProfile) {
        synchronized(lock) {
            pendingProfile = targetProfile
            if (server?.isRunning != true) {
                activeProfile = targetProfile
                _codecProfile.value = targetProfile
                pendingProfile = null
                return
            }
            if (targetProfile == activeProfile) {
                codecReconfigureJob?.cancel()
                codecReconfigureJob = null
                pendingProfile = null
                return
            }
            if (codecReconfigureJob?.isActive == true) {
                return
            }
            codecReconfigureJob = scope.launch {
                reconfigureLoop()
            }
        }
    }

    private fun reconfigureLoop() {
        while (true) {
            val shouldArmRecovery: Boolean
            synchronized(lock) {
                val targetProfile = pendingProfile ?: return
                if (server?.isRunning != true) {
                    activeProfile = targetProfile
                    _codecProfile.value = targetProfile
                    pendingProfile = null
                    return
                }
                if (targetProfile == activeProfile) {
                    pendingProfile = null
                    return
                }
                val hadRemoteClients = useSnapcastOutput
                val clientWasRunning = client?.isRunning == true
                Log.i(
                    TAG,
                    "Reconfiguring SnapcastServer codec ${activeProfile.codec} (${activeProfile.sampleFormat}) -> ${targetProfile.codec} (${targetProfile.sampleFormat}, chunkMs=${targetProfile.chunkMs})",
                )
                if (clientWasRunning) {
                    stopClientLocked()
                }
                stopServerLocked()
                val portsReady = waitForServerPortsFree(serverPorts, PORT_WAIT_TIMEOUT_MS)
                startServerLocked(targetProfile)
                shouldArmRecovery = !portsReady || canBindPort(streamPort)
                if (hadRemoteClients) {
                    useSnapcastOutput = true
                }
                if (clientWasRunning && useSnapcastOutput) {
                    startClientLocked()
                }
            }
            if (shouldArmRecovery) {
                scheduleServerRecovery()
            }
        }
    }

    fun start(playerProvider: () -> Player?) {
        activeManager = this
        val desiredProfile = resolveCodecProfile()
        val alreadyHealthy = synchronized(lock) {
            this.playerProvider = playerProvider
            ensureQualityObserverLocked()
            server?.isRunning == true &&
                activeProfile == desiredProfile &&
                !canBindPort(streamPort)
        }
        if (alreadyHealthy) return

        val portsReady = waitForServerPortsFree(serverPorts, PORT_WAIT_TIMEOUT_MS)
        if (!portsReady) {
            Log.w(TAG, "Snapcast ports still busy after ${PORT_WAIT_TIMEOUT_MS}ms; starting with recovery armed")
        }

        val shouldArmRecovery: Boolean
        synchronized(lock) {
            this.playerProvider = playerProvider
            ensureQualityObserverLocked()
            val targetProfile = resolveCodecProfile()
            val existing = server
            if (existing?.isRunning == true && activeProfile == targetProfile && !canBindPort(streamPort)) {
                return
            }
            if (existing != null) {
                stopServerLocked()
            }

            startServerLocked(targetProfile)
            shouldArmRecovery = !portsReady || canBindPort(streamPort)

            val playerState = runCatching { playerProvider()?.stateWrapper?.state }.getOrNull()
            if (useSnapcastOutput && playerState != null && playerState.isPlaying && !playerState.isPaused) {
                startClientLocked()
            }
        }

        if (shouldArmRecovery) {
            Log.w(TAG, "Arming SnapcastServer port recovery (portsReady=$portsReady)")
            scheduleServerRecovery()
        }
    }

    fun ensureServerRunning() {
        val provider = playerProvider ?: return
        if (server?.isRunning == true && !canBindPort(streamPort)) return
        scope.launch {
            start(provider)
        }
    }

    fun onPlaybackActive(sampleRate: Int = streamSampleRate) {
        activeManager = this
        if (sampleRate > 0 && sampleRate != streamSampleRate) {
            streamSampleRate = sampleRate
            reconfigureServerIfNeeded(resolveCodecProfile(sampleRate = sampleRate))
        }
        synchronized(lock) {
            clientIdleStopJob?.cancel()
            clientIdleStopJob = null

            val srv = server
            val cli = client
            val needClient = useSnapcastOutput
            if (srv?.isRunning == true && !canBindPort(streamPort)) {
                if (needClient && (cli == null || !cli.isRunning)) {
                    startClientLocked()
                }
                return
            }
        }

        synchronized(lock) {
            if (playbackActivationJob?.isActive == true) return
            playbackActivationJob = scope.launch {
                val portsReady = waitForServerPortsFree(serverPorts, PORT_WAIT_TIMEOUT_MS)
                val needsRecovery: Boolean
                synchronized(lock) {
                    if (server == null || server?.isRunning != true || canBindPort(streamPort)) {
                        stopServerLocked()
                        startServerLocked(resolveCodecProfile())
                    }
                    needsRecovery = !portsReady || canBindPort(streamPort)
                    if (useSnapcastOutput && (client == null || client?.isRunning != true)) {
                        startClientLocked()
                    }
                }
                if (needsRecovery) {
                    scheduleServerRecovery()
                }
            }
        }
    }

    private fun startServerLocked(profile: SnapcastCodecProfile = resolveCodecProfile()) {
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
            codec = profile.codec,
            sampleFormat = profile.sampleFormat,
            streamPort = streamPort,
            controlPort = controlPort,
            httpPort = httpPort,
            jniStreams = listOf(
                JniPcmStreamConfig(
                    name = STREAM_NAME,
                    codec = profile.codec,
                    sampleFormat = profile.sampleFormat,
                    chunkMs = profile.chunkMs,
                    ringBufferMs = RING_BUFFER_MS,
                    controlCallback = controlCallback,
                ),
            ),
        ).copy(
            chunkMs = profile.chunkMs,
            bufferMs = SERVER_BUFFER_MS,
            threads = SERVER_IO_THREADS,
        )

        val newServer = SnapcastServer(serverConfig)
        newServer.start()
        server = newServer
        activeServer = newServer
        activeProfile = profile
        _codecProfile.value = profile
        _isRunning.value = true
        startRemoteClientMonitorLocked()
        Log.i(
            TAG,
            "In-process SnapcastServer started (v${SnapcastNative.version()}, threads=$SERVER_IO_THREADS, stream=$STREAM_NAME, codec=${profile.codec}, format=${profile.sampleFormat}, chunkMs=${profile.chunkMs})",
        )
    }

    private fun startRemoteClientMonitorLocked() {
        stopRemoteClientMonitorLocked()
        remoteClientMonitorJob = scope.launch {
            var reqId = 0
            while (isActive) {
                val srvRunning = synchronized(lock) { server?.isRunning == true }
                if (!srvRunning) return@launch

                var sock: Socket? = null
                try {
                    sock = Socket().apply {
                        tcpNoDelay = true
                        connect(InetSocketAddress("127.0.0.1", controlPort), CONTROL_CONNECT_TIMEOUT_MS)
                    }
                    monitorSocket = sock
                    val writer = OutputStreamWriter(sock.getOutputStream(), StandardCharsets.UTF_8)
                    val reader = BufferedReader(InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8))

                    fun requestStatus() {
                        reqId++
                        writer.write("""{"id":$reqId,"jsonrpc":"2.0","method":"Server.GetStatus"}""" + "\n")
                        writer.flush()
                    }

                    requestStatus()
                    while (isActive) {
                        val line = reader.readLine() ?: break
                        if (line.isBlank()) continue
                        val msg = runCatching { JSONObject(line) }.getOrNull() ?: continue
                        val method = msg.optString("method")
                        when (method) {
                            "Client.OnConnect", "Client.OnDisconnect", "Server.OnUpdate" -> {
                                requestStatus()
                            }
                            "" -> {
                                val serverObj = msg.optJSONObject("result")?.optJSONObject("server")
                                if (serverObj != null) {
                                    onRemoteClientCountUpdated(countRemoteConnectedClients(serverObj))
                                }
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Socket closed on server stop/reconfigure or server still binding; retry if still running.
                } finally {
                    if (monitorSocket === sock) {
                        monitorSocket = null
                    }
                    runCatching { sock?.close() }
                }

                if (isActive && synchronized(lock) { server?.isRunning == true }) {
                    delay(CONTROL_RECONNECT_DELAY_MS)
                }
            }
        }
    }

    private fun stopRemoteClientMonitorLocked() {
        remoteClientMonitorJob?.cancel()
        remoteClientMonitorJob = null
        val sock = monitorSocket
        monitorSocket = null
        if (sock != null) {
            runCatching { sock.close() }
        }
    }

    private fun countRemoteConnectedClients(serverObj: JSONObject): Int {
        var count = 0
        val groups = serverObj.optJSONArray("groups") ?: return 0
        for (i in 0 until groups.length()) {
            val group = groups.optJSONObject(i) ?: continue
            val clients = group.optJSONArray("clients") ?: continue
            for (j in 0 until clients.length()) {
                val clientObj = clients.optJSONObject(j) ?: continue
                if (!clientObj.optBoolean("connected", false)) continue
                val ip = clientObj.optJSONObject("host")?.optString("ip").orEmpty()
                if (!isLoopbackIp(ip)) {
                    count++
                }
            }
        }
        return count
    }

    private fun onRemoteClientCountUpdated(count: Int) {
        val prev = _remoteClientCount.value
        _remoteClientCount.value = count
        if (count > 0) {
            synchronized(lock) {
                returnToDirectJob?.cancel()
                returnToDirectJob = null
                val wasUsing = useSnapcastOutput
                useSnapcastOutput = true
                if (!wasUsing || prev != count) {
                    Log.i(TAG, "Remote Snapcast clients connected ($count) -> routing playback through Snapcast")
                }
                val playerState = runCatching { playerProvider?.invoke()?.stateWrapper?.state }.getOrNull()
                if (playerState != null && playerState.isPlaying && !playerState.isPaused) {
                    if (client == null || client?.isRunning != true) {
                        startClientLocked()
                    }
                }
            }
        } else {
            synchronized(lock) {
                if (!useSnapcastOutput) return
                if (returnToDirectJob?.isActive == true) return
                returnToDirectJob = scope.launch {
                    delay(RETURN_TO_DIRECT_DELAY_MS)
                    synchronized(lock) {
                        if (_remoteClientCount.value == 0 && useSnapcastOutput) {
                            useSnapcastOutput = false
                            stopClientLocked()
                            Log.i(TAG, "0 remote Snapcast clients -> bypassing Snapcast directly to AndroidSinkOutput")
                        }
                    }
                }
            }
        }
    }

    private fun startClientLocked() {
        if (client?.isRunning == true) return
        stopClientLocked()

        val clientConfig = SnapcastAndroid.createClientConfig(
            context = context,
            uri = "tcp://127.0.0.1:$streamPort",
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
                    if (state == ClientState.DISCONNECTED &&
                        message.contains("Connection refused", ignoreCase = true) &&
                        server != null
                    ) {
                        scheduleServerRecovery()
                    }
                }

                override fun onSyncStats(stats: SyncStats) {
                    if (_syncStats.subscriptionCount.value > 0) {
                        _syncStats.value = stats
                    }
                }
            },
        )
        newClient.start()
        client = newClient
        Log.i(TAG, "In-process SnapcastClient started (player=${clientConfig.playerName}, uri=${clientConfig.uri})")
    }

    private fun stopClientLocked() {
        val existing = client ?: return
        client = null
        runCatching { existing.stop() }.onFailure { Log.w(TAG, "Error stopping SnapcastClient", it) }
        _clientState.value = ClientState.DISCONNECTED
        _syncStats.value = null
    }

    private fun stopServerLocked() {
        stopRemoteClientMonitorLocked()
        returnToDirectJob?.cancel()
        returnToDirectJob = null
        useSnapcastOutput = false
        _remoteClientCount.value = 0
        controlStreamId = null
        activeServer = null
        val existing = server
        server = null
        if (existing != null) {
            runCatching { existing.stop() }.onFailure { Log.w(TAG, "Error stopping SnapcastServer", it) }
        }
        _isRunning.value = false
    }

    private fun scheduleClientIdleStop() {
        synchronized(lock) {
            clientIdleStopJob?.cancel()
            if (client == null) return
            clientIdleStopJob = scope.launch {
                delay(CLIENT_IDLE_STOP_DELAY_MS)
                val playerState = runCatching { playerProvider?.invoke()?.stateWrapper?.state }.getOrNull()
                if (playerState != null && playerState.isPlaying && !playerState.isPaused) {
                    return@launch
                }
                synchronized(lock) {
                    if (client != null) {
                        stopClientLocked()
                        Log.i(TAG, "In-process SnapcastClient stopped (playback idle)")
                    }
                }
            }
        }
    }

    private fun scheduleServerRecovery() {
        synchronized(lock) {
            if (serverRecoveryJob?.isActive == true) return
            serverRecoveryJob = scope.launch {
                var attempt = 0
                while (isActive && attempt < SERVER_RECOVERY_MAX_ATTEMPTS) {
                    attempt++
                    val hasServer = synchronized(lock) { server != null }
                    if (!hasServer) return@launch

                    if (canBindPort(streamPort)) {
                        val restarted = synchronized(lock) {
                            if (server == null) return@synchronized false
                            if (!canBindPort(streamPort)) return@synchronized false
                            Log.w(TAG, "SnapcastServer stream port $streamPort unbound; restarting server (attempt $attempt)")
                            stopServerLocked()
                            startServerLocked()
                            true
                        }
                        if (restarted && !canBindPort(streamPort)) {
                            Log.i(TAG, "SnapcastServer recovered and bound stream port $streamPort")
                            return@launch
                        }
                    }
                    delay(SERVER_RECOVERY_INTERVAL_MS)
                }
            }
        }
    }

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

    fun stopRuntime() {
        synchronized(lock) {
            clientIdleStopJob?.cancel()
            clientIdleStopJob = null
            serverRecoveryJob?.cancel()
            serverRecoveryJob = null
            playbackActivationJob?.cancel()
            playbackActivationJob = null
            codecReconfigureJob?.cancel()
            codecReconfigureJob = null
            pendingProfile = null

            stopClientLocked()
            stopServerLocked()
            Log.i(TAG, "In-process SnapcastServer and SnapcastClient suspended (service destroyed)")
        }
    }

    fun stop() {
        synchronized(lock) {
            clientIdleStopJob?.cancel()
            clientIdleStopJob = null
            serverRecoveryJob?.cancel()
            serverRecoveryJob = null
            playbackActivationJob?.cancel()
            playbackActivationJob = null
            codecReconfigureJob?.cancel()
            codecReconfigureJob = null
            pendingProfile = null
            qualityObserverJob?.cancel()
            qualityObserverJob = null

            detachPlayerLocked()
            stopClientLocked()
            stopServerLocked()
            playerProvider = null
            if (activeManager === this) {
                activeManager = null
            }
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
                    else -> return replyError(ERROR_INVALID_PARAMS, "Unsupported property")
                }
                reply("ok")
                pushProperties()
            }

            else -> replyError(ERROR_METHOD_NOT_FOUND, "Method not found")
        }
    }

    private fun pushProperties() {
        val srv = server ?: return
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
        const val LIBRESPOT_SAMPLE_FORMAT = SnapcastCodecProfile.DEFAULT_SAMPLE_FORMAT
        const val DEFAULT_CODEC = SnapcastCodecProfile.FLAC_CODEC
        const val DEFAULT_STREAM_PORT = 1704
        const val DEFAULT_CONTROL_PORT = 1705
        const val DEFAULT_HTTP_PORT = 1780
        const val RING_BUFFER_MS = 160
        const val SERVER_BUFFER_MS = 500

        private const val ERROR_METHOD_NOT_FOUND = -32601
        private const val ERROR_INVALID_PARAMS = -32602
        private const val ERROR_INTERNAL = -32603

        private const val PORT_WAIT_TIMEOUT_MS = 3_000L
        private const val PORT_WAIT_POLL_MS = 150L
        private const val CLIENT_IDLE_STOP_DELAY_MS = 10_000L
        private const val RETURN_TO_DIRECT_DELAY_MS = 2_000L
        private const val CONTROL_CONNECT_TIMEOUT_MS = 2_000
        private const val CONTROL_RECONNECT_DELAY_MS = 1_000L
        private const val SERVER_RECOVERY_INTERVAL_MS = 1_000L
        private const val SERVER_RECOVERY_MAX_ATTEMPTS = 30
        private const val SERVER_IO_THREADS = 1

        @Volatile
        private var activeServer: SnapcastServer? = null

        @Volatile
        private var activeManager: SnapcastManager? = null

        fun shouldUseSnapcastOutput(): Boolean = activeManager?.useSnapcastOutput == true

        fun onAudioOutputStarted(sampleRate: Int = SnapcastCodecProfile.DEFAULT_SAMPLE_RATE) {
            activeManager?.onPlaybackActive(sampleRate)
        }

        fun writePcmDirect(buffer: ByteBuffer, offset: Int, length: Int): Int {
            val srv = activeServer ?: return -1
            if (!srv.isRunning) return -1
            return srv.writePcm(STREAM_NAME, buffer, offset, length)
        }

        internal fun isLoopbackIp(rawIp: String): Boolean {
            val ip = rawIp.trim().removePrefix("[").removeSuffix("]")
            if (ip.isEmpty()) return true
            return ip == "127.0.0.1" ||
                ip == "::1" ||
                ip.equals("::ffff:127.0.0.1", ignoreCase = true) ||
                ip.equals("localhost", ignoreCase = true) ||
                ip.startsWith("127.") ||
                ip.startsWith("::ffff:127.", ignoreCase = true)
        }

        private fun canBindPort(port: Int): Boolean {
            return try {
                ServerSocket().use { socket ->
                    socket.reuseAddress = true
                    socket.bind(InetSocketAddress(port))
                }
                true
            } catch (_: Exception) {
                false
            }
        }

        private fun areServerPortsFree(ports: IntArray): Boolean = ports.all(::canBindPort)

        private fun waitForServerPortsFree(ports: IntArray, timeoutMs: Long): Boolean {
            val deadline = System.nanoTime() + timeoutMs * 1_000_000L
            while (true) {
                if (areServerPortsFree(ports)) return true
                if (System.nanoTime() >= deadline) return false
                try {
                    Thread.sleep(PORT_WAIT_POLL_MS)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return areServerPortsFree(ports)
                }
            }
        }
    }
}
