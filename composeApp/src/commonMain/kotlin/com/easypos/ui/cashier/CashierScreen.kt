package com.easypos.ui.cashier

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.easypos.AppContainer
import com.easypos.LocalAppContainer
import com.easypos.export.ExcelExports
import com.easypos.export.XLSX_MIME
import com.easypos.model.Order
import com.easypos.model.StoreSettings
import com.easypos.model.ZReport
import com.easypos.print.ReceiptBuilder
import com.easypos.ui.components.BaseViewModel
import com.easypos.ui.components.CollectMessages
import com.easypos.ui.components.ExportButton
import com.easypos.ui.components.PosCard
import com.easypos.ui.components.PrimaryButton
import com.easypos.ui.components.ScreenHeader
import com.easypos.ui.components.StatCard
import com.easypos.ui.theme.PosColors
import com.easypos.util.formatDate
import com.easypos.util.money
import com.easypos.util.startOfDay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CashierState(val daysAgo: Int = 0, val orders: List<Order> = emptyList(), val settings: StoreSettings = StoreSettings()) {
    val report: ZReport get() = ZReport.from(startOfDay(daysAgo), orders)
}

@OptIn(ExperimentalCoroutinesApi::class)
class CashierViewModel(private val c: AppContainer) : BaseViewModel() {
    private val _state = MutableStateFlow(CashierState())
    val state: StateFlow<CashierState> = _state.asStateFlow()
    private val day = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            day.flatMapLatest { d -> c.orders.observe(startOfDay(d), startOfDay(d - 1)) }
                .catch { toast("Couldn't load sales: ${it.message}") }
                .collect { list -> _state.update { it.copy(orders = list) } }
        }
        c.settings.settings().collectInto { s -> _state.update { it.copy(settings = s) } }
    }

    fun shiftDay(delta: Int) {
        val next = (state.value.daysAgo + delta).coerceAtLeast(0)
        _state.update { it.copy(daysAgo = next, orders = emptyList()) }
        day.value = next
    }

    fun print() = launchSafe {
        val s = state.value
        c.printer.print(ReceiptBuilder.zReport(s.report, s.settings), s.settings)
        toast("Z report sent to printer")
    }

    fun export() = launchSafe {
        val s = state.value
        val name = "z_report_${startOfDay(s.daysAgo).formatDate()}.xlsx"
        c.fileSaver.save(name, ExcelExports.zReport(s.report, s.orders), XLSX_MIME)
        toast("Exported $name")
    }
}

@Composable
fun CashierScreen() {
    val c = LocalAppContainer.current
    val vm = viewModel { CashierViewModel(c) }
    val s by vm.state.collectAsState()
    CollectMessages(vm.messages)
    val r = s.report

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 900.dp
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ScreenHeader("End of day", "Z report for ${r.dayStart.formatDate()}") {
                OutlinedButton(onClick = { vm.shiftDay(1) }) { Text("Previous day") }
                OutlinedButton(onClick = { vm.shiftDay(-1) }, enabled = s.daysAgo > 0) { Text("Next day") }
            }
            val stats: @Composable (Modifier) -> Unit = { m ->
                StatCard("Net sales", r.netSales.money(), m, accent = PosColors.Orange)
                StatCard("Orders", "${r.ordersCount}", m)
                StatCard("Tax collected", r.tax.money(), m)
                StatCard("Voided", "${r.voidedCount}", m, note = r.voidedAmount.money(), accent = if (r.voidedCount > 0) PosColors.Danger else PosColors.Ink)
            }
            if (wide) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { stats(Modifier.weight(1f)) }
            else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { stats(Modifier.fillMaxWidth()) }

            val panels: @Composable (Modifier) -> Unit = { m ->
                PosCard(m, padding = 16.dp) {
                    Section("Sales")
                    Line("Gross sales", r.grossSales.money())
                    Line("Discounts", "-" + r.discounts.money())
                    Line("Tax", r.tax.money())
                    Line("Net sales", r.netSales.money(), bold = true)
                    Spacer(Modifier.height(12.dp))
                    Section("Payments (cash drawer check)")
                    r.byPayment.forEach { (m2, v) -> Line(m2.label, v.money()) }
                }
                PosCard(m, padding = 16.dp) {
                    Section("By order type")
                    r.byType.forEach { (t, v) -> Line(t.label, v.money()) }
                    Spacer(Modifier.height(12.dp))
                    Section("Top items")
                    if (r.topItems.isEmpty()) Text("No sales on this day.", color = PosColors.Muted)
                    r.topItems.forEach { (name, qty) -> Line(name, "x$qty") }
                }
            }
            if (wide) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { panels(Modifier.weight(1f)) }
            else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { panels(Modifier.fillMaxWidth()) }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("Print Z report", vm::print)
                ExportButton(vm::export)
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun Line(label: String, value: String, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, Modifier.weight(1f), color = if (bold) PosColors.Ink else PosColors.Muted)
        Text(value, style = if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
    }
}
