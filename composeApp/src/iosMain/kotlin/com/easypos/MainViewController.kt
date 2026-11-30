package com.easypos

import androidx.compose.ui.window.ComposeUIViewController
import com.easypos.platform.IosFileSaver
import com.easypos.platform.IosReceiptPrinter

private val container by lazy { AppContainer(IosFileSaver(), IosReceiptPrinter()) }

/** Called from SwiftUI. FirebaseApp.configure() must run first (see iosApp/iosApp/iOSApp.swift). */
fun MainViewController() = ComposeUIViewController { App(container) }
