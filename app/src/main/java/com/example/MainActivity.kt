package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.app.configureAppCheck
import com.example.data.auth.authStateFlow
import com.example.data.auth.signOut
import com.example.data.model.LifecycleStatus
import com.example.data.model.UiState
import com.example.data.worker.EXTRA_ACTION_ITEM_ID
import com.example.data.worker.EXTRA_ACTION_TITLE
import com.example.data.worker.EXTRA_DELIVERY_ID
import com.example.data.worker.EXTRA_REMINDER_ID
import com.example.data.worker.NotificationHelper
import com.example.ui.components.YowiBottomNavBar
import com.example.ui.components.YowiTab
import com.example.ui.screens.ActionDetailScreen
import com.example.ui.screens.ActionListScreen
import com.example.ui.screens.AssistantScreen
import com.example.ui.screens.AuthOnboardingScreen
import com.example.ui.screens.EmailScanScreen
import com.example.ui.screens.GmailConnectScreen
import com.example.ui.screens.GmailConsentLauncherEffect
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.RemindersScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.YowiCardWhite
import com.example.ui.theme.YowiCharcoalInk
import com.example.ui.theme.YowiMutedSlate
import com.example.ui.theme.YowiTealBackdrop
import com.example.ui.theme.YowiTealBorder
import com.example.ui.theme.YowiTheme
import com.example.ui.viewmodel.YowiViewModel
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import kotlinx.coroutines.delay
import java.util.TimeZone

object YowiRoutes {
    const val HOME = "home"
    const val ACTIONS = "actions"
    const val ASSISTANT = "assistant"
    const val REMINDERS = "reminders"
    const val SETTINGS = "settings"
    const val GMAIL_CONNECT = "gmail_connect"
    const val EMAIL_SCAN = "email_scan"
    const val HISTORY = "history"
    const val ACTION_DETAIL = "action_detail/{actionId}"

    fun actionDetail(actionId: String) = "action_detail/$actionId"
}

data class NotificationLaunchPayload(
    val actionItemId: String,
    val deliveryId: String?,
    val reminderId: String?,
    val actionTitle: String?
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Must execute before setContent, ViewModels, or Firebase operations.
        configureAppCheck(this, intent)
        NotificationHelper.ensureChannel(this)
        enableEdgeToEdge()

        val initialNotification = extractNotificationPayload(intent)
        setContent {
            YowiTheme {
                YowiRootApp(initialNotification = initialNotification)
            }
        }
    }

    private fun extractNotificationPayload(intent: Intent?): NotificationLaunchPayload? {
        val actionId = intent?.getStringExtra(EXTRA_ACTION_ITEM_ID) ?: return null
        return NotificationLaunchPayload(
            actionItemId = actionId,
            deliveryId = intent.getStringExtra(EXTRA_DELIVERY_ID),
            reminderId = intent.getStringExtra(EXTRA_REMINDER_ID),
            actionTitle = intent.getStringExtra(EXTRA_ACTION_TITLE)
        )
    }
}

@Composable
fun YowiRootApp(initialNotification: NotificationLaunchPayload?) {
    val context = LocalContext.current
    val isFirebaseReady = remember(context) {
        FirebaseApp.getApps(context).isNotEmpty() || FirebaseApp.initializeApp(context) != null
    }
    if (!isFirebaseReady) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(YowiTealBackdrop)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = YowiCardWhite,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, YowiTealBorder),
                modifier = Modifier.widthIn(max = 480.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Firebase Configuration Required",
                        style = MaterialTheme.typography.titleLarge,
                        color = YowiCharcoalInk,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "This APK was built without app/google-services.json. Add the GOOGLE_SERVICES_JSON secret in GitHub Actions and re-run the workflow, or build directly from AI Studio.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = YowiMutedSlate,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        return
    }

    val authFlowUser by Firebase.auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)
    var manualAuthRefreshTick by remember { mutableIntStateOf(0) }
    val currentUser = remember(authFlowUser, manualAuthRefreshTick) {
        authFlowUser ?: Firebase.auth.currentUser
    }

    if (currentUser == null) {
        AuthOnboardingScreen(
            onAuthSuccess = {
                manualAuthRefreshTick++
            }
        )
    } else {
        val uid = currentUser.uid
        key(uid) {
            YowiAuthenticatedShell(
                currentUserId = uid,
                userEmail = currentUser.email,
                userDisplayName = currentUser.displayName,
                initialNotification = initialNotification
            )
        }
    }
}

