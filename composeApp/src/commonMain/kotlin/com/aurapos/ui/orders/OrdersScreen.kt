package com.aurapos.ui.orders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aurapos.AppContainer
import com.aurapos.LocalAppContainer
import com.aurapos.export.ExcelExports
import com.aurapos.model.InventoryItem
import com.aurapos.model.Order
import com.aurapos.model.OrderStatus
import com.aurapos.model.Product
import com.aurapos.model.StoreSettings
import com.aurapos.print.ReceiptBuilder
import com.aurapos.ui.components.BaseViewModel
import com.aurapos.ui.components.CellText
import com.aurapos.ui.components.Col
import com.aurapos.ui.components.CollectMessages
import com.aurapos.ui.components.ConfirmDialog
import com.aurapos.ui.components.DataTable
import com.aurapos.ui.components.EmptyState
import com.aurapos.ui.components.ExportButton
import com.aurapos.ui.components.PillGroup
import com.aurapos.ui.components.PosCard
import com.aurapos.ui.components.ScreenHeader
import com.aurapos.ui.components.SearchField
import com.aurapos.ui.components.StatusChip
import com.aurapos.ui.neworder.ReceiptDialog
import com.aurapos.ui.theme.PosColors
import com.aurapos.util.formatDateTime
import com.aurapos.util.money
import com.aurapos.util.startOfDay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class OrderRange(val label: String, val daysAgo: Int?) {
    TODAY("Today", 0), WEEK("Last 7 days", 6), MONTH("Last 30 days", 29), ALL("All", null)
}

enum class OrdersView(val label: String) { BILLS("Bills"), PRODUCTS("Products sold") }

/** One row of the "Products sold" view: every bill line for a product, added up. */
data class ProductSales(val name: String, val category: String, val quantity: Int, val revenue: Long, val bills: Int)

data class OrdersState(
    val view: OrdersView = OrdersView.BILLS,
    val range: OrderRange = OrderRange.TODAY,
    val limit: Int = PAGE,
    val orders: List<Order> = emptyList(),
    val search: String = "",
    val loading: Boolean = true,
    val settings: StoreSettings = StoreSettings(),
    val products: Map<String, Product> = emptyMap(),
    val inventory: Map<String, InventoryItem> = emptyMap(),
) {
    val filtered: List<Order>
        get() = if (search.isBlank()) orders else orders.filter {
            it.orderNo.contains(search, true) || it.customerName.contains(search, true) ||
                it.items.any { i -> i.name.contains(search, true) } || (it.tableNo ?: "").equals(search.trim(), true)
        }
    val canLoadMore: Boolean get() = orders.size >= limit

    val productSales: List<ProductSales>
        get() = filtered.filter { it.status != OrderStatus.VOIDED }
            .flatMap { o -> o.items.map { o.id to it } }
            .groupBy { it.second.displayName }
            .map { (name, lines) ->
                ProductSales(
                    name, lines.first().second.categoryName, lines.sumOf { it.second.quantity },
                    lines.sumOf { it.second.lineTotal }, lines.map { it.first }.distinct().size,
                )
            }
            .sortedByDescending { it.revenue }

    companion object { const val PAGE = 50 }
}

@OptIn(ExperimentalCoroutinesApi::class)
class OrdersViewModel(private val c: AppContainer) : BaseViewModel() {
    private val _state = MutableStateFlow(OrdersState())
    val state: StateFlow<OrdersState> = _state.asStateFlow()
    private val query = MutableStateFlow(OrderRange.TODAY to OrdersState.PAGE)

    init {
        viewModelScope.launch {
            query.flatMapLatest { (range, limit) -> c.orders.observe(range.daysAgo?.let { startOfDay(it) } ?: 0L, limit = limit) }
                .catch { toast("Couldn't load orders: ${it.message}") }
                .collect { list -> _state.update { it.copy(orders = list, loading = false) } }
        }
        c.settings.settings().collectInto { s -> _state.update { it.copy(settings = s) } }
        c.menu.products().collectInto { p -> _state.update { it.copy(products = p.associateBy { x -> x.id }) } }
        c.inventory.items().collectInto { i -> _state.update { it.copy(inventory = i.associateBy { x -> x.id }) } }
    }

    fun setRange(r: OrderRange) {
        _state.update { it.copy(range = r, limit = OrdersState.PAGE, loading = true) }
        query.value = r to OrdersState.PAGE
    }

    fun loadMore() {
        val next = state.value.limit + OrdersState.PAGE
        _state.update { it.copy(limit = next) }
        query.value = state.value.range to next
    }

    fun setSearch(text: String) = _state.update { it.copy(search = text) }
    fun setView(v: OrdersView) = _state.update { it.copy(view = v) }

