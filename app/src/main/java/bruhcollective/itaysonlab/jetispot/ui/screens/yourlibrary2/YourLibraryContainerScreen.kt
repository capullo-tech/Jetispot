package bruhcollective.itaysonlab.jetispot.ui.screens.yourlibrary2

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import bruhcollective.itaysonlab.jetispot.R
import bruhcollective.itaysonlab.jetispot.core.SpMetadataRequester
import bruhcollective.itaysonlab.jetispot.core.SpSessionManager
import bruhcollective.itaysonlab.jetispot.core.collection.db.LocalCollectionDao
import bruhcollective.itaysonlab.jetispot.core.collection.db.model2.CollectionAlbum
import bruhcollective.itaysonlab.jetispot.core.collection.db.model2.CollectionArtist
import bruhcollective.itaysonlab.jetispot.core.collection.db.model2.CollectionEntry
import bruhcollective.itaysonlab.jetispot.core.collection.db.model2.CollectionEpisode
import bruhcollective.itaysonlab.jetispot.core.collection.db.model2.CollectionPinnedItem
import bruhcollective.itaysonlab.jetispot.core.collection.db.model2.CollectionShow
import bruhcollective.itaysonlab.jetispot.core.collection.db.model2.PredefCeType
import bruhcollective.itaysonlab.jetispot.core.collection.db.model2.rootlist.CollectionRootlistItem
import bruhcollective.itaysonlab.jetispot.core.user
import bruhcollective.itaysonlab.jetispot.ui.navigation.LocalNavigationController
import bruhcollective.itaysonlab.jetispot.ui.shared.PagingLoadingPage
import bruhcollective.itaysonlab.jetispot.ui.shared.PreviewableAsyncImage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

@Immutable
data class LibraryUiItem(
  val key: String,
  val contentType: String,
  val uri: String,
  val title: String,
  val subtitle: String?,
  val searchableSubtitle: String,
  val imageUrl: String?,
  val imagePlaceholder: String,
  val isCircle: Boolean,
  val isPinned: Boolean,
  val predefType: PredefCeType?,
  val predefDyn: String,
  val ownerUsername: String?,
)

