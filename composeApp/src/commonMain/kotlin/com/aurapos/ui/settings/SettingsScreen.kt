package com.aurapos.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aurapos.AppContainer
import com.aurapos.LocalAppContainer
import com.aurapos.export.ExcelExports
import com.aurapos.export.XLSX_MIME
import com.aurapos.model.CloudFile
import com.aurapos.model.MediaFile
import com.aurapos.model.StoreSettings
import com.aurapos.util.formatDate
import com.aurapos.util.formatTime
import com.aurapos.util.startOfDay
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import com.aurapos.print.Align
import com.aurapos.print.ReceiptDoc
import com.aurapos.print.ReceiptLine
import com.aurapos.ui.components.BaseViewModel
import com.aurapos.ui.components.CollectMessages
import com.aurapos.ui.components.PillGroup
import com.aurapos.ui.components.PosCard
import com.aurapos.ui.components.PosTextField
import com.aurapos.ui.components.PrimaryButton
import com.aurapos.ui.components.ScreenHeader
import com.aurapos.ui.theme.PosColors
import com.aurapos.util.fmt2
import com.aurapos.util.formatDateTime
import com.aurapos.util.nowMillis
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsViewModel(private val c: AppContainer) : BaseViewModel() {
    private val _settings = MutableStateFlow<StoreSettings?>(null)
    val settings: StateFlow<StoreSettings?> = _settings.asStateFlow()

    /* ---- Firebase Storage: cloud copies of exports and backups ---- */
    private val _files = MutableStateFlow<List<CloudFile>>(emptyList())
    val files: StateFlow<List<CloudFile>> = _files.asStateFlow()
    var cloudBusy by mutableStateOf(false)
        private set

    fun refreshFiles() = launchSafe {
        cloudBusy = true
        try { _files.value = c.cloud.list("exports/") } finally { cloudBusy = false }
    }

    fun downloadFile(f: CloudFile) = launchSafe {
        c.fileSaver.save(f.name, c.cloud.download(f.path), XLSX_MIME)
    }

    fun deleteFile(f: CloudFile) = launchSafe {
        c.cloud.delete(f.path)
        c.media.remove(f.path)
        _files.value = _files.value - f
        toast("${f.name} deleted from the cloud")
    }

    /** Builds one workbook with the last 30 days of orders and all other data, and stores it in Firebase Storage. */
    fun backUpNow() = launchSafe {
        cloudBusy = true
        try {
            val bytes = ExcelExports.fullBackup(
                orders = c.orders.fetch(startOfDay(30)),
                customers = c.customers.customers().first(),
                inventory = c.inventory.items().first(),
                movements = c.inventory.movements().first(),
                categories = c.menu.categories().first(),
                products = c.menu.products().first(),
            )
            val name = "backup_${nowMillis().formatDate()}_${nowMillis().formatTime().replace(":", "")}.xlsx"
            val path = "exports/${nowMillis().formatDate()}/$name"
            val url = c.cloud.upload(path, bytes, XLSX_MIME)
            c.media.record(MediaFile(path = path, url = url, contentType = XLSX_MIME, sizeBytes = bytes.size.toLong(), kind = "export", uploadedAt = nowMillis(), uploadedBy = c.userEmail))
            toast("Backup saved to the cloud: $name")
            _files.value = c.cloud.list("exports/")
        } finally {
            cloudBusy = false
        }
    }

    init { c.settings.settings().collectInto { _settings.value = it } }

    fun save(s: StoreSettings) { c.settings.save(s); toast("Settings saved") }

    fun testPrint(s: StoreSettings) = launchSafe {
        val doc = ReceiptDoc(
            "Test", listOf(
                ReceiptLine(s.storeName, Align.CENTER, bold = true, large = true),
                ReceiptLine("Printer test", Align.CENTER),
                ReceiptLine(nowMillis().formatDateTime(), Align.CENTER),
                ReceiptLine("-".repeat(s.paperWidth)),
                ReceiptLine("If you can read this, printing works."),
            ),
        )
        c.printer.print(doc, s)
        toast("Test page sent to printer")
    }
}

