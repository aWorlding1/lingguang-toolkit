package com.lingguang.toolkit.core.apk

import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * A ZIP writer that aligns every entry's data start to a 4-byte boundary,
 * the same thing `zipalign -f 4` does. Alignment padding goes into the
 * entry's extra field as zero bytes (each 4 zero bytes read as a dummy
 * (0x0000, 0x0000) extra-field record, which readers tolerate).
 *
 * Why: the WebView player mmaps media straight out of the APK, and the
 * v2 signature scheme requires the file to be aligned *before* signing
 * (zipalign after signing would invalidate the signature). apksig
 * preserves the padding when it signs, so: align here, then sign.
 *
 * Only the classic (non-ZIP64) format is written; bundles are tens of MB.
 */
class AlignedZipWriter(private val out: OutputStream) {
    private data class Central(
        val name: String,
        val method: Int,
        val crc: Long,
        val compressedSize: Long,
        val size: Long,
        val localHeaderOffset: Long,
        val time: Long,
        val extra: ByteArray,
    )

    private val centrals = ArrayList<Central>()
    private var position = 0L

    /** Write one entry. [method] is ZipEntry.STORED or ZipEntry.DEFLATED. */
    fun addEntry(name: String, data: ByteArray, method: Int = ZipEntry.DEFLATED, time: Long = FIXED_TIME) {
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        val (payload, crc) = when (method) {
            ZipEntry.STORED -> {
                val c = CRC32()
                c.update(data)
                data to c.value
            }
            else -> {
                val def = Deflater(Deflater.DEFAULT_COMPRESSION, true)
                def.setInput(data)
                def.finish()
                val buf = ByteArray(data.size + 64)
                val n = def.deflate(buf)
                def.end()
                buf.copyOf(n) to crc32(data)
            }
        }
        // Local header is 30 + name + extra bytes; data must start % 4 == 0.
        val headerWithoutExtra = 30 + nameBytes.size
        val dataStartUnpadded = position + headerWithoutExtra
        val pad = ((4 - (dataStartUnpadded % 4)) % 4).toInt()
        val extra = ByteArray(pad) // zero padding
        val localOffset = position
        writeU32(0x04034b50) // local file header signature
        writeU16(20) // version needed
        writeU16(0x0800) // flags: UTF-8 names
        writeU16(method)
        writeDosTime(time)
        writeU32(crc)
        writeU32(payload.size.toLong())
        writeU32(data.size.toLong())
        writeU16(nameBytes.size)
        writeU16(extra.size)
        out.write(nameBytes)
        out.write(extra)
        out.write(payload)
        // NOTE: writeU16/writeU32 do NOT move `position`; the whole
        // entry (header + name + extra + data) is accounted here, once.
        position += headerWithoutExtra + pad + payload.size
        centrals.add(Central(name, method, crc, payload.size.toLong(), data.size.toLong(), localOffset, time, extra))
    }

    /** Write the central directory + end-of-central-directory record. */
    fun finish() {
        val cdOffset = position
        for (c in centrals) {
            val nameBytes = c.name.toByteArray(Charsets.UTF_8)
            writeU32(0x02014b50)
            writeU16(20) // version made by
            writeU16(20) // version needed
            writeU16(0x0800)
            writeU16(c.method)
            writeDosTime(c.time)
            writeU32(c.crc)
            writeU32(c.compressedSize)
            writeU32(c.size)
            writeU16(nameBytes.size)
            writeU16(c.extra.size)
            writeU16(0) // comment
            writeU16(0) // disk
            writeU16(0) // internal attrs
            writeU32(0) // external attrs
            writeU32(c.localHeaderOffset)
            out.write(nameBytes)
            out.write(c.extra)
            position += 46 + nameBytes.size + c.extra.size
        }
        val cdSize = position - cdOffset
        writeU32(0x06054b50)
        writeU16(0)
        writeU16(0)
        writeU16(centrals.size)
        writeU16(centrals.size)
        writeU32(cdSize)
        writeU32(cdOffset)
        writeU16(0)
        out.flush()
    }

    private fun crc32(data: ByteArray): Long {
        val c = CRC32()
        c.update(data)
        return c.value
    }

    private fun writeDosTime(timeMs: Long) {
        val d = java.util.Date(timeMs)
        @Suppress("DEPRECATION")
        val dos = ((d.year - 80) shl 25) or ((d.month + 1) shl 21) or (d.date shl 16) or
            (d.hours shl 11) or (d.minutes shl 5) or (d.seconds / 2)
        writeU16(dos and 0xFFFF)
        writeU16((dos shr 16) and 0xFFFF)
    }

    private fun writeU16(v: Int) {
        out.write(v and 0xFF)
        out.write((v shr 8) and 0xFF)
    }

    private fun writeU32(v: Long) {
        out.write((v and 0xFF).toInt())
        out.write(((v shr 8) and 0xFF).toInt())
        out.write(((v shr 16) and 0xFF).toInt())
        out.write(((v shr 24) and 0xFF).toInt())
    }

    companion object {
        /** Fixed timestamp so builds are reproducible (2020-01-01 UTC). */
        const val FIXED_TIME = 1577836800000L
    }
}

/** Read every entry of a ZIP into memory, preserving name/method/time. */
fun readZipEntries(file: File): List<ZipEntryData> {
    ZipFile(file).use { zf ->
        return zf.entries().toList().filter { !it.isDirectory }.map { e ->
            ZipEntryData(e.name, zf.getInputStream(e).readBytes(), e.method, e.time)
        }
    }
}

data class ZipEntryData(
    val name: String,
    val bytes: ByteArray,
    val method: Int,
    val time: Long,
)
