package com.aurapos.ui.neworder

import com.aurapos.AppContainer
import com.aurapos.model.Category
import com.aurapos.model.Customer
import com.aurapos.model.InventoryItem
import com.aurapos.model.KitchenStation
import com.aurapos.model.Order
import com.aurapos.model.KitchenTicket
import com.aurapos.model.OrderItem
import com.aurapos.model.OrderStatus
import com.aurapos.model.OrderType
import com.aurapos.model.PaymentMethod
import com.aurapos.model.Product
import com.aurapos.model.SizeOption
import com.aurapos.model.StoreSettings
import com.aurapos.print.ReceiptBuilder
import com.aurapos.ui.components.BaseViewModel
import com.aurapos.util.parseMoney
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToLong

data class CartLine(val product: Product, val size: SizeOption?, val qty: Int, val note: String = "") {
    val key: String get() = product.id + "|" + (size?.name ?: "")
    val unitPrice: Long get() = product.price + (size?.priceDelta ?: 0)
    val total: Long get() = unitPrice * qty
}

data class NewOrderState(
    val categories: List<Category> = emptyList(),
    val products: List<Product> = emptyList(),
    val inventory: Map<String, InventoryItem> = emptyMap(),
    val customers: List<Customer> = emptyList(),
    val settings: StoreSettings = StoreSettings(),
    val stations: List<KitchenStation> = emptyList(),
    val categoryId: String? = null,
    val subCategory: String = ALL,
    val search: String = "",
    val cart: List<CartLine> = emptyList(),
    val orderType: OrderType = OrderType.DINE_IN,
    val tableNo: String = "",
    val customer: Customer? = null,
    val discountText: String = "",
    val receipt: Order? = null,
    val loaded: Boolean = false,
    /** Set when adding items to an unpaid order from Open bills. */
    val appendTo: Order? = null,
) {
    val selectedCategory: Category? get() = categories.firstOrNull { it.id == categoryId }

    val visibleProducts: List<Product>
        get() = products.filter { p ->
            (categoryId == null || p.categoryId == categoryId) &&
                (subCategory == ALL || p.subCategory == subCategory) &&
                (search.isBlank() || p.name.contains(search.trim(), ignoreCase = true))
        }

    val subtotal: Long get() = cart.sumOf { it.total }
    val discount: Long get() = (parseMoney(discountText) ?: 0L).coerceIn(0L, subtotal)
    val tax: Long get() = ((subtotal - discount) * settings.taxPercent / 100.0).roundToLong()
    val total: Long get() = subtotal - discount + tax
    val itemCount: Int get() = cart.sumOf { it.qty }

    fun qtyOf(productId: String): Int = cart.filter { it.product.id == productId }.sumOf { it.qty }

    /** False when the product is switched off or any recipe ingredient is below what one serving needs. */
    fun canMake(p: Product, extra: Int = 1): Boolean {
        if (!p.available) return false
        val wanted = qtyOf(p.id) + extra
        return p.recipe.all { line ->
            val item = inventory[line.inventoryItemId] ?: return@all true
            item.quantity >= line.quantity.toLong() * wanted
        }
    }

    companion object { const val ALL = "All" }
}

class NewOrderViewModel(private val c: AppContainer) : BaseViewModel() {
    private val _state = MutableStateFlow(NewOrderState())
    val state: StateFlow<NewOrderState> = _state.asStateFlow()

    init {
        c.menu.categories().collectInto { list -> _state.update { it.copy(categories = list, loaded = true) } }
        c.menu.products().collectInto { list -> _state.update { it.copy(products = list, loaded = true) } }
        c.inventory.items().collectInto { list -> _state.update { it.copy(inventory = list.associateBy { i -> i.id }) } }
        c.customers.customers().collectInto { list -> _state.update { it.copy(customers = list) } }
        c.settings.settings().collectInto { s -> _state.update { it.copy(settings = s) } }
        c.kitchen.stations().collectInto { list -> _state.update { it.copy(stations = list) } }
    }

    fun selectCategory(id: String?) = _state.update { it.copy(categoryId = id, subCategory = NewOrderState.ALL) }
    fun selectSubCategory(sub: String) = _state.update { it.copy(subCategory = sub) }
    fun setSearch(text: String) = _state.update { it.copy(search = text) }
    fun setOrderType(type: OrderType) = _state.update { it.copy(orderType = type) }
    fun setTable(table: String) = _state.update { it.copy(tableNo = table.take(6)) }
    fun setCustomer(customer: Customer?) = _state.update { it.copy(customer = customer) }
    fun setDiscount(text: String) = _state.update { it.copy(discountText = text.filter { ch -> ch.isDigit() || ch == '.' }) }
    fun dismissReceipt() = _state.update { it.copy(receipt = null) }
    fun clear() = _state.update { it.copy(cart = emptyList(), discountText = "", customer = null, tableNo = "") }

    fun add(product: Product, size: SizeOption?) {
        if (!state.value.canMake(product)) {
            toast("${product.name} is out of stock. Restock its ingredients in Inventory.")
            return
        }
        _state.update { s ->
            val key = product.id + "|" + (size?.name ?: "")
            val existing = s.cart.firstOrNull { it.key == key }
            s.copy(
                cart = if (existing != null) s.cart.map { if (it.key == key) it.copy(qty = it.qty + 1) else it }
                else s.cart + CartLine(product, size, 1),
            )
        }
    }

