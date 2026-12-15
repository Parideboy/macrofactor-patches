package arpit.morphe.patches.radarbot.pairip

/**
 * Minimal ELF64 reader and the two surgical edits Radarbot's protected libraries need.
 *
 * The APK is only ~200 MB of `libheresdk.so`/`libquickjs.so` plus a 600 KB `libpairipcore.so`, so
 * this stays hand-rolled: no native toolchain is available where the patches build, and pulling in
 * an ELF library for two byte tricks is not worth a dependency.
 */
private const val MOV_W0_ZERO = 0x52800000.toInt()
private const val RET = 0xd65f03c0.toInt()

/** `DT_NEEDED` of the library that PairIP injects into every protected native library. */
private const val PAIRIP_NEEDED = "libpairipcore.so"
private const val PAIRIP_NEEDED_SLOT = 17 // strlen("libpairipcore.so") + 1
private const val REPLACEMENT_NEEDED = "libc.so"

/** The one import the protected libraries take from PairIP. */
private const val PAIRIP_IMPORT = "ExecuteProgram"
private const val PAIRIP_IMPORT_SLOT = 15 // strlen("ExecuteProgram") + 1
private const val REPLACEMENT_IMPORT = "sched_yield" // takes no arguments and returns 0

/** `APK`'s `lib/…` entries the patch knows how to fix. */
internal val PAIRIP_PROTECTED_LIBS = listOf(
    "lib/arm64-v8a/libheresdk.so",
    "lib/arm64-v8a/libquickjs.so",
)

/**
 * Rewrites a PairIP-protected library in place.
 *
 * Two independent things make such a library unusable once PairIP itself is gone:
 *
 * 1. `DT_NEEDED: libpairipcore.so` plus a `ExecuteProgram` import. The linker refuses to load the
 *    library at all without a provider, and the only provider is the VM we removed.
 * 2. PairIP rewrote a number of `.plt` entries into calls into its VM. Those stubs have no
 *    relocation entry — PairIP fills the slot at runtime — so on a stripped build they branch
 *    through a stale slot into unmapped memory, and the first `dlopen` of the library dies with
 *    `SIGSEGV/SEGV_ACCERR` inside `call_constructors`.
 *
 * The libraries use those stubs purely as integrity guards whose result is compared against zero,
 * so every such stub is replaced with `mov w0, #0 ; ret` ("guard passed"), and the import is
 * repointed at a libc function with the same shape. Call sites are left untouched: the stub body is
 * shared, and replacing it keeps every caller's register expectations intact.
 *
 * @return the number of stubs neutralised.
 */
internal fun bypassPairIpGuards(bytes: ByteArray): Int {
    val elf = Elf64(bytes)
    val relocated = elf.dynamicRelocations()

    var patched = 0
    for (segment in elf.executableSegments()) {
        var offset = segment.offset
        val end = segment.offset + segment.fileSize - 15
        while (offset < end) {
            if (isGuardStub(bytes, offset, elf, relocated)) {
                writeInt(bytes, offset, MOV_W0_ZERO)
                writeInt(bytes, offset + 4, RET)
                patched++
            }
            offset += 4
        }
    }

    replacePadded(bytes, PAIRIP_NEEDED, PAIRIP_NEEDED_SLOT, REPLACEMENT_NEEDED)
    replacePadded(bytes, PAIRIP_IMPORT, PAIRIP_IMPORT_SLOT, REPLACEMENT_IMPORT)
    return patched
}

/**
 * A guard stub is `adrp x16, #page ; ldr x17, [x16, #slot] ; add x16, x16, #slot ; br x17` whose
 * slot no relocation covers — that is exactly the shape PairIP's own PLT patching leaves behind.
 */
private fun isGuardStub(bytes: ByteArray, offset: Int, elf: Elf64, relocated: Set<Long>): Boolean {
    val adrp = readInt(bytes, offset)
    if ((adrp and 0x9f00001f.toInt()) != 0x90000010.toInt()) return false // adrp x16, #imm
    val ldr = readInt(bytes, offset + 4)
    if ((ldr and 0xffc003ff.toInt()) != 0xf9400211.toInt()) return false // ldr x17, [x16, #imm]
    val add = readInt(bytes, offset + 8)
    if ((add and 0xffc003ff.toInt()) != 0x91000210.toInt()) return false // add x16, x16, #imm
    if (readInt(bytes, offset + 12) != 0xd61f0220.toInt()) return false // br x17

    val ldrOffset = (ldr ushr 10) and 0xfff

    val page = ((adrp.toLong() and 0xffffffffL) ushr 29 and 0x3) or
        (((adrp.toLong() and 0xffffffffL) ushr 5 and 0x7ffff) shl 2)
    val signed = if (page and 0x100000L != 0L) page or -0x200000L else page
    val target = (elf.addressOfFileOffset(offset) and 0xfffL.inv()) + (signed shl 12)
    return target + ldrOffset * 8L !in relocated
}

