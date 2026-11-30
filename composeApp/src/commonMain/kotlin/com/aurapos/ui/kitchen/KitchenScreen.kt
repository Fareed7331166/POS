package com.aurapos.ui.kitchen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aurapos.AppContainer
import com.aurapos.LocalAppContainer
import com.aurapos.export.ExcelExports
import com.aurapos.model.Category
import com.aurapos.model.KitchenStation
import com.aurapos.model.KitchenTicket
import com.aurapos.model.StoreSettings
import com.aurapos.model.TicketStatus
import com.aurapos.print.ReceiptBuilder
import com.aurapos.ui.components.BaseViewModel
import com.aurapos.ui.components.CollectMessages
import com.aurapos.ui.components.EmptyState
import com.aurapos.ui.components.ExportButton
import com.aurapos.ui.components.Pill
import com.aurapos.ui.components.PillGroup
import com.aurapos.ui.components.PosCard
import com.aurapos.ui.components.PrimaryButton
import com.aurapos.ui.components.StatusChip
import com.aurapos.ui.theme.PosColors
import com.aurapos.util.formatTime
import com.aurapos.util.nowMillis
import com.aurapos.util.startOfDay
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class KitchenTab(val label: String) { ACTIVE("In progress"), READY("Ready"), SERVED("Served"), BOARD("Pickup board") }

/** Minutes after which an active ticket turns amber, then red. */
private const val WARN_MINUTES = 10
private const val LATE_MINUTES = 20

data class KitchenState(
    val tickets: List<KitchenTicket> = emptyList(),
    val stations: List<KitchenStation> = emptyList(),
    val categories: List<Category> = emptyList(),
    val settings: StoreSettings = StoreSettings(),
    val stationFilter: String? = null,
    val tab: KitchenTab = KitchenTab.ACTIVE,
    val loaded: Boolean = false,
) {
    private val forStation: List<KitchenTicket>
        get() = tickets.filter { it.status != TicketStatus.CANCELLED && (stationFilter == null || it.stationId == stationFilter) }

    val active: List<KitchenTicket> get() = forStation.filter { it.isActive }
    val ready: List<KitchenTicket> get() = forStation.filter { it.status == TicketStatus.READY }
    val served: List<KitchenTicket>
        get() = forStation.filter { it.status == TicketStatus.SERVED && it.createdAt >= startOfDay(0) }.sortedByDescending { it.servedAt }

    /** Pickup board works per order: an order is ready when every one of its station tickets is ready. */
    val boardPreparing: List<KitchenTicket>
        get() = ordersByState().filter { (_, list) -> list.any { it.isActive } }.map { it.second.first() }
    val boardReady: List<KitchenTicket>
        get() = ordersByState().filter { (_, list) -> list.none { it.isActive } && list.any { it.status == TicketStatus.READY } }.map { it.second.first() }

    private fun ordersByState(): List<Pair<String, List<KitchenTicket>>> =
        tickets.filter { it.status != TicketStatus.CANCELLED && it.status != TicketStatus.SERVED }
            .groupBy { it.orderId }.toList().sortedBy { it.second.first().createdAt }

    /** Stations to show as filters: configured ones plus the default "Kitchen" if any ticket uses it. */
    val stationOptions: List<KitchenStation>
        get() = stations + (if (stations.none { it.id == KitchenStation.DEFAULT_ID } && tickets.any { it.stationId == KitchenStation.DEFAULT_ID }) listOf(KitchenStation.Default) else emptyList())
}

class KitchenViewModel(private val c: AppContainer) : BaseViewModel() {
    private val _state = MutableStateFlow(KitchenState())
    val state: StateFlow<KitchenState> = _state.asStateFlow()

