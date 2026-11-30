package com.aurapos.platform

import com.aurapos.model.StoreSettings
import com.aurapos.print.Align
import com.aurapos.print.ReceiptDoc
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLAnchorElement
import org.w3c.dom.url.URL
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag

/** Triggers a normal browser download. On Kotlin/JS a ByteArray is an Int8Array, so it can go straight into a Blob. */
class WebFileSaver : FileSaver {
    override suspend fun save(fileName: String, bytes: ByteArray, mimeType: String) {
        val blob = Blob(arrayOf(bytes), BlobPropertyBag(type = mimeType))
        val url = URL.createObjectURL(blob)
        val link = document.createElement("a") as HTMLAnchorElement
        link.href = url
        link.download = fileName
        document.body?.appendChild(link)
        link.click()
        link.remove()
        window.setTimeout({ URL.revokeObjectURL(url) }, 1_000)
    }
}

/** Opens the receipt in a narrow window and calls the browser print dialog (works with USB receipt printers too). */
class WebReceiptPrinter : ReceiptPrinter {
    override suspend fun print(doc: ReceiptDoc, settings: StoreSettings) {
        val w = window.open("", "_blank", "width=420,height=640") ?: error("Allow pop-ups for this site to print receipts.")
        val body = doc.lines.joinToString("\n") { line ->
            val align = when (line.align) { Align.LEFT -> "left"; Align.CENTER -> "center"; Align.RIGHT -> "right" }
            val weight = if (line.bold) "700" else "400"
            val size = if (line.large) "18px" else "12px"
            """<div style="text-align:$align;font-weight:$weight;font-size:$size">${escape(line.text).ifBlank { "&nbsp;" }}</div>"""
        }
        w.document.write(
            """<!doctype html><html><head><title>${escape(doc.title)}</title>
            <style>body{font-family:'Courier New',monospace;white-space:pre;margin:8px;width:${settings.paperWidth}ch}
            @page{margin:0}</style></head><body>$body</body></html>""",
        )
        w.document.close()
        w.focus()
        w.print()
        w.close()
    }

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
