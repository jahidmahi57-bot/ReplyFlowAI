package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ScheduleSend
import androidx.compose.material.icons.automirrored.outlined.ScheduleSend
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ai.configureAppCheck
import com.example.auth.attemptAutoSignIn
import com.example.auth.signOut
import com.example.data.CreatorRepository
import com.example.data.GeminiAiRepository
import com.example.data.MetaGraphClient
import com.example.model.UiState
import com.example.service.AutoPilotEngine
import com.example.ui.ReplyFlowViewModel
import com.example.ui.screens.AssistantScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.AutoPilotHubScreen
import com.example.ui.screens.PostCommentsScreen
import com.example.ui.screens.RulesAndVoiceScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.screens.VideoQueueScreen
import com.example.ui.theme.ReplyFlowTheme
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

const val ROUTE_AUTOPILOT = "autopilot"
const val ROUTE_VIDEO_QUEUE = "video_queue"
const val ROUTE_STUDIO = "studio"
const val ROUTE_ASSISTANT = "assistant"
const val ROUTE_RULES = "rules"
const val ROUTE_POST_DETAIL = "post_detail/{postId}"

private data class NavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val NAV_TABS = listOf(
    NavTab(
        route = ROUTE_AUTOPILOT,
        label = "Auto-Pilot",
        selectedIcon = Icons.Filled.RocketLaunch,
        unselectedIcon = Icons.Outlined.RocketLaunch,
        testTag = "nav_autopilot"
    ),
    NavTab(
        route = ROUTE_VIDEO_QUEUE,
        label = "Videos",
        selectedIcon = Icons.AutoMirrored.Filled.ScheduleSend,
        unselectedIcon = Icons.AutoMirrored.Outlined.ScheduleSend,
        testTag = "nav_video_queue"
    ),
    NavTab(
        route = ROUTE_STUDIO,
        label = "Posts",
        selectedIcon = Icons.Filled.VideoLibrary,
        unselectedIcon = Icons.Outlined.VideoLibrary,
        testTag = "nav_studio"
    ),
    NavTab(
        route = ROUTE_ASSISTANT,
        label = "A-to-Z AI",
        selectedIcon = Icons.Filled.AutoAwesome,
        unselectedIcon = Icons.Outlined.AutoAwesome,
        testTag = "nav_assistant"
    ),
    NavTab(
        route = ROUTE_RULES,
        label = "Rules",
        selectedIcon = Icons.Filled.Tune,
        unselectedIcon = Icons.Outlined.Tune,
        testTag = "nav_rules"
    )
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent BEFORE setContent or any ViewModel/Firebase call
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            ReplyFlowTheme {
                AppContent()
            }
        }
    }
}

@Composable
fun AppContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val firebaseReady = remember(context) {
        FirebaseApp.getApps(context).isNotEmpty() || runCatching {
            FirebaseApp.initializeApp(context) != null
        }.getOrDefault(false)
    }
    var currentUser by remember {
        mutableStateOf(if (firebaseReady) Firebase.auth.currentUser else null)
    }

    DisposableEffect(firebaseReady) {
        if (!firebaseReady) {
            onDispose { }
        } else {
            val listener = FirebaseAuth.AuthStateListener { auth ->
                currentUser = auth.currentUser
            }
            Firebase.auth.addAuthStateListener(listener)
            onDispose { Firebase.auth.removeAuthStateListener(listener) }
        }
    }

    LaunchedEffect(firebaseReady) {
        if (firebaseReady && Firebase.auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedReplyFlowApp(
                currentUserId = uid,
                userEmail = user.email,
                onSignOut = {
                    signOut(credentialManager = credentialManager, scope = scope) {
                        currentUser = Firebase.auth.currentUser
                    }
                }
            )
        }
    }
}

