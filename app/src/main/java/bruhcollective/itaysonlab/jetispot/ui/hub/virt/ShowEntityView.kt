package bruhcollective.itaysonlab.jetispot.ui.hub.virt

import bruhcollective.itaysonlab.jetispot.core.SpMetadataRequester
import bruhcollective.itaysonlab.jetispot.core.SpSessionManager
import bruhcollective.itaysonlab.jetispot.core.episodes
import bruhcollective.itaysonlab.jetispot.core.objs.hub.HubComponent
import bruhcollective.itaysonlab.jetispot.core.objs.hub.HubEvent
import bruhcollective.itaysonlab.jetispot.core.objs.hub.HubEvents
import bruhcollective.itaysonlab.jetispot.core.objs.hub.HubItem
import bruhcollective.itaysonlab.jetispot.core.objs.hub.HubResponse
import bruhcollective.itaysonlab.jetispot.core.objs.player.PfcContextData
import bruhcollective.itaysonlab.jetispot.core.objs.player.PfcContextMetadata
import bruhcollective.itaysonlab.jetispot.core.objs.player.PfcOptSkipTo
import bruhcollective.itaysonlab.jetispot.core.objs.player.PfcOptions
import bruhcollective.itaysonlab.jetispot.core.objs.player.PlayFromContextData
import bruhcollective.itaysonlab.jetispot.core.objs.player.PlayFromContextPlayerData
import com.spotify.extendedmetadata.ExtensionKindOuterClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import xyz.gianlu.librespot.common.Utils
import xyz.gianlu.librespot.metadata.EpisodeId
import xyz.gianlu.librespot.player.PagesLoader

object ShowEntityView {
  private const val MAX_EPISODES = 50

  suspend fun create(
    spSessionManager: SpSessionManager,
    metadataRequester: SpMetadataRequester,
    id: String
  ): HubResponse {
    val spId = "spotify:show:$id"

    val showMetadata = metadataRequester.request {
      add(
        spId to listOf(
          ExtensionKindOuterClass.ExtensionKind.SHOW_V4,
          ExtensionKindOuterClass.ExtensionKind.PODCAST_TOPICS,
          ExtensionKindOuterClass.ExtensionKind.PODCAST_RATING,
        )
      )
    }

    val show = showMetadata.shows[spId]!!
    val topics = showMetadata.podcastTopics[spId]
    val ratings = showMetadata.podcastRatings[spId]

    // Spotify's SHOW_V4 response often omits episodeList; fall back to resolving the show context pages.
    val episodeUris: List<String> = show.episodeList
      .map { EpisodeId.fromHex(Utils.bytesToHex(it.gid)).toSpotifyUri() }
      .ifEmpty {
        withContext(Dispatchers.IO) {
          runCatching {
            val loader = PagesLoader.from(spSessionManager.session, spId)
            if (loader.nextPage()) {
              loader.currentPage()
                .mapNotNull { track ->
                  track.uri.takeIf { it.startsWith("spotify:episode:") }
                    ?: track.gid.takeIf { !it.isEmpty }
                      ?.let { EpisodeId.fromHex(Utils.bytesToHex(it)).toSpotifyUri() }
                }
                .take(MAX_EPISODES)
            } else {
              emptyList()
            }
          }.getOrDefault(emptyList())
        }
      }

    val episodeMetadata = if (episodeUris.isNotEmpty()) {
      metadataRequester.request { episodes(episodeUris) }
    } else {
      null
    }

    return HubResponse(
      title = show.name,
      header = HubItem(
        component = HubComponent.ShowHeader,
        custom = mapOf("show" to show)
      ),
      body = buildList {
        if (topics != null && ratings != null) {
          add(
            HubItem(
              component = HubComponent.PodcastTopics,
              custom = mapOf("topics" to topics, "ratings" to ratings)
            )
          )
        }

        addAll(
          episodeUris.mapNotNull { sid ->
            val episode = episodeMetadata?.episodes?.get(sid) ?: return@mapNotNull null

            HubItem(
              component = HubComponent.EpisodeListItem,
              events = HubEvents(
                click = HubEvent.PlayFromContext(
                  data = PlayFromContextData(
                    uri = sid,
                    player = PlayFromContextPlayerData(
                      context = PfcContextData(
                        url = "context://$spId",
                        uri = spId,
                        metadata = PfcContextMetadata(context_description = show.name),
                      ),
                      options = PfcOptions(
                        skip_to = PfcOptSkipTo(track_uri = sid),
                      ),
                    ),
                  )
                )
              ),
              custom = mapOf("episode" to episode, "episodeUri" to sid)
            )
          }
        )
      }
    )
  }
}