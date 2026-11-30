package com.easypos.ui.inventory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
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
import com.easypos.model.InventoryItem
import com.easypos.model.InventoryUnit
import com.easypos.model.MovementReason
import com.easypos.model.StockMovement
import com.easypos.ui.components.BaseViewModel
import com.easypos.ui.components.CellText
import com.easypos.ui.components.Col
import com.easypos.ui.components.CollectMessages
import com.easypos.ui.components.ConfirmDialog
import com.easypos.ui.components.DataTable
import com.easypos.ui.components.EmptyState
import com.easypos.ui.components.ExportButton
import com.easypos.ui.components.FormDialog
import com.easypos.ui.components.PillGroup
import com.easypos.ui.components.PosCard
import com.easypos.ui.components.PosTextField
import com.easypos.ui.components.PrimaryButton
import com.easypos.ui.components.ScreenHeader
import com.easypos.ui.components.SearchField
import com.easypos.ui.components.StatCard
import com.easypos.ui.components.StatusChip
import com.easypos.ui.theme.PosColors
import com.easypos.util.formatDateTime
import com.easypos.util.money
import com.easypos.util.parseMoney
import com.easypos.util.plainMajor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class InventoryTab(val label: String) { STOCK("Stock"), LOW("Low stock"), MOVEMENTS("Stock history") }

data class InventoryState(
    val items: List<InventoryItem> = emptyList(),
    val movements: List<StockMovement> = emptyList(),
    val tab: InventoryTab = InventoryTab.STOCK,
    val search: String = "",
    val loaded: Boolean = false,
) {
    val lowCount: Int get() = items.count { it.isLow }
    val stockValue: Long get() = items.sumOf { it.stockValue }
    val visibleItems: List<InventoryItem>
        get() = items.filter { (tab != InventoryTab.LOW || it.isLow) && (search.isBlank() || it.name.contains(search, true) || it.supplier.contains(search, true)) }
    val visibleMovements: List<StockMovement>
        get() = if (search.isBlank()) movements else movements.filter { it.itemName.contains(search, true) || it.note.contains(search, true) }
}

class InventoryViewModel(private val c: AppContainer) : BaseViewModel() {
    private val _state = MutableStateFlow(InventoryState())
    val state: StateFlow<InventoryState> = _state.asStateFlow()

    init {
        c.inventory.items().collectInto { list -> _state.update { it.copy(items = list, loaded = true) } }
        c.inventory.movements().collectInto { list -> _state.update { it.copy(movements = list) } }
    }

    fun setTab(t: InventoryTab) = _state.update { it.copy(tab = t) }
    fun setSearch(text: String) = _state.update { it.copy(search = text) }

    fun save(item: InventoryItem, openingQty: Long) {
        if (item.name.isBlank()) { toast("Enter the item name."); return }
        val isNew = item.id.isBlank()
        c.inventory.save(item.copy(name = item.name.trim(), quantity = if (isNew) openingQty else item.quantity))
        toast(if (isNew) "${item.name} added" else "${item.name} saved")
    }

    fun adjust(item: InventoryItem, reason: MovementReason, amount: Long, note: String) {
        val change = when (reason) {
            MovementReason.PURCHASE -> amount
            MovementReason.WASTAGE -> -amount
            MovementReason.ADJUSTMENT -> amount - item.quantity // amount = counted quantity
            else -> 0L
        }
        if (change == 0L) { toast("No change to record."); return }
        c.inventory.adjust(item, change, reason, note.trim(), c.userEmail)
        toast("${item.name}: ${if (change > 0) "+" else ""}${item.unit.format(change)} recorded")
    }

    fun delete(item: InventoryItem) { c.inventory.delete(item.id); toast("${item.name} deleted") }

    fun export() = launchSafe {
        val s = state.value
        if (s.items.isEmpty()) { toast("No inventory items to export."); return@launchSafe }
        val name = ExcelExports.fileName("inventory")
        c.fileSaver.save(name, ExcelExports.inventory(s.items, s.movements), XLSX_MIME)
        toast("Exported inventory to $name")
    }
}

