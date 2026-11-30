package com.easypos.ui.openbills

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.easypos.AppContainer
import com.easypos.LocalAppContainer
import com.easypos.model.InventoryItem
import com.easypos.model.KitchenTicket
import com.easypos.model.Order
import com.easypos.model.PaymentMethod
import com.easypos.model.Product
import com.easypos.model.StoreSettings
import com.easypos.model.TicketStatus
import com.easypos.print.ReceiptBuilder
import com.easypos.ui.components.BaseViewModel
import com.easypos.ui.components.CollectMessages
import com.easypos.ui.components.ConfirmDialog
import com.easypos.ui.components.EmptyState
import com.easypos.ui.components.PosCard
import com.easypos.ui.components.PrimaryButton
import com.easypos.ui.components.ScreenHeader
import com.easypos.ui.components.SearchField
import com.easypos.ui.components.StatusChip
import com.easypos.ui.neworder.ConfirmOrderDialog
import com.easypos.ui.neworder.PaymentSummary
import com.easypos.ui.neworder.ReceiptDialog
import com.easypos.ui.theme.PosColors
import com.easypos.util.formatTime
import com.easypos.util.money
import com.easypos.util.nowMillis
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class OpenBillsState(
    val orders: List<Order> = emptyList(),
    val tickets: List<KitchenTicket> = emptyList(),
    val settings: StoreSettings = StoreSettings(),
    val products: Map<String, Product> = emptyMap(),
    val inventory: Map<String, InventoryItem> = emptyMap(),
    val search: String = "",
    val receipt: Order? = null,
    val loaded: Boolean = false,
) {
    val filtered: List<Order>
        get() = if (search.isBlank()) orders else orders.filter {
            (it.tableNo ?: "").equals(search.trim(), true) || it.orderNo.contains(search, true) || it.customerName.contains(search, true)
        }

    /** Kitchen progress for an order: "Preparing", "Ready" or "Served". */
    fun kitchenStatus(order: Order): TicketStatus? {
        val list = tickets.filter { it.orderId == order.id && it.status != TicketStatus.CANCELLED }
        return when {
            list.isEmpty() -> null
            list.any { it.isActive } -> TicketStatus.PREPARING
            list.any { it.status == TicketStatus.READY } -> TicketStatus.READY
            else -> TicketStatus.SERVED
        }
    }
}

class OpenBillsViewModel(private val c: AppContainer) : BaseViewModel() {
    private val _state = MutableStateFlow(OpenBillsState())
    val state: StateFlow<OpenBillsState> = _state.asStateFlow()
    val role get() = c.role

    init {
        c.orders.observeOpen().collectInto { list -> _state.update { it.copy(orders = list, loaded = true) } }
        c.kitchen.tickets().collectInto { list -> _state.update { it.copy(tickets = list) } }
        c.settings.settings().collectInto { s -> _state.update { it.copy(settings = s) } }
        c.menu.products().collectInto { p -> _state.update { it.copy(products = p.associateBy { x -> x.id }) } }
        c.inventory.items().collectInto { i -> _state.update { it.copy(inventory = i.associateBy { x -> x.id }) } }
    }

    fun setSearch(text: String) = _state.update { it.copy(search = text) }
    fun dismissReceipt() = _state.update { it.copy(receipt = null) }

    fun pay(order: Order, method: PaymentMethod, cash: Long) {
        if (!c.role.canTakePayment) { toast("Only cashiers can take payment."); return }
        val paid = c.orders.settle(order, method, if (method == PaymentMethod.CASH) cash else order.total, c.userEmail)
        _state.update { it.copy(receipt = paid) }
    }

    fun printBill(order: Order) = launchSafe {
        val s = state.value.settings
        c.printer.print(ReceiptBuilder.forOrder(order, s, "Bill"), s)
        toast("Bill sent to printer")
    }

    fun printReceipt(order: Order) = launchSafe {
        val s = state.value.settings
        c.printer.print(ReceiptBuilder.forOrder(order, s), s)
        toast("Sent to printer")
    }

    fun cancel(order: Order) {
        val s = state.value
        c.orders.void(order, c.userEmail, s.products, s.inventory)
        toast("Order #${order.orderNo} cancelled and stock restored")
    }
}

