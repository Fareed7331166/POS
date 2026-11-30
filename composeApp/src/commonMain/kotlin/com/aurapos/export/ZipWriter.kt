package com.aurapos.export

/**
 * Minimal ZIP archive writer in pure Kotlin, so Excel export works on Android, iOS and web
 * without platform libraries. Entries are "stored" (uncompressed), which Excel accepts.
 */
class ZipWriter {
    private val out = ByteSink()
    private val central = ByteSink()
    private var entries = 0

    fun add(name: String, data: ByteArray) {
        val nameBytes = name.encodeToByteArray()
        val crc = Crc32.of(data)
        val offset = out.size

        out.u32(0x04034b50)        // local file header signature
        out.u16(20)                // version needed
        out.u16(0x0800)            // flags: UTF-8 names
        out.u16(0)                 // method: stored
        out.u16(DOS_TIME); out.u16(DOS_DATE)
        out.u32(crc)
        out.u32(data.size.toLong()); out.u32(data.size.toLong())
        out.u16(nameBytes.size); out.u16(0)
        out.bytes(nameBytes); out.bytes(data)

        central.u32(0x02014b50)    // central directory header
        central.u16(20); central.u16(20)
        central.u16(0x0800); central.u16(0)
        central.u16(DOS_TIME); central.u16(DOS_DATE)
        central.u32(crc)
        central.u32(data.size.toLong()); central.u32(data.size.toLong())
        central.u16(nameBytes.size); central.u16(0); central.u16(0)
        central.u16(0); central.u16(0); central.u32(0)
        central.u32(offset.toLong())
        central.bytes(nameBytes)
        entries++
    }

    fun add(name: String, text: String) = add(name, text.encodeToByteArray())

    fun finish(): ByteArray {
        val cdOffset = out.size
        val cd = central.toByteArray()
        out.bytes(cd)
        out.u32(0x06054b50)        // end of central directory
        out.u16(0); out.u16(0)
        out.u16(entries); out.u16(entries)
        out.u32(cd.size.toLong()); out.u32(cdOffset.toLong())
        out.u16(0)
        return out.toByteArray()
    }

    private companion object {
        const val DOS_TIME = 0                         // 00:00:00
        const val DOS_DATE = (46 shl 9) or (1 shl 5) or 1 // 2026-01-01
    }
}

internal class ByteSink {
    private var buf = ByteArray(16 * 1024)
    var size = 0
        private set

    private fun ensure(extra: Int) {
        if (size + extra > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, size + extra))
    }

    fun u8(v: Int) { ensure(1); buf[size++] = v.toByte() }
    fun u16(v: Int) { u8(v and 0xFF); u8((v shr 8) and 0xFF) }
    fun u32(v: Long) { for (i in 0 until 4) u8(((v shr (8 * i)) and 0xFF).toInt()) }
    fun bytes(b: ByteArray) { ensure(b.size); b.copyInto(buf, size); size += b.size }
    fun toByteArray(): ByteArray = buf.copyOf(size)
}

internal object Crc32 {
    private val table = LongArray(256) { n ->
        var c = n.toLong()
        repeat(8) { c = if (c and 1L != 0L) 0xEDB88320L xor (c ushr 1) else c ushr 1 }
        c
    }

    fun of(data: ByteArray): Long {
        var c = 0xFFFFFFFFL
        for (b in data) c = table[((c xor b.toLong()) and 0xFF).toInt()] xor (c ushr 8)
        return c xor 0xFFFFFFFFL
    }
}
