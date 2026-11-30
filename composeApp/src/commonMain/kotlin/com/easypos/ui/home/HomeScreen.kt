package com.easypos.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.easypos.AppContainer
import com.easypos.LocalAppContainer
import com.easypos.model.InventoryItem
import com.easypos.model.Order
import com.easypos.model.OrderStatus
import com.easypos.model.PaymentMethod
import com.easypos.ui.components.BaseViewModel
import com.easypos.ui.components.CollectMessages
import com.easypos.ui.components.PosCard
import com.easypos.ui.components.ScreenHeader
import com.easypos.ui.components.StatCard
import com.easypos.ui.components.StatusChip
import com.easypos.ui.theme.PosColors
import com.easypos.util.formatDate
import com.easypos.util.money
import com.easypos.util.startOfDay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class HomeState(val week: List<Order> = emptyList(), val inventory: List<InventoryItem> = emptyList()) {
    private val todayStart: Long get() = startOfDay(0)
    val today: List<Order> get() = week.filter { it.createdAt >= todayStart && it.status == OrderStatus.PAID }
    val sales: Long get() = today.sumOf { it.total }
    val avg: Long get() = if (today.isEmpty()) 0 else sales / today.size
    val itemsSold: Int get() = today.sumOf { it.itemCount }
    val byPayment: Map<PaymentMethod, Long> get() = PaymentMethod.entries.associateWith { m -> today.filter { it.paymentMethod == m }.sumOf { it.total } }
    val topItems: List<Pair<String, Int>>
        get() = today.flatMap { it.items }.groupBy { it.name }.mapValues { (_, v) -> v.sumOf { it.quantity } }
            .entries.sortedByDescending { it.value }.take(5).map { it.key to it.value }
    val lowStock: List<InventoryItem> get() = inventory.filter { it.isLow }.sortedBy { it.quantity }

    /** Paid sales per day for the last 7 days, oldest first. */
    val daily: List<Pair<String, Long>>
        get() = (6 downTo 0).map { d ->
            val from = startOfDay(d); val to = startOfDay(d - 1)
            from.formatDate().takeLast(5) to week.filter { it.status == OrderStatus.PAID && it.createdAt in from until to }.sumOf { it.total }
        }
}

class HomeViewModel(c: AppContainer) : BaseViewModel() {
    private val _state = MutableStateFlow(HomeState())
    val state: StateFlow<HomeState> = _state.asStateFlow()

    init {
        c.orders.observe(startOfDay(6)).collectInto { list -> _state.update { it.copy(week = list) } }
        c.inventory.items().collectInto { list -> _state.update { it.copy(inventory = list) } }
    }
}

@Composable
fun HomeScreen() {
    val c = LocalAppContainer.current
    val vm = viewModel { HomeViewModel(c) }
    val s by vm.state.collectAsState()
    CollectMessages(vm.messages)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 900.dp
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ScreenHeader("Today", startOfDay(0).formatDate())
            val stats: @Composable (Modifier) -> Unit = { m ->
                StatCard("Sales", s.sales.money(), m, accent = PosColors.Orange)
                StatCard("Orders", "${s.today.size}", m)
                StatCard("Average order", s.avg.money(), m)
                StatCard("Items sold", "${s.itemsSold}", m)
            }
            if (wide) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { stats(Modifier.weight(1f)) }
            else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { stats(Modifier.fillMaxWidth()) }

            val panels: @Composable (Modifier) -> Unit = { m ->
                PosCard(m, padding = 16.dp) {
                    Text("Last 7 days", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(12.dp))
                    WeekChart(s.daily)
                }
                PosCard(m, padding = 16.dp) {
                    Text("Today by payment", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    s.byPayment.forEach { (method, amount) -> KeyValue(method.label, amount.money()) }
                    Spacer(Modifier.height(12.dp))
                    Text("Top items today", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    if (s.topItems.isEmpty()) Text("No sales yet today.", color = PosColors.Muted)
                    s.topItems.forEach { (name, qty) -> KeyValue(name, "x$qty") }
                }
                PosCard(m, padding = 16.dp) {
                    Text("Low stock", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    if (s.lowStock.isEmpty()) Text("All ingredients are above their reorder level.", color = PosColors.Muted)
                    s.lowStock.take(8).forEach { item ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(item.name, Modifier.weight(1f))
                            Text(item.unit.format(item.quantity), color = PosColors.Muted)
                            Spacer(Modifier.padding(4.dp))
                            if (item.quantity <= 0) StatusChip("Out", PosColors.Danger, PosColors.DangerSoft)
                            else StatusChip("Low", PosColors.Amber, PosColors.AmberSoft)
                        }
                        HorizontalDivider(color = PosColors.Border)
                    }
                }
            }
            if (wide) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { panels(Modifier.weight(1f)) }
            else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { panels(Modifier.fillMaxWidth()) }
        }
    }
}

@Composable
private fun KeyValue(key: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(key, Modifier.weight(1f), color = PosColors.Muted)
        Text(value)
    }
}

@Composable
private fun WeekChart(days: List<Pair<String, Long>>) {
    val max = (days.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
    Row(Modifier.fillMaxWidth().height(170.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        days.forEachIndexed { i, (label, value) ->
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Box(
                    Modifier.fillMaxWidth().fillMaxHeight((value.toFloat() / max * 0.8f).coerceAtLeast(0.02f))
                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                        .background(if (i == days.lastIndex) PosColors.Orange else PosColors.OrangeSoft),
                )
                Spacer(Modifier.height(4.dp))
                Text(label, style = MaterialTheme.typography.labelSmall, color = PosColors.Muted, textAlign = TextAlign.Center)
            }
        }
    }
}
