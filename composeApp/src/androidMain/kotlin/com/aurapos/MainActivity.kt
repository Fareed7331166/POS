package com.aurapos

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.aurapos.platform.AndroidFileSaver
import com.aurapos.platform.AndroidReceiptPrinter

/** Firebase is initialised automatically from google-services.json. */
class PosApp : Application() {
    val container by lazy { AppContainer(AndroidFileSaver(this), AndroidReceiptPrinter()) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as PosApp).container
        setContent { App(container) }
    }
}
