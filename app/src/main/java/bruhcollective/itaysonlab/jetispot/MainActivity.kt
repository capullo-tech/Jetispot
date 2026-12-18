package bruhcollective.itaysonlab.jetispot

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.BottomSheetScaffold
import androidx.compose.material.BottomSheetValue
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.rememberBottomSheetScaffoldState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import bruhcollective.itaysonlab.jetispot.core.SpAuthManager
import bruhcollective.itaysonlab.jetispot.core.SpPlayerServiceManager
import bruhcollective.itaysonlab.jetispot.core.SpSessionManager
import bruhcollective.itaysonlab.jetispot.ui.AppNavigation
import bruhcollective.itaysonlab.jetispot.ui.ext.compositeSurfaceElevation
import bruhcollective.itaysonlab.jetispot.ui.hub.LocalPlayerServiceManager
import bruhcollective.itaysonlab.jetispot.ui.navigation.LocalNavigationController
import bruhcollective.itaysonlab.jetispot.ui.navigation.NavigationController
import bruhcollective.itaysonlab.jetispot.ui.screens.Screen
import bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.NowPlayingScreen
import bruhcollective.itaysonlab.jetispot.ui.theme.ApplicationTheme
import bruhcollective.itaysonlab.jetispot.ui.theme.LocalNowPlayingExpanded
import androidx.compose.material.navigation.ModalBottomSheetLayout
import androidx.compose.material.navigation.rememberBottomSheetNavigator
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var sessionManager: SpSessionManager

    @Inject
    lateinit var authManager: SpAuthManager

    @Inject
    lateinit var playerServiceManager: SpPlayerServiceManager

    private var provider: (() -> NavController)? = null
    private var openPlayerRequestId by mutableStateOf(0)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("openPlayer", false)) {
            openPlayerRequestId++
        }
    }

    override fun onStart() {
        super.onStart()
        playerServiceManager.setProgressPollingActive(true)
    }

    override fun onStop() {
        playerServiceManager.setProgressPollingActive(false)
        super.onStop()
    }

    override fun onDestroy() {
        provider = null
        super.onDestroy()
    }

    @OptIn(
        ExperimentalMaterialApi::class,
        ExperimentalAnimationApi::class
    )
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        super.onCreate(savedInstanceState)

        if (intent?.getBooleanExtra("openPlayer", false) == true) {
            openPlayerRequestId++
        }

        if (sessionManager.hasStoredCredentials()) {
            playerServiceManager.restoreLastPlayback()
        }

        setContent {
            ApplicationTheme {
                val backPressedDispatcherOwner = LocalOnBackPressedDispatcherOwner.current
                // remembers
                val scope = rememberCoroutineScope()
                val bsState = rememberBottomSheetScaffoldState()

                val bottomSheetNavigator = rememberBottomSheetNavigator()
                val navController = rememberNavController(bottomSheetNavigator)
                val lambdaNavController = remember(navController) {
                    NavigationController { navController }
                }
                val selectedTabState = rememberSaveable { mutableStateOf(Screen.Feed) }
                val onSelectTab: (Screen) -> Unit = remember(navController, selectedTabState) {
                    { screen ->
                        selectedTabState.value = screen
                        if (navController.currentDestination?.route != Screen.Feed.route) {
                            val popped = navController.popBackStack(
                                Screen.Feed.route,
                                inclusive = false
                            )
                            if (!popped) {
                                navController.navigate(Screen.Feed.route) {
                                    popUpTo(Screen.NavGraph.route)
                                    launchSingleTop = true
                                }
                            }
                        }
                    }
                }

                val navBarHeightDp =
                    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = navBackStackEntry?.destination?.route
                val hidePlayerForRoute = currentRoute == Screen.Authorization.route || currentRoute == Screen.CoreLoading.route

                val bsVisible =
                    !hidePlayerForRoute && playerServiceManager.playbackState.value != SpPlayerServiceManager.PlaybackState.Idle

                var handledOpenPlayerRequestId by remember { mutableStateOf(0) }
                LaunchedEffect(openPlayerRequestId, bsVisible) {
                    if (openPlayerRequestId > handledOpenPlayerRequestId && bsVisible) {
                        handledOpenPlayerRequestId = openPlayerRequestId
                        bsState.bottomSheetState.expand()
                    }
                }
                val bsPeek by animateDpAsState(
                    if (bsVisible) 80.dp + 72.dp + navBarHeightDp else 0.dp, label = ""
                )

                var bsQueueOpened by remember { mutableStateOf(false) }
                var bsLyricsOpened by remember { mutableStateOf(false) }

                // lambdas
                val bsOffset = {
                    val state = bsState.bottomSheetState

                    when {
                        state.currentValue == BottomSheetValue.Collapsed && state.targetValue == BottomSheetValue.Collapsed -> 0f
                        state.currentValue == BottomSheetValue.Expanded && state.targetValue == BottomSheetValue.Expanded -> 1f
                        state.targetValue == BottomSheetValue.Expanded -> state.progress
                        state.targetValue == BottomSheetValue.Collapsed -> 1f - state.progress
                        else -> state.progress
                    }
                }

                DisposableEffect(
                    backPressedDispatcherOwner,
                    scope,
                    bsState.bottomSheetState.isExpanded,
                    bsQueueOpened,
                    bsLyricsOpened
                ) {
                    val callback = backPressedDispatcherOwner?.onBackPressedDispatcher?.addCallback(
                        owner = backPressedDispatcherOwner,
                        enabled = bsLyricsOpened || bsQueueOpened || bsState.bottomSheetState.isExpanded,
                    ) {
                        if (bsLyricsOpened) {
                            bsLyricsOpened = false
                        } else if (bsQueueOpened) {
                            bsQueueOpened = false
                        } else {
                            scope.launch {
                                bsState.bottomSheetState.collapse()
                            }
                        }
                    }

                    onDispose {
                        callback?.remove()
                    }
                }

                DisposableEffect(navController) {
                    provider = { navController }

                    onDispose {
                        provider = null
                    }
                }

                val nowPlayingExpanded by remember {
                    derivedStateOf { bsOffset() > 0.5f }
                }

                CompositionLocalProvider(
                    LocalNavigationController provides lambdaNavController,
                    LocalNowPlayingExpanded provides nowPlayingExpanded,
                    LocalPlayerServiceManager provides playerServiceManager,
                ) {
                    ModalBottomSheetLayout(bottomSheetNavigator = bottomSheetNavigator) {
                        Scaffold(
                            bottomBar = {
                                MainBottomNavigationBar(
                                    navController = navController,
                                    selectedTabState = selectedTabState,
                                    onSelectTab = onSelectTab,
                                    navBarHeightDp = navBarHeightDp,
                                    bsOffset = bsOffset
                                )
                            }
                        ) { _ ->
                            BottomSheetScaffold(
                                sheetContent = {
                                    NowPlayingScreen(
                                        bottomSheetState = bsState.bottomSheetState,
                                        bsOffset = bsOffset,
                                        queueOpened = bsQueueOpened,
                                        setQueueOpened = { bsQueueOpened = it },
                                        lyricsOpened = bsLyricsOpened,
                                        setLyricsOpened = { bsLyricsOpened = it }
                                    )
                                },
                                scaffoldState = bsState,
                                sheetPeekHeight = bsPeek,
                                backgroundColor = MaterialTheme.colorScheme.surface,
                                sheetBackgroundColor = Color.Transparent,
                                sheetGesturesEnabled = !bsQueueOpened && !bsLyricsOpened
                            ) { innerScaffoldPadding ->
                                AppNavigation(
                                    navController = navController,
                                    sessionManager = sessionManager,
                                    authManager = authManager,
                                    playerServiceManager = playerServiceManager,
                                    selectedTabState = selectedTabState,
                                    onSelectTab = onSelectTab,
                                    modifier = Modifier
                                        .padding(innerScaffoldPadding)
                                        .padding(bottom = if (bsVisible) 0.dp else 80.dp + navBarHeightDp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MainBottomNavigationBar(
    navController: NavHostController,
    selectedTabState: State<Screen>,
    onSelectTab: (Screen) -> Unit,
    navBarHeightDp: Dp,
    bsOffset: () -> Float,
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    if (currentRoute == null || currentRoute in Screen.hideNavigationBar) return
    val selectedTab = selectedTabState.value

    NavigationBar(
        modifier = Modifier
            .offset {
                IntOffset(
                    0,
                    ((80.dp + navBarHeightDp).toPx() * bsOffset()).toInt()
                )
            }
            .background(
                MaterialTheme.colorScheme.compositeSurfaceElevation(
                    3.dp
                )
            )
    ) {
        Screen.showInBottomNavigation.forEach { (screen, icon) ->
            NavigationBarItem(
                icon = {
                    Icon(
                        icon,
                        contentDescription = stringResource(screen.title)
                    )
                },
                label = { Text(stringResource(screen.title)) },
                alwaysShowLabel = false,
                selected = currentRoute == Screen.Feed.route && selectedTab == screen,
                onClick = { onSelectTab(screen) }
            )
        }
    }
}