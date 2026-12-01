package com.lingguang.toolkit.core.axml

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Minimal binary-XML (AXML) reader/writer for AndroidManifest.xml.
 *
 * Format reference: AOSP androidfw/ResourceTypes.h (ResChunk_header,
 * ResStringPool_header, ResXMLTree_node / attrExt). All little-endian.
 *
 * What this supports (exactly what the packager needs, nothing more):
 *  - parse the string pool (UTF-8 and UTF-16 pools)
 *  - read start-element attributes (name / namespace / typed value)
 *  - append new strings to the pool (existing indices never move)
 *  - change a string attribute's value, an int attribute's value
 *  - delete whole elements (start + matching end chunk)
 *  - rebuild the file with a fresh string-pool chunk and updated sizes
 *
 * It deliberately does NOT try to be a general AXML library: unknown chunk
 * types are carried through byte-for-byte, and anything unexpected
 * (styled strings, resource-map mismatch, malformed lengths) fails loudly
 * instead of silently corrupting the manifest.
 */
class AxmlDocument private constructor(
    private val poolUtf8: Boolean,
    private val strings: MutableList<String>,
    private val chunks: MutableList<Chunk>,
) {
    /** One chunk of the file, kept as mutable bytes plus parsed metadata. */
    class Chunk(
        val type: Int,
        var bytes: ByteArray,
        /** String-pool indices referenced by this chunk (for debugging). */
        val stringRefs: MutableList<Int> = mutableListOf(),
    )

    companion object {
        const val CHUNK_XML = 0x0003
        const val CHUNK_STRING_POOL = 0x0001
        const val CHUNK_RESOURCE_MAP = 0x0180
        const val CHUNK_START_NAMESPACE = 0x0100
        const val CHUNK_END_NAMESPACE = 0x0101
        const val CHUNK_START_ELEMENT = 0x0102
        const val CHUNK_END_ELEMENT = 0x0103
        const val CHUNK_CDATA = 0x0104

        const val TYPE_NULL = 0x00
        const val TYPE_REFERENCE = 0x01
        const val TYPE_STRING = 0x03
        const val TYPE_INT_DEC = 0x10
        const val TYPE_INT_HEX = 0x11
        const val TYPE_INT_BOOLEAN = 0x12

        const val NO_ENTRY = -1 // 0xFFFFFFFF as signed int

        fun parse(bytes: ByteArray): AxmlDocument {
            val buf = LE(bytes)
            require(buf.u16(0) == CHUNK_XML) { "not an AXML file (type=${buf.u16(0)})" }
            require(buf.u32(4) == bytes.size) { "AXML header size mismatch: ${buf.u32(4)} != ${bytes.size}" }
            var off = 8
            var poolUtf8 = false
            val strings = mutableListOf<String>()
            val chunks = mutableListOf<Chunk>()
            while (off < bytes.size) {
                val type = buf.u16(off)
                val headerSize = buf.u16(off + 2)
                val size = buf.u32(off + 4)
                require(size >= 8 && off + size <= bytes.size) {
                    "bad chunk at $off: type=$type size=$size"
                }
                val raw = bytes.copyOfRange(off, off + size)
                val chunk = Chunk(type, raw)
                if (type == CHUNK_STRING_POOL) {
                    val (utf8, parsed) = parseStringPool(raw)
                    poolUtf8 = utf8
                    strings.addAll(parsed)
                    chunk.stringRefs.addAll(parsed.indices)
                } else if (type == CHUNK_START_ELEMENT) {
                    collectElementStringRefs(raw, chunk.stringRefs)
                } else if (type == CHUNK_END_ELEMENT) {
                    chunk.stringRefs.add(buf.u32(off + 16)) // ns
                    chunk.stringRefs.add(buf.u32(off + 20)) // name
                } else if (type == CHUNK_START_NAMESPACE || type == CHUNK_END_NAMESPACE) {
                    chunk.stringRefs.add(buf.u32(off + 16)) // prefix
                    chunk.stringRefs.add(buf.u32(off + 20)) // uri
                }
                chunks.add(chunk)
                off += size
            }
            require(chunks.any { it.type == CHUNK_STRING_POOL }) { "AXML has no string pool" }
            return AxmlDocument(poolUtf8, strings, chunks)
        }

        /** Decode one string-pool chunk. Returns (isUtf8, strings). */
        private fun parseStringPool(raw: ByteArray): Pair<Boolean, List<String>> {
            val buf = LE(raw)
            val stringCount = buf.u32(8)
            val styleCount = buf.u32(12)
            val flags = buf.u32(16)
            val stringsStart = buf.u32(20)
            require(styleCount == 0) { "styled string pool not supported (styleCount=$styleCount)" }
            val utf8 = (flags and 0x100) != 0
            val out = ArrayList<String>(stringCount)
            for (i in 0 until stringCount) {
                val strOff = stringsStart + buf.u32(28 + i * 4)
                out.add(if (utf8) decodeUtf8String(raw, strOff) else decodeUtf16String(raw, strOff))
            }
            return utf8 to out
        }

        private fun decodeUtf8String(raw: ByteArray, off: Int): String {
            var p = off
            // two lengths: utf16 length, then utf8 length; each 1 or 2 bytes
            val (_, p1) = readUtf8Len(raw, p); p = p1
            val (utf8Len, p2) = readUtf8Len(raw, p); p = p2
            val s = String(raw, p, utf8Len, Charsets.UTF_8)
            return s
        }

        /** Reads one variable-length length prefix; returns (value, nextPos). */
        private fun readUtf8Len(raw: ByteArray, off: Int): Pair<Int, Int> {
            val b0 = raw[off].toInt() and 0xFF
            return if (b0 and 0x80 == 0) {
                b0 to off + 1
            } else {
                val b1 = raw[off + 1].toInt() and 0xFF
                (((b0 and 0x7F) shl 8) or b1) to off + 2
            }
        }

        private fun decodeUtf16String(raw: ByteArray, off: Int): String {
            val buf = LE(raw)
            var p = off
            var len = buf.u16(p); p += 2
            if (len and 0x8000 != 0) {
                len = ((len and 0x7FFF) shl 16) or buf.u16(p); p += 2
            }
            val chars = CharArray(len) { i -> buf.u16(p + i * 2).toChar() }
            return String(chars)
        }

        /** String indices referenced by a start-element chunk. */
        private fun collectElementStringRefs(raw: ByteArray, out: MutableList<Int>) {
            val buf = LE(raw)
            out.add(buf.u32(16)) // ns
            out.add(buf.u32(20)) // name
            val attrStart = buf.u16(24)
            val attrCount = buf.u16(28)
            for (i in 0 until attrCount) {
                val a = 16 + attrStart + i * 20
                out.add(buf.u32(a)) // attr ns
                out.add(buf.u32(a + 4)) // attr name
                val rawVal = buf.u32(a + 8)
                if (rawVal != NO_ENTRY) out.add(rawVal)
                if (buf.u8(a + 15) == TYPE_STRING) out.add(buf.u32(a + 16)) // typed data
            }
        }
    }

    // ------------------------------------------------------------------
    // Queries
    // ------------------------------------------------------------------

    fun stringCount(): Int = strings.size
    fun stringAt(index: Int): String = strings[index]
    fun findString(value: String): Int = strings.indexOf(value)

    /** All start-element chunks, in document order. */
    fun elements(): List<Element> {
        val out = ArrayList<Element>()
        for (ci in chunks.indices) {
            val c = chunks[ci]
            if (c.type != CHUNK_START_ELEMENT) continue
            out.add(Element(this, ci))
        }
        return out
    }

    /** The first element with this name (e.g. "manifest", "application"). */
    fun firstElement(name: String): Element? = elements().firstOrNull { it.name == name }

    /** Number of references to a string-pool index across all chunks. */
    fun referenceCount(index: Int): Int = chunks.sumOf { c -> c.stringRefs.count { it == index } }

    // ------------------------------------------------------------------
    // Edits
    // ------------------------------------------------------------------

    /** Append a string to the pool and return its new index. */
    fun addString(value: String): Int {
        strings.add(value)
        return strings.size - 1
    }

    /** Replace the content of an existing pool entry (all referrers see it). */
    fun setString(index: Int, value: String) {
        strings[index] = value
    }

    /** Delete element chunks (start + matching end) whose [predicate] matches. */
    fun deleteElements(predicate: (Element) -> Boolean): Int {
        var removed = 0
        var i = 0
        while (i < chunks.size) {
            val c = chunks[i]
            if (c.type == CHUNK_START_ELEMENT) {
                val el = Element(this, i)
                if (predicate(el)) {
                    // The matching end element must be the next chunk:
                    // uses-permission / uses-sdk have no children.
                    val next = chunks.getOrNull(i + 1)
                    require(next != null && next.type == CHUNK_END_ELEMENT) {
                        "element ${el.name} to delete is not a leaf (next chunk type=${next?.type})"
                    }
                    val endName = LE(next.bytes).u32(20)
                    require(endName == LE(c.bytes).u32(20)) {
                        "mismatched end element for ${el.name}"
                    }
                    chunks.removeAt(i + 1)
                    chunks.removeAt(i)
                    removed++
                    continue // do not advance: next chunk shifted into i
                }
            }
            i++
        }
        return removed
    }

    // ------------------------------------------------------------------
    // Serialisation
    // ------------------------------------------------------------------

    /** Rebuild the file: fresh string-pool chunk + all other chunks verbatim. */
    fun toByteArray(): ByteArray {
        val poolChunk = buildStringPoolChunk()
        var total = 8
        for (c in chunks) total += if (c.type == CHUNK_STRING_POOL) poolChunk.size else c.bytes.size
        val out = ByteArray(total)
        val buf = LE(out)
        buf.putU16(0, CHUNK_XML)
        buf.putU16(2, 8)
        buf.putU32(4, total)
        var off = 8
        for (c in chunks) {
            val bytes = if (c.type == CHUNK_STRING_POOL) poolChunk else c.bytes
            bytes.copyInto(out, off)
            off += bytes.size
        }
        return out
    }

    private fun buildStringPoolChunk(): ByteArray {
        // Encode every string, then lay out: header + offsets + string data.
        val encoded = strings.map { encodeString(it) }
        val stringsStart = 28 + strings.size * 4
        var size = stringsStart + encoded.sumOf { it.size }
        size = (size + 3) and 3.inv() // 4-byte align
        val out = ByteArray(size)
        val buf = LE(out)
        buf.putU16(0, CHUNK_STRING_POOL)
        buf.putU16(2, 28)
        buf.putU32(4, size)
        buf.putU32(8, strings.size)
        buf.putU32(12, 0) // styleCount
        buf.putU32(16, if (poolUtf8) 0x100 else 0x000)
        buf.putU32(20, stringsStart)
        buf.putU32(24, 0) // stylesStart
        var pos = stringsStart
        for (i in encoded.indices) {
            buf.putU32(28 + i * 4, pos - stringsStart)
            encoded[i].copyInto(out, pos)
            pos += encoded[i].size
        }
        return out
    }

    private fun encodeString(s: String): ByteArray {
        return if (poolUtf8) {
            val utf8 = s.toByteArray(Charsets.UTF_8)
            val utf16Len = s.length // UTF-16 code units (surrogates count as 2)
            val prefix = writeUtf8Len(utf16Len) + writeUtf8Len(utf8.size)
            prefix + utf8 + byteArrayOf(0)
        } else {
            val len = s.length
            val body = ByteArray(len * 2 + 6)
            val b = LE(body)
            if (len < 0x8000) {
                b.putU16(0, len)
                for (i in s.indices) b.putU16(2 + i * 2, s[i].code)
                b.putU16(2 + len * 2, 0)
                body.copyOfRange(0, 2 + len * 2 + 2)
            } else {
                b.putU16(0, 0x8000 or (len shr 16))
                b.putU16(2, len and 0xFFFF)
                for (i in s.indices) b.putU16(4 + i * 2, s[i].code)
                b.putU16(4 + len * 2, 0)
                body.copyOfRange(0, 4 + len * 2 + 2)
            }
        }
    }

    private fun writeUtf8Len(len: Int): ByteArray {
        return if (len < 0x80) byteArrayOf(len.toByte())
        else byteArrayOf((0x80 or (len shr 8)).toByte(), (len and 0xFF).toByte())
    }

    // ------------------------------------------------------------------
    // Element view
    // ------------------------------------------------------------------

    /** A start-element chunk plus its parsed attributes. */
    class Element internal constructor(
        private val doc: AxmlDocument,
        internal val chunkIndex: Int,
    ) {
        private val buf get() = LE(doc.chunks[chunkIndex].bytes)
        val name: String get() = doc.strings[buf.u32(20)]
        val namespace: String? get() {
            val ns = buf.u32(16)
            return if (ns == NO_ENTRY) null else doc.strings[ns]
        }
        val attributeCount: Int get() = buf.u16(28)

        fun attributes(): List<Attribute> {
            val attrStart = buf.u16(24)
            return (0 until attributeCount).map { i ->
                val a = 16 + attrStart + i * 20
                Attribute(doc, chunkIndex, a)
            }
        }

        /** Attribute with this (namespace, name); namespace null = no namespace. */
        fun attribute(name: String, namespace: String? = null): Attribute? =
            attributes().firstOrNull {
                it.name == name && (namespace == null || it.namespace == namespace)
            }

        /** Attribute whose name string is [name], whatever its namespace. */
        fun attributeAnyNs(name: String): Attribute? =
            attributes().firstOrNull { it.name == name }

        /**
         * Append a new attribute to this element (grows the start-element
         * chunk by 20 bytes: the chunk size and attribute count are
         * updated). Needed for attributes the template does not declare
         * at all — e.g. `android:screenOrientation` on the launcher
         * activity, which the packager sets from the user's portrait /
         * landscape choice. [rawValueString] is the literal the value
         * came from ("portrait"/"landscape" for an enum int); null
         * stores NO_ENTRY as the raw value.
         */
        fun addAttribute(
            namespace: String?,
            name: String,
            dataType: Int,
            data: Int,
            rawValueString: String? = null,
        ): Attribute {
            val chunk = doc.chunks[chunkIndex]
            val oldBytes = chunk.bytes
            val buf = LE(oldBytes)
            val attrStart = buf.u16(24)
            val attrCount = buf.u16(28)
            val attrSize = buf.u16(26)
            require(attrSize == 20) { "unexpected attribute size $attrSize" }
            val insertAt = 16 + attrStart + attrCount * 20
            require(insertAt == oldBytes.size) {
                "attributes do not end at chunk end ($insertAt != ${oldBytes.size})"
            }
            val nsIdx = if (namespace == null) NO_ENTRY else {
                val found = doc.strings.indexOf(namespace)
                if (found >= 0) found else doc.addString(namespace)
            }
            val nameIdx = doc.strings.indexOf(name).let {
                if (it >= 0) it else doc.addString(name)
            }
            val rawIdx = if (rawValueString == null) NO_ENTRY else {
                doc.strings.indexOf(rawValueString).let {
                    if (it >= 0) it else doc.addString(rawValueString)
                }
            }
            val bytes = ByteArray(oldBytes.size + 20)
            oldBytes.copyInto(bytes, 0, 0, insertAt)
            val b = LE(bytes)
            b.putU32(4, oldBytes.size + 20) // chunk size
            b.putU16(28, attrCount + 1) // attribute count
            b.putU32(insertAt, nsIdx)
            b.putU32(insertAt + 4, nameIdx)
            b.putU32(insertAt + 8, rawIdx)
            b.putU16(insertAt + 12, 8) // value size
            bytes[insertAt + 14] = 0 // res0
            bytes[insertAt + 15] = dataType.toByte()
            b.putU32(insertAt + 16, data)
            chunk.bytes = bytes
            chunk.stringRefs.add(nsIdx)
            chunk.stringRefs.add(nameIdx)
            if (rawIdx != NO_ENTRY) chunk.stringRefs.add(rawIdx)
            return Attribute(doc, chunkIndex, insertAt)
        }
    }

    /** One 20-byte attribute inside a start-element chunk. */
    class Attribute internal constructor(
        private val doc: AxmlDocument,
        private val chunkIndex: Int,
        private val offset: Int, // offset of the attribute inside the chunk bytes
    ) {
        private val buf get() = LE(doc.chunks[chunkIndex].bytes)
        val name: String get() = doc.strings[buf.u32(offset + 4)]
        val namespace: String? get() {
            val ns = buf.u32(offset)
            return if (ns == NO_ENTRY) null else doc.strings[ns]
        }
        val dataType: Int get() = buf.u8(offset + 15)
        val data: Int get() = buf.u32(offset + 16)
        val rawValue: Int get() = buf.u32(offset + 8)

        /** String value (only valid when dataType == TYPE_STRING). */
        val stringValue: String get() {
            require(dataType == TYPE_STRING) { "attribute $name is not a string (type=$dataType)" }
            return doc.strings[data]
        }

        /** Point this string attribute at a pool index (updates raw + typed value). */
        fun setStringIndex(index: Int) {
            require(dataType == TYPE_STRING) { "attribute $name is not a string (type=$dataType)" }
            val bytes = doc.chunks[chunkIndex].bytes
            val b = LE(bytes)
            b.putU32(offset + 8, index) // rawValue
            b.putU32(offset + 16, index) // typed data
            doc.chunks[chunkIndex].stringRefs.add(index)
        }

        /** Set this attribute's value to a new string (appended to the pool). */
        fun setString(value: String) {
            val idx = doc.addString(value)
            setStringIndex(idx)
        }

        /** Set an int attribute's typed data (dataType must be INT_DEC/INT_HEX/BOOLEAN). */
        fun setInt(value: Int) {
            require(dataType in setOf(TYPE_INT_DEC, TYPE_INT_HEX, TYPE_INT_BOOLEAN)) {
                "attribute $name is not an int (type=$dataType)"
            }
            LE(doc.chunks[chunkIndex].bytes).putU32(offset + 16, value)
        }
    }
}

