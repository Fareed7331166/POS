package com.easypos.ui.customers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.easypos.AppContainer
import com.easypos.LocalAppContainer
import com.easypos.export.ExcelExports
import com.easypos.export.XLSX_MIME
import com.easypos.model.Customer
import com.easypos.ui.components.BaseViewModel
import com.easypos.ui.components.CellText
import com.easypos.ui.components.Col
import com.easypos.ui.components.CollectMessages
import com.easypos.ui.components.ConfirmDialog
import com.easypos.ui.components.DataTable
import com.easypos.ui.components.EmptyState
import com.easypos.ui.components.ExportButton
import com.easypos.ui.components.FormDialog
import com.easypos.ui.components.PosCard
import com.easypos.ui.components.PosTextField
import com.easypos.ui.components.PrimaryButton
import com.easypos.ui.components.ScreenHeader
import com.easypos.ui.components.SearchField
import com.easypos.ui.theme.PosColors
import com.easypos.util.money
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class CustomersState(val customers: List<Customer> = emptyList(), val search: String = "", val loaded: Boolean = false) {
    val filtered: List<Customer>
        get() = if (search.isBlank()) customers else customers.filter {
            it.name.contains(search, true) || it.phone.contains(search.trim()) || it.address.contains(search, true)
        }
}

class CustomersViewModel(private val c: AppContainer) : BaseViewModel() {
    private val _state = MutableStateFlow(CustomersState())
    val state: StateFlow<CustomersState> = _state.asStateFlow()

    init { c.customers.customers().collectInto { list -> _state.update { it.copy(customers = list, loaded = true) } } }

    fun setSearch(text: String) = _state.update { it.copy(search = text) }

    fun save(c0: Customer): Boolean {
        val phone = c0.phone.filter { it.isDigit() || it == '+' }
        if (c0.name.isBlank()) { toast("Enter the customer's name."); return false }
        if (phone.isNotBlank() && state.value.customers.any { it.phone == phone && it.id != c0.id }) {
            toast("A customer with this mobile number already exists."); return false
        }
        c.customers.save(c0.copy(name = c0.name.trim(), phone = phone, address = c0.address.trim()))
        toast(if (c0.id.isBlank()) "Customer added" else "Customer saved")
        return true
    }

    fun delete(customer: Customer) { c.customers.delete(customer.id); toast("${customer.name} deleted") }

    fun export() = launchSafe {
        val rows = state.value.filtered
        if (rows.isEmpty()) { toast("No customers to export."); return@launchSafe }
        val name = ExcelExports.fileName("customers")
        c.fileSaver.save(name, ExcelExports.customers(rows), XLSX_MIME)
        toast("Exported ${rows.size} customers to $name")
    }
}

@Composable
fun CustomersScreen() {
    val c = LocalAppContainer.current
    val vm = viewModel { CustomersViewModel(c) }
    val s by vm.state.collectAsState()
    CollectMessages(vm.messages)
    var editing by remember { mutableStateOf<Customer?>(null) }
    var deleting by remember { mutableStateOf<Customer?>(null) }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenHeader("Customers", "${s.customers.size} customers") {
            ExportButton(vm::export)
            PrimaryButton("Add new customer", { editing = Customer() }, color = PosColors.Green)
        }
        PosCard(Modifier.fillMaxWidth().weight(1f)) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                SearchField(s.search, vm::setSearch, "Search customers", Modifier.fillMaxWidth())
            }
            DataTable(
                rows = s.filtered,
                key = { it.id },
                onRowClick = { editing = it },
                modifier = Modifier.fillMaxSize(),
                minWidth = 680.dp,
                empty = {
                    EmptyState(
                        if (s.loaded) "No customers yet" else "Loading customers",
                        "Add regulars to track their orders and spending.",
                    )
                },
                columns = listOf(
                    Col("Customer name", 1.3f) { CellText(it.name, bold = true) },
                    Col("Mobile number", 1.1f) { CellText(it.phone.ifBlank { "-" }, muted = true) },
                    Col("Address", 2f) { CellText(it.address.ifBlank { "-" }, muted = true) },
                    Col("Orders", 0.6f, Alignment.End) { CellText("${it.ordersCount}") },
                    Col("Total spent", 1f, Alignment.End) { CellText(it.totalSpent.money(), bold = true) },
                ),
            )
        }
    }

    editing?.let { customer ->
        CustomerDialog(
            customer,
            onSave = { if (vm.save(it)) editing = null },
            onDelete = if (customer.id.isNotBlank()) ({ deleting = customer }) else null,
            onDismiss = { editing = null },
        )
    }
    deleting?.let { customer ->
        ConfirmDialog(
            "Delete ${customer.name}?", "Past orders keep the customer's name, but the profile and totals are removed.",
            "Delete customer", onConfirm = { vm.delete(customer); editing = null }, onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun CustomerDialog(initial: Customer, onSave: (Customer) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var phone by remember { mutableStateOf(initial.phone) }
    var address by remember { mutableStateOf(initial.address) }
    FormDialog(
        title = if (initial.id.isBlank()) "Add new customer" else "Edit customer",
        onDismiss = onDismiss,
        confirmText = if (initial.id.isBlank()) "Add customer" else "Save changes",
        onConfirm = { onSave(initial.copy(name = name, phone = phone, address = address)) },
        confirmEnabled = name.isNotBlank(),
        extraAction = onDelete?.let { { TextButton(onClick = it) { Text("Delete", color = PosColors.Danger) } } },
    ) {
        PosTextField(name, { name = it }, "Name", Modifier.fillMaxWidth())
        PosTextField(phone, { phone = it }, "Mobile number", Modifier.fillMaxWidth(), KeyboardType.Phone)
        PosTextField(address, { address = it }, "Address", Modifier.fillMaxWidth(), singleLine = false)
    }
}