    init {
        c.kitchen.tickets().collectInto { list -> _state.update { it.copy(tickets = list, loaded = true) } }
        c.kitchen.stations().collectInto { list -> _state.update { it.copy(stations = list) } }
        c.menu.categories().collectInto { list -> _state.update { it.copy(categories = list) } }
        c.settings.settings().collectInto { s -> _state.update { it.copy(settings = s) } }
    }

    fun setTab(t: KitchenTab) = _state.update { it.copy(tab = t) }
    fun setStation(id: String?) = _state.update { it.copy(stationFilter = id) }

    fun start(t: KitchenTicket) = c.kitchen.setStatus(t, TicketStatus.PREPARING)
    fun ready(t: KitchenTicket) = c.kitchen.setStatus(t, TicketStatus.READY)
    fun serve(t: KitchenTicket) = c.kitchen.setStatus(t, TicketStatus.SERVED)
    fun recall(t: KitchenTicket) { c.kitchen.setStatus(t, TicketStatus.PREPARING); toast("#${t.shortNo} moved back to in progress") }
    fun toggleItem(t: KitchenTicket, index: Int) = c.kitchen.toggleItem(t, index)

    /** From the pickup board: hand over the whole order (all its stations). */
    fun serveOrder(orderId: String) {
        state.value.tickets.filter { it.orderId == orderId && it.status == TicketStatus.READY }.forEach { serve(it) }
    }

    fun print(t: KitchenTicket) = launchSafe {
        val s = state.value
        val station = s.stations.firstOrNull { it.id == t.stationId }
        val target = if (station == null || station.printerIp.isBlank()) s.settings else s.settings.copy(printerIp = station.printerIp)
        c.printer.print(ReceiptBuilder.kitchenTicket(t, target), target)
        toast("Ticket #${t.shortNo} sent to printer")
    }

    fun saveStation(st: KitchenStation) {
        if (st.name.isBlank()) { toast("Enter a station name."); return }
        c.kitchen.saveStation(st.copy(name = st.name.trim(), sortOrder = if (st.id.isBlank()) state.value.stations.size + 1 else st.sortOrder))
        toast("${st.name} saved")
    }

    fun deleteStation(st: KitchenStation) { c.kitchen.deleteStation(st.id); toast("${st.name} deleted. Its categories now go to Kitchen.") }

    fun export() = launchSafe {
        val list = c.kitchen.fetchTickets(startOfDay(0))
        if (list.isEmpty()) { toast("No kitchen tickets today."); return@launchSafe }
        val name = ExcelExports.fileName("kitchen")
        toast(c.export(name, ExcelExports.kitchen(list)))
    }
}