@Composable
fun YowiAuthenticatedShell(
    currentUserId: String,
    userEmail: String?,
    userDisplayName: String?,
    initialNotification: NotificationLaunchPayload?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val viewModel: YowiViewModel = viewModel(
        key = currentUserId,
        factory = YowiViewModel.factory(context.applicationContext, currentUserId)
    )

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val userProfileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val gmailAccountsState by viewModel.gmailAccountsState.collectAsStateWithLifecycle()
    val scanJobsState by viewModel.scanJobsState.collectAsStateWithLifecycle()
    val emailMessagesState by viewModel.emailMessagesState.collectAsStateWithLifecycle()
    val actionItemsState by viewModel.actionItemsState.collectAsStateWithLifecycle()
    val actionSourcesState by viewModel.actionSourcesState.collectAsStateWithLifecycle()
    val remindersState by viewModel.remindersState.collectAsStateWithLifecycle()
    val deliveriesState by viewModel.deliveriesState.collectAsStateWithLifecycle()
    val allHistoryState by viewModel.allHistoryState.collectAsStateWithLifecycle()
    val chatMessagesState by viewModel.chatMessagesState.collectAsStateWithLifecycle()
    val accountEmailsByActionId by viewModel.accountEmailsByActionId.collectAsStateWithLifecycle()

    val scanControl by viewModel.scanControl.collectAsStateWithLifecycle()
    val assistantLoading by viewModel.assistantLoading.collectAsStateWithLifecycle()
    val assistantError by viewModel.assistantError.collectAsStateWithLifecycle()
    val draftPreview by viewModel.draftPreview.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(currentUserId) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !NotificationHelper.hasNotificationPermission(context)
        ) {
            delay(300L)
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(initialNotification) {
        if (initialNotification != null) {
            viewModel.markNotificationOpened(
                deliveryId = initialNotification.deliveryId,
                reminderId = initialNotification.reminderId,
                actionItemId = initialNotification.actionItemId,
                actionTitle = initialNotification.actionTitle
            )
            navController.navigate(YowiRoutes.actionDetail(initialNotification.actionItemId)) {
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissBanner()
    }

    GmailConsentLauncherEffect(
        scanControl = scanControl,
        onConsumeIntent = viewModel::consumePendingConsentIntent,
        onAuthorized = { token, scopes, scanType ->
            viewModel.handleGmailAuthorized(context, token, scopes, scanType)
        },
        onDenied = { message ->
            viewModel.onGmailConsentDenied(context, message)
        }
    )

    val topLevelRoutes = remember { YowiTab.entries.map { it.route }.toSet() }
    val showBottomBar = currentRoute in topLevelRoutes
    val openCount = remember(actionItemsState) {
        (actionItemsState as? UiState.Success)?.data?.count {
            it.lifecycleEnum() == LifecycleStatus.OPEN
        } ?: 0
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                YowiBottomNavBar(
                    currentRoute = currentRoute,
                    openBadgeCount = openCount,
                    onSelectTab = { tab ->
                        navController.navigate(tab.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val profile = (userProfileState as? UiState.Success)?.data
            val timezoneId = profile?.timezone?.takeIf { it.isNotBlank() } ?: TimeZone.getDefault().id

            NavHost(
                navController = navController,
                startDestination = YowiRoutes.HOME
            ) {
                composable(YowiRoutes.HOME) {
                    HomeDashboardScreen(
                        displayName = profile?.displayName ?: userDisplayName,
                        gmailAccountsState = gmailAccountsState,
                        actionItemsState = actionItemsState,
                        actionSourcesState = actionSourcesState,
                        scanControl = scanControl,
                        accountEmailsByActionId = accountEmailsByActionId,
                        onOpenGmailConnect = { navController.navigate(YowiRoutes.GMAIL_CONNECT) },
                        onOpenScanScreen = { navController.navigate(YowiRoutes.EMAIL_SCAN) },
                        onOpenHistoryScreen = { navController.navigate(YowiRoutes.HISTORY) },
                        onOpenAllActions = {
                            navController.navigate(YowiRoutes.ACTIONS) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onOpenActionDetail = { id -> navController.navigate(YowiRoutes.actionDetail(id)) },
                        onToggleComplete = viewModel::toggleActionComplete,
                        onCreateManualAction = viewModel::createManualAction
                    )
                }

                composable(YowiRoutes.ACTIONS) {
                    ActionListScreen(
                        actionItemsState = actionItemsState,
                        actionSourcesState = actionSourcesState,
                        accountEmailsByActionId = accountEmailsByActionId,
                        onOpenActionDetail = { id -> navController.navigate(YowiRoutes.actionDetail(id)) },
                        onToggleComplete = viewModel::toggleActionComplete
                    )
                }

                composable(YowiRoutes.ASSISTANT) {
                    AssistantScreen(
                        chatMessagesState = chatMessagesState,
                        isLoading = assistantLoading,
                        errorMessage = assistantError,
                        draftPreview = draftPreview,
                        onSendMessage = viewModel::sendAssistantMessage,
                        onApplyProposal = viewModel::applyAssistantProposal,
                        onDismissDraft = viewModel::clearDraftPreview,
                        onOpenActionDetail = { id -> navController.navigate(YowiRoutes.actionDetail(id)) }
                    )
                }

                composable(YowiRoutes.REMINDERS) {
                    RemindersScreen(
                        remindersState = remindersState,
                        accountEmailsByActionId = accountEmailsByActionId,
                        onSnoozeReminder = viewModel::snoozeReminder,
                        onToggleEnabled = viewModel::toggleReminderEnabled,
                        onOpenActionDetail = { id -> navController.navigate(YowiRoutes.actionDetail(id)) }
                    )
                }

                composable(YowiRoutes.SETTINGS) {
                    SettingsScreen(
                        userProfileState = userProfileState,
                        gmailAccountsState = gmailAccountsState,
                        userEmail = userEmail,
                        onOpenGmailConnect = { navController.navigate(YowiRoutes.GMAIL_CONNECT) },
                        onOpenScanScreen = { navController.navigate(YowiRoutes.EMAIL_SCAN) },
                        onOpenHistoryScreen = { navController.navigate(YowiRoutes.HISTORY) },
                        onSavePreferences = viewModel::updateUserPreferences,
                        onSignOut = {
                            signOut(credentialManager, scope)
                        },
                        onDeleteAllData = {
                            viewModel.deleteAllAccountData {
                                signOut(credentialManager, scope)
                            }
                        }
                    )
                }

                composable(YowiRoutes.GMAIL_CONNECT) {
                    GmailConnectScreen(
                        gmailAccountsState = gmailAccountsState,
                        scanControl = scanControl,
                        hasLocalImapCredentials = viewModel::hasLocalImapCredentials,
                        onConnectGmail = { viewModel.requestGmailConnectOrScan(context) },
                        onReconnectAccount = { account ->
                            viewModel.requestGmailConnectOrScan(context, targetAccount = account)
                        },
                        onConnectImap = viewModel::connectImapAccount,
                        onClearImapError = viewModel::clearImapDialogError,
                        onDisconnectAccount = viewModel::disconnectEmailAccount,
                        onRemoveAccount = viewModel::removeEmailAccount,
                        onGoToScan = { navController.navigate(YowiRoutes.EMAIL_SCAN) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(YowiRoutes.EMAIL_SCAN) {
                    EmailScanScreen(
                        gmailAccountsState = gmailAccountsState,
                        scanControl = scanControl,
                        scanJobsState = scanJobsState,
                        timezoneId = timezoneId,
                        onUpdateDateRange = viewModel::updateScanDateRange,
                        onStartScan = { scanType -> viewModel.startScan(context, scanType) },
                        onCancelScan = viewModel::cancelActiveScan,
                        onManageAccounts = { navController.navigate(YowiRoutes.GMAIL_CONNECT) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(YowiRoutes.HISTORY) {
                    HistoryScreen(
                        deliveriesState = deliveriesState,
                        historyState = allHistoryState,
                        emailsState = emailMessagesState,
                        gmailAccountsState = gmailAccountsState,
                        onOpenActionDetail = { id -> navController.navigate(YowiRoutes.actionDetail(id)) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(
                    route = YowiRoutes.ACTION_DETAIL,
                    arguments = listOf(navArgument("actionId") { type = NavType.StringType })
                ) { entry ->
                    val actionId = entry.arguments?.getString("actionId").orEmpty()
                    val allItems = (actionItemsState as? UiState.Success)?.data.orEmpty()
                    val actionItem = allItems.firstOrNull { it.id == actionId }
                    val sources = (actionSourcesState as? UiState.Success)?.data.orEmpty()
                        .filter { it.actionItemId == actionId }
                    val reminders = (remindersState as? UiState.Success)?.data.orEmpty()
                        .filter { it.actionItemId == actionId }

                    val evidenceFlow = remember(actionId) { viewModel.observeEvidenceForAction(actionId) }
                    val verificationFlow = remember(actionId) { viewModel.observeVerificationForAction(actionId) }
                    val historyFlow = remember(actionId) { viewModel.observeHistoryForAction(actionId) }

                    ActionDetailScreen(
                        actionItem = actionItem,
                        sources = sources,
                        sourceEmails = accountEmailsByActionId[actionId].orEmpty(),
                        reminders = reminders,
                        evidenceFlow = evidenceFlow,
                        verificationFlow = verificationFlow,
                        historyFlow = historyFlow,
                        onToggleComplete = viewModel::toggleActionComplete,
                        onCancelAction = viewModel::cancelActionItem,
                        onScheduleQuickReminder = { item -> viewModel.scheduleQuickReminderForAction(item, 1L) },
                        onSaveEdit = viewModel::editActionItem,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}
