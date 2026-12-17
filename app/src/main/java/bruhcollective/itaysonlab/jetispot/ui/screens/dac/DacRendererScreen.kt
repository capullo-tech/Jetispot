package bruhcollective.itaysonlab.jetispot.ui.screens.dac

import android.util.Log
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import bruhcollective.itaysonlab.jetispot.ui.dac.DacDelegate
import bruhcollective.itaysonlab.jetispot.ui.dac.DacRender
import bruhcollective.itaysonlab.jetispot.ui.dac.LocalDacDelegate
import bruhcollective.itaysonlab.jetispot.ui.dac.components_home.FilterComponentBinder
import bruhcollective.itaysonlab.jetispot.ui.ext.dynamicUnpack
import bruhcollective.itaysonlab.jetispot.ui.navigation.LocalNavigationController
import bruhcollective.itaysonlab.jetispot.ui.shared.PagingErrorPage
import bruhcollective.itaysonlab.jetispot.ui.shared.PagingLoadingPage
import com.google.protobuf.Any
import com.google.protobuf.MessageLite
import com.spotify.dac.api.components.VerticalListComponent
import com.spotify.dac.api.v1.proto.DacResponse
import com.spotify.dac.player.v1.proto.PlayCommand
import com.spotify.home.dac.component.experimental.v1.proto.FilterComponent
import com.spotify.home.dac.component.v1.proto.HomePageComponent
import com.spotify.home.dac.component.v1.proto.PlaylistCardMediumComponent
import com.spotify.home.dac.component.v1.proto.PlaylistCardShortcutComponent
import com.spotify.home.dac.component.v1.proto.SectionComponent
import com.spotify.home.dac.component.v1.proto.ShortcutsSectionComponent
import com.spotify.home.dac.component.v1.proto.ToolbarComponent
import com.spotify.home.dac.component.v2.proto.ToolbarComponentV2
import com.squareup.moshi.Moshi
import com.tencent.mmkv.MMKV
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

