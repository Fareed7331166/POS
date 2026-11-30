package com.aurapos

import androidx.compose.runtime.staticCompositionLocalOf
import com.aurapos.data.AuthRepository
import com.aurapos.data.CloudStorage
import com.aurapos.data.CustomerRepository
import com.aurapos.data.InventoryRepository
import com.aurapos.data.KitchenRepository
import com.aurapos.data.MediaRepository
import com.aurapos.data.MenuRepository
import com.aurapos.data.OrderRepository
import com.aurapos.data.SettingsRepository
import com.aurapos.data.StaffAccounts
import com.aurapos.data.StaffRepository
import com.aurapos.data.Writes
import com.aurapos.platform.FileSaver
import com.aurapos.platform.ReceiptPrinter
import com.aurapos.export.XLSX_MIME
import com.aurapos.model.MediaFile
import com.aurapos.model.Role
import com.aurapos.util.formatDate
import com.aurapos.util.nowMillis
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
    val staff by lazy { StaffRepository(db, writes, StaffAccounts()) }
    val cloud by lazy { CloudStorage(Firebase.auth) }
    val media by lazy { MediaRepository(db, writes) }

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
            val path = "exports/${nowMillis().formatDate()}/$fileName"
            val url = cloud.upload(path, bytes, XLSX_MIME)
            media.record(MediaFile(path = path, url = url, contentType = XLSX_MIME, sizeBytes = bytes.size.toLong(), kind = "export", uploadedAt = nowMillis(), uploadedBy = userEmail))
            "Exported $fileName and backed it up to the cloud"
        } catch (e: Throwable) {
            "Exported $fileName (cloud backup failed: ${e.message})"
        }
    }
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }
