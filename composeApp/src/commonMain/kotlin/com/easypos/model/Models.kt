package com.easypos.model

import com.easypos.util.fmt2
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToLong

/* All money fields are Long minor units (paisa). All timestamps are epoch millis. */

@Serializable
data class Category(
    val id: String = "",
    val name: String = "",
    /** Icon key, see CategoryIcons in the UI (coffee, drinks, food, appetizer, bakery, dessert, ...). */
    val icon: String = "food",
    val subCategories: List<String> = emptyList(),
    val sortOrder: Int = 0,
)

@Serializable
data class SizeOption(val name: String = "", val priceDelta: Long = 0)

/** How much of an inventory item one unit of a product consumes, in the item's base unit. */
@Serializable
data class RecipeLine(val inventoryItemId: String = "", val quantity: Int = 0)

@Serializable
data class Product(
    val id: String = "",
    val name: String = "",
    val categoryId: String = "",
    val subCategory: String = "",
    val price: Long = 0,
    val imageUrl: String = "",
    val available: Boolean = true,
    val sizes: List<SizeOption> = emptyList(),
    val recipe: List<RecipeLine> = emptyList(),
    val sortOrder: Int = 0,
)

@Serializable
enum class OrderType(val label: String) { DINE_IN("Dine-in"), TAKEAWAY("Takeaway"), DELIVERY("Delivery") }

@Serializable
enum class PaymentMethod(val label: String) { CASH("Cash"), CARD("Card"), WALLET("Wallet") }

@Serializable
enum class OrderStatus(val label: String) { PAID("Paid"), VOIDED("Voided") }

@Serializable
data class OrderItem(
    val productId: String = "",
    val name: String = "",
    val categoryId: String = "",
    val size: String? = null,
    val unitPrice: Long = 0,
    val quantity: Int = 0,
    /** Kitchen instruction, e.g. "no onion". */
    val note: String = "",
) {
    val lineTotal: Long get() = unitPrice * quantity
    val displayName: String get() = if (size.isNullOrBlank()) name else "$name ($size)"
}

@Serializable
data class Order(
    val id: String = "",
    val orderNo: String = "",
    val type: OrderType = OrderType.DINE_IN,
    val tableNo: String? = null,
    val customerId: String? = null,
    val customerName: String = "Walk-in customer",
    val items: List<OrderItem> = emptyList(),
    val subtotal: Long = 0,
    val discount: Long = 0,
    val taxPercent: Double = 0.0,
    val tax: Long = 0,
    val total: Long = 0,
    val paymentMethod: PaymentMethod = PaymentMethod.CASH,
    val amountPaid: Long = 0,
    val status: OrderStatus = OrderStatus.PAID,
    val createdAt: Long = 0,
    val createdBy: String = "",
    val voidedAt: Long? = null,
    val voidedBy: String? = null,
    /** Kitchen tickets created for this order, one per station. */
    val kitchenTicketIds: List<String> = emptyList(),
) {
    val change: Long get() = (amountPaid - total).coerceAtLeast(0)
    val itemCount: Int get() = items.sumOf { it.quantity }
    val itemSummary: String get() = items.joinToString(", ") { "${it.displayName} x${it.quantity}" }
}

@Serializable
data class Customer(
    val id: String = "",
    val name: String = "",
    val phone: String = "",
    val address: String = "",
    val ordersCount: Int = 0,
    val totalSpent: Long = 0,
    val createdAt: Long = 0,
)

/** Stock is kept as whole base units (g, ml, pcs) so Firestore increments stay exact. */
@Serializable
enum class InventoryUnit(val base: String, val display: String, val factor: Int) {
    GRAM("g", "kg", 1000), ML("ml", "L", 1000), PIECE("pcs", "pcs", 1);

    fun format(qty: Long): String =
        if (factor > 1 && abs(qty) >= factor) "${(qty.toDouble() / factor).fmt2()} $display" else "$qty $base"
}

@Serializable
data class InventoryItem(
    val id: String = "",
    val name: String = "",
    val unit: InventoryUnit = InventoryUnit.PIECE,
    val quantity: Long = 0,
    val reorderLevel: Long = 0,
    /** Cost per display unit (per kg, per L or per piece), in paisa. */
    val costPerUnit: Long = 0,
    val supplier: String = "",
    val updatedAt: Long = 0,
) {
    val isLow: Boolean get() = quantity <= reorderLevel
    val stockValue: Long get() = (quantity.coerceAtLeast(0).toDouble() / unit.factor * costPerUnit).roundToLong()
}

@Serializable
enum class MovementReason(val label: String) {
    SALE("Sale"), PURCHASE("Purchase"), WASTAGE("Wastage"), ADJUSTMENT("Stock count"), VOID_RESTORE("Void restore")
}

@Serializable
data class StockMovement(
    val id: String = "",
    val itemId: String = "",
    val itemName: String = "",
    val change: Long = 0,
    val reason: MovementReason = MovementReason.ADJUSTMENT,
    val refOrderId: String? = null,
    val note: String = "",
    val createdAt: Long = 0,
    val by: String = "",
)

