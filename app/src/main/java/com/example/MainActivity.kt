package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.domain.DemoSeedData
import com.example.domain.FinTab
import com.example.firebase.AuthManager
import com.example.firebase.configureAppCheck
import com.example.ui.FinSightViewModel
import com.example.ui.components.MarketTickerBar
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CommunityScreen
import com.example.ui.screens.DecisionLabScreen
import com.example.ui.screens.IposScreen
import com.example.ui.screens.MarketsScreen
import com.example.ui.screens.PortfolioScreen
import com.example.ui.theme.FinSightTheme
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val authManager = AuthManager()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // MUST run before setContent() so App Check is installed prior to Firebase AI Logic / Firestore calls
        configureAppCheck(this, intent)

        setContent {
            FinSightRoot(authManager = authManager)
        }
    }
}

private sealed class SessionMode {
    data object Unauthenticated : SessionMode()
    data class Authenticated(val user: FirebaseUser) : SessionMode()
    data class IsolatedDemo(val openJudgeHeadlineImmediately: Boolean) : SessionMode()
}

@Composable
private fun FinSightRoot(authManager: AuthManager) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentUser by remember { mutableStateOf(authManager.currentUser()) }
    var sessionMode by remember {
        mutableStateOf<SessionMode>(
            authManager.currentUser()?.let { SessionMode.Authenticated(it) } ?: SessionMode.Unauthenticated
        )
    }
    var isSigningIn by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    // Observe Firebase Auth state & attempt silent returning-user sign-in once
    LaunchedEffect(Unit) {
        launch {
            authManager.authStateFlow.collect { user ->
                currentUser = user
                if (user != null) {
                    sessionMode = SessionMode.Authenticated(user)
                } else if (sessionMode is SessionMode.Authenticated) {
                    sessionMode = SessionMode.Unauthenticated
                }
            }
        }
        if (currentUser == null) {
            authManager.attemptAutoSignIn(context)
        }
    }

    when (val mode = sessionMode) {
        SessionMode.Unauthenticated -> {
            FinSightTheme(darkTheme = false) {
                AuthScreen(
                    isSigningIn = isSigningIn,
                    authError = authError,
                    onGoogleSignIn = {
                        scope.launch {
                            isSigningIn = true
                            authError = null
                            authManager.onGoogleSignInClicked(context)
                                .onSuccess { user ->
                                    sessionMode = SessionMode.Authenticated(user)
                                }
                                .onFailure { err ->
                                    authError = err.message
                                }
                            isSigningIn = false
                        }
                    },
                    onLaunchJudgeDemo = {
                        sessionMode = SessionMode.IsolatedDemo(openJudgeHeadlineImmediately = true)
                    },
                    onLaunchFiveYearDemo = {
                        sessionMode = SessionMode.IsolatedDemo(openJudgeHeadlineImmediately = false)
                    }
                )
            }
        }

        is SessionMode.Authenticated -> {
            val uid = mode.user.uid
            key(uid) {
                val vm: FinSightViewModel = viewModel(
                    key = "auth_$uid",
                    factory = FinSightViewModel.Factory(
                        context = context,
                        isDemoMode = false,
                        uid = uid,
                        displayName = mode.user.displayName ?: "FinSight Investor",
                        email = mode.user.email
                    )
                )
                FinSightAppShell(
                    viewModel = vm,
                    onExitSession = {
                        scope.launch {
                            authManager.signOut(context)
                            sessionMode = SessionMode.Unauthenticated
                        }
                    }
                )
            }
        }

        is SessionMode.IsolatedDemo -> {
            val demoKey = if (mode.openJudgeHeadlineImmediately) "demo_judge" else "demo_5yr"
            key(demoKey) {
                val vm: FinSightViewModel = viewModel(
                    key = demoKey,
                    factory = FinSightViewModel.Factory(
                        context = context,
                        isDemoMode = true,
                        uid = null,
                        displayName = DemoSeedData.DEMO_ACCOUNT_LABEL,
                        email = "demo@gmail.com"
                    )
                )
                LaunchedEffect(demoKey) {
                    if (mode.openJudgeHeadlineImmediately) {
                        vm.launchJudgeHeadlineDemo(-5.0)
                    } else {
                        vm.selectTab(FinTab.PORTFOLIO)
                    }
                }
                FinSightAppShell(
                    viewModel = vm,
                    onExitSession = {
                        sessionMode = SessionMode.Unauthenticated
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FinSightAppShell(
    viewModel: FinSightViewModel,
    onExitSession: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.bannerMessage) {
        val msg = state.bannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    FinSightTheme(darkTheme = state.darkTheme) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideScreen = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                titleContentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            title = {
                                Column {
                                    Text(
                                        text = "FinSight",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (state.isDemoMode) "Isolated Demo Mode" else "Cloud Synced • ${state.userName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = { viewModel.toggleTheme() },
                                    modifier = Modifier.testTag("toggle_theme_button")
                                ) {
                                    Icon(
                                        imageVector = if (state.darkTheme) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                        contentDescription = "Toggle light or dark theme"
                                    )
                                }
                                IconButton(
                                    onClick = onExitSession,
                                    modifier = Modifier.testTag("sign_out_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Logout,
                                        contentDescription = if (state.isDemoMode) "Exit Demo / Sign In" else "Sign out"
                                    )
                                }
                            }
                        )
                        MarketTickerBar(
                            quotes = state.tickerQuotes,
                            paused = state.tickerPaused,
                            onTogglePause = { viewModel.toggleTickerPause() },
                            onQuoteClick = { q ->
                                DemoSeedData.builtinStocks
                                    .firstOrNull { it.symbol.equals(q.symbol, true) }
                                    ?.let {
                                        viewModel.selectTab(FinTab.MARKETS)
                                        viewModel.openStockDetail(it)
                                    }
                            }
                        )
                    }
                },
                bottomBar = {
                    if (!isWideScreen) {
                        NavigationBar {
                            FinTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = state.activeTab == tab,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { Icon(tabIcon(tab), contentDescription = tab.label) },
                                    label = { Text(tab.label, maxLines = 1) },
                                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (isWideScreen) {
                        NavigationRail(modifier = Modifier.fillMaxHeight()) {
                            FinTab.entries.forEach { tab ->
                                NavigationRailItem(
                                    selected = state.activeTab == tab,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { Icon(tabIcon(tab), contentDescription = tab.label) },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    ) {
                        when (state.activeTab) {
                            FinTab.MARKETS -> MarketsScreen(state = state, viewModel = viewModel)
                            FinTab.PORTFOLIO -> PortfolioScreen(state = state, viewModel = viewModel)
                            FinTab.DECISION_LAB -> DecisionLabScreen(state = state, viewModel = viewModel)
                            FinTab.IPOS -> IposScreen(state = state, viewModel = viewModel)
                            FinTab.COMMUNITY -> CommunityScreen(state = state, viewModel = viewModel)
                        }
                    }
                }
            }
        }
    }
}

private fun tabIcon(tab: FinTab) = when (tab) {
    FinTab.MARKETS -> Icons.AutoMirrored.Filled.ShowChart
    FinTab.PORTFOLIO -> Icons.Filled.AccountBalanceWallet
    FinTab.DECISION_LAB -> Icons.Filled.Science
    FinTab.IPOS -> Icons.Filled.RocketLaunch
    FinTab.COMMUNITY -> Icons.Filled.Forum
}
