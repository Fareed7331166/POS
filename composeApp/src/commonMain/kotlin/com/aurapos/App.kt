package com.aurapos

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.network.ktor3.KtorNetworkFetcherFactory
import com.aurapos.model.AppUser
import com.aurapos.model.Order
import com.aurapos.model.Role
import com.aurapos.model.StaffMember
import com.aurapos.ui.components.PosCard
import com.aurapos.ui.components.PrimaryButton
import com.aurapos.ui.openbills.OpenBillsScreen
import com.aurapos.ui.staff.StaffScreen
import com.aurapos.ui.help.HelpScreen
import com.aurapos.ui.help.ScreenHelpDialog
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.key
import com.aurapos.model.StoreSettings
import com.aurapos.ui.auth.LoginScreen
import com.aurapos.ui.cashier.CashierScreen
import com.aurapos.ui.components.LocalSnackbar
import com.aurapos.ui.components.Pill
import com.aurapos.ui.customers.CustomersScreen
import com.aurapos.ui.home.HomeScreen
import com.aurapos.ui.inventory.InventoryScreen
import com.aurapos.ui.kitchen.KitchenScreen
import com.aurapos.ui.menu.MenuScreen
import com.aurapos.ui.neworder.NewOrderScreen
import com.aurapos.ui.orders.OrdersScreen
import com.aurapos.ui.settings.SettingsScreen
import com.aurapos.ui.theme.PosColors
import com.aurapos.ui.theme.PosTheme
import com.aurapos.util.CurrencyConfig
import kotlinx.coroutines.launch

enum class Screen(val label: String) {
    HOME("Home"), OPEN_BILLS("Open bills"), ORDERS("Orders"), KITCHEN("Kitchen"), CUSTOMERS("Customers"),
    INVENTORY("Inventory"), MENU("Menu"), CASHIER("Cashier"), STAFF("Staff"), SETTINGS("Settings"), HELP("Help"), NEW_ORDER("New Order"),
}

/** Which screens each role sees. Firestore rules enforce the same limits on the server. */
fun Role.screens(): List<Screen> = when (this) {
    Role.ADMIN -> Screen.entries
    Role.CASHIER -> listOf(Screen.OPEN_BILLS, Screen.ORDERS, Screen.KITCHEN, Screen.CUSTOMERS, Screen.CASHIER, Screen.HELP, Screen.NEW_ORDER)
    Role.ORDER_TAKER -> listOf(Screen.OPEN_BILLS, Screen.KITCHEN, Screen.HELP, Screen.NEW_ORDER)
    Role.KITCHEN -> listOf(Screen.KITCHEN, Screen.HELP)
    Role.PENDING -> emptyList()
}

private sealed interface AuthState {
    data object Loading : AuthState
    data object SignedOut : AuthState
    data class SignedIn(val user: AppUser) : AuthState
}

@Composable
fun App(container: AppContainer) {
    setSingletonImageLoaderFactory { context ->
        ImageLoader.Builder(context).components { add(KtorNetworkFetcherFactory()) }.build()
    }
    CompositionLocalProvider(LocalAppContainer provides container) {
        PosTheme {
            var auth by remember { mutableStateOf<AuthState>(AuthState.Loading) }
            LaunchedEffect(Unit) {
                container.auth.currentUser.collect { user ->
                    container.userEmail = user?.email ?: ""
                    auth = if (user == null) AuthState.SignedOut else AuthState.SignedIn(user)
                }
            }
            Surface(Modifier.fillMaxSize(), color = PosColors.Canvas) {
                Box(Modifier.safeDrawingPadding()) {
                    when (val a = auth) {
                        AuthState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = PosColors.Orange)
                        }
                        AuthState.SignedOut -> LoginScreen()
                        is AuthState.SignedIn -> StaffGate(a.user)
                    }
                }
            }
        }
    }
}

/** Loads (or creates) the staff profile and shows the app only to approved, active staff. */
@Composable
private fun StaffGate(user: AppUser) {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val member by remember(user.uid) { container.staff.member(user.uid) }.collectAsState(initial = null)
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(user.uid) {
        try {
            container.staff.ensureProfile(user.uid, user.email, container.pendingName)
        } catch (e: Throwable) {
            error = e.message
        }
    }
    val m = member
    when {
        m == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = PosColors.Orange)
                error?.let { Text("Couldn't load your profile: $it", Modifier.padding(16.dp), color = PosColors.Danger) }
            }
        }
        m.role == Role.PENDING || !m.active -> Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            PosCard(Modifier.widthIn(max = 440.dp), padding = 24.dp) {
                Text(if (m.active) "Waiting for approval" else "Account deactivated", style = MaterialTheme.typography.titleLarge)
                Text(
                    if (m.active) "Ask the restaurant admin to open Staff and give ${m.email} a role. This screen updates by itself."
                    else "An admin has turned off sign-in for ${m.email}.",
                    color = PosColors.Muted, modifier = Modifier.padding(vertical = 12.dp),
                )
                PrimaryButton("Sign out", { scope.launch { container.auth.signOut() } }, Modifier.fillMaxWidth())
            }
        }
        else -> {
            LaunchedEffect(user.uid) { container.staff.touchLogin(user.uid) }
            container.role = m.role
            key(m.role) { MainShell(user, m) }
        }
    }
}

