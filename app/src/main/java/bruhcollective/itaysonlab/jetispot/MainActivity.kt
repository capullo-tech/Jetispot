package bruhcollective.itaysonlab.jetispot

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.navigation.ModalBottomSheetLayout
import androidx.compose.material.navigation.rememberBottomSheetNavigator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
import bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.LocalMiniplayerProgressOverlay
import bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.MiniplayerProgressOverlay
import bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.MiniplayerProgressView
import bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.NowPlayingScreen
import bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.NowPlayingSheetState
import bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.rememberNowPlayingSheetState
import bruhcollective.itaysonlab.jetispot.ui.theme.ApplicationTheme
import bruhcollective.itaysonlab.jetispot.ui.theme.LocalNowPlayingExpanded
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

private val BottomNavHeight = 80.dp
private val MiniplayerHeight = 72.dp

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var sessionManager: SpSessionManager

    @Inject
    lateinit var authManager: SpAuthManager

    @Inject
    lateinit var playerServiceManager: SpPlayerServiceManager

    private var provider: (() -> NavController)? = null
    private var openPlayerRequestId by mutableIntStateOf(0)
    private var progressOverlay: MiniplayerProgressOverlay? = null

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
        playerServiceManager.setCollapsedProgressListener(null)
        progressOverlay = null
        provider = null
        super.onDestroy()
    }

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

        val root = FrameLayout(this)
        val composeView = ComposeView(this)
        val progressView = MiniplayerProgressView(this).apply {
            visibility = View.GONE
        }
        val overlay = MiniplayerProgressOverlay(progressView).also {
            progressOverlay = it
            it.setProgress(playerServiceManager.playbackProgressRange.floatValue)
        }
        playerServiceManager.setCollapsedProgressListener { range ->
            overlay.setProgress(range)
        }

        composeView.setContent {
            ApplicationTheme {
                CompositionLocalProvider(LocalMiniplayerProgressOverlay provides overlay) {
                    AppShell(
                        sessionManager = sessionManager,
                        authManager = authManager,
                        playerServiceManager = playerServiceManager,
                        openPlayerRequestIdProvider = { openPlayerRequestId },
                        onRegisterNavProvider = { provider = it },
                    )
                }
            }
        }

        root.addView(
            composeView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        )
        root.addView(
            progressView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
            )
        )
        setContentView(root)
    }
}