@Composable
fun KitchenScreen(fullScreen: Boolean, onToggleFullScreen: () -> Unit, canManageStations: Boolean = true, onHelp: () -> Unit = {}) {
    val c = LocalAppContainer.current
    val vm = viewModel { KitchenViewModel(c) }
    val s by vm.state.collectAsState()
    CollectMessages(vm.messages)
    var showStations by remember { mutableStateOf(false) }

    // Re-render every 15 s so ticket timers and colours stay current.
    var now by remember { mutableLongStateOf(nowMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); now = nowMillis() } }

    Column(Modifier.fillMaxSize().background(PosColors.Ink.copy(alpha = if (fullScreen) 1f else 0f)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PosCard(Modifier.fillMaxWidth(), padding = 10.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Kitchen", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.width(4.dp))
                PillGroup(
                    KitchenTab.entries, s.tab,
                    { when (it) { KitchenTab.ACTIVE -> "In progress (${s.active.size})"; KitchenTab.READY -> "Ready (${s.ready.size})"; else -> it.label } },
                    vm::setTab, Modifier.weight(1f),
                )
                if (fullScreen) TextButton(onClick = onHelp) { Text("Help") }
                if (canManageStations) IconButton(onClick = { showStations = true }) { Icon(Icons.Rounded.Settings, "Kitchen stations") }
                IconButton(onClick = onToggleFullScreen) {
                    Icon(if (fullScreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, if (fullScreen) "Exit kitchen mode" else "Kitchen mode")
                }
            }
            if (s.stationOptions.isNotEmpty() && s.tab != KitchenTab.BOARD) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Station", color = PosColors.Muted, style = MaterialTheme.typography.labelMedium)
                    Pill("All", s.stationFilter == null, { vm.setStation(null) }, color = PosColors.Green)
                    s.stationOptions.forEach { st -> Pill(st.name, s.stationFilter == st.id, { vm.setStation(st.id) }, color = PosColors.Green) }
                    Spacer(Modifier.weight(1f))
                    ExportButton(vm::export, "Export today")
                }
            }
        }

        when (s.tab) {
            KitchenTab.BOARD -> PickupBoard(s, onServe = vm::serveOrder, modifier = Modifier.weight(1f))
            else -> {
                val list = when (s.tab) { KitchenTab.ACTIVE -> s.active; KitchenTab.READY -> s.ready; else -> s.served }
                if (list.isEmpty()) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.TopCenter) {
                        PosCard(Modifier.fillMaxWidth()) {
                            EmptyState(
                                when (s.tab) { KitchenTab.ACTIVE -> if (s.loaded) "All caught up" else "Loading tickets"; KitchenTab.READY -> "Nothing waiting"; else -> "Nothing served yet today" },
                                when (s.tab) { KitchenTab.ACTIVE -> "New orders appear here the moment the cashier takes payment."; KitchenTab.READY -> "Tickets marked ready wait here until they're served."; else -> "Served tickets from today are listed here." },
                                Modifier.fillMaxWidth(),
                            )
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(280.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    ) {
                        items(list, key = { it.id }) { t ->
                            TicketCard(
                                t, now, showStation = s.stationFilter == null && s.stationOptions.size > 1,
                                onToggleItem = { i -> vm.toggleItem(t, i) },
                                onStart = { vm.start(t) }, onReady = { vm.ready(t) },
                                onServe = { vm.serve(t) }, onRecall = { vm.recall(t) }, onPrint = { vm.print(t) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showStations) {
        StationsDialog(s.stations, s.categories, onSave = vm::saveStation, onDelete = vm::deleteStation, onDismiss = { showStations = false })
    }
}

private fun elapsedText(from: Long, now: Long): String {
    val mins = ((now - from) / 60_000).coerceAtLeast(0)
    return if (mins < 60) "$mins min" else "${mins / 60} h ${mins % 60} min"
}

@Composable
private fun TicketCard(
    t: KitchenTicket,
    now: Long,
    showStation: Boolean,
    onToggleItem: (Int) -> Unit,
    onStart: () -> Unit,
    onReady: () -> Unit,
    onServe: () -> Unit,
    onRecall: () -> Unit,
    onPrint: () -> Unit,
) {
    val minutes = (now - t.createdAt) / 60_000
    val header = when {
        t.status == TicketStatus.READY -> PosColors.Blue
        t.status == TicketStatus.SERVED -> PosColors.Muted
        minutes >= LATE_MINUTES -> PosColors.Danger
        minutes >= WARN_MINUTES -> PosColors.Amber
        else -> PosColors.Green
    }
    Surface(shape = RoundedCornerShape(14.dp), color = Color.White, border = BorderStroke(2.dp, header)) {
        Column {
            Row(Modifier.fillMaxWidth().background(header).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("#${t.shortNo}", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text(
                        t.type.label + (t.tableNo?.let { "  |  Table $it" } ?: "") + (if (showStation) "  |  ${t.stationName}" else ""),
                        color = Color.White, style = MaterialTheme.typography.labelMedium,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        if (t.status == TicketStatus.SERVED) "Served ${t.servedAt?.formatTime() ?: ""}" else elapsedText(t.createdAt, now),
                        color = Color.White, style = MaterialTheme.typography.titleMedium,
                    )
                    Text("In at ${t.createdAt.formatTime()}", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall)
                }
            }
            if (t.status == TicketStatus.NEW) {
                Box(Modifier.padding(start = 14.dp, top = 8.dp)) { StatusChip("New", PosColors.Orange, PosColors.OrangeSoft) }
            }
            Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                t.items.forEachIndexed { i, item ->
                    val clickable = t.isActive
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .then(if (clickable) Modifier.clickable { onToggleItem(i) } else Modifier)
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            Modifier.size(22.dp).clip(CircleShape).background(if (item.done) PosColors.Green else PosColors.Canvas),
                            contentAlignment = Alignment.Center,
                        ) { if (item.done) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${item.quantity} x ${item.displayName}",
                                style = MaterialTheme.typography.titleMedium,
                                textDecoration = if (item.done) TextDecoration.LineThrough else null,
                                color = if (item.done) PosColors.Muted else PosColors.Ink,
                            )
                            if (item.note.isNotBlank()) {
                                Text(item.note, color = PosColors.Orange, fontStyle = FontStyle.Italic, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    if (i < t.items.lastIndex) HorizontalDivider(color = PosColors.Border)
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onPrint) { Icon(Icons.Rounded.Print, "Print ticket", tint = PosColors.Muted) }
                Spacer(Modifier.weight(1f))
                when (t.status) {
                    TicketStatus.NEW -> {
                        OutlinedButton(onClick = onStart) { Text("Start") }
                        Spacer(Modifier.width(8.dp))
                        PrimaryButton("Ready", onReady, color = PosColors.Green)
                    }
                    TicketStatus.PREPARING -> PrimaryButton(
                        if (t.items.all { it.done }) "Mark ready" else "Ready (${t.items.count { it.done }}/${t.items.size})",
                        onReady, color = PosColors.Green,
                    )
                    TicketStatus.READY -> {
                        TextButton(onClick = onRecall) { Text("Recall") }
                        PrimaryButton("Served", onServe, color = PosColors.Blue)
                    }
                    TicketStatus.SERVED -> TextButton(onClick = onRecall) { Text("Recall") }
                    TicketStatus.CANCELLED -> Unit
                }
            }
        }
    }
}

/** Customer-facing board, like ComposeXPOS's calling machine: Preparing on the left, Ready on the right. */
@Composable
private fun PickupBoard(s: KitchenState, onServe: (String) -> Unit, modifier: Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BoardColumn("Preparing", s.boardPreparing, PosColors.Amber, null, Modifier.weight(1f).fillMaxHeight())
        BoardColumn("Ready for pickup", s.boardReady, PosColors.Green, onServe, Modifier.weight(1f).fillMaxHeight())
    }
}

@Composable
private fun BoardColumn(title: String, tickets: List<KitchenTicket>, color: Color, onTap: ((String) -> Unit)?, modifier: Modifier) {
    PosCard(modifier) {
        Box(Modifier.fillMaxWidth().background(color).padding(16.dp)) {
            Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }
        if (onTap != null && tickets.isNotEmpty()) {
            Text("Tap a number when the order is handed over.", Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall, color = PosColors.Muted)
        }
        if (tickets.isEmpty()) {
            Text("-", Modifier.padding(24.dp), color = PosColors.Muted, fontSize = 28.sp)
        } else {
            LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(tickets, key = { it.orderId }) { t ->
                    Surface(
                        onClick = { onTap?.invoke(t.orderId) }, enabled = onTap != null,
                        shape = RoundedCornerShape(12.dp), color = color.copy(alpha = 0.12f),
                    ) {
                        Column(Modifier.padding(vertical = 14.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(t.shortNo, fontSize = 34.sp, fontWeight = FontWeight.Bold, color = color)
                            t.tableNo?.let { Text("Table $it", style = MaterialTheme.typography.labelMedium, color = PosColors.Muted) }
                        }
                    }
                }
            }
        }
    }
}