    fun export() = launchSafe {
        val s = state.value
        val all = c.orders.fetch(s.range.daysAgo?.let { startOfDay(it) } ?: 0L)
        val rows = if (s.search.isBlank()) all else s.copy(orders = all).filtered
        if (rows.isEmpty()) { toast("No orders to export for this filter."); return@launchSafe }
        val name = ExcelExports.fileName("orders_${s.range.name.lowercase()}")
        toast(c.export(name, ExcelExports.orders(rows)))
    }

    fun print(order: Order) = launchSafe {
        val settings = state.value.settings
        c.printer.print(ReceiptBuilder.forOrder(order, settings, "Receipt (copy)"), settings)
        toast("Sent to printer")
    }

    fun void(order: Order) {
        val s = state.value
        c.orders.void(order, c.userEmail, s.products, s.inventory)
        toast("Order #${order.orderNo} voided and stock restored")
    }
}

@Composable
fun OrdersScreen() {
    val c = LocalAppContainer.current
    val vm = viewModel { OrdersViewModel(c) }
    val s by vm.state.collectAsState()
    CollectMessages(vm.messages)
    var selected by remember { mutableStateOf<Order?>(null) }
    var confirmVoid by remember { mutableStateOf<Order?>(null) }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenHeader("Orders", "${s.filtered.size} orders  |  ${s.filtered.filter { it.status == OrderStatus.PAID }.sumOf { it.total }.money()} paid") {
            ExportButton(vm::export)
        }
        PosCard(Modifier.fillMaxWidth().weight(1f)) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillGroup(OrdersView.entries, s.view, { it.label }, vm::setView)
                PillGroup(OrderRange.entries, s.range, { it.label }, vm::setRange, Modifier.weight(1f))
                SearchField(s.search, vm::setSearch, "Order, customer, item or table", Modifier.width(260.dp))
            }
            if (s.view == OrdersView.PRODUCTS) DataTable(
                rows = s.productSales,
                key = { it.name },
                modifier = Modifier.fillMaxSize(),
                minWidth = 600.dp,
                empty = { EmptyState("No products sold", "Products from the bills in this period appear here.") },
                columns = listOf(
                    Col("Product", 2f) { CellText(it.name, bold = true) },
                    Col("Category", 1.2f) { CellText(it.category.ifBlank { "-" }, muted = true) },
                    Col("Qty sold", 0.8f, Alignment.End) { CellText("${it.quantity}") },
                    Col("On bills", 0.8f, Alignment.End) { CellText("${it.bills}", muted = true) },
                    Col("Revenue", 1f, Alignment.End) { CellText(it.revenue.money(), bold = true) },
                ),
            ) else DataTable(
                rows = s.filtered,
                key = { it.id },
                onRowClick = { selected = it },
                modifier = Modifier.fillMaxSize(),
                empty = { EmptyState(if (s.loading) "Loading orders" else "No orders yet", "Orders you take appear here.") },
                columns = listOf(
                    Col("Order no", 1.1f) { CellText("#${it.orderNo}", bold = true) },
                    Col("Date", 1.2f) { CellText(it.createdAt.formatDateTime(), muted = true) },
                    Col("Type", 0.9f) { CellText(it.type.label + (it.tableNo?.let { t -> " / T$t" } ?: "")) },
                    Col("Customer", 1.1f) { CellText(it.customerName) },
                    Col("Items", 2f) { CellText(it.itemSummary, muted = true) },
                    Col("Payment", 0.8f) { CellText(it.paymentMethod.label) },
                    Col("Total", 1f, Alignment.End) { CellText(it.total.money(), bold = true) },
                    Col("Status", 0.8f, Alignment.End) {
                        when (it.status) {
                            OrderStatus.PAID -> StatusChip("Paid", PosColors.Green, PosColors.GreenSoft)
                            OrderStatus.OPEN -> StatusChip("Unpaid", PosColors.Amber, PosColors.AmberSoft)
                            OrderStatus.VOIDED -> StatusChip("Voided", PosColors.Danger, PosColors.DangerSoft)
                        }
                    },
                ),
                footer = {
                    if (s.canLoadMore) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton(onClick = vm::loadMore) { Text("Load more", color = PosColors.Orange) }
                    }
                },
            )
        }
    }

    selected?.let { order ->
        val live = s.orders.firstOrNull { it.id == order.id } ?: order
        ReceiptDialog(
            live, s.settings, onPrint = { vm.print(live) }, onDismiss = { selected = null },
            extraAction = if (live.status != OrderStatus.VOIDED && c.role.canVoid) ({
                TextButton(onClick = { confirmVoid = live }) { Text("Void order", color = PosColors.Danger) }
            }) else null,
        )
    }
    confirmVoid?.let { order ->
        ConfirmDialog(
            title = "Void order #${order.orderNo}?",
            body = "The order stays in history marked as voided, and its ingredients go back into stock. This can't be undone.",
            confirmText = "Void order",
            onConfirm = { vm.void(order); selected = null },
            onDismiss = { confirmVoid = null },
        )
    }
}
