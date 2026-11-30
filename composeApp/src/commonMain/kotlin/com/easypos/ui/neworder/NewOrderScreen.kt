package com.easypos.ui.neworder

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RestaurantMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.easypos.LocalAppContainer
import com.easypos.model.Order
import com.easypos.model.OrderType
import com.easypos.model.Product
import com.easypos.ui.components.CategoryIcons
import com.easypos.ui.components.CollectMessages
import com.easypos.ui.components.EmptyState
import com.easypos.ui.components.Pill
import com.easypos.ui.components.PillGroup
import com.easypos.ui.components.PosCard
import com.easypos.ui.components.PrimaryButton
import com.easypos.ui.components.ProductImage
import com.easypos.ui.components.QtyStepper
import com.easypos.ui.components.SearchField
import com.easypos.ui.components.StatusChip
import com.easypos.ui.theme.PosColors
import com.easypos.util.fmt2
import com.easypos.util.formatDateTime
import com.easypos.util.money
import com.easypos.util.nowMillis

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewOrderScreen(onOpenMenu: () -> Unit, appendTo: Order? = null, onAppendFinished: () -> Unit = {}) {
    val c = LocalAppContainer.current
    val vm = viewModel { NewOrderViewModel(c) }
    val s by vm.state.collectAsState()
    CollectMessages(vm.messages)
    LaunchedEffect(appendTo?.id) { if (appendTo != null) vm.startAppend(appendTo) }

    var sizePickerFor by remember { mutableStateOf<Product?>(null) }
    var showCustomerPicker by remember { mutableStateOf(false) }
    var showConfirm by remember { mutableStateOf(false) }
    var showCartSheet by remember { mutableStateOf(false) }
    var noteFor by remember { mutableStateOf<CartLine?>(null) }

    val onAdd: (Product) -> Unit = { p -> if (p.sizes.isNotEmpty()) sizePickerFor = p else vm.add(p, null) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 920.dp
        if (wide) {
            Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CategoryRail(s, vm::selectCategory, Modifier.width(92.dp).fillMaxHeight())
                MenuArea(s, vm, onAdd, onOpenMenu, Modifier.weight(1f).fillMaxHeight())
                OrderPanel(
                    s, vm,
                    onPickCustomer = { showCustomerPicker = true },
                    onPay = { showConfirm = true },
                    modifier = Modifier.width(370.dp).fillMaxHeight(),
                    onEditNote = { noteFor = it },
                    onSendToKitchen = { vm.sendToKitchen(onAppendFinished) },
                    onCancelAppend = { vm.cancelAppend(); onAppendFinished() },
                )
            }
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp)) {
                CategoryStrip(s, vm::selectCategory)
                Spacer(Modifier.height(8.dp))
                MenuArea(s, vm, onAdd, onOpenMenu, Modifier.weight(1f))
                if (s.cart.isNotEmpty()) {
                    PrimaryButton(
                        "View order (${s.itemCount})   ${s.total.money()}",
                        onClick = { showCartSheet = true },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        color = PosColors.Green,
                    )
                }
            }
        }
    }

    if (showCartSheet) {
        ModalBottomSheet(
            onDismissRequest = { showCartSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = PosColors.Canvas,
        ) {
            OrderPanel(
                s, vm,
                onPickCustomer = { showCustomerPicker = true },
                onPay = { showCartSheet = false; showConfirm = true },
                modifier = Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(horizontal = 12.dp),
                onEditNote = { noteFor = it },
                onSendToKitchen = { showCartSheet = false; vm.sendToKitchen(onAppendFinished) },
                onCancelAppend = { showCartSheet = false; vm.cancelAppend(); onAppendFinished() },
            )
        }
    }

    sizePickerFor?.let { p ->
        SizePickerDialog(p, onPick = { size -> vm.add(p, size); sizePickerFor = null }, onDismiss = { sizePickerFor = null })
    }
    if (showCustomerPicker) {
        CustomerPickerDialog(s.customers, onPick = { vm.setCustomer(it); showCustomerPicker = false }, onDismiss = { showCustomerPicker = false })
    }
    if (showConfirm) {
        ConfirmOrderDialog(vm.paymentSummary(), onDismiss = { showConfirm = false }, onConfirm = { method, paid -> vm.placeOrder(method, paid); showConfirm = false })
    }
    noteFor?.let { line ->
        NoteDialog(line, onSave = { vm.setNote(line.key, it); noteFor = null }, onDismiss = { noteFor = null })
    }
    s.receipt?.let { order ->
        ReceiptDialog(order, s.settings, onPrint = { vm.print(order) }, onDismiss = vm::dismissReceipt)
    }
}