@OptIn(
  ExperimentalMaterial3Api::class,
  ExperimentalFoundationApi::class
)
@Composable
fun YourLibraryContainerScreen(
  viewModel: YourLibraryContainerViewModel = hiltViewModel()
) {
  val navController = LocalNavigationController.current
  val focusManager = LocalFocusManager.current
  val scope = rememberCoroutineScope()
  val state = rememberLazyListState()

  var search by remember { mutableStateOf(false) }
  var query by remember { mutableStateOf("") }

  LaunchedEffect(Unit) {
    viewModel.ensureLoaded()
  }

  LaunchedEffect(viewModel.appliedSearchQuery, viewModel.selectedTabId) {
    if (viewModel.loaded) {
      withFrameNanos {}
      state.scrollToItem(0)
    }
  }

  Scaffold(topBar = {
    Column {
      TopAppBar(
        title = {
          val containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(8.dp)
          AnimatedContent(
            search,
            transitionSpec = {
              if (targetState) {
                (slideInHorizontally { it } + fadeIn()).togetherWith(slideOutHorizontally { -it } + fadeOut())
              } else {
                (slideInHorizontally { -it } + fadeIn()).togetherWith(slideOutHorizontally { it } + fadeOut())
              }.using(SizeTransform(clip = false))
            },
            label = "Your library search bar slide"
          ) {
            if (it) {
              BasicTextField(
                value = query,
                onValueChange = { q ->
                  query = q
                  viewModel.filter(q)
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                textStyle = TextStyle(
                  fontSize = 14.sp,
                  color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                keyboardOptions = KeyboardOptions(
                  imeAction = ImeAction.Search
                ),
                keyboardActions = KeyboardActions {
                  focusManager.clearFocus()
                }
              ) { inner ->
                OutlinedTextFieldDefaults.DecorationBox(
                  value = query,
                  innerTextField = inner,
                  enabled = true,
                  singleLine = true,
                  visualTransformation = VisualTransformation.None,
                  interactionSource = remember { MutableInteractionSource() },
                  trailingIcon = {
                    if (query.isNotEmpty()) {
                      IconButton(onClick = {
                        query = ""
                        viewModel.filter("")
                      }) {
                        Icon(imageVector = Icons.Rounded.Close, contentDescription = null)
                      }
                    }
                  },
                  placeholder = {
                    Text(stringResource(R.string.search_your_library))
                  },
                  colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = containerColor,
                    unfocusedContainerColor = containerColor,
                    disabledContainerColor = containerColor,
                    unfocusedBorderColor = MaterialTheme.colorScheme.surfaceVariant,
                  ),
                  contentPadding = OutlinedTextFieldDefaults.contentPadding()
                )
              }
            } else {
              Text(stringResource(id = R.string.your_library), fontWeight = FontWeight.SemiBold)
            }
          }
        },
        navigationIcon = {
          AnimatedContent(
            search,
            transitionSpec = {
              if (targetState) {
                (slideInHorizontally { it } + fadeIn()).togetherWith(slideOutHorizontally { -it } + fadeOut())
              } else {
                (slideInHorizontally { -it } + fadeIn()).togetherWith(slideOutHorizontally { it } + fadeOut())
              }.using(SizeTransform(clip = false))
            },
            label = "Your library nav icon slide"
          ) {
            if (it) {
              IconButton(onClick = {
                search = false
                if (query.isNotEmpty()) {
                  query = ""
                  viewModel.filter("")
                }
              }) {
                Icon(Icons.Rounded.ArrowBack, null)
              }
            } else {
              IconButton(
                onClick = { navController.navigate("spotify:config") },
                modifier = Modifier.padding(start = 8.dp, end = 8.dp)
              ) {
                PreviewableAsyncImage(
                  imageUrl = viewModel.profilePicture,
                  placeholderType = "user",
                  size = 36.dp,
                  modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                )
              }
            }
          }
        },
        actions = {
          if (!search) {
            IconButton(onClick = { search = true }) {
              Icon(Icons.Rounded.Search, null)
            }
          }
        }
      )

      val playlistLabel = stringResource(id = R.string.filter_playlist)
      val artistLabel = stringResource(id = R.string.filter_artist)
      val albumLabel = stringResource(id = R.string.filter_album)
      val showLabel = stringResource(id = R.string.filter_show)
      val chips = remember(playlistLabel, artistLabel, albumLabel, showLabel) {
        listOf(
          ChipItem("playlists", playlistLabel),
          ChipItem("artists", artistLabel),
          ChipItem("albums", albumLabel),
          ChipItem("shows", showLabel)
        )
      }

      AnimatedChipRow(
        chips,
        viewModel.selectedTabId
      ) {
        viewModel.selectedTabId = it
        scope.launch {
          viewModel.load()
          state.scrollToItem(0)
        }
      }
    }
  }, contentWindowInsets = WindowInsets(bottom = 0.dp)) { padding ->
    if (viewModel.loaded) {
      val items = viewModel.filteredContent
      LazyColumn(
        state = state,
        modifier = Modifier
          .padding(padding)
          .fillMaxSize()
      ) {
        if (items.isNotEmpty()) {
          items(
            items = items,
            key = { it.key },
            contentType = { it.contentType }
          ) { item ->
            YlUiRenderer(
              item = item,
              modifier = Modifier
                .clickable { navController.navigate(item.uri) }
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
            )
          }
        } else {
          item(key = "NoSearchResult", contentType = "empty") {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
              contentAlignment = Alignment.Center
            ) {
              Text(stringResource(R.string.search_no_results))
            }
          }
        }
      }
    } else {
      PagingLoadingPage(
        modifier = Modifier
          .padding(padding)
          .fillMaxSize()
      )
    }
  }
}

