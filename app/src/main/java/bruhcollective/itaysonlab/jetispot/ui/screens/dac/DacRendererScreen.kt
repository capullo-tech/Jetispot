package bruhcollective.itaysonlab.jetispot.ui.screens.dac

import android.util.Log
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import bruhcollective.itaysonlab.jetispot.core.SpPlayerServiceManager
import bruhcollective.itaysonlab.jetispot.core.api.SpInternalApi
import bruhcollective.itaysonlab.jetispot.core.collection.db.LocalCollectionDao
import bruhcollective.itaysonlab.jetispot.core.util.toApplicationPlayCommand
import bruhcollective.itaysonlab.jetispot.proto.ErrorComponent
import bruhcollective.itaysonlab.jetispot.ui.dac.DacCarouselCardUi
import bruhcollective.itaysonlab.jetispot.ui.dac.DacDelegate
import bruhcollective.itaysonlab.jetispot.ui.dac.DacFacetUi
import bruhcollective.itaysonlab.jetispot.ui.dac.DacRenderUi
import bruhcollective.itaysonlab.jetispot.ui.dac.DacShortcutUi
import bruhcollective.itaysonlab.jetispot.ui.dac.DacToolbarActionUi
import bruhcollective.itaysonlab.jetispot.ui.dac.DacToolbarUi
import bruhcollective.itaysonlab.jetispot.ui.dac.DacUiItem
import bruhcollective.itaysonlab.jetispot.ui.dac.LocalDacDelegate
import bruhcollective.itaysonlab.jetispot.ui.dac.components_home.DacToolbarBinder
import bruhcollective.itaysonlab.jetispot.ui.dac.components_home.FilterBarBinder
import bruhcollective.itaysonlab.jetispot.ui.ext.dynamicUnpack
import bruhcollective.itaysonlab.jetispot.ui.monet.ColorToScheme
import bruhcollective.itaysonlab.jetispot.ui.navigation.LocalNavigationController
import bruhcollective.itaysonlab.jetispot.ui.shared.PagingErrorPage
import bruhcollective.itaysonlab.jetispot.ui.shared.PagingLoadingPage
import com.google.protobuf.Any
import com.google.protobuf.MessageLite
import com.spotify.dac.api.components.VerticalListComponent
import com.spotify.dac.api.v1.proto.DacResponse
import com.spotify.dac.player.v1.proto.PlayCommand
import com.spotify.home.dac.component.experimental.v1.proto.FilterComponent
import com.spotify.home.dac.component.heading.v1.proto.RecsplanationHeadingSingleTextComponent
import com.spotify.home.dac.component.v1.proto.AlbumCardActionsMediumComponent
import com.spotify.home.dac.component.v1.proto.AlbumCardActionsSmallComponent
import com.spotify.home.dac.component.v1.proto.AlbumCardMediumComponent
import com.spotify.home.dac.component.v1.proto.AlbumCardShortcutComponent
import com.spotify.home.dac.component.v1.proto.ArtistCardActionsMediumComponent
import com.spotify.home.dac.component.v1.proto.ArtistCardActionsSmallComponent
import com.spotify.home.dac.component.v1.proto.ArtistCardMediumComponent
import com.spotify.home.dac.component.v1.proto.ArtistCardShortcutComponent
import com.spotify.home.dac.component.v1.proto.EpisodeCardMediumComponent
import com.spotify.home.dac.component.v1.proto.EpisodeCardShortcutComponent
import com.spotify.home.dac.component.v1.proto.HomePageComponent
import com.spotify.home.dac.component.v1.proto.PlaylistCardActionsMediumComponent
import com.spotify.home.dac.component.v1.proto.PlaylistCardActionsSmallComponent
import com.spotify.home.dac.component.v1.proto.PlaylistCardMediumComponent
import com.spotify.home.dac.component.v1.proto.PlaylistCardShortcutComponent
import com.spotify.home.dac.component.v1.proto.PromoCardHomeComponent
import com.spotify.home.dac.component.v1.proto.RecentlyPlayedSectionComponent
import com.spotify.home.dac.component.v1.proto.RecsplanationHeadingComponent
import com.spotify.home.dac.component.v1.proto.SectionComponent
import com.spotify.home.dac.component.v1.proto.SectionHeaderComponent
import com.spotify.home.dac.component.v1.proto.ShortcutsSectionComponent
import com.spotify.home.dac.component.v1.proto.ShowCardMediumComponent
import com.spotify.home.dac.component.v1.proto.ShowCardShortcutComponent
import com.spotify.home.dac.component.v1.proto.SnappyGridSectionComponent
import com.spotify.home.dac.component.v1.proto.ToolbarComponent
import com.spotify.home.dac.component.v1.proto.ToolbarItemFeedComponent
import com.spotify.home.dac.component.v1.proto.ToolbarItemListeningHistoryComponent
import com.spotify.home.dac.component.v1.proto.ToolbarItemSettingsComponent
import com.spotify.home.dac.component.v2.proto.ToolbarComponentV2
import com.squareup.moshi.Moshi
import com.tencent.mmkv.MMKV
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun DacRendererScreen(
  title: String,
  fullscreen: Boolean = false,
  loader: suspend SpInternalApi.(String) -> DacResponse,
  cacheKey: String? = null,
  viewModel: DacViewModel = hiltViewModel()
) {
  val navController = LocalNavigationController.current
  val lifecycleOwner = LocalLifecycleOwner.current

  val scrollBehavior = if (!fullscreen) TopAppBarDefaults.exitUntilCollapsedScrollBehavior() else null
  val scope = rememberCoroutineScope()
  val listState = rememberLazyListState()

  LaunchedEffect(Unit) {
    viewModel.load(loader, cacheKey)
  }

  if (fullscreen) {
    ReportDrawnWhen { viewModel.state is DacViewModel.State.Loaded }
  }

  when (val currentState = viewModel.state) {
    is DacViewModel.State.Loaded -> {
      CompositionLocalProvider(LocalDacDelegate provides viewModel) {
        Scaffold(topBar = {
          if (fullscreen) {
            currentState.toolbar?.let { toolbar ->
              DacToolbarBinder(toolbar)
            }
          } else {
            LargeTopAppBar(title = {
              Text(title)
            }, navigationIcon = {
              IconButton(onClick = { navController.popBackStack(lifecycleOwner) }) {
                Icon(Icons.Rounded.ArrowBack, null)
              }
            }, scrollBehavior = scrollBehavior)
          }
        }, modifier = if (scrollBehavior != null) Modifier.nestedScroll(scrollBehavior.nestedScrollConnection) else Modifier, contentWindowInsets = WindowInsets(top = 0.dp)) { padding ->
          LazyColumn(
            state = listState,
            modifier = Modifier
              .fillMaxHeight()
              .padding(padding)
          ) {
            items(
              items = currentState.items,
              key = { it.key },
              contentType = { it.contentType }
            ) { item ->
              if (item is DacUiItem.FilterBar) {
                FilterBarBinder(item.facets, viewModel.facet) { nf ->
                  scope.launch {
                    viewModel.facet = nf
                    viewModel.reload(loader, cacheKey)
                  }
                }
              } else {
                DacRenderUi(item)
              }
            }

            item(key = "bottom_spacer", contentType = "spacer") {
              Spacer(modifier = Modifier.height(8.dp))
            }
          }
        }
      }
    }

    is DacViewModel.State.Error -> {
      PagingErrorPage(exception = currentState.error, onReload = { scope.launch { viewModel.reload(loader, cacheKey) } }, modifier = Modifier.fillMaxSize())
    }

    DacViewModel.State.Loading -> {
      PagingLoadingPage(Modifier.fillMaxSize())
    }
  }
}