/* ---------------- Category navigation ---------------- */

@Composable
private fun CategoryRail(s: NewOrderState, onSelect: (String?) -> Unit, modifier: Modifier) {
    PosCard(modifier) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            RailItem("All", Icons.Rounded.RestaurantMenu, s.categoryId == null) { onSelect(null) }
            s.categories.forEach { cat -> RailItem(cat.name, CategoryIcons.of(cat.icon), s.categoryId == cat.id) { onSelect(cat.id) } }
        }
    }
}

@Composable
private fun RailItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (selected) PosColors.Green else Color.Transparent)
            .clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) Color.White else PosColors.Muted, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(4.dp))
        Text(
            label, style = MaterialTheme.typography.labelSmall, color = if (selected) Color.White else PosColors.Muted,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CategoryStrip(s: NewOrderState, onSelect: (String?) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Pill("All", s.categoryId == null, { onSelect(null) }, color = PosColors.Green) }
        items(s.categories, key = { it.id }) { cat -> Pill(cat.name, s.categoryId == cat.id, { onSelect(cat.id) }, color = PosColors.Green) }
    }
}

/* ---------------- Menu grid ---------------- */

@Composable
private fun MenuArea(s: NewOrderState, vm: NewOrderViewModel, onAdd: (Product) -> Unit, onOpenMenu: () -> Unit, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PosCard(Modifier.fillMaxWidth(), padding = 10.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val subs = listOf(NewOrderState.ALL) + (s.selectedCategory?.subCategories ?: emptyList())
                PillGroup(subs, s.subCategory, { it }, vm::selectSubCategory, Modifier.weight(1f))
                SearchField(s.search, vm::setSearch, "Search menu", Modifier.width(200.dp))
            }
        }
        when {
            s.loaded && s.products.isEmpty() -> EmptyState(
                "Your menu is empty",
                "Add categories and products, or load the sample menu to try the app.",
                Modifier.fillMaxWidth(),
            ) { PrimaryButton("Open menu setup", onOpenMenu) }
            s.visibleProducts.isEmpty() -> EmptyState("No matching items", "Try another category or search term.", Modifier.fillMaxWidth())
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(168.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(s.visibleProducts, key = { it.id }) { p ->
                    val qty = s.qtyOf(p.id)
                    ProductCard(p, qty, inStock = s.canMake(p, if (qty > 0) 0 else 1), onAdd = { onAdd(p) }, onMinus = { vm.decrementProduct(p.id) })
                }
            }
        }
    }
}

@Composable
private fun ProductCard(p: Product, qty: Int, inStock: Boolean, onAdd: () -> Unit, onMinus: () -> Unit) {
    PosCard(Modifier.fillMaxWidth().alpha(if (inStock) 1f else 0.55f)) {
        Column(Modifier.clickable(enabled = inStock, onClick = onAdd).padding(10.dp)) {
            Box {
                ProductImage(p.imageUrl, p.name, Modifier.fillMaxWidth().aspectRatio(1.35f))
                if (!inStock) Box(Modifier.padding(6.dp)) { StatusChip("Out of stock", PosColors.Danger, PosColors.DangerSoft) }
            }
            Spacer(Modifier.height(8.dp))
            Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.height(38.dp))
            Text("Price", style = MaterialTheme.typography.labelSmall, color = PosColors.Muted)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.price.money(), color = PosColors.Orange, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            if (qty > 0) {
                QtyStepper(qty, onMinus, onAdd)
            } else {
                PrimaryButton(if (p.sizes.isNotEmpty()) "Choose size" else "Add", onAdd, Modifier.fillMaxWidth(), enabled = inStock)
            }
        }
    }
}

/* ---------------- Order panel (right side in Figma) ---------------- */

