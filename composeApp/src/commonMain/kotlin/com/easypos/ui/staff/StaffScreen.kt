package com.easypos.ui.staff

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.easypos.AppContainer
import com.easypos.LocalAppContainer
import com.easypos.model.Role
import com.easypos.model.StaffMember
import com.easypos.ui.components.BaseViewModel
import com.easypos.ui.components.CellText
import com.easypos.ui.components.Col
import com.easypos.ui.components.CollectMessages
import com.easypos.ui.components.DataTable
import com.easypos.ui.components.EmptyState
import com.easypos.ui.components.FormDialog
import com.easypos.ui.components.PillGroup
import com.easypos.ui.components.PosCard
import com.easypos.ui.components.PosTextField
import com.easypos.ui.components.ScreenHeader
import com.easypos.ui.components.StatusChip
import com.easypos.ui.theme.PosColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class StaffViewModel(private val c: AppContainer) : BaseViewModel() {
    private val _staff = MutableStateFlow<List<StaffMember>>(emptyList())
    val staff: StateFlow<List<StaffMember>> = _staff.asStateFlow()
    val myEmail get() = c.userEmail

    init { c.staff.all().collectInto { _staff.value = it } }

    fun save(m: StaffMember) {
        val isMe = m.email.equals(c.userEmail, true)
        if (isMe && (m.role != Role.ADMIN || !m.active)) { toast("You can't remove your own admin access. Ask another admin."); return }
        c.staff.update(m.copy(name = m.name.trim()))
        toast("${m.displayName}: ${if (m.active) m.role.label else "deactivated"}")
    }
}

@Composable
fun StaffScreen() {
    val c = LocalAppContainer.current
    val vm = viewModel { StaffViewModel(c) }
    val staff by vm.staff.collectAsState()
    CollectMessages(vm.messages)
    var editing by remember { mutableStateOf<StaffMember?>(null) }
    val pending = staff.count { it.role == Role.PENDING }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenHeader(
            "Staff",
            "New people sign up on their own device, then appear here. Give them a role to let them in." +
                if (pending > 0) "  $pending waiting." else "",
        )
        PosCard(Modifier.fillMaxWidth().weight(1f)) {
            DataTable(
                rows = staff, key = { it.uid }, modifier = Modifier.fillMaxSize(), minWidth = 640.dp, onRowClick = { editing = it },
                empty = { EmptyState("No staff yet", "Accounts appear here after people sign up.") },
                columns = listOf(
                    Col("Name", 1.3f) { CellText(it.displayName + if (it.email.equals(vm.myEmail, true)) " (you)" else "", bold = true) },
                    Col("Email", 1.6f) { CellText(it.email, muted = true) },
                    Col("Role", 1f) {
                        when {
                            !it.active -> StatusChip("Deactivated", PosColors.Danger, PosColors.DangerSoft)
                            it.role == Role.PENDING -> StatusChip("Needs a role", PosColors.Amber, PosColors.AmberSoft)
                            it.role == Role.ADMIN -> StatusChip("Admin", PosColors.Orange, PosColors.OrangeSoft)
                            else -> StatusChip(it.role.label, PosColors.Green, PosColors.GreenSoft)
                        }
                    },
                ),
            )
        }
        PosCard(Modifier.fillMaxWidth(), padding = 14.dp) {
            Text("What each role can do", style = MaterialTheme.typography.titleSmall)
            listOf(
                "Admin: everything, including products, inventory, stations, settings, staff and voids.",
                "Cashier: take orders and payments, open bills, orders, customers, kitchen view, end of day.",
                "Order taker: take orders and send them to the kitchen, add items to open bills, see what's ready.",
                "Kitchen: the kitchen screen only.",
            ).forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = PosColors.Muted) }
        }
    }

    editing?.let { member ->
        var name by remember(member) { mutableStateOf(member.name) }
        var role by remember(member) { mutableStateOf(if (member.role == Role.PENDING) Role.ORDER_TAKER else member.role) }
        var active by remember(member) { mutableStateOf(member.active) }
        FormDialog(
            title = member.email,
            onDismiss = { editing = null },
            confirmText = "Save",
            onConfirm = { vm.save(member.copy(name = name, role = role, active = active)); editing = null },
        ) {
            PosTextField(name, { name = it }, "Display name", Modifier.fillMaxWidth())
            Text("Role", style = MaterialTheme.typography.labelMedium, color = PosColors.Muted)
            PillGroup(listOf(Role.ADMIN, Role.CASHIER, Role.ORDER_TAKER, Role.KITCHEN), role, { it.label }, { role = it })
            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Can sign in", Modifier.weight(1f))
                Switch(checked = active, onCheckedChange = { active = it })
            }
        }
    }
}