/** Overwrites a NUL-terminated dynamic string, padding the rest of its slot with NULs. */
private fun replacePadded(bytes: ByteArray, from: String, slot: Int, to: String) {
    require(to.length < slot) { "$to does not fit in the $slot byte slot of $from" }
    val needle = from.toByteArray(Charsets.US_ASCII) + 0
    val replacement = to.toByteArray(Charsets.US_ASCII).copyOf(slot)
    var hit = bytes.indexOf(needle)
    while (hit >= 0) {
        replacement.copyInto(bytes, hit)
        hit = bytes.indexOf(needle, hit + slot)
    }
}

/**
 * Just enough ELF64 to find the executable segments, the relocation offsets and the
 * file-offset ↔ virtual-address mapping of a library.
 */
private class Elf64(private val bytes: ByteArray) {
    data class Segment(val offset: Int, val address: Long, val fileSize: Int, val flags: Int)

    private val programHeaderOffset = u64(0x20).toInt()
    private val programHeaderSize = u16(0x36)
    private val programHeaderCount = u16(0x38)

    private val sectionHeaderOffset = u64(0x28).toInt()
    private val sectionHeaderSize = u16(0x3a)
    private val sectionHeaderCount = u16(0x3c)
    private val sectionNameIndex = u16(0x3e)

    private val segments: List<Segment> = (0 until programHeaderCount).map { index ->
        val base = programHeaderOffset + index * programHeaderSize
        Segment(
            offset = u64(base + 8).toInt(),
            address = u64(base + 16),
            fileSize = u64(base + 32).toInt(),
            flags = u32(base + 4),
        )
    }

    fun executableSegments() = segments.filter { it.flags and PF_X != 0 }

    fun addressOfFileOffset(offset: Int): Long =
        segments.firstOrNull { offset >= it.offset && offset < it.offset + it.fileSize }
            ?.let { it.address + (offset - it.offset) }
            ?: 0L

    /**
     * Every `DT_*`-driven relocation offset. A `.plt` slot covered by one of these is a normal
     * import; a slot that is not is PairIP's.
     */
    fun dynamicRelocations(): Set<Long> {
        val result = HashSet<Long>()
        val stringBase = sectionHeaderOffset + sectionNameIndex * sectionHeaderSize
        val stringOffset = u64(stringBase + 24).toInt()
        for (index in 0 until sectionHeaderCount) {
            val base = sectionHeaderOffset + index * sectionHeaderSize
            val name = readString(stringOffset + u32(base).toInt())
            if (name != ".rela.plt" && name != ".rela.dyn") continue
            val offset = u64(base + 24).toInt()
            val size = u64(base + 32).toInt()
            var entry = offset
            while (entry + 24 <= offset + size) {
                result.add(u64(entry))
                entry += 24
            }
        }
        return result
    }

    private fun readString(at: Int): String {
        val end = indexOfByte(0, at)
        return if (end < 0) "" else String(bytes, at, end - at, Charsets.US_ASCII)
    }

    private fun indexOfByte(value: Int, from: Int): Int {
        for (at in from until bytes.size) if (bytes[at].toInt() == value) return at
        return -1
    }

    private fun u16(at: Int) = (bytes[at].toInt() and 0xff) or ((bytes[at + 1].toInt() and 0xff) shl 8)

    private fun u32(at: Int) = u16(at) or (u16(at + 2) shl 16)

    private fun u64(at: Int) = u32(at).toLong() and 0xffffffffL or (u32(at + 4).toLong() shl 32)

    private companion object {
        const val PF_X = 1
    }
}

private fun readInt(bytes: ByteArray, at: Int): Int =
    (bytes[at].toInt() and 0xff) or ((bytes[at + 1].toInt() and 0xff) shl 8) or
        ((bytes[at + 2].toInt() and 0xff) shl 16) or ((bytes[at + 3].toInt() and 0xff) shl 24)

private fun writeInt(bytes: ByteArray, at: Int, value: Int) {
    bytes[at] = value.toByte()
    bytes[at + 1] = (value ushr 8).toByte()
    bytes[at + 2] = (value ushr 16).toByte()
    bytes[at + 3] = (value ushr 24).toByte()
}

private fun ByteArray.indexOf(needle: ByteArray, from: Int = 0): Int {
    outer@ for (start in from..size - needle.size) {
        for (index in needle.indices) {
            if (this[start + index] != needle[index]) continue@outer
        }
        return start
    }
    return -1
}
