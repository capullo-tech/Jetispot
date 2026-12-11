package bruhcollective.itaysonlab.jetispot.ui.screens.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import bruhcollective.itaysonlab.jetispot.R
import bruhcollective.itaysonlab.jetispot.core.api.SpInternalApi
import bruhcollective.itaysonlab.jetispot.proto.SearchEntity
import bruhcollective.itaysonlab.jetispot.proto.SearchViewResponse
import bruhcollective.itaysonlab.jetispot.ui.blocks.TwoColumnAndImageBlock
import bruhcollective.itaysonlab.jetispot.ui.navigation.LocalNavigationController
import bruhcollective.itaysonlab.jetispot.ui.screens.hub.HubScreen
import bruhcollective.itaysonlab.jetispot.ui.shared.EmptyWindowInsets
import bruhcollective.itaysonlab.jetispot.ui.shared.PagingInfoPage
import bruhcollective.itaysonlab.jetispot.ui.shared.PagingLoadingPage
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    viewModel: SearchViewModel = hiltViewModel()
) {
    var showingResults by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val navController = LocalNavigationController.current

    val clearFunc: () -> Unit = {
        focusManager.clearFocus()
        showingResults = false
        viewModel.clear()
    }

    Scaffold(
        topBar = {
            Column(Modifier.statusBarsPadding()) {
                val containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(8.dp)
                OutlinedTextField(
                    value = viewModel.searchQuery,
                    onValueChange = { viewModel.searchQuery = it },
                    placeholder = {
                        if (viewModel.searchQuery.text.isEmpty()) {
                            Text(text = stringResource(id = R.string.search_placeholder))
                        }
                    },
                    leadingIcon = {
                        Icon(imageVector = Icons.Rounded.Search, contentDescription = null)
                    },
                    trailingIcon = {
                        if (viewModel.searchQuery.text.isNotEmpty()) {
                            IconButton(onClick = clearFunc) {
                                Icon(imageVector = Icons.Rounded.Close, contentDescription = null)
                            }
                        }
                    },
                    modifier = Modifier
                        .padding(16.dp)
                        .fillMaxWidth()
                        .focusTarget(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = containerColor,
                        unfocusedContainerColor = containerColor,
                        disabledContainerColor = containerColor,
                        unfocusedBorderColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Search
                    ),
                    keyboardActions = KeyboardActions(onSearch = {
                        focusManager.clearFocus()
                        showingResults = true
                        viewModel.launch {
                            viewModel.initiateSearch()
                        }
                    })
                )
            }
        }, contentWindowInsets = EmptyWindowInsets
    ) { padding ->
        Layout(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            content = {
                Box(Modifier.fillMaxSize().layoutId("browse")) {
                    HubScreen(loader = SpInternalApi::getBrowseView)
                }
                if (showingResults) {
                    Box(Modifier.fillMaxSize().layoutId("results")) {
                        SearchBinder(viewModel.searchResponse, onClick = { type, uri ->
                            when (type) {
                                SearchEntity.EntityCase.TRACK -> viewModel.dispatchPlay(uri)
                                else -> navController.navigate(uri)
                            }
                        })
                    }
                }
            }
        ) { measurables, constraints ->
            val targetId = if (showingResults) "results" else "browse"
            val active = measurables.firstOrNull { it.layoutId == targetId }?.measure(constraints)
            layout(constraints.maxWidth, constraints.maxHeight) {
                active?.placeRelative(0, 0)
            }
        }
    }
}

@Composable
private fun SearchBinder(
    response: SearchViewResponse?,
    onClick: (SearchEntity.EntityCase, String) -> Unit
) {
    when {
        response?.hitsCount == 0 -> PagingInfoPage(
            title = stringResource(R.string.search_no_results),
            text = stringResource(R.string.search_no_results_desc),
            modifier = Modifier.fillMaxSize()
        )

        response == null -> PagingLoadingPage(modifier = Modifier.fillMaxSize())

        else -> {
            val context = LocalContext.current

            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(
                    items = response.hitsList,
                    key = { index, entity -> "${entity.uri}_$index" }
                ) { _, entity ->
                    val text = remember(entity) {
                        when (entity.entityCase) {
                            SearchEntity.EntityCase.TRACK -> {
                                context.getString(R.string.song_prefix_with_dot) + entity.track.trackArtistsList.joinToString { it.name }
                            }

                            SearchEntity.EntityCase.PLAYLIST -> {
                                when {
                                    entity.playlist.personalized -> context.getString(R.string.playlist_personalized_for_you)
                                    entity.playlist.ownedBySpotify -> context.getString(R.string.playlist_owned_by_spotify)
                                    else -> context.getString(R.string.playlist_prefix)
                                }
                            }

                            SearchEntity.EntityCase.ALBUM -> {
                                context.getString(R.string.album_with_dot)+ entity.album.artistNamesList.joinToString()
                            }

                            SearchEntity.EntityCase.ARTIST -> {
                                context.getString(R.string.artist)
                            }

                            else -> "N/A"
                        }
                    }

                    TwoColumnAndImageBlock(
                        artworkUri = entity.imageUri,
                        title = entity.name,
                        text = text,
                        modifier = Modifier.clickable {
                            onClick(entity.entityCase, entity.uri)
                        }
                    )
                }
            }
        }
    }
}