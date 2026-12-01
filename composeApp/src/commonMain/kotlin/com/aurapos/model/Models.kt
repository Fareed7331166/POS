package com.aurapos.model

import com.aurapos.util.FsLong
import com.aurapos.util.fmt2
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
data class SizeOption(val name: String = "", val priceDelta: FsLong = 0)

/** How much of an inventory item one unit of a product consumes, in the item's base unit. */
@Serializable
data class RecipeLine(val inventoryItemId: String = "", val quantity: Int = 0)

@Serializable
data class Product(
    val id: String = "",
    val name: String = "",
    val categoryId: String = "",
    val subCategory: String = "",
    val price: FsLong = 0,
    val imageUrl: String = "",
    /** Firebase Storage path of an uploaded photo (so it can be replaced or deleted). */
    val imagePath: String = "",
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
enum class OrderStatus(val label: String) { OPEN("Unpaid"), PAID("Paid"), VOIDED("Voided") }

@Serializable
data class OrderItem(
    val productId: String = "",
    val name: String = "",
    val categoryId: String = "",
    val size: String? = null,
    val unitPrice: FsLong = 0,
    val quantity: Int = 0,
    /** Kitchen instruction, e.g. "no onion". */
    val note: String = "",
    /** Snapshot of the product at sale time, so the saved bill stays complete even if the menu changes. */
    val categoryName: String = "",
    val imageUrl: String = "",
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
    val subtotal: FsLong = 0,
    val discount: FsLong = 0,
    val taxPercent: Double = 0.0,
    val tax: FsLong = 0,
    val total: FsLong = 0,
    val paymentMethod: PaymentMethod = PaymentMethod.CASH,
    val amountPaid: FsLong = 0,
    val status: OrderStatus = OrderStatus.PAID,
    val createdAt: FsLong = 0,
    val createdBy: String = "",
    val voidedAt: FsLong? = null,
    val voidedBy: String? = null,
    /** Kitchen tickets created for this order, one per station per round. */
    val kitchenTicketIds: List<String> = emptyList(),
    /** 1 for the first send to the kitchen, +1 each time items are added to an open order. */
    val rounds: Int = 1,
    val paidAt: FsLong? = null,
    val paidBy: String? = null,
) {
    /** Recomputes totals after items change, keeping the discount and tax rate. */
    fun recalculated(): Order {
        val sub = items.sumOf { it.lineTotal }
        val disc = discount.coerceIn(0, sub)
        val t = ((sub - disc) * taxPercent / 100.0).roundToLong()
        return copy(subtotal = sub, discount = disc, tax = t, total = sub - disc + t)
    }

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
    val totalSpent: FsLong = 0,
    val createdAt: FsLong = 0,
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
    val quantity: FsLong = 0,
    val reorderLevel: FsLong = 0,
    /** Cost per display unit (per kg, per L or per piece), in paisa. */
    val costPerUnit: FsLong = 0,
    val supplier: String = "",
    val updatedAt: FsLong = 0,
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
    val change: FsLong = 0,
    val reason: MovementReason = MovementReason.ADJUSTMENT,
    val refOrderId: String? = null,
    val note: String = "",
    val createdAt: FsLong = 0,
    val by: String = "",
)

@Serializable
data class StoreSettings(
    val storeName: String = "AURA POS",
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
    val dayStart: FsLong,
    val ordersCount: Int,
    val grossSales: FsLong,
    val discounts: FsLong,
    val tax: FsLong,
    val netSales: FsLong,
    val voidedCount: Int,
    val voidedAmount: FsLong,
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
    val createdAt: FsLong = 0,
    val startedAt: FsLong? = null,
    val readyAt: FsLong? = null,
    val servedAt: FsLong? = null,
    val createdBy: String = "",
    /** 1 = first send, 2+ = items added later to the same order. */
    val round: Int = 1,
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
    fun tickets(order: Order, stations: List<KitchenStation>, round: Int = 1): List<KitchenTicket> {
        val stationFor = buildMap { stations.forEach { st -> st.categoryIds.forEach { put(it, st) } } }
        val fallback = stations.firstOrNull { it.id == KitchenStation.DEFAULT_ID } ?: KitchenStation.Default
        val byId = (stations + fallback).associateBy { it.id }
        return order.items
            .groupBy { (stationFor[it.categoryId] ?: fallback).id }
            .mapKeys { (id, _) -> byId.getValue(id) }
            .map { (station, items) ->
                KitchenTicket(
                    id = if (round == 1) "${order.id}_${station.id}" else "${order.id}_${station.id}_r$round",
                    orderId = order.id,
                    orderNo = order.orderNo,
                    stationId = station.id,
                    stationName = station.name,
                    type = order.type,
                    tableNo = order.tableNo,
                    customerName = order.customerName,
                    items = items.map { TicketItem(it.name, it.size, it.quantity, it.note) },
                    createdAt = if (round == 1) order.createdAt else com.aurapos.util.nowMillis(),
                    createdBy = order.createdBy,
                    round = round,
                )
            }
            .sortedBy { t -> stations.indexOfFirst { it.id == t.stationId } }
    }
}

/* ---------------- Staff and roles ---------------- */

@Serializable
enum class Role(val label: String) {
    ADMIN("Admin"), CASHIER("Cashier"), ORDER_TAKER("Order taker"), KITCHEN("Kitchen"), PENDING("Waiting for approval");

    val canManage: Boolean get() = this == ADMIN                       // menu, products, inventory, staff, settings, stations
    val canTakePayment: Boolean get() = this == ADMIN || this == CASHIER
    val canTakeOrders: Boolean get() = this == ADMIN || this == CASHIER || this == ORDER_TAKER
    val canVoid: Boolean get() = this == ADMIN
    val canExport: Boolean get() = this == ADMIN || this == CASHIER
}

@Serializable
data class StaffMember(
    val uid: String = "",
    val email: String = "",
    val name: String = "",
    val role: Role = Role.PENDING,
    val active: Boolean = true,
    val createdAt: FsLong = 0,
    val createdBy: String = "",
    val lastLoginAt: FsLong? = null,
) {
    val displayName: String get() = name.ifBlank { email.substringBefore('@') }
}

/** meta/owner: the first account becomes the admin; Firestore rules allow this only once. */
@Serializable
data class OwnerRecord(val uid: String = "", val createdAt: FsLong = 0)

/** A file kept in Firebase Storage (Excel exports and backups). */
data class CloudFile(val path: String) {
    val name: String get() = path.substringAfterLast('/')
    val folder: String get() = path.substringBeforeLast('/', "")
}

/** Firestore record of every file uploaded to Firebase Storage (media library). */
@Serializable
data class MediaFile(
    val id: String = "",
    val path: String = "",
    val url: String = "",
    val contentType: String = "",
    val sizeBytes: FsLong = 0,
    /** "product" or "export". */
    val kind: String = "",
    val productId: String? = null,
    val productName: String? = null,
    val uploadedAt: FsLong = 0,
    val uploadedBy: String = "",
)
