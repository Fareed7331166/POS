package com.easypos.ui.neworder

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.easypos.model.Customer
import com.easypos.model.Order
import com.easypos.model.OrderStatus
import com.easypos.model.PaymentMethod
import com.easypos.model.Product
import com.easypos.model.SizeOption
import com.easypos.model.StoreSettings
import com.easypos.ui.components.PillGroup
import com.easypos.ui.components.PosTextField
import com.easypos.ui.components.PrimaryButton
import com.easypos.ui.components.SearchField
import com.easypos.ui.theme.PosColors
import com.easypos.util.fmt2
import com.easypos.util.formatDateTime
import com.easypos.util.money
import com.easypos.util.parseMoney
import com.easypos.util.plainMajor

@Composable
fun SizePickerDialog(product: Product, onPick: (SizeOption) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a size for ${product.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                product.sizes.forEach { size ->
                    Surface(
                        onClick = { onPick(size) },
                        shape = RoundedCornerShape(10.dp),
                        color = PosColors.Canvas,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(Modifier.padding(14.dp)) {
                            Text(size.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Text((product.price + size.priceDelta).money(), color = PosColors.Orange)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = Color.White,
    )
}

@Composable
fun NoteDialog(line: CartLine, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var note by remember { mutableStateOf(line.note) }
    val quick = listOf("No onion", "Extra spicy", "Less sugar", "No ice", "Well done", "Takeaway packing")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kitchen note: ${line.product.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PosTextField(note, { note = it }, "Note for the kitchen", Modifier.fillMaxWidth(), singleLine = false)
                PillGroup(quick, "", { it }, { q -> note = if (note.isBlank()) q else "$note, $q" })
            }
        },
        confirmButton = { PrimaryButton("Save note", { onSave(note) }) },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = Color.White,
    )
}

@Composable
fun CustomerPickerDialog(customers: List<Customer>, onPick: (Customer?) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val filtered = customers.filter {
        query.isBlank() || it.name.contains(query, true) || it.phone.contains(query.trim())
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select customer") },
        text = {
            Column(Modifier.widthIn(max = 480.dp)) {
                SearchField(query, { query = it }, "Name or mobile number", Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    item {
                        Text(
                            "Walk-in customer", style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.fillMaxWidth().clickable { onPick(null) }.padding(vertical = 12.dp),
                        )
                        HorizontalDivider(color = PosColors.Border)
                    }
                    items(filtered, key = { it.id }) { c ->
                        Column(Modifier.fillMaxWidth().clickable { onPick(c) }.padding(vertical = 10.dp)) {
                            Text(c.name, style = MaterialTheme.typography.titleSmall)
                            Text(c.phone, style = MaterialTheme.typography.bodySmall, color = PosColors.Muted)
                        }
                        HorizontalDivider(color = PosColors.Border)
                    }
                }
                Text("New customers are added on the Customers screen.", style = MaterialTheme.typography.bodySmall, color = PosColors.Muted)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        containerColor = Color.White,
    )
}

data class SummaryLine(val name: String, val qty: Int, val unitPrice: Long, val total: Long)

data class PaymentSummary(
    val lines: List<SummaryLine>,
    val subtotal: Long,
    val discount: Long,
    val taxPercent: Double,
    val tax: Long,
    val total: Long,
) {
    companion object {
        fun of(o: Order) = PaymentSummary(
            o.items.map { SummaryLine(it.displayName, it.quantity, it.unitPrice, it.lineTotal) },
            o.subtotal, o.discount, o.taxPercent, o.tax, o.total,
        )
    }
}

/** Payment step used for new orders and for open bills. */
@Composable
fun ConfirmOrderDialog(summary: PaymentSummary, onDismiss: () -> Unit, onConfirm: (PaymentMethod, Long) -> Unit, title: String = "Order confirmation") {
    var method by remember { mutableStateOf(PaymentMethod.CASH) }
    var cashText by remember { mutableStateOf(summary.total.plainMajor()) }
    val cash = parseMoney(cashText) ?: 0L
    val canConfirm = method != PaymentMethod.CASH || cash >= summary.total

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(title)
                Text("Check the order, then take payment.", style = MaterialTheme.typography.bodySmall, color = PosColors.Muted)
            }
        },
        text = {
            Column(Modifier.widthIn(max = 560.dp).verticalScroll(rememberScrollState())) {
                ItemTableHeader()
                summary.lines.forEach { ItemTableRow(it.name, it.qty, it.unitPrice, it.total) }
                Spacer(Modifier.height(8.dp))
                SummaryRow("Subtotal", summary.subtotal.money())
                if (summary.discount > 0) SummaryRow("Discount", "-" + summary.discount.money())
                if (summary.tax > 0) SummaryRow("Tax (${summary.taxPercent.fmt2()}%)", summary.tax.money())
                SummaryRow("Total", summary.total.money(), emphasize = true)
                Spacer(Modifier.height(12.dp))
                Text("Payment method", style = MaterialTheme.typography.labelMedium, color = PosColors.Muted)
                Spacer(Modifier.height(6.dp))
                PillGroup(PaymentMethod.entries, method, { it.label }, { method = it })
                if (method == PaymentMethod.CASH) {
                    Spacer(Modifier.height(10.dp))
                    PosTextField(cashText, { cashText = it }, "Cash received", Modifier.fillMaxWidth(), KeyboardType.Decimal)
                    Text(
                        if (cash >= summary.total) "Change to return: ${(cash - summary.total).money()}" else "Cash received is less than the total.",
                        color = if (cash >= summary.total) PosColors.Green else PosColors.Danger,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = { PrimaryButton("Confirm payment", { onConfirm(method, cash) }, enabled = canConfirm) },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = Color.White,
    )
}

@Composable
private fun ItemTableHeader() {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        listOf("Item" to 2.2f, "Qty" to 0.6f, "Price" to 1f, "Subtotal" to 1f).forEach { (t, w) ->
            Text(t, Modifier.weight(w), style = MaterialTheme.typography.labelSmall, color = PosColors.Muted, textAlign = if (t == "Item") TextAlign.Start else TextAlign.End)
        }
    }
    HorizontalDivider(color = PosColors.Border)
}

@Composable
private fun ItemTableRow(name: String, qty: Int, price: Long, total: Long) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(name, Modifier.weight(2.2f), style = MaterialTheme.typography.bodyMedium)
        Text("$qty", Modifier.weight(0.6f), textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium)
        Text(price.money(), Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium)
        Text(total.money(), Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium)
    }
    HorizontalDivider(color = PosColors.Border)
}

@Composable
private fun SummaryRow(label: String, value: String, emphasize: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, Modifier.weight(1f), color = if (emphasize) PosColors.Ink else PosColors.Muted, fontWeight = if (emphasize) FontWeight.SemiBold else FontWeight.Normal)
        Text(value, color = if (emphasize) PosColors.Orange else PosColors.Ink, fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Normal)
    }
}