@HiltViewModel
class DacViewModel @Inject constructor(
  private val spInternalApi: SpInternalApi,
  private val spPlayerServiceManager: SpPlayerServiceManager,
  private val dao: LocalCollectionDao,
  private val moshi: Moshi
) : ViewModel(), DacDelegate {
  var facet by mutableStateOf("default")

  private val _state = mutableStateOf<State>(State.Loading)
  val state: State get() = _state.value
  private var hasLoadedFromNetwork = false
  private val updatedRootlistImages = ConcurrentHashMap.newKeySet<String>()
  private val dacCache by lazy { MMKV.mmkvWithID("dac_cache") }

  private fun unpackDacResponse(
    response: DacResponse,
    collectRootlistUpdates: Boolean
  ): LoadResult {
    val messages = parseMessages(when (val protoList = response.component.dynamicUnpack()) {
      is VerticalListComponent -> protoList.componentsList
      is HomePageComponent -> protoList.componentsList
      else -> error("Invalid root for DAC renderer! Found: ${protoList.javaClass.simpleName}")
    })

    val pendingRootlistUpdates = if (collectRootlistUpdates) {
      ArrayList<Triple<String, String, Boolean>>()
    } else {
      emptyList()
    }

    var toolbarUi: DacToolbarUi? = null
    val bodyStartIndex = when (val first = messages.firstOrNull()) {
      is ToolbarComponentV2 -> {
        toolbarUi = DacToolbarUi(
          dayPartMessage = first.dayPartMessage,
          profileImageUri = first.profileButton.imageUri,
          actions = unpackToolbarActions(first.itemsList)
        )
        1
      }
      is ToolbarComponent -> {
        toolbarUi = DacToolbarUi(
          dayPartMessage = first.dayPartMessage,
          profileImageUri = null,
          actions = unpackToolbarActions(first.itemsList)
        )
        1
      }
      else -> 0
    }

    val uiItems = ArrayList<DacUiItem>(messages.size + 8)
    for (index in bodyStartIndex until messages.size) {
      when (val msg = messages[index]) {
        is FilterComponent -> {
          uiItems.add(
            DacUiItem.FilterBar(
              key = "filter_$index",
              facets = msg.facetsList.map { DacFacetUi(value = it.value, title = it.title) }
            )
          )
        }

        is ShortcutsSectionComponent -> {
          val unpacked = msg.shortcutsList.map { it.dynamicUnpack() }
          val shortcuts = ArrayList<DacShortcutUi>(unpacked.size)
          unpacked.forEach { child ->
            when (child) {
              is AlbumCardShortcutComponent -> shortcuts.add(DacShortcutUi(child.navigateUri, child.imageUri, "album", child.title))
              is PlaylistCardShortcutComponent -> {
                shortcuts.add(DacShortcutUi(child.navigateUri, child.imageUri, "playlist", child.title))
                if (pendingRootlistUpdates is MutableList) {
                  pendingRootlistUpdates.add(Triple(child.navigateUri, child.imageUri, false))
                }
              }
              is ShowCardShortcutComponent -> shortcuts.add(DacShortcutUi(child.navigateUri, child.imageUri, "podcasts", child.title))
              is ArtistCardShortcutComponent -> shortcuts.add(DacShortcutUi(child.navigateUri, child.imageUri, "artist", child.title))
              is EpisodeCardShortcutComponent -> shortcuts.add(DacShortcutUi(child.navigateUri, child.imageUri, "podcasts", child.title))
            }
          }
          var rowIdx = 0
          var i = 0
          while (i < shortcuts.size) {
            val left = shortcuts[i]
            val right = shortcuts.getOrNull(i + 1)
            uiItems.add(
              DacUiItem.ShortcutRow(
                key = "shortcut_${index}_${rowIdx}_${left.navigateUri}_${right?.navigateUri.orEmpty()}",
                left = left,
                right = right,
              )
            )
            i += 2
            rowIdx++
          }
        }

        is SectionHeaderComponent -> {
          uiItems.add(DacUiItem.SectionHeader(key = "header_${index}_${msg.title}", title = msg.title))
        }

        is SectionComponent -> {
          val unpacked = msg.componentsList.map { it.dynamicUnpack() }
          val cards = ArrayList<DacCarouselCardUi>(unpacked.size)
          unpacked.forEachIndexed { cardIndex, child ->
            when (child) {
              is AlbumCardMediumComponent -> cards.add(DacCarouselCardUi("album_${child.navigateUri}_$cardIndex", child.title, child.subtitle, child.navigateUri, child.imageUri, "album"))
              is PlaylistCardMediumComponent -> {
                cards.add(DacCarouselCardUi("playlist_${child.navigateUri}_$cardIndex", child.title, child.subtitle, child.navigateUri, child.imageUri, "playlist"))
                if (pendingRootlistUpdates is MutableList) {
                  pendingRootlistUpdates.add(Triple(child.navigateUri, child.imageUri, true))
                }
              }
              is ArtistCardMediumComponent -> cards.add(DacCarouselCardUi("artist_${child.navigateUri}_$cardIndex", child.title, child.subtitle, child.navigateUri, child.imageUri, "artist"))
              is EpisodeCardMediumComponent -> cards.add(DacCarouselCardUi("episode_${child.navigateUri}_$cardIndex", child.title, child.subtitle, child.navigateUri, child.imageUri, "podcasts"))
              is ShowCardMediumComponent -> cards.add(DacCarouselCardUi("show_${child.navigateUri}_$cardIndex", child.title, child.subtitle, child.navigateUri, child.imageUri, "podcasts"))
            }
          }
          if (cards.isNotEmpty()) {
            uiItems.add(DacUiItem.CarouselSection(key = "carousel_${index}_${cards.first().navigateUri}", cards = cards))
          }
        }

        is AlbumCardActionsSmallComponent -> uiItems.add(
          DacUiItem.SmallActionCard("small_${index}_${msg.navigateUri}", msg.title, msg.subtitle, msg.navigateUri, msg.likeUri, msg.imageUri, "album", msg.playCommand)
        )
        is ArtistCardActionsSmallComponent -> uiItems.add(
          DacUiItem.SmallActionCard("small_${index}_${msg.navigateUri}", msg.title, msg.subtitle, msg.navigateUri, msg.followUri, msg.imageUri, "artist", msg.playCommand)
        )
        is PlaylistCardActionsSmallComponent -> uiItems.add(
          DacUiItem.SmallActionCard("small_${index}_${msg.navigateUri}", msg.title, msg.subtitle, msg.navigateUri, msg.likeUri, msg.imageUri, "playlist", msg.playCommand)
        )

        is AlbumCardActionsMediumComponent -> {
          val colorInt = parseAndPrewarmColor(msg.gradientColor)
          uiItems.add(DacUiItem.MediumActionCard("med_${index}_${msg.navigateUri}", msg.title, msg.description, msg.contentType, msg.conciseFact, colorInt, msg.navigateUri, msg.likeUri, msg.imageUri, "album", msg.playCommand))
        }
        is ArtistCardActionsMediumComponent -> {
          val colorInt = parseAndPrewarmColor(msg.gradientColor)
          uiItems.add(DacUiItem.MediumActionCard("med_${index}_${msg.navigateUri}", msg.title, msg.description, msg.contentType, msg.conciseFact, colorInt, msg.navigateUri, msg.followUri, msg.imageUri, "artist", msg.playCommand))
        }
        is PlaylistCardActionsMediumComponent -> {
          val colorInt = parseAndPrewarmColor(msg.gradientColor)
          uiItems.add(DacUiItem.MediumActionCard("med_${index}_${msg.navigateUri}", msg.title, msg.description, msg.contentType, msg.conciseFact, colorInt, msg.navigateUri, msg.likeUri, msg.imageUri, "playlist", msg.playCommand))
        }

        is PromoCardHomeComponent -> {
          val colorInt = parseAndPrewarmColor(msg.gradientColor)
          val placeholder = msg.navigateUri.split(":").getOrNull(1) ?: "playlist"
          uiItems.add(DacUiItem.PromoCard("promo_${index}_${msg.navigateUri}", msg.title, msg.subtitle, colorInt, msg.navigateUri, msg.logoImageUri, placeholder, msg.playCommand))
        }

        is RecsplanationHeadingComponent -> uiItems.add(
          DacUiItem.RecsplanationHeading("rec_head_${index}_${msg.navigateUri}", msg.title, msg.subtitle, msg.navigateUri, msg.imageUri)
        )

        is RecsplanationHeadingSingleTextComponent -> uiItems.add(
          DacUiItem.RecsplanationSingleText(
            key = "rec_single_${index}_${msg.navigateUri}",
            text = msg.highlightedText.text,
            startInclusive = msg.highlightedText.startInclusive,
            endExclusive = msg.highlightedText.endExclusive,
            navigateUri = msg.navigateUri,
            imageUri = msg.imageUri,
          )
        )

        is RecentlyPlayedSectionComponent,
        is SnappyGridSectionComponent -> Unit

        else -> uiItems.add(DacUiItem.RawProto(key = "${msg.javaClass.simpleName}_$index", message = msg))
      }
    }

    return LoadResult(toolbarUi, uiItems, pendingRootlistUpdates)
  }

  private fun parseAndPrewarmColor(hex: String): Int? {
    if (hex.isEmpty()) return null
    val parsed = runCatching { android.graphics.Color.parseColor("#$hex") }.getOrNull() ?: return null
    ColorToScheme.convertSync(parsed, dark = true)
    ColorToScheme.convertSync(parsed, dark = false)
    return parsed
  }

  private fun unpackToolbarActions(items: List<Any>): List<DacToolbarActionUi> {
    val result = ArrayList<DacToolbarActionUi>(items.size)
    items.forEach { any ->
      when (val protoItem = runCatching { any.dynamicUnpack() }.getOrNull()) {
        is ToolbarItemFeedComponent -> result.add(DacToolbarActionUi(DacToolbarActionUi.Kind.Feed, protoItem.navigateUri, protoItem.title))
        is ToolbarItemListeningHistoryComponent -> result.add(DacToolbarActionUi(DacToolbarActionUi.Kind.History, protoItem.navigateUri, protoItem.title))
        is ToolbarItemSettingsComponent -> result.add(DacToolbarActionUi(DacToolbarActionUi.Kind.Settings, protoItem.navigateUri, protoItem.title))
      }
    }
    return result
  }

  suspend fun load(
    loader: suspend SpInternalApi.(String) -> DacResponse,
    cacheKey: String? = null
  ) {
    if (hasLoadedFromNetwork && _state.value is State.Loaded) return

    val fullCacheKey = cacheKey?.let { "${it}_$facet" }

    if (fullCacheKey != null && _state.value !is State.Loaded) {
      val cachedResult = withContext(Dispatchers.Default) {
        runCatching {
          val bytes = dacCache.decodeBytes(fullCacheKey) ?: return@runCatching null
          unpackDacResponse(DacResponse.parseFrom(bytes), collectRootlistUpdates = false)
        }.getOrNull()
      }
      if (cachedResult != null) {
        _state.value = State.Loaded(cachedResult.toolbar, cachedResult.items)
      }
    }

    try {
      val freshResult = withContext(Dispatchers.Default) {
        val response = spInternalApi.loader(facet)
        if (fullCacheKey != null) {
          runCatching { dacCache.encode(fullCacheKey, response.toByteArray()) }
        }
        unpackDacResponse(response, collectRootlistUpdates = true)
      }

      if (freshResult.rootlistUpdates.isNotEmpty()) {
        viewModelScope.launch(Dispatchers.IO) {
          freshResult.rootlistUpdates.forEach { (uri, image, overwrite) ->
            updateRootlistImage(uri, image, overwrite)
          }
        }
      }

      hasLoadedFromNetwork = true
      _state.value = State.Loaded(freshResult.toolbar, freshResult.items)
    } catch (e: Exception) {
      e.printStackTrace()
      if (_state.value !is State.Loaded) {
        _state.value = State.Error(e)
      }
    }
  }

  private data class LoadResult(
    val toolbar: DacToolbarUi?,
    val items: List<DacUiItem>,
    val rootlistUpdates: List<Triple<String, String, Boolean>>
  )

  private fun parseMessages(list: List<Any>): List<MessageLite> = list.map { item ->
    try {
      item.dynamicUnpack()
    } catch (e: ClassNotFoundException) {
      ErrorComponent.newBuilder().setType(ErrorComponent.ErrorType.UNSUPPORTED).setMessage(e.message).build()
    } catch (e: java.lang.Exception) {
      ErrorComponent.newBuilder().setType(ErrorComponent.ErrorType.GENERIC_EXCEPTION).setMessage(e.message + "\n\n" + e.stackTraceToString()).build()
    }
  }

  suspend fun reload(
    loader: suspend SpInternalApi.(String) -> DacResponse,
    cacheKey: String? = null
  ) {
    hasLoadedFromNetwork = false
    _state.value = State.Loading
    load(loader, cacheKey)
  }

  override suspend fun updateRootlistImage(
    uri: String,
    image: String,
    overwrite: Boolean
  ) {
    val cacheKey = "$uri|$image|$overwrite"
    if (updatedRootlistImages.add(cacheKey)) {
      dao.updateRootlistPicture(uri, image, overwrite)
    }
  }

  sealed class State {
    @Immutable
    data class Loaded(val toolbar: DacToolbarUi?, val items: List<DacUiItem>) : State()
    class Error(val error: Exception) : State()
    object Loading : State()
  }

  override fun dispatchPlay(command: PlayCommand) {
    val playData = runCatching { command.toApplicationPlayCommand(moshi) }
      .onFailure { Log.w("DacViewModel", "Failed to parse DAC PlayCommand", it) }
      .getOrNull() ?: return
    spPlayerServiceManager.play(playData)
  }
}
