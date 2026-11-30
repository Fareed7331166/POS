package com.easypos.ui.settings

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
import com.easypos.AppContainer
import com.easypos.LocalAppContainer
import com.easypos.model.StoreSettings
import com.easypos.print.Align
import com.easypos.print.ReceiptDoc
import com.easypos.print.ReceiptLine
import com.easypos.ui.components.BaseViewModel
import com.easypos.ui.components.CollectMessages
import com.easypos.ui.components.PillGroup
import com.easypos.ui.components.PosCard
import com.easypos.ui.components.PosTextField
import com.easypos.ui.components.PrimaryButton
import com.easypos.ui.components.ScreenHeader
import com.easypos.ui.theme.PosColors
import com.easypos.util.fmt2
import com.easypos.util.formatDateTime
import com.easypos.util.nowMillis
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsViewModel(private val c: AppContainer) : BaseViewModel() {
    private val _settings = MutableStateFlow<StoreSettings?>(null)
    val settings: StateFlow<StoreSettings?> = _settings.asStateFlow()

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
        storeName = storeName.trim().ifBlank { "Easy POS" }, tagline = tagline.trim(), address = address.trim(),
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
    }
}
