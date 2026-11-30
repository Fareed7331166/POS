package com.aurapos.ui.staff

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
import com.aurapos.AppContainer
import com.aurapos.LocalAppContainer
import com.aurapos.model.Role
import com.aurapos.model.StaffMember
import com.aurapos.ui.components.BaseViewModel
import com.aurapos.ui.components.CellText
import com.aurapos.ui.components.Col
import com.aurapos.ui.components.CollectMessages
import com.aurapos.ui.components.DataTable
import com.aurapos.ui.components.EmptyState
import com.aurapos.ui.components.FormDialog
import com.aurapos.ui.components.PillGroup
import com.aurapos.ui.components.PosCard
import com.aurapos.ui.components.PosTextField
import com.aurapos.ui.components.ScreenHeader
import com.aurapos.ui.components.StatusChip
import com.aurapos.ui.components.PrimaryButton
import com.aurapos.util.formatDateTime
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.TextButton
import com.aurapos.ui.theme.PosColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class StaffViewModel(private val c: AppContainer) : BaseViewModel() {
    private val _staff = MutableStateFlow<List<StaffMember>>(emptyList())
    val staff: StateFlow<List<StaffMember>> = _staff.asStateFlow()
    val myEmail get() = c.userEmail

    init { c.staff.all().collectInto { _staff.value = it } }

    var creating by mutableStateOf(false)
        private set

    /** Creates the Firebase login and the Firestore role in one step. */
    fun create(name: String, email: String, password: String, role: Role, onDone: () -> Unit) {
        if (name.isBlank() || email.isBlank()) { toast("Enter a name and email."); return }
        if (password.length < 6) { toast("Use a password of at least 6 characters."); return }
        creating = true
        launchSafe {
            try {
                val m = c.staff.createStaff(email, password, name, role, c.userEmail)
                toast("${m.displayName} can now sign in as ${role.label}. Share the email and password with them.")
                onDone()
            } finally {
                creating = false
            }
        }
    }

    fun sendReset(m: StaffMember) = launchSafe { c.auth.sendPasswordReset(m.email); toast("Password reset email sent to ${m.email}") }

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
    var adding by remember { mutableStateOf(false) }
    val pending = staff.count { it.role == Role.PENDING }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenHeader(
            "Staff",
            "Logins live in Firebase Authentication; roles live in Firestore (staff collection)." +
                if (pending > 0) "  $pending waiting for a role." else "",
        ) { PrimaryButton("Add staff", { adding = true }, color = PosColors.Green) }
        PosCard(Modifier.fillMaxWidth().weight(1f)) {
            DataTable(
                rows = staff, key = { it.uid }, modifier = Modifier.fillMaxSize(), minWidth = 640.dp, onRowClick = { editing = it },
                empty = { EmptyState("No staff yet", "Accounts appear here after people sign up.") },
                columns = listOf(
                    Col("Name", 1.3f) { CellText(it.displayName + if (it.email.equals(vm.myEmail, true)) " (you)" else "", bold = true) },
                    Col("Email", 1.6f) { CellText(it.email, muted = true) },
                    Col("Last sign-in", 1.1f) { CellText(it.lastLoginAt?.formatDateTime() ?: "Never", muted = true) },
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
            TextButton(onClick = { vm.sendReset(member) }) { Text("Send password reset email") }
        }
    }

    if (adding) {
        var name by remember { mutableStateOf("") }
        var email by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        var role by remember { mutableStateOf(Role.ORDER_TAKER) }
        FormDialog(
            title = "Add staff",
            onDismiss = { adding = false },
            confirmText = if (vm.creating) "Creating..." else "Create login",
            onConfirm = { vm.create(name, email, password, role) { adding = false } },
            confirmEnabled = !vm.creating,
        ) {
            Text(
                "Creates their Firebase login and saves their role in Firestore. You stay signed in.",
                style = MaterialTheme.typography.bodySmall, color = PosColors.Muted,
            )
            PosTextField(name, { name = it }, "Name", Modifier.fillMaxWidth())
            PosTextField(email, { email = it }, "Email (their username)", Modifier.fillMaxWidth(), KeyboardType.Email)
            PosTextField(password, { password = it }, "Temporary password (6+ characters)", Modifier.fillMaxWidth(), KeyboardType.Password)
            Text("Role", style = MaterialTheme.typography.labelMedium, color = PosColors.Muted)
            PillGroup(listOf(Role.CASHIER, Role.ORDER_TAKER, Role.KITCHEN, Role.ADMIN), role, { it.label }, { role = it })
        }
    }
}
