package com.easypos

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.easypos.platform.AndroidFileSaver
import com.easypos.platform.AndroidReceiptPrinter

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
