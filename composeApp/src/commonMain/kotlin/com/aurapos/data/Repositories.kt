package com.aurapos.data

import com.aurapos.util.fs
import com.aurapos.model.AppUser
import com.aurapos.model.Category
import com.aurapos.model.Customer
import com.aurapos.model.InventoryItem
import com.aurapos.model.KitchenRouting
import com.aurapos.model.KitchenStation
import com.aurapos.model.KitchenTicket
import com.aurapos.model.MediaFile
import com.aurapos.model.TicketItem
import com.aurapos.model.TicketStatus
import com.aurapos.model.MovementReason
import com.aurapos.model.Order
import com.aurapos.model.OrderItem
import com.aurapos.model.OrderStatus
import com.aurapos.model.OwnerRecord
import com.aurapos.model.PaymentMethod
import com.aurapos.model.Role
import com.aurapos.model.StaffMember
import com.aurapos.model.Product
import com.aurapos.model.StockMovement
import com.aurapos.model.StoreSettings
import com.aurapos.util.newId
import com.aurapos.util.newOrderNo
import com.aurapos.util.nowMillis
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
private const val STAFF = "staff"
private const val META = "meta"
private const val MEDIA = "media"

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
    suspend fun sendPasswordReset(email: String) { auth.sendPasswordResetEmail(email.trim()) }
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
        var q: Query = db.collection(ORDERS).where { "createdAt" greaterThanOrEqualTo from.fs() }
        if (to != null) q = q.where { "createdAt" lessThan to.fs() }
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
        if (order.status == OrderStatus.PAID) addCustomerTotals(batch, order, +1)
        writes.fire { batch.commit() }
        return order to tickets
    }

    /** Live unpaid (OPEN) orders from yesterday and today, oldest first. */
    fun observeOpen(): Flow<List<Order>> =
        observe(com.aurapos.util.startOfDay(1)).map { list -> list.filter { it.status == OrderStatus.OPEN }.sortedBy { it.createdAt } }

    /** Cashier takes payment for an order that was sent to the kitchen earlier. */
    fun settle(order: Order, method: PaymentMethod, amountPaid: Long, by: String): Order {
        val now = nowMillis()
        val paid = order.copy(status = OrderStatus.PAID, paymentMethod = method, amountPaid = amountPaid, paidAt = now, paidBy = by)
        val batch = db.batch()
        batch.update(
            db.collection(ORDERS).document(order.id),
            "status" to OrderStatus.PAID.name, "paymentMethod" to method.name,
            "amountPaid" to amountPaid.fs(), "paidAt" to now.fs(), "paidBy" to by,
        )
        addCustomerTotals(batch, paid, +1)
        writes.fire { batch.commit() }
        return paid
    }

    /** Adds items to an open order: new kitchen tickets (marked as an add-on), stock deduction, new totals. */
    fun addItems(
        order: Order,
        newItems: List<OrderItem>,
        products: Map<String, Product>,
        inventory: Map<String, InventoryItem>,
        stations: List<KitchenStation>,
    ): Pair<Order, List<KitchenTicket>> {
        require(order.status == OrderStatus.OPEN) { "Only unpaid orders can take more items." }
        val now = nowMillis()
        val round = order.rounds + 1
        val tickets = KitchenRouting.tickets(order.copy(items = newItems), stations, round)
        val updated = order.copy(
            items = order.items + newItems,
            rounds = round,
            kitchenTicketIds = order.kitchenTicketIds + tickets.map { it.id },
        ).recalculated()
        val batch = db.batch()
        batch.set(db.collection(ORDERS).document(order.id), updated)
        tickets.forEach { batch.set(db.collection(TICKETS).document(it.id), it) }
        applyStock(batch, ingredientUsage(newItems, products, inventory), -1, MovementReason.SALE, updated, inventory, now)
        writes.fire { batch.commit() }
        return updated to tickets
    }

    private fun addCustomerTotals(batch: WriteBatch, order: Order, sign: Int) {
        order.customerId?.let { id ->
            batch.update(
                db.collection(CUSTOMERS).document(id),
                "ordersCount" to FieldValue.increment(sign),
                "totalSpent" to FieldValue.increment((order.total * sign).toInt()),
            )
        }
    }

    /** Marks an order as voided and puts its ingredients back into stock. */
    fun void(order: Order, by: String, products: Map<String, Product>, inventory: Map<String, InventoryItem>) {
        if (order.status == OrderStatus.VOIDED) return
        val now = nowMillis()
        val batch = db.batch()
        batch.update(
            db.collection(ORDERS).document(order.id),
            "status" to OrderStatus.VOIDED.name,
            "voidedAt" to now.fs(),
            "voidedBy" to by,
        )
        order.kitchenTicketIds.forEach { id ->
            batch.update(db.collection(TICKETS).document(id), "status" to TicketStatus.CANCELLED.name)
        }
        applyStock(batch, ingredientUsage(order.items, products, inventory), +1, MovementReason.VOID_RESTORE, order, inventory, now)
        if (order.status == OrderStatus.PAID) addCustomerTotals(batch, order, -1)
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
                "updatedAt" to now.fs(),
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
                    "name" to saved.name, "unit" to saved.unit.name, "reorderLevel" to saved.reorderLevel.fs(),
                    "costPerUnit" to saved.costPerUnit.fs(), "supplier" to saved.supplier, "updatedAt" to now.fs(),
                )
            }
        }
    }

    fun adjust(item: InventoryItem, change: Long, reason: MovementReason, note: String, by: String) {
        if (change == 0L) return
        val now = nowMillis()
        val movement = StockMovement(newId(), item.id, item.name, change, reason, null, note, now, by)
        val batch = db.batch()
        batch.update(db.collection(INVENTORY).document(item.id), "quantity" to FieldValue.increment(change.toInt()), "updatedAt" to now.fs())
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
            .where { "createdAt" greaterThanOrEqualTo com.aurapos.util.startOfDay(1).fs() }
            .orderBy("createdAt")
            .observe()

    suspend fun fetchTickets(from: Long, to: Long? = null): List<KitchenTicket> {
        var q: Query = db.collection(TICKETS).where { "createdAt" greaterThanOrEqualTo from.fs() }
        if (to != null) q = q.where { "createdAt" lessThan to.fs() }
        return q.orderBy("createdAt").get().documents.map { it.data<KitchenTicket>() }
    }

    fun setStatus(ticket: KitchenTicket, status: TicketStatus) {
        val now = nowMillis()
        val fields = buildList<Pair<String, Any?>> {
            add("status" to status.name)
            when (status) {
                TicketStatus.PREPARING -> if (ticket.startedAt == null) add("startedAt" to now.fs()) else add("readyAt" to null)
                TicketStatus.READY -> { add("readyAt" to now.fs()); if (ticket.startedAt == null) add("startedAt" to now.fs()) }
                TicketStatus.SERVED -> add("servedAt" to now.fs())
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
                ref.update("items" to items, "status" to TicketStatus.PREPARING.name, "startedAt" to nowMillis().fs())
            } else {
                ref.update("items" to items)
            }
        }
    }
}

