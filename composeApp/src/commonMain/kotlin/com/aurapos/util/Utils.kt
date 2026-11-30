package com.aurapos.util

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/* ---------- Money: always stored as Long in minor units (paisa / cents) ---------- */

object CurrencyConfig {
    var symbol: String by mutableStateOf("Rs")
}

fun Long.money(symbol: String = CurrencyConfig.symbol): String {
    val negative = this < 0
    val a = abs(this)
    val major = (a / 100).toString().reversed().chunked(3).joinToString(",").reversed()
    val minor = (a % 100).toString().padStart(2, '0')
    return (if (negative) "-" else "") + "$symbol $major.$minor"
}

/** Plain "1234.50" text for edit fields. */
fun Long.plainMajor(): String = "${this / 100}.${(abs(this) % 100).toString().padStart(2, '0')}"

fun Long.toMajor(): Double = this / 100.0

fun parseMoney(text: String): Long? =
    text.trim().replace(",", "").toDoubleOrNull()?.let { (it * 100).roundToLong() }

fun Double.fmt2(): String {
    val scaled = (this * 100).roundToLong()
    val sign = if (scaled < 0) "-" else ""
    val a = abs(scaled)
    return "$sign${a / 100}.${(a % 100).toString().padStart(2, '0')}"
}

/* ---------- Time (kotlinx-datetime 0.7 uses kotlin.time.Clock / Instant) ---------- */

private val zone: TimeZone get() = TimeZone.currentSystemDefault()
private fun Int.p2() = toString().padStart(2, '0')

@OptIn(ExperimentalTime::class)
fun nowMillis(): Long = Clock.System.now().toEpochMilliseconds()

@OptIn(ExperimentalTime::class)
fun Long.toLocal(): LocalDateTime = Instant.fromEpochMilliseconds(this).toLocalDateTime(zone)

fun Long.formatDate(): String = toLocal().let { "${it.year}-${it.month.number.p2()}-${it.day.p2()}" }

fun Long.formatTime(): String = toLocal().let { "${it.hour.p2()}:${it.minute.p2()}" }

fun Long.formatDateTime(): String = "${formatDate()} ${formatTime()}"

/** Start of the local day [daysAgo] days before today (negative = days ahead). */
@OptIn(ExperimentalTime::class)
fun startOfDay(daysAgo: Int = 0): Long =
    Clock.System.todayIn(zone).minus(daysAgo, DateTimeUnit.DAY).atStartOfDayIn(zone).toEpochMilliseconds()

/* ---------- Ids ---------- */

@OptIn(ExperimentalUuidApi::class)
fun newId(): String = Uuid.random().toString()

/** Human-friendly order number, e.g. 261201-4F2A (date + random suffix, safe across terminals). */
fun newOrderNo(now: Long = nowMillis()): String {
    val d = now.toLocal()
    val date = "${(d.year % 100).p2()}${d.month.number.p2()}${d.day.p2()}"
    return "$date-${newId().filter { it.isLetterOrDigit() }.take(4).uppercase()}"
}
