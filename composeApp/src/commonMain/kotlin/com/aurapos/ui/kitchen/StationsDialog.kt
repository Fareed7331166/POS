package com.aurapos.ui.kitchen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.aurapos.model.Category
import com.aurapos.model.KitchenStation
import com.aurapos.ui.components.FormDialog
import com.aurapos.ui.components.PosTextField
import com.aurapos.ui.components.PrimaryButton
import com.aurapos.ui.theme.PosColors

/** Lists kitchen stations and which menu categories each one prepares. */
@Composable
fun StationsDialog(
    stations: List<KitchenStation>,
    categories: List<Category>,
    onSave: (KitchenStation) -> Unit,
    onDelete: (KitchenStation) -> Unit,
    onDismiss: () -> Unit,
) {
    var editing by remember { mutableStateOf<KitchenStation?>(null) }
    val catName = categories.associate { it.id to it.name }
    val assigned = stations.flatMap { it.categoryIds }.toSet()
    val unassigned = categories.filter { it.id !in assigned }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kitchen stations") },
        text = {
            Column(Modifier.widthIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Each order is split into one ticket per station, based on the product's category. " +
                        "Use this to send drinks to the bar and food to the kitchen.",
                    style = MaterialTheme.typography.bodySmall, color = PosColors.Muted,
                )
                if (stations.isEmpty()) {
                    Text("No stations yet. Every item goes to one Kitchen screen.", Modifier.padding(vertical = 8.dp))
                }
                stations.forEach { st ->
                    Column(Modifier.fillMaxWidth().clickable { editing = st }.padding(vertical = 10.dp)) {
                        Text(st.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            st.categoryIds.mapNotNull { catName[it] }.joinToString().ifBlank { "No categories" } +
                                (if (st.autoPrint) "  |  auto-prints tickets" else ""),
                            style = MaterialTheme.typography.bodySmall, color = PosColors.Muted,
                        )
                    }
                    HorizontalDivider(color = PosColors.Border)
                }
                if (stations.isNotEmpty() && unassigned.isNotEmpty()) {
                    Text(
                        "Not assigned, so sent to Kitchen: ${unassigned.joinToString { it.name }}",
                        style = MaterialTheme.typography.bodySmall, color = PosColors.Amber, modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = { PrimaryButton("Add station", { editing = KitchenStation() }, color = PosColors.Green) },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        containerColor = Color.White,
    )

    editing?.let { st ->
        StationEditDialog(
            st, stations, categories,
            onSave = { onSave(it); editing = null },
            onDelete = if (st.id.isNotBlank()) ({ onDelete(st); editing = null }) else null,
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun StationEditDialog(
    initial: KitchenStation,
    stations: List<KitchenStation>,
    categories: List<Category>,
    onSave: (KitchenStation) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var selected by remember { mutableStateOf(initial.categoryIds.toSet()) }
    var printerIp by remember { mutableStateOf(initial.printerIp) }
    var autoPrint by remember { mutableStateOf(initial.autoPrint) }
    val takenBy = stations.filter { it.id != initial.id }.flatMap { st -> st.categoryIds.map { it to st.name } }.toMap()

    FormDialog(
        title = if (initial.id.isBlank()) "Add station" else "Edit ${initial.name}",
        onDismiss = onDismiss,
        confirmText = "Save station",
        onConfirm = { onSave(initial.copy(name = name, categoryIds = selected.toList(), printerIp = printerIp.trim(), autoPrint = autoPrint)) },
        confirmEnabled = name.isNotBlank(),
        extraAction = onDelete?.let { { TextButton(onClick = it) { Text("Delete", color = PosColors.Danger) } } },
    ) {
        PosTextField(name, { name = it }, "Station name, e.g. Bar or Grill", Modifier.fillMaxWidth())
        Text("Categories this station prepares", style = MaterialTheme.typography.labelMedium, color = PosColors.Muted)
        if (categories.isEmpty()) Text("Add menu categories first.", color = PosColors.Muted)
        categories.forEach { cat ->
            val checked = cat.id in selected
            Row(
                Modifier.fillMaxWidth().clickable { selected = if (checked) selected - cat.id else selected + cat.id },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = checked, onCheckedChange = { selected = if (it) selected + cat.id else selected - cat.id })
                Column(Modifier.weight(1f)) {
                    Text(cat.name)
                    takenBy[cat.id]?.let {
                        Text("Already on $it. Give each category to one station.", style = MaterialTheme.typography.bodySmall, color = PosColors.Amber)
                    }
                }
            }
        }
        HorizontalDivider(color = PosColors.Border)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Print tickets automatically")
                Text("Prints a kitchen ticket for this station when an order is placed.", style = MaterialTheme.typography.bodySmall, color = PosColors.Muted)
            }
            Switch(checked = autoPrint, onCheckedChange = { autoPrint = it })
        }
        PosTextField(
            printerIp, { printerIp = it }, "Station printer IP (optional)", Modifier.fillMaxWidth(), KeyboardType.Uri,
            supportingText = "Leave empty to use the receipt printer from Settings.",
        )
    }
}
