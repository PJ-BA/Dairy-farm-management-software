package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.auth.GoogleAuthHelper
import com.example.data.model.FarmRole
import com.example.data.model.StaffProfile
import com.example.notifications.FeedingReminderManager
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.FeedingScreen
import com.example.ui.screens.FinanceScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.MilkScreen
import com.example.ui.screens.ProfilePickerScreen
import com.example.ui.screens.ReportsBottomSheet
import com.example.ui.screens.RoleSwitchModalSheet
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.roleAccent
import com.example.ui.screens.roleIcon
import com.example.ui.state.FarmAnalytics
import com.example.ui.theme.DairyLedgerTheme
import com.example.ui.viewmodel.DairyDashboardData
import com.example.ui.viewmodel.DairyViewModel
import com.example.ui.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        FeedingReminderManager.ensureChannel(this)

        setContent {
            DairyLedgerTheme {
                DairyAppNavigation()
            }
        }
    }
}

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

private enum class FarmTab { HOME, MILK, FEEDING, FINANCE, SETTINGS }

enum class QuickFarmAction {
    LOG_MILK,
    ADD_CATTLE,
    ADD_REMINDER,
    ADD_FEED,
    LOG_INCOME,
    LOG_EXPENSE
}

private data class NavDestination(
    val tab: FarmTab,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private fun destinationsForRole(role: FarmRole): List<NavDestination> = buildList {
    add(NavDestination(FarmTab.HOME, "Home", Icons.Rounded.Home, Icons.Outlined.Home, "nav_home"))
    if (role.canAccessMilk) {
        add(NavDestination(FarmTab.MILK, "Milk", Icons.Rounded.WaterDrop, Icons.Outlined.WaterDrop, "nav_milk"))
    }
    if (role.canAccessFeeding) {
        add(NavDestination(FarmTab.FEEDING, "Feeding", Icons.Rounded.Restaurant, Icons.Outlined.Restaurant, "nav_feeding"))
    }
    if (role.canAccessFinance) {
        add(NavDestination(FarmTab.FINANCE, "Finance", Icons.Rounded.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet, "nav_finance"))
    }
    add(
        NavDestination(
            tab = FarmTab.SETTINGS,
            label = if (role.canManageFarmSettings) "Settings" else "Profile",
            selectedIcon = if (role.canManageFarmSettings) Icons.Rounded.Settings else Icons.Rounded.Person,
            unselectedIcon = if (role.canManageFarmSettings) Icons.Outlined.Settings else Icons.Outlined.Person,
            testTag = "nav_settings"
        )
    )
}

@Composable
fun DairyAppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    var isSplashDone by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (auth.currentUser == null) {
            GoogleAuthHelper.attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {},
                onUnauthenticated = {},
                scope = scope
            )
        }
        delay(650L)
        isSplashDone = true
    }

    if (!isSplashDone) {
        SplashScreen()
    } else if (currentUser == null) {
        LoginScreen(onAuthSuccess = {})
    } else {
        val user = currentUser!!
        key(user.uid) {
            AuthenticatedDairyShell(
                userId = user.uid,
                userName = user.displayName.orEmpty(),
                userEmail = user.email.orEmpty()
            )
        }
    }
}

