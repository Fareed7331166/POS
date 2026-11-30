package com.aurapos.ui.help

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aurapos.Screen
import com.aurapos.model.Role
import com.aurapos.ui.components.PosCard
import com.aurapos.ui.components.ScreenHeader
import com.aurapos.ui.theme.PosColors

/** One help article: what a screen or flow is for, who uses it, and the exact taps. */
data class HelpTopic(
    val title: String,
    val purpose: String,
    val roles: Set<Role>,
    val steps: List<String>,
    val tips: List<String> = emptyList(),
    val screen: Screen? = null,
)

private val everyone = setOf(Role.ADMIN, Role.CASHIER, Role.ORDER_TAKER, Role.KITCHEN)
private val takers = setOf(Role.ADMIN, Role.CASHIER, Role.ORDER_TAKER)
private val cashiers = setOf(Role.ADMIN, Role.CASHIER)
private val admins = setOf(Role.ADMIN)

/** In-app user guide. The same text is in docs/USER_GUIDE.md. */
object HelpContent {
    val topics: List<HelpTopic> = listOf(
        HelpTopic(
            "First-time setup", "Get AURA POS ready before the first service.", admins,
            listOf(
                "On the sign-in screen tap \"First time? Set up AURA POS\" and create the admin account.",
                "Settings: enter store name, address, phone, currency and tax rate, then tap Save changes.",
                "Settings: enter the receipt printer's IP address, pick 80 mm or 58 mm, tap Print test page.",
                "Menu: tap Load sample menu to explore, or add your own categories and products.",
                "Inventory: add ingredients with opening stock and a reorder level.",
                "Menu: open each product and add its recipe so stock is deducted on every sale.",
                "Kitchen: tap the gear icon and create stations (for example Bar and Kitchen), choosing which categories each prepares.",
                "Staff: tap Add staff and create a login for each cashier, order taker and kitchen tablet.",
                "Take a test order and watch it appear on the Kitchen screen.",
            ),
            listOf("Everything you set up is saved in Firebase and appears on every device at once."),
        ),
        HelpTopic(
            "A normal day", "The full flow from opening to closing.", everyone,
            listOf(
                "Open: everyone signs in. The kitchen tablet opens Kitchen; it goes full screen for kitchen staff.",
                "Admin checks Home for low-stock items.",
                "Dine-in: the order taker uses New Order, enters the table, adds items and notes, then taps Send to kitchen.",
                "Kitchen ticks items as they cook, taps Ready, then Served once the food is delivered.",
                "More food for a table: Open bills > Add items > choose items > Add to order. Only the new items go to the kitchen.",
                "Bill: Open bills > Print bill for the table. Payment: Take payment, choose Cash, Card or Wallet, Confirm, then Print.",
                "Takeaway or counter sale: the cashier adds items on New Order and taps Payments straight away.",
                "Close: Cashier screen > check totals by payment method against the cash drawer > Print Z report > Export to Excel.",
            ),
        ),
        HelpTopic(
            "New Order", "Build an order and send it to the kitchen, or take payment straight away.", takers,
            listOf(
                "Choose a category on the left (or the chips on a phone), then a filter such as Ice Coffee.",
                "Tap Add on a product. Products with sizes ask you to pick one. Use + and - to change quantity.",
                "Pick Dine-in, Takeaway or Delivery. Dine-in needs a table number.",
                "Tap the customer button to attach a regular customer (optional).",
                "Tap Add note under an item for the kitchen, for example \"No onion\".",
                "Optional discount: type an amount in Discount.",
                "Send to kitchen creates an unpaid bill. Payments (cashiers only) takes payment now.",
            ),
            listOf(
                "Greyed-out products are out of stock because an ingredient ran out.",
                "Print bill prints the current cart without saving the order.",
            ),
            Screen.NEW_ORDER,
        ),
        HelpTopic(
            "Open bills", "Every unpaid table, with kitchen progress.", takers,
            listOf(
                "Each card shows the table, items, time open and a kitchen badge: In kitchen, Food ready or Served.",
                "Add items: opens New Order for that table; tap Add to order when done.",
                "Print bill: prints the bill to hand to the guest.",
                "Take payment (cashiers): choose the method, enter cash received to see change, tap Confirm payment, then Print.",
                "Cancel order (admins): cancels the kitchen tickets and returns ingredients to stock.",
            ),
            screen = Screen.OPEN_BILLS,
        ),
        HelpTopic(
            "Kitchen", "Live tickets for the cooks, plus a pickup board for customers.", everyone,
            listOf(
                "In progress lists tickets oldest first. Green is under 10 minutes, amber 10 to 20, red over 20.",
                "Tap an item to tick it off. The first tick starts the ticket.",
                "Tap Ready when the station's items are done; waiters see it as Food ready on Open bills.",
                "Ready tab: tap Served when food leaves the pass. Recall sends a ticket back to In progress.",
                "Station chips show one station only, for example Bar on the bar tablet.",
                "Pickup board: a big-number screen for customers; tap a ready number when the order is collected.",
                "Full-screen icon hides the menu bar (kitchen accounts are always full screen).",
            ),
            listOf("Tickets marked Add-on are extra items for an order already in the kitchen."),
            Screen.KITCHEN,
        ),
        HelpTopic(
            "Orders (bills list)", "Every bill saved in Firebase with its products.", cashiers,
            listOf(
                "Bills shows each order: number, time, table, products, payment, total and status (Paid, Unpaid, Voided).",
                "Products sold adds up every product across the bills in the period.",
                "Pick Today, Last 7 days, Last 30 days or All, and search by order, customer, product or table.",
                "Tap a bill to see the full receipt and reprint it. Admins can void it, which restores stock.",
                "Export to Excel saves Orders and Order items sheets, with a copy in the cloud.",
            ),
            screen = Screen.ORDERS,
        ),
        HelpTopic(
            "Menu: add, edit and delete products", "Admins manage everything customers can order.", admins,
            listOf(
                "Add a category: Categories > Add, enter a name, pick an icon, and list filters such as \"Ice Coffee, Americano\".",
                "Add a product: Add product, enter name, category, filter and price.",
                "Sizes (optional): Regular=0, Large=150 adds Rs 150 for Large.",
                "Photo: Upload photo, pick an image. It is stored in Firebase Storage and shows on every device.",
                "Recipe: Add ingredient, choose an inventory item and the amount one serving uses.",
                "Tap Save product. Edit by tapping a product; Delete is at the bottom of the form.",
                "The On sale switch hides a product without deleting it.",
            ),
            screen = Screen.MENU,
        ),
        HelpTopic(
            "Inventory", "Ingredient stock that updates with every sale.", admins,
            listOf(
                "Add item: name, unit (g, ml or pcs), opening stock, reorder level, cost and supplier.",
                "Update stock: Purchase adds stock, Wastage removes it, Stock count sets the exact amount you counted.",
                "Low stock shows items at or below their reorder level; they also appear on Home.",
                "Stock history lists every change with who made it.",
            ),
            screen = Screen.INVENTORY,
        ),
        HelpTopic(
            "Customers", "Regulars and how much they spend.", cashiers,
            listOf(
                "Add new customer: name, mobile and address.",
                "Attach a customer on New Order; their order count and total spent update when the bill is paid.",
                "Search by name, mobile or address. Export to Excel for marketing lists.",
            ),
            screen = Screen.CUSTOMERS,
        ),
        HelpTopic(
            "Cashier (end of day)", "The Z report for closing the till.", cashiers,
            listOf(
                "Check Net sales and the Payments section; Cash should match the cash drawer.",
                "Use Previous day to look back.",
                "Print Z report for the file, and Export to Excel for your accountant.",
            ),
            screen = Screen.CASHIER,
        ),
        HelpTopic(
            "Staff and roles", "Who can sign in and what they can do.", admins,
            listOf(
                "Add staff: name, email, temporary password and role. AURA POS creates their Firebase login and saves the role in Firebase.",
                "Share the email and password with them; they sign in on their own device.",
                "Tap a person to change their role, rename them, send a password reset email, or turn off Can sign in.",
                "Admin: everything. Cashier: orders and payments. Order taker: orders without payment. Kitchen: kitchen screen only.",
            ),
            screen = Screen.STAFF,
        ),
        HelpTopic(
            "Home", "Today at a glance.", admins,
            listOf("Sales, orders, average order and items sold today, a 7-day chart, payment split, top items and low stock."),
            screen = Screen.HOME,
        ),
        HelpTopic(
            "Settings and cloud backups", "Store details, tax, printer and Firebase Storage backups.", admins,
            listOf(
                "Change store details, currency, tax rate and receipt footer, then Save changes.",
                "Printer: IP address and port of a network receipt printer (port 9100 for most). The web app uses the browser's print dialog.",
                "Back up everything now: saves one Excel file with orders, customers, products and stock to Firebase Storage.",
                "Every Excel export is also kept in the cloud; Download it from any device here.",
            ),
            screen = Screen.SETTINGS,
        ),
    )

