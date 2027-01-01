package bruhcollective.itaysonlab.jetispot.core

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import bruhcollective.itaysonlab.jetispot.proto.AudioQuality
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import tech.capullo.lib_snapcast_android.ClientConfig
import tech.capullo.lib_snapcast_android.ClientState
import tech.capullo.lib_snapcast_android.JniPcmStreamConfig
import tech.capullo.lib_snapcast_android.LogLevel
import tech.capullo.lib_snapcast_android.SnapcastAndroid
import tech.capullo.lib_snapcast_android.SnapcastClient
import tech.capullo.lib_snapcast_android.SnapcastClientListener
import tech.capullo.lib_snapcast_android.SnapcastNative
import tech.capullo.lib_snapcast_android.SnapcastServer
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class SnapcastCodecMatchingTest {

    companion object {
        private const val TAG = "SnapcastMatchTest"
        private const val MSG_CODEC_HEADER = 1
        private const val MSG_WIRE_CHUNK = 2
        private const val MSG_HELLO = 5
        private val nextPortBase = AtomicInteger(17_700)
    }

    private fun sinePcm(sampleRate: Int, seconds: Int): ByteBuffer {
        val frames = sampleRate * seconds
        val buf = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            val t = i.toDouble() / sampleRate
            val s = (0.35 * sin(2 * PI * 440.0 * t) + 0.2 * sin(2 * PI * 660.0 * t)) * 32767.0
            val v = s.toInt().toShort()
            buf.putShort(v)
            buf.putShort(v)
        }
        buf.flip()
        return buf
    }

    private data class TapResult(
        val codec: String,
        val wireKbps: Double,
        val chunksPerSec: Double,
        val totalChunks: Long,
    )

    private fun probeStream(port: Int, feed: () -> Unit): TapResult {
        val running = AtomicBoolean(true)
        val gotHeader = CountDownLatch(1)
        val codec = AtomicReference("")
        val wireBytes = AtomicLong(0)
        val chunks = AtomicLong(0)
        var sock: Socket? = null

        val thread = Thread({
            val deadline = System.currentTimeMillis() + 3_000L
            while (running.get() && sock == null && System.currentTimeMillis() < deadline) {
                try {
                    sock = Socket("127.0.0.1", port).apply {
                        tcpNoDelay = true
                        soTimeout = 500
                    }
                } catch (_: Exception) {
                    Thread.sleep(25)
                }
            }
            val s = sock ?: return@Thread
            try {
                val hello = """{"Arch":"arm64","ClientName":"Probe","HostName":"test","ID":"probe-$port","Instance":1,"MAC":"00:11:22:33:44:99","OS":"Android","SnapStreamProtocolVersion":2,"Version":"0.37.0"}""".toByteArray()
                val pkt = ByteBuffer.allocate(26 + 4 + hello.size).order(ByteOrder.LITTLE_ENDIAN)
                pkt.putShort(MSG_HELLO.toShort()); pkt.putShort(1); pkt.putShort(0)
                pkt.putInt(0); pkt.putInt(0); pkt.putInt(0); pkt.putInt(0)
                pkt.putInt(4 + hello.size); pkt.putInt(hello.size); pkt.put(hello)
                s.getOutputStream().write(pkt.array())
                s.getOutputStream().flush()

                val input = DataInputStream(BufferedInputStream(s.getInputStream(), 32 * 1024))
                val hdr = ByteArray(26)
                val hdrBuf = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
                var body = ByteArray(64 * 1024)
                while (running.get()) {
                    try {
                        input.readFully(hdr)
                    } catch (_: java.net.SocketTimeoutException) {
                        continue
                    } catch (_: EOFException) {
                        break
                    }
                    hdrBuf.position(0)
                    val type = hdrBuf.short.toInt() and 0xFFFF
                    hdrBuf.position(22)
                    val sz = hdrBuf.int
                    if (sz < 0 || sz > 2_000_000) break
                    if (body.size < sz) body = ByteArray(sz)
                    if (sz > 0) input.readFully(body, 0, sz)
                    if (type == MSG_CODEC_HEADER && sz >= 4) {
                        val clen = ByteBuffer.wrap(body, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
                        if (clen in 1..32 && 4 + clen <= sz) {
                            codec.set(String(body, 4, clen))
                        }
                        gotHeader.countDown()
                    } else if (type == MSG_WIRE_CHUNK) {
                        wireBytes.addAndGet(26L + sz)
                        chunks.incrementAndGet()
                    }
                }
            } catch (_: Exception) {
            }
        }, "probe-$port").apply { start() }

        assertTrue("Probe did not receive CodecHeader on port $port", gotHeader.await(3, TimeUnit.SECONDS))
        val t0 = System.nanoTime()
        feed()
        val elapsedSec = (System.nanoTime() - t0) / 1e9
        running.set(false)
        runCatching { sock?.close() }
        runCatching { thread.join(1_000) }

        return TapResult(
            codec = codec.get(),
            wireKbps = (wireBytes.get() * 8.0) / (elapsedSec * 1000.0),
            chunksPerSec = chunks.get() / elapsedSec,
            totalChunks = chunks.get(),
        )
    }

    @Test
    fun verifyCodecProfileMappingAndFallbacks() {
        val supported = listOf("pcm", "null", "flac", "opus")
        assertEquals(
            SnapcastCodecProfile(SnapcastCodecProfile.OPUS_LOW_CODEC, 40, "44100:16:2"),
            SnapcastCodecProfile.forQuality(AudioQuality.LOW, 44_100, supported),
        )
        assertEquals(
            SnapcastCodecProfile(SnapcastCodecProfile.OPUS_NORMAL_CODEC, 40, "44100:16:2"),
            SnapcastCodecProfile.forQuality(AudioQuality.NORMAL, 44_100, supported),
        )
        assertEquals(
            SnapcastCodecProfile(SnapcastCodecProfile.OPUS_HIGH_CODEC, 40, "44100:16:2"),
            SnapcastCodecProfile.forQuality(AudioQuality.HIGH, 44_100, supported),
        )
        assertEquals(
            SnapcastCodecProfile(SnapcastCodecProfile.OPUS_VERY_HIGH_CODEC, 40, "44100:16:2"),
            SnapcastCodecProfile.forQuality(AudioQuality.VERY_HIGH, 44_100, supported),
        )
        assertEquals(
            SnapcastCodecProfile(SnapcastCodecProfile.FLAC_CODEC, 20, "44100:16:2"),
            SnapcastCodecProfile.forQuality(AudioQuality.FLAC, 44_100, supported),
        )
        assertEquals(
            SnapcastCodecProfile(SnapcastCodecProfile.FLAC_CODEC, 20, "48000:16:2"),
            SnapcastCodecProfile.forQuality(AudioQuality.FLAC, 48_000, supported),
        )
        // Fallback when opus is absent
        assertEquals(
            SnapcastCodecProfile(SnapcastCodecProfile.FLAC_CODEC, 20, "44100:16:2"),
            SnapcastCodecProfile.forQuality(AudioQuality.HIGH, 44_100, listOf("pcm", "flac")),
        )

        // Loopback IP detection for automatic AndroidSinkOutput local bypass
        assertTrue(SnapcastManager.isLoopbackIp("127.0.0.1"))
        assertTrue(SnapcastManager.isLoopbackIp("::1"))
        assertTrue(SnapcastManager.isLoopbackIp("::ffff:127.0.0.1"))
        assertTrue(SnapcastManager.isLoopbackIp("localhost"))
        assertTrue(SnapcastManager.isLoopbackIp(""))
        assertEquals(false, SnapcastManager.isLoopbackIp("192.168.1.42"))
        assertEquals(false, SnapcastManager.isLoopbackIp("10.0.0.15"))
        assertEquals(false, SnapcastManager.isLoopbackIp("::ffff:192.168.1.42"))
    }

    @Test
    fun verifyAllMatchedProfilesStreamOnHardware() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        SnapcastNative.configureLogging(LogLevel.WARNING, TAG)
        val supported = SnapcastNative.supportedServerCodecs()
        assertTrue("Server must support opus: $supported", supported.contains("opus"))
        assertTrue("Server must support flac: $supported", supported.contains("flac"))

        val pcm44 = sinePcm(44_100, 3)
        val clientFmt = SnapcastAndroid.recommendedSampleFormat(context).ifEmpty { "48000:16:*" }

        val qualities = listOf(
            AudioQuality.LOW,
            AudioQuality.NORMAL,
            AudioQuality.HIGH,
            AudioQuality.VERY_HIGH,
            AudioQuality.FLAC,
        )

        for (quality in qualities) {
            val profile = SnapcastCodecProfile.forQuality(quality, 44_100, supported)
            val port = nextPortBase.getAndAdd(4)
            val dir = File(context.cacheDir, "match_$port").apply { mkdirs() }
            val srv = SnapcastServer(
                SnapcastAndroid.createServerConfig(
                    context = context,
                    codec = profile.codec,
                    sampleFormat = profile.sampleFormat,
                    streamPort = port,
                    controlPort = port + 1,
                    httpPort = port + 2,
                    jniStreams = listOf(
                        JniPcmStreamConfig(
                            name = "RadioCapullo",
                            codec = profile.codec,
                            sampleFormat = profile.sampleFormat,
                            chunkMs = profile.chunkMs,
                            ringBufferMs = SnapcastManager.RING_BUFFER_MS,
                        ),
                    ),
                ).copy(
                    dataDir = dir.absolutePath,
                    chunkMs = profile.chunkMs,
                    bufferMs = SnapcastManager.SERVER_BUFFER_MS,
                    httpEnabled = false,
                    tcpControlEnabled = false,
                ),
            )
            srv.start()

            val cliReady = CountDownLatch(1)
            val cli = SnapcastClient(
                config = ClientConfig(
                    uri = "tcp://127.0.0.1:$port",
                    hostId = "match-cli-$port",
                    playerName = "file",
                    playerParameter = "filename=/dev/null",
                    sampleFormat = clientFmt,
                ),
                listener = object : SnapcastClientListener {
                    override fun onStateChanged(state: ClientState, message: String) {
                        if (state == ClientState.CONNECTED || state == ClientState.PLAYING) {
                            cliReady.countDown()
                        }
                    }
                },
            )
            cli.start()

            try {
                assertTrue("Client failed to connect for $quality", cliReady.await(3, TimeUnit.SECONDS))
                val res = probeStream(port) {
                    val stepBytes = 882 * 4 // 20ms @ 44.1k
                    var pos = 0
                    val startNs = System.nanoTime()
                    for (tick in 0 until 100) { // 2.0s real-time
                        val targetNs = startNs + (tick + 1) * 20_000_000L
                        var rem = stepBytes
                        while (rem > 0) {
                            val avail = minOf(rem, pcm44.capacity() - pos)
                            val w = srv.writePcm("RadioCapullo", pcm44, pos, avail)
                            if (w > 0) {
                                pos = (pos + w) % pcm44.capacity()
                                rem -= w
                            } else if (w == 0) {
                                Thread.sleep(2)
                            } else {
                                break
                            }
                        }
                        val sleepNs = targetNs - System.nanoTime()
                        if (sleepNs > 500_000L) {
                            Thread.sleep(sleepNs / 1_000_000L, (sleepNs % 1_000_000L).toInt())
                        }
                    }
                }
                Log.i(
                    TAG,
                    String.format(
                        Locale.US,
                        "PROFILE | %-9s | codec=%-30s | hdr=%-4s | wire=%6.1f kbps | ch/s=%5.1f | chunks=%d",
                        quality.name,
                        profile.codec,
                        res.codec,
                        res.wireKbps,
                        res.chunksPerSec,
                        res.totalChunks,
                    ),
                )
                assertEquals("Wire codec header mismatch for $quality", profile.codecName, res.codec)
                if (quality == AudioQuality.FLAC) {
                    assertTrue("Expected ~32-44 chunks/s for flac:2, got ${res.chunksPerSec}", res.chunksPerSec in 30.0..46.0)
                } else {
                    assertTrue("Expected ~20-28 chunks/s for 40ms Opus, got ${res.chunksPerSec}", res.chunksPerSec in 18.0..30.0)
                }
            } finally {
                runCatching { cli.stop() }
                runCatching { srv.stop() }
                runCatching { dir.deleteRecursively() }
                Thread.sleep(150)
            }
        }
    }

    @Test
    fun verifySnapcastManagerLiveReconfigureOnQualityChange() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefsFile = File(context.cacheDir, "snapcast_match_test_${System.nanoTime()}.pb")
        val portBase = nextPortBase.getAndAdd(4)
        val cfg = SpConfigurationManager(prefsFile)
        val manager = SnapcastManager(
            context = context,
            configurationManager = cfg,
            streamPort = portBase,
            controlPort = portBase + 1,
            httpPort = portBase + 2,
        )

        try {
            runBlocking {
                cfg.dataStore.updateData {
                    it.toBuilder().setPlayerConfig(
                        it.playerConfig.toBuilder().setPreferredQuality(AudioQuality.HIGH),
                    ).build()
                }
            }
            manager.start { null }
            assertTrue("SnapcastManager should be running", manager.isRunning.value)
            assertEquals(SnapcastCodecProfile.OPUS_HIGH_CODEC, manager.codecProfile.value.codec)
            assertEquals(40, manager.codecProfile.value.chunkMs)

            // Verify actual wire CodecHeader on the isolated stream port is opus
            assertEquals("opus", probeStream(portBase) { Thread.sleep(100) }.codec)

            // Switch to FLAC lossless live and verify fast hot-reconfigure
            val t0 = System.nanoTime()
            runBlocking {
                cfg.dataStore.updateData {
                    it.toBuilder().setPlayerConfig(
                        it.playerConfig.toBuilder().setPreferredQuality(AudioQuality.FLAC),
                    ).build()
                }
            }
            val deadline = System.currentTimeMillis() + 5_000L
            while (manager.codecProfile.value.codec != SnapcastCodecProfile.FLAC_CODEC &&
                System.currentTimeMillis() < deadline
            ) {
                Thread.sleep(20)
            }
            val switchToFlacMs = (System.nanoTime() - t0) / 1e6
            assertEquals(SnapcastCodecProfile.FLAC_CODEC, manager.codecProfile.value.codec)
            assertEquals(20, manager.codecProfile.value.chunkMs)
            assertTrue("SnapcastManager should remain running after FLAC switch", manager.isRunning.value)
            assertEquals("flac", probeStream(portBase) { Thread.sleep(100) }.codec)

            // Switch to VERY_HIGH live
            val t1 = System.nanoTime()
            runBlocking {
                cfg.dataStore.updateData {
                    it.toBuilder().setPlayerConfig(
                        it.playerConfig.toBuilder().setPreferredQuality(AudioQuality.VERY_HIGH),
                    ).build()
                }
            }
            val deadline2 = System.currentTimeMillis() + 5_000L
            while (manager.codecProfile.value.codec != SnapcastCodecProfile.OPUS_VERY_HIGH_CODEC &&
                System.currentTimeMillis() < deadline2
            ) {
                Thread.sleep(20)
            }
            val switchToOpusMs = (System.nanoTime() - t1) / 1e6
            assertEquals(SnapcastCodecProfile.OPUS_VERY_HIGH_CODEC, manager.codecProfile.value.codec)
            assertEquals(40, manager.codecProfile.value.chunkMs)
            assertEquals("opus", probeStream(portBase) { Thread.sleep(100) }.codec)

            // Rapid A -> B -> A toggle stress: must converge cleanly back to VERY_HIGH without stale jobs
            runBlocking {
                for (q in listOf(AudioQuality.LOW, AudioQuality.FLAC, AudioQuality.NORMAL, AudioQuality.VERY_HIGH)) {
                    cfg.dataStore.updateData {
                        it.toBuilder().setPlayerConfig(
                            it.playerConfig.toBuilder().setPreferredQuality(q),
                        ).build()
                    }
                }
            }
            Thread.sleep(600)
            val deadline3 = System.currentTimeMillis() + 5_000L
            while (manager.codecProfile.value.codec != SnapcastCodecProfile.OPUS_VERY_HIGH_CODEC &&
                System.currentTimeMillis() < deadline3
            ) {
                Thread.sleep(20)
            }
            assertEquals(SnapcastCodecProfile.OPUS_VERY_HIGH_CODEC, manager.codecProfile.value.codec)
            assertTrue("SnapcastManager should remain running after rapid toggles", manager.isRunning.value)
            assertEquals("opus", probeStream(portBase) { Thread.sleep(100) }.codec)

            Log.i(
                TAG,
                String.format(
                    Locale.US,
                    "LIVE_SWITCH | HIGH->FLAC=%.1fms | FLAC->VERY_HIGH=%.1fms",
                    switchToFlacMs,
                    switchToOpusMs,
                ),
            )
        } finally {
            manager.stop()
            runCatching { prefsFile.delete() }
        }
    }
}