class StaffRepository(private val db: FirebaseFirestore, private val writes: Writes, private val accounts: StaffAccounts) {
    fun member(uid: String): Flow<StaffMember?> =
        db.collection(STAFF).document(uid).snapshots.map { if (it.exists) it.data<StaffMember>() else null }

    fun all(): Flow<List<StaffMember>> = db.collection(STAFF).observe<StaffMember>().map { l -> l.sortedBy { it.displayName.lowercase() } }

    /**
     * Creates the staff profile on first sign-in. The very first account becomes Admin (the rules
     * allow claiming meta/owner only once); everyone after that waits for an admin to give them a role.
     */
    suspend fun ensureProfile(uid: String, email: String, name: String) {
        val ref = db.collection(STAFF).document(uid)
        if (ref.get().exists) return
        val now = nowMillis()
        val ownerRef = db.collection(META).document("owner")
        if (!ownerRef.get().exists) {
            val batch = db.batch()
            batch.set(ownerRef, OwnerRecord(uid, now))
            batch.set(ref, StaffMember(uid, email, name, Role.ADMIN, true, now))
            try {
                batch.commit()
                return
            } catch (e: Throwable) {
                // Someone else claimed ownership first; fall through and register as pending.
            }
        }
        ref.set(StaffMember(uid, email, name, Role.PENDING, true, now))
    }

    fun update(member: StaffMember) = writes.fire { db.collection(STAFF).document(member.uid).set(member) }

    /** True once the first admin exists. Readable before sign-in so the login screen knows whether to offer setup. */
    suspend fun hasOwner(): Boolean = db.collection(META).document("owner").get().exists

    /**
     * Admin creates a staff login (Firebase Authentication) and its role (Firestore staff/{uid}).
     * Needs internet; the admin stays signed in.
     */
    suspend fun createStaff(email: String, password: String, name: String, role: Role, by: String): StaffMember {
        val uid = accounts.createLogin(email, password)
        val member = StaffMember(uid, email.trim().lowercase(), name.trim(), role, true, nowMillis(), by)
        db.collection(STAFF).document(uid).set(member)
        return member
    }

    /** Records the last sign-in time on the staff profile. */
    fun touchLogin(uid: String) = writes.fire { db.collection(STAFF).document(uid).update("lastLoginAt" to nowMillis().fs()) }
}

/** Index of uploaded files: Storage holds the bytes, Firestore holds who/what/when and the URL. */
class MediaRepository(private val db: FirebaseFirestore, private val writes: Writes) {
    fun all(): Flow<List<MediaFile>> = db.collection(MEDIA).orderBy("uploadedAt", Direction.DESCENDING).observe()

    /** Doc id is derived from the Storage path, so the record can be removed with only the path. */
    private fun idFor(path: String) = path.replace('/', '_')

    fun record(file: MediaFile) {
        val item = file.copy(id = idFor(file.path))
        writes.fire { db.collection(MEDIA).document(item.id).set(item) }
    }

    fun remove(path: String) { if (path.isNotBlank()) writes.fire { db.collection(MEDIA).document(idFor(path)).delete() } }
}

class SettingsRepository(private val db: FirebaseFirestore, private val writes: Writes) {
    private val doc get() = db.collection(SETTINGS).document("store")

    fun settings(): Flow<StoreSettings> =
        doc.snapshots.map { if (it.exists) it.data<StoreSettings>() else StoreSettings() }

    fun save(s: StoreSettings) = writes.fire { doc.set(s) }
}
