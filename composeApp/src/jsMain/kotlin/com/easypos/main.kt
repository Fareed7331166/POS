package com.easypos

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.easypos.platform.WebFileSaver
import com.easypos.platform.WebReceiptPrinter
import dev.gitlive.firebase.Firebase
import dev.gitlive.firebase.FirebaseOptions
import dev.gitlive.firebase.initialize

/**
 * Web Firebase config: Firebase console > Project settings > Your apps > Web app.
 * These values are not secrets; Firestore security rules protect your data.
 */
private val firebaseOptions = FirebaseOptions(
    applicationId = "YOUR_WEB_APP_ID",
    apiKey = "YOUR_API_KEY",
    projectId = "YOUR_PROJECT_ID",
    authDomain = "YOUR_PROJECT_ID.firebaseapp.com",
    storageBucket = "YOUR_PROJECT_ID.appspot.com",
    gcmSenderId = "YOUR_SENDER_ID",
)

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    Firebase.initialize(options = firebaseOptions)
    val container = AppContainer(WebFileSaver(), WebReceiptPrinter())
    ComposeViewport { App(container) }
}
