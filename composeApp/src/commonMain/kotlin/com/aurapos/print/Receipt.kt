package com.aurapos.print

import com.aurapos.model.KitchenTicket
import com.aurapos.model.Order
import com.aurapos.model.OrderStatus
import com.aurapos.model.StoreSettings
import com.aurapos.model.ZReport
import com.aurapos.util.fmt2
import com.aurapos.util.formatDate
import com.aurapos.util.formatDateTime
import com.aurapos.util.formatTime
import com.aurapos.util.money

enum class Align { LEFT, CENTER, RIGHT }

data class ReceiptLine(val text: String, val align: Align = Align.LEFT, val bold: Boolean = false, val large: Boolean = false)

/** Printer-independent receipt: rendered as ESC/POS on Android/iOS and as HTML on the web. */
data class ReceiptDoc(val title: String, val lines: List<ReceiptLine>)

/* Display-width aware helpers (CJK characters take two columns on thermal printers). Adapted from ComposeXPOS. */
private fun isWide(ch: Char): Boolean = ch.code.let {
    it in 0x1100..0x11FF || it in 0x2E80..0xA4CF || it in 0xAC00..0xD7A3 || it in 0xF900..0xFAFF ||
        it in 0xFE30..0xFE6F || it in 0xFF00..0xFF60 || it in 0xFFE0..0xFFE6
}

fun displayWidth(text: String): Int = text.sumOf { if (isWide(it)) 2 else 1 }

fun truncate(text: String, max: Int): String {
    val sb = StringBuilder()
    var w = 0
    for (ch in text) {
        val cw = if (isWide(ch)) 2 else 1
        if (w + cw > max) break
        sb.append(ch); w += cw
    }
    return sb.toString()
}

fun twoColumns(left: String, right: String, width: Int): String {
    val r = truncate(right, width)
    val l = truncate(left, (width - displayWidth(r) - 1).coerceAtLeast(0))
    return l + " ".repeat((width - displayWidth(l) - displayWidth(r)).coerceAtLeast(1)) + r
}

fun wrap(text: String, width: Int): List<String> {
    val out = mutableListOf<String>()
    var line = ""
    for (word in text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }) {
        val candidate = if (line.isEmpty()) word else "$line $word"
        if (displayWidth(candidate) <= width) line = candidate
        else {
            if (line.isNotEmpty()) out += line
            var rest = word
            while (displayWidth(rest) > width) { val part = truncate(rest, width); out += part; rest = rest.drop(part.length) }
            line = rest
        }
    }
    if (line.isNotEmpty()) out += line
    return out
}

object ReceiptBuilder {

    fun forOrder(order: Order, s: StoreSettings, title: String = "Receipt"): ReceiptDoc {
        val w = s.paperWidth.coerceIn(24, 64)
        val dash = "-".repeat(w)
        val lines = buildList {
            add(ReceiptLine(s.storeName, Align.CENTER, bold = true, large = true))
            if (s.tagline.isNotBlank()) add(ReceiptLine(s.tagline, Align.CENTER))
            wrap(s.address, w).forEach { add(ReceiptLine(it, Align.CENTER)) }
            listOf(s.phone, s.email).filter { it.isNotBlank() }.forEach { add(ReceiptLine(it, Align.CENTER)) }
            add(ReceiptLine(dash))
            add(ReceiptLine(title.uppercase(), Align.CENTER, bold = true))
            if (order.status == OrderStatus.VOIDED) add(ReceiptLine("*** VOIDED ***", Align.CENTER, bold = true))
            if (order.orderNo.isNotBlank()) add(ReceiptLine(twoColumns("Order", "#${order.orderNo}", w)))
            if (order.createdAt > 0) add(ReceiptLine(twoColumns("Date", order.createdAt.formatDateTime(), w)))
            add(ReceiptLine(twoColumns("Type", order.type.label + (order.tableNo?.let { " / Table $it" } ?: ""), w)))
            add(ReceiptLine(twoColumns("Customer", order.customerName, w)))
            if (order.createdBy.isNotBlank()) add(ReceiptLine(twoColumns("Cashier", order.createdBy.substringBefore('@'), w)))
            add(ReceiptLine(dash))
            order.items.forEach { item ->
                wrap(item.displayName, w).forEach { add(ReceiptLine(it)) }
                add(ReceiptLine(twoColumns("  ${item.quantity} x ${item.unitPrice.money()}", item.lineTotal.money(), w)))
            }
            add(ReceiptLine(dash))
            add(ReceiptLine(twoColumns("Subtotal", order.subtotal.money(), w)))
            if (order.discount > 0) add(ReceiptLine(twoColumns("Discount", "-" + order.discount.money(), w)))
            if (order.tax > 0) add(ReceiptLine(twoColumns("Tax (${order.taxPercent.fmt2()}%)", order.tax.money(), w)))
            add(ReceiptLine(twoColumns("TOTAL", order.total.money(), w), bold = true))
            if (order.amountPaid > 0) {
                add(ReceiptLine(twoColumns("Paid (${order.paymentMethod.label})", order.amountPaid.money(), w)))
                if (order.change > 0) add(ReceiptLine(twoColumns("Change", order.change.money(), w)))
            }
            add(ReceiptLine(dash))
            wrap(s.receiptFooter, w).forEach { add(ReceiptLine(it, Align.CENTER)) }
        }
        return ReceiptDoc(title, lines)
    }

