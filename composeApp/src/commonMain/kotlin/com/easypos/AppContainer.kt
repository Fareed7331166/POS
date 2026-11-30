package com.easypos

import androidx.compose.runtime.staticCompositionLocalOf
import com.easypos.data.AuthRepository
import com.easypos.data.CloudStorage
import com.easypos.data.CustomerRepository
import com.easypos.data.InventoryRepository
import com.easypos.data.KitchenRepository
import com.easypos.data.MenuRepository
import com.easypos.data.OrderRepository
import com.easypos.data.SettingsRepository
import com.easypos.data.StaffRepository
import com.easypos.data.Writes
import com.easypos.platform.FileSaver
import com.easypos.platform.ReceiptPrinter
import com.easypos.export.XLSX_MIME
import com.easypos.model.Role
import com.easypos.util.formatDate
import com.easypos.util.nowMillis
import dev.gitlive.firebase.Firebase
import dev.gitlive.firebase.auth.auth
import dev.gitlive.firebase.firestore.firestore
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/** Manual dependency container. Each platform entry point creates one with its own FileSaver/ReceiptPrinter. */
class AppContainer(val fileSaver: FileSaver, val printer: ReceiptPrinter) {
    private val _syncErrors = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val syncErrors: SharedFlow<String> = _syncErrors

    private val writes = Writes { e -> _syncErrors.tryEmit("Couldn't save to the cloud: ${e.message ?: "unknown error"}") }
    private val db by lazy { Firebase.firestore }

    val auth by lazy { AuthRepository(Firebase.auth) }
    val menu by lazy { MenuRepository(db, writes) }
    val orders by lazy { OrderRepository(db, writes) }
    val customers by lazy { CustomerRepository(db, writes) }
    val inventory by lazy { InventoryRepository(db, writes) }
    val settings by lazy { SettingsRepository(db, writes) }
    val kitchen by lazy { KitchenRepository(db, writes) }
    val staff by lazy { StaffRepository(db, writes) }
    val cloud by lazy { CloudStorage(Firebase.auth) }

    /** Email of the signed-in staff member; stamped on orders and stock movements. */
    var userEmail: String = ""
    var role: Role = Role.PENDING
    /** Name typed on the sign-up form, used when the staff profile is created. */
    var pendingName: String = ""

    /**
     * Saves an Excel file on this device and keeps a copy in Firebase Storage
     * (exports/yyyy-MM-dd/...), so it can be downloaded later from any device in Settings.
     */
    suspend fun export(fileName: String, bytes: ByteArray): String {
        fileSaver.save(fileName, bytes, XLSX_MIME)
        if (!role.canExport) return "Exported $fileName"
        return try {
            cloud.upload("exports/${nowMillis().formatDate()}/$fileName", bytes, XLSX_MIME)
            "Exported $fileName and backed it up to the cloud"
        } catch (e: Throwable) {
            "Exported $fileName (cloud backup failed: ${e.message})"
        }
    }
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }
