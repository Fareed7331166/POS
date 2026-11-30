package com.aurapos.export

import com.aurapos.model.Category
import com.aurapos.model.Customer
import com.aurapos.model.InventoryItem
import com.aurapos.model.KitchenTicket
import com.aurapos.model.TicketStatus
import com.aurapos.model.Order
import com.aurapos.model.Product
import com.aurapos.model.StockMovement
import com.aurapos.model.ZReport
import com.aurapos.util.formatDate
import com.aurapos.util.fmt2
import com.aurapos.util.formatDateTime
import com.aurapos.util.formatTime
import com.aurapos.util.nowMillis

object ExcelExports {

    fun fileName(prefix: String) = "${prefix}_${nowMillis().formatDate()}.xlsx"

    fun orders(orders: List<Order>): ByteArray = XlsxWriter()
        .sheet(
            "Orders",
            listOf("Order No", "Date", "Type", "Table", "Customer", "Items", "Qty", "Subtotal", "Discount", "Tax", "Total", "Payment", "Paid", "Status", "Cashier"),
            orders.map { o ->
                listOf(
                    txt(o.orderNo), txt(o.createdAt.formatDateTime()), txt(o.type.label), txt(o.tableNo),
                    txt(o.customerName), txt(o.itemSummary), num(o.itemCount), money(o.subtotal), money(o.discount),
                    money(o.tax), money(o.total), txt(o.paymentMethod.label), money(o.amountPaid), txt(o.status.label), txt(o.createdBy),
                )
            },
        )
        .sheet(
            "Order items",
            listOf("Order No", "Date", "Item", "Size", "Qty", "Unit price", "Line total", "Status"),
            orders.flatMap { o ->
                o.items.map { i ->
                    listOf(
                        txt(o.orderNo), txt(o.createdAt.formatDateTime()), txt(i.name), txt(i.size),
                        num(i.quantity), money(i.unitPrice), money(i.lineTotal), txt(o.status.label),
                    )
                }
            },
        )
        .build()

    fun customers(customers: List<Customer>): ByteArray = XlsxWriter()
        .sheet(
            "Customers",
            listOf("Name", "Mobile", "Address", "Orders", "Total spent", "Customer since"),
            customers.map { c ->
                listOf(txt(c.name), txt(c.phone), txt(c.address), num(c.ordersCount), money(c.totalSpent), txt(c.createdAt.formatDate()))
            },
        )
        .build()

    fun inventory(items: List<InventoryItem>, movements: List<StockMovement>): ByteArray {
        val byId = items.associateBy { it.id }
        return XlsxWriter()
            .sheet(
                "Stock",
                listOf("Item", "In stock", "Unit", "Reorder level", "Cost per unit", "Stock value", "Status", "Supplier", "Updated"),
                items.map { i ->
                    listOf(
                        txt(i.name), num(i.quantity), txt(i.unit.base), num(i.reorderLevel),
                        money(i.costPerUnit), money(i.stockValue), txt(if (i.isLow) "Low stock" else "OK"),
                        txt(i.supplier), txt(if (i.updatedAt > 0) i.updatedAt.formatDateTime() else ""),
                    )
                },
            )
            .sheet(
                "Movements",
                listOf("Date", "Item", "Change", "Unit", "Reason", "Note", "By"),
                movements.map { m ->
                    listOf(
                        txt(m.createdAt.formatDateTime()), txt(m.itemName), num(m.change),
                        txt(byId[m.itemId]?.unit?.base ?: ""), txt(m.reason.label), txt(m.note), txt(m.by),
                    )
                },
            )
            .build()
    }

    fun menu(categories: List<Category>, products: List<Product>, inventory: List<InventoryItem>): ByteArray {
        val catName = categories.associate { it.id to it.name }
        val invName = inventory.associate { it.id to "${it.name} (${it.unit.base})" }
        return XlsxWriter()
            .sheet(
                "Products",
                listOf("Product", "Category", "Sub-category", "Price", "Sizes", "Available", "Recipe"),
                products.map { p ->
                    listOf(
                        txt(p.name), txt(catName[p.categoryId]), txt(p.subCategory), money(p.price),
                        txt(p.sizes.joinToString { "${it.name} +${it.priceDelta / 100}" }),
                        txt(if (p.available) "Yes" else "No"),
                        txt(p.recipe.joinToString { "${invName[it.inventoryItemId] ?: "?"}: ${it.quantity}" }),
                    )
                },
            )
            .sheet("Categories", listOf("Category", "Sub-categories", "Sort order"), categories.map {
                listOf(txt(it.name), txt(it.subCategories.joinToString()), num(it.sortOrder))
            })
            .build()
    }

