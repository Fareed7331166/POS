package com.easypos.data

import com.easypos.model.AppUser
import com.easypos.model.Category
import com.easypos.model.Customer
import com.easypos.model.InventoryItem
import com.easypos.model.KitchenRouting
import com.easypos.model.KitchenStation
import com.easypos.model.KitchenTicket
import com.easypos.model.TicketItem
import com.easypos.model.TicketStatus
import com.easypos.model.MovementReason
import com.easypos.model.Order
import com.easypos.model.OrderItem
import com.easypos.model.OrderStatus
import com.easypos.model.Product
import com.easypos.model.StockMovement
import com.easypos.model.StoreSettings
import com.easypos.util.newId
import com.easypos.util.newOrderNo
import com.easypos.util.nowMillis
import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.firestore.Direction
import dev.gitlive.firebase.firestore.FieldValue
import dev.gitlive.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.firestore.Query
import dev.gitlive.firebase.firestore.WriteBatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/* Firestore collections */
private const val CATEGORIES = "categories"
private const val PRODUCTS = "products"
private const val ORDERS = "orders"
private const val CUSTOMERS = "customers"
private const val INVENTORY = "inventory"
private const val MOVEMENTS = "stockMovements"
private const val SETTINGS = "settings"
private const val STATIONS = "stations"
private const val TICKETS = "kitchenTickets"

private inline fun <reified T> Query.observe(): Flow<List<T>> =
    snapshots.map { snap -> snap.documents.map { it.data<T>() } }

/**
 * Firestore applies writes to its local cache immediately, but the returned task only completes
 * when the server acknowledges it. A POS must keep selling when the internet drops, so writes are
 * started here (undispatched, so the local write happens right away) and never awaited by the UI.
 * Failures such as permission errors are reported through [onError].
 */
class Writes(private val onError: (Throwable) -> Unit) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun fire(block: suspend () -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                onError(e)
            }
        }
    }
}

class AuthRepository(private val auth: FirebaseAuth) {
    val currentUser: Flow<AppUser?> = auth.authStateChanged.map { u -> u?.let { AppUser(it.uid, it.email ?: "") } }
    suspend fun signIn(email: String, password: String) { auth.signInWithEmailAndPassword(email.trim(), password) }
    suspend fun signUp(email: String, password: String) { auth.createUserWithEmailAndPassword(email.trim(), password) }
    suspend fun signOut() = auth.signOut()
}

class MenuRepository(private val db: FirebaseFirestore, private val writes: Writes) {
    fun categories(): Flow<List<Category>> = db.collection(CATEGORIES).orderBy("sortOrder").observe()
    fun products(): Flow<List<Product>> =
        db.collection(PRODUCTS).observe<Product>().map { list -> list.sortedWith(compareBy({ it.sortOrder }, { it.name })) }

    suspend fun isEmpty(): Boolean = db.collection(PRODUCTS).limit(1).get().documents.isEmpty()

    fun saveCategory(c: Category) {
        val item = c.copy(id = c.id.ifBlank { newId() })
        writes.fire { db.collection(CATEGORIES).document(item.id).set(item) }
    }

    fun deleteCategory(id: String) = writes.fire { db.collection(CATEGORIES).document(id).delete() }

    fun saveProduct(p: Product) {
        val item = p.copy(id = p.id.ifBlank { newId() })
        writes.fire { db.collection(PRODUCTS).document(item.id).set(item) }
    }

    fun deleteProduct(id: String) = writes.fire { db.collection(PRODUCTS).document(id).delete() }
}

class OrderRepository(private val db: FirebaseFirestore, private val writes: Writes) {

    private fun range(from: Long, to: Long?): Query {
        var q: Query = db.collection(ORDERS).where { "createdAt" greaterThanOrEqualTo from }
        if (to != null) q = q.where { "createdAt" lessThan to }
        return q.orderBy("createdAt", Direction.DESCENDING)
    }

    /** Live orders created in [from, to), newest first. */
    fun observe(from: Long, to: Long? = null, limit: Int? = null): Flow<List<Order>> {
        var q = range(from, to)
        if (limit != null) q = q.limit(limit)
        return q.observe()
    }

    /** One-off fetch of every order in a range (used for Excel export). */
    suspend fun fetch(from: Long, to: Long? = null): List<Order> =
        range(from, to).get().documents.map { it.data<Order>() }

