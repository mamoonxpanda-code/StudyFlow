package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.configureAppCheck
import com.example.data.local.StudyFlowDatabase
import com.example.data.remote.FirestoreCloudSyncManager
import com.example.data.repository.StudyFlowRepository
import com.example.domain.SmartLecturePlannerEngine
import com.example.ui.auth.StudyFlowAuthScreen
import com.example.ui.auth.StudyFlowSplashScreen
import com.example.ui.auth.signOutStudyFlow
import com.example.ui.screens.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.StudyFlowViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            StudyFlowRoot()
        }
    }
}

private data class MainNavTab(
    val index: Int,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val StudyFlowTabs = listOf(
    MainNavTab(0, "Home", Icons.Rounded.Home, Icons.Outlined.Home, "nav_tab_home"),
    MainNavTab(1, "Syllabus", Icons.Rounded.MenuBook, Icons.Outlined.MenuBook, "nav_tab_syllabus"),
    MainNavTab(2, "Planner", Icons.Rounded.AutoGraph, Icons.Outlined.AutoGraph, "nav_tab_planner"),
    MainNavTab(3, "Calendar", Icons.Rounded.CalendarMonth, Icons.Outlined.CalendarMonth, "nav_tab_calendar"),
    MainNavTab(4, "More", Icons.Rounded.GridView, Icons.Outlined.GridView, "nav_tab_more")
)

@Composable
fun StudyFlowRoot() {
    var showSplash by remember { mutableStateOf(true) }
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    StudyFlowTheme {
        Crossfade(
            targetState = showSplash,
            animationSpec = tween(420),
            label = "splash_transition"
        ) { splash ->
            if (splash) {
                StudyFlowSplashScreen(onFinished = { showSplash = false })
            } else {
                val user = currentUser
                if (user == null) {
                    StudyFlowAuthScreen(
                        onAuthSuccess = { currentUser = Firebase.auth.currentUser }
                    )
                } else {
                    val uid = user.uid
                    key(uid) {
                        StudyFlowAuthenticatedShell(
                            currentUserId = uid,
                            displayName = user.displayName ?: "Scholar",
                            email = user.email ?: "",
                            photoUrl = user.photoUrl?.toString() ?: ""
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StudyFlowAuthenticatedShell(
    currentUserId: String,
    displayName: String,
    email: String,
    photoUrl: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: StudyFlowViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val firestore = FirebaseFirestore.getInstance(databaseId)
                val localDb = StudyFlowDatabase.getInstance(app)
                val syncManager = FirestoreCloudSyncManager(firestore, localDb)
                val repo = StudyFlowRepository(localDb, syncManager)
                val planner = SmartLecturePlannerEngine(repo)
                StudyFlowViewModel(
                    repository = repo,
                    plannerEngine = planner,
                    currentUserId = currentUserId,
                    initialDisplayName = displayName,
                    initialEmail = email,
                    initialPhotoUrl = photoUrl
                )
            }
        }
    )

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            viewModel.clearMessages()
        }
    }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var moreSubScreen by rememberSaveable { mutableStateOf(MoreDestination.HUB) }

    StudyFlowTheme(variant = state.themeVariant) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            val useNavRail = maxWidth >= 680.dp

            // If inside a More sub-screen, show full sub-screen with smooth slide transition
            if (selectedTab == 4 && moreSubScreen != MoreDestination.HUB) {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    contentWindowInsets = WindowInsets.safeDrawing
                ) { innerPadding ->
                    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        AnimatedContent(
                            targetState = moreSubScreen,
                            transitionSpec = {
                                (fadeIn(tween(220)) + slideInHorizontally { it / 8 }) togetherWith
                                    (fadeOut(tween(180)) + slideOutHorizontally { -it / 8 })
                            },
                            label = "more_sub_transition"
                        ) { dest ->
                            when (dest) {
                                MoreDestination.GEMINI_ASSISTANT -> GeminiAssistantScreen(
                                    studyState = state,
                                    onSaveNote = { title, content, subjectId ->
                                        viewModel.saveNote(
                                            existing = null,
                                            title = title,
                                            content = content,
                                            subjectId = subjectId,
                                            chapterId = "",
                                            lectureId = ""
                                        )
                                    },
                                    onBack = { moreSubScreen = MoreDestination.HUB }
                                )
                                MoreDestination.REVISIONS -> RevisionCenterScreen(
                                    state = state,
                                    viewModel = viewModel,
                                    onBack = { moreSubScreen = MoreDestination.HUB }
                                )
                                MoreDestination.ANALYTICS -> StudyAnalyticsScreen(
                                    state = state,
                                    viewModel = viewModel,
                                    onBack = { moreSubScreen = MoreDestination.HUB }
                                )
                                MoreDestination.NOTES -> NotesBookmarksScreen(
                                    state = state,
                                    viewModel = viewModel,
                                    onBack = { moreSubScreen = MoreDestination.HUB }
                                )
                                MoreDestination.SEMESTERS -> SemesterManagerScreen(
                                    state = state,
                                    viewModel = viewModel,
                                    onOpenAnalytics = { moreSubScreen = MoreDestination.ANALYTICS },
                                    onBack = { moreSubScreen = MoreDestination.HUB }
                                )
                                MoreDestination.SETTINGS -> SettingsProfileScreen(
                                    state = state,
                                    viewModel = viewModel,
                                    onSignOut = {
                                        signOutStudyFlow(credentialManager, scope)
                                    },
                                    onBack = { moreSubScreen = MoreDestination.HUB }
                                )
                                MoreDestination.HUB -> Unit
                            }
                        }
                    }
                }
            } else if (useNavRail) {
                // Tablet / Foldable Adaptive NavigationRail layout
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                ) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = TextPrimary
                    ) {
                        Spacer(Modifier.height(16.dp))
                        StudyFlowTabs.forEach { tab ->
                            val selected = selectedTab == tab.index
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    selectedTab = tab.index
                                    if (tab.index == 4) moreSubScreen = MoreDestination.HUB
                                },
                                icon = {
                                    Icon(
                                        if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.background,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        modifier = Modifier.weight(1f)
                    ) { pad ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(pad)
                                .widthIn(max = 760.dp)
                                .align(Alignment.CenterVertically)
                        ) {
                            MainTabBody(
                                selectedTab = selectedTab,
                                state = state,
                                viewModel = viewModel,
                                onSelectTab = { selectedTab = it },
                                onOpenMoreSub = { sub ->
                                    selectedTab = 4
                                    moreSubScreen = sub
                                }
                            )
                        }
                    }
                }
            } else {
                // Standard Mobile Bottom NavigationBar layout
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 8.dp
                        ) {
                            StudyFlowTabs.forEach { tab ->
                                val selected = selectedTab == tab.index
                                val iconScale by animateFloatAsState(
                                    targetValue = if (selected) 1.14f else 1f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMedium
                                    ),
                                    label = "nav_scale_${tab.index}"
                                )
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        selectedTab = tab.index
                                        if (tab.index == 4) moreSubScreen = MoreDestination.HUB
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label,
                                            modifier = Modifier.scale(iconScale)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = ElectricBlueBright,
                                        selectedTextColor = ElectricBlueBright,
                                        indicatorColor = ElectricBlue.copy(alpha = 0.2f),
                                        unselectedIconColor = TextSecondary,
                                        unselectedTextColor = TextMuted
                                    ),
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        MainTabBody(
                            selectedTab = selectedTab,
                            state = state,
                            viewModel = viewModel,
                            onSelectTab = { selectedTab = it },
                            onOpenMoreSub = { sub ->
                                selectedTab = 4
                                moreSubScreen = sub
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MainTabBody(
    selectedTab: Int,
    state: com.example.ui.viewmodel.StudyFlowUiState,
    viewModel: StudyFlowViewModel,
    onSelectTab: (Int) -> Unit,
    onOpenMoreSub: (MoreDestination) -> Unit
) {
    AnimatedContent(
        targetState = selectedTab,
        transitionSpec = {
            val dir = if (targetState >= initialState) 1 else -1
            (fadeIn(tween(220)) + slideInHorizontally(tween(240)) { dir * it / 14 }) togetherWith
                (fadeOut(tween(180)) + slideOutHorizontally(tween(200)) { -dir * it / 14 })
        },
        label = "main_tab_transition"
    ) { tab ->
        when (tab) {
            0 -> HomeDashboardScreen(
                state = state,
                onNavigateTab = onSelectTab,
                onOpenGemini = { onOpenMoreSub(MoreDestination.GEMINI_ASSISTANT) },
                onOpenRevisions = { onOpenMoreSub(MoreDestination.REVISIONS) },
                onOpenAnalytics = { onOpenMoreSub(MoreDestination.ANALYTICS) },
                onToggleTask = { task, done -> viewModel.toggleTaskCompleted(task, done) },
                onGeneratePlan = { viewModel.generateOrRecalculatePlan(true) },
                onSyncNow = { viewModel.syncNow(silent = false) }
            )
            1 -> SyllabusScreen(state = state, viewModel = viewModel)
            2 -> PlannerScreen(state = state, viewModel = viewModel)
            3 -> CalendarScreen(state = state, viewModel = viewModel)
            else -> MoreHubScreen(
                state = state,
                onNavigateSub = onOpenMoreSub
            )
        }
    }
}
