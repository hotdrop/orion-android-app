package jp.hotdrop.orion.ui

import android.os.SystemClock
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import jp.hotdrop.orion.data.llm.EngineMonitor
import jp.hotdrop.orion.model.AvatarEvent
import jp.hotdrop.orion.model.AvatarPosition
import jp.hotdrop.orion.model.FusionMood
import jp.hotdrop.orion.navigation.OrionDestination
import jp.hotdrop.orion.navigation.OrionNavHost
import jp.hotdrop.orion.navigation.OrionTopLevelDestination
import jp.hotdrop.orion.navigation.navigateToTopLevel
import jp.hotdrop.orion.ui.avatar.AvatarLayer
import jp.hotdrop.orion.ui.avatar.AvatarSpeech
import jp.hotdrop.orion.ui.avatar.AvatarStage
import jp.hotdrop.orion.ui.avatar.LocalAvatarStage
import jp.hotdrop.orion.ui.components.OrionBottomNavigation
import jp.hotdrop.orion.ui.components.OrionHeader
import jp.hotdrop.orion.ui.incoming.IncomingIntelligenceScreen
import jp.hotdrop.orion.ui.incoming.uistate.IncomingIntelligenceUiState
import jp.hotdrop.orion.ui.theme.OrionDeepNavy
import jp.hotdrop.orion.ui.theme.OrionTheme

@Composable
fun OrionRoot(
    unlocked: Boolean,
    modifier: Modifier = Modifier,
    viewModel: OrionViewModel = hiltViewModel(),
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(unlocked, lifecycle, viewModel) {
        if (unlocked) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.foreground()
            }
        }
    }
    val selectedDestination by viewModel.selectedDestination.collectAsStateWithLifecycle()

    val mood by viewModel.avatarMood.collectAsStateWithLifecycle()
    val position by viewModel.avatarPosition.collectAsStateWithLifecycle()
    OrionAppShell(
        avatarPosition = if (unlocked) position else null,
        mood = mood.mood,
        engine = viewModel.engine,
        speech = viewModel.speech,
        onEvent = viewModel::react,
        onAvatarDrop = viewModel::moveAvatar,
        selectedDestination = selectedDestination,
        onDestinationSelected = viewModel::selectDestination,
        modifier = modifier,
    )
}

@Composable
internal fun OrionAppShell(
    avatarPosition: AvatarPosition?,
    mood: FusionMood,
    onEvent: (AvatarEvent) -> Unit,
    onAvatarDrop: (AvatarPosition) -> Unit,
    selectedDestination: OrionTopLevelDestination,
    onDestinationSelected: (OrionTopLevelDestination) -> Unit,
    modifier: Modifier = Modifier,
    engine: EngineMonitor? = null,
    speech: AvatarSpeech? = null,
    navHost: @Composable (NavHostController, Modifier) -> Unit = { navController, contentModifier ->
        OrionNavHost(
            navController = navController,
            // タブ切替でグラフを再生成すると、実行中の診断を持つViewModelまで破棄される。
            startDestination = OrionTopLevelDestination.Incoming,
            modifier = contentModifier,
        )
    },
) {
    val navController = rememberNavController()
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStackEntry?.destination?.route
    val isShowingSecondaryDestination = currentRoute != null && OrionTopLevelDestination.fromRoute(currentRoute) == null
    val currentTopLevelDestination = OrionTopLevelDestination.fromRoute(currentRoute) ?: selectedDestination
    val currentTitle = when (currentRoute) {
        OrionDestination.IMPORT_ROUTE, OrionDestination.REPORT_ROUTE -> "REPORT"
        OrionDestination.ANALYSIS_ROUTE -> "FOCUS ANALYSIS"
        OrionDestination.RECORD_DETAIL_ROUTE -> {
            if (currentBackStackEntry?.arguments?.getString("kind") == "focus") {
                "FOCUS"
            } else {
                "SIGNAL"
            }
        }
        OrionDestination.RECORD_EDIT_ROUTE -> when {
            currentBackStackEntry?.arguments?.getString("kind") == "focus" -> "EDIT FOCUS"
            currentBackStackEntry?.arguments?.getLong("recordId") == 0L -> "NEW SIGNAL"
            else -> "EDIT SIGNAL"
        }
        else -> currentTopLevelDestination.title
    }
    val backPressedDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher

    val stage = remember(onEvent, speech) { AvatarStage(speech, onEvent) }
    SideEffect {
        stage.mood = mood
        stage.unlocked = avatarPosition != null
    }
    var greeted by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = OrionDeepNavy,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            OrionHeader(
                title = currentTitle,
                isShowingBackNavigation = isShowingSecondaryDestination,
                onBackClick = { backPressedDispatcher?.onBackPressed() },
            )
        },
        bottomBar = {
            if (!isShowingSecondaryDestination) {
                OrionBottomNavigation(
                    selectedDestination = currentTopLevelDestination,
                    onDestinationSelected = { destination ->
                        onDestinationSelected(destination)
                        navController.navigateToTopLevel(destination)
                    },
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .pointerInput(stage) {
                    // 操作を消費せず、スクロールやタップの終了から無操作時間を数える。
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.any { it.pressed != it.previousPressed }) {
                                stage.lastActivity = SystemClock.uptimeMillis()
                            }
                        }
                    }
                },
        ) {
            CompositionLocalProvider(LocalAvatarStage provides stage) {
                navHost(navController, Modifier.fillMaxSize())
            }
            if (avatarPosition != null) {
                AvatarLayer(
                    stage = stage,
                    engine = engine,
                    position = avatarPosition,
                    onDrop = onAvatarDrop,
                    system = currentRoute == OrionTopLevelDestination.System.route,
                    report = currentRoute == OrionDestination.IMPORT_ROUTE || currentRoute == OrionDestination.REPORT_ROUTE,
                    welcome = !greeted,
                    reading = isShowingSecondaryDestination,
                )
            }
            // ロック中にもNavHostは初期化するが、出迎えは解除後の一回だけ。
            SideEffect { greeted = avatarPosition != null }
        }
    }
}

@Preview(showBackground = true, heightDp = 852)
@Composable
private fun OrionRootPreview() {
    OrionTheme {
        OrionAppShell(
            avatarPosition = AvatarPosition(),
            mood = FusionMood.NORMAL,
            onEvent = {},
            onAvatarDrop = {},
            selectedDestination = OrionTopLevelDestination.Incoming,
            onDestinationSelected = {},
            navHost = { _, modifier ->
                IncomingIntelligenceScreen(
                    uiState = IncomingIntelligenceUiState(),
                    onImport = {},
                    onOpenDocument = {},
                    modifier = modifier,
                )
            },
        )
    }
}
