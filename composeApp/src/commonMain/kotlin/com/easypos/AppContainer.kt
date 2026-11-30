package com.easypos

import androidx.compose.runtime.staticCompositionLocalOf
import com.easypos.data.AuthRepository
import com.easypos.data.CustomerRepository
import com.easypos.data.InventoryRepository
import com.easypos.data.KitchenRepository
import com.easypos.data.MenuRepository
import com.easypos.data.OrderRepository
import com.easypos.data.SettingsRepository
import com.easypos.data.Writes
import com.easypos.platform.FileSaver
import com.easypos.platform.ReceiptPrinter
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

    /** Email of the signed-in staff member; stamped on orders and stock movements. */
    var userEmail: String = ""
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }
