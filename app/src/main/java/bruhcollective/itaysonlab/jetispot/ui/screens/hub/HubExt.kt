package bruhcollective.itaysonlab.jetispot.ui.screens.hub

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import bruhcollective.itaysonlab.jetispot.R
import bruhcollective.itaysonlab.jetispot.core.objs.hub.HubComponent
import bruhcollective.itaysonlab.jetispot.core.objs.hub.HubResponse
import bruhcollective.itaysonlab.jetispot.ui.ext.compositeSurfaceElevation
import bruhcollective.itaysonlab.jetispot.ui.hub.HubBinder
import bruhcollective.itaysonlab.jetispot.ui.hub.HubScreenDelegate
import bruhcollective.itaysonlab.jetispot.ui.hub.LocalHubScreenDelegate
import bruhcollective.itaysonlab.jetispot.ui.navigation.LocalNavigationController
import bruhcollective.itaysonlab.jetispot.ui.shared.PagingErrorPage
import bruhcollective.itaysonlab.jetispot.ui.shared.PagingLoadingPage
import bruhcollective.itaysonlab.jetispot.ui.theme.LightStatusBarIconsEffect
import bruhcollective.itaysonlab.jetispot.ui.theme.LocalNowPlayingExpanded
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HubScaffold(
    appBarTitle: String,
    state: HubState,
    viewModel: HubScreenDelegate,
    toolbarOptions: ToolbarOptions = ToolbarOptions(),
    reloadFunc: suspend () -> Unit
) {
    val navController = LocalNavigationController.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val scrollBehavior =
        if (toolbarOptions.alwaysVisible) TopAppBarDefaults.exitUntilCollapsedScrollBehavior() else TopAppBarDefaults.pinnedScrollBehavior()

    when (state) {
        is HubState.Loaded -> {
            // Large playlist and artist headers draw dark cover art behind the transparent toolbar
            // and status bar; use light foreground there until content scrolls under the bar.
            val hasImageHeader = state.data.header?.component == HubComponent.LargePlaylistHeader ||
                state.data.header?.component == HubComponent.ArtistHeader
            val overImage by remember(hasImageHeader, toolbarOptions.alwaysVisible, scrollBehavior) {
                derivedStateOf {
                    hasImageHeader && !toolbarOptions.alwaysVisible &&
                        scrollBehavior.state.overlappedFraction <= 0.01f
                }
            }
            val navIconColor by animateColorAsState(
                if (overImage) Color.White else MaterialTheme.colorScheme.onSurface,
                label = "hubNavIconColor"
            )
            LightStatusBarIconsEffect(overImage && !LocalNowPlayingExpanded.current)

            Scaffold(
                topBar = {
                    if (toolbarOptions.big) {
                        LargeTopAppBar(
                            title = {
                                Text(appBarTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            navigationIcon = {
                                IconButton(onClick = { navController.popBackStack(lifecycleOwner) }) {
                                    Icon(Icons.Rounded.ArrowBack, contentDescription = stringResource(R.string.navigate_up))
                                }
                            },
                            colors = TopAppBarDefaults.largeTopAppBarColors(),
                            scrollBehavior = scrollBehavior
                        )
                    } else {
                        TopAppBar(
                            title = {
                                Text(
                                    appBarTitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.alpha(scrollBehavior.state.overlappedFraction)
                                )
                            },
                            navigationIcon = {
                                IconButton(onClick = { navController.popBackStack(lifecycleOwner) }) {
                                    Icon(Icons.Rounded.ArrowBack, contentDescription = stringResource(R.string.navigate_up))
                                }
                            },
                            colors = if (toolbarOptions.alwaysVisible) TopAppBarDefaults.topAppBarColors() else TopAppBarDefaults.topAppBarColors(
                                containerColor = Color.Transparent,
                                navigationIconContentColor = navIconColor,
                                scrolledContainerColor = MaterialTheme.colorScheme.compositeSurfaceElevation(
                                    3.dp
                                )
                            ),
                            scrollBehavior = scrollBehavior
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                contentWindowInsets = WindowInsets(top = 0.dp)
            ) { padding ->
                CompositionLocalProvider(LocalHubScreenDelegate provides viewModel) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxHeight()
                            .let { if (toolbarOptions.alwaysVisible) it.padding(padding) else it }
                    ) {
                        state.data.apply {

                            if (header != null) {
                                item(
                                    key = header.id,
                                    contentType = header.component.javaClass.simpleName,
                                ) {
                                    HubBinder(header)
                                }
                            }
                            items(
                                body,
                                key = { it.id },
                                contentType = { it.component.javaClass.simpleName }) {
                                Box(modifier = Modifier.animateItem()) {
                                    HubBinder(it)
                                }
                            }
                        }
                    }
                }
            }
        }
        is HubState.Error -> PagingErrorPage(
            exception = state.error,
            onReload = { scope.launch { reloadFunc() } },
            modifier = Modifier.fillMaxSize()
        )
        HubState.Loading -> PagingLoadingPage(Modifier.fillMaxSize())
    }
}

sealed class HubState {
    object Loading : HubState()
    class Error(val error: Exception) : HubState()
    class Loaded(val data: HubResponse) : HubState()
}

class ToolbarOptions(
    val big: Boolean = false,
    val alwaysVisible: Boolean = false
)