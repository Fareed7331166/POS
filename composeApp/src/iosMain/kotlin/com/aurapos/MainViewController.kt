package com.aurapos

import androidx.compose.ui.window.ComposeUIViewController
import com.aurapos.platform.IosFileSaver
import com.aurapos.platform.IosReceiptPrinter

private val container by lazy { AppContainer(IosFileSaver(), IosReceiptPrinter()) }

/** Called from SwiftUI. FirebaseApp.configure() must run first (see iosApp/iosApp/iOSApp.swift). */
fun MainViewController() = ComposeUIViewController { App(container) }
