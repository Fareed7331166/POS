package com.easypos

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
import com.easypos.model.AppUser
import com.easypos.model.StoreSettings
import com.easypos.ui.auth.LoginScreen
import com.easypos.ui.cashier.CashierScreen
import com.easypos.ui.components.LocalSnackbar
import com.easypos.ui.components.Pill
import com.easypos.ui.customers.CustomersScreen
import com.easypos.ui.home.HomeScreen
import com.easypos.ui.inventory.InventoryScreen
import com.easypos.ui.kitchen.KitchenScreen
import com.easypos.ui.menu.MenuScreen
import com.easypos.ui.neworder.NewOrderScreen
import com.easypos.ui.orders.OrdersScreen
import com.easypos.ui.settings.SettingsScreen
import com.easypos.ui.theme.PosColors
import com.easypos.ui.theme.PosTheme
import com.easypos.util.CurrencyConfig
import kotlinx.coroutines.launch

enum class Screen(val label: String) {
    HOME("Home"), ORDERS("Orders"), KITCHEN("Kitchen"), CUSTOMERS("Customers"), INVENTORY("Inventory"),
    MENU("Menu"), CASHIER("Cashier"), SETTINGS("Settings"), NEW_ORDER("New Order"),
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
                        is AuthState.SignedIn -> MainShell(a.user)
                    }
                }
            }
        }
    }
}

@Composable
private fun MainShell(user: AppUser) {
    val container = LocalAppContainer.current
    val snackbar = remember { SnackbarHostState() }
    var screen by rememberSaveable { mutableStateOf(Screen.NEW_ORDER) }
    /** Kitchen mode hides navigation so a kitchen tablet only shows tickets. */
    var kitchenMode by rememberSaveable { mutableStateOf(false) }
    val settings by container.settings.settings().collectAsState(initial = StoreSettings())

    LaunchedEffect(settings.currencySymbol) { CurrencyConfig.symbol = settings.currencySymbol }
    LaunchedEffect(Unit) { container.syncErrors.collect { snackbar.showSnackbar(it) } }

    CompositionLocalProvider(LocalSnackbar provides snackbar) {
        Scaffold(
            containerColor = PosColors.Canvas,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = { if (!kitchenMode) TopNav(settings.storeName, screen, { screen = it }, user) },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                when (screen) {
                    Screen.HOME -> HomeScreen()
                    Screen.ORDERS -> OrdersScreen()
                    Screen.KITCHEN -> KitchenScreen(fullScreen = kitchenMode, onToggleFullScreen = { kitchenMode = !kitchenMode })
                    Screen.CUSTOMERS -> CustomersScreen()
                    Screen.INVENTORY -> InventoryScreen()
                    Screen.MENU -> MenuScreen()
                    Screen.CASHIER -> CashierScreen()
                    Screen.SETTINGS -> SettingsScreen()
                    Screen.NEW_ORDER -> NewOrderScreen(onOpenMenu = { screen = Screen.MENU })
                }
            }
        }
    }
}

@Composable
private fun TopNav(storeName: String, current: Screen, onSelect: (Screen) -> Unit, user: AppUser) {
    Surface(color = Color.White) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 1000.dp
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Logo(storeName)
                    Spacer(Modifier.weight(1f))
                    if (wide) NavPills(current, onSelect)
                    Spacer(Modifier.width(12.dp))
                    UserMenu(user)
                }
                if (!wide) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                            .horizontalScroll(rememberScrollState()),
                    ) { NavPills(current, onSelect) }
                }
                HorizontalDivider(color = PosColors.Border)
            }
        }
    }
}

@Composable
private fun NavPills(current: Screen, onSelect: (Screen) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Screen.entries.forEach { s -> Pill(s.label, s == current, { onSelect(s) }) }
    }
}

@Composable
private fun Logo(storeName: String) {
    val words = storeName.trim().ifBlank { "Easy POS" }.split(" ")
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
private fun UserMenu(user: AppUser) {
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
            Text(user.email, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = PosColors.Muted)
            DropdownMenuItem(text = { Text("Sign out") }, onClick = { open = false; scope.launch { container.auth.signOut() } })
        }
    }
}
