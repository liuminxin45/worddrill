package com.worddrill.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.worddrill.app.WordDrillApp
import com.worddrill.app.di.AppContainer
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
        val container = (application as WordDrillApp).container
        if (savedInstanceState == null) incoming = intent
        setContent {
            WordDrillTheme {
                WordDrillShell(container, incoming) { incoming = null }
            }
        }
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
    var shared by remember { mutableStateOf<String?>(null) }
    var file by remember { mutableStateOf<Uri?>(null) }
    val snackbar = remember { SnackbarHostState() }
    // Never re-create a previous round from a stale index after process death.
    val page = if (screen == Page.SESSION && !session.hasRound) Page.HOME else screen
    LaunchedEffect(Unit) {
        if (screen == Page.SESSION && !session.hasRound) screen = Page.HOME
    }

    fun back() {
        when (page) {
            Page.IMPORT -> {
                shared = null
                file = null
                screen = Page.SETTINGS
            }
            Page.SESSION -> session.leave {
                vm.refreshAll()
                screen = Page.HOME
            }
            else -> screen = Page.HOME
        }
    }

    BackHandler(enabled = page != Page.HOME) { back() }
    LaunchedEffect(incoming) {
        val intent = incoming ?: return@LaunchedEffect
        val text = if (intent.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT) else null
        val uri = if (intent.action == Intent.ACTION_VIEW) intent.data?.takeIf { it.scheme == "content" } else null
        if (!text.isNullOrBlank() || uri != null || intent.component?.className?.endsWith("ImportActivity") == true) {
            shared = text
            file = uri
            if (page == Page.SESSION) session.leave { vm.refreshAll(); screen = Page.IMPORT }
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
                            session.start(book.id, mode, count)
                            screen = Page.SESSION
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
                    Page.SESSION -> PracticeSessionScreen(session, ::back)
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}