    /**
     * Saves the order and, in the same atomic batch: sends one kitchen ticket per station,
     * deducts recipe ingredients from inventory, logs stock movements and updates the customer's
     * totals. Works offline. Returns the order and its kitchen tickets.
     */
    fun place(
        draft: Order,
        products: Map<String, Product>,
        inventory: Map<String, InventoryItem>,
        stations: List<KitchenStation>,
    ): Pair<Order, List<KitchenTicket>> {
        val now = nowMillis()
        val base = draft.copy(id = newId(), orderNo = newOrderNo(now), createdAt = now)
        val tickets = KitchenRouting.tickets(base, stations)
        val order = base.copy(kitchenTicketIds = tickets.map { it.id })
        val batch = db.batch()
        batch.set(db.collection(ORDERS).document(order.id), order)
        tickets.forEach { batch.set(db.collection(TICKETS).document(it.id), it) }
        applyStock(batch, ingredientUsage(order.items, products, inventory), -1, MovementReason.SALE, order, inventory, now)
        order.customerId?.let { id ->
            batch.update(
                db.collection(CUSTOMERS).document(id),
                "ordersCount" to FieldValue.increment(1),
                "totalSpent" to FieldValue.increment(order.total.toInt()),
            )
        }
        writes.fire { batch.commit() }
        return order to tickets
    }

    /** Marks an order as voided and puts its ingredients back into stock. */
    fun void(order: Order, by: String, products: Map<String, Product>, inventory: Map<String, InventoryItem>) {
        if (order.status == OrderStatus.VOIDED) return
        val now = nowMillis()
        val batch = db.batch()
        batch.update(
            db.collection(ORDERS).document(order.id),
            "status" to OrderStatus.VOIDED.name,
            "voidedAt" to now,
            "voidedBy" to by,
        )
        order.kitchenTicketIds.forEach { id ->
            batch.update(db.collection(TICKETS).document(id), "status" to TicketStatus.CANCELLED.name)
        }
        applyStock(batch, ingredientUsage(order.items, products, inventory), +1, MovementReason.VOID_RESTORE, order, inventory, now)
        order.customerId?.let { id ->
            batch.update(
                db.collection(CUSTOMERS).document(id),
                "ordersCount" to FieldValue.increment(-1),
                "totalSpent" to FieldValue.increment(-order.total.toInt()),
            )
        }
        writes.fire { batch.commit() }
    }

    private fun applyStock(
        batch: WriteBatch,
        usage: Map<String, Long>,
        sign: Int,
        reason: MovementReason,
        order: Order,
        inventory: Map<String, InventoryItem>,
        now: Long,
    ) {
        usage.forEach { (itemId, used) ->
            val change = used * sign
            batch.update(
                db.collection(INVENTORY).document(itemId),
                "quantity" to FieldValue.increment(change.toInt()),
                "updatedAt" to now,
            )
            val movement = StockMovement(
                id = newId(), itemId = itemId, itemName = inventory[itemId]?.name ?: "",
                change = change, reason = reason, refOrderId = order.id,
                note = "Order #${order.orderNo}", createdAt = now, by = order.createdBy,
            )
            batch.set(db.collection(MOVEMENTS).document(movement.id), movement)
        }
    }

    companion object {
        /** Ingredient consumption per inventory item. Skips items that no longer exist (a missing doc would fail the batch). */
        fun ingredientUsage(items: List<OrderItem>, products: Map<String, Product>, inventory: Map<String, InventoryItem>): Map<String, Long> {
            val usage = mutableMapOf<String, Long>()
            items.forEach { item ->
                products[item.productId]?.recipe?.forEach { line ->
                    if (line.inventoryItemId in inventory && line.quantity > 0) {
                        usage[line.inventoryItemId] = (usage[line.inventoryItemId] ?: 0L) + line.quantity.toLong() * item.quantity
                    }
                }
            }
            return usage
        }
    }
}

class CustomerRepository(private val db: FirebaseFirestore, private val writes: Writes) {
    fun customers(): Flow<List<Customer>> = db.collection(CUSTOMERS).orderBy("name").observe()

    fun save(c: Customer): Customer {
        val item = c.copy(id = c.id.ifBlank { newId() }, createdAt = if (c.createdAt == 0L) nowMillis() else c.createdAt)
        writes.fire { db.collection(CUSTOMERS).document(item.id).set(item) }
        return item
    }

    fun delete(id: String) = writes.fire { db.collection(CUSTOMERS).document(id).delete() }
}

class InventoryRepository(private val db: FirebaseFirestore, private val writes: Writes) {
    fun items(): Flow<List<InventoryItem>> = db.collection(INVENTORY).orderBy("name").observe()

    fun movements(limit: Int = 300): Flow<List<StockMovement>> =
        db.collection(MOVEMENTS).orderBy("createdAt", Direction.DESCENDING).limit(limit).observe()