    fun zReport(r: ZReport, orders: List<Order>): ByteArray {
        val summary = buildList {
            add(listOf(txt("Business day"), txt(r.dayStart.formatDate())))
            add(listOf(txt("Orders"), num(r.ordersCount)))
            add(listOf(txt("Gross sales"), money(r.grossSales)))
            add(listOf(txt("Discounts"), money(r.discounts)))
            add(listOf(txt("Tax"), money(r.tax)))
            add(listOf(txt("Net sales"), money(r.netSales)))
            add(listOf(txt("Voided orders"), num(r.voidedCount)))
            add(listOf(txt("Voided amount"), money(r.voidedAmount)))
            r.byPayment.forEach { (m, v) -> add(listOf(txt("Payment: ${m.label}"), money(v))) }
            r.byType.forEach { (t, v) -> add(listOf(txt("Order type: ${t.label}"), money(v))) }
        }
        return XlsxWriter()
            .sheet("Summary", listOf("Metric", "Value"), summary, widths = listOf(28, 18))
            .sheet("Top items", listOf("Item", "Qty sold"), r.topItems.map { listOf(txt(it.first), num(it.second)) })
            .sheet(
                "Orders",
                listOf("Order No", "Time", "Type", "Customer", "Total", "Payment", "Status"),
                orders.map { o ->
                    listOf(
                        txt(o.orderNo), txt(o.createdAt.formatDateTime()), txt(o.type.label), txt(o.customerName),
                        money(o.total), txt(o.paymentMethod.label), txt(o.status.label),
                    )
                },
            )
            .build()
    }

    /** Kitchen tickets with preparation times, plus average prep time per station. */
    fun kitchen(tickets: List<KitchenTicket>): ByteArray {
        val done = tickets.filter { it.status != TicketStatus.CANCELLED }
        val byStation = done.groupBy { it.stationName }.map { (station, list) ->
            val times = list.mapNotNull { it.prepMinutes }
            listOf(
                txt(station), num(list.size), num(times.size),
                txt(if (times.isEmpty()) "" else times.average().fmt2()),
                txt(if (times.isEmpty()) "" else times.max().fmt2()),
            )
        }
        return XlsxWriter()
            .sheet(
                "Tickets",
                listOf("Order No", "Station", "Type", "Table", "Items", "Notes", "Created", "Started", "Ready", "Served", "Prep minutes", "Status"),
                tickets.map { t ->
                    listOf(
                        txt(t.orderNo), txt(t.stationName), txt(t.type.label), txt(t.tableNo),
                        txt(t.items.joinToString(", ") { "${it.quantity} x ${it.displayName}" }),
                        txt(t.items.filter { it.note.isNotBlank() }.joinToString("; ") { "${it.name}: ${it.note}" }),
                        txt(t.createdAt.formatDateTime()), txt(t.startedAt?.formatTime()), txt(t.readyAt?.formatTime()),
                        txt(t.servedAt?.formatTime()), t.prepMinutes?.let { num(it) } ?: txt(""), txt(t.status.label),
                    )
                },
            )
            .sheet("By station", listOf("Station", "Tickets", "Completed", "Avg prep (min)", "Slowest (min)"), byStation)
            .build()
    }

    /** One workbook with everything: used by "Back up now" in Settings. */
    fun fullBackup(
        orders: List<Order>,
        customers: List<Customer>,
        inventory: List<InventoryItem>,
        movements: List<StockMovement>,
        categories: List<Category>,
        products: List<Product>,
    ): ByteArray {
        val writer = XlsxWriter()
        val catName = categories.associate { it.id to it.name }
        writer.sheet("Orders", listOf("Order No", "Date", "Type", "Table", "Customer", "Items", "Total", "Payment", "Status", "Taken by", "Paid by"),
            orders.map { o ->
                listOf(txt(o.orderNo), txt(o.createdAt.formatDateTime()), txt(o.type.label), txt(o.tableNo), txt(o.customerName),
                    txt(o.itemSummary), money(o.total), txt(o.paymentMethod.label), txt(o.status.label), txt(o.createdBy), txt(o.paidBy))
            })
        writer.sheet("Customers", listOf("Name", "Mobile", "Address", "Orders", "Total spent"),
            customers.map { listOf(txt(it.name), txt(it.phone), txt(it.address), num(it.ordersCount), money(it.totalSpent)) })
        writer.sheet("Products", listOf("Product", "Category", "Price", "On sale", "Photo"),
            products.map { listOf(txt(it.name), txt(catName[it.categoryId]), money(it.price), txt(if (it.available) "Yes" else "No"), txt(it.imageUrl)) })
        writer.sheet("Stock", listOf("Item", "In stock", "Unit", "Reorder level", "Value"),
            inventory.map { listOf(txt(it.name), num(it.quantity), txt(it.unit.base), num(it.reorderLevel), money(it.stockValue)) })
        writer.sheet("Stock history", listOf("Date", "Item", "Change", "Reason", "Note"),
            movements.map { listOf(txt(it.createdAt.formatDateTime()), txt(it.itemName), num(it.change), txt(it.reason.label), txt(it.note)) })
        return writer.build()
    }
}