@Composable
fun InventoryScreen() {
    val c = LocalAppContainer.current
    val vm = viewModel { InventoryViewModel(c) }
    val s by vm.state.collectAsState()
    CollectMessages(vm.messages)
    var editing by remember { mutableStateOf<InventoryItem?>(null) }
    var adjusting by remember { mutableStateOf<InventoryItem?>(null) }
    var deleting by remember { mutableStateOf<InventoryItem?>(null) }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenHeader("Inventory", "Ingredients are deducted automatically from each sale using product recipes.") {
            ExportButton(vm::export)
            PrimaryButton("Add item", { editing = InventoryItem() }, color = PosColors.Green)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Items", "${s.items.size}", Modifier.weight(1f))
            StatCard("Low stock", "${s.lowCount}", Modifier.weight(1f), accent = if (s.lowCount > 0) PosColors.Danger else PosColors.Green)
            StatCard("Stock value", s.stockValue.money(), Modifier.weight(1f))
        }
        PosCard(Modifier.fillMaxWidth().weight(1f)) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillGroup(InventoryTab.entries, s.tab, { if (it == InventoryTab.LOW) "Low stock (${s.lowCount})" else it.label }, vm::setTab, Modifier.weight(1f))
                SearchField(s.search, vm::setSearch, "Search items", Modifier.width(220.dp))
            }
            if (s.tab == InventoryTab.MOVEMENTS) {
                val units = s.items.associate { it.id to it.unit }
                DataTable(
                    rows = s.visibleMovements, key = { it.id }, modifier = Modifier.fillMaxSize(),
                    empty = { EmptyState("No stock history yet", "Sales, purchases and counts are logged here.") },
                    columns = listOf(
                        Col("Date", 1.2f) { CellText(it.createdAt.formatDateTime(), muted = true) },
                        Col("Item", 1.3f) { CellText(it.itemName, bold = true) },
                        Col("Change", 0.9f, Alignment.End) {
                            val unit = units[it.itemId] ?: InventoryUnit.PIECE
                            CellText((if (it.change > 0) "+" else "") + unit.format(it.change), color = if (it.change >= 0) PosColors.Green else PosColors.Danger)
                        },
                        Col("Reason", 0.9f) { CellText(it.reason.label) },
                        Col("Note", 1.4f) { CellText(it.note.ifBlank { "-" }, muted = true) },
                        Col("By", 1f) { CellText(it.by.substringBefore('@').ifBlank { "-" }, muted = true) },
                    ),
                )
            } else {
                DataTable(
                    rows = s.visibleItems, key = { it.id }, modifier = Modifier.fillMaxSize(), onRowClick = { editing = it },
                    empty = {
                        EmptyState(
                            if (s.tab == InventoryTab.LOW) "Nothing is running low" else "No inventory items yet",
                            if (s.tab == InventoryTab.LOW) "Items at or below their reorder level show here." else "Add ingredients, then link them to products in Menu.",
                        )
                    },
                    columns = listOf(
                        Col("Item", 1.4f) {
                            Column {
                                CellText(it.name, bold = true)
                                if (it.supplier.isNotBlank()) Text(it.supplier, style = MaterialTheme.typography.bodySmall, color = PosColors.Muted)
                            }
                        },
                        Col("In stock", 1f, Alignment.End) { CellText(it.unit.format(it.quantity), bold = true) },
                        Col("Reorder at", 0.9f, Alignment.End) { CellText(it.unit.format(it.reorderLevel), muted = true) },
                        Col("Cost", 1f, Alignment.End) { CellText("${it.costPerUnit.money()} /${it.unit.display}", muted = true) },
                        Col("Value", 0.9f, Alignment.End) { CellText(it.stockValue.money()) },
                        Col("Status", 0.8f, Alignment.End) {
                            when {
                                it.quantity <= 0 -> StatusChip("Out", PosColors.Danger, PosColors.DangerSoft)
                                it.isLow -> StatusChip("Low", PosColors.Amber, PosColors.AmberSoft)
                                else -> StatusChip("OK", PosColors.Green, PosColors.GreenSoft)
                            }
                        },
                        Col("", 0.9f, Alignment.End) { item ->
                            TextButton(onClick = { adjusting = item }) { Text("Update stock", color = PosColors.Orange) }
                        },
                    ),
                )
            }
        }
    }

    editing?.let { item ->
        ItemDialog(
            item,
            onSave = { updated, opening -> vm.save(updated, opening); editing = null },
            onDelete = if (item.id.isNotBlank()) ({ deleting = item }) else null,
            onDismiss = { editing = null },
        )
    }
    adjusting?.let { item ->
        AdjustDialog(item, onSave = { reason, amount, note -> vm.adjust(item, reason, amount, note); adjusting = null }, onDismiss = { adjusting = null })
    }
    deleting?.let { item ->
        ConfirmDialog(
            "Delete ${item.name}?", "Products that use it will stop deducting it from stock. Stock history is kept.",
            "Delete item", onConfirm = { vm.delete(item); editing = null }, onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun ItemDialog(initial: InventoryItem, onSave: (InventoryItem, Long) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    val isNew = initial.id.isBlank()
    var name by remember { mutableStateOf(initial.name) }
    var unit by remember { mutableStateOf(initial.unit) }
    var opening by remember { mutableStateOf("") }
    var reorder by remember { mutableStateOf(if (isNew) "" else initial.reorderLevel.toString()) }
    var cost by remember { mutableStateOf(if (isNew) "" else initial.costPerUnit.plainMajor()) }
    var supplier by remember { mutableStateOf(initial.supplier) }

    FormDialog(
        title = if (isNew) "Add inventory item" else "Edit ${initial.name}",
        onDismiss = onDismiss,
        confirmText = if (isNew) "Add item" else "Save changes",
        onConfirm = {
            onSave(
                initial.copy(
                    name = name, unit = unit,
                    reorderLevel = reorder.toLongOrNull() ?: 0, costPerUnit = parseMoney(cost) ?: 0, supplier = supplier.trim(),
                ),
                opening.toLongOrNull() ?: 0,
            )
        },
        confirmEnabled = name.isNotBlank(),
        extraAction = onDelete?.let { { TextButton(onClick = it) { Text("Delete", color = PosColors.Danger) } } },
    ) {
        PosTextField(name, { name = it }, "Item name", Modifier.fillMaxWidth())
        Text("Unit", style = MaterialTheme.typography.labelMedium, color = PosColors.Muted)
        PillGroup(InventoryUnit.entries, unit, { "${it.base} (${it.display})" }, { unit = it })
        if (isNew) {
            PosTextField(opening, { opening = it.filter(Char::isDigit) }, "Opening stock (${unit.base})", Modifier.fillMaxWidth(), KeyboardType.Number)
        } else {
            Text("Current stock: ${initial.unit.format(initial.quantity)}. Use Update stock to change it.", style = MaterialTheme.typography.bodySmall, color = PosColors.Muted)
        }
        PosTextField(reorder, { reorder = it.filter(Char::isDigit) }, "Reorder level (${unit.base})", Modifier.fillMaxWidth(), KeyboardType.Number, supportingText = "You'll see a low-stock alert at or below this amount.")
        PosTextField(cost, { cost = it }, "Cost per ${unit.display}", Modifier.fillMaxWidth(), KeyboardType.Decimal)
        PosTextField(supplier, { supplier = it }, "Supplier (optional)", Modifier.fillMaxWidth())
    }
}

@Composable
private fun AdjustDialog(item: InventoryItem, onSave: (MovementReason, Long, String) -> Unit, onDismiss: () -> Unit) {
    val reasons = listOf(MovementReason.PURCHASE, MovementReason.WASTAGE, MovementReason.ADJUSTMENT)
    var reason by remember { mutableStateOf(MovementReason.PURCHASE) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val value = amount.toLongOrNull()
    val label = when (reason) {
        MovementReason.PURCHASE -> "Quantity received (${item.unit.base})"
        MovementReason.WASTAGE -> "Quantity wasted (${item.unit.base})"
        else -> "Counted quantity on hand (${item.unit.base})"
    }
    FormDialog(
        title = "Update stock: ${item.name}",
        onDismiss = onDismiss,
        confirmText = "Record",
        onConfirm = { onSave(reason, value ?: 0, note) },
        confirmEnabled = value != null,
    ) {
        Text("In stock now: ${item.unit.format(item.quantity)}", style = MaterialTheme.typography.bodyMedium)
        PillGroup(reasons, reason, { it.label }, { reason = it })
        PosTextField(amount, { amount = it.filter(Char::isDigit) }, label, Modifier.fillMaxWidth(), KeyboardType.Number)
        PosTextField(note, { note = it }, "Note (optional)", Modifier.fillMaxWidth())
    }
}