@Composable
private fun AuthenticatedDairyShell(
    userId: String,
    userName: String,
    userEmail: String
) {
    val context = LocalContext.current
    val viewModel: DairyViewModel = viewModel(
        key = userId,
        factory = DairyViewModel.provideFactory(
            context = context,
            userId = userId,
            displayName = userName,
            email = userEmail
        )
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val activeProfile by viewModel.activeProfile.collectAsStateWithLifecycle()
    val isJoinedFarm by viewModel.isJoinedFarm.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    var activeTab by rememberSaveable { mutableStateOf(FarmTab.HOME) }
    var milkSubTab by rememberSaveable { mutableIntStateOf(0) }
    var feedingSubTab by rememberSaveable { mutableIntStateOf(0) }
    var pendingQuickAction by remember { mutableStateOf<QuickFarmAction?>(null) }
    var showReportsSheet by remember { mutableStateOf(false) }
    var showSwitchProfileSheet by remember { mutableStateOf(false) }

    LaunchedEffect(activeProfile?.id) {
        pendingQuickAction = null
        activeTab = FarmTab.HOME
    }

    when (val state = uiState) {
        is UiState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = "Loading your farm ledger...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        is UiState.Error -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Unable to sync farm records",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                    Button(onClick = { activeTab = FarmTab.HOME }) {
                        Text("Retry")
                    }
                    if (isJoinedFarm) {
                        OutlinedButton(onClick = viewModel::leaveJoinedFarm) {
                            Text("Switch to My Own Farm")
                        }
                    }
                }
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                )
            }
        }
        is UiState.Success -> {
            val data: DairyDashboardData = state.data
            val selectedProfile = activeProfile

            if (selectedProfile == null) {
                Box(modifier = Modifier.fillMaxSize()) {
                    ProfilePickerScreen(
                        farmName = data.profile?.farmName ?: "${userName.ifBlank { "Dairy" }}'s Farm",
                        userEmail = userEmail,
                        profiles = data.staffProfiles,
                        isJoinedFarm = isJoinedFarm,
                        farmJoinCode = data.profile?.farmJoinCode.orEmpty(),
                        isJoiningFarm = isSaving,
                        onSelectProfile = { chosen ->
                            activeTab = FarmTab.HOME
                            viewModel.selectProfile(chosen.id)
                        },
                        onJoinFarmByCode = viewModel::joinFarmByCode,
                        onLeaveJoinedFarm = viewModel::leaveJoinedFarm
                    )
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            } else {
                val activeRole = selectedProfile.farmRole
                val destinations = remember(activeRole) { destinationsForRole(activeRole) }

                BackHandler(enabled = activeTab != FarmTab.HOME) {
                    activeTab = FarmTab.HOME
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useRail = maxWidth >= 600.dp

                    val topRoleBar: @Composable () -> Unit = {
                        ActiveRoleTopBar(
                            farmName = data.profile?.farmName?.ifBlank { "DairyLedger" } ?: "DairyLedger",
                            activeProfile = selectedProfile,
                            isJoinedFarm = isJoinedFarm,
                            onSwitchClick = { showSwitchProfileSheet = true }
                        )
                    }

                    val mainContent: @Composable (Modifier) -> Unit = { contentModifier ->
                        when (activeTab) {
                            FarmTab.HOME -> DashboardScreen(
                                data = data,
                                activeProfile = selectedProfile,
                                onSwitchProfile = { showSwitchProfileSheet = true },
                                onOpenMilkTab = {
                                    if (activeRole.canAccessMilk) {
                                        pendingQuickAction = null
                                        activeTab = FarmTab.MILK
                                    }
                                },
                                onOpenFeedingTab = {
                                    if (activeRole.canAccessFeeding) {
                                        pendingQuickAction = null
                                        activeTab = FarmTab.FEEDING
                                    }
                                },
                                onOpenFinanceTab = {
                                    if (activeRole.canAccessFinance) {
                                        pendingQuickAction = null
                                        activeTab = FarmTab.FINANCE
                                    }
                                },
                                onQuickLogMilk = {
                                    if (activeRole.canAccessMilk) {
                                        milkSubTab = 0
                                        pendingQuickAction = QuickFarmAction.LOG_MILK
                                        activeTab = FarmTab.MILK
                                    }
                                },
                                onQuickAddCattle = {
                                    if (activeRole.canAccessMilk) {
                                        milkSubTab = 1
                                        pendingQuickAction = QuickFarmAction.ADD_CATTLE
                                        activeTab = FarmTab.MILK
                                    }
                                },
                                onQuickAddReminder = {
                                    if (activeRole.canAccessFeeding) {
                                        feedingSubTab = 0
                                        pendingQuickAction = QuickFarmAction.ADD_REMINDER
                                        activeTab = FarmTab.FEEDING
                                    }
                                },
                                onQuickAddFeed = {
                                    if (activeRole.canAccessFeeding) {
                                        feedingSubTab = 1
                                        pendingQuickAction = QuickFarmAction.ADD_FEED
                                        activeTab = FarmTab.FEEDING
                                    }
                                },
                                onQuickLogIncome = {
                                    if (activeRole.canAccessFinance) {
                                        pendingQuickAction = QuickFarmAction.LOG_INCOME
                                        activeTab = FarmTab.FINANCE
                                    }
                                },
                                onQuickLogExpense = {
                                    if (activeRole.canAccessFinance) {
                                        pendingQuickAction = QuickFarmAction.LOG_EXPENSE
                                        activeTab = FarmTab.FINANCE
                                    }
                                },
                                onQuickCompleteSchedule = { schedule ->
                                    val feed = data.feedItems.firstOrNull { it.id == schedule.feedId }
                                    if (feed != null) {
                                        viewModel.completeFeedingActivity(
                                            schedule = schedule,
                                            feedItem = feed,
                                            quantityConsumed = schedule.quantity,
                                            date = FarmAnalytics.todayDateStr(),
                                            time = FarmAnalytics.currentTimeStr(),
                                            notes = "Logged from Dashboard"
                                        )
                                    } else if (activeRole.canAccessFeeding) {
                                        pendingQuickAction = null
                                        activeTab = FarmTab.FEEDING
                                    }
                                },
                                modifier = contentModifier
                            )
                            FarmTab.MILK -> if (activeRole.canAccessMilk) {
                                MilkScreen(
                                    data = data,
                                    initialSubTab = milkSubTab,
                                    pendingQuickAction = pendingQuickAction,
                                    onConsumeQuickAction = { pendingQuickAction = null },
                                    onSaveCattle = viewModel::saveCattle,
                                    onDeleteCattle = viewModel::deleteCattle,
                                    onSaveMilkRecord = viewModel::saveMilkRecord,
                                    onDeleteMilkRecord = viewModel::deleteMilkRecord,
                                    modifier = contentModifier
                                )
                            } else {
                                activeTab = FarmTab.HOME
                            }
                            FarmTab.FEEDING -> if (activeRole.canAccessFeeding) {
                                FeedingScreen(
                                    data = data,
                                    initialSubTab = feedingSubTab,
                                    pendingQuickAction = pendingQuickAction,
                                    onConsumeQuickAction = { pendingQuickAction = null },
                                    onSaveFeedItem = viewModel::saveFeedItem,
                                    onRestockFeedItem = viewModel::restockFeedItem,
                                    onDeleteFeedItem = viewModel::deleteFeedItem,
                                    onSaveSchedule = viewModel::saveFeedingSchedule,
                                    onDeleteSchedule = viewModel::deleteFeedingSchedule,
                                    onCompleteFeeding = viewModel::completeFeedingActivity,
                                    onMarkMissed = viewModel::markFeedingMissed,
                                    modifier = contentModifier
                                )
                            } else {
                                activeTab = FarmTab.HOME
                            }
                            FarmTab.FINANCE -> if (activeRole.canAccessFinance) {
                                FinanceScreen(
                                    data = data,
                                    pendingQuickAction = pendingQuickAction,
                                    onConsumeQuickAction = { pendingQuickAction = null },
                                    onSaveTransaction = viewModel::saveTransaction,
                                    onDeleteTransaction = viewModel::deleteTransaction,
                                    onOpenReports = { showReportsSheet = true },
                                    modifier = contentModifier
                                )
                            } else {
                                activeTab = FarmTab.HOME
                            }
                            FarmTab.SETTINGS -> SettingsScreen(
                                data = data,
                                activeProfile = selectedProfile,
                                userEmail = userEmail,
                                userName = userName,
                                isJoinedFarm = isJoinedFarm,
                                isSaving = isSaving,
                                onSwitchProfile = { showSwitchProfileSheet = true },
                                onSaveStaffProfile = viewModel::saveStaffProfile,
                                onSaveProfile = viewModel::updateProfile,
                                onOpenReports = { showReportsSheet = true },
                                onJoinFarmByCode = viewModel::joinFarmByCode,
                                onLeaveJoinedFarm = viewModel::leaveJoinedFarm,
                                onRegenerateFarmCode = viewModel::regenerateFarmJoinCode,
                                modifier = contentModifier
                            )
                        }
                    }

                    if (useRail) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface,
                                windowInsets = WindowInsets.safeDrawing
                            ) {
                                destinations.forEach { dest ->
                                    NavigationRailItem(
                                        selected = activeTab == dest.tab,
                                        onClick = {
                                            pendingQuickAction = null
                                            activeTab = dest.tab
                                        },
                                        icon = {
                                            Icon(
                                                imageVector = if (activeTab == dest.tab) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = dest.label
                                            )
                                        },
                                        label = { Text(dest.label) },
                                        modifier = Modifier.testTag(dest.testTag)
                                    )
                                }
                            }
                            Scaffold(
                                containerColor = MaterialTheme.colorScheme.background,
                                topBar = topRoleBar,
                                snackbarHost = { SnackbarHost(snackbarHostState) },
                                contentWindowInsets = WindowInsets.statusBars
                            ) { innerPadding ->
                                mainContent(Modifier.padding(innerPadding))
                            }
                        }
                    } else {
                        Scaffold(
                            containerColor = MaterialTheme.colorScheme.background,
                            topBar = topRoleBar,
                            snackbarHost = { SnackbarHost(snackbarHostState) },
                            contentWindowInsets = WindowInsets.statusBars,
                            bottomBar = {
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    windowInsets = WindowInsets.navigationBars
                                ) {
                                    destinations.forEach { dest ->
                                        NavigationBarItem(
                                            selected = activeTab == dest.tab,
                                            onClick = {
                                                pendingQuickAction = null
                                                activeTab = dest.tab
                                            },
                                            icon = {
                                                Icon(
                                                    imageVector = if (activeTab == dest.tab) dest.selectedIcon else dest.unselectedIcon,
                                                    contentDescription = dest.label
                                                )
                                            },
                                            label = { Text(dest.label, maxLines = 1) },
                                            modifier = Modifier.testTag(dest.testTag)
                                        )
                                    }
                                }
                            }
                        ) { innerPadding ->
                            mainContent(
                                Modifier
                                    .padding(innerPadding)
                                    .windowInsetsPadding(WindowInsets(0))
                            )
                        }
                    }

                    if (showReportsSheet) {
                        ReportsBottomSheet(
                            data = data,
                            onDismiss = { showReportsSheet = false }
                        )
                    }

                    if (showSwitchProfileSheet) {
                        RoleSwitchModalSheet(
                            profiles = data.staffProfiles,
                            activeProfileId = selectedProfile.id,
                            onDismiss = { showSwitchProfileSheet = false },
                            onSelectProfile = { chosen ->
                                activeTab = FarmTab.HOME
                                viewModel.selectProfile(chosen.id)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveRoleTopBar(
    farmName: String,
    activeProfile: StaffProfile,
    isJoinedFarm: Boolean,
    onSwitchClick: () -> Unit
) {
    val role = activeProfile.farmRole
    val accent = roleAccent(role)

    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = farmName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isJoinedFarm) {
                            "Synced Farm • ${activeProfile.name.ifBlank { role.title }}"
                        } else {
                            "Signed in as ${activeProfile.name.ifBlank { role.title }}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    onClick = onSwitchClick,
                    color = accent.copy(alpha = 0.14f),
                    contentColor = accent,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.testTag("topbar_switch_profile_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = roleIcon(role),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Switch",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = "Switch staff profile",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
        }
    }
}