/** On-screen receipt matching the Figma design; also used to reprint or void from Orders. */
@Composable
fun ReceiptDialog(
    order: Order,
    settings: StoreSettings,
    onPrint: () -> Unit,
    onDismiss: () -> Unit,
    extraAction: (@Composable () -> Unit)? = null,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.widthIn(max = 420.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                val words = settings.storeName.trim().split(" ")
                Text(
                    buildAnnotatedString {
                        append(words.dropLast(1).joinToString(" "))
                        if (words.size > 1) append(" ")
                        withStyle(SpanStyle(color = PosColors.Orange)) { append(words.last()) }
                    },
                    fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                )
                CenterLine(settings.tagline, bold = true, muted = false)
                listOf(settings.address, settings.phone, settings.email).filter { it.isNotBlank() }.forEach { CenterLine(it) }
                Spacer(Modifier.height(12.dp))
                Text("Receipt", Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = PosColors.Orange, style = MaterialTheme.typography.titleMedium)
                if (order.status == OrderStatus.VOIDED) {
                    Text("Voided", Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = PosColors.Danger, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                DetailLine("Order", "#${order.orderNo}")
                DetailLine("Date", order.createdAt.formatDateTime())
                DetailLine("Type", order.type.label + (order.tableNo?.let { ", table $it" } ?: ""))
                DetailLine("Customer", order.customerName)
                if (order.createdBy.isNotBlank()) DetailLine("Cashier", order.createdBy)
                Spacer(Modifier.height(10.dp))
                ItemTableHeader()
                order.items.forEach { ItemTableRow(it.displayName, it.quantity, it.unitPrice, it.lineTotal) }
                Spacer(Modifier.height(8.dp))
                SummaryRow("Subtotal", order.subtotal.money())
                if (order.discount > 0) SummaryRow("Discount", "-" + order.discount.money())
                if (order.tax > 0) SummaryRow("Tax (${order.taxPercent.fmt2()}%)", order.tax.money())
                SummaryRow("Grand total", order.total.money(), emphasize = true)
                if (order.status == OrderStatus.OPEN) SummaryRow("Payment", "Not paid yet")
                else SummaryRow("Paid (${order.paymentMethod.label})", order.amountPaid.money())
                if (order.change > 0) SummaryRow("Change", order.change.money())
                Spacer(Modifier.height(12.dp))
                CenterLine(settings.receiptFooter)
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    extraAction?.invoke()
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("Close") }
                    PrimaryButton("Print", onPrint)
                }
            }
        }
    }
}

@Composable
private fun CenterLine(text: String, bold: Boolean = false, muted: Boolean = true) {
    Text(
        text, Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
        color = if (muted) PosColors.Muted else PosColors.Ink,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Text("$label:", Modifier.weight(0.35f), style = MaterialTheme.typography.bodySmall, color = PosColors.Muted)
        Text(value, Modifier.weight(0.65f), style = MaterialTheme.typography.bodySmall)
    }
}