@Composable
fun OpenBillsScreen(onAddItems: (Order) -> Unit) {
    val c = LocalAppContainer.current
    val vm = viewModel { OpenBillsViewModel(c) }
    val s by vm.state.collectAsState()
    CollectMessages(vm.messages)
    var paying by remember { mutableStateOf<Order?>(null) }
    var cancelling by remember { mutableStateOf<Order?>(null) }
    var now by remember { mutableLongStateOf(nowMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = nowMillis() } }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenHeader(
            "Open bills",
            "${s.orders.size} unpaid  |  ${s.orders.sumOf { it.total }.money()} to collect",
        ) { SearchField(s.search, vm::setSearch, "Table or order", Modifier.width(220.dp)) }

        if (s.filtered.isEmpty()) {
            PosCard(Modifier.fillMaxWidth()) {
                EmptyState(
                    if (s.loaded) "No open bills" else "Loading",
                    "Orders sent to the kitchen without payment wait here until the cashier settles them.",
                    Modifier.fillMaxWidth(),
                )
            }
        } else {
            LazyVerticalGrid(
                GridCells.Adaptive(300.dp), Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(s.filtered, key = { it.id }) { order ->
                    BillCard(
                        order, s.kitchenStatus(order), now,
                        canPay = vm.role.canTakePayment, canCancel = vm.role.canVoid,
                        onAddItems = { onAddItems(order) }, onPrint = { vm.printBill(order) },
                        onPay = { paying = order }, onCancel = { cancelling = order },
                    )
                }
            }
        }
    }

    paying?.let { order ->
        ConfirmOrderDialog(
            PaymentSummary.of(order), title = "Payment for #${order.orderNo}",
            onDismiss = { paying = null },
            onConfirm = { method, cash -> vm.pay(order, method, cash); paying = null },
        )
    }
    cancelling?.let { order ->
        ConfirmDialog(
            "Cancel order #${order.orderNo}?", "Kitchen tickets are cancelled and ingredients go back into stock.",
            "Cancel order", onConfirm = { vm.cancel(order) }, onDismiss = { cancelling = null },
        )
    }
    s.receipt?.let { order -> ReceiptDialog(order, s.settings, onPrint = { vm.printReceipt(order) }, onDismiss = vm::dismissReceipt) }
}

@Composable
private fun BillCard(
    order: Order,
    kitchen: TicketStatus?,
    now: Long,
    canPay: Boolean,
    canCancel: Boolean,
    onAddItems: () -> Unit,
    onPrint: () -> Unit,
    onPay: () -> Unit,
    onCancel: () -> Unit,
) {
    PosCard(Modifier.fillMaxWidth(), padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(order.tableNo?.let { "Table $it" } ?: order.type.label, style = MaterialTheme.typography.titleLarge)
                Text(
                    "#${order.orderNo}  |  ${order.createdAt.formatTime()}  |  ${(now - order.createdAt) / 60_000} min",
                    style = MaterialTheme.typography.bodySmall, color = PosColors.Muted,
                )
            }
            when (kitchen) {
                TicketStatus.READY -> StatusChip("Food ready", PosColors.Blue, PosColors.BlueSoft)
                TicketStatus.SERVED -> StatusChip("Served", PosColors.Green, PosColors.GreenSoft)
                null -> Unit
                else -> StatusChip("In kitchen", PosColors.Amber, PosColors.AmberSoft)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(order.itemSummary, maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        Text(
            "Taken by ${order.createdBy.substringBefore('@').ifBlank { "-" }}" + (if (order.rounds > 1) "  |  ${order.rounds - 1} add-on(s)" else ""),
            style = MaterialTheme.typography.bodySmall, color = PosColors.Muted,
        )
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = PosColors.Border)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Total", Modifier.weight(1f), color = PosColors.Muted)
            Text(order.total.money(), style = MaterialTheme.typography.titleLarge, color = PosColors.Orange)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onAddItems, modifier = Modifier.weight(1f)) { Text("Add items") }
            OutlinedButton(onClick = onPrint, modifier = Modifier.weight(1f)) { Text("Print bill") }
        }
        if (canPay) {
            Spacer(Modifier.height(8.dp))
            PrimaryButton("Take payment", onPay, Modifier.fillMaxWidth(), color = PosColors.Green)
        }
        if (canCancel) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextButton(onClick = onCancel) { Text("Cancel order", color = PosColors.Danger) }
            }
        }
    }
}