@Composable
private fun MainShell(user: AppUser, member: StaffMember) {
    val container = LocalAppContainer.current
    val snackbar = remember { SnackbarHostState() }
    val allowed = member.role.screens()
    var selected by rememberSaveable { mutableStateOf(if (member.role == Role.KITCHEN) Screen.KITCHEN else Screen.NEW_ORDER) }
    val screen = if (selected in allowed) selected else allowed.first()
    /** Kitchen mode hides navigation so a kitchen tablet only shows tickets. */
    var kitchenMode by rememberSaveable { mutableStateOf(member.role == Role.KITCHEN) }
    /** Open bill being extended from Open bills > Add items. */
    var appendTarget by remember { mutableStateOf<Order?>(null) }
    var showHelp by remember { mutableStateOf(false) }
    if (showHelp) ScreenHelpDialog(screen, onOpenAllHelp = { selected = Screen.HELP; kitchenMode = false }, onDismiss = { showHelp = false })
    val settings by container.settings.settings().collectAsState(initial = StoreSettings())

    LaunchedEffect(settings.currencySymbol) { CurrencyConfig.symbol = settings.currencySymbol }
    LaunchedEffect(Unit) { container.syncErrors.collect { snackbar.showSnackbar(it) } }

    CompositionLocalProvider(LocalSnackbar provides snackbar) {
        Scaffold(
            containerColor = PosColors.Canvas,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                if (!kitchenMode) TopNav(settings.storeName, screen, allowed, { selected = it; appendTarget = null }, user, member, onHelp = { showHelp = true })
            },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                when (screen) {
                    Screen.HOME -> HomeScreen()
                    Screen.ORDERS -> OrdersScreen()
                    Screen.KITCHEN -> KitchenScreen(
                        fullScreen = kitchenMode,
                        onToggleFullScreen = { kitchenMode = !kitchenMode },
                        canManageStations = member.role.canManage,
                        onHelp = { showHelp = true },
                    )
                    Screen.OPEN_BILLS -> OpenBillsScreen(onAddItems = { appendTarget = it; selected = Screen.NEW_ORDER })
                    Screen.STAFF -> StaffScreen()
                    Screen.HELP -> HelpScreen(member.role)
                    Screen.CUSTOMERS -> CustomersScreen()
                    Screen.INVENTORY -> InventoryScreen()
                    Screen.MENU -> MenuScreen()
                    Screen.CASHIER -> CashierScreen()
                    Screen.SETTINGS -> SettingsScreen()
                    Screen.NEW_ORDER -> NewOrderScreen(
                        onOpenMenu = { if (member.role.canManage) selected = Screen.MENU },
                        appendTo = appendTarget,
                        onAppendFinished = { if (appendTarget != null) { appendTarget = null; selected = Screen.OPEN_BILLS } },
                    )
                }
            }
        }
    }
}

@Composable
private fun TopNav(
    storeName: String,
    current: Screen,
    allowed: List<Screen>,
    onSelect: (Screen) -> Unit,
    user: AppUser,
    member: StaffMember,
    onHelp: () -> Unit,
) {
    Surface(color = Color.White) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 1000.dp
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Logo(storeName)
                    Spacer(Modifier.weight(1f))
                    if (wide) NavPills(current, allowed, onSelect)
                    Spacer(Modifier.width(8.dp))
                    Surface(onClick = onHelp, shape = CircleShape, color = PosColors.Canvas) {
                        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                            Text("?", fontWeight = FontWeight.Bold, color = PosColors.Ink, fontSize = 18.sp)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    UserMenu(user, member)
                }
                if (!wide) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                            .horizontalScroll(rememberScrollState()),
                    ) { NavPills(current, allowed, onSelect) }
                }
                HorizontalDivider(color = PosColors.Border)
            }
        }
    }
}

@Composable
private fun NavPills(current: Screen, allowed: List<Screen>, onSelect: (Screen) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        allowed.forEach { s -> Pill(s.label, s == current, { onSelect(s) }) }
    }
}

@Composable
private fun Logo(storeName: String) {
    val words = storeName.trim().ifBlank { "AURA POS" }.split(" ")
    Text(
        buildAnnotatedString {
            append(words.dropLast(1).joinToString(" "))
            if (words.size > 1) append(" ")
            withStyle(SpanStyle(color = PosColors.Orange)) { append(words.last()) }
        },
        fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1,
    )
}

@Composable
private fun UserMenu(user: AppUser, member: StaffMember) {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    Box {
        Surface(onClick = { open = true }, shape = CircleShape, color = PosColors.Ink) {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Text(user.email.firstOrNull()?.uppercase() ?: "U", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(Color.White)) {
            Text("${member.displayName}  |  ${member.role.label}", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.titleSmall)
            Text(user.email, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = PosColors.Muted)
            DropdownMenuItem(text = { Text("Sign out") }, onClick = { open = false; scope.launch { container.auth.signOut() } })
        }
    }
}
