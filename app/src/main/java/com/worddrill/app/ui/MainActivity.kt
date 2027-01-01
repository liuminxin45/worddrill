package com.worddrill.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.worddrill.app.WordDrillApp
import com.worddrill.app.di.AppContainer
import com.worddrill.app.domain.model.PracticeMode
import com.worddrill.app.ui.practice.QuietModePrompt
import com.worddrill.app.ui.practice.openQuietSettings
import com.worddrill.app.ui.practice.shouldOfferQuietMode
import com.worddrill.app.ui.practice.PracticeSessionScreen
import com.worddrill.app.ui.practice.PracticeSessionViewModel
import com.worddrill.app.ui.screens.*
import com.worddrill.app.ui.theme.WordDrillTheme
import com.worddrill.app.ui.theme.WordDrillThemeTokens

private enum class Page { HOME, SETTINGS, IMPORT, SESSION }

class MainActivity : ComponentActivity() {
    private var incoming by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        immersive()
        val container = (application as WordDrillApp).container
        if (savedInstanceState == null) incoming = intent
        setContent {
            WordDrillTheme {
                WordDrillShell(container, incoming) { incoming = null }
                com.worddrill.app.daily.SummaryConsent()
            }
        }
    }

    private fun immersive() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) immersive()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incoming = intent
    }

    // Legacy launchers may still reference these actions after upgrading.
    companion object {
        const val EXTRA_OPEN_REVIEW = "open_review"
        const val EXTRA_OPEN_ROUTE = "open_route"
        const val EXTRA_WIDGET_ACTION = "widget_action"
        const val WIDGET_ACTION_DAILY_PACK = "daily_pack"
        const val WIDGET_ACTION_HOME = "home"
        const val WIDGET_ACTION_FLASHCARD = "flashcard"
    }
}

@Composable
private fun WordDrillShell(container: AppContainer, incoming: Intent?, consumed: () -> Unit) {
    val vm: MainViewModel = viewModel(factory = MainViewModel.Factory(container))
    val session: PracticeSessionViewModel = viewModel(factory = PracticeSessionViewModel.Factory(container))
    val state by vm.uiState.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf(Page.HOME) }
    var count by rememberSaveable { mutableIntStateOf(100) }
    var shared by rememberSaveable { mutableStateOf<String?>(null) }
    var file by rememberSaveable { mutableStateOf<Uri?>(null) }
    var exitTarget by rememberSaveable { mutableStateOf<Page?>(null) }
    val context = LocalContext.current
    var pendingMode by rememberSaveable { mutableStateOf<PracticeMode?>(null) }
    var pendingBook by rememberSaveable { mutableLongStateOf(-1L) }
    var pendingCount by rememberSaveable { mutableIntStateOf(100) }
    var openingQuietSettings by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    // Never re-create a previous round from a stale index after process death.
    val page = if (screen == Page.SESSION && !session.hasRound) Page.HOME else screen
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(page, lifecycle) {
        if (page == Page.HOME) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                kotlinx.coroutines.delay(30_000L)
                vm.refreshMemory()
            }
        }
    }
    LaunchedEffect(Unit) {
        if (screen == Page.SESSION && !session.hasRound) {
            screen = Page.HOME
            exitTarget = null
        }
    }

    fun cancelPendingStart() {
        pendingMode = null
        pendingBook = -1
        openingQuietSettings = false
    }

    fun beginPendingStudy() {
        val mode = pendingMode ?: return
        val book = pendingBook
        cancelPendingStart()
        if (screen != Page.HOME || book < 0) return
        session.start(book, mode, pendingCount)
        screen = Page.SESSION
    }

    val quietSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (openingQuietSettings) beginPendingStudy()
    }

    fun requestStudy(bookId: Long, mode: PracticeMode) {
        pendingBook = bookId
        pendingMode = mode
        pendingCount = count
        if (!shouldOfferQuietMode(context)) beginPendingStudy()
    }

    fun leaveFor(target: Page) {
        session.leave {
            exitTarget = null
            vm.refreshAll()
            screen = target
        }
    }

    fun requestExit(target: Page) {
        if (session.needsExitConfirmation) {
            session.pauseQuestion()
            exitTarget = target
        } else leaveFor(target)
    }

    fun resumeStudy() {
        exitTarget = null
        shared = null
        file = null
    }

    fun back() {
        when (page) {
            Page.IMPORT -> {
                shared = null
                file = null
                screen = Page.SETTINGS
            }
            Page.SESSION -> requestExit(Page.HOME)
            else -> screen = Page.HOME
        }
    }

    BackHandler(enabled = page != Page.HOME) { back() }
    LaunchedEffect(incoming) {
        val intent = incoming ?: return@LaunchedEffect
        val text = if (intent.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT) else null
        val uri = if (intent.action == Intent.ACTION_VIEW) intent.data?.takeIf { it.scheme == "content" } else null
        if (!text.isNullOrBlank() || uri != null || intent.component?.className?.endsWith("ImportActivity") == true) {
            cancelPendingStart()
            shared = text
            file = uri
            if (page == Page.SESSION) requestExit(Page.IMPORT)
            else screen = Page.IMPORT
        }
        consumed()
    }
    LaunchedEffect(state.noticeMessage) {
        val msg = state.noticeMessage ?: return@LaunchedEffect
        snackbar.showSnackbar(msg, duration = SnackbarDuration.Short)
        vm.consumeNotice()
    }
    Surface(Modifier.fillMaxSize(), color = WordDrillThemeTokens.palette.bg) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 580.dp).fillMaxSize()) {
                when (page) {
                    Page.HOME -> PracticeScreen(state, count, { count = it }, { screen = Page.SETTINGS }) { mode ->
                        state.selectedBook?.let { book ->
                            requestStudy(book.id, mode)
                        }
                    }
                    Page.SETTINGS -> MineScreen(
                        container, state, ::back, vm::selectBook, { screen = Page.IMPORT },
                        vm::refreshAll, vm::showNotice,
                    )
                    Page.IMPORT -> ImportScreen(
                        container, state.books, shared, file, ::back,
                        onImported = { id, message ->
                            container.settingsStore.setSelectedBookId(id)
                            vm.refreshAll()
                            vm.showNotice(message)
                            shared = null
                            file = null
                            screen = Page.HOME
                        },
                        onNotice = vm::showNotice,
                    )
                    Page.SESSION -> PracticeSessionScreen(session, ::back, paused = exitTarget != null)
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
            if (page == Page.HOME && pendingMode != null && !openingQuietSettings) {
                QuietModePrompt(
                    onEnable = {
                        openingQuietSettings = true
                        if (!openQuietSettings(context) { quietSettings.launch(it) }) {
                            beginPendingStudy()
                        }
                    },
                    onStart = ::beginPendingStudy,
                    onDismiss = ::cancelPendingStart,
                )
            }
            val target = exitTarget
            if (page == Page.SESSION && target != null) {
                AlertDialog(
                    onDismissRequest = ::resumeStudy,
                    title = { Text("退出本次练习？") },
                    text = {
                        Text(if (target == Page.IMPORT) "已答记录保留。退出后将打开导入词库。"
                            else "已答记录保留，未答的词不计入本次练习。")
                    },
                    confirmButton = {
                        TextButton(onClick = { leaveFor(target) }) {
                            Text("确认退出", color = WordDrillThemeTokens.palette.wrong)
                        }
                    },
                    dismissButton = { Button(onClick = ::resumeStudy) { Text("继续练习") } },
                )
            }
        }
    }
}
