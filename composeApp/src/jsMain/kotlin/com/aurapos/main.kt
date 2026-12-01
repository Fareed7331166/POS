package com.aurapos

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.aurapos.platform.WebFileSaver
import com.aurapos.platform.WebReceiptPrinter
import dev.gitlive.firebase.Firebase
import dev.gitlive.firebase.FirebaseOptions
import dev.gitlive.firebase.initialize

/**
 * Web Firebase config: Firebase console > Project settings > Your apps > Web app.
 * These values are not secrets; Firestore security rules protect your data.
 */
private val firebaseOptions = FirebaseOptions(
    applicationId = "1:1023869512582:web:ac58b6de7723039ea89a07",
    apiKey = "AIzaSyAboj34n4OCOw9qci_L9jR_AvPsqPXueuY",
    projectId = "aurapos-6923",
    authDomain = "aurapos-6923.firebaseapp.com",
    storageBucket = "aurapos-6923.firebasestorage.app",
    gcmSenderId = "1023869512582"
)
@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    Firebase.initialize(options = firebaseOptions)
    val container = AppContainer(WebFileSaver(), WebReceiptPrinter())
    ComposeViewport { App(container) }
}