    /** Kitchen order ticket (KOT): large order number, no prices. */
    fun kitchenTicket(t: KitchenTicket, s: StoreSettings): ReceiptDoc {
        val w = s.paperWidth.coerceIn(24, 64)
        val lines = buildList {
            add(ReceiptLine(t.stationName.uppercase(), Align.CENTER, bold = true))
            add(ReceiptLine("#${t.shortNo}", Align.CENTER, bold = true, large = true))
            add(ReceiptLine(t.type.label + (t.tableNo?.let { "  TABLE $it" } ?: ""), Align.CENTER, bold = true, large = true))
            add(ReceiptLine(twoColumns("Order #${t.orderNo}", t.createdAt.formatTime(), w)))
            if (t.customerName.isNotBlank()) add(ReceiptLine(t.customerName))
            add(ReceiptLine("=".repeat(w)))
            t.items.forEach { item ->
                wrap("${item.quantity} x ${item.displayName}", w / 2).forEach { add(ReceiptLine(it, bold = true, large = true)) }
                if (item.note.isNotBlank()) wrap(">> ${item.note}", w).forEach { add(ReceiptLine(it, bold = true)) }
            }
            add(ReceiptLine("=".repeat(w)))
        }
        return ReceiptDoc("KOT #${t.shortNo}", lines)
    }

    fun zReport(r: ZReport, s: StoreSettings): ReceiptDoc {
        val w = s.paperWidth.coerceIn(24, 64)
        val dash = "-".repeat(w)
        val lines = buildList {
            add(ReceiptLine(s.storeName, Align.CENTER, bold = true, large = true))
            add(ReceiptLine("END OF DAY (Z) REPORT", Align.CENTER, bold = true))
            add(ReceiptLine(r.dayStart.formatDate(), Align.CENTER))
            add(ReceiptLine(dash))
            add(ReceiptLine(twoColumns("Orders", r.ordersCount.toString(), w)))
            add(ReceiptLine(twoColumns("Gross sales", r.grossSales.money(), w)))
            add(ReceiptLine(twoColumns("Discounts", r.discounts.money(), w)))
            add(ReceiptLine(twoColumns("Tax", r.tax.money(), w)))
            add(ReceiptLine(twoColumns("NET SALES", r.netSales.money(), w), bold = true))
            add(ReceiptLine(twoColumns("Voided (${r.voidedCount})", r.voidedAmount.money(), w)))
            add(ReceiptLine(dash))
            r.byPayment.forEach { (m, v) -> add(ReceiptLine(twoColumns(m.label, v.money(), w))) }
            add(ReceiptLine(dash))
            r.byType.forEach { (t, v) -> add(ReceiptLine(twoColumns(t.label, v.money(), w))) }
            add(ReceiptLine(dash))
            r.topItems.forEach { (name, qty) -> add(ReceiptLine(twoColumns(name, "x$qty", w))) }
        }
        return ReceiptDoc("Z report", lines)
    }
}

/** ESC/POS byte encoder for 58/80mm thermal printers. Non-ASCII characters print as '?'. */
object EscPos {
    fun encode(doc: ReceiptDoc): ByteArray {
        val out = ArrayList<Byte>(4096)
        fun cmd(vararg b: Int) = b.forEach { out += it.toByte() }
        cmd(0x1B, 0x40) // init
        doc.lines.forEach { line ->
            cmd(0x1B, 0x61, when (line.align) { Align.LEFT -> 0; Align.CENTER -> 1; Align.RIGHT -> 2 })
            cmd(0x1B, 0x45, if (line.bold) 1 else 0)
            cmd(0x1D, 0x21, if (line.large) 0x11 else 0x00)
            line.text.forEach { ch -> out += (if (ch.code in 32..126) ch.code else '?'.code).toByte() }
            cmd(0x0A)
        }
        cmd(0x1B, 0x64, 4)          // feed 4 lines
        cmd(0x1D, 0x56, 0x42, 0x00) // partial cut
        return out.toByteArray()
    }
}
