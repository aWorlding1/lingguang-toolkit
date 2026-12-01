package com.lingguang.toolkit.core.axml

/**
 * Patch the package name stored in a resources.arsc file.
 *
 * The arsc holds the package name exactly once, in the ResTable_package
 * chunk header: a fixed 128-char UTF-16 field (256 bytes) right after the
 * 4-byte package id. The new name must fit in 127 chars (it always does:
 * "com.flashapp.<segment>"); the rest of the field is zero-padded, so the
 * file size never changes and no offsets move.
 *
 * Format reference: AOSP androidfw/ResourceTypes.h (ResTable_package).
 */
object ArscPatcher {
    private const val CHUNK_TABLE = 0x0002
    private const val CHUNK_PACKAGE = 0x0200
    private const val PACKAGE_NAME_CHARS = 128

    data class PatchResult(
        val patched: ByteArray,
        /** (packageId, oldName) for every package chunk found. */
        val packages: List<Pair<Int, String>>,
    )

    /** Replace [oldPackage] with [newPackage] in every package chunk. */
    fun patchPackage(arsc: ByteArray, oldPackage: String, newPackage: String): PatchResult {
        require(newPackage.length < PACKAGE_NAME_CHARS) {
            "package name too long for resources.arsc (${newPackage.length} chars)"
        }
        val bytes = arsc.copyOf()
        val buf = LE(bytes)
        require(buf.u16(0) == CHUNK_TABLE) { "not a resources.arsc (type=${buf.u16(0)})" }
        require(buf.u32(4) == bytes.size) { "arsc header size mismatch" }
        val found = mutableListOf<Pair<Int, String>>()
        var off = buf.u16(2) // headerSize of the table chunk
        while (off < bytes.size) {
            val type = buf.u16(off)
            val size = buf.u32(off + 4)
            require(size >= 8 && off + size <= bytes.size) {
                "bad arsc chunk at $off: type=$type size=$size"
            }
            if (type == CHUNK_PACKAGE) {
                val id = buf.u32(off + 8)
                val nameOff = off + 12
                val chars = CharArray(PACKAGE_NAME_CHARS) { i -> buf.u16(nameOff + i * 2).toChar() }
                val oldName = chars.concatToString().substringBefore('\u0000')
                found.add(id to oldName)
                if (oldName == oldPackage) {
                    // Write the new name UTF-16LE, zero the rest of the field.
                    for (i in 0 until PACKAGE_NAME_CHARS) {
                        val c = if (i < newPackage.length) newPackage[i].code else 0
                        buf.putU16(nameOff + i * 2, c)
                    }
                }
            }
            off += size
        }
        require(found.isNotEmpty()) { "no package chunk found in resources.arsc" }
        return PatchResult(bytes, found)
    }

    /** Raw byte search, used by tests to prove the old name is gone. */
    fun countOccurrences(bytes: ByteArray, text: String): Int {
        val needle = text.toByteArray(Charsets.UTF_16LE)
        var count = 0
        var i = 0
        while (i + needle.size <= bytes.size) {
            if (bytes.copyOfRange(i, i + needle.size).contentEquals(needle)) {
                count++
                i += needle.size
            } else {
                i++
            }
        }
        return count
    }
}