    fun changeQty(key: String, delta: Int) {
        val line = state.value.cart.firstOrNull { it.key == key } ?: return
        if (delta > 0 && !state.value.canMake(line.product, delta)) {
            toast("Not enough stock for another ${line.product.name}.")
            return
        }
        _state.update { s ->
            s.copy(cart = s.cart.mapNotNull { if (it.key == key) it.copy(qty = it.qty + delta).takeIf { l -> l.qty > 0 } else it })
        }
    }

    fun decrementProduct(productId: String) {
        val line = state.value.cart.lastOrNull { it.product.id == productId } ?: return
        changeQty(line.key, -1)
    }

    fun setNote(key: String, note: String) =
        _state.update { s -> s.copy(cart = s.cart.map { if (it.key == key) it.copy(note = note.trim().take(120)) else it }) }

    fun remove(key: String) = _state.update { s -> s.copy(cart = s.cart.filterNot { it.key == key }) }

    fun startAppend(order: Order) = _state.update { s ->
        s.copy(
            appendTo = order, cart = emptyList(), discountText = "", orderType = order.type, tableNo = order.tableNo ?: "",
            customer = s.customers.firstOrNull { it.id == order.customerId },
        )
    }

    fun cancelAppend() = _state.update { it.copy(appendTo = null, cart = emptyList(), tableNo = "", customer = null) }

    /**
     * Sends the cart to the kitchen without payment (order takers, or cashiers for pay-later tables).
     * In add-items mode, appends to the open order instead. [onDone] runs after the order is saved.
     */
    fun sendToKitchen(onDone: () -> Unit = {}) {
        validate()?.let { toast(it); return }
        val s = state.value
        val products = s.products.associateBy { it.id }
        launchSafe {
            val target = s.appendTo
            val (order, tickets) = if (target != null) {
                val newItems = draft().items
                c.orders.addItems(target, newItems, products, s.inventory, s.stations)
            } else {
                c.orders.place(draft().copy(status = OrderStatus.OPEN), products, s.inventory, s.stations)
            }
            _state.update { it.copy(cart = emptyList(), discountText = "", customer = null, tableNo = "", appendTo = null) }
            toast(if (target != null) "Added to order #${order.orderNo}" else "Sent to kitchen: order #${order.orderNo}")
            printTickets(tickets, s)
            onDone()
        }
    }

    private suspend fun printTickets(tickets: List<KitchenTicket>, s: NewOrderState) {
        tickets.forEach { t ->
            val station = s.stations.firstOrNull { it.id == t.stationId } ?: return@forEach
            if (!station.autoPrint) return@forEach
            val target = if (station.printerIp.isBlank()) s.settings else s.settings.copy(printerIp = station.printerIp)
            try {
                c.printer.print(ReceiptBuilder.kitchenTicket(t, target), target)
            } catch (e: Throwable) {
                toast("Couldn't print the ${station.name} ticket: ${e.message}")
            }
        }
    }

    private fun draft(method: PaymentMethod = PaymentMethod.CASH, amountPaid: Long = 0): Order {
        val s = state.value
        return Order(
            type = s.orderType,
            tableNo = s.tableNo.takeIf { s.orderType == OrderType.DINE_IN && it.isNotBlank() },
            customerId = s.customer?.id,
            customerName = s.customer?.name ?: "Walk-in customer",
            items = s.cart.map {
                OrderItem(
                    it.product.id, it.product.name, it.product.categoryId, it.size?.name, it.unitPrice, it.qty, it.note,
                    categoryName = s.categories.firstOrNull { cat -> cat.id == it.product.categoryId }?.name ?: "",
                    imageUrl = it.product.imageUrl,
                )
            },
            subtotal = s.subtotal,
            discount = s.discount,
            taxPercent = s.settings.taxPercent,
            tax = s.tax,
            total = s.total,
            paymentMethod = method,
            amountPaid = amountPaid,
            createdBy = c.userEmail,
        )
    }

    /** Returns null when the order is valid, otherwise the problem to show the cashier. */
    fun validate(): String? {
        val s = state.value
        return when {
            s.cart.isEmpty() -> "Add at least one item."
            s.appendTo != null -> null
            s.orderType == OrderType.DINE_IN && s.tableNo.isBlank() -> "Enter a table number for dine-in orders."
            else -> null
        }
    }

    fun placeOrder(method: PaymentMethod, amountPaid: Long) {
        validate()?.let { toast(it); return }
        if (!c.role.canTakePayment) { toast("Only cashiers can take payment. Send the order to the kitchen instead."); return }
        val s = state.value
        val paid = if (method == PaymentMethod.CASH) amountPaid else s.total
        launchSafe {
            val (order, tickets) = c.orders.place(draft(method, paid), s.products.associateBy { it.id }, s.inventory, s.stations)
            _state.update { it.copy(receipt = order, cart = emptyList(), discountText = "", customer = null, tableNo = "") }
            printTickets(tickets, s)
        }
    }

    /** Prints an unpaid bill for the table before payment. */
    fun printBill() {
        if (state.value.cart.isEmpty()) { toast("Add items before printing a bill."); return }
        print(draft(), title = "Bill")
    }

    val role get() = c.role

    fun paymentSummary(): PaymentSummary = state.value.let { s ->
        PaymentSummary(
            lines = s.cart.map { SummaryLine(it.product.name + (it.size?.let { z -> " (${z.name})" } ?: ""), it.qty, it.unitPrice, it.total) },
            subtotal = s.subtotal, discount = s.discount, taxPercent = s.settings.taxPercent, tax = s.tax, total = s.total,
        )
    }

    fun print(order: Order, title: String = "Receipt") = launchSafe {
        val settings = state.value.settings
        c.printer.print(ReceiptBuilder.forOrder(order, settings, title), settings)
        toast("Sent to printer")
    }
}
