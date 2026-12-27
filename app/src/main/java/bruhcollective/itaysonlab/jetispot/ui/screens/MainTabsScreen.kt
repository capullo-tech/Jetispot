package bruhcollective.itaysonlab.jetispot.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalFocusManager
import bruhcollective.itaysonlab.jetispot.core.api.SpInternalApi
import bruhcollective.itaysonlab.jetispot.ui.screens.dac.DacRendererScreen
import bruhcollective.itaysonlab.jetispot.ui.screens.search.SearchScreen
import bruhcollective.itaysonlab.jetispot.ui.screens.yourlibrary2.YourLibraryContainerScreen
import com.spotify.dac.api.v1.proto.DacResponse

@Composable
fun MainTabsScreen(
    selectedTabState: State<Screen>,
    onSelectTab: (Screen) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val visitedTabs = remember { mutableStateListOf(selectedTabState.value) }

    LaunchedEffect(Unit) {
        snapshotFlow { selectedTabState.value }.collect { tab ->
            focusManager.clearFocus()
            if (tab !in visitedTabs) {
                visitedTabs.add(tab)
            }
        }
    }

    TabsBackHandler(
        selectedTabState = selectedTabState,
        onSelectTab = onSelectTab
    )

    Layout(
        content = {
            visitedTabs.forEach { tab ->
                key(tab) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .layoutId(tab)
                    ) {
                        TabContent(tab)
                    }
                }
            }
        },
        modifier = Modifier.fillMaxSize()
    ) { measurables, constraints ->
        val activeTab = selectedTabState.value
        val activePlaceable = measurables
            .firstOrNull { it.layoutId == activeTab }
            ?.measure(constraints)
        layout(constraints.maxWidth, constraints.maxHeight) {
            activePlaceable?.placeRelative(0, 0)
        }
    }
}

@Composable
private fun TabsBackHandler(
    selectedTabState: State<Screen>,
    onSelectTab: (Screen) -> Unit,
) {
    val isNotHome by remember(selectedTabState) {
        derivedStateOf { selectedTabState.value != Screen.Feed }
    }
    BackHandler(enabled = isNotHome) {
        onSelectTab(Screen.Feed)
    }
}

@Composable
private fun TabContent(tab: Screen) {
    when (tab) {
        Screen.Feed -> {
            val loader = remember<suspend SpInternalApi.(String) -> DacResponse> {
                { getDacHome(SpInternalApi.buildDacRequestForHome(it)) }
            }
            DacRendererScreen(
                title = "",
                fullscreen = true,
                loader = loader,
                cacheKey = "dac_home"
            )
        }
        Screen.Search -> SearchScreen()
        Screen.Library -> YourLibraryContainerScreen()
        else -> Unit
    }
}