    fun forRole(role: Role) = topics.filter { role in it.roles }
    fun forScreen(screen: Screen) = topics.firstOrNull { it.screen == screen }
}

@Composable
fun HelpScreen(role: Role) {
    var open by remember { mutableStateOf(setOf("First-time setup", "A normal day")) }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenHeader("Help", "Step-by-step guides for your role (${role.label}). Tap a topic to open it.")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(HelpContent.forRole(role), key = { it.title }) { topic ->
                val expanded = topic.title in open
                PosCard(Modifier.fillMaxWidth().animateContentSize()) {
                    Column(
                        Modifier.fillMaxWidth()
                            .clickable { open = if (expanded) open - topic.title else open + topic.title }
                            .padding(16.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(topic.title, style = MaterialTheme.typography.titleMedium)
                                Text(topic.purpose, style = MaterialTheme.typography.bodySmall, color = PosColors.Muted)
                            }
                            Text(if (expanded) "Hide" else "Show", color = PosColors.Orange, style = MaterialTheme.typography.labelLarge)
                        }
                        if (expanded) {
                            Spacer(Modifier.height(10.dp))
                            TopicBody(topic)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopicBody(topic: HelpTopic) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        topic.steps.forEachIndexed { i, step ->
            Row {
                Text("${i + 1}.", Modifier.width(26.dp), color = PosColors.Orange, fontWeight = FontWeight.SemiBold)
                Text(step, style = MaterialTheme.typography.bodyMedium)
            }
        }
        topic.tips.forEach { Text("Tip: $it", style = MaterialTheme.typography.bodySmall, color = PosColors.Muted) }
    }
}

/** "?" help for the screen you're on. */
@Composable
fun ScreenHelpDialog(screen: Screen, onOpenAllHelp: () -> Unit, onDismiss: () -> Unit) {
    val topic = HelpContent.forScreen(screen)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(topic?.title ?: screen.label) },
        text = {
            Column(Modifier.widthIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                if (topic == null) Text("Open Help for step-by-step guides.")
                else {
                    Text(topic.purpose, color = PosColors.Muted)
                    Spacer(Modifier.height(10.dp))
                    TopicBody(topic)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Got it") } },
        dismissButton = { TextButton(onClick = { onDismiss(); onOpenAllHelp() }) { Text("All help topics") } },
        containerColor = Color.White,
    )
}