    /** Creates or edits an item. Stock level changes go through [adjust] so they are logged. */
    fun save(item: InventoryItem) {
        val now = nowMillis()
        val isNew = item.id.isBlank()
        val saved = item.copy(id = item.id.ifBlank { newId() }, updatedAt = now)
        writes.fire {
            val ref = db.collection(INVENTORY).document(saved.id)
            if (isNew) {
                ref.set(saved)
            } else {
                ref.update(
                    "name" to saved.name, "unit" to saved.unit.name, "reorderLevel" to saved.reorderLevel,
                    "costPerUnit" to saved.costPerUnit, "supplier" to saved.supplier, "updatedAt" to now,
                )
            }
        }
    }

    fun adjust(item: InventoryItem, change: Long, reason: MovementReason, note: String, by: String) {
        if (change == 0L) return
        val now = nowMillis()
        val movement = StockMovement(newId(), item.id, item.name, change, reason, null, note, now, by)
        val batch = db.batch()
        batch.update(db.collection(INVENTORY).document(item.id), "quantity" to FieldValue.increment(change.toInt()), "updatedAt" to now)
        batch.set(db.collection(MOVEMENTS).document(movement.id), movement)
        writes.fire { batch.commit() }
    }

    fun delete(id: String) = writes.fire { db.collection(INVENTORY).document(id).delete() }

    /** Writes an item with a fixed id (sample data). */
    fun seed(item: InventoryItem) {
        val saved = item.copy(updatedAt = nowMillis())
        writes.fire { db.collection(INVENTORY).document(saved.id).set(saved) }
    }
}

class KitchenRepository(private val db: FirebaseFirestore, private val writes: Writes) {
    fun stations(): Flow<List<KitchenStation>> = db.collection(STATIONS).orderBy("sortOrder").observe()

    fun saveStation(station: KitchenStation) {
        val item = station.copy(id = station.id.ifBlank { newId() })
        writes.fire { db.collection(STATIONS).document(item.id).set(item) }
    }

    fun deleteStation(id: String) = writes.fire { db.collection(STATIONS).document(id).delete() }

    /**
     * Tickets from yesterday and today, oldest first. A range on createdAt plus orderBy on the same
     * field needs only Firestore's automatic single-field index; status is filtered on the device.
     */
    fun tickets(): Flow<List<KitchenTicket>> =
        db.collection(TICKETS)
            .where { "createdAt" greaterThanOrEqualTo com.easypos.util.startOfDay(1) }
            .orderBy("createdAt")
            .observe()

    suspend fun fetchTickets(from: Long, to: Long? = null): List<KitchenTicket> {
        var q: Query = db.collection(TICKETS).where { "createdAt" greaterThanOrEqualTo from }
        if (to != null) q = q.where { "createdAt" lessThan to }
        return q.orderBy("createdAt").get().documents.map { it.data<KitchenTicket>() }
    }

    fun setStatus(ticket: KitchenTicket, status: TicketStatus) {
        val now = nowMillis()
        val fields = buildList<Pair<String, Any?>> {
            add("status" to status.name)
            when (status) {
                TicketStatus.PREPARING -> if (ticket.startedAt == null) add("startedAt" to now) else add("readyAt" to null)
                TicketStatus.READY -> { add("readyAt" to now); if (ticket.startedAt == null) add("startedAt" to now) }
                TicketStatus.SERVED -> add("servedAt" to now)
                else -> Unit
            }
        }
        writes.fire { db.collection(TICKETS).document(ticket.id).update(*fields.toTypedArray()) }
    }

    /** Ticks an item off. Starting work on a NEW ticket moves it to PREPARING. */
    fun toggleItem(ticket: KitchenTicket, index: Int) {
        val updated: List<TicketItem> = ticket.items.mapIndexed { i, it -> if (i == index) it.copy(done = !it.done) else it }
        // Plain maps encode reliably inside update(); Firestore stores them exactly like the serialized class.
        val items = updated.map { mapOf("name" to it.name, "size" to it.size, "quantity" to it.quantity, "note" to it.note, "done" to it.done) }
        writes.fire {
            val ref = db.collection(TICKETS).document(ticket.id)
            if (ticket.status == TicketStatus.NEW) {
                ref.update("items" to items, "status" to TicketStatus.PREPARING.name, "startedAt" to nowMillis())
            } else {
                ref.update("items" to items)
            }
        }
    }
}

class SettingsRepository(private val db: FirebaseFirestore, private val writes: Writes) {
    private val doc get() = db.collection(SETTINGS).document("store")

    fun settings(): Flow<StoreSettings> =
        doc.snapshots.map { if (it.exists) it.data<StoreSettings>() else StoreSettings() }

    fun save(s: StoreSettings) = writes.fire { doc.set(s) }
}
