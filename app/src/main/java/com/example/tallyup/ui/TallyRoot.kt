package com.example.tallyup.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.compose.ui.unit.dp

internal data class NavTab(val route: String, val label: String, val icon: ImageVector)

@Composable
fun TallyRoot(vm: MainViewModel) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route

    val tabs = listOf(
        NavTab("home", "Home", Icons.Filled.Home),
        NavTab("accounts", "Accounts", Icons.Filled.AccountBalanceWallet),
        NavTab("overview", "Reports", Icons.Filled.PieChart),
        NavTab("list", "Search", Icons.Filled.Search)
    )

    /** Switches bottom-nav tab, keeping each tab's state (scroll, selected card) like a normal tab bar. */
    fun goTab(route: String) {
        nav.navigate(route) {
            popUpTo("home") { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    val showBars = tabs.any { it.route == route }
    val tabRoutes = remember { tabs.map { it.route }.toSet() }

    /** Dashboard / tools destinations: tab routes switch tabs, anything else pushes a screen. */
    fun open(target: String) {
        if (target in tabRoutes) goTab(target) else nav.navigate(target)
    }

    // Post recurring transactions that came due while the app was in the background.
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.refreshRecurring() }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm) {
        vm.events.collect { e ->
            val result = snackbar.showSnackbar(
                message = e.message,
                actionLabel = e.actionLabel,
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed && e.undo != null) vm.restoreTxn(e.undo)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (showBars) {
                val showAdd = route == "home" || route == "list" || route == "accounts"
                FloatingDock(
                    tabs = tabs,
                    selectedRoute = route,
                    showAdd = showAdd,
                    onTab = { t -> goTab(t.route) },
                    // On the Accounts tab a new transaction starts on the account whose card is showing.
                    onAdd = {
                        if (route == "accounts") nav.navigate("txn/0?acc=${vm.focusedAccount.value}")
                        else nav.navigate("txn/0")
                    }
                )
            }
        }
    ) { inner ->
        val pendingList by vm.pendings.collectAsStateWithLifecycle()
        val pendingTags = remember(pendingList) { pendingList.filter { it.txnId != null }.associateBy { it.txnId!! } }
        CompositionLocalProvider(LocalPendingTags provides pendingTags) {
        NavHost(
            navController = nav,
            startDestination = "home",
            modifier = Modifier.padding(inner),
            enterTransition = { fadeIn(tween(220)) },
            exitTransition = { fadeOut(tween(120)) },
            popEnterTransition = { fadeIn(tween(220)) },
            popExitTransition = { fadeOut(tween(120)) }
        ) {
            composable("home") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    HomeScreen(
                        vm = vm,
                        onOpenTxn = { nav.navigate("detail/$it") },
                        onSeeAll = { goTab("list") },
                        onSettings = { nav.navigate("settings") },
                        onNavigate = { open(it) }
                    )
                }
            }
            composable("list") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    TransactionsScreen(vm = vm, onOpenTxn = { nav.navigate("detail/$it") })
                }
            }
            composable("overview") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    OverviewScreen(vm = vm, onOpenAnalytics = { nav.navigate("analytics") })
                }
            }
            composable("accounts") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    AccountsScreen(
                        vm = vm,
                        onOpenAccount = { nav.navigate("account/$it") },
                        onOpenTxn = { nav.navigate("detail/$it") }
                    )
                }
            }
            composable(
                route = "account/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { backStack ->
                val id = backStack.arguments?.getLong("id") ?: 0L
                AccountDetailScreen(
                    vm = vm,
                    accountId = id,
                    onBack = { nav.popBackStack() },
                    onOpenTxn = { nav.navigate("detail/$it") },
                    onAddTxn = { nav.navigate("txn/0?acc=$it") }
                )
            }
            composable("settings") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    SettingsScreen(
                        vm = vm,
                        onBack = { nav.popBackStack() },
                        onAccounts = { goTab("accounts") },
                        onCategories = { nav.navigate("categories") },
                        onRecurring = { nav.navigate("recurring") },
                        onImport = { nav.navigate("import") },
                        onImportJson = { nav.navigate("importjson") }
                    )
                }
            }
            composable(
                route = "detail/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { backStack ->
                val id = backStack.arguments?.getLong("id") ?: 0L
                TxnDetailScreen(
                    vm = vm,
                    id = id,
                    onBack = { nav.popBackStack() },
                    onEdit = { nav.navigate("txn/$it") },
                    onDuplicate = { nav.navigate("txn/0?dup=$it") }
                )
            }
            composable(
                route = "txn/{id}?dup={dup}&acc={acc}",
                arguments = listOf(
                    navArgument("id") { type = NavType.LongType },
                    navArgument("dup") { type = NavType.LongType; defaultValue = 0L },
                    navArgument("acc") { type = NavType.LongType; defaultValue = 0L }
                )
            ) { backStack ->
                val id = backStack.arguments?.getLong("id") ?: 0L
                val dup = backStack.arguments?.getLong("dup") ?: 0L
                val acc = backStack.arguments?.getLong("acc") ?: 0L
                TxnEditorScreen(
                    vm = vm,
                    id = id,
                    dupOf = dup,
                    presetAccount = acc,
                    onClose = { nav.popBackStack() }
                )
            }
            composable("tools") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    MoneyToolsScreen(onBack = { nav.popBackStack() }, onNavigate = { open(it) })
                }
            }
            composable("analytics") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    AnalyticsScreen(
                        vm = vm,
                        onBack = { nav.popBackStack() },
                        onOpenRecurring = { nav.navigate("recurring") }
                    )
                }
            }
            composable("places") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    PlacesScreen(
                        vm = vm,
                        onBack = { nav.popBackStack() },
                        onOpenPlace = { name ->
                            // Show every transaction at this place, whatever its date.
                            vm.clearFilters()
                            vm.customRange.value = ALL_TIME
                            vm.query.value = name
                            goTab("list")
                        }
                    )
                }
            }
            composable("assets") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    AssetsScreen(vm = vm, onBack = { nav.popBackStack() }, onOpenAccount = { nav.navigate("account/$it") })
                }
            }
            composable(
                route = "soon/{feature}",
                arguments = listOf(navArgument("feature") { type = NavType.StringType })
            ) { backStack ->
                val feature = backStack.arguments?.getString("feature") ?: ""
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    ComingSoonScreen(feature = feature, onBack = { nav.popBackStack() })
                }
            }
            composable("budgets") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) { BudgetsScreen(vm = vm, onBack = { nav.popBackStack() }) }
            }
            composable("loans") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    LoansScreen(vm = vm, onBack = { nav.popBackStack() }, onOpen = { nav.navigate("loan/$it") })
                }
            }
            composable("loan/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { b ->
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    LoanDetailScreen(vm = vm, id = b.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() })
                }
            }
            composable("pending") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) { PendingScreen(vm = vm, onBack = { nav.popBackStack() }) }
            }
            composable("goals") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    GoalsScreen(vm = vm, onBack = { nav.popBackStack() }, onOpen = { nav.navigate("goal/$it") })
                }
            }
            composable("goal/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { b ->
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    GoalDetailScreen(vm = vm, id = b.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() })
                }
            }
            composable("bills") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    BillsScreen(vm = vm, onBack = { nav.popBackStack() }, onOpen = { nav.navigate("bill/$it") }, onNew = { nav.navigate("billnew") })
                }
            }
            composable("billnew") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) { NewBillScreen(vm = vm, onBack = { nav.popBackStack() }) }
            }
            composable("bill/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { b ->
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    BillDetailScreen(vm = vm, id = b.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() })
                }
            }
            composable("labels") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    LabelsScreen(vm = vm, onBack = { nav.popBackStack() }, onOpen = { nav.navigate("label/$it") })
                }
            }
            composable("label/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { b ->
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    LabelDetailScreen(vm = vm, id = b.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() }, onOpenTxn = { nav.navigate("detail/$it") })
                }
            }
            composable("people") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    PeopleScreen(vm = vm, onBack = { nav.popBackStack() }, onOpenTxn = { nav.navigate("detail/$it") })
                }
            }
            composable("habits") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) { HabitsScreen(vm = vm, onBack = { nav.popBackStack() }) }
            }
            composable("categories") { CategoriesScreen(vm = vm, onBack = { nav.popBackStack() }) }
            composable("recurring") { RecurringScreen(vm = vm, onBack = { nav.popBackStack() }) }
            composable("importjson") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    ImportBackupScreen(vm = vm, onBack = { nav.popBackStack() })
                }
            }
            composable("import") {
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    ImportCsvScreen(vm = vm, onBack = { nav.popBackStack() })
                }
            }
        }
        }
    }
}