@Composable
fun OrderPanel(
    s: NewOrderState,
    vm: NewOrderViewModel,
    onPickCustomer: () -> Unit,
    onPay: () -> Unit,
    modifier: Modifier,
    onEditNote: (CartLine) -> Unit = {},
    onSendToKitchen: () -> Unit = {},
    onCancelAppend: () -> Unit = {},
) {
    PosCard(modifier) {
        Column(Modifier.fillMaxSize().padding(14.dp)) {
            val target = s.appendTo
            if (target != null) {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(PosColors.OrangeSoft).padding(10.dp)) {
                    Text(
                        "Adding items to order #${target.orderNo}" + (target.tableNo?.let { ", table $it" } ?: ""),
                        color = PosColors.Orange, style = MaterialTheme.typography.titleSmall,
                    )
                }
            } else {
                Text("New order  |  ${nowMillis().formatDateTime()}", style = MaterialTheme.typography.labelSmall, color = PosColors.Muted)
            }
            Spacer(Modifier.height(8.dp))
            PillGroup(OrderType.entries, s.orderType, { it.label }, vm::setOrderType)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (s.orderType == OrderType.DINE_IN) {
                    OutlinedTextField(
                        s.tableNo, vm::setTable, label = { Text("Table") }, singleLine = true,
                        modifier = Modifier.width(96.dp), shape = RoundedCornerShape(10.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
                OutlinedButton(onClick = onPickCustomer, modifier = Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Rounded.Person, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.customer?.name ?: "Walk-in customer", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = PosColors.Border)

            if (s.cart.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("Tap a menu item to add it to the order.", color = PosColors.Muted, textAlign = TextAlign.Center)
                }
            } else {
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(s.cart, key = { it.key }) { line ->
                        Column(Modifier.padding(vertical = 10.dp)) {
                            Row(verticalAlignment = Alignment.Top) {
                                ProductImage(line.product.imageUrl, line.product.name, Modifier.size(48.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(line.product.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(line.unitPrice.money(), style = MaterialTheme.typography.bodySmall, color = PosColors.Orange)
                                    line.size?.let { Text("Size: ${it.name}", style = MaterialTheme.typography.bodySmall, color = PosColors.Muted) }
                                    if (line.note.isNotBlank()) Text("Note: ${line.note}", style = MaterialTheme.typography.bodySmall, color = PosColors.Orange)
                                }
                                Text(line.total.money(), color = PosColors.Orange, style = MaterialTheme.typography.titleSmall)
                            }
                            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                QtyStepper(line.qty, { vm.changeQty(line.key, -1) }, { vm.changeQty(line.key, 1) })
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = { onEditNote(line) }) { Text(if (line.note.isBlank()) "Add note" else "Edit note") }
                                IconButton(onClick = { vm.remove(line.key) }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove ${line.product.name}", tint = PosColors.Muted)
                                }
                            }
                        }
                        HorizontalDivider(color = PosColors.Border)
                    }
                }
            }

            HorizontalDivider(color = PosColors.Border)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Discount", Modifier.weight(1f), color = PosColors.Muted)
                OutlinedTextField(
                    s.discountText, vm::setDiscount, singleLine = true, placeholder = { Text("0.00") },
                    modifier = Modifier.width(120.dp), shape = RoundedCornerShape(10.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
            TotalRow("Subtotal", s.subtotal.money())
            if (s.discount > 0) TotalRow("Discount", "-" + s.discount.money())
            if (s.settings.taxPercent > 0) TotalRow("Tax (${s.settings.taxPercent.fmt2()}%)", s.tax.money())
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text("Total", style = MaterialTheme.typography.titleMedium)
                    Text("Items: ${s.cart.size}, Quantity: ${s.itemCount}", style = MaterialTheme.typography.labelSmall, color = PosColors.Muted)
                }
                Text(s.total.money(), style = MaterialTheme.typography.titleLarge, color = PosColors.Orange)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = vm::printBill, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) { Text("Print bill") }
                OutlinedButton(onClick = vm::clear, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) { Text("Clear") }
            }
            Spacer(Modifier.height(8.dp))
            vm.validate()?.takeIf { s.cart.isNotEmpty() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = PosColors.Danger, modifier = Modifier.padding(bottom = 6.dp))
            }
            val ready = s.cart.isNotEmpty() && vm.validate() == null
            when {
                s.appendTo != null -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onCancelAppend, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) { Text("Cancel") }
                    PrimaryButton("Add to order", onSendToKitchen, Modifier.weight(2f), enabled = ready)
                }
                vm.role.canTakePayment -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Send to kitchen", onSendToKitchen, Modifier.weight(1f), enabled = ready)
                    PrimaryButton("Payments", onPay, Modifier.weight(1f), enabled = ready, color = PosColors.Green)
                }
                else -> PrimaryButton("Send to kitchen", onSendToKitchen, Modifier.fillMaxWidth(), enabled = ready)
            }
        }
    }
}

@Composable
private fun TotalRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, Modifier.weight(1f), color = PosColors.Muted, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}
