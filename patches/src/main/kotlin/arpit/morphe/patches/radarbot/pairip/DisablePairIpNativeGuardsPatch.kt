package arpit.morphe.patches.radarbot.pairip

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.resourcePatch
import arpit.morphe.patches.radarbot.shared.Constants.COMPATIBILITY_RADARBOT

/**
 * Makes Radarbot's PairIP-protected native libraries run without PairIP.
 *
 * `libheresdk.so` (HERE maps, navigation, the speed-camera overlay) and `libquickjs.so` are wrapped
 * by PairIP: they import `ExecuteProgram` from `libpairipcore.so` and route a set of `.plt` stubs
 * through that VM as integrity guards. RePairip removes the VM, so the very first `dlopen` of the
 * HERE SDK kills the process:
 *
 * ```
 * Fatal signal 11 (SIGSEGV), code 2 (SEGV_ACCERR) in anon:dalvik-main space
 *   #01 libheresdk.so (…+0x20f70c8)   #04 linker64 (__dl__ZN6soinfo17call_constructorsEv)
 * ```
 *
 * This patch repoints the import and neutralises every such stub. See [bypassPairIpGuards].
 *
 * **Not default on: it stops the crash but freezes the app.** Those stubs are not only integrity
 * guards — HERE is genuinely virtualised, so part of its own logic runs inside `ExecuteProgram`.
 * Zeroing them lets `dlopen` finish, then the HERE constructor spins forever filling registration
 * tables that never get populated (`debuggerd -b`: main thread in `call_constructors`, hash-probe
 * loop at `libheresdk+0x4e4db9c`). Kept for reference: with a working `libpairipcore.so`
 * replacement this is the correct shape of the fix.
 */
@Suppress("unused")
val disablePairIpNativeGuardsPatch = resourcePatch(
    name = "Disable PairIP native guards",
    description = "Repoints the ExecuteProgram import of libheresdk.so/libquickjs.so at libc and " +
        "neutralises the .plt stubs PairIP routed through its VM. Stops the HERE SDK crash in a " +
        "PairIP-stripped build, but the SDK then hangs in its constructor: HERE is virtualised, so " +
        "those stubs carry part of its own logic.",
    default = false,
) {
    compatibleWith(COMPATIBILITY_RADARBOT)

    execute {
        val patched = PAIRIP_PROTECTED_LIBS.mapNotNull { path ->
            val file = get(path)
            if (!file.isFile) return@mapNotNull null
            val bytes = file.readBytes()
            val guards = bypassPairIpGuards(bytes)
            if (guards == 0) {
                throw PatchException("$path has no PairIP guard stubs — is this the right APK?")
            }
            file.writeBytes(bytes)
            "$path ($guards guards)"
        }

        if (patched.isEmpty()) {
            throw PatchException(
                "no PairIP-protected native library in this APK — a RePairip-translated build keeps " +
                    "libheresdk.so and libquickjs.so under lib/arm64-v8a",
            )
        }
    }
}