/**
 * Floating pill navigation dock plus circular add button, after Kanri's KanriFloatingDock
 * (GPL-3.0, see NOTICE-UI-ATTRIBUTION.md). Drawn as a bordered translucent surface; no blur dependency.
 */
@Composable
private fun FloatingDock(
    tabs: List<NavTab>,
    selectedRoute: String?,
    showAdd: Boolean,
    onTab: (NavTab) -> Unit,
    onAdd: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val glass = scheme.surfaceContainerHigh.copy(alpha = 0.96f)
    val border = BorderStroke(1.dp, scheme.outline.copy(alpha = 0.6f))
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .padding(bottom = 8.dp)
            .navigationBarsPadding(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier.weight(1f).height(64.dp),
            shape = RoundedCornerShape(32.dp),
            color = glass,
            border = border,
            shadowElevation = 6.dp
        ) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { t ->
                    val selected = selectedRoute == t.route
                    val tint = if (selected) scheme.onSurface else scheme.onSurfaceVariant.copy(alpha = 0.8f)
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(22.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onTab(t) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(t.icon, contentDescription = t.label, tint = tint, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.height(3.dp))
                        Text(
                            t.label,
                            color = tint,
                            fontSize = 10.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            letterSpacing = (-0.2).sp
                        )
                    }
                }
            }
        }
        if (showAdd) {
            Spacer(Modifier.width(10.dp))
            Surface(
                onClick = onAdd,
                modifier = Modifier.size(64.dp),
                shape = CircleShape,
                color = glass,
                border = border,
                shadowElevation = 6.dp
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = "Add transaction",
                        tint = scheme.onSurface,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }
}