// generally just a HubScreen with simplifed code and DAC arch usage
// DAC is something like another ServerSideUI from Spotify
@OptIn(ExperimentalMaterial3Api::class)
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

  when (viewModel.state) {
    is DacViewModel.State.Loaded -> {
      val loadedState = viewModel.state as DacViewModel.State.Loaded
      CompositionLocalProvider(LocalDacDelegate provides viewModel) {
        Scaffold(topBar = {
          if (fullscreen) {
            loadedState.sticky?.let { msg ->
              DacRender(msg)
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
            itemsIndexed(
              items = loadedState.data,
              key = { index, item -> "${item.javaClass.simpleName}_$index" },
              contentType = { _, item -> item.javaClass.simpleName }
            ) { _, item ->
              if (item is FilterComponent) {
                FilterComponentBinder(item, viewModel.facet) { nf ->
                  scope.launch {
                    viewModel.facet = nf
                    viewModel.reload(loader, cacheKey)
                  }
                }
              } else {
                DacRender(item)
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
      PagingErrorPage(exception = (viewModel.state as DacViewModel.State.Error).error, onReload = { scope.launch { viewModel.reload(loader, cacheKey) } }, modifier = Modifier.fillMaxSize())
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
  var facet = "default"

  private val _state = mutableStateOf<State>(State.Loading)
  val state: State get() = _state.value
  private var hasLoadedFromNetwork = false
  private val updatedRootlistImages = ConcurrentHashMap.newKeySet<String>()
  private val dacCache by lazy { MMKV.mmkvWithID("dac_cache") }
  @Volatile
  private var unpackedChildrenMap: IdentityHashMap<MessageLite, List<MessageLite>> = IdentityHashMap()

  override fun getUnpackedChildren(parent: MessageLite): List<MessageLite>? {
    return unpackedChildrenMap[parent]
  }

  private fun unpackDacResponse(
    response: DacResponse,
    collectRootlistUpdates: Boolean
  ): LoadResult {
    val messages = parseMessages(when (val protoList = response.component.dynamicUnpack()) {
      is VerticalListComponent -> protoList.componentsList
      is HomePageComponent -> protoList.componentsList
      else -> error("Invalid root for DAC renderer! Found: ${protoList.javaClass.simpleName}")
    })

    val children = IdentityHashMap<MessageLite, List<MessageLite>>()
    val pendingRootlistUpdates = if (collectRootlistUpdates) {
      ArrayList<Triple<String, String, Boolean>>()
    } else {
      emptyList()
    }

    messages.forEach { msg ->
      when (msg) {
        is SectionComponent -> {
          val unpacked = msg.componentsList.map { it.dynamicUnpack() }
          children[msg] = unpacked
          if (pendingRootlistUpdates is MutableList) {
            unpacked.forEach { child ->
              if (child is PlaylistCardMediumComponent) {
                pendingRootlistUpdates.add(Triple(child.navigateUri, child.imageUri, true))
              }
            }
          }
        }
        is ShortcutsSectionComponent -> {
          val unpacked = msg.shortcutsList.map { it.dynamicUnpack() }
          children[msg] = unpacked
          if (pendingRootlistUpdates is MutableList) {
            unpacked.forEach { child ->
              if (child is PlaylistCardShortcutComponent) {
                pendingRootlistUpdates.add(Triple(child.navigateUri, child.imageUri, false))
              }
            }
          }
        }
        is ToolbarComponentV2 -> {
          children[msg] = msg.itemsList.map { it.dynamicUnpack() }
        }
        is ToolbarComponent -> {
          children[msg] = msg.itemsList.map { it.dynamicUnpack() }
        }
      }
    }

    val (stickyMsg, bodyList) = if (messages.firstOrNull() is ToolbarComponent || messages.firstOrNull() is ToolbarComponentV2) {
      messages.first() to messages.drop(1)
    } else {
      null to messages
    }

    return LoadResult(stickyMsg, bodyList, children, pendingRootlistUpdates)
  }

  suspend fun load(
    loader: suspend SpInternalApi.(String) -> DacResponse,
    cacheKey: String? = null
  ) {
    if (hasLoadedFromNetwork && _state.value is State.Loaded) return

    val fullCacheKey = cacheKey?.let { "${it}_$facet" }

    // 1. Render cached protobuf immediately so Home appears without waiting on Spotify AP auth + network
    if (fullCacheKey != null && _state.value !is State.Loaded) {
      val cachedResult = withContext(Dispatchers.Default) {
        runCatching {
          val bytes = dacCache.decodeBytes(fullCacheKey) ?: return@runCatching null
          unpackDacResponse(DacResponse.parseFrom(bytes), collectRootlistUpdates = false)
        }.getOrNull()
      }
      if (cachedResult != null) {
        unpackedChildrenMap = cachedResult.childrenMap
        _state.value = State.Loaded(cachedResult.sticky, cachedResult.list)
      }
    }

    // 2. Fetch fresh data (seamlessly waits for background session auth if still connecting)
    try {
      val freshResult = withContext(Dispatchers.Default) {
        val response = spInternalApi.loader(facet)
        if (fullCacheKey != null) {
          runCatching { dacCache.encode(fullCacheKey, response.toByteArray()) }
        }
        unpackDacResponse(response, collectRootlistUpdates = true)
      }

      unpackedChildrenMap = freshResult.childrenMap
      if (freshResult.rootlistUpdates.isNotEmpty()) {
        viewModelScope.launch(Dispatchers.IO) {
          freshResult.rootlistUpdates.forEach { (uri, image, overwrite) ->
            updateRootlistImage(uri, image, overwrite)
          }
        }
      }

      hasLoadedFromNetwork = true
      _state.value = State.Loaded(freshResult.sticky, freshResult.list)
    } catch (e: Exception) {
      e.printStackTrace()
      if (_state.value !is State.Loaded) {
        _state.value = State.Error(e)
      }
    }
  }

  private data class LoadResult(
    val sticky: MessageLite?,
    val list: List<MessageLite>,
    val childrenMap: IdentityHashMap<MessageLite, List<MessageLite>>,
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

  // overwrite will update picture regardless if it already exists (e.g. in the case we get a bigger picture, store that instead)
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
    class Loaded(val sticky: MessageLite?, val data: List<MessageLite>) : State()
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