@Composable
fun SettingsScreen() {
    val c = LocalAppContainer.current
    val vm = viewModel { SettingsViewModel(c) }
    val loaded by vm.settings.collectAsState()
    CollectMessages(vm.messages)

    val current = loaded ?: return
    var storeName by remember(current) { mutableStateOf(current.storeName) }
    var tagline by remember(current) { mutableStateOf(current.tagline) }
    var address by remember(current) { mutableStateOf(current.address) }
    var phone by remember(current) { mutableStateOf(current.phone) }
    var email by remember(current) { mutableStateOf(current.email) }
    var currency by remember(current) { mutableStateOf(current.currencySymbol) }
    var tax by remember(current) { mutableStateOf(current.taxPercent.fmt2()) }
    var printerIp by remember(current) { mutableStateOf(current.printerIp) }
    var printerPort by remember(current) { mutableStateOf(current.printerPort.toString()) }
    var paperWidth by remember(current) { mutableStateOf(current.paperWidth) }
    var footer by remember(current) { mutableStateOf(current.receiptFooter) }

    fun build() = current.copy(
        storeName = storeName.trim().ifBlank { "AURA POS" }, tagline = tagline.trim(), address = address.trim(),
        phone = phone.trim(), email = email.trim(), currencySymbol = currency.trim().ifBlank { "Rs" },
        taxPercent = tax.toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: 0.0,
        printerIp = printerIp.trim(), printerPort = printerPort.toIntOrNull() ?: 9100,
        paperWidth = paperWidth, receiptFooter = footer.trim(),
    )

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenHeader("Settings", "Shared by every device signed in to this store.") {
            PrimaryButton("Save changes", { vm.save(build()) })
        }
        PosCard(Modifier.fillMaxWidth().widthIn(max = 760.dp), padding = 16.dp) {
            Text("Store", style = MaterialTheme.typography.titleMedium)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosTextField(storeName, { storeName = it }, "Store name", Modifier.fillMaxWidth())
                PosTextField(tagline, { tagline = it }, "Tagline", Modifier.fillMaxWidth())
                PosTextField(address, { address = it }, "Address", Modifier.fillMaxWidth(), singleLine = false)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosTextField(phone, { phone = it }, "Phone", Modifier.weight(1f), KeyboardType.Phone)
                    PosTextField(email, { email = it }, "Email", Modifier.weight(1f), KeyboardType.Email)
                }
            }
        }
        PosCard(Modifier.fillMaxWidth().widthIn(max = 760.dp), padding = 16.dp) {
            Text("Money and tax", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PosTextField(currency, { currency = it.take(4) }, "Currency symbol", Modifier.weight(1f))
                PosTextField(
                    tax, { tax = it }, "Tax rate (%)", Modifier.weight(1f), KeyboardType.Decimal,
                    supportingText = "Use the rate your tax authority currently sets for your business.",
                )
            }
        }
        PosCard(Modifier.fillMaxWidth().widthIn(max = 760.dp), padding = 16.dp) {
            Text("Receipt printer", style = MaterialTheme.typography.titleMedium)
            Text(
                "Android and iOS print to a network (LAN) ESC/POS printer. The web app opens the browser's print dialog.",
                style = MaterialTheme.typography.bodySmall, color = PosColors.Muted,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosTextField(printerIp, { printerIp = it }, "Printer IP address", Modifier.weight(2f), KeyboardType.Uri)
                    PosTextField(printerPort, { printerPort = it.filter(Char::isDigit) }, "Port", Modifier.weight(1f), KeyboardType.Number)
                }
                Text("Paper width", style = MaterialTheme.typography.labelMedium, color = PosColors.Muted)
                PillGroup(listOf(48, 32), paperWidth, { if (it == 48) "80 mm" else "58 mm" }, { paperWidth = it })
                PosTextField(footer, { footer = it }, "Receipt footer", Modifier.fillMaxWidth())
                OutlinedButton(onClick = { vm.testPrint(build()) }) { Text("Print test page") }
            }
        }
        CloudCard(vm)
    }
}

@Composable
private fun CloudCard(vm: SettingsViewModel) {
    val files by vm.files.collectAsState()
    LaunchedEffect(Unit) { vm.refreshFiles() }
    PosCard(Modifier.fillMaxWidth().widthIn(max = 760.dp), padding = 16.dp) {
        Text("Cloud backups (Firebase Storage)", style = MaterialTheme.typography.titleMedium)
        Text(
            "Every Excel export is also saved here, so you can download it on any device. " +
                "Orders, menu, kitchen and stock already sync live through Firestore.",
            style = MaterialTheme.typography.bodySmall, color = PosColors.Muted,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            PrimaryButton(if (vm.cloudBusy) "Working..." else "Back up everything now", vm::backUpNow, enabled = !vm.cloudBusy, color = PosColors.Green)
            OutlinedButton(onClick = vm::refreshFiles, enabled = !vm.cloudBusy) { Text("Refresh") }
        }
        if (files.isEmpty()) Text(if (vm.cloudBusy) "Loading..." else "No cloud files yet.", color = PosColors.Muted)
        files.take(50).forEach { f ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(f.name, style = MaterialTheme.typography.bodyMedium)
                    Text(f.folder.substringAfter("exports/"), style = MaterialTheme.typography.bodySmall, color = PosColors.Muted)
                }
                TextButton(onClick = { vm.downloadFile(f) }) { Text("Download") }
                TextButton(onClick = { vm.deleteFile(f) }) { Text("Delete", color = PosColors.Danger) }
            }
            HorizontalDivider(color = PosColors.Border)
        }
    }
}