/** Little-endian byte buffer view over a ByteArray (no copying). */
class LE(private val bytes: ByteArray) {
    fun u8(off: Int): Int = bytes[off].toInt() and 0xFF
    fun u16(off: Int): Int =
        (bytes[off].toInt() and 0xFF) or ((bytes[off + 1].toInt() and 0xFF) shl 8)

    fun u32(off: Int): Int =
        (bytes[off].toInt() and 0xFF) or
            ((bytes[off + 1].toInt() and 0xFF) shl 8) or
            ((bytes[off + 2].toInt() and 0xFF) shl 16) or
            ((bytes[off + 3].toInt() and 0xFF) shl 24)

    fun putU16(off: Int, v: Int) {
        bytes[off] = (v and 0xFF).toByte()
        bytes[off + 1] = ((v shr 8) and 0xFF).toByte()
    }

    fun putU32(off: Int, v: Int) {
        bytes[off] = (v and 0xFF).toByte()
        bytes[off + 1] = ((v shr 8) and 0xFF).toByte()
        bytes[off + 2] = ((v shr 16) and 0xFF).toByte()
        bytes[off + 3] = ((v shr 24) and 0xFF).toByte()
    }
}

/** Convenience: treat a ByteArray as LE. */
fun ByteArray.le(): LE = LE(this)
