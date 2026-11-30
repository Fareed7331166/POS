package com.easypos.platform

import com.easypos.model.StoreSettings
import com.easypos.print.EscPos
import com.easypos.print.ReceiptDoc
import io.ktor.network.selector.SelectorManager
import io.ktor.network.sockets.aSocket
import io.ktor.network.sockets.openWriteChannel
import io.ktor.utils.io.writeFully
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.writeToURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController

/** Writes the file to the temp folder and opens the iOS share sheet (Save to Files, AirDrop, Mail...). */
class IosFileSaver : FileSaver {
    @OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
    override suspend fun save(fileName: String, bytes: ByteArray, mimeType: String) = withContext(Dispatchers.Main) {
        val url = NSURL.fileURLWithPath(NSTemporaryDirectory() + fileName)
        val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
        check(data.writeToURL(url, atomically = true)) { "Couldn't write $fileName" }

        val root = UIApplication.sharedApplication.keyWindow?.rootViewController ?: error("No window to present from")
        var top: UIViewController = root
        while (top.presentedViewController != null) top = top.presentedViewController!!
        val share = UIActivityViewController(activityItems = listOf(url), applicationActivities = null)
        share.popoverPresentationController?.sourceView = top.view // required on iPad
        top.presentViewController(share, animated = true, completion = null)
    }
}

/** Sends ESC/POS bytes to a LAN thermal printer using Ktor raw sockets. */
class IosReceiptPrinter : ReceiptPrinter {
    override suspend fun print(doc: ReceiptDoc, settings: StoreSettings) {
        if (settings.printerIp.isBlank()) throw PrinterNotConfiguredException()
        val bytes = EscPos.encode(doc)
        withContext(Dispatchers.Default) {
            val selector = SelectorManager(Dispatchers.Default)
            try {
                withTimeout(8_000) {
                    val socket = aSocket(selector).tcp().connect(settings.printerIp, settings.printerPort)
                    try {
                        val channel = socket.openWriteChannel(autoFlush = true)
                        channel.writeFully(bytes)
                        channel.flush()
                    } finally {
                        socket.close()
                    }
                }
            } finally {
                selector.close()
            }
        }
    }
}