@Composable
private fun AppShell(
    sessionManager: SpSessionManager,
    authManager: SpAuthManager,
    playerServiceManager: SpPlayerServiceManager,
    openPlayerRequestIdProvider: () -> Int,
    onRegisterNavProvider: ((() -> NavController)?) -> Unit,
) {
    val sheetState = rememberNowPlayingSheetState()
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

    var queueOpened by remember { mutableStateOf(false) }
    var lyricsOpened by remember { mutableStateOf(false) }

    DisposableEffect(navController) {
        onRegisterNavProvider { navController }
        onDispose { onRegisterNavProvider(null) }
    }

    NowPlayingBackHandler(
        sheetState = sheetState,
        queueOpened = queueOpened,
        setQueueOpened = { queueOpened = it },
        lyricsOpened = lyricsOpened,
        setLyricsOpened = { lyricsOpened = it },
    )

    CompositionLocalProvider(
        LocalNavigationController provides lambdaNavController,
        LocalPlayerServiceManager provides playerServiceManager,
    ) {
        ModalBottomSheetLayout(bottomSheetNavigator = bottomSheetNavigator) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                val navBarHeightDp =
                    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

                AppContentHost(
                    navController = navController,
                    sessionManager = sessionManager,
                    authManager = authManager,
                    playerServiceManager = playerServiceManager,
                    selectedTabState = selectedTabState,
                    onSelectTab = onSelectTab,
                    sheetState = sheetState,
                    navBarHeightDp = navBarHeightDp,
                )

                NowPlayingOverlayHost(
                    navController = navController,
                    playerServiceManager = playerServiceManager,
                    sheetState = sheetState,
                    navBarHeightDp = navBarHeightDp,
                    openPlayerRequestIdProvider = openPlayerRequestIdProvider,
                    queueOpened = queueOpened,
                    setQueueOpened = { queueOpened = it },
                    lyricsOpened = lyricsOpened,
                    setLyricsOpened = { lyricsOpened = it },
                    hideProgressOverlay = bottomSheetNavigator.navigatorSheetState.isVisible,
                )

                MainBottomNavigationBar(
                    navController = navController,
                    selectedTabState = selectedTabState,
                    onSelectTab = onSelectTab,
                    navBarHeightDp = navBarHeightDp,
                    sheetProgress = sheetState::progress,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}

@Composable
private fun AppContentHost(
    navController: NavHostController,
    sessionManager: SpSessionManager,
    authManager: SpAuthManager,
    playerServiceManager: SpPlayerServiceManager,
    selectedTabState: State<Screen>,
    onSelectTab: (Screen) -> Unit,
    sheetState: NowPlayingSheetState,
    navBarHeightDp: Dp,
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val hideChrome = currentRoute == null || currentRoute in Screen.hideNavigationBar
    val isPlayerVisible by remember(playerServiceManager, hideChrome) {
        derivedStateOf {
            !hideChrome && playerServiceManager.playbackState.value != SpPlayerServiceManager.PlaybackState.Idle
        }
    }
    val bottomPadding = when {
        hideChrome -> 0.dp
        isPlayerVisible -> BottomNavHeight + MiniplayerHeight + navBarHeightDp
        else -> BottomNavHeight + navBarHeightDp
    }

    CompositionLocalProvider(LocalNowPlayingExpanded provides sheetState.isPastHalfway) {
        AppNavigation(
            navController = navController,
            sessionManager = sessionManager,
            authManager = authManager,
            playerServiceManager = playerServiceManager,
            selectedTabState = selectedTabState,
            onSelectTab = onSelectTab,
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    if (!sheetState.isExpanded) {
                        drawContent()
                    }
                }
                .padding(bottom = bottomPadding)
        )
    }
}

@Composable
private fun NowPlayingOverlayHost(
    navController: NavHostController,
    playerServiceManager: SpPlayerServiceManager,
    sheetState: NowPlayingSheetState,
    navBarHeightDp: Dp,
    openPlayerRequestIdProvider: () -> Int,
    queueOpened: Boolean,
    setQueueOpened: (Boolean) -> Unit,
    lyricsOpened: Boolean,
    setLyricsOpened: (Boolean) -> Unit,
    hideProgressOverlay: Boolean,
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val hidePlayerForRoute =
        currentRoute == Screen.Authorization.route || currentRoute == Screen.CoreLoading.route
    val isVisible by remember(playerServiceManager, hidePlayerForRoute) {
        derivedStateOf {
            !hidePlayerForRoute && playerServiceManager.playbackState.value != SpPlayerServiceManager.PlaybackState.Idle
        }
    }

    val openPlayerRequestId = openPlayerRequestIdProvider()
    var handledOpenPlayerRequestId by remember { mutableIntStateOf(0) }
    LaunchedEffect(openPlayerRequestId, isVisible) {
        if (openPlayerRequestId > handledOpenPlayerRequestId && isVisible) {
            handledOpenPlayerRequestId = openPlayerRequestId
            sheetState.expand()
        }
    }

    if (!isVisible) return

    val density = LocalDensity.current
    val peekHeightPx = with(density) { (BottomNavHeight + MiniplayerHeight + navBarHeightDp).toPx() }
    val flingBehavior = AnchoredDraggableDefaults.flingBehavior(
        state = sheetState.draggableState,
        positionalThreshold = { distance -> distance * 0.25f },
        animationSpec = NowPlayingSheetState.sheetSnapAnimationSpec,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                if (size.height > 0) {
                    sheetState.updateAnchors(size.height.toFloat(), peekHeightPx)
                }
            }
            .graphicsLayer {
                translationY = sheetState.offsetPx()
            }
            .anchoredDraggable(
                state = sheetState.draggableState,
                orientation = Orientation.Vertical,
                enabled = !queueOpened && !lyricsOpened,
                flingBehavior = flingBehavior,
            )
    ) {
        NowPlayingScreen(
            sheetState = sheetState,
            queueOpened = queueOpened,
            setQueueOpened = setQueueOpened,
            lyricsOpened = lyricsOpened,
            setLyricsOpened = setLyricsOpened,
            hideProgressOverlay = hideProgressOverlay,
        )
    }
}

@Composable
private fun NowPlayingBackHandler(
    sheetState: NowPlayingSheetState,
    queueOpened: Boolean,
    setQueueOpened: (Boolean) -> Unit,
    lyricsOpened: Boolean,
    setLyricsOpened: (Boolean) -> Unit,
) {
    val backPressedDispatcherOwner = LocalOnBackPressedDispatcherOwner.current
    val scope = rememberCoroutineScope()
    val isExpanded = sheetState.isExpanded

    DisposableEffect(backPressedDispatcherOwner, scope, isExpanded, queueOpened, lyricsOpened) {
        val callback = backPressedDispatcherOwner?.onBackPressedDispatcher?.addCallback(
            owner = backPressedDispatcherOwner,
            enabled = lyricsOpened || queueOpened || isExpanded,
        ) {
            when {
                lyricsOpened -> setLyricsOpened(false)
                queueOpened -> setQueueOpened(false)
                else -> scope.launch { sheetState.collapse() }
            }
        }

        onDispose {
            callback?.remove()
        }
    }
}

@Composable
private fun MainBottomNavigationBar(
    navController: NavHostController,
    selectedTabState: State<Screen>,
    onSelectTab: (Screen) -> Unit,
    navBarHeightDp: Dp,
    sheetProgress: () -> Float,
    modifier: Modifier = Modifier,
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    if (currentRoute == null || currentRoute in Screen.hideNavigationBar) return
    val selectedTab = selectedTabState.value
    val density = LocalDensity.current
    val maxSlidePx = with(density) { (BottomNavHeight + navBarHeightDp).toPx() }

    NavigationBar(
        modifier = modifier
            .graphicsLayer {
                translationY = maxSlidePx * sheetProgress()
            }
            .background(
                MaterialTheme.colorScheme.compositeSurfaceElevation(3.dp)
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