@Composable
private fun AuthenticatedReplyFlowApp(
    currentUserId: String,
    userEmail: String?,
    onSignOut: () -> Unit
) {
    val viewModel: ReplyFlowViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val repository = CreatorRepository(db)
                val aiRepository = GeminiAiRepository()
                val metaClient = MetaGraphClient()
                val engine = AutoPilotEngine(
                    context = app.applicationContext,
                    repository = repository,
                    aiRepository = aiRepository,
                    metaClient = metaClient
                )
                ReplyFlowViewModel(
                    appContext = app.applicationContext,
                    repository = repository,
                    aiRepository = aiRepository,
                    metaClient = metaClient,
                    autoPilotEngine = engine,
                    currentUserId = currentUserId
                )
            }
        }
    )

    val isOnline by viewModel.isOnlineState.collectAsStateWithLifecycle()
    val runtimeState by viewModel.autoPilotRuntimeState.collectAsStateWithLifecycle()
    val accountsState by viewModel.connectedAccountsState.collectAsStateWithLifecycle()
    val videoQueueState by viewModel.videoQueueState.collectAsStateWithLifecycle()
    val activityLogsState by viewModel.activityLogsState.collectAsStateWithLifecycle()
    val postsState by viewModel.postsState.collectAsStateWithLifecycle()
    val commentsState by viewModel.commentsState.collectAsStateWithLifecycle()
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val rulesState by viewModel.rulesState.collectAsStateWithLifecycle()
    val assistantState by viewModel.assistantMessagesState.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isDetailRoute = currentDestination?.route == ROUTE_POST_DETAIL

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(aiState.errorMessage, aiState.statusBanner) {
        val msg = aiState.errorMessage ?: aiState.statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearFeedback()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (!useRail && !isDetailRoute) {
                    NavigationBar {
                        NAV_TABS.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = tab.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag(tab.testTag)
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
                if (useRail && !isDetailRoute) {
                    NavigationRail {
                        NAV_TABS.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_AUTOPILOT,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 840.dp)
                    ) {
                        composable(ROUTE_AUTOPILOT) {
                            AutoPilotHubScreen(
                                isOnline = isOnline,
                                runtimeState = runtimeState,
                                accountsState = accountsState,
                                videoQueueState = videoQueueState,
                                activityLogsState = activityLogsState,
                                aiState = aiState,
                                onDiscoverPages = viewModel::discoverAndSaveFacebookPages,
                                onAddManualAccount = viewModel::addManualConnectedAccount,
                                onToggleAccountFlags = viewModel::toggleAccountFlags,
                                onDeleteAccount = viewModel::deleteConnectedAccount,
                                onSyncNow = viewModel::runAutoPilotSyncNow,
                                onSendWhatsAppReply = viewModel::sendWhatsAppAiReply,
                                onOpenAssistant = {
                                    navController.navigate(ROUTE_ASSISTANT) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                modifier = Modifier.statusBarsPadding()
                            )
                        }

                        composable(ROUTE_VIDEO_QUEUE) {
                            VideoQueueScreen(
                                isOnline = isOnline,
                                accountsState = accountsState,
                                videoQueueState = videoQueueState,
                                aiState = aiState,
                                onEnqueueVideos = viewModel::enqueueVideos,
                                onUpdateScheduleTime = viewModel::updateDailyScheduleTime,
                                onUploadNextNow = viewModel::uploadNextVideoNow,
                                onRetryVideo = viewModel::retryFailedVideo,
                                onDeleteVideo = viewModel::deleteQueuedVideo,
                                onShowMessage = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                },
                                modifier = Modifier.statusBarsPadding()
                            )
                        }

                        composable(ROUTE_STUDIO) {
                            StudioScreen(
                                postsState = postsState,
                                onCreatePost = { title, platform, mediaType, caption, contextText ->
                                    viewModel.createPost(title, platform, mediaType, caption, contextText) { newId ->
                                        viewModel.selectPost(newId)
                                        navController.navigate("post_detail/$newId")
                                    }
                                },
                                onOpenPost = { post ->
                                    viewModel.selectPost(post.id)
                                    navController.navigate("post_detail/${post.id}")
                                },
                                onDeletePost = { post ->
                                    viewModel.deletePost(post.id)
                                },
                                onOpenAssistant = {
                                    navController.navigate(ROUTE_ASSISTANT) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                modifier = Modifier.statusBarsPadding()
                            )
                        }

                        composable(
                            route = ROUTE_POST_DETAIL,
                            arguments = listOf(navArgument("postId") { type = NavType.StringType })
                        ) { entry ->
                            val postId = entry.arguments?.getString("postId").orEmpty()
                            LaunchedEffect(postId) {
                                viewModel.selectPost(postId)
                            }
                            val posts = (postsState as? UiState.Success)?.data.orEmpty()
                            val post = posts.firstOrNull { it.id == postId }
                            PostCommentsScreen(
                                post = post,
                                commentsState = commentsState,
                                aiState = aiState,
                                onBack = { navController.popBackStack() },
                                onUpdatePost = viewModel::updatePostDetails,
                                onAddComments = { id, entries, autoGen, visual ->
                                    viewModel.addComments(id, entries, autoGen, post, visual)
                                },
                                onAutoReplyAll = { targetPost, pending, visual ->
                                    viewModel.autoReplyBatch(targetPost, pending, visual)
                                },
                                onGenerateSingleReply = { targetPost, comment, tone, visual ->
                                    viewModel.generateSingleReply(targetPost, comment, tone, "", visual)
                                },
                                onSaveManualReply = viewModel::updateManualReply,
                                onDeleteComment = viewModel::deleteComment,
                                onShowMessage = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )
                        }

                        composable(ROUTE_ASSISTANT) {
                            AssistantScreen(
                                messagesState = assistantState,
                                aiState = aiState,
                                onSendPrompt = viewModel::sendAssistantPrompt,
                                onClearChat = viewModel::clearAssistantChat,
                                onShowMessage = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                },
                                modifier = Modifier.statusBarsPadding()
                            )
                        }

                        composable(ROUTE_RULES) {
                            RulesAndVoiceScreen(
                                userEmail = userEmail,
                                profileState = profileState,
                                rulesState = rulesState,
                                onSaveProfile = viewModel::saveProfile,
                                onCreateRule = viewModel::createRule,
                                onToggleRule = viewModel::toggleRuleActive,
                                onDeleteRule = viewModel::deleteRule,
                                onSignOut = onSignOut,
                                modifier = Modifier.statusBarsPadding()
                            )
                        }
                    }
                }
            }
        }
    }
}