@Serializable
data class StoreSettings(
    val storeName: String = "Easy POS",
    val tagline: String = "Restaurant POS Solution",
    val address: String = "",
    val phone: String = "",
    val email: String = "",
    val currencySymbol: String = "Rs",
    /** Set according to your tax authority's current rules. */
    val taxPercent: Double = 0.0,
    val printerIp: String = "",
    val printerPort: Int = 9100,
    /** Characters per line: 48 for 80mm paper, 32 for 58mm paper. */
    val paperWidth: Int = 48,
    val receiptFooter: String = "Thank you! Please visit again.",
)

data class AppUser(val uid: String, val email: String)

/** End-of-day (Z) report for one business day. */
data class ZReport(
    val dayStart: Long,
    val ordersCount: Int,
    val grossSales: Long,
    val discounts: Long,
    val tax: Long,
    val netSales: Long,
    val voidedCount: Int,
    val voidedAmount: Long,
    val byPayment: Map<PaymentMethod, Long>,
    val byType: Map<OrderType, Long>,
    val topItems: List<Pair<String, Int>>,
) {
    companion object {
        fun from(dayStart: Long, orders: List<Order>): ZReport {
            val paid = orders.filter { it.status == OrderStatus.PAID }
            val voided = orders.filter { it.status == OrderStatus.VOIDED }
            return ZReport(
                dayStart = dayStart,
                ordersCount = paid.size,
                grossSales = paid.sumOf { it.subtotal },
                discounts = paid.sumOf { it.discount },
                tax = paid.sumOf { it.tax },
                netSales = paid.sumOf { it.total },
                voidedCount = voided.size,
                voidedAmount = voided.sumOf { it.total },
                byPayment = PaymentMethod.entries.associateWith { m -> paid.filter { it.paymentMethod == m }.sumOf { it.total } },
                byType = OrderType.entries.associateWith { t -> paid.filter { it.type == t }.sumOf { it.total } },
                topItems = paid.flatMap { it.items }.groupBy { it.name }
                    .mapValues { (_, v) -> v.sumOf { it.quantity } }
                    .entries.sortedByDescending { it.value }.take(10).map { it.key to it.value },
            )
        }
    }
}

/* ---------------- Kitchen ---------------- */

/** A preparation area (hot kitchen, bar, bakery). Products are routed here by their category. */
@Serializable
data class KitchenStation(
    val id: String = "",
    val name: String = "",
    val categoryIds: List<String> = emptyList(),
    /** Optional printer for this station's tickets; falls back to the receipt printer. */
    val printerIp: String = "",
    /** Print a kitchen order ticket (KOT) automatically when an order is placed. */
    val autoPrint: Boolean = false,
    val sortOrder: Int = 0,
) {
    companion object {
        const val DEFAULT_ID = "kitchen"
        val Default = KitchenStation(DEFAULT_ID, "Kitchen")
    }
}

@Serializable
enum class TicketStatus(val label: String) {
    NEW("New"), PREPARING("Preparing"), READY("Ready"), SERVED("Served"), CANCELLED("Cancelled")
}

@Serializable
data class TicketItem(
    val name: String = "",
    val size: String? = null,
    val quantity: Int = 0,
    val note: String = "",
    val done: Boolean = false,
) {
    val displayName: String get() = if (size.isNullOrBlank()) name else "$name ($size)"
}

@Serializable
data class KitchenTicket(
    val id: String = "",
    val orderId: String = "",
    val orderNo: String = "",
    val stationId: String = KitchenStation.DEFAULT_ID,
    val stationName: String = "Kitchen",
    val type: OrderType = OrderType.DINE_IN,
    val tableNo: String? = null,
    val customerName: String = "",
    val items: List<TicketItem> = emptyList(),
    val status: TicketStatus = TicketStatus.NEW,
    val createdAt: Long = 0,
    val startedAt: Long? = null,
    val readyAt: Long? = null,
    val servedAt: Long? = null,
    val createdBy: String = "",
) {
    val isActive: Boolean get() = status == TicketStatus.NEW || status == TicketStatus.PREPARING
    /** Minutes from order to ready, once ready. */
    val prepMinutes: Double? get() = readyAt?.let { (it - createdAt) / 60_000.0 }
    /** Short number for pickup boards, e.g. 4F2A from 261201-4F2A. */
    val shortNo: String get() = orderNo.substringAfter('-')
}

object KitchenRouting {
    /**
     * Splits an order into one ticket per station. Items whose category isn't assigned to any
     * station go to the default "Kitchen" station, so nothing is ever lost.
     */
    fun tickets(order: Order, stations: List<KitchenStation>): List<KitchenTicket> {
        val stationFor = buildMap { stations.forEach { st -> st.categoryIds.forEach { put(it, st) } } }
        val fallback = stations.firstOrNull { it.id == KitchenStation.DEFAULT_ID } ?: KitchenStation.Default
        val byId = (stations + fallback).associateBy { it.id }
        return order.items
            .groupBy { (stationFor[it.categoryId] ?: fallback).id }
            .mapKeys { (id, _) -> byId.getValue(id) }
            .map { (station, items) ->
                KitchenTicket(
                    id = "${order.id}_${station.id}",
                    orderId = order.id,
                    orderNo = order.orderNo,
                    stationId = station.id,
                    stationName = station.name,
                    type = order.type,
                    tableNo = order.tableNo,
                    customerName = order.customerName,
                    items = items.map { TicketItem(it.name, it.size, it.quantity, it.note) },
                    createdAt = order.createdAt,
                    createdBy = order.createdBy,
                )
            }
            .sortedBy { t -> stations.indexOfFirst { it.id == t.stationId } }
    }
}
