package bruhcollective.itaysonlab.jetispot.core.lyrics

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.spotify.lyrics.v2.lyrics.proto.LyricsResponse
import com.spotify.lyrics.v2.lyrics.proto.LyricsResponse.LyricsLine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import xyz.gianlu.librespot.common.Base62
import javax.inject.Inject

class SpLyricsController @Inject constructor(
    private val requester: SpLyricsRequester
): CoroutineScope by MainScope() {
    private val base62 = Base62.createInstanceWithInvertedCharacterSet()
    private var _songJob: Job? = null
    private var lastPositionMs: Long = 0L

    var currentSongLine by mutableStateOf("")
        private set

    var currentSongLineIndex by mutableIntStateOf(-1)
        private set

    var currentLyricsLines by mutableStateOf<List<LyricsLine>>(emptyList())
        private set

    var currentLyricsSynced by mutableStateOf(false)
        private set

    var currentLyricsState by mutableStateOf(LyricsState.Loading)
        private set

    fun setSong(track: com.spotify.metadata.Metadata.Track, initialPositionMs: Long = lastPositionMs) {
        _songJob?.cancel()
        lastPositionMs = initialPositionMs
        _songJob = launch {
            currentSongLineIndex = -1
            currentSongLine = ""
            currentLyricsLines = emptyList()
            currentLyricsSynced = false

            if (track.hasLyrics) {
                currentLyricsState = LyricsState.Loading

                val response = try {
                    requester.request(
                        base62.encode(track.gid.toByteArray(), 22).decodeToString()
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("SpLyricsController", "Failed to load lyrics", e)
                    null
                }

                val lines = if (response != null && response.hasLyrics()) {
                    response.lyrics.linesList.orEmpty()
                } else {
                    emptyList()
                }

                if (lines.none { it.words.isNotBlank() }) {
                    currentLyricsLines = emptyList()
                    currentLyricsSynced = false
                    currentLyricsState = LyricsState.Unavailable
                } else {
                    currentLyricsLines = lines
                    currentLyricsSynced = response!!.lyrics.syncType != LyricsResponse.SyncType.UNSYNCED &&
                        lines.any { it.startTimeMs > 0L }
                    currentLyricsState = LyricsState.Ready
                    setProgress(lastPositionMs)
                }
            } else {
                currentLyricsState = LyricsState.Unavailable
            }
        }
    }

    fun setProgress(pos: Long) {
        lastPositionMs = pos

        if (currentLyricsState != LyricsState.Ready) {
            currentSongLineIndex = -1
            currentSongLine = ""
            return
        }

        val lines = currentLyricsLines
        if (lines.isEmpty()) {
            currentSongLineIndex = -1
            currentSongLine = "\uD83C\uDFB5"
            return
        }

        if (!currentLyricsSynced) {
            currentSongLineIndex = -1
            currentSongLine = lines.firstOrNull { it.words.isNotBlank() }?.words ?: "\uD83C\uDFB5"
            return
        }

        val lyricIndex = lines.indexOfLast { it.startTimeMs <= pos }
        currentSongLineIndex = lyricIndex
        val words = if (lyricIndex == -1) "" else lines[lyricIndex].words
        currentSongLine = words.ifBlank { "\uD83C\uDFB5" }
    }

    enum class LyricsState {
        Loading,
        Unavailable,
        Ready
    }
}