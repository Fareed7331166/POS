package com.aurapos.platform

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.aurapos.model.StoreSettings
import com.aurapos.print.EscPos
import com.aurapos.print.ReceiptDoc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

/** Writes the file to cache and opens the Android share sheet (Drive, WhatsApp, email, Files...). */
class AndroidFileSaver(private val context: Context) : FileSaver {
    override suspend fun save(fileName: String, bytes: ByteArray, mimeType: String) {
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            File(dir, fileName).apply { writeBytes(bytes) }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(send, "Save or share $fileName").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/** Sends ESC/POS bytes to a LAN thermal printer (raw TCP, usually port 9100). */
class AndroidReceiptPrinter : ReceiptPrinter {
    override suspend fun print(doc: ReceiptDoc, settings: StoreSettings) {
        if (settings.printerIp.isBlank()) throw PrinterNotConfiguredException()
        withContext(Dispatchers.IO) {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(settings.printerIp, settings.printerPort), 5_000)
                socket.getOutputStream().apply { write(EscPos.encode(doc)); flush() }
            }
        }
    }
}