@Immutable
data class ChipItem(val id: String, val name: String)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AnimatedChipRow(
  chips: List<ChipItem>,
  selectedId: String,
  onClick: (String) -> Unit,
) {
  val visibleChips = remember(chips, selectedId) {
    if (selectedId.isNotEmpty()) chips.filter { it.id == selectedId } else chips
  }
  LazyRow(
    contentPadding = PaddingValues(horizontal = 16.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    modifier = Modifier.fillMaxWidth()
  ) {
    items(visibleChips, key = { it.id }, contentType = { "chip" }) { item ->
      val selected = selectedId == item.id
      FilterChip(selected = selected, onClick = {
        onClick(if (selected) "" else item.id)
      }, label = {
        Text(item.name)
      }, leadingIcon = {
        if (selected) Icon(Icons.Rounded.Check, null)
      }, modifier = Modifier.animateItem())
    }
  }
}

@OptIn(FlowPreview::class)
@HiltViewModel
class YourLibraryContainerViewModel @Inject constructor(
  private val dao: LocalCollectionDao,
  private val spMetadataRequester: SpMetadataRequester,
  private val spSessionManager: SpSessionManager
) : ViewModel(), YlDelegate {
  private var content: List<LibraryUiItem> = emptyList()
  private val debouncedSearch = MutableStateFlow("")
  private val displayNameCache = ConcurrentHashMap<String, String>()
  private val pinnedPictureCache = ConcurrentHashMap<String, String>()
  private var profilePictureRequested = false
  private var metadataJob: Job? = null
  var loaded by mutableStateOf(false)
  var selectedTabId: String by mutableStateOf("")
  var appliedSearchQuery: String by mutableStateOf("")
  var filteredContent by mutableStateOf<List<LibraryUiItem>>(emptyList())
  var profilePicture by mutableStateOf("")

  init {
    viewModelScope.launch {
      debouncedSearch
        .debounce { query -> if (query.isEmpty()) 0L else 150L }
        .collectLatest { search ->
          val current = content
          if (current.isNotEmpty()) {
            val filtered = withContext(Dispatchers.Default) {
              applySearchFilter(current, search)
            }
            filteredContent = filtered
            appliedSearchQuery = search
          }
        }
    }
  }

  private fun applySearchFilter(items: List<LibraryUiItem>, search: String): List<LibraryUiItem> {
    if (search.isEmpty()) return items
    return items.filter { item ->
      item.title.contains(search, ignoreCase = true) ||
        item.searchableSubtitle.contains(search, ignoreCase = true)
    }
  }

  override fun getCachedDisplayName(ownerUsername: String): String? = displayNameCache[ownerUsername]

  override suspend fun getDisplayName(ownerUsername: String): String {
    displayNameCache[ownerUsername]?.let { return it }
    val resolved = spMetadataRequester.request {
      user("spotify:user:$ownerUsername")
    }.userProfiles["spotify:user:$ownerUsername"]?.name?.value ?: ownerUsername
    displayNameCache[ownerUsername] = resolved
    return resolved
  }

  override fun getCachedPinnedRootlistPicture(uri: String): String? = pinnedPictureCache[uri]

  override suspend fun getPinnedRootlistPicture(uri: String): String? {
    pinnedPictureCache[uri]?.let { return it }
    return dao.getRootlistImage(uri)?.also { pinnedPictureCache[uri] = it }
  }

  suspend fun ensureLoaded() {
    if (loaded) return
    load()
  }

  suspend fun load() {
    if (!profilePictureRequested) {
      profilePictureRequested = true
      viewModelScope.launch {
        getProfilePicture()
      }
    }

    val type = when (selectedTabId) {
      "playlists" -> FetchType.Playlists
      "albums" -> FetchType.Albums
      "artists" -> FetchType.Artists
      "shows" -> FetchType.Shows
      else -> FetchType.All
    }

    val loadedItems = withContext(Dispatchers.IO) {
      coroutineScope {
        val pinsDeferred = async { dao.getPins() }
        val mainItems: List<CollectionEntry> = when (type) {
          FetchType.Playlists -> dao.getRootlist()
          FetchType.Artists -> dao.getArtists()
          FetchType.Albums -> dao.getAlbums()
          FetchType.Shows -> dao.getShows()
          FetchType.All -> {
            val albums = async { dao.getAlbums() }
            val artists = async { dao.getArtists() }
            val playlists = async { dao.getRootlist() }
            val shows = async { dao.getShows() }
            (albums.await() + artists.await() + playlists.await() + shows.await())
              .sortedByDescending { it.ceTimestamp() }
          }
        }

        val pins = pinsDeferred.await().filter { p ->
          when (type) {
            FetchType.Playlists -> p.uri.contains("playlist")
            FetchType.Artists -> p.uri.contains("artist")
            FetchType.Albums -> p.uri.contains("album")
            FetchType.Shows -> p.uri.contains("show")
            FetchType.All -> true
          }
        }

        val combined = ArrayList<CollectionEntry>(pins.size + mainItems.size)
        combined.addAll(pins)
        combined.addAll(mainItems)

        var cachedTrackCount: String? = null
        val seenUris = HashSet<String>(combined.size)
        val uiItems = ArrayList<LibraryUiItem>(combined.size)

        for (entry in combined) {
          val uri = entry.ceUri()
          if (!seenUris.add(uri)) continue

          when {
            uri == "spotify:collection" -> {
              if (cachedTrackCount == null) cachedTrackCount = dao.trackCount().toString()
              entry.ceModifyPredef(PredefCeType.COLLECTION, cachedTrackCount!!)
            }
            uri == "spotify:collection:podcasts:episodes" -> {
              entry.ceModifyPredef(PredefCeType.EPISODES, "")
            }
            uri == "spotify:collection:your-episodes" -> {
              entry.ceModifyPredef(PredefCeType.YOUR_EPISODES, "")
            }
            uri.startsWith("spotify:playlist:") -> {
              entry.ceModifyPredef(PredefCeType.ROOTLIST, "")
            }
          }

          toUiItem(entry)?.let { uiItems.add(it) }
        }
        uiItems
      }
    }

    content = loadedItems
    filteredContent = withContext(Dispatchers.Default) {
      applySearchFilter(loadedItems, debouncedSearch.value)
    }
    loaded = true

    prefetchOwnerNames(loadedItems)
  }

  private suspend fun toUiItem(entry: CollectionEntry): LibraryUiItem? {
    val key = "${entry.javaClass.simpleName}_${entry.ceId()}"
    return when (entry) {
      is CollectionPinnedItem -> {
        if (entry.predefType == PredefCeType.COLLECTION && entry.predefDyn.toIntOrNull() == 0) {
          return null
        }
        val uri = entry.ceUri()
        val picUrl = if (entry.picture.isNotEmpty()) {
          "https://i.scdn.co/image/${entry.picture}"
        } else if (entry.predefType == null || entry.predefType == PredefCeType.ROOTLIST) {
          pinnedPictureCache[uri] ?: dao.getRootlistImage(uri)?.also { pinnedPictureCache[uri] = it }
        } else {
          null
        }
        val owner = if (entry.predefType == PredefCeType.ROOTLIST && entry.subtitle.isNotEmpty()) {
          entry.subtitle
        } else null
        val resolvedSubtitle = if (owner != null) {
          displayNameCache[owner] ?: owner
        } else {
          entry.subtitle
        }
        LibraryUiItem(
          key = key,
          contentType = "pinned",
          uri = uri,
          title = entry.name,
          subtitle = resolvedSubtitle,
          searchableSubtitle = resolvedSubtitle,
          imageUrl = picUrl,
          imagePlaceholder = "playlist",
          isCircle = false,
          isPinned = true,
          predefType = entry.predefType,
          predefDyn = entry.predefDyn,
          ownerUsername = owner,
        )
      }

      is CollectionRootlistItem -> {
        if (entry.name.isEmpty()) return null
        val owner = entry.ownerUsername
        val resolvedOwner = if (owner.isNotEmpty()) displayNameCache[owner] ?: owner else ""
        LibraryUiItem(
          key = key,
          contentType = "rootlist",
          uri = entry.ceUri(),
          title = entry.name,
          subtitle = resolvedOwner,
          searchableSubtitle = resolvedOwner,
          imageUrl = entry.picture,
          imagePlaceholder = "playlist",
          isCircle = false,
          isPinned = false,
          predefType = null,
          predefDyn = "",
          ownerUsername = owner.ifEmpty { null },
        )
      }

      is CollectionAlbum -> {
        val artistsText = entry.rawArtistsData.split("|").joinToString { part ->
          part.split("=").getOrElse(1) { part }
        }
        LibraryUiItem(
          key = key,
          contentType = "album",
          uri = entry.ceUri(),
          title = entry.name,
          subtitle = artistsText,
          searchableSubtitle = artistsText,
          imageUrl = "https://i.scdn.co/image/${entry.picture}",
          imagePlaceholder = "album",
          isCircle = false,
          isPinned = false,
          predefType = null,
          predefDyn = "",
          ownerUsername = null,
        )
      }

      is CollectionArtist -> LibraryUiItem(
        key = key,
        contentType = "artist",
        uri = entry.ceUri(),
        title = entry.name,
        subtitle = null,
        searchableSubtitle = "",
        imageUrl = "https://i.scdn.co/image/${entry.picture}",
        imagePlaceholder = "artist",
        isCircle = true,
        isPinned = false,
        predefType = null,
        predefDyn = "",
        ownerUsername = null,
      )

      is CollectionShow -> LibraryUiItem(
        key = key,
        contentType = "show",
        uri = entry.ceUri(),
        title = entry.name,
        subtitle = entry.publisher,
        searchableSubtitle = entry.publisher,
        imageUrl = "https://i.scdn.co/image/${entry.picture}",
        imagePlaceholder = "podcast",
        isCircle = false,
        isPinned = false,
        predefType = null,
        predefDyn = "",
        ownerUsername = null,
      )

      is CollectionEpisode -> LibraryUiItem(
        key = key,
        contentType = "episode",
        uri = entry.ceUri(),
        title = entry.name,
        subtitle = entry.showName,
        searchableSubtitle = entry.showName,
        imageUrl = null,
        imagePlaceholder = "podcast",
        isCircle = false,
        isPinned = false,
        predefType = null,
        predefDyn = "",
        ownerUsername = null,
      )

      else -> LibraryUiItem(
        key = key,
        contentType = "other",
        uri = entry.ceUri(),
        title = entry.toString(),
        subtitle = null,
        searchableSubtitle = entry.ceId(),
        imageUrl = null,
        imagePlaceholder = "playlist",
        isCircle = false,
        isPinned = false,
        predefType = null,
        predefDyn = "",
        ownerUsername = null,
      )
    }
  }

  private fun prefetchOwnerNames(items: List<LibraryUiItem>) {
    val uncachedOwners = linkedSetOf<String>()
    items.forEach { item ->
      val owner = item.ownerUsername
      if (!owner.isNullOrEmpty() && !displayNameCache.containsKey(owner)) {
        uncachedOwners.add(owner)
      }
    }
    if (uncachedOwners.isEmpty()) return

    metadataJob?.cancel()
    metadataJob = viewModelScope.launch(Dispatchers.IO) {
      val profiles = runCatching {
        spMetadataRequester.request {
          uncachedOwners.forEach { owner -> user("spotify:user:$owner") }
        }.userProfiles
      }.getOrNull() ?: return@launch

      var anyChanged = false
      uncachedOwners.forEach { owner ->
        val displayName = profiles["spotify:user:$owner"]?.name?.value ?: owner
        displayNameCache[owner] = displayName
        if (displayName != owner) anyChanged = true
      }

      if (anyChanged) {
        val updated = content.map { item ->
          val owner = item.ownerUsername
          val resolved = owner?.let { displayNameCache[it] }
          if (resolved != null && resolved != item.subtitle) {
            item.copy(subtitle = resolved, searchableSubtitle = resolved)
          } else {
            item
          }
        }
        val filtered = applySearchFilter(updated, debouncedSearch.value)
        withContext(Dispatchers.Main) {
          content = updated
          filteredContent = filtered
        }
      }
    }
  }

  fun filter(search: String) {
    debouncedSearch.value = search
  }

  private suspend fun getProfilePicture() {
    val u = "spotify:user:${spSessionManager.session.username()}"
    profilePicture = spMetadataRequester.request {
      user(u)
    }.userProfiles[u]?.imagesList?.firstOrNull()?.url ?: ""
  }

  enum class FetchType {
    All,
    Playlists,
    Artists,
    Albums,
    Shows
  }
}